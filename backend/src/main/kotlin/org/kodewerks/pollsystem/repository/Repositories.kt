package org.kodewerks.pollsystem.repository

import org.kodewerks.pollsystem.model.*
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.query.Param
import org.springframework.stereotype.Repository

@Repository
interface UserRepository : JpaRepository<User, Long> {
    // Emails match by inbox: aliases of one mailbox (Gmail dots, +tags,
    // protonmail.com vs proton.me…) are the same account (V40 email_key).
    @Query(value = "SELECT * FROM users WHERE email_key(email) = email_key(:email) LIMIT 1", nativeQuery = true)
    fun findByEmail(@Param("email") email: String): User?
    // Phones match by their last 10 digits, ignoring formatting (V39).
    @Query(
        value = "SELECT * FROM users WHERE right(regexp_replace(phone, '[^0-9]', '', 'g'), 10) = right(regexp_replace(:phone, '[^0-9]', '', 'g'), 10) LIMIT 1",
        nativeQuery = true
    )
    fun findByPhone(@Param("phone") phone: String): User?
    @Query(value = "SELECT EXISTS (SELECT 1 FROM users WHERE email_key(email) = email_key(:email))", nativeQuery = true)
    fun existsByEmail(@Param("email") email: String): Boolean
    fun findByCardFingerprint(cardFingerprint: String): List<User>
    @Query(
        value = "SELECT EXISTS (SELECT 1 FROM users WHERE right(regexp_replace(phone, '[^0-9]', '', 'g'), 10) = right(regexp_replace(:phone, '[^0-9]', '', 'g'), 10))",
        nativeQuery = true
    )
    fun existsByPhone(@Param("phone") phone: String): Boolean
    fun findByAccess(access: AccessLevel): List<User>
    fun findByAccessIn(access: List<AccessLevel>): List<User>
    fun findByEmailContainingIgnoreCaseOrderByEmail(fragment: String): List<User>
    fun findByEmailStartingWithIgnoreCaseOrderByEmail(prefix: String): List<User>
    fun findByStripeCustomerId(stripeCustomerId: String): User?
    fun findBySubstackCustomerId(substackCustomerId: String): User?
    fun findBySubstackCustomerIdIsNotNull(): List<User>
    fun findByStripeSubscriptionId(stripeSubscriptionId: String): User?
}

@Repository
interface MagicLinkTokenRepository : JpaRepository<MagicLinkToken, Long> {
    fun findByTokenHash(tokenHash: String): MagicLinkToken?
    fun findByUserId(userId: Long): List<MagicLinkToken>
}

@Repository
interface StripeEventRepository : JpaRepository<StripeEvent, Long> {
    fun existsByStripeEventId(stripeEventId: String): Boolean
}

@Repository
interface RoleAssignmentRepository : JpaRepository<RoleAssignment, Long> {
    fun findByUserAndRole(user: User, role: AccessLevel): List<RoleAssignment>
    fun findByRoleAndZipcodeAndEnabled(role: AccessLevel, zipcode: String, enabled: Boolean): List<RoleAssignment>
    fun findByUserIdAndRole(userId: Long, role: AccessLevel): List<RoleAssignment>
    fun findByUserId(userId: Long): List<RoleAssignment>

    fun findByCreatorRequestId(creatorRequestId: Long): List<RoleAssignment>
    fun findByCreatorRequestIdIn(creatorRequestIds: List<Long>): List<RoleAssignment>
    fun findByAdminRequestId(adminRequestId: Long): List<RoleAssignment>
    fun findByAdminRequestIdIn(adminRequestIds: List<Long>): List<RoleAssignment>
    fun findByUserIdInAndRole(userIds: List<Long>, role: AccessLevel): List<RoleAssignment>
    fun findByRoleAndEnabled(role: AccessLevel, enabled: Boolean): List<RoleAssignment>
    fun findByRole(role: AccessLevel): List<RoleAssignment>

    @Query("""
        SELECT ra FROM RoleAssignment ra 
        WHERE ra.role = :role 
        AND ra.zipcode IN :zipcodes 
        AND ra.enabled = true
    """)
    fun findEnabledByRoleAndZipcodes(
        @Param("role") role: AccessLevel,
        @Param("zipcodes") zipcodes: List<String>
    ): List<RoleAssignment>
}

@Repository
interface IpRuleRepository : JpaRepository<IpRule, Long> {
    fun findByTypeAndEnabled(type: IpRuleType, enabled: Boolean): List<IpRule>
}

