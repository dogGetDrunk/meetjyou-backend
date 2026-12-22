package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PostNotFoundException
import com.dogGetDrunk.meetjyou.post.PostRepository
import org.springframework.stereotype.Component
import java.util.UUID

/**
 * The entry of every `/posts/{postUuid}/...` companion route. The companion services still look a
 * companion up by its legacy party uuid, so both route families run the same checks and side effects. A
 * hidden draft has no post for anyone, its host included, and answers 404 like an unknown uuid.
 *
 * Call it from a controller, never inside a service transaction: most of those need the post row lock to
 * be their first read.
 */
@Component
class CompanionRouteResolver(private val postRepository: PostRepository) {
    fun legacyPartyUuidOf(postUuid: UUID): UUID =
        postRepository.findLegacyPartyUuidByVisibleUuid(postUuid) ?: throw PostNotFoundException(postUuid)
}
