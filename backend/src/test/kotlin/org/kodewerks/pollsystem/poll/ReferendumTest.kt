package org.kodewerks.pollsystem.poll

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.kodewerks.pollsystem.AbstractIntegrationTest
import org.kodewerks.pollsystem.TestFixtures
import org.kodewerks.pollsystem.model.AccessLevel
import org.kodewerks.pollsystem.model.PollEventType
import org.kodewerks.pollsystem.model.PollKind
import org.kodewerks.pollsystem.model.PollStatus
import org.kodewerks.pollsystem.model.RoleAssignment
import org.kodewerks.pollsystem.model.ScopeLevel
import org.kodewerks.pollsystem.model.User
import org.kodewerks.pollsystem.repository.CountyRepository
import org.kodewerks.pollsystem.repository.PollEventRepository
import org.kodewerks.pollsystem.repository.PollTypeRepository
import org.kodewerks.pollsystem.repository.RoleAssignmentRepository
import org.kodewerks.pollsystem.security.AppUserDetails
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Referendum (poll type 4, V52, decided 2026-12-05). */
class ReferendumTest : AbstractIntegrationTest() {

    @Autowired private lateinit var elections: ElectionService
    @Autowired private lateinit var measures: BallotMeasureService
    @Autowired private lateinit var measureApi: BallotMeasureController
    @Autowired private lateinit var votes: BallotMeasureResponseController
    @Autowired private lateinit var purviews: PollPurviewService
    @Autowired private lateinit var search: PollSearchController
    @Autowired private lateinit var fixtures: TestFixtures
    @Autowired private lateinit var counties: CountyRepository
    @Autowired private lateinit var pollTypes: PollTypeRepository
    @Autowired private lateinit var grants: RoleAssignmentRepository
    @Autowired private lateinit var events: PollEventRepository
    @Autowired private lateinit var states: org.kodewerks.pollsystem.repository.StateRepository

    private val wa = 48L
    private fun waCounty(name: String) = counties.findByStateIdIn(listOf(wa)).first { it.name == name }.id
    private val close get() = Instant.now().plus(30, ChronoUnit.DAYS)

    private fun referendum(c: User, title: String, scope: ScopeLevel, regions: List<Long> = emptyList(), electionId: Long? = null) =
        measures.saveDraft(c, BallotMeasureDraftRequest(
            pollTypeId = 4L, electionId = electionId, title = title, summary = "Shall the county …?",
            effectiveDate = LocalDate.now().plusDays(60), closeDate = close, scopeLevel = scope, regionIds = regions))

    private fun election(c: User) = elections.saveDraft(c, ElectionDraftRequest(
        pollTypeId = 1L, title = "Statewide ballot", date = LocalDate.now().plusDays(20), scopeLevel = ScopeLevel.STATE,
        regionIds = listOf(wa), candidates = listOf(CandidateInput("A", "Ind", "Governor")), closeDate = close.plus(5, ChronoUnit.DAYS)))

    private fun vote(id: Long, zip: String, yes: Boolean = true) =
        votes.submit(AppUserDetails(fixtures.createUser(zipcode = zip, emailPrefix = "ref-v")), id, SubmitBallotResponseRequest(yes))

    @Test
    fun `a referendum has its own area, publishes by itself, and only residents can vote`() {
        // The creator lives in Los Angeles: a creator needn't live in the referendum's area (2026-12-05).
        val c = fixtures.createUser(access = AccessLevel.CREATOR, emailPrefix = "ref-c", zipcode = "90001")
        val r = referendum(c, "Whatcom and Skagit parks levy", ScopeLevel.COUNTY, listOf(waCounty("Whatcom"), waCounty("Skagit")))
        assertThat(r.election).isNull()
        assertThat(r.isReferendum).isTrue()
        assertThat(purviews.purviewOf(PollKind.BALLOT_MEASURE, r.id).map { it.countyId }).containsExactlyInAnyOrder(waCounty("Whatcom"), waCounty("Skagit"))

        measures.publish(r.id, c, confirmed = true)
        vote(r.id, "98225")                                      // Bellingham, Whatcom: inside
        assertThatThrownBy { vote(r.id, "90001") }               // Los Angeles: outside
            .isInstanceOfSatisfying(ResponseStatusException::class.java) { assertThat(it.statusCode.value()).isEqualTo(403) }

        // A county search finds it; the search marks it a referendum.
        val found = search.search(null, null, listOf(waCounty("Whatcom")), null, null, null, "Referendum", false).single { it.id == r.id }
        // The Type filter: "Ballot Measure" is election measures only (2026-12-05).
        assertThat(search.search(null, null, listOf(waCounty("Whatcom")), null, null, null, "BallotMeasure", false).map { it.id }).doesNotContain(r.id)
        assertThat(search.search(null, null, listOf(waCounty("Whatcom")), null, null, null, null, false).map { it.id }).contains(r.id)
        assertThat(found.referendum).isTrue()
        assertThat(found.electionId).isNull()

        // Nationwide: anyone can vote.
        val n = referendum(c, "National question", ScopeLevel.NATIONAL)
        measures.publish(n.id, c, confirmed = true)
        vote(n.id, "90001")
    }