@Repository
interface AdminRequestRepository : JpaRepository<AdminRequest, Long> {
    fun findByStatus(status: RequestStatus): List<AdminRequest>
    fun findByUserId(userId: Long): List<AdminRequest>
}

@Repository
interface CreatorRequestRepository : JpaRepository<CreatorRequest, Long> {
    fun findByStatus(status: RequestStatus): List<CreatorRequest>
    fun findByAssignedAdminAndStatus(admin: User, status: RequestStatus): List<CreatorRequest>
    fun findByUserId(userId: Long): List<CreatorRequest>
    fun countByAssignedAdminAndStatus(admin: User, status: RequestStatus): Long
    fun countByStatus(status: RequestStatus): Long

    /** Recent decisions made by `admin`, newest first. Used by the admin audit log. */
    @Query("""
        SELECT cr FROM CreatorRequest cr
        WHERE cr.processedBy = :admin
        AND cr.status <> 'PENDING'
        ORDER BY cr.processedAt DESC
    """)
    fun findRecentDecisionsBy(
        @Param("admin") admin: User,
        pageable: org.springframework.data.domain.Pageable
    ): List<CreatorRequest>

    /** Per-admin pending counts, used by the Super admin-workload view. */
    @Query("""
        SELECT cr.assignedAdmin.id AS adminId, COUNT(cr.id) AS pending
        FROM CreatorRequest cr
        WHERE cr.status = 'PENDING' AND cr.assignedAdmin IS NOT NULL
        GROUP BY cr.assignedAdmin.id
    """)
    fun pendingCountsByAdmin(): List<Array<Any>>

    @Query("""
        SELECT cr FROM CreatorRequest cr
        WHERE cr.status = 'PENDING'
        AND cr.submittedAt < :threshold
    """)
    fun findStaleRequests(@Param("threshold") threshold: java.time.Instant): List<CreatorRequest>
}

@Repository
interface StateRepository : JpaRepository<State, Long> {
    fun findByInitial(initial: String): State?
}

@Repository
interface CountyRepository : JpaRepository<County, Long> {
    fun findByStateId(stateId: Long): List<County>
    fun findByStateIdIn(stateIds: List<Long>): List<County>
    fun findByNameStartingWithIgnoreCaseOrderByName(prefix: String): List<County>
}

@Repository
interface CountyZipsRepository : JpaRepository<CountyZips, Long> {
    fun findByCountyId(countyId: Long): List<CountyZips>
    fun findByZipcode(zipcode: String): List<CountyZips>
    fun findByZipcodeIn(zipcodes: List<String>): List<CountyZips>
    fun findByCountyIdIn(countyIds: List<Long>): List<CountyZips>
    fun findByZipcodeStartingWithOrderByZipcode(prefix: String): List<CountyZips>
}

@Repository
interface PollTypeRepository : JpaRepository<PollType, Long>

@Repository
interface OfficeRepository : JpaRepository<Office, Long> {
    fun findByNameIgnoreCase(name: String): Office?
}

@Repository
interface ElectionRepository : JpaRepository<Election, Long> {
    fun findByCreatorId(creatorId: Long): List<Election>
    fun findByStatus(status: PollStatus): List<Election>
    fun findByStatusAndZipcode(status: PollStatus, zipcode: String): List<Election>

    /** [creatorId, count] rows for the batch-count column in /super/users. */
    @Query("""
        SELECT e.creator.id, COUNT(e) FROM Election e
        WHERE e.creator.id IN :userIds
        GROUP BY e.creator.id
    """)
    fun countByCreatorIds(@Param("userIds") userIds: List<Long>): List<Array<Any>>

    /** [creatorId, count, max(creatorEditedAt)] rows for /admin/manage-creators. */
    @Query("""
        SELECT e.creator.id, COUNT(e), MAX(e.creatorEditedAt) FROM Election e
        WHERE e.creator.id IN :userIds
        GROUP BY e.creator.id
    """)
    fun editStatsByCreatorIds(@Param("userIds") userIds: List<Long>): List<Array<Any>>

    @Query("""
        SELECT e FROM Election e
        WHERE e.status = 'PUBLISHED'
        AND (e.closeDate IS NULL OR e.closeDate > :now)
    """)
    fun findActive(@Param("now") now: java.time.Instant): List<Election>

    @Query("""
        SELECT e FROM Election e 
        WHERE e.status = 'PUBLISHED' 
        AND e.closeDate IS NOT NULL 
        AND e.closeDate <= :now
    """)
    fun findExpiredElections(@Param("now") now: java.time.Instant): List<Election>

