### X-1 test-defect

- **The disputed line is too long.** The `val shelf = lounge.shelf("둘째" ..., "셋째" ..., "첫째" ...)` line in `creationOrder` is 122 characters (134 is its UTF-8 byte count).
- **The limit is 120.** `config/detekt/detekt.yml` does not override `MaxLineLength`, and `build.gradle.kts` sets `buildUponDefaultConfig = true`, so detekt's default applies.
- **This is a defect of the test, not the product.** `CLAUDE.md` makes detekt part of `./gradlew build`, the gate is `./gradlew test build`, and new findings may not go into the baseline. No implementation can make the line pass.
- **The fix is formatting only.** The call is wrapped, one post per line. Every check, value, post order and test name is unchanged, and AC20 (newest first, oldest first, newest when no sort is sent) is still checked as before.
- **No other line in this file is over 120 characters**, nor is any in the other lounge files under `src/test`. I found this by searching the files. This run is read-only, so neither detekt nor the tests were executed.

## Technique tables

These are the round 1 conditions for the rewritten file, unchanged. The tables for the other locked files stay as in `logs/acceptance-tests-r1.md`. The answers to round 1 Q1 (a name sent without a value) and Q2 (emoji length) get no new test here, because this round judges only X-1.

### Equivalence partitions

| Value | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| Sort | none, property, `party.X`, named with or without a direction | named with another sort, unknown property | AC11, AC12, AC13, AC20 |
| View count | several, one, no count row | none | AC11 |
| Post for the deadline order | recruiting from today on, recruiting but departed, recruitment completed | none | AC12 |
| Members | several, two, host only after others left | none | AC13 |
| Conditions sent with the sort | none, keyword, keyword with a filter | none | AC11, AC20 |

### Boundary values

| Ordered value | Minimum | Maximum | Just outside |
|---|---|---|---|
| Start date in the open group | today 00:00:00 KST: first | no upper limit | yesterday 23:59:59 KST: in the later group |
| Views | 0, no count row: listed last | none | none |
| Creation time | one second apart: order still kept | none | none |

### Decision table: order

| Sort | Order | Equal values end with |
|---|---|---|
| none, `createdAt,desc` | newest first | post id descending |
| `createdAt,asc` | oldest first | post id ascending |
| `joined,desc` | most members first | post id descending |
| `views`, any direction | most viewed first | post id descending |
| `deadline`, any direction | open group by start ascending, then the rest by start descending | post id descending |
| `views` or `deadline` with another sort | 400 `INVALID_INPUT_VALUE` | not applicable |
| unknown property | 400 `INVALID_INPUT_VALUE` | not applicable |

### State transitions

