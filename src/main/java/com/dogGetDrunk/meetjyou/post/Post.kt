package com.dogGetDrunk.meetjyou.post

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
    // the party's current host (CompanionMember.isCurrentHost).
    @ManyToOne(fetch = FetchType.LAZY)
    lateinit var author: User
    @ManyToOne(fetch = FetchType.LAZY)
    var party: Party = party
    // Whether the party's plan (the party's own copy) is shown on the post; null while the party has none.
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

    // Follows whether the party has a plan. Visibility is kept while a plan stays (also when the host
    // switches to another one), defaults to private when one is newly attached, and is cleared with it,
    // so a post of a party without a plan never holds a stale "public" that a later link would expose.
    fun followCompanionPlan(partyHasPlan: Boolean, requestedPublic: Boolean?) {
        isPlanPublic = if (partyHasPlan) requestedPublic ?: isPlanPublic ?: false else null
    }
}
