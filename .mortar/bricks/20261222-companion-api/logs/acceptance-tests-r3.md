## Technique tables

The round 1 and round 2 tables still hold. No dispute is open, so no locked test changes in this round.

Reviewing the locked tests against the cases showed one uncovered partition:
- **Gap:** `CompanionInfoRequest` settles `regionCode`, `placeId` and `tourContentId`. No locked test sends them inside `companion`; they are only sent misplaced, at the top level. An implementation that dropped them would pass today.
- **Expected results:** these come from the old routes. AC2 and AC5 ask for the same answers as `POST /parties` and `PUT /parties/{uuid}`, so each story runs on both and is also pinned to a stated value.
- **Not run:** this was a read-only run, so neither the new file nor detekt was executed.

### Equivalence partitioning

| Input | Valid partitions | Invalid partitions | Cases |
|---|---|---|---|
| Destination in `companion` | text only, region only, store only, province with a store inside it, tour place with a region, tour place without a region | store outside the region, unknown region, the "unspecified" region `00` sent explicitly, unknown store, store and tour place together, tour id with a letter | AC1, AC2, AC5 |
| Destination before an edit | store, tour place | not applicable | AC5 |

### Boundary value analysis

| Value | Accepted | Rejected | Cases |
|---|---|---|---|
| Length of `tourContentId` | 20 digits | empty, 21 digits | AC1, AC2, AC5 |
| Length of `location` | 50 characters | 51 characters | AC1, AC2, AC5 |

### Decision table

| `regionCode` | `placeId` | `tourContentId` | Result | Cases |
|---|---|---|---|---|
| none | none | none | region `00`, no place | AC1, AC5 |
| given | none | none | that region | AC1, AC5 |
| none | given | none | the store's region | AC1, AC5 |
| contains the store | given | none | the region sent | AC1, AC5 |
| does not contain the store | given | none | 400, nothing written | AC2, AC5 |
| given | none | given | that region and the tour id | AC1, AC5 |
| none | none | given | region `00` and the tour id | AC1, AC5 |
| none | given | given | 400, nothing written | AC2, AC5 |

### State transitions

| From | Event | To | Must not happen | Cases |
|---|---|---|---|---|
| store destination | edit to a tour place or to text only | the new destination | the old store left behind | AC5 |
| tour destination | edit to a store | the store | the old tour id left behind | AC5 |
| any destination | refused edit | unchanged | the title or the destination saved | AC5 |

## Tests

### `src/test/java/com/dogGetDrunk/meetjyou/acceptance/companionapi/CompanionDestinationAcceptanceTest.kt`

Cases: AC1, AC2, AC5