| From | Event | To | Case |
|---|---|---|---|
| Open group | recruitment completed | later group | AC12 |
| Later group, start not passed | recruiting again | open group | AC12 |
| Views n | another user opens the post | moves ahead of posts with fewer views | AC11 |
| Members n | members leave | moves behind posts with more members | AC13 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/lounge/LoungeSortAcceptanceTest.kt`
Cases: AC11, AC12, AC13, AC20

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.lounge

import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Draft
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.LOUNGE_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.COMPLETED
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Lounge.Companion.RECRUITING
import com.dogGetDrunk.meetjyou.acceptance.lounge.support.Shelf
import com.google.api.client.googleapis.auth.oauth2.GoogleIdTokenVerifier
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
import java.time.Instant

/** The five lounge sorts: views (AC11), deadline (AC12), participants (AC13), newest and oldest (AC20). */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$LOUNGE_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
    GoogleIdTokenVerifier::class,
)
class LoungeSortAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext

    private val lounge by lazy { Lounge(context) }

    init {
        extensions(SpringExtension())

        given("AC11 조회순") {
            then("AC11 조회수 많은 글부터 나오고 조회 0인 글도 나오며, 보낸 방향은 무시된다") { mostViewedFirst() }
            then("AC11 조회가 늘면 앞으로 온다") { viewsMoveUp() }
        }
        given("AC12 마감 임박 순") {
            then("AC12 오늘부터 가까운 순서, 그 뒤에 출발했거나 모집 완료된 글이 늦은 시작일부터 나온다") {
                lounge.onOneKstDay { deadlineOrder() }
            }
            then("AC12 모집 완료하면 뒤로 가고 다시 모집하면 앞으로 온다") { lounge.onOneKstDay { statusMoves() } }
        }
        given("AC13 참여 인원 순") {
            then("AC13 지금 참여한 사람이 많은 글부터 나온다") { mostMembersFirst() }
        }
        given("AC20 작성 시각 순") {
            then("AC20 최신순은 내림차순, 오래된 순은 오름차순, 안 보내면 최신순이다") { creationOrder() }
        }
        given("AC20 옛 앱이 보내는 party 경로의 정렬") {
            then("AC20 조건이 있어도 없어도 그대로 동작하고 장소 없는 글이 빠지지 않는다") { legacyPaths() }
        }
        given("AC11 잘못된 정렬") {
            BAD_SORTS.forEach { (name, sorts) ->
                then("AC11 $name: 400 INVALID_INPUT_VALUE다") { refused(sorts) }
            }
        }
    }

    private fun mostViewedFirst() {
        val shelf = lounge.shelf(
            "한 번" to Draft(), "없음" to Draft(), "세 번" to Draft(), "나중에 쓴 없음" to Draft(), "두 번" to Draft(),
        )
        lounge.view(shelf["한 번"], 1)
        lounge.view(shelf["두 번"], 2)
        lounge.view(shelf["세 번"], 3)

        listOf("views", "views,desc", "views,asc").forEach { sort ->
            withClue(sort) {
                shelf.shown("sort" to sort) shouldBe listOf("세 번", "두 번", "한 번", "나중에 쓴 없음", "없음")
            }
        }
    }

    private fun viewsMoveUp() {
        val shelf = lounge.shelf("먼저 인기" to Draft(), "나중 인기" to Draft())
        lounge.view(shelf["먼저 인기"], 1)
        shelf.shown("sort" to "views") shouldBe listOf("먼저 인기", "나중 인기")

        lounge.view(shelf["나중 인기"], 2)

        shelf.shown("sort" to "views") shouldBe listOf("나중 인기", "먼저 인기")
    }

    /** Posts written in the given order, then moved to their start dates. */
    private fun starting(vararg starts: Pair<String, Instant>): Shelf {
        val shelf = lounge.shelf(*starts.map { (label, _) -> label to Draft() }.toTypedArray())
        starts.forEach { (label, start) -> lounge.moveStart(shelf[label], start) }
        return shelf
    }

    private fun deadlineOrder() {
        val api = lounge.api
        val shelf = starting(
            "모레" to api.startOf(2), "어제" to api.startOf(-1), "오늘" to api.startOf(0),
            "내일 모집 완료" to api.startOf(1), "그제" to api.startOf(-2), "내일" to api.startOf(1),
            "오늘 0시" to lounge.kstMidnight(0), "어제 끝" to lounge.kstMidnight(0).minusSeconds(1),
            "모레 모집 완료" to api.startOf(2),
        )
        lounge.setStatus(shelf["내일 모집 완료"], COMPLETED)
        lounge.setStatus(shelf["모레 모집 완료"], COMPLETED)

        listOf("deadline", "deadline,asc", "deadline,desc").forEach { sort ->
            withClue(sort) {
                shelf.shown("sort" to sort) shouldBe listOf(
                    "오늘 0시", "오늘", "내일", "모레", "모레 모집 완료", "내일 모집 완료", "어제 끝", "어제", "그제",
                )
            }
        }
    }

    private fun statusMoves() {
        val shelf = starting("내일" to lounge.api.startOf(1), "모레" to lounge.api.startOf(2))
        shelf.shown("sort" to "deadline") shouldBe listOf("내일", "모레")

        lounge.setStatus(shelf["내일"], COMPLETED)
        shelf.shown("sort" to "deadline") shouldBe listOf("모레", "내일")

        lounge.setStatus(shelf["내일"], RECRUITING)
        shelf.shown("sort" to "deadline") shouldBe listOf("내일", "모레")
    }

    private fun mostMembersFirst() {
        val shelf = lounge.shelf("둘" to Draft(), "셋이었다가 혼자" to Draft(), "셋" to Draft())
        lounge.join(shelf["둘"])
        repeat(2) { lounge.join(shelf["셋"]) }
        val left = List(2) { lounge.join(shelf["셋이었다가 혼자"]) }
        left.forEach { lounge.leave(shelf["셋이었다가 혼자"], it) }

        shelf.shown("sort" to "joined,desc") shouldBe listOf("셋", "둘", "셋이었다가 혼자")
    }

    private fun creationOrder() {
        val tag = lounge.tag()
        val shelf = lounge.shelf(
            "둘째" to Draft(content = tag),
            "셋째" to Draft(content = tag),
            "첫째" to Draft(content = tag),
        )
        lounge.setCreatedAt(shelf["첫째"], "2026-01-03 00:00:01")
        lounge.setCreatedAt(shelf["둘째"], "2026-01-03 00:00:02")
        lounge.setCreatedAt(shelf["셋째"], "2026-01-03 00:00:03")
        val newest = listOf("셋째", "둘째", "첫째")

        shelf.shown() shouldBe newest
        shelf.shown("sort" to "createdAt,desc") shouldBe newest
        shelf.shown("sort" to "createdAt,asc") shouldBe newest.reversed()
        shelf.shown("keyword" to tag) shouldBe newest
        shelf.shown("keyword" to tag, "sort" to "createdAt,desc") shouldBe newest
        shelf.shown("keyword" to tag, "sort" to "createdAt,asc") shouldBe newest.reversed()
    }

    private fun legacyPaths() {
        val tag = lounge.tag()
        val api = lounge.api
        val shelf = lounge.shelf(
            "나중" to Draft(title = "가", content = tag, start = api.startOf(5)),
            "먼저" to Draft(title = "다", content = tag, start = api.startOf(3)),
            "중간" to Draft(title = "나", content = tag, start = api.startOf(4)),
        )

        listOf(emptyArray(), arrayOf("keyword" to tag)).forEach { condition ->
            withClue(condition.toList().toString()) {
                shelf.shown(*condition, "sort" to "party.itinStart,asc") shouldBe listOf("먼저", "중간", "나중")
                shelf.shown(*condition, "sort" to "party.name,asc") shouldBe listOf("나중", "중간", "먼저")
                shelf.shown(*condition, "sort" to "party.place.name,asc").size shouldBe 3
            }
        }
    }

    private fun refused(sorts: List<String>) {
        listOf(emptyList(), listOf("keyword" to "부산", "gender" to "F")).forEach { conditions ->
            val reply = lounge.list(conditions + sorts.map { "sort" to it })
            withClue("$conditions") { lounge.api.shouldFail(reply, HttpStatus.BAD_REQUEST, "INVALID_INPUT_VALUE") }
        }
    }

    companion object {
        private val BAD_SORTS = mapOf(
            "조회순과 작성 시각을 함께 보냄" to listOf("views", "createdAt,desc"),
            "작성 시각과 마감 임박 순을 함께 보냄" to listOf("createdAt,desc", "deadline"),
            "조회순과 마감 임박 순을 함께 보냄" to listOf("views", "deadline"),
            "한 값에 조회순과 작성 시각을 함께 적음" to listOf("views,createdAt"),
            "없는 정렬" to listOf("nope,desc"),
        )
    }
}
```

## Questions

None.
