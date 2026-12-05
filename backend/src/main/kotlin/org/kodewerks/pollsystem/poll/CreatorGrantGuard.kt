package org.kodewerks.pollsystem.poll

import org.kodewerks.pollsystem.geography.RegionService
import org.kodewerks.pollsystem.model.AccessLevel
import org.kodewerks.pollsystem.model.PollKind
import org.kodewerks.pollsystem.model.PollPurview
import org.kodewerks.pollsystem.model.PollType
import org.kodewerks.pollsystem.model.RoleAssignment
import org.kodewerks.pollsystem.model.ScopeLevel
import org.kodewerks.pollsystem.model.User
import org.kodewerks.pollsystem.repository.CountyRepository
import org.kodewerks.pollsystem.repository.CountyZipsRepository
import org.kodewerks.pollsystem.repository.CreatorDisableRepository
import org.kodewerks.pollsystem.repository.RoleAssignmentRepository
import org.kodewerks.pollsystem.repository.StateRepository
import org.kodewerks.pollsystem.repository.UserRepository
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException

/**
 * Enforces a creator's grants (enabled `role_assignments`) on the polls they
 * write: every region of a poll's purview must be covered by an enabled grant
 * for the poll's type. Without this, `requireCreator` only checked the access
 * level, so disabling or narrowing a creator's grants restricted nothing.
 *
 * Coverage is by scope level, like purview membership: a NATIONAL grant covers
 * everything; a STATE grant covers that state and its counties/zips; a COUNTY
 * grant that county and its zips; a ZIP grant only that zip. A poll purview of
 * NATIONAL (or no rows) needs a NATIONAL grant. A grant with no poll type
 * covers every type. Only CREATOR grants count: an admin creates through the
 * CREATOR grants that mirror their ADMIN grants (AdminCreatorGrants, V27), so
 * switching one off really stops them creating there. SUPER is unrestricted. Separately, an admin
 * who disabled the creator on Manage Creators (creator_disables) shuts their
 * whole purview to that creator, whatever the creator's grants say.
 *
 * Callers invoke this after writing the purview inside their transaction, so a
 * rejection (403) rolls the whole save back.
 */
