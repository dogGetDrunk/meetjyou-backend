package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.companion.CompanionProgressStatus
import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.TravelDestination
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
import org.hibernate.annotations.Check
import org.hibernate.annotations.DynamicUpdate
import org.hibernate.annotations.Formula
import org.hibernate.annotations.JdbcTypeCode
import java.sql.Types
import java.time.Instant
import java.util.UUID

/**
 * The root of a companion (동행): its itinerary, capacity, destination, joined count and progress live
 * here, and members, applications, the plan copy and the chat room point at it.
 *
 * A new post is [hidden]: the old app creates the companion first (`POST /parties`) and attaches the
 * listing later, so until [publish] it is a companion without a post for every reader. It never turns
 * hidden again: deleting a post deletes the companion.
 *
 * Dynamic so a write path that loaded the post without the row lock only updates the columns it changed
 * instead of reverting a concurrent `joined`, `title` or `status` change.
 */
@Entity
@DynamicUpdate
@Check(name = "chk_post_single_place", constraints = "place_id IS NULL OR tour_content_id IS NULL")
@Table(
    indexes = [
        Index(name = "idx_post_hidden_created_at", columnList = "hidden, createdAt"),
        Index(name = "idx_post_lounge", columnList = "hidden, isPublic, createdAt"),
    ],
)
class Post(
    itinStart: Instant,
    itinFinish: Instant,
    destination: String,
    // Hand-maintained member count. Not an edit: it never moves lastEditedAt.
    @Column(nullable = false)
    var joined: Int,
    capacity: Int,
    title: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Column(nullable = false, unique = true)
    @JdbcTypeCode(Types.VARCHAR)
    val uuid: UUID = UUID.randomUUID()

    // The id the old `/parties/{partyUuid}` routes, STOMP events and push data use for this companion.
    @Column(nullable = false, unique = true)
    @JdbcTypeCode(Types.VARCHAR)
    val legacyPartyUuid: UUID = UUID.randomUUID()

    @Column(nullable = false)
    var hidden: Boolean = true
        protected set

    // The publish time once the post is visible.
    var createdAt: Instant = Instant.now()
        protected set

    var lastEditedAt: Instant = createdAt
        protected set

    // Who wrote the post. A record only: permissions and the displayed representative follow the
    // companion's current host (CompanionMember.isCurrentHost).
    @ManyToOne(fetch = FetchType.LAZY)
    lateinit var author: User

    // Wider than the input limit: the column has always been 50, and narrowing it needs a migration.
    @Column(length = TITLE_COLUMN_LENGTH)
    var title: String = title
        set(value) {
            field = edited(field, value)
        }

    @Column(length = CONTENT_MAX_LENGTH)
    var content: String = ""
        set(value) {
            field = edited(field, value)
        }

    @Column(columnDefinition = "TINYINT(1) DEFAULT 1")
    var isInstant: Boolean = false
        set(value) {
            field = edited(field, value)
        }

    // Whether the post can be found: a private one is left out of the lounge list, search and the host's
    // profile, and nothing else. Whoever has its uuid still reads it. Not [hidden], which is a draft.
    @Column(nullable = false)
    var isPublic: Boolean = PUBLIC_BY_DEFAULT
        set(value) {
            field = edited(field, value)
        }

    // Whether the companion's plan copy is shown on the post; null while it has none, never true on a
    // private post.
    @Column(columnDefinition = "TINYINT(1) DEFAULT 1")
    var isPlanPublic: Boolean? = null
        set(value) {
            field = edited(field, value)
        }

    @Enumerated(EnumType.STRING)
    var status: PostStatus = PostStatus.RECRUITING
        set(value) {
            field = edited(field, value)
        }

    // Sort keys only, as of the last read. Clients sort by the old two-value fields, and no order of the
    // three names gives theirs: a completed companion counts as closed, and as the only completed one.
    @Formula("CASE WHEN status = 'RECRUITING' THEN 0 ELSE 1 END")
    val recruitmentOrder: Int = 0

    @Formula("CASE WHEN status = 'COMPLETED' THEN 0 ELSE 1 END")
    val progressOrder: Int = 1

    @Column(nullable = false)
    var itinStart: Instant = itinStart
        set(value) {
            field = edited(field, value)
        }

    @Column(nullable = false)
    var itinFinish: Instant = itinFinish
        set(value) {
            field = edited(field, value)
        }

    @Column(nullable = false)
    var capacity: Int = capacity
        set(value) {
            field = edited(field, value)
        }

    @Column(nullable = false, length = TravelDestination.NAME_MAX_LENGTH)
    var destination: String = destination
        set(value) {
            field = edited(field, value)
        }

    // Representative travel destination (region + optional place). '00' (미지정) until one is chosen.
    @Column(name = "region_code", nullable = false, length = Region.CODE_MAX_LENGTH)
    var regionCode: String = Region.UNSPECIFIED_CODE
        set(value) {
            field = edited(field, value)
        }

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "place_id")
    var place: Place? = null
        set(value) {
            edited(field?.id, value?.id)
            field = value
        }

    // 관광공사 place (ADR-0004: only its id is kept). Never set together with [place] (DB CHECK).
    @Column(name = "tour_content_id", length = TravelDestination.TOUR_CONTENT_ID_MAX_LENGTH)
    var tourContentId: String? = null
        set(value) {
            field = edited(field, value)
        }

    companion object {
        /** The input limit, also of the old party name: the old routes write it into the title. */
        const val TITLE_MAX_LENGTH = 20

        /** The width of the title column. Not an input limit. */
        const val TITLE_COLUMN_LENGTH = 50
        const val CONTENT_MAX_LENGTH = 500

        /** Until every app sends the choice; then the create request requires it. */
        const val PUBLIC_BY_DEFAULT = true
    }

    /** The uuid a client may use on post routes; null while there is no post for it to see. */
    val publicUuid: UUID?
        get() = if (hidden) null else uuid

    /** What the old responses call progress. */
    val progressStatus: CompanionProgressStatus
        get() = if (isCompleted) CompanionProgressStatus.COMPLETED else CompanionProgressStatus.PLANNING

    private val isCompleted: Boolean
        get() = status == PostStatus.COMPLETED

    /** Whether someone who is not a member may read the plan copy, its notice included. */
    val showsPlan: Boolean
        get() = !hidden && isPlanPublic == true

    fun publish(author: User, title: String, content: String, isInstant: Boolean) {
        hidden = false
        this.author = author
        this.title = title
        this.content = content
        this.isInstant = isInstant
        status = PostStatus.RECRUITING
        createdAt = Instant.now()
        lastEditedAt = createdAt
    }

    fun complete() {
        status = PostStatus.COMPLETED
    }

    // The one place a write to a completed companion is refused (409). Writes it still allows (leaving,
    // retries of a state already reached, the caller's own read state) are listed in ApiErrorDocs.
    fun requireNotCompleted() {
        if (isCompleted) throw PartyCompletedException(legacyPartyUuid)
    }

    // Plain assignment: the caller holds the post row lock and validates capacity against joined.
    fun applyInfo(
        capacity: Int,
        itinStart: Instant,
        itinFinish: Instant,
        destination: String,
        travelDestination: TravelDestination,
    ) {
        this.capacity = capacity
        this.itinStart = itinStart
        this.itinFinish = itinFinish
        this.destination = destination
        applyTravelDestination(travelDestination)
    }

    fun travelDestination(): TravelDestination = TravelDestination(regionCode, place, tourContentId)

    fun applyTravelDestination(destination: TravelDestination) {
        regionCode = destination.regionCode
        place = destination.place
        tourContentId = destination.tourContentId
    }

    // Follows whether the companion has a plan. Visibility is kept while a plan stays (also when the host
    // switches to another one), defaults to private when one is newly attached, and is cleared with it. A
    // hidden post never holds a value: a stale "public" would expose the plan once it is published. A
    // private post keeps its plan private, and turning public again does not open it.
    fun followPlan(hasPlan: Boolean, requestedPublic: Boolean?) {
        isPlanPublic = if (hasPlan && !hidden) isPublic && (requestedPublic ?: isPlanPublic ?: false) else null
    }

    // An edit moves the time only when it changes something, as a dirty check would. Hibernate reads and
    // writes the fields directly, so loading a post never comes through here.
    private fun <T> edited(old: T, new: T): T {
        if (old != new) lastEditedAt = Instant.now()
        return new
    }
}
