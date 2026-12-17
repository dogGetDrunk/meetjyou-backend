package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.TravelDestination
import jakarta.persistence.Column
import jakarta.persistence.Entity
import jakarta.persistence.FetchType
import jakarta.persistence.GeneratedValue
import jakarta.persistence.GenerationType
import jakarta.persistence.Id
import jakarta.persistence.JoinColumn
import jakarta.persistence.ManyToOne
import org.hibernate.annotations.JdbcTypeCode
import java.sql.Types
import java.time.Instant
import java.util.UUID

@Entity
class Marker(
    var lat: Double,
    var lng: Double,
    var date: Instant,
    var dayNum: Int,
    var idx: Int,

    @Column(length = 100)
    var place: String,

    @Column(length = 500)
    var memo: String? = null,

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "plan_id")
    var plan: Plan,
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

    /** Points the marker at a store or a 관광공사 place (both null: free text only), replacing either. */
    fun pointAt(place: Place?, tourContentId: String?) {
        placeRef = place
        this.tourContentId = tourContentId
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0

    @Column(nullable = false, unique = true)
    @JdbcTypeCode(Types.VARCHAR)
    val uuid: UUID = UUID.randomUUID()
}