```kotlin
package com.dogGetDrunk.meetjyou.acceptance.companionapi

import com.dogGetDrunk.meetjyou.acceptance.companion.support.COMPANION_ACCEPTANCE_H2_URL
import com.dogGetDrunk.meetjyou.acceptance.companion.support.LegacyApi
import com.dogGetDrunk.meetjyou.acceptance.companion.support.Reply
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.CompanionScenes
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.RouteFamily.OLD
import com.dogGetDrunk.meetjyou.acceptance.companionapi.support.Scene
import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.place.PlaceSource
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
import java.util.UUID

/**
 * The destination inside `companion` (region, store, tour place, free text) is stored and refused as the
 * old party routes do: on the one-request create (AC1, AC2) and on the post edit (AC5).
 */
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = ["spring.datasource.url=$COMPANION_ACCEPTANCE_H2_URL"],
)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class CompanionDestinationAcceptanceTest : BehaviorSpec() {
    @Autowired private lateinit var context: ApplicationContext
    @Autowired private lateinit var stores: PlaceRepository

    private val scenes by lazy { CompanionScenes(context) }
    private val api get() = scenes.api

    /** A destination both routes take; [fields] gets the id of a store in [STORE_REGION]. */
    private class Good(
        val name: String,
        val region: String,
        val atStore: Boolean = false,
        val tourId: String? = null,
        val location: String = LegacyApi.LOCATION,
        val fields: (Long) -> Map<String, Any?>,
    )

    private class Bad(val name: String, val fields: (Long) -> Map<String, Any?>)

    /** The destination as a reader of the post sees it. */
    private data class Seen(val location: String, val region: String, val storeId: Long?, val tourId: String?)

    init {
        extensions(SpringExtension())

        given("AC1 여행지를 담은 한 번 생성") {
            VALID.forEach { good ->
                then("AC1 ${good.name}: 옛 두 단계 생성과 같은 여행지가 저장된다") { creates(good) }
            }
        }
        given("AC2 옛 POST /parties가 거절하는 여행지") {
            INVALID.forEach { bad ->
                then("AC2 ${bad.name}: 옛 경로와 같은 400이고 아무 행도 없다") { refusesCreate(bad) }
            }
        }
        given("AC5 여행지를 바꾸는 모집글 수정") {
            VALID.forEach { good ->
                then("AC5 ${good.name}: 옛 파티 정보 수정과 같은 여행지로 바뀌고 이전 장소가 남지 않는다") { edits(good) }
            }
        }
        given("AC5 옛 파티 정보 수정이 거절하는 여행지") {
            INVALID.forEach { bad ->
                then("AC5 ${bad.name}: 옛 경로와 같은 400이고 글도 여행지도 안 바뀐다") { refusesEdit(bad) }
            }
        }
    }

    private fun store(): Long = stores.save(
        Place(
            source = PlaceSource.SBIZ, sourceKey = UUID.randomUUID().toString().take(SOURCE_KEY_LENGTH), name = "카페",
            branchName = null, searchName = "카페", categoryCode = "I21201", categoryName = "카페",
            regionCode = STORE_REGION, roadAddress = "도로명 1", lat = LAT, lng = LNG, active = true,
        ),
    ).id

    private fun seen(postUuid: String): Seen {
        val post = api.ok(api.get(api.user(), "/posts/$postUuid"))
        return Seen(
            location = post.path("location").asText(),
            region = post.path("region").path("code").asText(),
            storeId = post.path("place").path("id").takeIf { it.isNumber }?.asLong(),
            tourId = post.path("tourContentId").textValue(),
        )
    }

    private fun expected(good: Good, storeId: Long): Seen =
        Seen(good.location, good.region, storeId.takeIf { good.atStore }, good.tourId)

    /** A listed companion made through the old two steps with [destination]. */
    private fun listedAt(destination: Map<String, Any?>): Scene {
        val host = api.user()
        val made = api.ok(api.post(host, "/parties", api.partyBody() + destination))
        return scenes.publish(scenes.sceneOf(host, api.uuidOf(made, "uuid")))
    }

    private fun edit(family: RouteFamily, scene: Scene, destination: Map<String, Any?>): Reply {
        val part = scenes.companionPart() + destination
        val body = if (family == OLD) part else api.editBody() + ("companion" to part)
        return api.put(scene.host, family.of(scene), body)
    }

    private fun creates(good: Good) {
        val storeId = store()
        val fields = good.fields(storeId)

        val created = api.ok(scenes.create(api.user(), scenes.companionPart() + fields))

        val new = seen(created.path("uuid").asText())
        new shouldBe expected(good, storeId)
        new shouldBe seen(listedAt(fields).post.toString())
    }

    private fun refusesCreate(bad: Bad) {
        val host = api.user()
        val fields = bad.fields(store())

        val old = api.post(host, "/parties", api.partyBody() + fields)
        val new = scenes.create(host, scenes.companionPart() + fields)

        withClue("old ${old.body}") { old.status shouldBe HttpStatus.BAD_REQUEST.value() }
        withClue("new ${new.body}") { scenes.answer(new) shouldBe scenes.answer(old) }
        api.count("SELECT COUNT(*) FROM post WHERE author_id = ?", host.id) shouldBe 0L
        api.count("SELECT COUNT(*) FROM companion_member WHERE user_id = ?", host.id) shouldBe 0L
    }

    // Starts from the other kind of place, so a reference the edit forgets to clear shows.
    private fun edits(good: Good) {
        val storeId = store()
        val start = if (good.atStore) mapOf("tourContentId" to OTHER_TOUR_ID) else mapOf("placeId" to storeId)

        val result = scenes.onBoth { family ->
            val scene = listedAt(start)
            api.ok(edit(family, scene, good.fields(storeId)))
            seen(scene.post.toString())
        }

        result shouldBe expected(good, storeId)
    }

    private fun refusesEdit(bad: Bad) {
        val storeId = store()
        val fields = bad.fields(storeId)

        val answer = scenes.onBoth { family ->
            val scene = listedAt(mapOf("placeId" to storeId))
            val before = scenes.snapshot(scene)
            val reply = edit(family, scene, fields)
            withClue("$family HTTP ${reply.status} ${reply.body}") { scenes.snapshot(scene) shouldBe before }
            scenes.answer(reply)
        }

        answer.status shouldBe HttpStatus.BAD_REQUEST.value()
    }

    private companion object {
        const val STORE_REGION = "41111"
        const val STORE_PROVINCE = "41"
        const val OTHER_REGION = "11680"
        const val TOUR_REGION = "11110"
        const val UNSPECIFIED = "00"
        const val TOUR_ID = "126508"
        const val OTHER_TOUR_ID = "126207"
        const val TOUR_ID_MAX = 20
        const val LOCATION_MAX = 50
        const val SOURCE_KEY_LENGTH = 20
        const val LAT = 37.0
        const val LNG = 127.0
        val LONGEST_TOUR_ID = "1".repeat(TOUR_ID_MAX)
        val LONGEST_LOCATION = "가".repeat(LOCATION_MAX)

        val VALID = listOf(
            Good("여행지 이름만", UNSPECIFIED) { emptyMap() },
            Good("50자 여행지 이름", UNSPECIFIED, location = LONGEST_LOCATION) { mapOf("location" to LONGEST_LOCATION) },
            Good("지역만", OTHER_REGION) { mapOf("regionCode" to OTHER_REGION) },
            Good("매장만", STORE_REGION, atStore = true) { mapOf("placeId" to it) },
            Good("시도와 그 안의 매장", STORE_PROVINCE, atStore = true) {
                mapOf("regionCode" to STORE_PROVINCE, "placeId" to it)
            },
            Good("지역이 있는 관광공사 장소", TOUR_REGION, tourId = TOUR_ID) {
                mapOf("regionCode" to TOUR_REGION, "tourContentId" to TOUR_ID)
            },
            Good("지역이 없는 20자리 관광공사 장소", UNSPECIFIED, tourId = LONGEST_TOUR_ID) {
                mapOf("tourContentId" to LONGEST_TOUR_ID)
            },
        )

        val INVALID = listOf(
            Bad("지역 밖의 매장") { mapOf("regionCode" to OTHER_REGION, "placeId" to it) },
            Bad("없는 지역") { mapOf("regionCode" to "99999") },
            Bad("직접 보낸 미지정 지역") { mapOf("regionCode" to UNSPECIFIED) },
            Bad("없는 매장") { mapOf("placeId" to Long.MAX_VALUE) },
            Bad("매장과 관광공사 장소를 함께") { mapOf("placeId" to it, "tourContentId" to TOUR_ID) },
            Bad("글자가 섞인 관광공사 id") { mapOf("tourContentId" to "12a") },
            Bad("빈 관광공사 id") { mapOf("tourContentId" to "") },
            Bad("21자리 관광공사 id") { mapOf("tourContentId" to "${LONGEST_TOUR_ID}1") },
            Bad("51자 여행지 이름") { mapOf("location" to "${LONGEST_LOCATION}가") },
        )
    }
}
```

## Questions

None.