    @Query("""
        SELECT e FROM Election e 
        WHERE e.status = 'PUBLISHED' 
        AND e.zipcode IN :zipcodes
    """)
    fun findPublishedByZipcodes(@Param("zipcodes") zipcodes: List<String>): List<Election>
}

@Repository
interface CandidateRepository : JpaRepository<Candidate, Long> {
    fun findByElectionId(electionId: Long): List<Candidate>
    fun findByNameContainingIgnoreCase(name: String): List<Candidate>
}

@Repository
interface CandidateResponseRepository : JpaRepository<CandidateResponse, Long> {
    fun findByUserIdAndCandidateId(userId: Long, candidateId: Long): CandidateResponse?
    fun findByCandidateId(candidateId: Long): List<CandidateResponse>
    fun existsByUserIdAndCandidateId(userId: Long, candidateId: Long): Boolean

    @Query("""
        SELECT cr FROM CandidateResponse cr
        WHERE cr.candidate.election.id = :electionId
        AND cr.user.id = :userId
    """)
    fun findByElectionIdAndUserId(
        @Param("electionId") electionId: Long,
        @Param("userId") userId: Long
    ): List<CandidateResponse>

    @Query("""
        SELECT cr FROM CandidateResponse cr
        WHERE cr.candidate.election.id = :electionId
    """)
    fun findByElectionId(@Param("electionId") electionId: Long): List<CandidateResponse>

    /** Every CandidateResponse this user has submitted, across all elections. */
    fun findByUserId(userId: Long): List<CandidateResponse>

    /** [userId, distinct election count] rows for /super/users completed column. */
    @Query("""
        SELECT cr.user.id, COUNT(DISTINCT cr.candidate.election.id) FROM CandidateResponse cr
        WHERE cr.user.id IN :userIds
        GROUP BY cr.user.id
    """)
    fun countDistinctElectionsByUserIds(@Param("userIds") userIds: List<Long>): List<Array<Any>>
}

@Repository
interface BallotMeasureRepository : JpaRepository<BallotMeasure, Long> {
    fun findByCreatorId(creatorId: Long): List<BallotMeasure>
    fun findByElectionId(electionId: Long): List<BallotMeasure>
    /** The ballot measures copied from a referendum (V52). */
    fun findByCopiedFromId(referendumId: Long): List<BallotMeasure>
    fun findByElectionIdIn(electionIds: Collection<Long>): List<BallotMeasure>
    fun findByTitleContainingIgnoreCase(title: String): List<BallotMeasure>
    fun findByStatus(status: PollStatus): List<BallotMeasure>

    /** [creatorId, count] rows for the batch-count column in /super/users. */
    @Query("""
        SELECT bm.creator.id, COUNT(bm) FROM BallotMeasure bm
        WHERE bm.creator.id IN :userIds
        GROUP BY bm.creator.id
    """)
    fun countByCreatorIds(@Param("userIds") userIds: List<Long>): List<Array<Any>>

    /** [creatorId, count, max(creatorEditedAt)] rows for /admin/manage-creators. */
    @Query("""
        SELECT bm.creator.id, COUNT(bm), MAX(bm.creatorEditedAt) FROM BallotMeasure bm
        WHERE bm.creator.id IN :userIds
        GROUP BY bm.creator.id
    """)
    fun editStatsByCreatorIds(@Param("userIds") userIds: List<Long>): List<Array<Any>>

    @Query("""
        SELECT bm FROM BallotMeasure bm
        WHERE bm.status = 'PUBLISHED'
        AND (bm.closeDate IS NULL OR bm.closeDate > :now)
    """)
    fun findActive(@Param("now") now: java.time.Instant): List<BallotMeasure>

    @Query("""
        SELECT bm FROM BallotMeasure bm
        WHERE bm.status = 'PUBLISHED'
        AND bm.closeDate IS NOT NULL
        AND bm.closeDate <= :now
    """)
    fun findExpiredBallotMeasures(@Param("now") now: java.time.Instant): List<BallotMeasure>
}

@Repository
interface BallotResponseRepository : JpaRepository<BallotResponse, Long> {
    fun findByUserIdAndMeasureId(userId: Long, measureId: Long): BallotResponse?
    fun findByMeasureId(measureId: Long): List<BallotResponse>
    fun existsByUserIdAndMeasureId(userId: Long, measureId: Long): Boolean

