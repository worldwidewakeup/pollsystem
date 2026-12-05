package org.kodewerks.pollsystem.poll

import org.kodewerks.pollsystem.model.BallotMeasure
import org.kodewerks.pollsystem.model.PollStatus
import org.kodewerks.pollsystem.security.AppUserDetails
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Size
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.security.core.annotation.AuthenticationPrincipal
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.PutMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import java.time.Instant
import java.time.LocalDate

data class BallotMeasureDraftRequest(
    val pollTypeId: Long,
    /** A ballot measure's election (required); a referendum's optional "Parent Election", which copies it there. */
    val electionId: Long? = null,
    @field:NotBlank @field:Size(max = 500) val title: String,
    @field:NotBlank val summary: String,
    val effectiveDate: LocalDate,
    val closeDate: Instant? = null,
    /** A referendum's own area (V52): NATIONAL, STATE or COUNTY, with the states' or counties' ids. */
    val scopeLevel: org.kodewerks.pollsystem.model.ScopeLevel? = null,
    val regionIds: List<Long>? = null
)

/** A ballot measure copied from a referendum, as the referendum's page lists it. */
data class MeasureCopyDto(val id: Long, val electionId: Long, val electionTitle: String, val status: PollStatus)

data class BallotMeasureDto(
    val id: Long,
    val pollTypeId: Long,
    val creatorId: Long,
    /** Null for a referendum (V52). */
    val electionId: Long?,
    val electionTitle: String?,
    val title: String,
    val summary: String,
    val effectiveDate: LocalDate,
    /** Inherited from the parent election; null now that elections use a coarse purview. */
    val zipcode: String?,
    val status: PollStatus,
    val closeDate: Instant?,
    val dateCreated: Instant,
    val lastUpdated: Instant,
    /** A referendum (poll type 4): its own area, voted on by itself. */
    val referendum: Boolean = false,
    /** A referendum's area, for the edit form: NATIONAL, STATE or COUNTY and the ids (plus the counties' states). */
    val scopeLevel: org.kodewerks.pollsystem.model.ScopeLevel? = null,
    val regionIds: List<Long> = emptyList(),
    val regionStateIds: List<Long> = emptyList(),
    /** A copy: the referendum it came from. */
    val copiedFromId: Long? = null,
    val copiedFromTitle: String? = null,
    /** A referendum: the ballot measures copied from it. */
    val copies: List<MeasureCopyDto> = emptyList(),
    /** A referendum's area, for people: "Nationwide", "Washington", "Whatcom (WA), Skagit (WA)". */
    val areaLabel: String? = null
) {
    companion object {
        fun from(b: BallotMeasure) = BallotMeasureDto(
            id = b.id,
            pollTypeId = b.pollType.id,
            creatorId = b.creator.id,
            electionId = b.election?.id,
            electionTitle = b.election?.title,
            title = b.title,
            summary = b.summary,
            effectiveDate = b.effectiveDate,
            zipcode = b.election?.zipcode,
            status = b.status,
            closeDate = b.closeDate,
            dateCreated = b.dateCreated,
            lastUpdated = b.lastUpdated,
            referendum = b.isReferendum,
            copiedFromId = b.copiedFromId
        )
    }
}

