package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.dogGetDrunk.meetjyou.plan.Plan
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
import org.hibernate.annotations.CreationTimestamp
import org.hibernate.annotations.DynamicUpdate
import org.hibernate.annotations.JdbcTypeCode
import org.hibernate.annotations.UpdateTimestamp
import java.sql.Types
import java.time.Instant
import java.util.UUID

// Dynamic so a write path that loaded the party without the row lock (image state, plan link)
// only updates the columns it changed instead of reverting a concurrent `joined` or `name` change.
@Entity
@DynamicUpdate
class Party(
    var itinStart: Instant,
    var itinFinish: Instant,
    var destination: String,
    var joined: Int,
    var capacity: Int,
    var name: String,
) {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0
    @Column(nullable = false, unique = true)
    @JdbcTypeCode(Types.VARCHAR)
    val uuid: UUID = UUID.randomUUID()
    @CreationTimestamp
    var createdAt: Instant = Instant.now()
    @UpdateTimestamp
    var lastEditedAt: Instant = Instant.now()
    @Enumerated(EnumType.STRING)
    var progressStatus = PartyProgressStatus.PLANNING
    @Enumerated(EnumType.STRING)
    var recruitmentStatus = PartyRecruitmentStatus.OPEN
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id", nullable = true)
    var plan: Plan? = null
    @Enumerated(EnumType.STRING)
    @Column(length = 10, nullable = false)
    var imageState: PartyImageState = PartyImageState.INHERITED
    // MEDIUMTEXT (V59): 200 markers with their store summaries outgrow TEXT's 64 KB.
    @Column(columnDefinition = "MEDIUMTEXT")
    var planSnapshot: String? = null
    // Representative travel destination (region + optional place). '00' (미지정) until one is chosen.
    @Column(name = "region_code", nullable = false, length = Region.CODE_MAX_LENGTH)
    var regionCode: String = Region.UNSPECIFIED_CODE
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "place_id")
    var place: Place? = null
    // 관광공사 place (ADR-0004: only its id is kept). Never set together with [place] (DB CHECK).
    @Column(name = "tour_content_id", length = TravelDestination.TOUR_CONTENT_ID_MAX_LENGTH)
    var tourContentId: String? = null
    // One notice per party, written by the host (the plan memo stays the owner's private note).
    @Column(columnDefinition = "TEXT")
    var notice: String? = null

    companion object {
        const val NAME_MAX_LENGTH = 20
        const val NOTICE_MAX_LENGTH = 1000
    }

    fun complete() {
        progressStatus = PartyProgressStatus.COMPLETED
        recruitmentStatus = PartyRecruitmentStatus.CLOSED
    }

    // The one place a write to a completed party is refused (409). Writes it still allows (leaving,
    // retries of a state already reached, the caller's own read state) are listed in ApiErrorDocs.
    fun requireNotCompleted() {
        if (progressStatus == PartyProgressStatus.COMPLETED) throw PartyCompletedException(uuid)
    }

    // Plain assignment: the caller holds the party row lock and validates capacity against joined.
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

    fun closeRecruitment() {
        recruitmentStatus = PartyRecruitmentStatus.CLOSED
    }

    fun openRecruitment() {
        recruitmentStatus = PartyRecruitmentStatus.OPEN
    }
}
