package org.kodewerks.pollsystem.poll

import org.kodewerks.pollsystem.model.PollKind
import org.kodewerks.pollsystem.model.ScopeLevel
import org.kodewerks.pollsystem.repository.BallotMeasureRepository
import org.kodewerks.pollsystem.repository.CandidateRepository
import org.kodewerks.pollsystem.repository.CountyRepository
import org.kodewerks.pollsystem.repository.CountyZipsRepository
import org.kodewerks.pollsystem.repository.ElectionRepository
import org.kodewerks.pollsystem.repository.PollPurviewRepository
import org.kodewerks.pollsystem.repository.QuestionnaireRepository
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant

/** A zipcode paired with its 2-letter state initial. */
data class ZipState(val code: String, val state: String)

data class PollSearchResult(
    val id: Long,
    val type: String,
    val title: String,
    /** Admins and supers only (null for everyone else): it links to Manage Creators. */
    val creatorEmail: String?,
    val closeDate: Instant?,
    val zipcodes: List<ZipState>,
    /** Human-readable purview (e.g. "California", "Nationwide"); shown when a poll has no single zip. */
    val regionLabel: String? = null,
    /** Ballot measures only: the election they belong to (where they're voted on). */
    val electionId: Long? = null,
    val electionTitle: String? = null,
    /** How many people have responded (public, like the results page's "so far" count). */
    val respondents: Int = 0,
    /** A referendum (V52): a ballot measure with its own area, voted on by itself. */
    val referendum: Boolean = false
)

/** Distinct values that feed the autocomplete datalists on the search form. */
data class SearchSuggestions(
    val titles: List<String>,
    val candidates: List<String>
)

