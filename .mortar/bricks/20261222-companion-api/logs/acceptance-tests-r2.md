### X-1 test-defect

- `UnknownPostRouteAcceptanceTest.kt` has one 121-character line, the final comparison in `draftIsUntouched`. detekt's `MaxLineLength` allows 120. The test rules require test files to run with the project's gate commands, and `./gradlew test build` stops at `:detekt` before it runs a test.
- The expected behavior is not disputed and stays the same. AC19 and REQ-001 settle that every new route answers 404 `POST_NOT_FOUND` for an unknown uuid, a hidden draft's uuid and an old party uuid.
- Fix: the three compared values move into one helper, `stateOf`, which is read before and after the calls. The routes, callers, expected answers and compared values do not change.
- A search for lines over 120 characters finds no other in `src/test/.../acceptance`.
- The three long lines in `CompanionRouteRaceAcceptanceDockerTest.kt` stay as they are. The dispute says detekt did not report them. Acceptance files from earlier bricks under `src/dockerTest` also have lines over 120 characters.
- This was a read-only run, so neither detekt nor the tests were executed on the files below.

## Technique tables

The round 1 tables still hold. This round adds the rule decided after round 1 (human decision, acceptance-tests-r1 Q1, recorded in REQ-005): a companion field at the top level of the `PUT /posts/{postUuid}` body is 400 `INVALID_INPUT_VALUE` and nothing is written.

### Equivalence partitioning

| Input | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| Top-level keys of the edit body | post fields and `companion` only (round 1), an unknown key that is no companion field (ignored) | each of `capacity`, `itinStart`, `itinFinish`, `location`, `regionCode`, `placeId`, `tourContentId`, `planUuid` | AC5, AC6 |
| Value of a misplaced key | not applicable | a well-formed value, null | AC6 |

### Boundary value analysis

No new ordered value. The rule depends on whether the key is present, not on its value.

### Decision table

| Companion field at the top level | `companion` object | Result | Cases |
|---|---|---|---|
| none | absent | 200, post fields only (round 1) | AC6 |
| none | complete | 200, all changed (round 1) | AC5 |
| value | absent | 400 `INVALID_INPUT_VALUE`, nothing written | AC6 |
| null | absent | 400 `INVALID_INPUT_VALUE`, nothing written | AC6 |
| value | complete | 400 `INVALID_INPUT_VALUE`, nothing written | AC5, AC6 |
| none, but another unknown key | absent | 200, the key is ignored | AC6 |

### State transitions

| From | Event | To | Must not happen | Cases |
|---|---|---|---|---|
| in progress | an edit with a misplaced field | in progress, unchanged | the title saved while the companion field is dropped | AC6 |
| hidden draft | any new route with the draft's uuid | hidden draft, unchanged | a member, application or plan change | AC19 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/UnknownPostRouteAcceptanceTest.kt`

Cases: AC19

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Answer
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * Every new route finds the post first (AC19): an unknown uuid, the post uuid of a hidden draft called
 * by its own host, and an old party uuid are all 404 POST_NOT_FOUND, and the draft stays as it was.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class UnknownPostRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** {user} in [path] stands for an applicant of the companion. */
    private class Route(val method: HttpMethod, val path: String, val body: Any? = null)

    init {
        extensions(SpringExtension())

        given("AC19 새 경로에 없는 uuid, 숨은 초안의 uuid, 옛 파티 uuid") {
            ROUTES.forEach { route ->
                then("AC19 ${route.method} ${route.path}: 셋 다 404 POST_NOT_FOUND") { notFound(route) }
            }
            then("AC19 초안의 uuid로 모든 새 경로를 불러도 초안의 멤버, 신청, 계획서가 그대로다") { draftIsUntouched() }
        }
    }

    private fun call(route: Route, caller: User, uuid: UUID, applicant: User): Answer {
        val path = "/posts/$uuid${route.path.replace("{user}", applicant.uuid.toString())}"
        return scenes.answer(api.call(caller, route.method, path, route.body))
    }

    private fun notFound(route: Route) {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))
        val listed = scenes.listed(host, planUuid = api.personalPlan(host))
        val waitingOnDraft = scenes.applicant(draft)
        val waitingOnListed = scenes.applicant(listed)

        val answers = listOf(
            call(route, host, UUID.randomUUID(), waitingOnListed),
            call(route, host, draft.post, waitingOnDraft),
            call(route, host, listed.party, waitingOnListed),
        )

        answers shouldBe List(3) { Answer(HttpStatus.NOT_FOUND.value(), "POST_NOT_FOUND") }
    }

    /** Child rows, progress and plan of the draft, as its host sees them. */
    private fun stateOf(draft: Scene): List<Any> =
        listOf(scenes.childRows(draft.postId), scenes.progress(draft), scenes.planSeen(draft).toString())

    private fun draftIsUntouched() {
        val host = api.user()
        val draft = scenes.draft(host, planUuid = api.personalPlan(host))
        val applicant = scenes.applicant(draft)
        val before = stateOf(draft)

        ROUTES.forEach { call(it, host, draft.post, applicant) }

        stateOf(draft) shouldBe before
        scenes.applicationStatus(applicant, draft) shouldBe "PENDING"
        api.texts(api.ok(scenes.members(OLD, draft)).toList(), "userUuid") shouldBe listOf(host.uuid.toString())
        api.postRow(draft.party)?.hidden shouldBe true
    }

    private companion object {
        val ROUTES = listOf(
            Route(HttpMethod.POST, "/join-requests", mapOf("applicationNote" to "같이 가요")),
            Route(HttpMethod.DELETE, "/join-requests/me"),
            Route(HttpMethod.GET, "/join-requests"),
            Route(HttpMethod.POST, "/join-requests/{user}/approve"),
            Route(HttpMethod.POST, "/join-requests/{user}/reject"),
            Route(HttpMethod.GET, "/members"),
            Route(HttpMethod.POST, "/members/{user}/ban"),
            Route(HttpMethod.POST, "/leave"),
            Route(HttpMethod.POST, "/complete"),
            Route(HttpMethod.GET, "/plan"),
            Route(
                HttpMethod.PUT, "/plan",
                mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0),
            ),
            Route(HttpMethod.PUT, "/plan/markers", mapOf("markers" to emptyList<Any>())),
            Route(HttpMethod.GET, "/plan/notice"),
            Route(HttpMethod.PUT, "/plan/notice", mapOf("content" to "공지")),
        )
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/MisplacedCompanionFieldAcceptanceTest.kt`

Cases: AC5, AC6

```kotlin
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
```

## Questions

None.
