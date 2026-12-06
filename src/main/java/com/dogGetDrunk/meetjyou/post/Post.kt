package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.user.User
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.EnumType
import jakarta.persistence.Enumerated
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.ManyToOne
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.DynamicUpdate
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.annotations.UpdateTimestamp
import java.sql.Types
import java.time.Instant
import java.util.UUID

// Dynamic so an edit that loaded the post before a concurrent party completion only updates the
// columns it changed instead of reverting `status` back to RECRUITING.
// Capacity, itinerary, destination and plan choice live on the party only; a post is an optional
// recruitment listing attached to an existing party (at most one per party).
@Entity
@DynamicUpdate
@Table(uniqueConstraints = [UniqueConstraint(name = Post.UNIQUE_PARTY, columnNames = ["party_id"])])
class Post(
    party: Party,
    @Column(columnDefinition = "TINYINT(1) DEFAULT 1")
    var isInstant: Boolean,
    var title: String,
    @Column(length = 500)
    var content: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0
    @Column(nullable = false, unique = true)
    @JdbcTypeCode(Types.VARCHAR)
    val uuid: UUID = UUID.randomUUID()
    @CreationTimestamp
    val createdAt: Instant = Instant.now()
    @UpdateTimestamp
    val lastEditedAt: Instant = Instant.now()
    // Who first wrote the post. A record only: permissions and the displayed representative follow
    // the party's current host (UserParty.isCurrentHost).
    @ManyToOne(fetch = FetchType.LAZY)
    lateinit var author: User
    @ManyToOne(fetch = FetchType.LAZY)
    var party: Party = party
    // Always the party's plan; only the visibility below is the post's own choice.
    @ManyToOne(fetch = FetchType.LAZY)
    var plan: Plan? = null
    @Column(columnDefinition = "TINYINT(1) DEFAULT 1")
    var isPlanPublic: Boolean? = null
    @Enumerated(EnumType.STRING)
    var status: PostStatus = PostStatus.RECRUITING

    companion object {
        const val UNIQUE_PARTY = "uk_post_party"
    }

    fun completeRecruitment() {
        status = PostStatus.RECRUITMENT_COMPLETED
    }

    // Follows the party's plan. Visibility is kept when a plan stays attached, defaults to private
    // when one is newly attached, and is cleared with the plan (same shape as detachPlan).
    fun followPartyPlan(partyPlan: Plan?, requestedPublic: Boolean?) {
        plan = partyPlan
        isPlanPublic = if (partyPlan == null) null else requestedPublic ?: isPlanPublic ?: false
    }
}
