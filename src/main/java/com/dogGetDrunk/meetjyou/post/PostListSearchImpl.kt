package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.common.util.LikePattern
import com.dogGetDrunk.meetjyou.post.view.PostViewCount
import com.dogGetDrunk.meetjyou.preference.CompPreference
import com.dogGetDrunk.meetjyou.preference.Etc
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import jakarta.persistence.EntityManager
import jakarta.persistence.criteria.AbstractQuery
import jakarta.persistence.criteria.CriteriaBuilder
import jakarta.persistence.criteria.CriteriaQuery
import jakarta.persistence.criteria.Order
import jakarta.persistence.criteria.Path
import jakarta.persistence.criteria.Predicate
import jakarta.persistence.criteria.Root
import java.time.Instant
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.query.QueryUtils
import org.springframework.data.support.PageableExecutionUtils

/** Criteria instead of JPQL text: only the requested conditions reach the query, and no client text is joined in. */
class PostListSearchImpl(private val entityManager: EntityManager) : PostListSearch {
    private val cb: CriteriaBuilder
        get() = entityManager.criteriaBuilder

    override fun searchPageIds(
        conditions: PostListConditions,
        namedSort: NamedPostSort?,
        startOfToday: Instant,
        pageable: Pageable,
    ): Page<Long> {
        val query = cb.createQuery(Long::class.javaObjectType)
        val post = query.from(Post::class.java)
        query.select(post.get(Post::id.name))
            .where(allOf(conditions, query, post))
            .orderBy(orders(namedSort, startOfToday, query, post, pageable))
        val ids = entityManager.createQuery(query)
            .setFirstResult(pageable.offset.toInt())
            .setMaxResults(pageable.pageSize)
            .resultList
        return PageableExecutionUtils.getPage(ids, pageable) { count(conditions) }
    }

    private fun count(conditions: PostListConditions): Long {
        val query = cb.createQuery(Long::class.javaObjectType)
        val post = query.from(Post::class.java)
        query.select(cb.count(post)).where(allOf(conditions, query, post))
        return entityManager.createQuery(query).singleResult
    }

    private fun allOf(
        conditions: PostListConditions,
        query: AbstractQuery<*>,
        post: Root<Post>,
    ): Predicate {
        var all = cb.and(cb.isFalse(post.get(Post::hidden.name)), cb.isTrue(post.get(Post::isPublic.name)))
        conditions.isInstant?.let { all = cb.and(all, cb.equal(post.get<Boolean>(Post::isInstant.name), it)) }
        conditions.keyword?.let { all = cb.and(all, matchesKeyword(it, post)) }
        conditions.preferences.forEach { (type, names) -> all = cb.and(all, welcomes(type, names, query, post)) }
        return all
    }

    // Both sides lowercased: MySQL's collation ignores case already, H2's does not.
    private fun matchesKeyword(keyword: PostKeyword, post: Root<Post>): Predicate {
        val pattern = LikePattern.contains(keyword.text.lowercase())
        val matches = listOf(Post::title.name, Post::content.name, Post::destination.name)
            .map { cb.like(cb.lower(post.get(it)), pattern, LikePattern.ESCAPE.single()) }
            .reduce { left, right -> cb.or(left, right) }
        if (keyword.regionCodes.isEmpty()) return matches
        return cb.or(matches, post.get<String>(Post::regionCode.name).`in`(keyword.regionCodes))
    }

    // A category the post leaves blank means anyone is welcome, so it passes too.
    private fun welcomes(
        type: PreferenceType,
        names: List<String>,
        query: AbstractQuery<*>,
        post: Root<Post>,
    ): Predicate {
        val accepted = if (type == PreferenceType.ETC) names + Etc.DONT_CARE.name else names
        return cb.or(
            cb.not(hasPreference(type, null, query, post)),
            hasPreference(type, accepted, query, post),
        )
    }

    private fun hasPreference(
        type: PreferenceType,
        names: List<String>?,
        query: AbstractQuery<*>,
        post: Root<Post>,
    ): Predicate {
        val subquery = query.subquery(Int::class.javaObjectType)
        val wanted = subquery.from(CompPreference::class.java)
        val preference: Path<Preference> = wanted.join<CompPreference, Preference>(CompPreference::preference.name)
        val ofType = cb.and(
            cb.equal(wanted.get<Post>(CompPreference::post.name), post),
            cb.equal(preference.get<PreferenceType>(Preference::type.name), type),
        )
        val named = names?.let { cb.and(ofType, preference.get<String>(Preference::name.name).`in`(it)) } ?: ofType
        subquery.select(cb.literal(1)).where(named)
        return cb.exists(subquery)
    }

    private fun orders(
        namedSort: NamedPostSort?,
        startOfToday: Instant,
        query: CriteriaQuery<*>,
        post: Root<Post>,
        pageable: Pageable,
    ): List<Order> = when (namedSort) {
        // Unknown properties fail in toOrders, which answers 400 like every other list.
        null -> QueryUtils.toOrders(pageable.sort, post, cb)
        NamedPostSort.VIEWS -> listOf(mostViewed(query, post), cb.desc(post.get<Long>(Post::id.name)))
        NamedPostSort.DEADLINE -> closestStart(startOfToday, post)
    }

    // A post nobody opened has no count row.
    private fun mostViewed(query: CriteriaQuery<*>, post: Root<Post>): Order {
        val subquery = query.subquery(Long::class.javaObjectType)
        val count = subquery.from(PostViewCount::class.java)
        subquery.select(count.get(PostViewCount::views.name))
            .where(cb.equal(count.get<Long>(PostViewCount::postId.name), post.get<Long>(Post::id.name)))
        return cb.desc(cb.coalesce(subquery, 0L))
    }

    // Posts one can still join come first, soonest start first; the rest follow, latest start first.
    private fun closestStart(startOfToday: Instant, post: Root<Post>): List<Order> {
        val start = post.get<Instant>(Post::itinStart.name)
        val open = cb.and(
            cb.equal(post.get<PostStatus>(Post::status.name), PostStatus.RECRUITING),
            cb.greaterThanOrEqualTo(start, startOfToday),
        )
        return listOf(
            cb.asc(cb.selectCase<Int>().`when`(open, 0).otherwise(1)),
            cb.asc(cb.selectCase<Instant>().`when`(open, start).otherwise(cb.nullLiteral(Instant::class.java))),
            cb.desc(start),
            cb.desc(post.get<Long>(Post::id.name)),
        )
    }
}
