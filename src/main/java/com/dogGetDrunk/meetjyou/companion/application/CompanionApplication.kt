package com.dogGetDrunk.meetjyou.companion.application

import com.dogGetDrunk.meetjyou.companion.Party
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
 * One join application: a re-application after a rejection is a new row, so earlier applications
 * keep their note, result and times. Membership itself lives on CompanionMember, created on acceptance.
 */
// Read flags are written without a lock while status changes under one; a full-column UPDATE from
// a read-flag write would revert a concurrent accept/reject it never touched (same reason as CompanionMember).
@Entity
@DynamicUpdate
@Table(
    name = "party_application",
    indexes = [
        Index(name = "idx_party_application_party_status", columnList = "party_id, status"),
        Index(name = "idx_party_application_applicant_party", columnList = "applicant_id, party_id"),
    ],
)
class CompanionApplication private constructor(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id", nullable = false)
    val party: Party,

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

        fun submit(party: Party, applicant: User, note: String?, now: Instant = Instant.now()): CompanionApplication =
            CompanionApplication(party, applicant, note, now)
    }
}
