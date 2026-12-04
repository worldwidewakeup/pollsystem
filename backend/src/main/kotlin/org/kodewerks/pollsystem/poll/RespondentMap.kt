package org.kodewerks.pollsystem.poll

import org.kodewerks.pollsystem.model.PollKind
import org.kodewerks.pollsystem.model.ScopeLevel
import org.kodewerks.pollsystem.security.AppUserDetails
import org.springframework.http.HttpStatus
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException

/** A county's bubble: how many of the poll's respondents live there. */
data class MapCountyDto(val fips: String, val name: String, val count: Int)

/** A state's bubble: all its respondents (its shown counties and the folded rest). */
data class MapStateDto(val fips: String, val initial: String, val name: String, val count: Int, val counties: List<MapCountyDto>)

/**
 * Where a poll's respondents live (decided 2026-12-04), counts only:
 * - mode: as the results page: HIDDEN (no results yet), SUPPRESSED (the
 *   chosen within/outside group is under the minimum), STEPPED (public), LIVE (a super).
 * - notShown: respondents in places under the minimum, and those with no
 *   zipcode, counted in no bubble.
 * - focusStates: the poll's own area, as state FIPS codes (empty = nationwide),
 *   where the map opens when only "within the poll's area" is shown.
 */
data class RespondentMapDto(
    val mode: String,
    val groupMinimum: Int,
    val respondents: Int,
    val notShown: Int,
    val states: List<MapStateDto>,
    val focusStates: List<String>
)

/** One respondent's place, or null when their zipcode is unknown. */
data class Place(val stateFips: String, val stateInitial: String, val stateName: String, val countyFips: String, val countyName: String)

/**
 * The privacy rule for the respondents map (decided 2026-12-04), apart from the
 * endpoint so it can be tested on its own:
 * - a county is shown only with at least [g] respondents; smaller ones fold
 *   into their state;
 * - a state is shown only with at least [g]; smaller ones fold into "not shown";
 * - no working backwards: if a shown state's total minus its shown counties
 *   would leave 1 to g-1 people, its smallest shown counties fold in too until
 *   it doesn't; likewise "not shown" across the country, by folding the
 *   smallest shown states.
 * [raw] (a super) shows every place with its exact count, as live results do.
 */
object RespondentMapFold {
    data class Result(val notShown: Int, val states: List<MapStateDto>)

    fun fold(places: List<Place?>, g: Int, raw: Boolean): Result {
        val located = places.filterNotNull()
        var notShown = places.size - located.size
        val byState = located.groupBy { it.stateFips }
        val states = mutableListOf<MapStateDto>()
        for ((fips, ps) in byState) {
            val first = ps.first()
            val total = ps.size
            val countyCounts = ps.groupBy { it.countyFips }.map { (cf, cps) -> MapCountyDto(cf, cps.first().countyName, cps.size) }
            if (raw) {
                states += MapStateDto(fips, first.stateInitial, first.stateName, total, countyCounts.sortedBy { it.fips })
                continue
            }
            if (total < g) { notShown += total; continue }
            val shown = countyCounts.filter { it.count >= g }.sortedWith(compareBy({ it.count }, { it.fips })).toMutableList()
            var rest = total - shown.sumOf { it.count }
            while (rest in 1 until g && shown.isNotEmpty()) rest += shown.removeAt(0).count
            states += MapStateDto(fips, first.stateInitial, first.stateName, total, shown.sortedBy { it.fips })
        }
        if (!raw) {
            states.sortWith(compareBy({ it.count }, { it.fips }))
            while (notShown in 1 until g && states.isNotEmpty()) notShown += states.removeAt(0).count
        }
        return Result(notShown, states.sortedBy { it.fips })
    }
}

/**
 * GET /api/polls/{elections|questionnaires|ballot-measures}/{id}/results/map
 * ?withinPurview=&outsidePurview= : the respondents map, from the same answers,
 * filters and minimum as that poll's results page ([ResultsAccess]), so it never
 * shows more than the results do.
 */
