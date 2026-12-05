package com.dogGetDrunk.meetjyou.userparty

import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.user.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.DynamicUpdate
import java.time.Instant

// Unread-flag writes load memberships without a lock; a full-column UPDATE would revert a concurrent
// ban/leave/approve (member_status) they never touched (#222). The read cursor is written by a bulk
// UPDATE (ChatReadCursorStore) that leaves a managed instance's cursor stale, which only partial
// UPDATEs keep from being flushed back.
@Entity
@DynamicUpdate
@Table(uniqueConstraints = [UniqueConstraint(name = "uk_user_party", columnNames = ["user_id", "party_id"])])
class UserParty(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "party_id", nullable = false)
    val party: Party,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: User,

    role: PartyRole,
) {
    // Changes only when a host leaves (leave(successor)), so a party keeps at most one HOST row.
    @Enumerated(EnumType.STRING)
    @Column(length = 10, nullable = false)
    var role: PartyRole = role
        protected set

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0
    // Time of the latest application, not of the row: a rejected applicant re-applies on the same row.
    var joinedAt: Instant = Instant.now()
        protected set
    @Enumerated(EnumType.STRING)
    var memberStatus = MemberStatus.JOINED
    @Column(nullable = false)
    var statusChangedAt: Instant = Instant.now()
    // Written only by ChatReadCursorStore, under a row lock, so the cursor never moves back.
    var lastReadMessageId: Long? = null
        protected set
    @Column(length = 500)
    var applicationNote: String? = null
    var hostRead: Boolean = true
    var applicantRead: Boolean = true

    fun pending() {
        val now = Instant.now()
        memberStatus = MemberStatus.PENDING
        statusChangedAt = now
        joinedAt = now
        hostRead = false
    }
    fun approve() { memberStatus = MemberStatus.JOINED;    statusChangedAt = Instant.now(); applicantRead = false }
    fun reject()  { memberStatus = MemberStatus.REJECTED;  statusChangedAt = Instant.now(); applicantRead = false }
    fun ban()     { memberStatus = MemberStatus.BANNED;    statusChangedAt = Instant.now() }
    // A leaving host hands HOST to [successor] (its own row becomes MEMBER), so a party keeps one HOST row.
    fun leave(successor: UserParty? = null) {
        if (successor != null) {
            role = PartyRole.MEMBER
            successor.role = PartyRole.HOST
        }
        memberStatus = MemberStatus.LEFT
        statusChangedAt = Instant.now()
    }

    fun markHostRead()      { hostRead = true }
    fun markApplicantRead() { applicantRead = true }

    fun isActiveMember(): Boolean = memberStatus == MemberStatus.JOINED

    // The one "current host" judgment: post writes, the party-info update, the post's displayed
    // representative and the per-user post list all use it. Completed-party checks stay separate.
    fun isCurrentHost(): Boolean = role == PartyRole.HOST && isActiveMember()
}