@Component
class CreatorGrantGuard(
    private val roleAssignments: RoleAssignmentRepository,
    private val countyZips: CountyZipsRepository,
    private val counties: CountyRepository,
    private val states: StateRepository,
    private val disables: CreatorDisableRepository,
    private val users: UserRepository,
    private val regions: RegionService
) {

    @Transactional(readOnly = true)
    fun requireCovers(user: User, pollType: PollType, purviewRows: List<PollPurview>) {
        val missing = uncovered(user, pollType, purviewRows)
        if (missing.isNotEmpty()) {
            // Say what the access does cover, so a refusal reads as an area
            // problem, not a missing poll type (2026-12-05).
            val covers = coveredLabels(user, pollType)
            throw ResponseStatusException(
                HttpStatus.FORBIDDEN,
                if (covers.isEmpty()) "You don't have creator access for ${pollType.name} polls in ${missing.joinToString(", ")}."
                else "Your creator access covers ${covers.joinToString(", ")}. It doesn't cover ${missing.joinToString(", ")}."
            )
        }
        if (disabledHere(user, purviewRows)) {
            throw ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "An admin has disabled your poll creation in part of this area"
            )
        }
    }

    /**
     * Has an admin disabled [user] (the Enabled switch on Manage Creators) in
     * any part of this purview? A disable covers that admin's whole purview.
     */
    private fun disabledHere(user: User, purviewRows: List<PollPurview>): Boolean {
        if (user.access >= AccessLevel.SUPER) return false
        val byAdmins = disables.findByCreatorId(user.id)
        if (byAdmins.isEmpty()) return false
        val area = regions.ofPurview(purviewRows)
        return byAdmins.any { d ->
            val admin = users.findById(d.adminId).orElse(null) ?: return@any false
            regions.adminRegions(admin).any { r -> area.any { it.overlaps(r) } }
        }
    }

    /** Human-readable labels of the purview regions [user]'s grants don't cover (empty = allowed). */
    @Transactional(readOnly = true)
    fun uncovered(user: User, pollType: PollType, purviewRows: List<PollPurview>): List<String> {
        if (user.access >= AccessLevel.SUPER) return emptyList()
        val grants = roleAssignments.findByUserId(user.id).filter { usable(it, user, pollType) }
        if (grants.any { it.scopeLevel == ScopeLevel.NATIONAL }) return emptyList()

        val stateGrants = grants.filter { it.scopeLevel == ScopeLevel.STATE }.mapNotNull { it.state?.id }.toSet()
        val countyGrants = grants.filter { it.scopeLevel == ScopeLevel.COUNTY }.mapNotNull { it.county?.id }.toSet()
        val zipGrants = grants.filter { it.scopeLevel == ScopeLevel.ZIP }.mapNotNull { it.zipcode }.toSet()

        val rows = purviewRows.ifEmpty { listOf(NATIONWIDE) }
        val stateById = states.findAllById(rows.mapNotNull { it.stateId }.distinct()).associateBy { it.id }
        val countyById = counties.findAllById(rows.mapNotNull { it.countyId }.distinct()).associateBy { it.id }
        val zipMeta = rows.mapNotNull { it.zipcode }.distinct().let { zips ->
            if (zips.isEmpty()) emptyMap() else countyZips.findByZipcodeIn(zips).groupBy { it.zipcode }
        }

        return rows.mapNotNull { r ->
            when (r.scopeLevel) {
                ScopeLevel.NATIONAL -> "Nationwide"
                ScopeLevel.STATE -> if (r.stateId in stateGrants) null else stateById[r.stateId]?.name ?: "state #${r.stateId}"
                ScopeLevel.COUNTY -> {
                    val c = countyById[r.countyId]
                    if (r.countyId in countyGrants || c?.state?.id in stateGrants) null
                    else c?.let { "${it.name} (${it.state.initial})" } ?: "county #${r.countyId}"
                }
                ScopeLevel.ZIP -> {
                    val metas = zipMeta[r.zipcode].orEmpty()
                    if (r.zipcode in zipGrants ||
                        metas.any { it.county.id in countyGrants || it.county.state.id in stateGrants }
                    ) null else r.zipcode
                }
            }
        }.distinct()
    }

    /** Labels of the areas [user]'s grants for [pollType] cover: "Colorado", "Whatcom (WA)", a zip. */
    private fun coveredLabels(user: User, pollType: PollType): List<String> =
        roleAssignments.findByUserId(user.id).filter { usable(it, user, pollType) }.mapNotNull { g ->
            when (g.scopeLevel) {
                ScopeLevel.NATIONAL -> "Nationwide"
                ScopeLevel.STATE -> g.state?.name
                ScopeLevel.COUNTY -> g.county?.let { "${it.name} (${it.state.initial})" }
                ScopeLevel.ZIP -> g.zipcode
            }
        }.distinct().sorted()

    // A Ballot Measure grant also covers Referendum (decided 2026-12-05): the
    // same kind of poll, voted on by itself.
    private fun usable(g: RoleAssignment, user: User, pollType: PollType): Boolean =
        g.enabled && g.role == AccessLevel.CREATOR &&
            (g.pollType == null || g.pollType.id == pollType.id ||
                (pollType.id == org.kodewerks.pollsystem.model.BallotMeasure.REFERENDUM_TYPE_ID &&
                    g.pollType.id == org.kodewerks.pollsystem.model.BallotMeasure.BALLOT_MEASURE_TYPE_ID))

    private companion object {
        val NATIONWIDE = PollPurview(
            pollType = PollKind.QUESTIONNAIRE,
            pollId = 0, scopeLevel = ScopeLevel.NATIONAL
        )
    }
}
