package org.kodewerks.pollsystem.poll

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.kodewerks.pollsystem.AbstractIntegrationTest
import org.kodewerks.pollsystem.TestFixtures
import org.kodewerks.pollsystem.model.AccessLevel
import org.kodewerks.pollsystem.model.ScopeLevel
import org.kodewerks.pollsystem.repository.CandidateRepository
import org.kodewerks.pollsystem.security.AppUserDetails
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.test.context.TestPropertySource
import java.time.LocalDate

/** The folding rule on its own (decided 2026-12-04): minimum g = 4. */
class RespondentMapFoldTest {
    private fun p(st: String, county: String) = Place(st, "S$st", "State $st", st + county, "County $county")
    private fun many(n: Int, place: Place?) = List(n) { place }

    @Test
    fun `a county under the minimum folds into its state, and a state under it folds into not shown`() {
        val r = RespondentMapFold.fold(many(5, p("06", "037")) + many(2, p("06", "075")) + many(4, p("53", "073")) + many(4, p("41", "051")), 4, raw = false)
        val ca = r.states.single { it.fips == "06" }
        assertThat(ca.count).isEqualTo(7)
        // 7 - 5 shown = 2 would give away San Francisco's 2: Los Angeles folds too.
        assertThat(ca.counties).isEmpty()
        assertThat(r.states.single { it.fips == "53" }.counties.map { it.fips to it.count }).containsExactly("53073" to 4)
        assertThat(r.notShown).isEqualTo(0)

        val small = RespondentMapFold.fold(many(4, p("53", "073")) + many(4, p("41", "051")) + many(3, p("16", "001")), 4, raw = false)
        // Idaho's 3 can't show; 3 not shown would stand alone, so the smallest shown state folds too.
        assertThat(small.notShown).isEqualTo(7)
        assertThat(small.states.map { it.fips }).containsExactly("53")
    }

    @Test
    fun `counties at the minimum show, a remainder at or over it is fine, and no zipcode counts as not shown`() {
        val r = RespondentMapFold.fold(many(5, p("06", "037")) + many(4, p("06", "075")) + many(4, p("06", "073")) + many(4, null), 4, raw = false)
        assertThat(r.states.single().counties.map { it.fips }).containsExactly("06037", "06073", "06075")
        assertThat(r.notShown).isEqualTo(4)
        val rest = RespondentMapFold.fold(many(5, p("06", "037")) + many(2, p("06", "075")) + many(2, p("06", "073")), 4, raw = false)
        assertThat(rest.states.single().counties.map { it.fips to it.count }).containsExactly("06037" to 5)   // 4 left over: fine
    }

    @Test
    fun `votes follow the folding, place by place`() {
        val places = many(4, p("06", "037")) + many(2, p("06", "075"))
        val votes = List(4) { intArrayOf(1, 0) } + List(2) { intArrayOf(0, 1) }
        val r = RespondentMapFold.fold(places, 4, raw = false, votes, options = 2)
        // San Francisco's 2 would stand alone, so Los Angeles folds too: only the state's votes show.
        assertThat(r.states.single().votes).containsExactly(4, 2)
        assertThat(r.states.single().counties).isEmpty()
    }

    @Test
    fun `a super sees every place with its exact count`() {
        val r = RespondentMapFold.fold(many(1, p("06", "075")) + many(1, p("16", "001")) + many(1, null), 4, raw = true)
        assertThat(r.states.map { it.fips to it.count }).containsExactly("06" to 1, "16" to 1)
        assertThat(r.notShown).isEqualTo(1)
    }
}

/** The endpoint, with the results' own answers, filters and minimum (k = 1, minimum 4, as at launch). */
@TestPropertySource(properties = ["app.results.k-anonymity-threshold=1", "app.results.group-minimum=4"])
class RespondentMapTest : AbstractIntegrationTest() {

    @Autowired private lateinit var service: ElectionService
    @Autowired private lateinit var votes: ElectionResponseController
    @Autowired private lateinit var map: RespondentMapController
    @Autowired private lateinit var candidates: CandidateRepository
    @Autowired private lateinit var fixtures: TestFixtures

