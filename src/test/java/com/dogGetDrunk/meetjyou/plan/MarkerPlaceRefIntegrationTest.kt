package com.dogGetDrunk.meetjyou.plan

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.place.PlaceSource
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.UserPreference
import com.dogGetDrunk.meetjyou.preference.UserPreferenceRepository
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import jakarta.persistence.EntityManagerFactory
import org.hibernate.SessionFactory
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.annotation.Import
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.test.context.ActiveProfiles
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

/**
 * Markers that point at a store or a 관광공사 place, end to end over HTTP: every path that returns
 * markers carries the store's address and open state (or the tour id), post lists carry no markers,
 * and the store lookups do not grow with the number of markers on any read or write path.
 */
// Same context settings as TravelDestinationApiIntegrationTest on purpose: one cached context.
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=$TRAVEL_DESTINATION_H2_URL", "spring.jpa.properties.hibernate.generate_statistics=true",
    ],
)
@ActiveProfiles("test")
@Import(CountingTourConfig::class)
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class MarkerPlaceRefIntegrationTest : BehaviorSpec() {
    private companion object {
        const val TOUR_ID = "126508"
        const val OPEN_ADDRESS = "제주특별자치도 제주시 열린길 1"
        const val CLOSED_ADDRESS = "제주특별자치도 제주시 닫힌길 2"
    }

    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var jwt: JwtProvider
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var places: PlaceRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var companionMembers: CompanionMemberRepository
    @Autowired private lateinit var mapper: ObjectMapper
    @Autowired private lateinit var preferences: PreferenceRepository
    @Autowired private lateinit var userPreferences: UserPreferenceRepository
    @Autowired private lateinit var entityManagerFactory: EntityManagerFactory

    // A future year: parties and posts must start after now.
    private fun kst(date: String, hour: Int = 0): Instant =
        LocalDate.parse("2027-$date").atTime(hour, 0).atZone(PlanPartyWindow.ZONE).toInstant()

    private fun user(role: Role = Role.USER): User {
        val tag = UUID.randomUUID().toString().take(10)
        return users.save(User(null, tag, AuthProvider.KAKAO, tag, role))
    }

    private val admin by lazy { user(Role.ADMIN) }

    // The profile read (advanced-info) needs the preferences sign-up requires. Found or created, since
    // the database is shared with the other specs of this context.
    private fun giveRequiredPreferences(user: User) {
        val required = listOf(
            PreferenceType.GENDER to Gender.M.name,
            PreferenceType.AGE to Age.TWENTY.name,
            PreferenceType.PERSONALITY to Personality.INTROVERTED.name,
        )
        val rows = required.map { (type, name) ->
            preferences.findAllByTypeAndNameIn(type, listOf(name)).firstOrNull()
                ?: preferences.save(Preference(type, name))
        }
        userPreferences.saveAll(rows.map { UserPreference(user, it) })
    }

    private fun store(address: String = OPEN_ADDRESS, active: Boolean = true): Place =
        places.save(
            Place(
                source = PlaceSource.SBIZ, sourceKey = UUID.randomUUID().toString().take(20), name = "카페",
                branchName = null, searchName = "카페", categoryCode = "I21201", categoryName = "카페",
                regionCode = "50", roadAddress = address, lat = 33.5, lng = 126.5, active = active,
            ),
        )

    private fun call(
        method: HttpMethod,
        path: String,
        user: User,
        body: Any? = null,
        idempotencyKey: String? = null,
    ): ResponseEntity<String> {
        val headers = HttpHeaders()
        headers.contentType = MediaType.APPLICATION_JSON
        headers.setBearerAuth(jwt.generateAccessToken(user.uuid, user.role))
        idempotencyKey?.let { headers.set("Idempotency-Key", it) }
        return rest.exchange("/api/v1$path", method, HttpEntity(body, headers), String::class.java)
    }

    private fun ok(response: ResponseEntity<String>): JsonNode {
        withClue(response.body) { response.statusCode.is2xxSuccessful shouldBe true }
        return mapper.readTree(response.body)
    }

    private fun marker(name: String, day: Int, idx: Int = 0, placeId: Long? = null, tourId: String? = null) =
        mapOf(
            "lat" to 33.0, "lng" to 126.0, "date" to kst("11-%02d".format(day), 10), "dayNum" to day, "idx" to idx,
            "place" to name, "memo" to null, "placeId" to placeId, "tourContentId" to tourId,
        )

    private fun planBody(markers: List<Map<String, Any?>>) = mapOf(
        "title" to "11월", "itinStart" to kst("11-01"), "itinFinish" to kst("11-30"), "location" to "제주",
        "centerLat" to 33.0, "centerLng" to 126.0, "memo" to null, "markers" to markers,
    )

    private fun createPlan(owner: User, markers: List<Map<String, Any?>>): String =
        ok(call(HttpMethod.POST, "/plans", owner, planBody(markers))).get("uuid").asText()

    // One store marker per store, all on 11/15 (inside the parties below), so every marker is in the cut.
    private fun storeMarkers(stores: List<Place>) =
        stores.mapIndexed { i, place -> marker("store-$i", day = 15, idx = i, placeId = place.id) }

    private fun createParty(host: User, planUuid: String): String {
        val body = mapOf(
            "name" to "동행", "itinStart" to kst("11-15"), "itinFinish" to kst("11-17"), "location" to "제주",
            "capacity" to 4, "planUuid" to planUuid,
        )
        return ok(call(HttpMethod.POST, "/parties", host, body)).get("uuid").asText()
    }

    private fun createPost(host: User, partyUuid: String): String {
        val body = mapOf(
            "partyUuid" to partyUuid, "title" to "동행", "content" to "내용", "isInstant" to false,
            "companionSpec" to null, "isPlanPublic" to true,
        )
        return ok(call(HttpMethod.POST, "/posts", host, body)).get("uuid").asText()
    }

    private fun join(member: User, partyUuid: String) {
        val party = parties.findByLegacyPartyUuid(UUID.fromString(partyUuid)) ?: error("party $partyUuid missing")
        companionMembers.save(CompanionMember(party, member, CompanionRole.MEMBER))
    }

    private fun byName(markers: JsonNode): Map<String, JsonNode> = markers.associateBy { it.get("place").asText() }

    private fun JsonNode.nullField(field: String): Boolean = get(field)?.isNull ?: true

    // The four kinds of marker, as every marker path must show them.
    private fun assertPlaceRefs(markers: JsonNode, open: Place, closed: Place) {
        val m = byName(markers)
        m.keys shouldBe setOf("open", "closed", "tour", "free")
        m.getValue("open").get("placeDetail").let {
            it.get("id").asLong() shouldBe open.id
            it.get("roadAddress").asText() shouldBe OPEN_ADDRESS
            it.get("active").asBoolean() shouldBe true
        }
        m.getValue("open").nullField("tourContentId") shouldBe true
        m.getValue("closed").get("placeDetail").let {
            it.get("id").asLong() shouldBe closed.id
            it.get("roadAddress").asText() shouldBe CLOSED_ADDRESS
            it.get("active").asBoolean() shouldBe false
        }
        m.getValue("tour").nullField("placeDetail") shouldBe true
        m.getValue("tour").get("tourContentId").asText() shouldBe TOUR_ID
        m.getValue("free").nullField("placeDetail") shouldBe true
        m.getValue("free").nullField("tourContentId") shouldBe true
    }

    private fun mixedMarkers(open: Place, closed: Place) = listOf(
        marker("open", day = 15, placeId = open.id),
        marker("closed", day = 15, idx = 1, placeId = closed.id),
        marker("tour", day = 16, tourId = TOUR_ID),
        marker("free", day = 17),
    )

    // The post's plan as each of the four post lists shows it.
    private fun listedPlans(host: User, reader: User, postUuid: String): Map<String, JsonNode> {
        val lists = mapOf(
            "all posts" to ok(call(HttpMethod.GET, "/posts?size=50", reader)).get("content"),
            "posts by host" to ok(call(HttpMethod.GET, "/posts/author/${host.uuid}", reader)).get("content"),
            "my posts" to ok(call(HttpMethod.GET, "/users/me/posts", host)).get("content"),
            "advanced info" to
                ok(call(HttpMethod.GET, "/users/${host.uuid}/advanced-info", reader)).get("posts").get("content"),
        )
        return lists.mapValues { (name, content) ->
            val post = content.singleOrNull { it.get("uuid").asText() == postUuid } ?: error("$name lacks the post")
            post.get("plan")
        }
    }

    private fun assertListsHaveNoMarkers(host: User, reader: User, postUuid: String) {
        listedPlans(host, reader, postUuid).forEach { (name, plan) ->
            // Every viewer gets the party plan's cut; lists drop its markers.
            withClue(name) { plan.get("markers").size() shouldBe 0 }
        }
    }

    private fun succeeds(response: ResponseEntity<String>) {
        withClue(response.body) { response.statusCode.is2xxSuccessful shouldBe true }
    }

    // Statistics are global (the outbox poll can land in the window): noise only adds, so the
    // smaller of two runs is the request's own count. Each run gets its own fresh state from setup.
    private fun <T> statementCount(setup: () -> T, action: (T) -> Unit): Long =
        minOf(countOnce(setup, action), countOnce(setup, action))

    private fun <T> countOnce(setup: () -> T, action: (T) -> Unit): Long {
        val state = setup()
        val statistics = entityManagerFactory.unwrap(SessionFactory::class.java).statistics
        val before = statistics.prepareStatementCount
        action(state)
        return statistics.prepareStatementCount - before
    }

    init {
        extensions(SpringExtension())

        given("가게, 영업 종료 가게, 관광지, 참조 없는 마커가 있는 계획서") {
            then("마커를 돌려주는 모든 경로가 가게 주소와 영업 여부, 관광지 id를 주고, 모집글 목록만 마커가 비어 있다") {
                val owner = user()
                giveRequiredPreferences(owner)
                val member = user()
                val reader = user()
                val open = store()
                val closed = store(CLOSED_ADDRESS, active = false)
                val body = planBody(mixedMarkers(open, closed))
                val key = UUID.randomUUID().toString()

                val created = ok(call(HttpMethod.POST, "/plans", owner, body, key))
                val replayed = ok(call(HttpMethod.POST, "/plans", owner, body, key))
                val planUuid = created.get("uuid").asText()
                replayed.get("uuid").asText() shouldBe planUuid
                val replaceBody = mapOf("markers" to body["markers"])
                val replaced = ok(call(HttpMethod.PUT, "/plans/$planUuid/markers", owner, replaceBody))
                val partyUuid = createParty(owner, planUuid)
                val postUuid = createPost(owner, partyUuid)
                join(member, partyUuid)

                val adminList = ok(call(HttpMethod.GET, "/plans/user/${owner.uuid}", admin)).get("content")
                val live = mapOf(
                    "create" to created.get("markers"),
                    "idempotent replay" to replayed.get("markers"),
                    "replace" to replaced,
                    "owner plan" to ok(call(HttpMethod.GET, "/plans/$planUuid", owner)).get("markers"),
                    "owner markers" to ok(call(HttpMethod.GET, "/plans/$planUuid/markers", owner)),
                    "admin list" to adminList.single { it.get("uuid").asText() == planUuid }.get("markers"),
                    "party plan" to ok(call(HttpMethod.GET, "/parties/$partyUuid/plan", member)).get("markers"),
                    "post detail" to ok(call(HttpMethod.GET, "/posts/$postUuid", reader)).get("plan").get("markers"),
                    "party marker replace" to
                        ok(call(HttpMethod.PUT, "/parties/$partyUuid/plan/markers", owner, replaceBody)),
                )
                live.forEach { (path, markers) -> withClue(path) { assertPlaceRefs(markers, open, closed) } }
                assertListsHaveNoMarkers(owner, reader, postUuid)

                succeeds(call(HttpMethod.POST, "/parties/$partyUuid/complete", owner))
                val completedPaths = mapOf(
                    "completed party plan" to
                        ok(call(HttpMethod.GET, "/parties/$partyUuid/plan", member)).get("markers"),
                    "completed post detail" to
                        ok(call(HttpMethod.GET, "/posts/$postUuid", reader)).get("plan").get("markers"),
                )
                completedPaths.forEach { (path, markers) -> withClue(path) { assertPlaceRefs(markers, open, closed) } }
                assertListsHaveNoMarkers(owner, reader, postUuid)
            }
        }

        given("서로 다른 가게를 가리키는 마커 1개와 5개") {
            then("생성과 교체의 SQL 문 수 차이는 마커 INSERT 수 차이(4)뿐이다") {
                val owner = user()
                val stores = List(5) { store() }
                val create = { count: Int ->
                    statementCount({ }) { createPlan(owner, storeMarkers(stores.take(count))) }
                }
                (create(5) - create(1)) shouldBe 4L

                val replace = { count: Int ->
                    statementCount({ createPlan(owner, emptyList()) }) { planUuid ->
                        val markers = mapOf("markers" to storeMarkers(stores.take(count)))
                        ok(call(HttpMethod.PUT, "/plans/$planUuid/markers", owner, markers)).size() shouldBe count
                    }
                }
                (replace(5) - replace(1)) shouldBe 4L
            }
        }

        given("서로 다른 가게를 가리키는 마커 1개와 3개") {
            then("주인 조회와 관리자 목록(계획서 2개)의 SQL 문 수가 같다") {
                val stores = List(6) { store() }
                val few = user()
                val many = user()
                val fewPlan = createPlan(few, storeMarkers(stores.take(1)))
                createPlan(few, storeMarkers(stores.drop(1).take(1)))
                val manyPlan = createPlan(many, storeMarkers(stores.take(3)))
                createPlan(many, storeMarkers(stores.drop(3)))
                // Warm-up: region catalog and auth cache entries.
                call(HttpMethod.GET, "/plans/user/${few.uuid}", admin)
                call(HttpMethod.GET, "/plans/$fewPlan", few)
                call(HttpMethod.GET, "/plans/$manyPlan", many)

                val ownerRead = { owner: User, plan: String ->
                    statementCount({ }) { ok(call(HttpMethod.GET, "/plans/$plan", owner)) }
                }
                ownerRead(many, manyPlan) shouldBe ownerRead(few, fewPlan)

                val adminRead = { owner: User ->
                    statementCount({ }) { ok(call(HttpMethod.GET, "/plans/user/${owner.uuid}", admin)) }
                }
                adminRead(many) shouldBe adminRead(few)
            }

            then("파티 연결은 사본 마커 INSERT 수 차이(2)만큼, 파티장 위임과 파티 종료는 같은 수만큼 SQL 문을 쓰고, 사본은 같은 가게를 가리킨다") {
                val stores = List(3) { store() }
                val link = { count: Int ->
                    statementCount({ user().let { it to createPlan(it, storeMarkers(stores.take(count))) } }) {
                        (host, planUuid) -> createParty(host, planUuid)
                    }
                }
                (link(3) - link(1)) shouldBe 2L

                // Host with a plan of [count] store markers, its party, and one member to hand over to.
                val party = { count: Int ->
                    val host = user()
                    val member = user()
                    val partyUuid = createParty(host, createPlan(host, storeMarkers(stores.take(count))))
                    join(member, partyUuid)
                    Triple(host, member, partyUuid)
                }
                val leave = { count: Int ->
                    statementCount({ party(count) }) { (host, _, partyUuid) ->
                        succeeds(call(HttpMethod.POST, "/parties/$partyUuid/leave", host))
                    }
                }
                leave(3) shouldBe leave(1)

                val complete = { count: Int ->
                    statementCount({ party(count) }) { (host, _, partyUuid) ->
                        succeeds(call(HttpMethod.POST, "/parties/$partyUuid/complete", host))
                    }
                }
                complete(3) shouldBe complete(1)

                val (host, newHost, partyUuid) = party(3)
                succeeds(call(HttpMethod.POST, "/parties/$partyUuid/leave", host))
                val copy = ok(call(HttpMethod.GET, "/parties/$partyUuid/plan", newHost))
                copy.get("userUuid").isNull shouldBe true
                copy.get("markers").map { it.get("placeDetail").get("id").asLong() } shouldContainExactly
                    stores.map { it.id }
            }
        }
    }
}
