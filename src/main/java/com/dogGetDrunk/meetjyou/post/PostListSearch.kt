package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.preference.PreferenceType
import java.time.Instant
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable

/** What a visible post must match; every part is optional and all are ANDed. */
data class PostListConditions(
    val keyword: PostKeyword? = null,
    val isInstant: Boolean? = null,
    val preferences: Map<PreferenceType, List<String>> = emptyMap(),
) {
    val isEmpty: Boolean
        get() = keyword == null && isInstant == null && preferences.isEmpty()
}

/** Text to look for, and the regions whose name contains it. */
data class PostKeyword(val text: String, val regionCodes: Set<String>)

/** The conditional lounge list. Part of [PostRepository]; [PostListSearchImpl] implements it. */
interface PostListSearch {
    /**
     * One page of visible post ids. [namedSort] replaces the pageable's sort; [startOfToday] splits upcoming
     * from departed posts for [NamedPostSort.DEADLINE].
     */
    fun searchPageIds(
        conditions: PostListConditions,
        namedSort: NamedPostSort?,
        startOfToday: Instant,
        pageable: Pageable,
    ): Page<Long>
}