    /** Every BallotResponse this user has submitted (one per measure). */
    fun findByUserId(userId: Long): List<BallotResponse>

    /** [userId, distinct measure count] rows for /super/users completed column. */
    @Query("""
        SELECT br.user.id, COUNT(DISTINCT br.measure.id) FROM BallotResponse br
        WHERE br.user.id IN :userIds
        GROUP BY br.user.id
    """)
    fun countDistinctMeasuresByUserIds(@Param("userIds") userIds: List<Long>): List<Array<Any>>
}

@Repository
interface QuestionnaireRepository : JpaRepository<Questionnaire, Long> {
    fun findByCreatorId(creatorId: Long): List<Questionnaire>
    fun findByStatus(status: PollStatus): List<Questionnaire>

    /** [creatorId, count] rows for the batch-count column in /super/users. */
    @Query("""
        SELECT q.creator.id, COUNT(q) FROM Questionnaire q
        WHERE q.creator.id IN :userIds
        GROUP BY q.creator.id
    """)
    fun countByCreatorIds(@Param("userIds") userIds: List<Long>): List<Array<Any>>

    /** [creatorId, count, max(creatorEditedAt)] rows for /admin/manage-creators. */
    @Query("""
        SELECT q.creator.id, COUNT(q), MAX(q.creatorEditedAt) FROM Questionnaire q
        WHERE q.creator.id IN :userIds
        GROUP BY q.creator.id
    """)
    fun editStatsByCreatorIds(@Param("userIds") userIds: List<Long>): List<Array<Any>>

    @Query("""
        SELECT q FROM Questionnaire q
        WHERE q.status = 'PUBLISHED'
        AND (q.closeDate IS NULL OR q.closeDate > :now)
    """)
    fun findActive(@Param("now") now: java.time.Instant): List<Questionnaire>

    @Query("""
        SELECT q FROM Questionnaire q
        WHERE q.status = 'PUBLISHED'
        AND q.closeDate IS NOT NULL
        AND q.closeDate <= :now
    """)
    fun findExpiredQuestionnaires(@Param("now") now: java.time.Instant): List<Questionnaire>
}

@Repository
interface QuestionRepository : JpaRepository<Question, Long> {
    fun findByQuestionnaireId(questionnaireId: Long): List<Question>
}

@Repository
interface UserMessageRepository : JpaRepository<UserMessage, Long> {
    fun findByUserIdOrderByCreatedAtDesc(userId: Long): List<UserMessage>
    fun findByUserIdInOrderByCreatedAtDesc(userIds: List<Long>): List<UserMessage>

    /** User ids whose message history contains the given substring (case-insensitive). */
    @Query("""
        SELECT DISTINCT m.userId FROM UserMessage m
        WHERE LOWER(m.body) LIKE LOWER(CONCAT('%', :needle, '%'))
    """)
    fun findUserIdsWithBodyContaining(@Param("needle") needle: String): List<Long>
}

@Repository
interface PollTypeBlockRepository : JpaRepository<PollTypeBlock, Long> {
    fun findByPollTypeAndPollId(pollType: PollKind, pollId: Long): List<PollTypeBlock>
    fun existsByPollTypeAndPollId(pollType: PollKind, pollId: Long): Boolean
    fun findByPollTypeAndPollIdAndScopeAndZipcode(pollType: PollKind, pollId: Long, scope: BlockScope, zipcode: String): PollTypeBlock?
    fun findByPollTypeAndPollIdAndScopeAndCountyId(pollType: PollKind, pollId: Long, scope: BlockScope, countyId: Long): PollTypeBlock?
    fun findByPollTypeAndPollIdAndScopeAndStateId(pollType: PollKind, pollId: Long, scope: BlockScope, stateId: Long): PollTypeBlock?
    fun findByPollTypeAndPollIdAndScope(pollType: PollKind, pollId: Long, scope: BlockScope): List<PollTypeBlock>
}

@Repository
interface AppFlagRepository : JpaRepository<AppFlag, Int>

@Repository
interface CreatorDisableRepository : JpaRepository<CreatorDisable, Long> {
    fun findByCreatorId(creatorId: Long): List<CreatorDisable>
    fun findByCreatorIdAndAdminId(creatorId: Long, adminId: Long): CreatorDisable?
    fun findByAdminId(adminId: Long): List<CreatorDisable>
}

