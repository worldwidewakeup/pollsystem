package org.kodewerks.pollsystem.superadmin

import org.kodewerks.pollsystem.repository.PossibleBotFlagRepository
import org.kodewerks.pollsystem.repository.UserRepository
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

data class PossibleBotDto(
    val userId: Long,
    /** Null once the account is gone (its flag goes with it, so in practice never). */
    val email: String?,
    val flaggedAt: Instant,
    val billingZipcode: String,
    val billingStates: String,
    val registrationZipcode: String,
    val registrationStates: String,
    val phone: String?
)

/** The Possible bots report (V54), supers only (SecurityConfig guards /api/super). Newest first. */
@RestController
@RequestMapping("/api/super/possible-bots")
class SuperPossibleBotsController(
    private val flags: PossibleBotFlagRepository,
    private val users: UserRepository
) {
    @GetMapping
    fun list(): List<PossibleBotDto> {
        val rows = flags.findAllByOrderByFlaggedAtDesc()
        val emails = users.findAllById(rows.map { it.userId }.distinct()).associate { it.id to it.email }
        return rows.map {
            PossibleBotDto(it.userId, emails[it.userId], it.flaggedAt, it.billingZipcode, it.billingStates,
                it.registrationZipcode, it.registrationStates, it.phone)
        }
    }
}
