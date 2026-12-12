package org.kodewerks.pollsystem.stripe

import com.fasterxml.jackson.databind.JsonNode
import org.kodewerks.pollsystem.auth.MagicLinkEmailer
import org.kodewerks.pollsystem.auth.MagicLinkService
import org.kodewerks.pollsystem.model.AccessLevel
import org.kodewerks.pollsystem.model.StripeEvent
import org.kodewerks.pollsystem.model.User
import org.kodewerks.pollsystem.repository.StripeEventRepository
import org.kodewerks.pollsystem.repository.UserRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

/**
 * Applies Stripe webhook events to user state. Idempotent on `event.id`:
 * a duplicate delivery becomes a no-op.
 *
 * Supported events:
 *  - checkout.session.completed              — provision a new paid user (email only)
 *                                              and email a magic link, or link Stripe
 *                                              ids to an existing user; sets paid_until
 *                                              from the subscription's period end so the
 *                                              account activates without waiting on the
 *                                              (possibly earlier-delivered) subscription
 *                                              event
 *  - customer.subscription.created/updated   — refresh paid_until from current_period_end
 *                                              (created fires for a first-time subscriber;
 *                                              updated on later changes — same object shape)
 *  - customer.subscription.deleted           — clear paid_until (subscriber lost access)
 *  - invoice.paid                            — refresh paid_until on renewal
 *  - invoice.payment_failed                  — log only; access is dropped on subscription.deleted
 */
