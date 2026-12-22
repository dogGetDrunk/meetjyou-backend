package com.dogGetDrunk.meetjyou.companion

import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort

/**
 * Clients still sort by the properties of the party that no longer exists. Translates those paths to the
 * post's own. A path the old party never had must keep failing as an unknown property (400), so it stays
 * under [PARTY], which no entity has, instead of reaching a post column that happens to share the name.
 */
object LegacyPartySort {
    private const val PARTY = "party"
    private const val POST = "post"
    private const val PLACE = "place"
    private const val IMAGE_STATE = "imageState"
    private const val RECRUITMENT_STATUS = "recruitmentStatus"

    private val RENAMED = mapOf("name" to "title", "uuid" to "legacyPartyUuid", RECRUITMENT_STATUS to "status")
    private val SAME_NAME = setOf(
        "id", "itinStart", "itinFinish", "destination", "joined", "capacity", "createdAt", "lastEditedAt",
        "progressStatus", "regionCode", "tourContentId", PLACE,
    )

    /** For lists of parties, now read from the post itself: `X`. */
    fun ofPartyList(pageable: Pageable): Pageable = translate(pageable) { order ->
        toPostOrder(order, order.property, prefix = "") ?: order.withProperty("$PARTY.${order.property}")
    }

    /** For lists of posts, which had the party below them: `party.X` becomes `X`. */
    fun ofPostList(pageable: Pageable): Pageable = translate(pageable) { order ->
        when {
            order.property == PARTY -> order.withProperty("id")
            else -> partyPropertyOf(order)?.let { toPostOrder(order, it, prefix = "") } ?: order
        }
    }

    /** For memberships and applications, whose `party` is now their `post`: `party.X` becomes `post.X`. */
    fun ofPartyChildList(pageable: Pageable): Pageable = translate(pageable) { order ->
        when {
            order.property == PARTY -> order.withProperty(POST)
            // Unknown before the move, so it stays unknown.
            order.property == POST || order.property.startsWith("$POST.") ->
                order.withProperty("$PARTY.${order.property}")
            else -> partyPropertyOf(order)?.let { toPostOrder(order, it, prefix = "$POST.") } ?: order
        }
    }

    private fun translate(pageable: Pageable, translateOrder: (Sort.Order) -> Sort.Order): Pageable {
        if (pageable.isUnpaged) return pageable
        val orders = pageable.sort.toList().filterNot { isImageState(it) }.map(translateOrder)
        return PageRequest.of(pageable.pageNumber, pageable.pageSize, Sort.by(orders))
    }

    // Every party answers the same image state now, so ordering by it orders nothing.
    private fun isImageState(order: Sort.Order): Boolean =
        order.property == IMAGE_STATE || order.property == "$PARTY.$IMAGE_STATE"

    private fun partyPropertyOf(order: Sort.Order): String? =
        order.property.takeIf { it.startsWith("$PARTY.") }?.removePrefix("$PARTY.")

    private fun toPostOrder(order: Sort.Order, partyProperty: String, prefix: String): Sort.Order? {
        val postProperty = RENAMED[partyProperty]
            ?: partyProperty.takeIf { it in SAME_NAME || it.startsWith("$PLACE.") }
            ?: return null
        val translated = order.withProperty("$prefix$postProperty")
        // CLOSED sorts before OPEN, but RECRUITING before RECRUITMENT_COMPLETED.
        return if (partyProperty == RECRUITMENT_STATUS) translated.with(opposite(order.direction)) else translated
    }

    private fun opposite(direction: Sort.Direction): Sort.Direction =
        if (direction.isAscending) Sort.Direction.DESC else Sort.Direction.ASC
}
