### X-4 criteria-gap

- The test expects `GET /parties/{uuid}/members` with a party uuid that exists nowhere to answer 404. The approved documents give two readings, and they lead to different answers.
- **Reading for 404.** AC17 says "지워진 파티의 uuid로 옛 경로 조회 → 조회는 404". The G3 parenthetical says "이관 때 지운 파티의 uuid는 404". Read literally, both cover every old lookup route, the members list included.
- **Reading for 403.** G3 also requires the old `/parties/...` routes to behave "지금과 같게", and its list of four intended differences (name, recruitment status, times, images) does not include this answer. The documents pin the members check as membership-only. The existing `GetPartyMembersTest` case "요청자가 파티 멤버가 아닌 경우" expects `PartyMemberAccessDeniedException` (403) and is driven only by the membership lookup returning null. Under that reading, an unknown party gives the caller no membership and so answers 403, not 404.
- **What the spec settles.** The 404 for an unknown legacy party uuid (REQ-003) is written under the two-step create requirement, and its "answered before user not found" clause is about `POST /posts`. It does not clearly reach the members route. No existing HTTP test pins the members answer for an unknown party, so AC6 does not settle it either.
- **The rest of the case is settled and stays.** Every other line of the AC17 check is consistent under both readings:
  - admin `GET /parties/{uuid}`: 404
  - publish: 404 `PARTY_NOT_FOUND` (REQ-003)
  - party plan read: party lookup comes first, 404 (post-plan rules)
  - join request: lookups that decide 404 vs 403 run first (party rules)
  - image download: unknown party gives 404 "as today" (REQ-005)
- **Action.** Only the members line is removed, and the question goes under `## Questions`.

## Technique tables

### Equivalence partitioning (file scope: AC3, AC6, AC7, AC8, AC17)

| Input / state | Valid partitions | Invalid partitions |
|---|---|---|
| Legacy party uuid on old routes | uuid returned by `POST /parties` (post hidden), same uuid after publish | uuid that exists nowhere, the migrated-away case (AC17) |
| Post visibility | hidden (after `POST /parties`), visible (after `POST /posts`) | none |
| Publish request on a companion | first publish | second publish with a new key (409 `PARTY_POST_ALREADY_EXISTS`), publish on an unknown party (404) |
| Idempotency key on publish | new key, same key replayed in sequence | none here (the concurrent same key is in the MySQL test) |
| Caller | current host, applicant/member, admin | unrelated user on an unknown party |
| Old route family for the unknown uuid | admin detail, publish, party plan read, join request, image download PAR | members list: not settled, Q1 |

### Boundary values

| Ordered value | Values checked |
|---|---|
| Posts with a given legacy party uuid | 0 (hidden: absent from lists, totals unchanged), 1 (after publish: total +1), still 1 after a second attempt (409) and after a same-key replay |
| `joined` | 1 at creation, 2 after one approve |

### Decision table: publish (`POST /posts` with `partyUuid`)

| Party exists | Already visible | Same key as the earlier publish | Outcome |
|---|---|---|---|
| no | n/a | n/a | 404 `PARTY_NOT_FOUND` |
| yes | no | n/a | 200/201, post visible, name slot = title |
| yes | yes | no | 409 `PARTY_POST_ALREADY_EXISTS`, still one post |
| yes | yes | yes | same post uuid returned, still one post |

### Decision table: lookup by an unknown legacy party uuid (AC17)

| Route | Settled by | Outcome |
|---|---|---|
| admin `GET /parties/{uuid}` | AC17, G3 | 404 `PARTY_NOT_FOUND` |
| `POST /posts` | REQ-003 | 404 `PARTY_NOT_FOUND` |
| `GET /parties/{uuid}/plan` | AC17, post-plan rules (party → plan → access) | 404 |
| join request | AC17, party rules (lookup before checks) | 404 |
| image original download PAR | REQ-005 ("unknown party → 404 as today") | 404 |
| `GET /parties/{uuid}/members` | AC17 vs G3 "지금과 같게" conflict | not tested, Q1 |

### State transitions: companion created through the old two-step flow