@RestController
class RespondentMapController(
    private val access: ResultsAccess,
    private val privacy: ResultsPrivacy,
    private val purviews: PollPurviewService,
    private val jdbc: NamedParameterJdbcTemplate
) {
    @GetMapping("/api/polls/{type}/{id}/results/map")
    @Transactional(readOnly = true)
    fun map(
        @PathVariable type: String,
        @PathVariable id: Long,
        @RequestParam(required = false, defaultValue = "true") withinPurview: Boolean = true,
        @RequestParam(required = false, defaultValue = "true") outsidePurview: Boolean = true,
        @AuthenticationPrincipal principal: AppUserDetails? = null
    ): RespondentMapDto {
        val kind = when (type) {
            "elections" -> PollKind.ELECTION
            "questionnaires" -> PollKind.QUESTIONNAIRE
            "ballot-measures" -> PollKind.BALLOT_MEASURE
            else -> throw ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown poll type: $type")
        }
        val r = access.prepare(principal, kind, id, null, null, null, withinPurview, outsidePurview)
        val g = privacy.groupMinimum()
        val focus = focusStates(kind, id)
        val mode = when {
            r.visibility.mode == "HIDDEN" -> "HIDDEN"
            r.suppressed -> "SUPPRESSED"
            else -> r.visibility.mode
        }
        if (mode == "HIDDEN" || mode == "SUPPRESSED") return RespondentMapDto(mode, g, 0, 0, emptyList(), focus)

        // One zipcode per respondent, then each zipcode's county and state in one query.
        val zipByUser = r.answers.associate { it.userId to it.zipcode }
        val zips = zipByUser.values.filterNotNull().toSet()
        val placeOf = HashMap<String, Place>()
        if (zips.isNotEmpty()) {
            jdbc.query(
                """SELECT cz.zipcode, c.fips AS cf, c.name AS cn, s.fips AS sf, s.initial, s.name AS sn
                   FROM county_zips cz JOIN counties c ON c.id = cz.county_id JOIN states s ON s.id = c.state_id
                   WHERE cz.zipcode IN (:zips) AND c.fips IS NOT NULL AND s.fips IS NOT NULL
                   ORDER BY cz.zipcode, c.id""",
                mapOf("zips" to zips)
            ) { rs, _ ->
                // A zipcode spanning counties counts in its first (lowest id), as elsewhere.
                placeOf.putIfAbsent(rs.getString("zipcode"),
                    Place(rs.getString("sf"), rs.getString("initial"), rs.getString("sn"), rs.getString("cf"), rs.getString("cn")))
            }
        }
        val folded = RespondentMapFold.fold(zipByUser.values.map { z -> z?.let { placeOf[it] } }, g, raw = mode == "LIVE")
        return RespondentMapDto(mode, g, zipByUser.size, folded.notShown, folded.states, focus)
    }

    /** The states of the poll's own area (empty when nationwide). */
    private fun focusStates(kind: PollKind, id: Long): List<String> {
        val rows = purviews.purviewOf(kind, id)
        if (rows.isEmpty() || rows.any { it.scopeLevel == ScopeLevel.NATIONAL }) return emptyList()
        val stateIds = rows.mapNotNull { it.stateId }.toSet()
        val countyIds = rows.mapNotNull { it.countyId }.toSet()
        val zips = rows.mapNotNull { it.zipcode }.toSet()
        return jdbc.queryForList(
            """SELECT DISTINCT s.fips FROM states s WHERE s.fips IS NOT NULL AND (
                 s.id IN (:sids)
                 OR s.id IN (SELECT c.state_id FROM counties c WHERE c.id IN (:cids))
                 OR s.id IN (SELECT c.state_id FROM county_zips cz JOIN counties c ON c.id = cz.county_id WHERE cz.zipcode IN (:zips)))
               ORDER BY s.fips""",
            mapOf("sids" to stateIds.ifEmpty { setOf(-1L) }, "cids" to countyIds.ifEmpty { setOf(-1L) }, "zips" to zips.ifEmpty { setOf("") }),
            String::class.java
        )
    }
}
