package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.post.Post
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
    private const val PROGRESS_STATUS = "progressStatus"
    private const val ID = "id"

    // Post's own fields a client could always sort post lists by, before both became one column.
    private val POST_STATUS_ORDERS = mapOf(
        "status" to Post::recruitmentOrder.name, PROGRESS_STATUS to Post::progressOrder.name,
    )

    private val STATUS_ORDERS = POST_STATUS_ORDERS.values.toSet()

    private val RENAMED = mapOf(
        "name" to "title", "uuid" to "legacyPartyUuid",
        RECRUITMENT_STATUS to Post::recruitmentOrder.name, PROGRESS_STATUS to Post::progressOrder.name,
    )
    private val SAME_NAME = setOf(
        "id", "itinStart", "itinFinish", "destination", "joined", "capacity", "createdAt", "lastEditedAt",
        "regionCode", "tourContentId", PLACE,
    )

    /** For lists of parties, now read from the post itself: `X`. */
    fun ofPartyList(pageable: Pageable): Pageable = translate(pageable) { order ->
        toPostOrder(order, order.property, prefix = "") ?: order.withProperty("$PARTY.${order.property}")
    }

    /** For lists of posts, which had the party below them: `party.X` becomes `X`. */
    fun ofPostList(pageable: Pageable): Pageable = translate(pageable) { order ->
        when {
            order.property == PARTY -> order.withProperty("id")
            order.property in POST_STATUS_ORDERS ->
                order.withProperty(POST_STATUS_ORDERS.getValue(order.property))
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
        return PageRequest.of(pageable.pageNumber, pageable.pageSize, Sort.by(withTieBreak(orders)))
    }

    // Most posts share a status, and the database may order equal rows differently for each page, so a post
    // could show up on two pages or on none. The other sorts keep their order: created_at is read off an index.
    // The id runs in the last order's direction, as the lounge list has always ended its sorts.
    private fun withTieBreak(orders: List<Sort.Order>): List<Sort.Order> {
        val byStatus = orders.firstOrNull { it.property.substringAfterLast('.') in STATUS_ORDERS } ?: return orders
        val id = byStatus.property.replaceAfterLast('.', ID, missingDelimiterValue = ID)
        return if (orders.any { it.property == id }) orders else orders.plus(Sort.Order(orders.last().direction, id))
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
        // CLOSED sorts before OPEN, but the post's order puts recruiting first.
        return if (partyProperty == RECRUITMENT_STATUS) translated.with(opposite(order.direction)) else translated
    }

    private fun opposite(direction: Sort.Direction): Sort.Direction =
        if (direction.isAscending) Sort.Direction.DESC else Sort.Direction.ASC
}