    @Test
    fun `respondents by state and county, folded under the minimum, per purview group, raw for a super`() {
        val c = fixtures.createUser(access = AccessLevel.CREATOR, emailPrefix = "rmap")
        val e = service.saveDraft(c, ElectionDraftRequest(
            pollTypeId = 1L, title = "Respondent map", date = LocalDate.now().plusDays(10), scopeLevel = ScopeLevel.STATE,
            regionIds = listOf(5L), candidates = listOf(CandidateInput("A", "Ind", "Governor"), CandidateInput("B", "Ind", "Governor"))
        )).id                                                   // state 5 = California
        service.publish(e, c, confirmed = true)
        val cs = candidates.findByElectionId(e)
        fun vote(zip: String, n: Int) = repeat(n) {
            val v = fixtures.createUser(zipcode = zip, emailPrefix = "rmap-v")
            votes.submit(AppUserDetails(v), e, SubmitElectionResponsesRequest(cs.mapIndexed { i, x -> CandidateAnswerInput(x.id, i == 0) }))
        }
        vote("90001", 5)   // Los Angeles County (06037)
        vote("94110", 4)   // San Francisco (06075)
        vote("92101", 1)   // San Diego (06073)
        vote("98225", 4)   // Whatcom, WA (53073): outside the poll's area

        val all = map.map("elections", e)
        assertThat(all.mode).isEqualTo("STEPPED")
        assertThat(all.respondents).isEqualTo(14)
        assertThat(all.focusStates).containsExactly("06")
        val ca = all.states.single { it.initial == "CA" }
        assertThat(ca.count).isEqualTo(10)
        // San Diego's 1 folds into California; 10 - 5 - 4 would leave it alone, so San Francisco folds too.
        assertThat(ca.counties.map { it.fips to it.count }).containsExactly("06037" to 5)
        assertThat(all.states.single { it.initial == "WA" }.counties.map { it.fips to it.count }).containsExactly("53073" to 4)
        assertThat(all.notShown).isEqualTo(0)

        val outside = map.map("elections", e, withinPurview = false)
        assertThat(outside.respondents).isEqualTo(4)
        assertThat(outside.states.map { it.initial }).containsExactly("WA")

        val within = map.map("elections", e, outsidePurview = false)
        assertThat(within.states.map { it.initial }).containsExactly("CA")

        val sup = AppUserDetails(fixtures.createUser(access = AccessLevel.SUPER, emailPrefix = "rmap-s"))
        val live = map.map("elections", e, principal = sup)
        assertThat(live.mode).isEqualTo("LIVE")
        assertThat(live.states.single { it.initial == "CA" }.counties.map { it.fips to it.count })
            .containsExactly("06037" to 5, "06073" to 1, "06075" to 4)
    }

    @Test
    fun `each place's votes by party, for the race picked, folded like the counts`() {
        val c = fixtures.createUser(access = AccessLevel.CREATOR, emailPrefix = "rmap3")
        val e = service.saveDraft(c, ElectionDraftRequest(
            pollTypeId = 1L, title = "Respondent map votes", date = LocalDate.now().plusDays(10), scopeLevel = ScopeLevel.NATIONAL,
            candidates = listOf(CandidateInput("A", "Democratic", "Governor"), CandidateInput("B", "Republican", "Governor"),
                CandidateInput("C", "Democratic", "Senator"), CandidateInput("D", "Republican", "Senator"))
        )).id
        service.publish(e, c, confirmed = true)
        val cs = candidates.findByElectionId(e).associateBy { it.name }
        fun vote(zip: String, n: Int, picks: Set<String>) = repeat(n) {
            val v = fixtures.createUser(zipcode = zip, emailPrefix = "rmap3-v")
            votes.submit(AppUserDetails(v), e, SubmitElectionResponsesRequest(cs.values.map { CandidateAnswerInput(it.id, it.name in picks) }))
        }
        vote("90001", 5, setOf("A", "D"))   // Los Angeles: Democratic governor, Republican senator
        vote("98225", 4, setOf("B", "C"))   // Whatcom: the other way round
        vote("92101", 4, setOf("A", "C"))   // San Diego: Democratic both

        val gov = map.map("elections", e)
        assertThat(gov.choices.map { it.label }).containsExactly("Governor", "Senator")
        assertThat(gov.choice).isEqualTo(cs.getValue("A").office.id)
        assertThat(gov.options).containsExactly("Democratic", "Republican")
        val ca = gov.states.single { it.initial == "CA" }
        assertThat(ca.votes).containsExactly(9, 0)
        assertThat(ca.counties.map { it.fips to it.votes }).containsExactly("06037" to listOf(5, 0), "06073" to listOf(4, 0))
        assertThat(gov.states.single { it.initial == "WA" }.votes).containsExactly(0, 4)

        val sen = map.map("elections", e, race = cs.getValue("C").office.id)
        assertThat(sen.choice).isEqualTo(cs.getValue("C").office.id)
        assertThat(sen.states.single { it.initial == "CA" }.votes).containsExactly(4, 5)
        assertThat(sen.states.single { it.initial == "WA" }.counties.single().votes).containsExactly(4, 0)
    }

    @Test
    fun `a group under the minimum is suppressed, as on the results page`() {
        val c = fixtures.createUser(access = AccessLevel.CREATOR, emailPrefix = "rmap2")
        val e = service.saveDraft(c, ElectionDraftRequest(
            pollTypeId = 1L, title = "Respondent map small", date = LocalDate.now().plusDays(10), scopeLevel = ScopeLevel.STATE,
            regionIds = listOf(5L), candidates = listOf(CandidateInput("A", "Ind", "Governor"))
        )).id
        service.publish(e, c, confirmed = true)
        val cs = candidates.findByElectionId(e)
        val v = fixtures.createUser(zipcode = "98225", emailPrefix = "rmap2-v")
        votes.submit(AppUserDetails(v), e, SubmitElectionResponsesRequest(cs.map { CandidateAnswerInput(it.id, true) }))
        assertThat(map.map("elections", e, withinPurview = false).mode).isEqualTo("SUPPRESSED")
        val all = map.map("elections", e)
        assertThat(all.states).isEmpty()          // 1 respondent: no bubble anywhere
        assertThat(all.notShown).isEqualTo(1)
    }
}
