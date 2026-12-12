package org.kodewerks.pollsystem.model

import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant

@Entity
@Table(name = "users")
data class User(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @Column(nullable = false, unique = true)
    val email: String,

    // Nullable for payment-first onboarding: a Stripe-provisioned user has only
    // an email until they complete their profile at first sign-in. phone stays
    // UNIQUE (Postgres treats NULLs as distinct). See V18.
    @Column(unique = true)
    val phone: String? = null,

    @Column(length = 5)
    val zipcode: String? = null,

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false, columnDefinition = "access_level")
    val access: AccessLevel = AccessLevel.VIEWER,

    @Column(name = "is_enabled", nullable = false)
    val isEnabled: Boolean = true,

    @Column(name = "stripe_customer_id", length = 64)
    val stripeCustomerId: String? = null,

    @Column(name = "stripe_subscription_id", length = 64)
    val stripeSubscriptionId: String? = null,

    @Column(name = "paid_until")
    val paidUntil: Instant? = null,

    /** The member cancelled: the membership ends at paidUntil and isn't renewed (V36). */
    @Column(name = "cancel_at_period_end", nullable = false)
    val cancelAtPeriodEnd: Boolean = false,

    /** Stripe's fingerprint of the card the membership was paid with (V40): accounts sharing one are flagged. */
    @Column(name = "card_fingerprint", length = 64)
    val cardFingerprint: String? = null,

    /** The billing zip of the card the membership was paid with (V54), for the possible-bot check. */
    @Column(name = "billing_zipcode", length = 10)
    val billingZipcode: String? = null,

    /** Set only on the demo account (V42): when it ends and is deleted. */
    @Column(name = "demo_until")
    val demoUntil: Instant? = null,

    /** The super who started the demo; its polls go to them when it ends (V42). */
    @Column(name = "demo_started_by")
    val demoStartedBy: Long? = null,

    /** The member's customer in the Substack Stripe account (V43): their membership comes from Substack. */
    @Column(name = "substack_customer_id", length = 64)
    val substackCustomerId: String? = null
) {
    /**
     * A payment-first user is provisioned with only an email; they may view
     * but not participate until they supply phone + zipcode. Not persisted —
     * derived from those two columns.
     */
    val profileComplete: Boolean
        @Transient get() = phone != null && zipcode != null

    /**
     * Whether the paid membership is currently active (paidUntil in the future).
     * Participation (submitting responses) requires this for USER-tier accounts —
     * paying is what turns a viewer into a participating member. Set/cleared by
     * the Stripe webhook. Not persisted — derived from paidUntil.
     */
    val hasActiveSubscription: Boolean
        @Transient get() = paidUntil?.isAfter(Instant.now()) == true
}