| From | Event | To | Must not happen |
|---|---|---|---|
| (none) | `POST /parties` | hidden post, HOST member, room, plan copy | appearing in post lists or totals |
| hidden | `POST /posts` | visible, RECRUITING | a second post row |
| visible | `POST /posts` again, new key | visible (409) | a second post |
| visible, RECRUITING | join request + approve | `joined` 2 | |
| visible | `POST /parties/{uuid}/complete` | COMPLETED, CLOSED, post RECRUITMENT_COMPLETED | |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companion/LegacyTwoStepCreateAcceptanceTest.kt`

Cases: AC3, AC6, AC7, AC8, AC17

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companion

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.BIG_PAGE
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.CAPACITY
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.LOCATION
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi.Companion.PARTY_NAME
import com.dogGetDrunk.meetjyou.user.Role
import com.fasterxml.jackson.databind.JsonNode
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.context.ApplicationContext
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.util.UUID

/**
 * The old two-step creation after the companion root moved to the post: what POST /parties makes
 * (AC7), attaching the post (AC8), where the companion's values and children live (AC3), the old
 * response keys and app flow (AC6), and a party uuid that exists nowhere, as after the migration (AC17).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class LegacyTwoStepCreateAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val api by lazy { LegacyApi(context) }

    init {
        extensions(SpringExtension())

        given("AC7 옛 POST /parties 직후 모집글을 붙이기 전") {
            then("AC7 받은 partyUuid로 멤버, 신청, 계획서, 공지, 관리자 조회가 동작한다") { routesWorkBeforePost() }
            then("AC7 내 파티, 관리자 파티, 사용자별, 계획서별, 채팅방 목록에 보인다") { listedAsCompanion() }
            then("AC7 모집글 목록, 작성자별 목록, 내 모집글, 사용자 상세 정보와 총개수에는 없다") { absentFromPostLists() }
        }
        given("AC8 이어서 옛 POST /posts로 모집글을 붙이면") {
            then("AC8 목록에 나타나고 이름 자리가 모집글 제목이다") { publishShowsPost() }
            then("AC8 두 번째 붙이기는 409 PARTY_POST_ALREADY_EXISTS이고 모집글은 하나다") { secondAttachConflicts() }
            then("AC8 같은 멱등 키로 차례로 다시 보내면 같은 모집글이다") { sameKeyReplays() }
        }
        given("AC3 옛 두 단계로 만든 동행") {
            then("AC3 일정, 정원, 여행지, 인원 수, 진행 상태가 모집글 행에 있다") { valuesOnPostRow() }
            then("AC3 멤버십, 신청, 계획서 사본, 채팅방이 모집글 행을 가리키고 옛 테이블이 없다") { childrenPointAtPost() }
        }
        given("AC6 옛 경로의 응답과 흐름") {
            then("AC6 옛 파티 생성, 이름 변경, 단건 조회 응답의 키가 그대로다") { oldResponseKeys() }
            then("AC6 만들기, 붙이기, 신청, 승인, 완료가 지금처럼 동작한다") { oldAppFlow() }
        }
        given("AC17 이관 때 지워진 파티처럼 어디에도 없는 파티 uuid") {
            then("AC17 옛 경로 조회와 모집글 붙이기가 404다") { unknownPartyIsNotFound() }
        }
    }

    private fun routesWorkBeforePost() {
        val host = api.user()
        val applicant = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host, planUuid = api.personalPlan(host))

        val members = api.ok(api.get(host, "/parties/$party/members")).toList()
        api.texts(members, "userUuid") shouldContain host.uuid.toString()
        api.requestJoin(applicant, party).status shouldBe HttpStatus.CREATED.value()
        val pending = api.ok(api.get(host, "/parties/$party/join-requests"))
        api.texts(pending.path("requests").toList(), "userUuid") shouldContain applicant.uuid.toString()
        api.ok(api.get(host, "/parties/$party/plan"))
        api.ok(api.put(host, "/parties/$party/plan/notice", mapOf("content" to NOTICE)))
        api.ok(api.get(host, "/parties/$party/plan/notice")).path("content").asText() shouldBe NOTICE
        val asAdmin = api.ok(api.get(admin, "/parties/$party"))
        asAdmin.path("uuid").asText() shouldBe party.toString()
        asAdmin.path("name").asText() shouldBe PARTY_NAME
    }

    private fun listedAsCompanion() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = api.createParty(host, planUuid = api.personalPlan(host))
        val party = created.path("uuid").asText()
        val partyPlan = created.path("planUuid").asText()

        api.texts(api.items(api.ok(api.get(host, "/users/me/parties"))), "partyUuid") shouldContain party
        api.texts(api.items(api.ok(api.get(admin, "/parties?size=$BIG_PAGE"))), "uuid") shouldContain party
        api.texts(api.items(api.ok(api.get(admin, "/parties/user/${host.uuid}"))), "uuid") shouldContain party
        api.texts(api.items(api.ok(api.get(admin, "/parties/plan/$partyPlan"))), "uuid") shouldContain party
        val rooms = api.ok(api.get(host, "/chat/rooms")).path("rooms").toList()
        api.texts(rooms, "partyUuid") shouldContain party
    }

    private fun absentFromPostLists() {
        val host = api.profiledUser()
        val totalBefore = api.total(api.ok(api.get(host, "/posts?size=$BIG_PAGE")))
        val party = api.newCompanion(host).toString()

        val all = api.ok(api.get(host, "/posts?size=$BIG_PAGE"))
        api.total(all) shouldBe totalBefore
        api.texts(api.items(all), "partyUuid") shouldNotContain party
        api.total(api.ok(api.get(host, "/posts/author/${host.uuid}"))) shouldBe 0L
        api.total(api.ok(api.get(host, "/users/me/posts"))) shouldBe 0L
        api.total(api.ok(api.get(host, "/users/${host.uuid}/advanced-info")).path("posts")) shouldBe 0L
    }

    private fun publishShowsPost() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val party = api.newCompanion(host, name = "파티이름")
        val totalBefore = api.total(api.ok(api.get(host, "/posts?size=$BIG_PAGE")))

        val post = api.ok(api.publish(host, party, title = TITLE)).path("uuid").asText()

        val all = api.ok(api.get(host, "/posts?size=$BIG_PAGE"))
        api.total(all) shouldBe totalBefore + 1
        api.texts(api.items(all), "uuid") shouldContain post
        val detail = api.ok(api.get(host, "/posts/$post"))
        detail.path("partyUuid").asText() shouldBe party.toString()
        detail.path("partyName").asText() shouldBe TITLE
        api.ok(api.get(admin, "/parties/$party")).path("name").asText() shouldBe TITLE
        val mine = api.items(api.ok(api.get(host, "/users/me/parties")))
            .single { it.path("partyUuid").asText() == party.toString() }
        mine.path("name").asText() shouldBe TITLE
    }

    private fun secondAttachConflicts() {
        val host = api.user()
        val party = api.newCompanion(host)
        api.ok(api.publish(host, party))

        api.shouldFail(api.publish(host, party, title = "두번째"), HttpStatus.CONFLICT, "PARTY_POST_ALREADY_EXISTS")

        api.total(api.ok(api.get(host, "/posts/author/${host.uuid}"))) shouldBe 1L
    }

    private fun sameKeyReplays() {
        val host = api.user()
        val party = api.newCompanion(host)
        val key = UUID.randomUUID().toString()

        val first = api.ok(api.publish(host, party, key = key)).path("uuid").asText()
        val second = api.ok(api.publish(host, party, key = key)).path("uuid").asText()

        second shouldBe first
        api.total(api.ok(api.get(host, "/posts/author/${host.uuid}"))) shouldBe 1L
    }

    private fun twoStepCompanion(): Pair<JsonNode, Long> {
        val host = api.user()
        val applicant = api.user()
        val created = api.createParty(host, planUuid = api.personalPlan(host))
        val party = api.uuidOf(created, "uuid")
        api.ok(api.publish(host, party))
        api.ok(api.requestJoin(applicant, party))
        val postId = api.postRow(party)?.id ?: error("no post row for $party")
        return created to postId
    }

    private fun valuesOnPostRow() {
        val (created, postId) = twoStepCompanion()
        val row = api.jdbc.queryForMap(
            "SELECT destination, capacity, joined, progress_status FROM post WHERE id = ?", postId,
        )

        row["destination"] shouldBe LOCATION
        (row["capacity"] as Number).toInt() shouldBe CAPACITY
        (row["joined"] as Number).toInt() shouldBe 1
        row["progress_status"] shouldBe created.path("progressStatus").asText()
        val start = api.epochOf("SELECT EXTRACT(EPOCH FROM itin_start) FROM post WHERE id = ?", postId)
        val finish = api.epochOf("SELECT EXTRACT(EPOCH FROM itin_finish) FROM post WHERE id = ?", postId)
        api.sameInstant(start, Instant.parse(created.path("itinStart").asText())) shouldBe true
        api.sameInstant(finish, Instant.parse(created.path("itinFinish").asText())) shouldBe true
    }

    private fun childrenPointAtPost() {
        val (_, postId) = twoStepCompanion()

        api.count("SELECT COUNT(*) FROM companion_member WHERE post_id = ?", postId) shouldBe 1L
        api.count("SELECT COUNT(*) FROM companion_application WHERE post_id = ?", postId) shouldBe 1L
        api.count("SELECT COUNT(*) FROM companion_plan WHERE post_id = ?", postId) shouldBe 1L
        api.count("SELECT COUNT(*) FROM chat_room WHERE post_id = ?", postId) shouldBe 1L
        LEGACY_TABLES.forEach { table ->
            api.count("SELECT COUNT(*) FROM INFORMATION_SCHEMA.TABLES WHERE LOWER(TABLE_NAME) = ?", table) shouldBe 0L
        }
    }

    private fun oldResponseKeys() {
        val host = api.user()
        val admin = api.user(Role.ADMIN)
        val created = api.createParty(host)
        keys(created) shouldBe CREATE_KEYS
        val party = api.uuidOf(created, "uuid")

        keys(api.ok(api.patch(host, "/parties/$party", mapOf("name" to "새이름")))) shouldBe UPDATE_KEYS
        keys(api.ok(api.get(admin, "/parties/$party"))) shouldBe GET_KEYS
        api.ok(api.publish(host, party))
        keys(api.ok(api.get(admin, "/parties/$party"))) shouldBe GET_KEYS
    }

    private fun oldAppFlow() {
        val host = api.user()
        val applicant = api.user()
        val admin = api.user(Role.ADMIN)
        val created = api.post(host, "/parties", api.partyBody())
        created.status shouldBe HttpStatus.CREATED.value()
        val party = api.uuidOf(created.json, "uuid")

        val post = api.ok(api.publish(host, party)).path("uuid").asText()
        api.requestJoin(applicant, party).status shouldBe HttpStatus.CREATED.value()
        api.approve(host, party, applicant).status shouldBe HttpStatus.NO_CONTENT.value()
        val members = api.texts(api.ok(api.get(applicant, "/parties/$party/members")).toList(), "userUuid")
        members shouldContainExactlyInAnyOrder listOf(host, applicant).map { it.uuid.toString() }
        api.post(host, "/parties/$party/complete").status shouldBe HttpStatus.NO_CONTENT.value()

        val after = api.ok(api.get(admin, "/parties/$party"))
        after.path("progressStatus").asText() shouldBe "COMPLETED"
        after.path("recruitmentStatus").asText() shouldBe "CLOSED"
        after.path("joined").asInt() shouldBe 2
        api.ok(api.get(applicant, "/posts/$post")).path("postStatus").asText() shouldBe "RECRUITMENT_COMPLETED"
    }

    // The members list is left out on purpose: whether an unknown party answers 404 there (AC17) or
    // the membership-first 403 it gave before the move (G3) is an open question of this brick.
    private fun unknownPartyIsNotFound() {
        val user = api.user()
        val admin = api.user(Role.ADMIN)
        val gone = UUID.randomUUID()

        api.shouldFail(api.get(admin, "/parties/$gone"), HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND")
        api.shouldFail(api.publish(user, gone), HttpStatus.NOT_FOUND, "PARTY_NOT_FOUND")
        api.get(user, "/parties/$gone/plan").status shouldBe HttpStatus.NOT_FOUND.value()
        api.requestJoin(user, gone).status shouldBe HttpStatus.NOT_FOUND.value()
        api.post(user, "/parties/$gone/img/original/par/download").status shouldBe HttpStatus.NOT_FOUND.value()
    }

    private fun keys(node: JsonNode): Set<String> = node.fieldNames().asSequence().toSet()

    private companion object {
        const val NOTICE = "집합은 10시"
        const val TITLE = "모집글제목"
        val LEGACY_TABLES = listOf("party", "user_party", "party_application", "party_plan", "party_plan_marker")
        val CREATE_KEYS = setOf(
            "uuid", "name", "itinStart", "itinFinish", "destination", "region", "place", "tourContentId", "joined",
            "capacity", "createdAt", "progressStatus", "recruitmentStatus", "planUuid", "chatRoom",
        )
        val UPDATE_KEYS = setOf(
            "uuid", "itinStart", "itinFinish", "destination", "region", "place", "tourContentId", "joined",
            "capacity", "name", "createdAt", "lastEditedAt", "progressStatus", "recruitmentStatus", "planUuid",
        )
        val GET_KEYS = UPDATE_KEYS + "imageState"
    }
}
```

## Questions

- Q1: Where a party uuid exists nowhere, including a party the migration deleted, what should `GET /parties/{uuid}/members` answer? There are two readings. The first is 404 `PARTY_NOT_FOUND`, from AC17 ("조회는 404") and the G3 parenthetical ("이관 때 지운 파티의 uuid는 404"). The second is the pre-move answer, 403 `PartyMemberAccessDeniedException`, because the route checked only the caller's membership, which is what G3's "지금과 같게" asks for, and this answer is not one of the four intended differences. The same question applies to any other old route that checks membership before looking the party up. Once this is decided, the members line can be added back to the AC17 check in a later round.