@RestController
@RequestMapping("/api/polls/search")
class PollSearchController(
    private val questionnaires: QuestionnaireRepository,
    private val elections: ElectionRepository,
    private val ballotMeasures: BallotMeasureRepository,
    private val candidates: CandidateRepository,
    private val countyZips: CountyZipsRepository,
    private val counties: CountyRepository,
    private val pollPurviews: PollPurviewRepository,
    private val purviewService: PollPurviewService,
    private val blockService: PollBlockService,
    private val participation: PollParticipationService,
    private val includes: ElectionIncludes,
    private val states: org.kodewerks.pollsystem.repository.StateRepository,
    private val jdbc: org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate
) {

    /** Maps the search-row `type` string back to the block-table enum. */
    private fun kindOf(typeName: String): PollKind = when (typeName) {
        "Questionnaire" -> PollKind.QUESTIONNAIRE
        "Election" -> PollKind.ELECTION
        "BallotMeasure" -> PollKind.BALLOT_MEASURE
        else -> error("Unknown poll type $typeName")
    }

    @GetMapping
    fun search(
        @RequestParam(required = false) title: String?,
        @RequestParam(name = "zipcode", required = false) zipcodes: List<String>?,
        @RequestParam(name = "countyId", required = false) countyIds: List<Long>?,
        @RequestParam(name = "stateId", required = false) stateIds: List<Long>?,
        @RequestParam(required = false) creatorEmail: String?,
        @RequestParam(required = false) candidateName: String?,
        @RequestParam(required = false) type: String?,
        @RequestParam(required = false, defaultValue = "false") includeClosed: Boolean,
        // "Exclude nationwide": leave out polls whose area is the whole country.
        @RequestParam(required = false, defaultValue = "false") excludeNationwide: Boolean = false,
        @org.springframework.security.core.annotation.AuthenticationPrincipal principal: org.kodewerks.pollsystem.security.AppUserDetails? = null
    ): List<PollSearchResult> {
        val now = Instant.now()
        // Creator emails are for admins and supers: everyone else neither sees
        // them nor can filter by one (which would reveal who created what).
        val staff = principal?.user?.access.let {
            it == org.kodewerks.pollsystem.model.AccessLevel.ADMIN || it == org.kodewerks.pollsystem.model.AccessLevel.SUPER
        }
        val creatorEmail = if (staff) creatorEmail else null
        fun shownEmail(email: String) = if (staff) email else null
        val results = mutableListOf<PollSearchResult>()

        // Geo filter resolves to a set of acceptable zipcodes:
        // - one or more zipcode picks → those (the user's explicit
        //   subset).
        // - county only → every zip in that county.
        // - state only → every zip in every county of that state
        //   (the "Any zipcode under this state" case).
        // - none → no geo filter.
        val pickedZips = zipcodes?.filter { it.isNotBlank() }
        val geoFilter: Set<String>? = when {
            !pickedZips.isNullOrEmpty() -> pickedZips.toSet()
            !countyIds.isNullOrEmpty() -> countyZips.findByCountyIdIn(countyIds)
                .map { it.zipcode }
                .toSet()
            !stateIds.isNullOrEmpty() -> {
                val countyIdsInStates = counties.findByStateIdIn(stateIds).map { it.id }
                if (countyIdsInStates.isEmpty()) emptySet()
                else countyZips.findByCountyIdIn(countyIdsInStates).map { it.zipcode }.toSet()
            }
            else -> null
        }

        // A place filter finds the polls INSIDE the picked place, most specific
        // pick wins (decided 2026-10-27), so each narrowing shrinks the list:
        //   - zipcodes: polls for exactly those zipcodes;
        //   - a county: its polls, and polls for zipcodes in it;
        //   - a state: its statewide polls, its counties', and its zipcodes'.
        // A poll covering a bigger area (a state's ballot for a zipcode search, a
        // nationwide poll for any place) isn't listed: pick that bigger place.
        val searchedZips: Set<String> = geoFilter ?: emptySet()
        val zipPicked = !pickedZips.isNullOrEmpty()
        val countyPicked = !zipPicked && !countyIds.isNullOrEmpty()
        val statePicked = !zipPicked && !countyPicked && !stateIds.isNullOrEmpty()
        val searchedCounties: Set<Long> = when {
            countyPicked -> countyIds!!.toSet()
            statePicked -> counties.findByStateIdIn(stateIds!!).map { it.id }.toSet()
            else -> emptySet()
        }
        val searchedStates: Set<Long> = if (statePicked) stateIds!!.toSet() else emptySet()
        // A county search also finds the state's district ballots ("2026 Midterm
        // Washington District 2") for the districts that touch the county
        // (V46 district_counties, decided 2026-11-20). Those ballots keep their
        // statewide area; this is a search aid only. A split county finds each
        // district it touches.
        // Rows belong to an election year (V49): a ballot uses its own year's lines.
        val countyDistricts: Set<Triple<Int, Long, Int>> = if (countyPicked) jdbc.query(
            "SELECT DISTINCT election_year, state_id, district FROM district_counties WHERE county_id IN (:ids)",
            mapOf("ids" to searchedCounties)
        ) { rs, _ -> Triple(rs.getInt("election_year"), rs.getLong("state_id"), rs.getInt("district")) }.toSet() else emptySet()
        // Everything per poll is loaded once for the whole search, not per poll:
        // on prod each query crosses the network, and one-per-poll took 6–50 s
        // (2026-10-26).
        val purviewByPoll = pollPurviews.findAll().groupBy { it.pollType to it.pollId }
        fun rowsOf(kind: PollKind, pollId: Long) = purviewByPoll[kind to pollId].orEmpty()
        val stateNames: Map<Long, String> by lazy { states.findAll().associate { it.id to it.name } }
        val labelCache = HashMap<List<Any?>, String>()
        fun labelOf(rows: List<org.kodewerks.pollsystem.model.PollPurview>) =
            labelCache.getOrPut(rows.map { listOf(it.scopeLevel, it.stateId, it.countyId, it.zipcode) }.sortedBy { it.toString() }) {
                // State purviews (all the midterms) from one list of names; others as before.
                if (rows.isNotEmpty() && rows.all { it.scopeLevel == ScopeLevel.STATE })
                    rows.mapNotNull { it.stateId?.let(stateNames::get) }.distinct().sorted().joinToString(", ")
                else purviewService.regionLabel(rows)
            }
        val zipStateCache = HashMap<String, String>()
        fun stateOfZip(zip: String) = zipStateCache.getOrPut(zip) { lookupState(zip) }
        val includedBy: Map<Long, List<Long>> by lazy { includes.all() }   // only a candidate search needs it
        fun isNationwide(kind: PollKind, pollId: Long): Boolean {
            val rows = purviewByPoll[kind to pollId].orEmpty()
            return rows.isEmpty() || rows.any { it.scopeLevel == ScopeLevel.NATIONAL }   // no declared purview = nationwide
        }
        // Any year, midterm or presidential ("General", V47): "2026 Midterm Washington District 2".
        val districtTitle = Regex("""(\d{4})\s+(?:Midterm|General)\s+(.+?)\s+District\s+(\d+)\s*$""", RegexOption.IGNORE_CASE)
        /** A district ballot of one state whose district touches the searched county. */
        fun districtBallotMatches(electionId: Long, title: String): Boolean {
            if (countyDistricts.isEmpty()) return false
            val m = districtTitle.find(title) ?: return false
            val row = rowsOf(PollKind.ELECTION, electionId).singleOrNull() ?: return false
            if (row.scopeLevel != ScopeLevel.STATE) return false
            val stateId = row.stateId ?: return false
            if (!stateNames[stateId].equals(m.groupValues[2], ignoreCase = true)) return false
            return Triple(m.groupValues[1].toInt(), stateId, m.groupValues[3].toInt()) in countyDistricts
        }
        fun purviewIncludesSearch(kind: PollKind, pollId: Long): Boolean {
            val rows = purviewByPoll[kind to pollId].orEmpty()
            return rows.any { r ->   // no rows = nationwide: inside no single place
                when (r.scopeLevel) {
                    ScopeLevel.NATIONAL -> false
                    ScopeLevel.ZIP -> r.zipcode in searchedZips
                    ScopeLevel.COUNTY -> r.countyId in searchedCounties
                    ScopeLevel.STATE -> r.stateId in searchedStates
                }
            }
        }

        val titleQuery = title?.takeIf { it.isNotBlank() }
        val candidateQuery = candidateName?.takeIf { it.isNotBlank() }

        // Elections whose candidate roster matches the candidate-name filter.
        val electionsWithCandidate: Set<Long> = if (candidateQuery != null) {
            candidates.findByNameContainingIgnoreCase(candidateQuery)
                .map { it.election.id }
                .toSet()
        } else emptySet()

        /**
         * Title and candidate name are OR-combined: a poll matches if either
         * hits. A blank field drops out of the OR rather than matching all.
         * (Type and zipcode are applied separately as AND constraints.)
         */
        fun textMatch(titleHit: Boolean, candidateHit: Boolean): Boolean = when {
            titleQuery == null && candidateQuery == null -> true
            titleQuery != null && candidateQuery != null -> titleHit || candidateHit
            titleQuery != null -> titleHit
            else -> candidateHit
        }

        if (type == null || type.equals("Questionnaire", ignoreCase = true)) {
            val pool = questionnaires.findActive(now) +
                if (includeClosed) questionnaires.findExpiredQuestionnaires(now) else emptyList()
            for (q in pool) {
                // Questionnaires have no candidates, so only the title can hit.
                if (!textMatch(titleHit = titleHit(q.title, titleQuery), candidateHit = false)) continue
                if (!matches(q.creator.email, creatorEmail)) continue
                if (geoFilter != null && !purviewIncludesSearch(PollKind.QUESTIONNAIRE, q.id)) continue
                if (excludeNationwide && isNationwide(PollKind.QUESTIONNAIRE, q.id)) continue
                val qRows = rowsOf(PollKind.QUESTIONNAIRE, q.id)
                val zipStates = purviewService.zipcodesOf(qRows)
                    .map { ZipState(it, stateOfZip(it)) }
                    .sortedBy { it.code }
                results += PollSearchResult(
                    id = q.id,
                    type = "Questionnaire",
                    title = q.title,
                    creatorEmail = shownEmail(q.creator.email),
                    closeDate = q.closeDate,
                    zipcodes = zipStates,
                    regionLabel = labelOf(qRows)
                )
            }
        }

        if (type == null || type.equals("Election", ignoreCase = true)) {
            val pool = elections.findActive(now) +
                if (includeClosed) elections.findExpiredElections(now) else emptyList()
            // An election included on a published ballot (e.g. a state's statewide
            // races, on every district's ballot) isn't listed on its own; a search
            // for one of its candidates finds the ballots that include it (V37).
            val onBallots = includes.includedByPublished()
            for (e in pool) {
                if (e.id in onBallots) continue
                if (!textMatch(
                        titleHit = titleHit(e.title, titleQuery),
                        candidateHit = e.id in electionsWithCandidate || (electionsWithCandidate.isNotEmpty() &&
                            includedBy[e.id].orEmpty().any { it in electionsWithCandidate })
                    )
                ) continue
                if (!matches(e.creator.email, creatorEmail)) continue
                if (geoFilter != null && !purviewIncludesSearch(PollKind.ELECTION, e.id) &&
                    !districtBallotMatches(e.id, e.title)) continue
                if (excludeNationwide && isNationwide(PollKind.ELECTION, e.id)) continue
                results += PollSearchResult(
                    id = e.id,
                    type = "Election",
                    title = e.title,
                    creatorEmail = shownEmail(e.creator.email),
                    closeDate = e.closeDate,
                    zipcodes = listOfNotNull(e.zipcode?.let { ZipState(it, stateOfZip(it)) }),
                    regionLabel = labelOf(rowsOf(PollKind.ELECTION, e.id))
                )
            }
        }

        // Type "BallotMeasure" is election measures only; "Referendum" only
        // referendums (2026-12-05). Both come back as type "BallotMeasure".
        val wantMeasures = type == null || type.equals("BallotMeasure", ignoreCase = true)
        val wantReferendums = type == null || type.equals("Referendum", ignoreCase = true)
        if (wantMeasures || wantReferendums) {
            val pool = ballotMeasures.findActive(now) +
                if (includeClosed) ballotMeasures.findExpiredBallotMeasures(now) else emptyList()
            for (bm in pool) {
                if (if (bm.isReferendum) !wantReferendums else !wantMeasures) continue
                // Ballot measures have no candidates, so only the title can hit.
                if (!textMatch(titleHit = titleHit(bm.title, titleQuery), candidateHit = false)) continue
                if (!matches(bm.creator.email, creatorEmail)) continue
                val election = bm.election
                val zip = election?.zipcode
                // Ballot measures inherit their election's purview; a referendum (V52) has its own.
                val (areaKind, areaId) = if (election != null) PollKind.ELECTION to election.id else PollKind.BALLOT_MEASURE to bm.id
                if (geoFilter != null && !purviewIncludesSearch(areaKind, areaId)) continue
                if (excludeNationwide && isNationwide(areaKind, areaId)) continue
                results += PollSearchResult(
                    id = bm.id,
                    type = "BallotMeasure",
                    title = bm.title,
                    creatorEmail = shownEmail(bm.creator.email),
                    closeDate = bm.closeDate,
                    zipcodes = listOfNotNull(zip?.let { ZipState(it, stateOfZip(it)) }),
                    regionLabel = labelOf(rowsOf(areaKind, areaId)),
                    electionId = election?.id,
                    electionTitle = election?.title,
                    referendum = bm.isReferendum
                )
            }
        }

        // Hide polls admins have blocked: everywhere, or in every searched zip.
        val visible = blockService.filterUnblocked(
            results,
            type = { kindOf(it.type) },
            id = { it.id },
            searchedZips = geoFilter
        )

        // Active polls (no closeDate or future) first, sorted by closeDate
        // ascending; closed polls last, sorted by closeDate descending so the
        // most-recently-closed appears at the top of the closed section.
        val respondentCounts = participation.respondentCounts()
        return visible.map { it.copy(respondents = respondentCounts[kindOf(it.type) to it.id] ?: 0) }.sortedWith(
            compareBy<PollSearchResult>(
                { if (it.closeDate != null && !it.closeDate.isAfter(now)) 1 else 0 },
                { if (it.closeDate != null && !it.closeDate.isAfter(now)) -it.closeDate.toEpochMilli() else (it.closeDate?.toEpochMilli() ?: Long.MAX_VALUE) },
                { it.title }
            )
        )
    }

    /**
     * Feeds the autocomplete datalists on the search form: distinct titles
     * drawn from currently-active polls, plus candidate names drawn from
     * every election (active or not). Including past elections lets the
     * user retype a name they remember from a closed race without having
     * to know whether that race is still open.
     */
    @GetMapping("/suggestions")
    fun suggestions(): SearchSuggestions {
        val now = Instant.now()
        val activeQuestionnaires = questionnaires.findActive(now)
        val onBallots = includes.includedByPublished()
        val activeElections = elections.findActive(now).filterNot { it.id in onBallots }
        val activeBallotMeasures = ballotMeasures.findActive(now)

        val titles = (
            activeQuestionnaires.map { it.title } +
                activeElections.map { it.title } +
                activeBallotMeasures.map { it.title }
            ).distinct().sorted()

        val candidateNames = candidates.findAll()
            .map { it.name }
            .distinct()
            .sorted()

        return SearchSuggestions(titles, candidateNames)
    }

    /**
     * Resolves a 5-digit zip to its state initial via the seeded county_zips
     * table. Returns "??" if no match — shouldn't happen for any poll that
     * was created through our forms, but the column is non-null in the DTO.
     */
    private fun lookupState(zip: String): String =
        countyZips.findByZipcode(zip).firstOrNull()?.county?.state?.initial ?: "??"

    private fun matches(field: String, query: String?): Boolean =
        query.isNullOrBlank() || field.contains(query, ignoreCase = true)

    /** A title hit requires a non-blank query; a blank query is not a hit. */
    private fun titleHit(title: String, query: String?): Boolean =
        query != null && title.contains(query, ignoreCase = true)
}
