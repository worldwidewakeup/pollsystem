package org.kodewerks.pollsystem.stripe

import com.fasterxml.jackson.databind.ObjectMapper
import com.stripe.StripeClient
import com.stripe.exception.StripeException
import com.stripe.param.billingportal.SessionCreateParams as PortalSessionCreateParams
import com.stripe.param.checkout.SessionCreateParams
import com.stripe.param.SubscriptionUpdateParams
import com.stripe.param.common.EmptyParam
import org.kodewerks.pollsystem.auth.MagicLinkProperties
import org.kodewerks.pollsystem.model.User
import org.kodewerks.pollsystem.payment.PaymentProvider
import org.slf4j.LoggerFactory
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.web.server.ResponseStatusException
import java.time.Instant

/**
 * Creates Stripe-hosted Checkout and Customer Portal sessions for the Creator
 * subscription. This is the ONE place the app calls Stripe's API — everything
 * else (the webhook) is keyless — so it's gated behind `app.stripe.api-key`
 * and returns 503 until that (and the price id) are configured.
 *
 * Checkout uses `client_reference_id = user.id` so the webhook can link the
 * resulting subscription to this exact user rather than matching by email.
 *
 * The Stripe implementation of [PaymentProvider]; see that interface and
 * docs/payment-processors.md for the path to swapping processors.
 */
