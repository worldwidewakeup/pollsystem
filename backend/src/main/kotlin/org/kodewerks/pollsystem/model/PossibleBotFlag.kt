package org.kodewerks.pollsystem.model

import jakarta.persistence.*
import java.time.Instant

/**
 * An account whose card is billed in a different state from the zipcode it
 * registered with (V54): a possible bot. It changes nothing for the member;
 * supers see these in the Possible bots report. Values are as at flagging.
 */
@Entity
@Table(name = "possible_bot_flags")
data class PossibleBotFlag(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @Column(name = "user_id", nullable = false, unique = true)
    val userId: Long,

    @Column(name = "flagged_at", nullable = false)
    val flaggedAt: Instant = Instant.now(),

    @Column(name = "billing_zipcode", nullable = false, length = 10)
    val billingZipcode: String,

    /** The billing zip's state(s), e.g. "OR" (a zip can cross a state line: "OR, WA"). */
    @Column(name = "billing_states", nullable = false, length = 60)
    val billingStates: String,

    @Column(name = "registration_zipcode", nullable = false, length = 10)
    val registrationZipcode: String,

    @Column(name = "registration_states", nullable = false, length = 60)
    val registrationStates: String,

    @Column(length = 30)
    val phone: String? = null
)
