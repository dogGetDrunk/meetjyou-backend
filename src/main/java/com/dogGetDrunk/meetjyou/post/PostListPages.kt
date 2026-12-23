package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.companion.LegacyPartySort
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.post.dto.PostListFilter
import java.time.Instant
import java.time.LocalDate
import org.springframework.data.domain.Page
import org.springframework.data.domain.PageImpl
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort

/** Finds one page of the lounge list: the ids first, then those posts in the same order. */
internal class PostListPages(
    private val postRepository: PostRepository,
    private val regionCatalog: RegionCatalog,
) {
    fun find(pageable: Pageable, filter: PostListFilter): Page<Post> {
        val translated = LegacyPartySort.ofPostList(pageable)
        val namedSort = NamedPostSort.of(translated.sort)
        val conditions = conditionsOf(filter)
        val ordered = if (namedSort == null) translated.withIdTieBreak() else translated
        // The plain list keeps its own query: it reads the (hidden, is_public, created_at) index backwards.
        val ids = if (namedSort == null && conditions.isEmpty) {
            findAllIds(ordered)
        } else {
            postRepository.searchPageIds(conditions, namedSort, startOfToday(), ordered)
        }
        return load(ids)
    }

    private fun conditionsOf(filter: PostListFilter) = PostListConditions(
        keyword = filter.searchText()?.let { PostKeyword(it, regionCatalog.codesMatching(it)) },
        isInstant = filter.isInstant,
        preferences = filter.wantedPreferences(),
    )

    // Ends the order with the post id, so posts with equal sort values never repeat or go missing across pages.
    private fun Pageable.withIdTieBreak(): Pageable {
        if (isUnpaged || sort.any { it.property == ID }) return this
        val direction = sort.lastOrNull()?.direction ?: Sort.Direction.DESC
        return PageRequest.of(pageNumber, pageSize, sort.and(Sort.by(direction, ID)))
    }

    private fun startOfToday(): Instant =
        LocalDate.now(PlanPartyWindow.ZONE).atStartOfDay(PlanPartyWindow.ZONE).toInstant()

    private fun findAllIds(pageable: Pageable): Page<Long> =
        if (pageable.sort.any { it.property.contains(PROPERTY_PATH_SEPARATOR) }) {
            postRepository.findPageIdsSortedByAssociation(pageable)
        } else {
            postRepository.findPageIds(pageable)
        }

    // Both reads share the caller's read-only transaction snapshot and the fetch has no inner join, so an id
    // of the page always comes back; a missing one is a defect, not a row to skip.
    private fun load(ids: Page<Long>): Page<Post> {
        if (ids.content.isEmpty()) return PageImpl(emptyList(), ids.pageable, ids.totalElements)
        val byId = postRepository.findAllWithAuthorByIdIn(ids.content).associateBy { it.id }
        val posts = ids.content.map { id -> byId[id] ?: error("post $id of the page not loaded") }
        return PageImpl(posts, ids.pageable, ids.totalElements)
    }

    private companion object {
        const val ID = "id"
        const val PROPERTY_PATH_SEPARATOR = '.'
    }
}