@RestController
@RequestMapping("/api/polls/ballot-measures")
class BallotMeasureController(
    private val service: BallotMeasureService,
    private val measures: org.kodewerks.pollsystem.repository.BallotMeasureRepository,
    private val blocks: PollBlockService,
    private val ballotResponses: org.kodewerks.pollsystem.repository.BallotResponseRepository,
    private val badWords: org.kodewerks.pollsystem.moderation.BadWords,
    private val purviews: PollPurviewService
) {
    /** The full view of one measure: a referendum's area and copies, a copy's referendum. */
    private fun detailed(b: BallotMeasure): BallotMeasureDto {
        val base = BallotMeasureDto.from(b)
        if (b.isReferendum) {
            val rows = purviews.purviewOf(org.kodewerks.pollsystem.model.PollKind.BALLOT_MEASURE, b.id)
            return base.copy(
                scopeLevel = purviews.scopeLevelOf(rows),
                regionIds = purviews.regionIdsOf(rows),
                regionStateIds = purviews.regionStateIdsOf(rows),
                areaLabel = purviews.regionLabel(rows),
                copies = measures.findByCopiedFromId(b.id).sortedBy { it.id }.mapNotNull { c ->
                    c.election?.let { MeasureCopyDto(c.id, it.id, it.title, c.status) }
                }
            )
        }
        return b.copiedFromId?.let { rid -> base.copy(copiedFromTitle = measures.findById(rid).map { it.title }.orElse(null)) } ?: base
    }

    /**
     * An election's ballot measures. Its creator gets all of them (the edit
     * form lists drafts too); everyone else only the published, still-open
     * ones not switched off where they live (the election's voting page).
     */
    @GetMapping
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    fun forElection(
        @AuthenticationPrincipal principal: AppUserDetails,
        @RequestParam electionId: Long,
        // Reviewing a past ballot ("View past ballots"): also the measures you
        // answered, open or not.
        @RequestParam(required = false, defaultValue = "false") review: Boolean = false
    ): List<BallotMeasureDto> {
        val all = measures.findByElectionId(electionId).sortedBy { it.id }
        if (all.isNotEmpty() && all.first().election?.creator?.id == principal.user.id) return all.map(BallotMeasureDto::from)
        val now = Instant.now()
        val answered = if (review) all.filter { ballotResponses.findByUserIdAndMeasureId(principal.user.id, it.id) != null }.map { it.id }.toSet()
                       else emptySet()
        return all.filter {
            it.id in answered ||
            it.status == PollStatus.PUBLISHED &&
                (it.closeDate == null || it.closeDate.isAfter(now)) &&
                !blocks.isBlockedFor(org.kodewerks.pollsystem.model.PollKind.BALLOT_MEASURE, it.id, principal.user.zipcode)
        }.map(BallotMeasureDto::from)
    }

    @PostMapping
    fun saveDraft(
        @AuthenticationPrincipal principal: AppUserDetails,
        @Valid @RequestBody body: BallotMeasureDraftRequest
    ): ResponseEntity<BallotMeasureDto> {
        // The summary is often official ballot language: the page asks, the server doesn't refuse it.
        badWords.requireClean("the title" to body.title)
        val saved = service.saveDraft(principal.user, body)
        return ResponseEntity.status(HttpStatus.CREATED).body(detailed(saved))
    }

    @PutMapping("/{id}")
    fun update(
        @AuthenticationPrincipal principal: AppUserDetails,
        @PathVariable id: Long,
        @Valid @RequestBody body: BallotMeasureDraftRequest
    ): BallotMeasureDto {
        badWords.requireClean("the title" to body.title)
        return detailed(service.update(id, principal.user, body))
    }

    @PostMapping("/{id}/publish")
    fun publish(
        @AuthenticationPrincipal principal: AppUserDetails,
        @PathVariable id: Long,
        @RequestParam(defaultValue = "false") confirmed: Boolean
    ): BallotMeasureDto = BallotMeasureDto.from(service.publish(id, principal.user, confirmed))

    @GetMapping("/{id}")
    @org.springframework.transaction.annotation.Transactional(readOnly = true)
    fun get(@PathVariable id: Long): BallotMeasureDto = detailed(service.get(id))

    /** Copy a referendum onto one of your elections as a draft ballot measure (V52). */
    @PostMapping("/{id}/copy-to-election")
    fun copyToElection(
        @AuthenticationPrincipal principal: AppUserDetails,
        @PathVariable id: Long,
        @RequestParam electionId: Long
    ): ResponseEntity<BallotMeasureDto> =
        ResponseEntity.status(HttpStatus.CREATED).body(detailed(service.copyToElection(id, electionId, principal.user)))
}
