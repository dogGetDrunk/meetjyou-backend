package com.dogGetDrunk.meetjyou.acceptance.noticetime.support

import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
import io.kotest.assertions.withClue
import io.kotest.matchers.shouldBe
import org.springframework.context.ApplicationContext
import java.time.Instant
import java.util.UUID

/** What a notice answer of the new route says. */
data class NoticeView(val content: String?, val updatedAt: Instant?)

/** Writes a companion's notice and reads its modification time from the notice and the message history. */
class NoticeBoard(context: ApplicationContext) {
    val scenes = CompanionScenes(context)
    val api: LegacyApi get() = scenes.api

    /** A published companion with a plan copy and no notice yet. */
    fun planned(): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host))
    }

    fun write(
        scene: Scene,
        content: String?,
        family: RouteFamily = RouteFamily.NEW,
        by: User = scene.host,
    ): Reply = api.put(by, path(family, scene), mapOf("content" to content))

    /** Writes [content] and returns the time the new route shows for it afterwards. */
    fun written(scene: Scene, content: String, family: RouteFamily = RouteFamily.NEW): Instant {
        api.ok(write(scene, content, family))
        return seen(scene).updatedAt ?: error("no modification time for a written notice")
    }

    fun read(family: RouteFamily, scene: Scene, by: User = scene.host): JsonNode =
        api.ok(api.get(by, path(family, scene)))

    fun seen(scene: Scene, by: User = scene.host): NoticeView = view(read(RouteFamily.NEW, scene, by))

    fun view(answer: JsonNode): NoticeView = NoticeView(answer.path("content").textValue(), timeOf(answer))

    /** The modification time in an answer; the key must be there even when there is no notice. */
    fun timeOf(answer: JsonNode): Instant? {
        withClue("$UPDATED_AT in $answer") { answer.has(UPDATED_AT) shouldBe true }
        val time = answer.path(UPDATED_AT)
        return if (time.isNull) null else Instant.parse(time.asText())
    }

    fun history(scene: Scene, by: User = scene.host, query: String = ""): Reply =
        api.get(by, "/chat/rooms/${scenes.room(scene)}/messages$query")

    fun messages(scene: Scene, by: User = scene.host, query: String = ""): JsonNode =
        api.ok(history(scene, by, query))

    /** Edits the post together with its companion, whose plan becomes [planUuid]. */
    fun relink(scene: Scene, planUuid: UUID?): Reply {
        val body = api.editBody() + ("companion" to scenes.companionPart(planUuid))
        return api.put(scene.host, "/posts/${scene.post}", body)
    }

    fun copyOf(scene: Scene): UUID = api.uuidOf(scenes.planSeen(scene) ?: error("no plan"), "uuid")

    private fun path(family: RouteFamily, scene: Scene): String = "${family.of(scene)}/plan/notice"

    companion object {
        const val UPDATED_AT = "noticeUpdatedAt"
        const val FIRST = "집합은 10시"
        const val SECOND = "집합은 11시"
        val NO_NOTICE = NoticeView(null, null)
        val BLANKS = mapOf("null" to null, "빈 문자열" to "", "공백" to "  ")
    }
}
