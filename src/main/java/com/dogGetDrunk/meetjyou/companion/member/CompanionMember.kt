package com.dogGetDrunk.meetjyou.companion.member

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
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.DynamicUpdate
import java.time.Instant

// A full-column UPDATE would write back member_status and role a write never touched, reverting a
// concurrent ban/leave (#222). The read cursor is written by a bulk UPDATE (ChatReadCursorStore) that
// leaves a managed instance's cursor stale, which only partial UPDATEs keep from being flushed back.
@Entity
@DynamicUpdate
@Table(
    uniqueConstraints = [
        UniqueConstraint(name = CompanionMember.UNIQUE_USER_POST, columnNames = ["user_id", "post_id"]),
    ],
)
class CompanionMember(
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "post_id", nullable = false)
    val post: Post,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false)
    val user: User,

    role: CompanionRole,
    joinedAt: Instant = Instant.now(),
) {
    // Changes only when a host leaves (leave(successor)), so a party keeps at most one HOST row.
    @Enumerated(EnumType.STRING)
    @Column(length = 10, nullable = false)
    var role: CompanionRole = role
        protected set

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0
    // When the user joined: acceptance of the application, or party creation for the host. A row
    // exists only for members; applications live on CompanionApplication.
    var joinedAt: Instant = joinedAt
        protected set
    @Enumerated(EnumType.STRING)
    var memberStatus = MemberStatus.JOINED
    @Column(nullable = false)
    var statusChangedAt: Instant = joinedAt
    // Written only by ChatReadCursorStore, under a row lock, so the cursor never moves back.
    var lastReadMessageId: Long? = null
        protected set

    fun ban()     { memberStatus = MemberStatus.BANNED;    statusChangedAt = Instant.now() }
    // A leaving host hands HOST to [successor] (its own row becomes MEMBER), so a party keeps one HOST row.
    fun leave(successor: CompanionMember? = null) {
        if (successor != null) {
            role = CompanionRole.MEMBER
            successor.role = CompanionRole.HOST
        }
        memberStatus = MemberStatus.LEFT
        statusChangedAt = Instant.now()
    }

    fun isActiveMember(): Boolean = memberStatus == MemberStatus.JOINED

    // The one "current host" judgment: post writes, the party-info update, the post's displayed
    // representative and the per-user post list all use it. Completed-party checks stay separate.
    fun isCurrentHost(): Boolean = role == CompanionRole.HOST && isActiveMember()

    companion object {
        const val UNIQUE_USER_POST = "uk_companion_member_user_post"

        /** The membership an accepted application creates, joined at the acceptance instant. */
        fun acceptedMember(post: Post, user: User, acceptedAt: Instant): CompanionMember =
            CompanionMember(post, user, CompanionRole.MEMBER, acceptedAt)
    }
}
