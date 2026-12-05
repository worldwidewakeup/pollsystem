package org.kodewerks.pollsystem.poll

import org.kodewerks.pollsystem.model.PollEventType
import org.kodewerks.pollsystem.model.ScopeLevel
import org.kodewerks.pollsystem.model.Election
import org.kodewerks.pollsystem.model.PollType
import org.kodewerks.pollsystem.model.BallotMeasure
import org.kodewerks.pollsystem.model.PollKind
import org.kodewerks.pollsystem.model.PollStatus
import org.kodewerks.pollsystem.model.User
import org.kodewerks.pollsystem.repository.BallotMeasureRepository
import org.kodewerks.pollsystem.repository.BallotResponseRepository
import org.kodewerks.pollsystem.repository.ElectionRepository
import org.kodewerks.pollsystem.repository.PollTypeRepository
import org.springframework.http.HttpStatus
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import org.springframework.web.server.ResponseStatusException
import java.time.Instant
import java.time.temporal.ChronoUnit

@Service
class BallotMeasureService(
    private val measures: BallotMeasureRepository,
    private val ballotResponses: BallotResponseRepository,
    private val elections: ElectionRepository,
    private val pollTypes: PollTypeRepository,
    private val purviews: PollPurviewService,
    private val grants: CreatorGrantGuard,
    private val history: PollHistoryService
) {

    @Transactional
    fun saveDraft(creator: User, dto: BallotMeasureDraftRequest): BallotMeasure {
        requireCreator(creator)
        val pt = pollTypeOf(dto)
        if (pt.id == BallotMeasure.REFERENDUM_TYPE_ID) return saveReferendum(creator, pt, dto, null)
        val election = ownElection(dto.electionId ?: throw bad("Choose the election this ballot measure belongs to"), creator)
        // A ballot measure inherits its election's purview; check it against
        // the measure's own poll type.
        grants.requireCovers(creator, pt, purviews.purviewOf(PollKind.ELECTION, election.id))
        return measures.save(
            BallotMeasure(
                creator = creator,
                pollType = pt,
                title = dto.title.trim(),
                summary = dto.summary.trim(),
                election = election,
                effectiveDate = dto.effectiveDate,
                status = PollStatus.DRAFT,
                closeDate = dto.closeDate
            )
        )
    }

    @Transactional
    fun update(id: Long, creator: User, dto: BallotMeasureDraftRequest): BallotMeasure {
        requireCreator(creator)
        val existing = loadOwned(id, creator)
        if (existing.status != PollStatus.DRAFT) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Only DRAFT can be edited")
        }
        val pt = pollTypeOf(dto)
        if (existing.isReferendum != (pt.id == BallotMeasure.REFERENDUM_TYPE_ID)) {
            throw bad("A referendum and a ballot measure can't be turned into each other; copy a referendum onto an election instead")
        }
        if (existing.isReferendum) return saveReferendum(creator, pt, dto, existing)
        val election = ownElection(dto.electionId ?: throw bad("Choose the election this ballot measure belongs to"), creator)
        grants.requireCovers(creator, pt, purviews.purviewOf(PollKind.ELECTION, election.id))
        return measures.save(
            existing.copy(
                pollType = pt,
                election = election,
                title = dto.title.trim(),
                summary = dto.summary.trim(),
                effectiveDate = dto.effectiveDate,
                closeDate = dto.closeDate,
                lastUpdated = Instant.now(),
                creatorEditedAt = Instant.now()
            )
        )
    }

    /**
     * A referendum (V52, decided 2026-12-05): its own area (nationwide, or one
     * or more states or counties), no election. Saved, its area stored, then the
     * creator's grants checked against that area (a refusal rolls it all back).
     * Its optional "Parent Election" (dto.electionId) copies it onto that
     * election as a draft ballot measure, as [copyToElection] does.
     */
    private fun saveReferendum(creator: User, pt: PollType, dto: BallotMeasureDraftRequest, existing: BallotMeasure?): BallotMeasure {
        val scope = dto.scopeLevel ?: throw bad("Choose the referendum's area: Nationwide, states or counties")
        if (scope == ScopeLevel.ZIP) throw bad("A referendum's area is Nationwide, states or counties")
        val regions = dto.regionIds.orEmpty().distinct()
        if (scope != ScopeLevel.NATIONAL && regions.isEmpty()) throw bad("Choose at least one ${if (scope == ScopeLevel.STATE) "state" else "county"}")
        val now = Instant.now()
        val saved = measures.save(
            existing?.copy(
                title = dto.title.trim(), summary = dto.summary.trim(), effectiveDate = dto.effectiveDate,
                closeDate = dto.closeDate, lastUpdated = now, creatorEditedAt = now
            ) ?: BallotMeasure(
                creator = creator, pollType = pt, title = dto.title.trim(), summary = dto.summary.trim(),
                election = null, effectiveDate = dto.effectiveDate, status = PollStatus.DRAFT, closeDate = dto.closeDate
            )
        )
        purviews.replacePurview(PollKind.BALLOT_MEASURE, saved.id, scope, if (scope == ScopeLevel.NATIONAL) emptyList() else regions)
        grants.requireCovers(creator, pt, purviews.purviewOf(PollKind.BALLOT_MEASURE, saved.id))
        // Saving again with the same Parent Election doesn't copy twice.
        dto.electionId?.let { eid ->
            if (measures.findByCopiedFromId(saved.id).none { it.election?.id == eid }) copyToElection(saved.id, eid, creator)
        }
        return saved
    }

    /**
     * Copy a referendum onto one of your elections (decided 2026-12-05): a new
     * draft ballot measure with the same title, summary and effective date, the
     * election's area and close date, and 0 votes, which remembers its referendum.
     * The referendum and its votes stay as they are; the two are separate polls.
     * At most once per election. Both polls' History records it.
     */
    @Transactional
    fun copyToElection(referendumId: Long, electionId: Long, creator: User): BallotMeasure {
        requireCreator(creator)
        val ref = loadOwned(referendumId, creator)
        if (!ref.isReferendum) throw bad("Only a referendum can be copied onto an election")
        val election = ownElection(electionId, creator)
        if (election.status == PollStatus.ARCHIVED) throw bad("That election is archived")
        if (measures.findByCopiedFromId(ref.id).any { it.election?.id == election.id }) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "This referendum is already on \"${election.title}\"")
        }
        val measureType = pollTypes.findById(BallotMeasure.BALLOT_MEASURE_TYPE_ID).orElseThrow { bad("Unknown poll type") }
        grants.requireCovers(creator, measureType, purviews.purviewOf(PollKind.ELECTION, election.id))
        val copy = measures.save(
            BallotMeasure(
                creator = creator, pollType = measureType, title = ref.title, summary = ref.summary,
                election = election, effectiveDate = ref.effectiveDate, status = PollStatus.DRAFT,
                closeDate = election.closeDate, copiedFromId = ref.id
            )
        )
        history.record(PollKind.BALLOT_MEASURE, ref.id, PollEventType.EDITED, creator,
            "Copied onto the election \"${election.title}\" as a ballot measure (#${copy.id})")
        history.record(PollKind.BALLOT_MEASURE, copy.id, PollEventType.EDITED, creator,
            "Copied from the referendum \"${ref.title}\" (#${ref.id}), as a draft on \"${election.title}\"")
        return copy
    }

    private fun pollTypeOf(dto: BallotMeasureDraftRequest): PollType {
        val pt = pollTypes.findById(dto.pollTypeId).orElseThrow { bad("Unknown poll type") }
        if (pt.id != BallotMeasure.BALLOT_MEASURE_TYPE_ID && pt.id != BallotMeasure.REFERENDUM_TYPE_ID) throw bad("Not a ballot measure or referendum type")
        return pt
    }

    private fun ownElection(electionId: Long, creator: User): Election {
        val election = elections.findById(electionId).orElseThrow { bad("Unknown election") }
        if (election.creator.id != creator.id) {
            throw ResponseStatusException(
                HttpStatus.FORBIDDEN,
                "You can only attach ballot measures to elections you created"
            )
        }
        return election
    }

    private fun bad(msg: String) = ResponseStatusException(HttpStatus.BAD_REQUEST, msg)

    /**
     * Publish one measure on its own: only for an election that's already
     * published (a measure added later). Under a draft election, measures go
     * live together with it when the election is published (decided
     * 2026-10-15), so voters never see a measure before its election.
     * A referendum (no election) publishes by itself.
     */
    @Transactional
    fun publish(id: Long, creator: User, confirmed: Boolean): BallotMeasure {
        requireCreator(creator)
        val existing = loadOwned(id, creator)
        if (existing.status != PollStatus.DRAFT) {
            throw ResponseStatusException(HttpStatus.CONFLICT, "Only DRAFT can be published")
        }
        val election = existing.election
        when (election?.status) {
            null, PollStatus.PUBLISHED -> {}
            PollStatus.DRAFT -> throw ResponseStatusException(
                HttpStatus.CONFLICT,
                "Publish the election \"${election.title}\": its draft ballot measures go live with it"
            )
            else -> throw ResponseStatusException(HttpStatus.CONFLICT, "Its election is no longer open")
        }
        return publishChecked(existing, creator, confirmed)
    }

    /** The draft measures that go live with [electionId] when it's published. */
    @Transactional(readOnly = true)
    fun draftsOf(electionId: Long): List<BallotMeasure> =
        measures.findByElectionId(electionId).filter { it.status == PollStatus.DRAFT }

    /** Publish [existing] after the usual checks (close date, grants); the caller has checked its election. */
    @Transactional
    fun publishChecked(existing: BallotMeasure, creator: User, confirmed: Boolean): BallotMeasure {
        checkPublishable(existing, creator, confirmed)
        val published = measures.save(
            existing.copy(status = PollStatus.PUBLISHED, lastUpdated = Instant.now(), creatorEditedAt = Instant.now())
        )
        history.published(PollKind.BALLOT_MEASURE, existing.id, creator)
        return published
    }

    /** The checks a measure must pass to go live, without changing anything (so an election can check all first). */
    @Transactional(readOnly = true)
    fun checkPublishable(existing: BallotMeasure, creator: User, confirmed: Boolean) {
        // A re-publish (archive + restore + re-edit) on a ballot measure
        // that already has cast votes is allowed to take a past close
        // date; date_submitted is set at draft creation so isn't useful
        // as the "has been live" signal, but the response count is.
        val hasBeenLive = ballotResponses.findByMeasureId(existing.id).isNotEmpty()
        validateClose(existing.closeDate, confirmed, allowPast = hasBeenLive)
        // Re-checked at publish: grants may have been disabled since the draft.
        grants.requireCovers(creator, existing.pollType, purviews.purviewOf(PollKind.BALLOT_MEASURE, existing.id))
    }

    @Transactional(readOnly = true)
    fun get(id: Long): BallotMeasure = measures.findById(id).orElseThrow {
        ResponseStatusException(HttpStatus.NOT_FOUND, "Ballot measure not found")
    }

    private fun loadOwned(id: Long, creator: User): BallotMeasure {
        val bm = get(id)
        if (bm.creator.id != creator.id) {
            throw ResponseStatusException(HttpStatus.FORBIDDEN)
        }
        return bm
    }

    private fun validateClose(close: Instant?, confirmed: Boolean, allowPast: Boolean = false) {
        if (close == null) return
        if (!allowPast && close.isBefore(Instant.now())) {
            throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Close date must be in the future")
        }
        val daysOut = ChronoUnit.DAYS.between(Instant.now(), close)
        if (daysOut < 5 && !confirmed) {
            throw ResponseStatusException(
                HttpStatus.UNPROCESSABLE_ENTITY,
                "close_date_short:$close"
            )
        }
    }
}
