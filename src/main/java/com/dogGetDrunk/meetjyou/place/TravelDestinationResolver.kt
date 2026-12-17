package com.dogGetDrunk.meetjyou.place

import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import org.springframework.data.repository.findByIdOrNull
import org.springframework.stereotype.Component

/**
 * A representative travel destination: a region (미지정 when none was given) and at most one place,
 * either a store ([place]) or a 관광공사 place known only by its [tourContentId] (ADR-0004: never stored).
 */
data class TravelDestination(
    val regionCode: String,
    val place: Place?,
    val tourContentId: String? = null,
) {
    companion object {
        const val TOUR_CONTENT_ID_MAX_LENGTH = 20
        // Free-text destination name on party and plan (`destination VARCHAR(50)`, V1).
        const val NAME_MAX_LENGTH = 50
        val UNSPECIFIED = TravelDestination(Region.UNSPECIFIED_CODE, null)
    }
}

/** What a client sent to point at a place without a region: a store id, a 관광공사 id, or neither. */
data class PlaceRefInput(val placeId: Long?, val tourContentId: String?)

/** A resolved [PlaceRefInput]: the store row, or the 관광공사 id as given (ADR-0004: never looked up). */
data class PlaceRef(val place: Place?, val tourContentId: String?)

/**
 * Turns the `regionCode`/`placeId`/`tourContentId` of a write request into a destination. All are
 * optional while the app still sends only the free-text location.
 */
@Component
class TravelDestinationResolver(
    private val regionCatalog: RegionCatalog,
    private val placeRepository: PlaceRepository,
) {
    /**
     * [current] is what the edited row already holds: re-sending it unchanged is accepted even when a
     * later import moved the place to another district.
     *
     * A [tourContentId] is checked for shape only: no 관광공사 call, so neither its existence nor its
     * region is verified (accepted in the task intent).
     */
    fun resolve(
        regionCode: String?,
        placeId: Long?,
        tourContentId: String? = null,
        current: TravelDestination? = null,
    ): TravelDestination {
        if (current != null && isUnchanged(current, regionCode, placeId, tourContentId)) {
            return current
        }
        validateSinglePlace(placeId, tourContentId)
        val place = placeId?.let { findPlace(it) }
        val region = regionCode?.let { validateRegion(it) }
        val tourId = tourContentId?.let { validateTourContentId(it) }
        return when {
            place != null && region != null -> TravelDestination(validatePlaceInRegion(place, region), place)
            place != null -> TravelDestination(place.regionCode, place)
            else -> TravelDestination(region ?: Region.UNSPECIFIED_CODE, null, tourId)
        }
    }

    /**
     * Plan markers: the same checks as a destination (one source, tour id shape, known store; inactive
     * stores allowed) but no region, since a marker may lie outside its plan's region. Every input is
     * checked before any store is read, and the stores of the whole list come in one query.
     */
    fun resolveRefs(inputs: List<PlaceRefInput>): List<PlaceRef> {
        inputs.forEach { input ->
            validateSinglePlace(input.placeId, input.tourContentId)
            input.tourContentId?.let { validateTourContentId(it) }
        }
        val ids = inputs.mapNotNull { it.placeId }.distinct()
        val places = if (ids.isEmpty()) emptyMap() else placeRepository.findAllById(ids).associateBy { it.id }
        return inputs.map { input ->
            PlaceRef(input.placeId?.let { places[it] ?: throw unknownPlace(it) }, input.tourContentId)
        }
    }

    private fun isUnchanged(
        current: TravelDestination,
        regionCode: String?,
        placeId: Long?,
        tourContentId: String?,
    ): Boolean =
        regionCode == current.regionCode && placeId == current.place?.id && tourContentId == current.tourContentId

    private fun validateSinglePlace(placeId: Long?, tourContentId: String?) {
        if (placeId != null && tourContentId != null) {
            throw InvalidInputException(
                value = "$placeId/$tourContentId",
                message = "Choose either a store place or a tour place, not both",
            )
        }
    }

    private fun validateTourContentId(tourContentId: String): String {
        if (!TOUR_CONTENT_ID_PATTERN.matches(tourContentId)) {
            throw InvalidInputException(value = tourContentId, message = "Invalid tour content id")
        }
        return tourContentId
    }

    private fun findPlace(placeId: Long): Place =
        placeRepository.findByIdOrNull(placeId) ?: throw unknownPlace(placeId)

    private fun unknownPlace(placeId: Long) =
        InvalidInputException(value = placeId.toString(), message = "Unknown place")

    private fun validateRegion(code: String): String {
        val region = regionCatalog.find(code)
        if (region == null || !region.searchable) {
            throw InvalidInputException(value = code, message = "Unknown region code")
        }
        return region.code
    }

    private fun validatePlaceInRegion(place: Place, regionCode: String): String {
        if (!regionCatalog.isWithin(place.regionCode, regionCode)) {
            throw InvalidInputException(
                value = "$regionCode/${place.id}",
                message = "Place ${place.id} is not in region $regionCode",
            )
        }
        return regionCode
    }
}

private val TOUR_CONTENT_ID_PATTERN = Regex("^[0-9]{1,${TravelDestination.TOUR_CONTENT_ID_MAX_LENGTH}}$")
