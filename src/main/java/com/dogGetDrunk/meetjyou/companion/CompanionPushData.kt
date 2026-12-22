package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.post.Post

/**
 * The data every companion push carries. The old app opens a companion by `partyUuid`, the new one by
 * `postUuid`, which a hidden draft does not have.
 */
object CompanionPushData {
    private const val TYPE = "type"
    private const val PARTY_UUID = "partyUuid"
    private const val PARTY_NAME = "partyName"
    private const val POST_UUID = "postUuid"

    fun of(post: Post, type: NotificationType): Map<String, String> = buildMap {
        put(TYPE, type.name)
        put(PARTY_UUID, post.legacyPartyUuid.toString())
        put(PARTY_NAME, post.title)
        post.publicUuid?.let { put(POST_UUID, it.toString()) }
    }
}