@Service
class StripeWebhookService(
    private val users: UserRepository,
    private val events: StripeEventRepository,
    private val magicLinks: MagicLinkService,
    private val emailer: MagicLinkEmailer,
    private val stripe: StripePaymentProvider,
    private val mail: org.kodewerks.pollsystem.email.EmailService,
    private val possibleBots: org.kodewerks.pollsystem.auth.PossibleBotCheck
) {
    private val log = LoggerFactory.getLogger(javaClass)

    @Transactional
    fun process(event: JsonNode) {
        val id = event.path("id").asText()
        val type = event.path("type").asText()
        if (id.isBlank() || type.isBlank()) {
            log.warn("Stripe event missing id or type; ignoring")
            return
        }
        if (events.existsByStripeEventId(id)) {
            log.debug("Stripe event {} already processed; skipping", id)
            return
        }
        events.save(StripeEvent(stripeEventId = id, eventType = type))

        val data = event.path("data").path("object")
        when (type) {
            "checkout.session.completed" -> handleCheckoutCompleted(data)
            "customer.subscription.created", "customer.subscription.updated", "invoice.paid" ->
                handleSubscriptionRefresh(data, type)
            "customer.subscription.deleted" -> handleSubscriptionDeleted(data)
            "invoice.payment_failed" -> log.info("Stripe payment failed for customer={}", data.path("customer").asText())
            else -> log.debug("Unhandled Stripe event type: {}", type)
        }
    }

    private fun handleCheckoutCompleted(data: JsonNode) {
        val email = data.path("customer_details").path("email").asText().lowercase()
        val customerId = data.path("customer").asText().takeIf { it.isNotBlank() }
        val subscriptionId = data.path("subscription").asText().takeIf { it.isNotBlank() }
        if (email.isBlank()) {
            log.warn("checkout.session.completed missing customer_details.email")
            return
        }
        // Set paid_until right here from the subscription's current period end,
        // rather than waiting for the separate subscription/invoice events —
        // those can arrive *before* this event provisions the account (Stripe
        // doesn't guarantee delivery order), in which case they'd find no user
        // and the account would never activate. Null if billing is unconfigured
        // or the lookup fails; the events then remain the fallback.
        val periodEnd = subscriptionId?.let { stripe.currentPeriodEnd(it) }
        // The card paid with: another account on the same card is flagged for
        // review (super Manage users), not refused, since a household may share one.
        val paid = subscriptionId?.let { stripe.paymentCard(it) }
        val card = paid?.fingerprint
        // The billing zip, for the possible-bot check (V54): Checkout's own
        // record of the address first, else the card's billing details.
        val billingZip = data.path("customer_details").path("address").path("postal_code").asText("")
            .takeIf { it.isNotBlank() } ?: paid?.billingZipcode
        if (card != null) {
            val others = users.findByCardFingerprint(card).filter { !it.email.equals(email, ignoreCase = true) }
            if (others.isNotEmpty()) log.warn("Checkout by {} uses a card already on {} other account(s)", email, others.size)
        }

        val existing = users.findByEmail(email)
        if (existing != null && subscriptionId != null && isDuplicate(existing, subscriptionId)) {
            undoDuplicate(existing, subscriptionId, customerId)
            return
        }
        if (existing != null) {
            // A re-subscribing lapsed VIEWER comes back as USER (they re-apply
            // for any former creator/admin role); an active USER+ keeps its level.
            val access = if (existing.access == AccessLevel.VIEWER) AccessLevel.USER else existing.access
            val saved = users.save(existing.copy(
                stripeCustomerId = customerId ?: existing.stripeCustomerId,
                stripeSubscriptionId = subscriptionId ?: existing.stripeSubscriptionId,
                access = access,
                paidUntil = periodEnd ?: existing.paidUntil,
                cardFingerprint = card ?: existing.cardFingerprint,
                billingZipcode = billingZip ?: existing.billingZipcode
            ))
            possibleBots.check(saved)
            return
        }

        // Payment-first onboarding: no account yet, so provision a paid user
        // (paid_until from the period end looked up above) and email a magic link
        // so they can get in. If the lookup was unavailable, paid_until stays null
        // and the subsequent subscription/invoice event sets it.
        //
        // The register form pre-collects phone + zipcode and stashes them in the
        // session metadata, so we can provision a *complete* account. The Substack
        // path (and any checkout without metadata) carries only an email, so those
        // stay null and are gathered via "complete your profile" at first sign-in.
        val metadata = data.path("metadata")
        val phone = metadata.path(StripeMetadataKeys.PHONE).asText("").takeIf { it.isNotBlank() }
        val zipcode = metadata.path(StripeMetadataKeys.ZIPCODE).asText("").takeIf { it.isNotBlank() }
        // A phone claimed between the register-form check and now would violate
        // the UNIQUE constraint. Drop it (null) rather than fail the webhook —
        // the user completes their profile with a different phone at sign-in.
        val safePhone = phone?.takeUnless { users.existsByPhone(it) }
        if (phone != null && safePhone == null) {
            log.warn("Phone from checkout metadata already in use; provisioning {} without it", email)
        }
        val provisioned = users.save(
            User(
                email = email,
                phone = safePhone,
                zipcode = if (safePhone != null) zipcode else null,
                access = AccessLevel.USER,
                isEnabled = true,
                stripeCustomerId = customerId,
                stripeSubscriptionId = subscriptionId,
                paidUntil = periodEnd,
                cardFingerprint = card,
                billingZipcode = billingZip
            )
        )
        possibleBots.check(provisioned)
        val signIn = magicLinks.issueToken(provisioned)
        emailer.send(provisioned, signIn)
        log.info("Provisioned paid user {} from checkout and emailed a magic link", email)
    }

    /**
     * A second membership payment for an account that already has a live
     * subscription: two checkouts opened (a retried registration, an old tab)
     * and both paid. Asks Stripe when it can; otherwise trusts paid_until.
     */
    private fun isDuplicate(user: User, newSubscriptionId: String): Boolean {
        val current = user.stripeSubscriptionId?.takeIf { it.isNotBlank() } ?: return false
        if (current == newSubscriptionId) return false
        return stripe.subscriptionIsLive(current) ?: user.hasActiveSubscription
    }

    /** Keep the existing membership; cancel and refund the new one, tell the member, and alert. */
    private fun undoDuplicate(user: User, subscriptionId: String, customerId: String?) {
        val refunded = stripe.cancelAndRefund(subscriptionId, customerId)
        if (refunded) {
            log.warn("Duplicate membership payment by user={}: cancelled {} and refunded it", user.id, subscriptionId)
        } else {
            // ERROR so the alert digest emails the operator: refund it by hand.
            log.error("Duplicate membership payment by user={}: subscription {} (customer {}) NOT refunded automatically; cancel and refund it in Stripe",
                user.id, subscriptionId, customerId)
        }
        val until = user.paidUntil?.let { java.time.format.DateTimeFormatter.ofPattern("MMMM d, yyyy").withZone(java.time.ZoneOffset.UTC).format(it) }
        mail.send(
            user.email,
            "You were already a BallotBox member",
            buildString {
                append("We received a second membership payment for ${user.email}, but your membership was already active")
                append(if (until != null) " (paid through $until).\n\n" else ".\n\n")
                append(if (refunded) "We've cancelled the second subscription and refunded that payment. The refund can take 5–10 days to show on your statement.\n\n"
                       else "We'll cancel the second subscription and refund that payment shortly.\n\n")
                append("Nothing else changes. Questions: support@ballotbox.us.com")
            }
        )
    }

    private fun handleSubscriptionRefresh(data: JsonNode, type: String) {
        val (subscriptionId, periodEndEpoch) = when (type) {
            "customer.subscription.created", "customer.subscription.updated" ->
                data.path("id").asText() to subscriptionPeriodEnd(data)
            "invoice.paid" ->
                invoiceSubscriptionId(data) to invoicePeriodEnd(data)
            else -> return
        }
        if (subscriptionId.isBlank() || periodEndEpoch <= 0) {
            log.warn("Stripe {} missing subscription id or period end", type)
            return
        }
        val user = users.findByStripeSubscriptionId(subscriptionId)
        if (user == null) {
            log.warn("Stripe {} for subscription={} matches no user", type, subscriptionId)
            return
        }
        // Reactivating a lapsed VIEWER via a paid invoice/renewal restores USER.
        val access = if (user.access == AccessLevel.VIEWER) AccessLevel.USER else user.access
        // A subscription event says whether it's set to end (the app's Cancel
        // button, or Stripe's portal, which may use a cancel_at date instead).
        // An invoice doesn't, so it leaves the flag alone.
        val cancelling = if (type == "invoice.paid") user.cancelAtPeriodEnd else
            data.path("cancel_at_period_end").asBoolean(false) || data.path("cancel_at").asLong(0) > 0
        users.save(user.copy(paidUntil = Instant.ofEpochSecond(periodEndEpoch), access = access, cancelAtPeriodEnd = cancelling))
    }

    /**
     * Current period end for a subscription object. Stripe's 2025 API versions
     * moved `current_period_end` off the Subscription and onto each subscription
     * item, so read the top-level field (older versions) and fall back to the
     * first item (newer versions). Without this, a newer API version reports 0
     * and paid_until silently stops refreshing at renewal.
     */
    private fun subscriptionPeriodEnd(subscription: JsonNode): Long {
        val topLevel = subscription.path("current_period_end").asLong(0)
        if (topLevel > 0) return topLevel
        return subscription.path("items").path("data").firstOrNull()
            ?.path("current_period_end")?.asLong(0) ?: 0L
    }

    /**
     * Subscription id on an invoice: top-level `subscription` for older API
     * versions, or `parent.subscription_details.subscription` for
     * 2025-03-31.basil and later.
     */
    private fun invoiceSubscriptionId(invoice: JsonNode): String {
        val topLevel = invoice.path("subscription").asText("")
        if (topLevel.isNotBlank()) return topLevel
        return invoice.path("parent").path("subscription_details").path("subscription").asText("")
    }

    /**
     * New period end from an invoice: the latest `period.end` across all line
     * items. An invoice can carry multiple lines (e.g. a proration credit whose
     * period is in the past plus the subscription line for the new period); the
     * max is the renewal we want, so this is safer than taking the first line.
     */
    private fun invoicePeriodEnd(invoice: JsonNode): Long =
        invoice.path("lines").path("data")
            .maxOfOrNull { it.path("period").path("end").asLong(0) } ?: 0L

    private fun handleSubscriptionDeleted(data: JsonNode) {
        val subscriptionId = data.path("id").asText().takeIf { it.isNotBlank() } ?: return
        val user = users.findByStripeSubscriptionId(subscriptionId) ?: return
        // A lapsed subscription demotes the account to VIEWER (except SUPER): it
        // loses participation and any elevated role, and must re-apply for
        // creator/admin after re-subscribing. VIEWER thus legitimately appears
        // in the DB as this dormant state, distinct from anonymous viewers.
        val demoted = if (user.access == AccessLevel.SUPER) user.access else AccessLevel.VIEWER
        users.save(user.copy(paidUntil = null, stripeSubscriptionId = null, access = demoted, cancelAtPeriodEnd = false))
    }
}
