package com.dogGetDrunk.meetjyou.companion.application

import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.Index
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import org.hibernate.annotations.DynamicUpdate
import java.time.Instant

/**
 * One join application: a re-application after a rejection or a cancellation is a new row, so earlier
 * applications keep their note, result and times. Membership itself lives on CompanionMember, created on acceptance.
 */
// Read flags are written without a lock while status changes under one; a full-column UPDATE from
// a read-flag write would revert a concurrent accept/reject it never touched (same reason as CompanionMember).
@Entity
@DynamicUpdate
@Table(
    name = "companion_application",
    indexes = [
        Index(name = "idx_companion_application_post_status", columnList = "post_id, status"),
        Index(name = "idx_companion_application_applicant_post", columnList = "applicant_id, post_id"),
    ],
)
class CompanionApplication private constructor(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "post_id", nullable = false)
    val post: Post,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "applicant_id", nullable = false)
    val applicant: User,

    @Column(length = NOTE_MAX_LENGTH)
    val note: String?,

    @Column(nullable = false)
    val appliedAt: Instant,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Enumerated(EnumType.STRING)
    @Column(length = STATUS_MAX_LENGTH, nullable = false)
    var status: ApplicationStatus = ApplicationStatus.PENDING
        protected set

    @Column(nullable = false)
    var statusChangedAt: Instant = appliedAt
        protected set

    // A new application is unseen by the host; the applicant has nothing new until it is decided.
    @Column(nullable = false)
    var hostRead: Boolean = false
        protected set

    @Column(nullable = false)
    var applicantRead: Boolean = true
        protected set

    fun isPending(): Boolean = status == ApplicationStatus.PENDING

    fun accept(now: Instant = Instant.now()) = decide(ApplicationStatus.ACCEPTED, now)
    fun reject(now: Instant = Instant.now()) = decide(ApplicationStatus.REJECTED, now)

    /** Keeps the note, appliedAt and read flags: the row only tells later when the applicant may apply again. */
    fun cancel(now: Instant = Instant.now()) {
        status = ApplicationStatus.CANCELLED
        statusChangedAt = now
    }

    fun markHostRead() { hostRead = true }
    fun markHostUnread() { hostRead = false }
    fun markApplicantRead() { applicantRead = true }

    private fun decide(result: ApplicationStatus, now: Instant) {
        status = result
        statusChangedAt = now
        applicantRead = false
    }

    companion object {
        const val NOTE_MAX_LENGTH = 500
        private const val STATUS_MAX_LENGTH = 10

        fun submit(post: Post, applicant: User, note: String?, now: Instant = Instant.now()): CompanionApplication =
            CompanionApplication(post, applicant, note, now)
    }
}
