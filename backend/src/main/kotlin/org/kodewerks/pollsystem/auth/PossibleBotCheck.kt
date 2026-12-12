package org.kodewerks.pollsystem.auth

import org.kodewerks.pollsystem.model.PossibleBotFlag
import org.kodewerks.pollsystem.model.User
import org.kodewerks.pollsystem.repository.CountyZipsRepository
import org.kodewerks.pollsystem.repository.PossibleBotFlagRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service

/**
 * Possible bots (decided 2026-12-11). An account whose card is billed in a
 * different state from the zipcode it registered with is flagged. Nothing
 * else happens: the member registers and votes as usual. Supers see the flags
 * in the Possible bots report.
 *
 * Only states are compared: moving within a state, or a card billed to a work
 * address in the same state, is common and harmless. A zip that crosses a
 * state line counts as being in each of its states. No check (no flag) when
 * either zip is missing or isn't a known US zipcode, and an account is
 * flagged at most once.
 */
@Service
class PossibleBotCheck(
    private val countyZips: CountyZipsRepository,
    private val flags: PossibleBotFlagRepository
) {
    private val log = LoggerFactory.getLogger(javaClass)

    /** Flags [user] if their billing and registration zips are in different states. Returns whether it flagged now. */
    fun check(user: User): Boolean {
        val billing = usZip(user.billingZipcode) ?: return false
        val registered = usZip(user.zipcode) ?: return false
        val billingStates = statesOf(billing)
        val registeredStates = statesOf(registered)
        if (billingStates.isEmpty() || registeredStates.isEmpty()) return false
        if (billingStates.any { it in registeredStates }) return false
        if (flags.existsByUserId(user.id)) return false
        flags.save(PossibleBotFlag(
            userId = user.id,
            billingZipcode = billing,
            billingStates = billingStates.joinToString(", "),
            registrationZipcode = registered,
            registrationStates = registeredStates.joinToString(", "),
            phone = user.phone
        ))
        log.info("Possible bot: user {} card billed in {}, registered in {}", user.id, billingStates, registeredStates)
        return true
    }

    private fun statesOf(zip: String): List<String> =
        countyZips.findByZipcode(zip).map { it.county.state.initial }.distinct().sorted()

    /** The 5-digit zip of a US zip ("97201" or "97201-1234"); null for anything else. */
    private fun usZip(raw: String?): String? =
        raw?.trim()?.let { Regex("^(\\d{5})(-\\d{4})?$").find(it)?.groupValues?.get(1) }
}
