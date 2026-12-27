### X-1 test-defect

- The test compares every non-GET route that carries `{postUuid}` with a fixed table. This brick's approved scope adds `POST /notification-center/sent-applications/{postUuid}/read` (intent, included scope; spec, settled interfaces). The table was written for an earlier brick and cannot contain that route, so the comparison fails whatever the route does.
- The documents settle the classification. Spec REQ-002 says a COMPLETED companion allows this read, because it is the caller's own read state. Critique decision C-r1-02 accepted that, and `.claude/rules/party.md` lists the notification center read among the writes still allowed.
- The table therefore contradicts this brick's goal and AC6. The route is added to the allowed list under `## Earlier tests`. The blocked list and every other check stay as they were.

## Technique tables

Changes in this round: no expected result changes. Two locked files are rewritten because they break the static checks that `./gradlew build` runs on test sources:

- `SentApplicationReadAcceptanceTest.kt`: two lines over 120 characters and one function over the 30-line cap
- `TextLimitSourceAcceptanceTest.kt`: one function with three return statements, where the limit is two

This comes from reading the files against the detekt configuration. The gate was not run here. The other three locked files stay as they are.

### Equivalence partitioning

| Input or state | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| Post status in the room list | recruiting, recruitment completed, completed | none | AC1 |
| Rooms of the caller | none, one, several | none | AC2, AC3 |
| Post behind a room | published, hidden draft | none | AC1, AC4 |
| Messages in a room | none, some | none | AC5 |
| Application named by the read | accepted unread, rejected unread, auto-rejected unread, already read, pending | never applied, cancelled, only others applied, accepted then left, banned or became host | AC6, AC7, AC8, AC9, AC10, AC13 |
| `postUuid` | uuid of a published post | unknown uuid, old party uuid, hidden draft's uuid, not a uuid | AC6, AC10, AC11, AC21 |
| Caller | the applicant | another user, the host, not logged in | AC9, AC11, AC20 |
| Limited field in the source | annotation names the settled constant | no annotation, a number, another constant | AC18 |
| Column width declared by the entity | equal to the settled width | undeclared (255), another width | AC19 |

### Boundary value analysis

| Field | Longest accepted | First refused | Cases |
|---|---|---|---|
| Plan title, personal and companion | 20 | 21 | AC15 |
| Plan memo | 500 | 501 | AC15 |
| Post title and old party name | 20 | 21 | AC16 |
| Post content | 500 | 501 | AC16 |
| Application note | 500 | 501 | AC17 |

### Decision table

| Caller has an application on the post | Shown in the sent list | State | Result | Cases |
|---|---|---|---|---|
| yes | yes | accepted or rejected, unread | 204, only that one becomes read | AC6, AC12, AC20 |
| yes | yes | already read | 204, no change | AC7 |
| yes | yes | pending | 204, no change, a later decision is unread | AC8 |
| yes | no (left, banned, became host) | accepted | 404, no change | AC13 |
| yes | yes, but the post is a hidden draft | rejected | 404, no change, the bulk read covers it | AC21 |
| no | no | others' results only | 404, others unchanged | AC9 |
| no | no | nothing, or an unknown post | 404 | AC10 |

### State transition