@Service
class StripePaymentProvider(
    private val props: StripeProperties,
    private val magicLink: MagicLinkProperties,
    private val objectMapper: ObjectMapper
) : PaymentProvider {
    private val log = LoggerFactory.getLogger(javaClass)

    // Redirect back to the same frontend the magic-link emails point at.
    private val baseUrl: String get() = magicLink.baseUrl.trimEnd('/')

    private fun client(): StripeClient {
        if (props.apiKey.isBlank()) {
            throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Billing is not configured")
        }
        return StripeClient(props.apiKey)
    }

    /** Create a subscription Checkout Session for [user]; returns the redirect URL. */
    override fun createCheckoutSession(user: User): String {
        if (props.priceId.isBlank()) {
            throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Billing price is not configured")
        }
        val params = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
            .addLineItem(
                SessionCreateParams.LineItem.builder()
                    .setPrice(props.priceId)
                    .setQuantity(1L)
                    .build()
            )
            .setSuccessUrl("$baseUrl${props.checkoutSuccessPath}")
            .setCancelUrl("$baseUrl${props.checkoutCancelPath}")
            .setClientReferenceId(user.id.toString())
            .apply {
                // Reuse the Stripe Customer if we already have one; otherwise seed
                // the email so Checkout creates one (captured back in the webhook).
                if (!user.stripeCustomerId.isNullOrBlank()) {
                    setCustomer(user.stripeCustomerId)
                } else {
                    setCustomerEmail(user.email)
                }
            }
            .build()

        return try {
            client().checkout().sessions().create(params).url
        } catch (e: StripeException) {
            log.error("Stripe checkout session creation failed for user={}", user.id, e)
            throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not start checkout")
        }
    }

    /**
     * Create a subscription Checkout Session for a pay-first visitor with no
     * account yet. Seeds `customer_email` and stashes the pre-collected phone +
     * zipcode in the session metadata; the webhook reads them back (keys in
     * [StripeMetadataKeys]) to provision a complete account. No
     * `client_reference_id` — the webhook matches the resulting checkout by email.
     */
    override fun createGuestCheckoutSession(email: String, phone: String, zipcode: String): String {
        if (props.priceId.isBlank()) {
            throw ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Billing price is not configured")
        }
        val params = SessionCreateParams.builder()
            .setMode(SessionCreateParams.Mode.SUBSCRIPTION)
            .addLineItem(
                SessionCreateParams.LineItem.builder()
                    .setPrice(props.priceId)
                    .setQuantity(1L)
                    .build()
            )
            .setSuccessUrl("$baseUrl${props.checkoutSuccessPath}")
            .setCancelUrl("$baseUrl${props.checkoutCancelPath}")
            .setCustomerEmail(email)
            .putMetadata(StripeMetadataKeys.PHONE, phone)
            .putMetadata(StripeMetadataKeys.ZIPCODE, zipcode)
            .build()

        return try {
            client().checkout().sessions().create(params).url
        } catch (e: StripeException) {
            log.error("Stripe guest checkout session creation failed for email={}", email, e)
            throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not start checkout")
        }
    }

    /** Create a Customer Portal session for [user]; returns the redirect URL. */
    override fun createPortalSession(user: User): String {
        val customerId = user.stripeCustomerId
        if (customerId.isNullOrBlank()) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "No billing account yet — subscribe first")
        }
        val params = PortalSessionCreateParams.builder()
            .setCustomer(customerId)
            .setReturnUrl("$baseUrl${props.portalReturnPath}")
            .build()
        return try {
            client().billingPortal().sessions().create(params).url
        } catch (e: StripeException) {
            log.error("Stripe portal session creation failed for user={}", user.id, e)
            throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not open billing portal")
        }
    }

    override fun setCancelAtPeriodEnd(user: User, cancel: Boolean) {
        val subscriptionId = subscriptionOf(user)
        try {
            val params = if (cancel) {
                SubscriptionUpdateParams.builder().setCancelAtPeriodEnd(true).build()
            } else {
                // Keeping the membership undoes whichever way it was set to end:
                // our Cancel button sets cancel_at_period_end; Stripe's portal may
                // set a cancel_at date instead. Stripe refuses both in one request.
                val sub = client().subscriptions().retrieve(subscriptionId)
                resumeParams(sub.cancelAtPeriodEnd == true, sub.cancelAt) ?: return
            }
            client().subscriptions().update(subscriptionId, params)
        } catch (e: StripeException) {
            log.error("Stripe cancel_at_period_end={} failed for user={}", cancel, user.id, e)
            throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not update the subscription")
        }
    }

    override fun cancelNow(user: User) {
        val subscriptionId = subscriptionOf(user)
        try {
            client().subscriptions().cancel(subscriptionId)
        } catch (e: StripeException) {
            log.error("Stripe cancel failed for user={}", user.id, e)
            throw ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not cancel the subscription")
        }
    }

    /**
     * Whether a subscription is still live in Stripe (active, trialing or
     * past_due). Null when billing is unconfigured or the lookup fails.
     */
    fun subscriptionIsLive(subscriptionId: String): Boolean? {
        if (props.apiKey.isBlank() || subscriptionId.isBlank()) return null
        return try {
            client().subscriptions().retrieve(subscriptionId).status in setOf("active", "trialing", "past_due")
        } catch (e: StripeException) {
            log.warn("Could not retrieve subscription {}: {}", subscriptionId, e.message)
            null
        }
    }

    /**
     * Undo a duplicate membership payment: cancel [subscriptionId] now and
     * refund the customer's latest charge (the payment that just started it).
     * Returns false if billing is unconfigured or either step fails; the
     * caller then alerts for a manual refund.
     */
    fun cancelAndRefund(subscriptionId: String, customerId: String?): Boolean {
        if (props.apiKey.isBlank() || subscriptionId.isBlank()) return false
        return try {
            client().subscriptions().cancel(subscriptionId)
            val charge = customerId?.let {
                client().charges().list(com.stripe.param.ChargeListParams.builder().setCustomer(it).setLimit(1L).build()).data.firstOrNull()
            } ?: return false
            client().refunds().create(com.stripe.param.RefundCreateParams.builder().setCharge(charge.id).build())
            true
        } catch (e: StripeException) {
            log.warn("Could not cancel/refund duplicate subscription {}: {}", subscriptionId, e.message)
            false
        }
    }

    private fun subscriptionOf(user: User): String =
        user.stripeSubscriptionId?.takeIf { it.isNotBlank() }
            ?: throw ResponseStatusException(HttpStatus.CONFLICT, "No subscription")

    /**
     * Retrieve a subscription's current period end (when the paid access lapses),
     * used by the webhook to set `paid_until` right at checkout completion — so
     * activation doesn't depend on the ordering or delivery of the separate
     * subscription/invoice events. Returns null if billing is unconfigured, the
     * id is blank, or the lookup fails (the caller then falls back to those
     * events). Parses the raw API JSON so it's robust to the SDK's field shape
     * moving `current_period_end` onto subscription items in 2025 API versions.
     */
    /**
     * Stripe's fingerprint of the card paying for a subscription: the same card
     * gives the same fingerprint on every account. Null if billing is
     * unconfigured, the lookup fails, or it isn't a card.
     */
    /** The card a subscription is paid with: its fingerprint and billing zip, each null if unknown. */
    data class PaymentCard(val fingerprint: String?, val billingZipcode: String?)

    fun paymentCard(subscriptionId: String): PaymentCard? {
        if (props.apiKey.isBlank() || subscriptionId.isBlank()) return null
        return try {
            val sub = client().subscriptions().retrieve(
                subscriptionId,
                com.stripe.param.SubscriptionRetrieveParams.builder().addExpand("default_payment_method").build()
            )
            val raw = sub.lastResponse?.body() ?: return null
            val pm = objectMapper.readTree(raw).path("default_payment_method")
            PaymentCard(
                fingerprint = pm.path("card").path("fingerprint").asText("").takeIf { it.isNotBlank() },
                billingZipcode = pm.path("billing_details").path("address").path("postal_code").asText("").takeIf { it.isNotBlank() }
            )
        } catch (e: StripeException) {
            log.warn("Could not retrieve subscription {} for its card: {}", subscriptionId, e.message)
            null
        }
    }

    fun currentPeriodEnd(subscriptionId: String): Instant? {
        if (props.apiKey.isBlank() || subscriptionId.isBlank()) return null
        return try {
            val sub = client().subscriptions().retrieve(subscriptionId)
            val raw = sub.lastResponse?.body() ?: return null
            val node = objectMapper.readTree(raw)
            val epoch = node.path("current_period_end").asLong(0).takeIf { it > 0 }
                ?: node.path("items").path("data").firstOrNull()
                    ?.path("current_period_end")?.asLong(0) ?: 0L
            if (epoch > 0) Instant.ofEpochSecond(epoch) else null
        } catch (e: StripeException) {
            log.warn("Could not retrieve subscription {} for period end: {}", subscriptionId, e.message)
            null
        }
    }
}

/**
 * The update that undoes a subscription's scheduled end, or null when it isn't
 * set to end. Only one of cancel_at_period_end / cancel_at per request: Stripe
 * rejects a request that sends both.
 */
internal fun resumeParams(cancelAtPeriodEnd: Boolean, cancelAt: Long?): SubscriptionUpdateParams? = when {
    cancelAtPeriodEnd -> SubscriptionUpdateParams.builder().setCancelAtPeriodEnd(false).build()
    cancelAt != null -> SubscriptionUpdateParams.builder().setCancelAt(EmptyParam.EMPTY).build()
    else -> null
}
