package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.TravelDestination
import jakarta.persistence.Column
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import jakarta.persistence.MappedSuperclass
import org.hibernate.annotations.JdbcTypeCode
import java.sql.Types
import java.time.Instant
import java.util.UUID

/**
 * What a marker is, shared by a personal plan's [Marker] and a party plan's marker. Only where it is stored
 * differs (the table and the plan it hangs on), so the content, its place reference and validation live once.
 */
@MappedSuperclass
abstract class MarkerFields(
    var lat: Double,
    var lng: Double,
    var date: Instant,
    var dayNum: Int,
    var idx: Int,

    @Column(length = PLACE_MAX_LENGTH)
    var place: String,
) {
    // The store this marker points at. Named placeRef because `place` is the free-text name, which stays
    // required while the app still sends it.
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "place_id")
    var placeRef: Place? = null
        protected set

    // 관광공사 place (ADR-0004: only its id is kept). Never set together with [placeRef] (DB CHECK).
    @Column(name = "tour_content_id", length = TravelDestination.TOUR_CONTENT_ID_MAX_LENGTH)
    var tourContentId: String? = null
        protected set

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Column(nullable = false, unique = true)
    @JdbcTypeCode(Types.VARCHAR)
    val uuid: UUID = UUID.randomUUID()

    /** The uuid of the plan (personal or party) this marker belongs to. */
    abstract fun planUuid(): UUID

    /** Points the marker at a store or a 관광공사 place (both null: free text only), replacing either. */
    fun pointAt(place: Place?, tourContentId: String?) {
        placeRef = place
        this.tourContentId = tourContentId
    }

    companion object {
        const val PLACE_MAX_LENGTH = 100
    }
}