| From | Event | To | Cases |
|---|---|---|---|
| pending | single read | pending, unchanged | AC8 |
| pending | accept or reject | decided, unread | AC8 |
| pending | companion completed | rejected, unread | AC6 |
| decided, unread | single read by the applicant | decided, read | AC6 |
| decided, unread | single read by anyone else | must not change | AC9, AC20 |
| decided, read | single read | decided, read | AC7 |
| rejected | applies again, rejected again | the latest one is unread, then read | AC12 |
| any unread results | bulk read | all read | AC14, AC21 |
| recruiting, closed | status change | the list shows the stored status | AC1 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/sentread/SentApplicationReadAcceptanceTest.kt`

Cases: AC6, AC7, AC8, AC9, AC10, AC11, AC12, AC13, AC14, AC20, AC21

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.sentread

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.REJECT
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.fasterxml.jackson.databind.JsonNode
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
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.util.UUID

/**
 * Reading one sent application by its post (AC6 to AC8, AC12, AC20), what the request must refuse without
 * changing anything (AC9 to AC11, AC13, AC21), and the bulk read next to it (AC14).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class SentApplicationReadAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** The whole sent list as its owner sees it; [read] is by party uuid, which a draft has too. */
    private data class Inbox(val pending: Int, val changed: Int, val total: Long, val read: Map<String, Boolean>)

    init {
        extensions(SpringExtension())
        readingOne()
        nothingToRead()
        badRequests()
        hiddenFromList()
        wholeList()
    }

    private fun readingOne() {
        given("AC6 수락된 신청과 거절된 신청이 안 읽음일 때 1건 읽음") {
            listOf(APPROVE, REJECT).forEach { verdict ->
                then("AC6 $verdict 된 신청의 postUuid로 읽으면 그 건만 읽음이고 changedCount는 1이다") { readsOnly(verdict) }
            }
            then("AC6 완료로 자동 거절된 신청도 204이고 읽음이 된다") { readsAfterCompletion() }
        }
        given("AC7 이미 읽은 신청") {
            then("AC7 다시 읽음을 요청하면 204이고 아무것도 바뀌지 않는다") { readsTwice() }
        }
        given("AC8 아직 결정되지 않은 신청에 읽음 요청") {
            listOf(APPROVE, REJECT).forEach { verdict ->
                then("AC8 204이고 나중에 $verdict 되면 안 읽음으로 나타난다") { readsBeforeDecision(verdict) }
            }
        }
        given("AC12 거절된 뒤 다시 신청해 또 거절된 모집글") {
            then("AC12 최근 신청이 읽음이 되고 changedCount에서 빠진다") { readsLatest() }
        }
        given("AC20 같은 모집글에 두 사람의 결과가 안 읽음") {
            listOf(0, 1).forEach { reader ->
                then("AC20 ${reader + 1}번째 신청자가 읽으면 그 사람의 신청만 읽음이다") { readsOwn(reader) }
            }
        }
    }

    private fun nothingToRead() {
        given("AC9 다른 사람만 신청한 모집글") {
            then("AC9 신청하지 않은 사람의 요청은 404이고 신청자의 결과는 안 읽음 그대로다") { othersOnly(byHost = false) }
            then("AC9 호스트의 요청도 404이고 신청자의 결과는 안 읽음 그대로다") { othersOnly(byHost = true) }
        }
        given("AC10 읽을 신청이 없는 모집글") {
            then("AC10 없는 모집글은 404다") { shouldBeMissing(read(api.user(), UUID.randomUUID())) }
            then("AC10 신청한 적 없는 모집글은 404다") { shouldBeMissing(read(api.user(), scenes.listed().post)) }
            then("AC10 신청을 취소한 모집글은 404다") { cancelled() }
            then("AC10 모집글 uuid 대신 옛 파티 uuid를 보내면 404이고 안 읽음 그대로다") { partyUuid() }
        }
    }

    private fun badRequests() {
        given("AC11 잘못된 요청") {
            listOf("not-a-uuid", "12345").forEach { value ->
                then("AC11 postUuid 자리의 $value 는 400이다") {
                    read(api.user(), value).status shouldBe HttpStatus.BAD_REQUEST.value()
                }
            }
            then("AC11 로그인하지 않으면 401이고 안 읽음 그대로다") { anonymous() }
        }
    }

    private fun hiddenFromList() {
        given("AC13 수락된 뒤 보낸 신청 목록에서 사라진 신청") {
            then("AC13 나간 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, member -> scenes.leave(NEW, scene, member) }
            }
            then("AC13 강퇴된 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, member -> scenes.ban(NEW, scene, member) }
            }
            then("AC13 호스트를 넘겨받은 뒤의 요청은 404이고 바뀌지 않는다") {
                hiddenAfter { scene, _ -> scenes.leave(NEW, scene, scene.host) }
            }
        }
    }

    private fun wholeList() {
        given("AC14 기존 전체 읽음") {
            then("AC14 수락과 거절 결과가 모두 읽음이 된다") { readsAll(afterOne = false) }
            then("AC14 1건을 읽은 뒤에도 나머지까지 모두 읽음이 된다") { readsAll(afterOne = true) }
        }
        given("AC21 모집글을 아직 쓰지 않은 옛 방식 동행에 보낸 신청") {
            then("AC21 숨은 모집글 uuid로는 404이고 전체 읽음으로 읽음이 된다") { draftApplication() }
            then("AC21 모집글을 쓴 뒤에는 그 postUuid로 읽을 수 있다") { publishedLater() }
        }
    }

    private fun read(user: User, post: Any): Reply = api.post(user, "$SENT/$post/read")

    private fun readAll(user: User): Reply = api.post(user, "$SENT/read")

    private fun shouldBeDone(reply: Reply) {
        withClue("HTTP ${reply.status} ${reply.body}") {
            reply.status shouldBe HttpStatus.NO_CONTENT.value()
            reply.body.isNullOrEmpty() shouldBe true
        }
    }

    private fun shouldBeMissing(reply: Reply) = api.shouldFail(reply, HttpStatus.NOT_FOUND, NOT_FOUND_CODE)

    private fun sent(user: User): JsonNode = api.ok(api.get(user, SENT))

    private fun inbox(user: User): Inbox {
        val list = sent(user)
        val read = list.path("applications").associate {
            it.path("partyUuid").asText() to it.path("read").asBoolean()
        }
        return Inbox(
            pending = list.path("pendingCount").asInt(),
            changed = list.path("changedCount").asInt(),
            total = list.path("totalCount").asLong(),
            read = read,
        )
    }

    private fun isRead(user: User, scene: Scene): Boolean? = inbox(user).read[scene.party.toString()]

    private fun decided(user: User, verdict: String, scene: Scene = scenes.listed()): Scene {
        api.ok(scenes.request(NEW, scene, user))
        api.ok(scenes.decide(NEW, scene, user, verdict))
        return scene
    }

    /** Unread results of a post, also those the sent list no longer shows. */
    private fun unreadRows(scene: Scene): Long = api.count(
        "SELECT COUNT(*) FROM companion_application WHERE post_id = ? AND applicant_read = FALSE",
        scene.postId,
    )

    private fun readsOnly(verdict: String) {
        val user = api.user()
        val results = mapOf(APPROVE to decided(user, APPROVE), REJECT to decided(user, REJECT))
        val target = results.getValue(verdict)
        api.ok(scenes.request(NEW, scenes.listed(), user))
        val before = inbox(user)
        before.changed shouldBe 2
        results.values.map { before.read[it.party.toString()] } shouldBe listOf(false, false)

        shouldBeDone(read(user, target.post))

        val expected = before.read + (target.party.toString() to true)
        inbox(user) shouldBe before.copy(changed = 1, read = expected)
    }

    private fun readsAfterCompletion() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.complete(NEW, scene))
        inbox(applicant).changed shouldBe 1

        shouldBeDone(read(applicant, scene.post))

        isRead(applicant, scene) shouldBe true
        inbox(applicant).changed shouldBe 0
    }

    private fun readsTwice() {
        val user = api.user()
        val scene = decided(user, REJECT)
        decided(user, APPROVE)
        shouldBeDone(read(user, scene.post))
        val before = sent(user)
        isRead(user, scene) shouldBe true

        shouldBeDone(read(user, scene.post))

        sent(user) shouldBe before
    }

    private fun readsBeforeDecision(verdict: String) {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        val before = sent(applicant)

        shouldBeDone(read(applicant, scene.post))

        sent(applicant) shouldBe before
        api.ok(scenes.decide(NEW, scene, applicant, verdict))
        isRead(applicant, scene) shouldBe false
        inbox(applicant).changed shouldBe 1
    }

    // The clock cannot be moved over HTTP, so the rejection is moved back past the 24 hour wait instead.
    private fun readsLatest() {
        val user = api.user()
        val scene = decided(user, REJECT)
        api.jdbc.update(
            """UPDATE companion_application SET status_changed_at = DATEADD(HOUR, -25, status_changed_at)
               WHERE post_id = ?""",
            scene.postId,
        )
        decided(user, REJECT, scene)
        inbox(user).total shouldBe 1L
        isRead(user, scene) shouldBe false

        shouldBeDone(read(user, scene.post))

        isRead(user, scene) shouldBe true
        inbox(user).changed shouldBe 0
    }

    private fun readsOwn(reader: Int) {
        val scene = scenes.listed()
        val applicants = List(2) { api.user() }
        applicants.forEach { decided(it, REJECT, scene) }
        val other = applicants[1 - reader]
        val before = inbox(other)

        shouldBeDone(read(applicants[reader], scene.post))

        isRead(applicants[reader], scene) shouldBe true
        inbox(other) shouldBe before
        isRead(other, scene) shouldBe false
    }

    private fun othersOnly(byHost: Boolean) {
        val applicant = api.user()
        val scene = decided(applicant, REJECT)

        shouldBeMissing(read(if (byHost) scene.host else api.user(), scene.post))

        isRead(applicant, scene) shouldBe false
        inbox(applicant).changed shouldBe 1
    }

    private fun cancelled() {
        val scene = scenes.listed()
        val applicant = scenes.applicant(scene)
        api.ok(scenes.cancel(NEW, scene, applicant))

        shouldBeMissing(read(applicant, scene.post))
    }

    private fun partyUuid() {
        val user = api.user()
        val scene = decided(user, REJECT)

        shouldBeMissing(read(user, scene.party))

        isRead(user, scene) shouldBe false
    }

    private fun anonymous() {
        val user = api.user()
        val scene = decided(user, REJECT)
        val uri = URI.create("http://localhost:${scenes.port}/api/v1$SENT/${scene.post}/read")
        val request = HttpRequest.newBuilder(uri).POST(HttpRequest.BodyPublishers.noBody()).build()

        val response = HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString())

        response.statusCode() shouldBe HttpStatus.UNAUTHORIZED.value()
        isRead(user, scene) shouldBe false
    }

    private fun hiddenAfter(change: (Scene, User) -> Reply) {
        val member = api.user()
        val scene = decided(member, APPROVE)
        api.ok(change(scene, member))
        isRead(member, scene) shouldBe null

        shouldBeMissing(read(member, scene.post))

        unreadRows(scene) shouldBe 1L
    }

    private fun readsAll(afterOne: Boolean) {
        val user = api.user()
        val results = listOf(decided(user, APPROVE), decided(user, REJECT), decided(user, REJECT))
        if (afterOne) shouldBeDone(read(user, results.first().post))

        shouldBeDone(readAll(user))

        val after = inbox(user)
        after.changed shouldBe 0
        after.read shouldBe results.associate { it.party.toString() to true }
    }

    private fun rejectedOnDraft(user: User): Scene {
        val draft = scenes.draft()
        api.ok(scenes.request(OLD, draft, user))
        api.ok(scenes.decide(OLD, draft, user, REJECT))
        return draft
    }

    private fun draftApplication() {
        val user = api.user()
        val draft = rejectedOnDraft(user)

        shouldBeMissing(read(user, draft.post))

        isRead(user, draft) shouldBe false
        shouldBeDone(readAll(user))
        isRead(user, draft) shouldBe true
        inbox(user).changed shouldBe 0
    }

    private fun publishedLater() {
        val user = api.user()
        val scene = scenes.publish(rejectedOnDraft(user))

        shouldBeDone(read(user, scene.post))

        isRead(user, scene) shouldBe true
    }

    private companion object {
        const val SENT = "/notification-center/sent-applications"
        const val NOT_FOUND_CODE = "SENT_APPLICATION_NOT_FOUND"
    }
}
```

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/textlimit/TextLimitSourceAcceptanceTest.kt`

Cases: AC18

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.textlimit

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import java.io.File

private const val SOURCE_ROOT = "src/main/java/com/dogGetDrunk/meetjyou"

private const val PLAN_TITLE = "PlanFields.TITLE_MAX_LENGTH"
private const val DESTINATION = "TravelDestination.NAME_MAX_LENGTH"
private const val PLAN_MEMO = "Plan.MEMO_MAX_LENGTH"
private const val MARKER_PLACE = "MarkerFields.PLACE_MAX_LENGTH"
private const val MARKER_MEMO = "Marker.MEMO_MAX_LENGTH"
private const val POST_TITLE_INPUT = "Post.TITLE_MAX_LENGTH"
private const val POST_TITLE_COLUMN = "Post.TITLE_COLUMN_LENGTH"
private const val POST_CONTENT = "Post.CONTENT_MAX_LENGTH"
private const val NOTE = "CompanionApplication.NOTE_MAX_LENGTH"

private val BLOCK_COMMENT = Regex("""/\*.*?\*/""", RegexOption.DOT_MATCHES_ALL)
private val LINE_COMMENT = Regex("""//[^\n]*""")
private val DECLARATION = Regex("""\bva[lr]\s+\w+""")
private val SIZE_MAX = Regex("""\bSize\s*\([^()]*\bmax\s*=\s*([\w.]+)""")
private val COLUMN_LENGTH = Regex("""\bColumn\s*\([^()]*\blength\s*=\s*([\w.]+)""")

/** One limited field: where it is declared and the constant its annotation has to name. */
private data class LimitedField(val path: String, val property: String, val constant: String)

private val REQUEST_FIELDS = listOf(
    LimitedField("plan/dto/CreatePlanRequest.kt", "title", PLAN_TITLE),
    LimitedField("plan/dto/UpdatePlanRequest.kt", "title", PLAN_TITLE),
    LimitedField("companion/plan/UpdatePartyPlanRequest.kt", "title", PLAN_TITLE),
    LimitedField("plan/dto/CreatePlanRequest.kt", "location", DESTINATION),
    LimitedField("plan/dto/UpdatePlanRequest.kt", "location", DESTINATION),
    LimitedField("companion/plan/UpdatePartyPlanRequest.kt", "location", DESTINATION),
    LimitedField("companion/dto/CreatePartyRequest.kt", "location", DESTINATION),
    LimitedField("companion/dto/UpdatePartyInfoRequest.kt", "location", DESTINATION),
    LimitedField("companion/dto/CompanionInfoRequest.kt", "location", DESTINATION),
    LimitedField("plan/dto/CreatePlanRequest.kt", "memo", PLAN_MEMO),
    LimitedField("plan/dto/UpdatePlanRequest.kt", "memo", PLAN_MEMO),
    LimitedField("plan/dto/CreateMarkerRequest.kt", "place", MARKER_PLACE),
    LimitedField("plan/dto/CreateMarkerRequest.kt", "memo", MARKER_MEMO),
    LimitedField("post/dto/CreatePostRequest.kt", "title", POST_TITLE_INPUT),
    LimitedField("post/dto/UpdatePostRequest.kt", "title", POST_TITLE_INPUT),
    LimitedField("companion/dto/CreatePartyRequest.kt", "name", POST_TITLE_INPUT),
    LimitedField("companion/dto/UpdatePartyNameRequest.kt", "name", POST_TITLE_INPUT),
    LimitedField("post/dto/CreatePostRequest.kt", "content", POST_CONTENT),
    LimitedField("post/dto/UpdatePostRequest.kt", "content", POST_CONTENT),
    LimitedField("companion/dto/JoinPartyRequest.kt", "applicationNote", NOTE),
)

private val ENTITY_FIELDS = listOf(
    LimitedField("plan/PlanFields.kt", "title", PLAN_TITLE),
    LimitedField("plan/PlanFields.kt", "destination", DESTINATION),
    LimitedField("plan/Plan.kt", "memo", PLAN_MEMO),
    LimitedField("plan/MarkerFields.kt", "place", MARKER_PLACE),
    LimitedField("plan/Marker.kt", "memo", MARKER_MEMO),
    LimitedField("post/Post.kt", "title", POST_TITLE_COLUMN),
    LimitedField("post/Post.kt", "content", POST_CONTENT),
    LimitedField("post/Post.kt", "destination", DESTINATION),
    LimitedField("companion/application/CompanionApplication.kt", "note", NOTE),
)

/** The annotations of [property]: the text between the declaration before it and its own. */
private fun annotationsOf(source: String, property: String): String {
    val own = Regex("""\bva[lr]\s+$property\s*:""").find(source) ?: return ""
    val before = source.substring(0, own.range.first)
    val previousEnd = DECLARATION.findAll(before).lastOrNull()?.range?.last ?: -1
    return before.substring(previousEnd + 1)
}

/** `Owner.NAME`, however the file writes it: qualified, through an import, or bare inside the owner. */
private fun qualified(written: String, source: String, file: File): String {
    val parts = written.split('.').filter { it != "Companion" }
    if (parts.size > 1) return parts.takeLast(2).joinToString(".")
    val imported = Regex("""import\s+([\w.]+)\.${parts.single()}\b""").find(source)?.groupValues?.get(1)
    val owner = imported?.split('.')?.last { it != "Companion" } ?: file.nameWithoutExtension
    return "$owner.${parts.single()}"
}

private fun declaredLimit(field: LimitedField, limit: Regex): String? {
    val file = File("$SOURCE_ROOT/${field.path}")
    val source = file.readText().replace(BLOCK_COMMENT, " ").replace(LINE_COMMENT, " ")
    val written = limit.find(annotationsOf(source, field.property))?.groupValues?.get(1)
    return written?.let { qualified(it, source, file) }
}

/**
 * AC18: each limited text has one constant, named by its request DTOs and its entity. A constant becomes a
 * number when it is compiled, so only the source text can show it. The post title is the one exception:
 * its input limit is shorter than its column.
 */
class TextLimitSourceAcceptanceTest : BehaviorSpec({
    given("AC18 글자 수 제한이 있는 요청 DTO의 필드") {
        REQUEST_FIELDS.forEach { field ->
            then("AC18 ${field.path} 의 ${field.property} 는 @Size에 ${field.constant} 를 쓴다") {
                withClue("@Size(max) of ${field.property} in ${field.path}") {
                    declaredLimit(field, SIZE_MAX) shouldBe field.constant
                }
            }
        }
    }
    given("AC18 글자 수 제한이 있는 엔티티의 필드") {
        ENTITY_FIELDS.forEach { field ->
            then("AC18 ${field.path} 의 ${field.property} 는 @Column에 ${field.constant} 를 쓴다") {
                withClue("@Column(length) of ${field.property} in ${field.path}") {
                    declaredLimit(field, COLUMN_LENGTH) shouldBe field.constant
                }
            }
        }
    }
})
```

