package com.dogGetDrunk.meetjyou.acceptance.visibility.support

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.TITLE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RoomSocket
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import org.springframework.context.ApplicationContext
import java.util.UUID

/**
 * Posts with a visibility and a status, made and changed over HTTP. The flags of a request are a map, so a
 * key can be left out the way an app that does not know it would.
 */
class VisiblePosts(context: ApplicationContext) {
    val scenes = CompanionScenes(context)
    val lounge = Lounge(context)
    val api: LegacyApi get() = scenes.api

    /** The one-request create. */
    fun create(
        host: User,
        flags: Map<String, Any?>,
        planUuid: UUID? = null,
        title: String = TITLE,
        key: String? = null,
    ): Reply = api.post(host, "/posts", scenes.createBody(scenes.companionPart(planUuid), title) + flags, key)

    fun made(
        host: User = api.user(),
        flags: Map<String, Any?> = PUBLIC,
        planUuid: UUID? = null,
        title: String = TITLE,
    ): Scene {
        val created = api.ok(create(host, flags, planUuid, title))
        return scenes.sceneOf(host, api.uuidOf(created.path("chatRoom"), "partyUuid"))
    }

    /** The second step of the old create. */
    fun publish(draft: Scene, flags: Map<String, Any?>, key: String? = null, title: String = TITLE): Reply =
        api.post(draft.host, "/posts", api.postBody(draft.party, title) + flags, key)

    fun edit(scene: Scene, changes: Map<String, Any?>, by: User = scene.host): Reply =
        api.put(by, "/posts/${scene.post}", api.editBody() + changes)

    fun setStatus(scene: Scene, status: String, by: User = scene.host): Reply =
        api.patch(by, "/posts/${scene.post}/status", mapOf("status" to status))

    /** Reaches [status] through the routes that exist without this brick. */
    fun bring(scene: Scene, status: String) {
        if (status == COMPLETED) api.complete(scene.host, scene.party) else api.ok(setStatus(scene, status))
    }

    fun detail(scene: Scene, by: User = scene.host): JsonNode = api.ok(api.get(by, "/posts/${scene.post}"))

    fun isPublic(node: JsonNode): Boolean =
        node.get(IS_PUBLIC)?.takeIf { it.isBoolean }?.booleanValue() ?: error("no $IS_PUBLIC in $node")

    /** How many posts of the lounge list match, whatever the page. */
    fun total(params: List<Pair<String, String>>): Long = api.total(lounge.page(params, 0, 1))

    fun watch(scene: Scene, user: User): RoomSocket {
        val room = scenes.room(scene)
        val socket = RoomSocket.connect(scenes.port, room, api.token(user))
        check(socket.isAccepted()) { "the room refused the connection" }
        return socket.subscribe("/sub/chat/room/$room/events")
    }

    /** Waits for the first event of [lastType] and returns every event that came before it. */
    fun eventsBefore(socket: RoomSocket, lastType: String): List<JsonNode> {
        val isLast = { body: JsonNode -> body.path("type").asText() == lastType }
        socket.awaitBody(isLast)
        val seen = mutableListOf<JsonNode>()
        // The awaited event is there already, so this one pass meets each earlier event once.
        socket.awaitBody { body ->
            val last = isLast(body)
            if (!last) seen.add(body)
            last
        }
        return seen
    }

    companion object {
        const val IS_PUBLIC = "isPublic"
        const val IS_PLAN_PUBLIC = "isPlanPublic"
        const val RECRUITING = "RECRUITING"
        const val CLOSED = "RECRUITMENT_COMPLETED"
        const val COMPLETED = "COMPLETED"
        const val AUTO_REJECTED = "PARTY_JOIN_AUTO_REJECTED"
        val STATUSES = listOf(RECRUITING, CLOSED, COMPLETED)
        val UNSET: Map<String, Any?> = emptyMap()
        val PUBLIC: Map<String, Any?> = mapOf(IS_PUBLIC to true)
        val PRIVATE: Map<String, Any?> = mapOf(IS_PUBLIC to false)
        val PLAN_PUBLIC: Map<String, Any?> = mapOf(IS_PLAN_PUBLIC to true)
    }
}
