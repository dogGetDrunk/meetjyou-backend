package com.dogGetDrunk.meetjyou.post

import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.Query
import org.springframework.data.repository.NoRepositoryBean
import org.springframework.data.repository.Repository
import org.springframework.data.repository.query.Param

/** The all-posts list in two reads: one page of ids, then those posts. Part of [PostRepository]. */
@NoRepositoryBean
interface PostListQueries : Repository<Post, Long> {
    // One page of post ids, sorted and cut on the post table alone. Joining party, place, author and plan
    // in the same query left the created_at index to the optimizer: with an empty plan table MySQL 8.0 hash
    // joins plan and then reads and sorts every post to return ten. Load the page with findAllWithAuthorByIdIn.
    @Query(value = "SELECT p.id FROM Post p", countQuery = "SELECT COUNT(p) FROM Post p")
    fun findPageIds(pageable: Pageable): Page<Long>

    // findPageIds for a client sort on an association path (e.g. plan.title). Without these joins the
    // appended order by joins the path implicitly as an inner join and drops posts that have no plan.
    @Query(
        value = """
            SELECT p.id FROM Post p JOIN p.party pa LEFT JOIN pa.place
            LEFT JOIN p.author LEFT JOIN p.plan
        """,
        countQuery = "SELECT COUNT(p) FROM Post p",
    )
    fun findPageIdsSortedByAssociation(pageable: Pageable): Page<Long>

    // The posts of one id page with what the list response reads; no order, the caller keeps the page's.
    @Query(
        """
            SELECT p FROM Post p JOIN FETCH p.party pa LEFT JOIN FETCH pa.place
            LEFT JOIN FETCH p.author LEFT JOIN FETCH p.plan
            WHERE p.id IN :ids
        """,
    )
    fun findAllWithAuthorByIdIn(@Param("ids") ids: Collection<Long>): List<Post>
}