## Earlier tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompletedWriteRouteAcceptanceTest.kt`

Contradicts: AC6, goal

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes.Companion.APPROVE
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.NEW
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.user.User
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import org.springframework.web.bind.annotation.RequestMethod
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping

/**
 * Every write route that names a post by {postUuid} is either blocked on a completed companion or allowed
 * for a stated reason (AC16). A route in neither list fails here until someone decides which it is.
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompletedWriteRouteAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    private class Blocked(val byApplicant: Boolean = false, val body: Any? = null)

    private data class Done(val scene: Scene, val member: User, val applicant: User)

    init {
        extensions(SpringExtension())

        given("AC16 모집글에 쓰는 모든 경로") {
            then("AC16 막힘이나 허용(사유) 중 정확히 하나로 분류되어 있다") { everyRouteIsClassified() }
        }
        given("AC16 완료된 동행") {
            BLOCKED.forEach { (route, rule) ->
                then("AC16 막힘: $route 는 원래 부를 수 있는 사람에게 409 PARTY_COMPLETED") { blocked(route, rule) }
            }
            then("AC16 허용: 멤버의 나가기는 204다") {
                val done = completed()
                scenes.leave(NEW, done.scene, done.member).status shouldBe NO_CONTENT
            }
            then("AC16 허용: 호스트의 완료 재시도는 204다") {
                scenes.complete(NEW, completed().scene).status shouldBe NO_CONTENT
            }
            then("AC16 허용: 자동 거절된 신청의 거절 재시도는 204다") {
                val done = completed()
                scenes.decide(NEW, done.scene, done.applicant, "reject").status shouldBe NO_CONTENT
            }
            then("AC16 이미 멤버인 사람의 승인 재시도는 204다") {
                val done = completed()
                scenes.decide(NEW, done.scene, done.member, APPROVE).status shouldBe NO_CONTENT
            }
        }
    }

    private fun completed(): Done {
        val host = api.user()
        val scene = scenes.listed(host, planUuid = api.personalPlan(host))
        val member = scenes.member(scene)
        val applicant = scenes.applicant(scene)
        api.complete(host, scene.party)
        return Done(scene, member, applicant)
    }

    private fun postWriteRoutes(): Set<String> {
        val mapping = context.getBean("requestMappingHandlerMapping", RequestMappingHandlerMapping::class.java)
        return mapping.handlerMethods.keys.flatMap { info ->
            val methods = info.methodsCondition.methods.filter { it != RequestMethod.GET }
            info.patternValues.filter { "{postUuid}" in it }.flatMap { path -> methods.map { "${it.name} $path" } }
        }.toSet()
    }

    private fun everyRouteIsClassified() {
        val routes = postWriteRoutes()
        val classified = BLOCKED.keys + ALLOWED.keys

        (BLOCKED.keys intersect ALLOWED.keys).shouldBeEmpty()
        withClue("unclassified: ${routes - classified}, missing: ${classified - routes}") {
            routes shouldBe classified
        }
    }

    private fun blocked(route: String, rule: Blocked) {
        val done = completed()
        val before = scenes.snapshot(done.scene)

        val reply = call(route, rule, done)

        api.shouldFail(reply, HttpStatus.CONFLICT, "PARTY_COMPLETED")
        scenes.snapshot(done.scene) shouldBe before
    }

    private fun call(route: String, rule: Blocked, done: Done): Reply {
        val (method, template) = route.split(" ", limit = 2)
        val path = template.removePrefix("/api/v1")
            .replace("{postUuid}", done.scene.post.toString())
            .replace("{applicantUuid}", done.applicant.uuid.toString())
            .replace("{targetUserUuid}", done.member.uuid.toString())
        val caller = if (rule.byApplicant) done.applicant else done.scene.host
        return api.call(caller, HttpMethod.valueOf(method), path, rule.body)
    }

    private companion object {
        const val POST = "/api/v1/posts/{postUuid}"
        const val SENT_APPLICATION = "/api/v1/notification-center/sent-applications/{postUuid}"
        val NO_CONTENT = HttpStatus.NO_CONTENT.value()
        val EDIT = mapOf("title" to "수정", "content" to "수정 내용", "isInstant" to false)
        val PLAN = mapOf("title" to "새 계획", "location" to "제주", "centerLat" to 33.0, "centerLng" to 126.0)

        val BLOCKED = mapOf(
            "PUT $POST" to Blocked(body = EDIT),
            "PATCH $POST/status" to Blocked(body = mapOf("status" to "RECRUITING")),
            "DELETE $POST" to Blocked(),
            "POST $POST/img/par/upload" to Blocked(),
            "DELETE $POST/img" to Blocked(),
            "POST $POST/join-requests" to Blocked(byApplicant = true, body = emptyMap<String, Any>()),
            "DELETE $POST/join-requests/me" to Blocked(byApplicant = true),
            "POST $POST/join-requests/{applicantUuid}/approve" to Blocked(),
            "POST $POST/members/{targetUserUuid}/ban" to Blocked(),
            "PUT $POST/plan" to Blocked(body = PLAN),
            "PUT $POST/plan/markers" to Blocked(body = mapOf("markers" to emptyList<Any>())),
            "PUT $POST/plan/notice" to Blocked(body = mapOf("content" to "공지")),
        )

        val ALLOWED = mapOf(
            "POST $POST/leave" to "members can still leave a finished companion",
            "POST $POST/complete" to "completing again is a retry of a reached state",
            "POST $POST/join-requests/{applicantUuid}/reject" to "completion already rejected it; a retry succeeds",
            "POST $POST/img/original/par/download" to "a read that only issues a download URL",
            "POST $SENT_APPLICATION/read" to "the caller's own read state, not a write to the companion",
        )
    }
}
```

## Questions

None.