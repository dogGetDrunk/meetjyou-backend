package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * PUT /posts/{uuid} takes companion fields only inside `companion` (AC5, AC6). One left at the top level
 * is refused whole, null included, so a misplaced value never looks saved. Other unknown keys are ignored.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class MisplacedCompanionFieldAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    init {
        extensions(SpringExtension())

        given("AC6 동행 칸이 companion 객체 바깥에 있는 수정 본문") {
            FIELDS.forEach { field ->
                then("AC6 $field 값이 바깥에 있으면 400이고 글도 동행도 안 바뀐다") { valueOutside(field) }
                then("AC6 $field 칸이 바깥에 null로 있어도 400이고 글도 동행도 안 바뀐다") { nullOutside(field) }
                then("AC5 AC6 온전한 companion이 있어도 $field 칸이 바깥에 있으면 400이고 아무것도 안 바뀐다") {
                    outsideNextToCompanion(field)
                }
            }
        }
        given("AC6 동행 칸이 아닌 모르는 칸이 든 수정 본문") {
            then("AC6 그 칸은 무시되고 글만 바뀐다") { unknownKeyIsIgnored() }
        }
    }

    private fun planned(): Scene {
        val host = api.user()
        return scenes.listed(host, planUuid = api.personalPlan(host))
    }

    private fun copyOf(scene: Scene): String = scenes.planSeen(scene)?.path("uuid")?.asText() ?: error("no plan")

    private fun edit(scene: Scene, extra: Map<String, Any?>): Reply =
        api.put(scene.host, "/posts/${scene.post}", api.editBody() + extra)

    /** A well-formed value of [field], so its place in the body is the only thing wrong with it. */
    private fun valueOf(field: String, scene: Scene): Any? = when (field) {
        "capacity" -> NEW_CAPACITY
        "itinStart" -> api.startOf(NEW_START_DAY).toString()
        "itinFinish" -> api.startOf(NEW_FINISH_DAY).toString()
        "location" -> "Busan"
        "regionCode" -> "11"
        "placeId" -> 1L
        "tourContentId" -> "126508"
        "planUuid" -> copyOf(scene)
        else -> error("no value for $field")
    }

    private fun shouldRefuse(scene: Scene, extra: Map<String, Any?>) {
        val before = scenes.snapshot(scene)

        val reply = edit(scene, extra)

        withClue("HTTP ${reply.status} ${reply.body}") {
            scenes.answer(reply) shouldBe Answer(HttpStatus.BAD_REQUEST.value(), "INVALID_INPUT_VALUE")
            scenes.snapshot(scene) shouldBe before
        }
    }

    private fun valueOutside(field: String) {
        val scene = planned()
        shouldRefuse(scene, mapOf(field to valueOf(field, scene)))
    }

    private fun nullOutside(field: String) {
        shouldRefuse(planned(), mapOf(field to null))
    }

    private fun outsideNextToCompanion(field: String) {
        val scene = planned()
        val companion = scenes.companionPart() + mapOf("planUuid" to copyOf(scene), "capacity" to NEW_CAPACITY)
        shouldRefuse(scene, mapOf("companion" to companion, field to valueOf(field, scene)))
    }

    private fun unknownKeyIsIgnored() {
        val scene = planned()
        val before = scenes.shown(scene)
        val plan = scenes.planSeen(scene).toString()

        api.ok(edit(scene, mapOf("someUnknownKey" to "value")))

        val after = scenes.shown(scene)
        after.path("title").asText() shouldBe "수정"
        UNCHANGED.forEach { field ->
            withClue(field) { after.path(field).toString() shouldBe before.path(field).toString() }
        }
        scenes.planSeen(scene).toString() shouldBe plan
    }

    private companion object {
        const val NEW_CAPACITY = 7
        const val NEW_START_DAY = 5L
        const val NEW_FINISH_DAY = 8L
        val FIELDS = listOf(
            "capacity", "itinStart", "itinFinish", "location", "regionCode", "placeId", "tourContentId", "planUuid",
        )
        val UNCHANGED = listOf("capacity", "itinStart", "itinFinish", "location", "planUuid")
    }
}