    @Test
    fun `copying onto an election makes a draft ballot measure with no votes, once per election`() {
        val c = fixtures.createUser(access = AccessLevel.CREATOR, emailPrefix = "ref-copy")
        val r = referendum(c, "Whatcom bridge bond", ScopeLevel.COUNTY, listOf(waCounty("Whatcom")))
        measures.publish(r.id, c, confirmed = true)
        repeat(3) { vote(r.id, "98225") }
        val e = election(c)

        val copy = measures.copyToElection(r.id, e.id, c)
        assertThat(copy.isReferendum).isFalse()
        assertThat(copy.election!!.id).isEqualTo(e.id)
        assertThat(copy.status).isEqualTo(PollStatus.DRAFT)
        assertThat(copy.title).isEqualTo(r.title)
        assertThat(copy.copiedFromId).isEqualTo(r.id)
        assertThat(copy.closeDate).isEqualTo(e.closeDate)
        // The copy takes the election's (statewide) area; the referendum keeps its county.
        assertThat(purviews.purviewOf(PollKind.BALLOT_MEASURE, copy.id).map { it.stateId }).containsExactly(wa)

        assertThatThrownBy { measures.copyToElection(r.id, e.id, c) }
            .isInstanceOfSatisfying(ResponseStatusException::class.java) { assertThat(it.statusCode.value()).isEqualTo(409) }

        // Each points at the other; both histories say so.
        val dto = measureApi.get(r.id)
        assertThat(dto.copies.map { it.electionId }).containsExactly(e.id)
        assertThat(measureApi.get(copy.id).copiedFromTitle).isEqualTo(r.title)
        assertThat(events.findByPollTypeAndPollIdOrderByIdDesc(PollKind.BALLOT_MEASURE, r.id).first().details).contains("Statewide ballot")
        assertThat(events.findByPollTypeAndPollIdOrderByIdDesc(PollKind.BALLOT_MEASURE, copy.id).first().event).isEqualTo(PollEventType.EDITED)

        // Someone else's election: refused.
        val other = election(fixtures.createUser(access = AccessLevel.CREATOR, emailPrefix = "ref-other"))
        assertThatThrownBy { measures.copyToElection(r.id, other.id, c) }.isInstanceOf(ResponseStatusException::class.java)
    }

    @Test
    fun `the Parent Election field copies at creation, and a ballot measure still needs an election`() {
        val c = fixtures.createUser(access = AccessLevel.CREATOR, emailPrefix = "ref-parent")
        val e = election(c)
        val r = referendum(c, "Library levy", ScopeLevel.STATE, listOf(wa), electionId = e.id)
        assertThat(r.election).isNull()
        assertThat(measureApi.get(r.id).copies.single().electionId).isEqualTo(e.id)
        assertThat(measureApi.get(r.id).areaLabel).isEqualTo("Washington")
        // Saving again with the same Parent Election doesn't copy twice.
        measures.update(r.id, c, BallotMeasureDraftRequest(pollTypeId = 4L, electionId = e.id, title = "Library levy, revised",
            summary = "s", effectiveDate = LocalDate.now().plusDays(60), closeDate = close, scopeLevel = ScopeLevel.STATE, regionIds = listOf(wa)))
        assertThat(measureApi.get(r.id).copies).hasSize(1)

        assertThatThrownBy {
            measures.saveDraft(c, BallotMeasureDraftRequest(pollTypeId = 3L, electionId = null, title = "No election",
                summary = "s", effectiveDate = LocalDate.now().plusDays(60), closeDate = close))
        }.isInstanceOfSatisfying(ResponseStatusException::class.java) { assertThat(it.statusCode.value()).isEqualTo(400) }
        assertThatThrownBy { referendum(c, "Zip area", ScopeLevel.ZIP, emptyList()) }.isInstanceOf(ResponseStatusException::class.java)
    }

    @Test
    fun `a Ballot Measure grant covers referendums, an Election-only grant doesn't`() {
        fun creatorWith(typeId: Long): User {
            val u = fixtures.createUser(access = AccessLevel.CREATOR, emailPrefix = "ref-grant", nationwideCreatorGrant = false)
            grants.save(RoleAssignment(user = u, role = AccessLevel.CREATOR, scopeLevel = ScopeLevel.NATIONAL, enabled = true,
                pollType = pollTypes.findById(typeId).get()))
            return u
        }
        val bm = creatorWith(3L)
        referendum(bm, "Covered", ScopeLevel.STATE, listOf(wa))
        // Outside the grant: the message says what's covered and what isn't.
        val co = fixtures.createUser(access = AccessLevel.CREATOR, emailPrefix = "ref-co", nationwideCreatorGrant = false)
        grants.save(RoleAssignment(user = co, role = AccessLevel.CREATOR, scopeLevel = ScopeLevel.STATE, enabled = true,
            state = states.findByInitial("CO"), pollType = pollTypes.findById(3L).get()))
        assertThatThrownBy { referendum(co, "Whatcom", ScopeLevel.COUNTY, listOf(waCounty("Whatcom"))) }
            .isInstanceOfSatisfying(ResponseStatusException::class.java) {
                assertThat(it.reason).isEqualTo("Your creator access covers Colorado. It doesn't cover Whatcom (WA).")
            }
        assertThatThrownBy { referendum(creatorWith(1L), "Not covered", ScopeLevel.STATE, listOf(wa)) }
            .isInstanceOfSatisfying(ResponseStatusException::class.java) { assertThat(it.statusCode.value()).isEqualTo(403) }
    }
}