@Repository
interface PollPurviewRepository : JpaRepository<PollPurview, Long> {
    fun findByPollTypeAndPollId(pollType: PollKind, pollId: Long): List<PollPurview>
    fun deleteByPollTypeAndPollId(pollType: PollKind, pollId: Long)
}

@Repository
interface PollNoteRepository : JpaRepository<PollNote, Long> {
    fun findByPollTypeAndPollIdOrderByCreatedAtDesc(pollType: PollKind, pollId: Long): List<PollNote>

    /** Latest note per (poll_type, poll_id) for batch attachment to list rows. */
    @Query("""
        SELECT n FROM PollNote n
        WHERE n.pollType = :type AND n.pollId IN :ids
        ORDER BY n.createdAt DESC
    """)
    fun findByPollTypeAndPollIdInOrderByCreatedAtDesc(
        @Param("type") pollType: PollKind,
        @Param("ids") pollIds: List<Long>
    ): List<PollNote>

    /** Distinct (poll_type, poll_id) pairs whose note body contains the substring. */
    @Query("""
        SELECT DISTINCT n.pollType, n.pollId FROM PollNote n
        WHERE LOWER(n.body) LIKE LOWER(CONCAT('%', :needle, '%'))
    """)
    fun findPollKeysWithBodyContaining(@Param("needle") needle: String): List<Array<Any>>
}

@Repository
interface QuestionResponseRepository : JpaRepository<QuestionResponse, Long> {
    fun findByUserIdAndQuestionId(userId: Long, questionId: Long): QuestionResponse?
    fun findByQuestionId(questionId: Long): List<QuestionResponse>
    fun existsByUserIdAndQuestionId(userId: Long, questionId: Long): Boolean

    @Query("""
        SELECT qr FROM QuestionResponse qr
        WHERE qr.question.questionnaire.id = :questionnaireId
        AND qr.user.id = :userId
    """)
    fun findByQuestionnaireIdAndUserId(
        @Param("questionnaireId") questionnaireId: Long,
        @Param("userId") userId: Long
    ): List<QuestionResponse>

    @Query("""
        SELECT qr FROM QuestionResponse qr
        WHERE qr.question.questionnaire.id = :questionnaireId
    """)
    fun findByQuestionnaireId(@Param("questionnaireId") questionnaireId: Long): List<QuestionResponse>

    /** Every QuestionResponse this user has submitted, across all questionnaires. */
    fun findByUserId(userId: Long): List<QuestionResponse>

    /** [userId, distinct questionnaire count] rows for /super/users completed column. */
    @Query("""
        SELECT qr.user.id, COUNT(DISTINCT qr.question.questionnaire.id) FROM QuestionResponse qr
        WHERE qr.user.id IN :userIds
        GROUP BY qr.user.id
    """)
    fun countDistinctQuestionnairesByUserIds(@Param("userIds") userIds: List<Long>): List<Array<Any>>
}

interface ResultSnapshotRepository : JpaRepository<ResultSnapshot, Long> {
    fun findByPollTypeAndPollId(pollType: PollKind, pollId: Long): ResultSnapshot?
}

interface ResultSnapshotAnswerRepository : JpaRepository<ResultSnapshotAnswer, Long> {
    fun findBySnapshotId(snapshotId: Long): List<ResultSnapshotAnswer>

    @Modifying
    @Query("DELETE FROM ResultSnapshotAnswer a WHERE a.snapshotId = :snapshotId")
    fun deleteBySnapshotId(@Param("snapshotId") snapshotId: Long): Int
}

interface PollNotificationRepository : JpaRepository<PollNotification, Long> {
    fun existsByPollTypeAndPollIdAndKind(pollType: PollKind, pollId: Long, kind: PollNotificationKind): Boolean
}

interface PollEmailOptInRepository : JpaRepository<PollEmailOptIn, Long> {
    fun findByPollTypeAndPollId(pollType: PollKind, pollId: Long): PollEmailOptIn?
    fun existsByPollTypeAndPollId(pollType: PollKind, pollId: Long): Boolean
}

interface PollEventRepository : JpaRepository<PollEvent, Long> {
    fun findByPollTypeAndPollIdOrderByIdDesc(pollType: PollKind, pollId: Long): List<PollEvent>
}

interface PossibleBotFlagRepository : JpaRepository<org.kodewerks.pollsystem.model.PossibleBotFlag, Long> {
    fun existsByUserId(userId: Long): Boolean
    fun findAllByOrderByFlaggedAtDesc(): List<org.kodewerks.pollsystem.model.PossibleBotFlag>
}
