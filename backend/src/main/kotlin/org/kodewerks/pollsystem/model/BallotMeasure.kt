package org.kodewerks.pollsystem.model

import jakarta.persistence.*
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.type.SqlTypes
import java.time.Instant
import java.time.LocalDate

@Entity
@Table(name = "ballot_measures")
data class BallotMeasure(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "creator_id", nullable = false)
    val creator: User,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "poll_type_id", nullable = false)
    val pollType: PollType,

    @Column(nullable = false)
    val title: String,

    @Column(nullable = false, columnDefinition = "TEXT")
    val summary: String,

    /** The election it's voted on with; null for a referendum (poll type 4, V52), voted on by itself. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "election_id")
    val election: Election?,

    @Column(name = "effective_date", nullable = false)
    val effectiveDate: LocalDate,

    @Enumerated(EnumType.STRING)
    @JdbcTypeCode(SqlTypes.NAMED_ENUM)
    @Column(nullable = false, columnDefinition = "poll_status")
    val status: PollStatus = PollStatus.DRAFT,

    @Column(name = "close_date")
    val closeDate: Instant? = null,

    @Column(name = "date_created", nullable = false)
    val dateCreated: Instant = Instant.now(),

    @Column(name = "last_updated", nullable = false)
    val lastUpdated: Instant = Instant.now(),

    // When the creator last created/edited/published/archived/restored this poll
    // (admin moderation doesn't touch it). See V25.
    @Column(name = "creator_edited_at", nullable = false)
    val creatorEditedAt: Instant = Instant.now(),

    /** A ballot measure copied from a referendum (V52): that referendum's id. */
    @Column(name = "copied_from_id")
    val copiedFromId: Long? = null
) {
    /** A referendum (poll type 4): its own area, no election. */
    val isReferendum: Boolean get() = pollType.id == REFERENDUM_TYPE_ID

    companion object {
        const val BALLOT_MEASURE_TYPE_ID = 3L
        const val REFERENDUM_TYPE_ID = 4L
    }
}

@Entity
@Table(
    name = "ballot_responses",
    uniqueConstraints = [UniqueConstraint(columnNames = ["user_id", "measure_id"])]
)
data class BallotResponse(
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "measure_id", nullable = false)
    val measure: BallotMeasure,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: User,

    @Column(nullable = false)
    val response: Boolean,

    @Column(columnDefinition = "TEXT")
    val comment: String? = null,

    /** Shown anonymously on the results page (V33); only ever true for a clean comment. */
    @Column(name = "comment_public", nullable = false)
    val commentPublic: Boolean = false,

    @Column(name = "date_submitted", nullable = false)
    val dateSubmitted: Instant = Instant.now(),

    @Column(name = "last_modified")
    val lastModified: Instant? = null
)
