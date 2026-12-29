package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.auth.jwt.JwtProvider
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.place.Place
import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.place.PlaceSource
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.PostStatus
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
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.shouldBe
import org.mockito.Mockito
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.http.HttpEntity
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.http.ResponseEntity
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.yaml.snakeyaml.Yaml
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.sql.Timestamp
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID

@Suppress("LongParameterList")
@SpringBootTest(webEnvironment = RANDOM_PORT)
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
)
class SortAllowlistAcceptanceTest : BehaviorSpec() {

    @Autowired private lateinit var restTemplate: TestRestTemplate
    @Autowired private lateinit var objectMapper: ObjectMapper
    @Autowired private lateinit var jwtProvider: JwtProvider
    @Autowired private lateinit var jdbcTemplate: JdbcTemplate
    @Autowired private lateinit var userRepository: UserRepository
    @Autowired private lateinit var preferenceRepository: PreferenceRepository
    @Autowired private lateinit var userPreferenceRepository: UserPreferenceRepository
    @Autowired private lateinit var placeRepository: PlaceRepository
    @Autowired private lateinit var postRepository: PostRepository
    @Autowired private lateinit var memberRepository: CompanionMemberRepository
    @Autowired private lateinit var applicationRepository: CompanionApplicationRepository
    @Autowired private lateinit var companionPlanRepository: CompanionPlanRepository
    @Autowired private lateinit var chatRoomRepository: ChatRoomRepository
    @Autowired private lateinit var planRepository: PlanRepository
    @Autowired private lateinit var noticeRepository: NoticeRepository

    @MockBean
    private lateinit var discordAlertService: DiscordAlertService

    @Value("\${local.server.port}")
    private var port: Int = 0

    private lateinit var fixture: SortFixture
    private lateinit var lists: List<ListSpec>

    private data class SortFixture(
        val host: User,
        val member: User,
        val applicant: User,
        val hostToken: String,
        val memberToken: String,
        val applicantToken: String,
        val adminToken: String,
        val postUuidsByAgeDesc: List<String>,
        val noticeUuidsByAgeDesc: List<String>,
        val planUuid: UUID,
    )

    private data class ListSpec(
        val label: String,
        val path: String,
        val token: String,
        val itemsField: String,
        val idField: String,
        val defaultSort: String,
        val allowed: List<String>,
        val disallowed: List<String>,
    )

    private object SortListCatalog {
        private val PARTY_PREFIXED = LEGACY_PARTY_NAMES.map { "party.$it" }
        private val POST_ALLOWED = listOf(
            "createdAt",
            "joined",
            "itinStart",
            "status",
            "progressStatus",
        ) + PARTY_PREFIXED
        private val POST_DISALLOWED = listOf(
            "content",
            "title",
            "isPublic",
            "author.nickname",
            "place.name",
            "party.content",
            "party.author.nickname",
        )
        private val PARTY_DISALLOWED = listOf(
            "content",
            "title",
            "isPublic",
            "author.nickname",
            "place.roadAddress",
        )
        private val MEMBER_ALLOWED = listOf("joinedAt") + PARTY_PREFIXED
        private val MEMBER_DISALLOWED = listOf(
            "role",
            "memberStatus",
            "statusChangedAt",
            "user.email",
            "post.title",
            "post.content",
        )
        private val APP_ALLOWED = listOf("statusChangedAt", "joinedAt") + PARTY_PREFIXED
        private val APP_DISALLOWED = listOf(
            "note",
            "status",
            "appliedAt",
            "applicant.email",
            "post.title",
            "post.content",
        )
        private val PLAN_USER_DISALLOWED = listOf(
            "title",
            "memo",
            "updatedAt",
            "createdAt",
            "owner.email",
            "place.name",
        )
        private val PLAN_ME_DISALLOWED = listOf(
            "title",
            "memo",
            "itinStart",
            "createdAt",
            "owner.email",
            "place.name",
        )
        private val NOTICE_DISALLOWED = listOf("title", "body", "id", "uuid", "lastEditedAt")
        private val USER_DISALLOWED = listOf(
            "email",
            "nickname",
            "externalId",
            "status",
            "role",
            "createdAt",
            "updatedAt",
        )

        fun build(f: SortFixture): List<ListSpec> =
            postLists(f) + partyLists(f) + memberLists(f) + applicationLists(f) + planNoticeUserLists(f)

        private fun postLists(f: SortFixture): List<ListSpec> {
            val extra = listOf("views", "deadline")
            return listOf(
                ListSpec(
                    "GET /posts", "/posts", f.memberToken,
                    "content", "uuid", "createdAt,DESC", POST_ALLOWED + extra, POST_DISALLOWED,
                ),
                ListSpec(
                    "GET /posts/author/{uuid}", "/posts/author/${f.host.uuid}", f.memberToken,
                    "content", "uuid", "createdAt,DESC", POST_ALLOWED, POST_DISALLOWED + extra,
                ),
                ListSpec(
                    "GET /users/me/posts", "/users/me/posts", f.hostToken,
                    "content", "uuid", "createdAt,DESC", POST_ALLOWED, POST_DISALLOWED + extra,
                ),
                ListSpec(
                    "GET /users/{uuid}/advanced-info", "/users/${f.host.uuid}/advanced-info", f.memberToken,
                    "posts.content", "uuid", "createdAt,DESC", POST_ALLOWED, POST_DISALLOWED + extra,
                ),
            )
        }

        private fun partyLists(f: SortFixture): List<ListSpec> = listOf(
            ListSpec(
                "GET /parties", "/parties", f.adminToken,
                "content", "uuid", "createdAt,DESC", LEGACY_PARTY_NAMES, PARTY_DISALLOWED,
            ),
            ListSpec(
                "GET /parties/plan/{uuid}", "/parties/plan/${f.planUuid}", f.adminToken,
                "content", "uuid", "createdAt,DESC", LEGACY_PARTY_NAMES, PARTY_DISALLOWED,
            ),
            ListSpec(
                "GET /admin/companions", "/admin/companions", f.adminToken,
                "content", "postUuid", "createdAt,DESC", LEGACY_PARTY_NAMES, PARTY_DISALLOWED,
            ),
            ListSpec(
                "GET /admin/plans/{uuid}/companions", "/admin/plans/${f.planUuid}/companions", f.adminToken,
                "content", "postUuid", "createdAt,DESC", LEGACY_PARTY_NAMES, PARTY_DISALLOWED,
            ),
        )

        private fun memberLists(f: SortFixture): List<ListSpec> = listOf(
            ListSpec(
                "GET /parties/user/{uuid}", "/parties/user/${f.member.uuid}", f.adminToken,
                "content", "uuid", "party.createdAt,DESC", MEMBER_ALLOWED, MEMBER_DISALLOWED,
            ),
            ListSpec(
                "GET /admin/users/{uuid}/companions", "/admin/users/${f.member.uuid}/companions", f.adminToken,
                "content", "postUuid", "party.createdAt,DESC", MEMBER_ALLOWED, MEMBER_DISALLOWED,
            ),
            ListSpec(
                "GET /users/me/parties", "/users/me/parties", f.memberToken,
                "content", "partyUuid", "joinedAt,DESC", MEMBER_ALLOWED, MEMBER_DISALLOWED,
            ),
            ListSpec(
                "GET /users/me/companions", "/users/me/companions", f.memberToken,
                "content", "postUuid", "joinedAt,DESC", MEMBER_ALLOWED, MEMBER_DISALLOWED,
            ),
        )

        private fun applicationLists(f: SortFixture): List<ListSpec> = listOf(
            ListSpec(
                "GET /users/me/applications", "/users/me/applications", f.applicantToken,
                "content", "partyUuid", "statusChangedAt,DESC", APP_ALLOWED, APP_DISALLOWED,
            ),
            ListSpec(
                "GET /notification-center/received-applications",
                "/notification-center/received-applications",
                f.hostToken,
                "applications",
                "partyUuid",
                "joinedAt,DESC",
                APP_ALLOWED,
                APP_DISALLOWED,
            ),
            ListSpec(
                "GET /notification-center/sent-applications",
                "/notification-center/sent-applications",
                f.applicantToken,
                "applications",
                "partyUuid",
                "statusChangedAt,DESC",
                APP_ALLOWED,
                APP_DISALLOWED,
            ),
        )

        private fun planNoticeUserLists(f: SortFixture): List<ListSpec> = listOf(
            ListSpec(
                "GET /plans/user/{uuid}", "/plans/user/${f.member.uuid}", f.adminToken,
                "content", "uuid", "itinStart,DESC", listOf("itinStart"), PLAN_USER_DISALLOWED,
            ),
            ListSpec(
                "GET /users/me/plans", "/users/me/plans", f.memberToken,
                "content", "uuid", "updatedAt,DESC", listOf("updatedAt"), PLAN_ME_DISALLOWED,
            ),
            ListSpec(
                "GET /notices", "/notices", f.memberToken,
                "content", "uuid", "createdAt,DESC", listOf("createdAt"), NOTICE_DISALLOWED,
            ),
            ListSpec(
                "GET /notification-center/notices", "/notification-center/notices", f.memberToken,
                "notices", "uuid", "createdAt,DESC", listOf("createdAt"), NOTICE_DISALLOWED,
            ),
            ListSpec(
                "GET /users", "/users", f.adminToken,
                "content", "uuid", "id,ASC", listOf("id"), USER_DISALLOWED,
            ),
        )
    }

    private fun seedPreferences(): List<Preference> = listOf(
        preferenceRepository.save(Preference(PreferenceType.GENDER, Gender.M.name)),
        preferenceRepository.save(Preference(PreferenceType.AGE, Age.TWENTY.name)),
        preferenceRepository.save(Preference(PreferenceType.PERSONALITY, Personality.INTROVERTED.name)),
    )

    private fun seedUser(prefix: String, role: Role, prefs: List<Preference>): User {
        val user = userRepository.save(
            User(
                email = "$prefix@test.local",
                nickname = prefix.take(MAX_NICK_LEN),
                authProvider = AuthProvider.KAKAO,
                externalId = "ext-$prefix",
                role = role,
            ),
        )
        prefs.forEach { userPreferenceRepository.save(UserPreference(user, it)) }
        return user
    }

    private fun seedPlace(key: String, name: String): Place = placeRepository.save(
        Place(
            source = PlaceSource.SBIZ,
            sourceKey = key,
            name = name,
            branchName = null,
            searchName = name,
            categoryCode = "Q1",
            categoryName = "Cafe",
            regionCode = "11",
            roadAddress = "Seoul Test-ro 1",
            lat = 37.5,
            lng = 127.0,
            active = true,
        ),
    )

    private fun seedPost(
        host: User,
        member: User,
        title: String,
        joined: Int,
        capacity: Int,
        status: PostStatus,
        itinStart: Instant,
        createdAt: Instant,
        place: Place?,
    ): Post {
        val post = Post(itinStart, itinStart.plus(TWO_DAYS, ChronoUnit.DAYS), "Seoul", joined, capacity, title)
        post.publish(host, title, "body-$title", isInstant = false)
        post.status = status
        post.place = place
        val saved = postRepository.saveAndFlush(post)
        val ts = Timestamp.from(createdAt)
        jdbcTemplate.update(
            "UPDATE post SET created_at = ?, last_edited_at = ? WHERE id = ?",
            ts,
            ts,
            saved.id,
        )
        memberRepository.save(CompanionMember(saved, host, CompanionRole.HOST, createdAt))
        memberRepository.save(CompanionMember.acceptedMember(saved, member, createdAt))
        chatRoomRepository.save(ChatRoom(saved))
        return saved
    }

    private fun seedPostsAndPlan(
        host: User,
        member: User,
        applicant: User,
        base: Instant,
    ): Pair<List<Post>, UUID> {
        val place1 = seedPlace("sl-p1", "AlphaPlace")
        val place2 = seedPlace("sl-p2", "BetaPlace")
        val p1 = seedPost(
            host, member, "Alpha", 2, 5,
            PostStatus.RECRUITING, base.plus(5, ChronoUnit.DAYS), base, place1,
        )
        val p2 = seedPost(
            host, member, "Beta", 2, 4,
            PostStatus.RECRUITMENT_COMPLETED, base.plus(10, ChronoUnit.DAYS), base.plusSeconds(10), null,
        )
        val p3 = seedPost(
            host, member, "Gamma", 3, 6,
            PostStatus.COMPLETED, base.plus(15, ChronoUnit.DAYS), base.plusSeconds(20), place2,
        )
        val cp1 = companionPlanRepository.save(CompanionPlan("PartyPlan1", "Seoul", 37.5, 127.0, p1))
        applicationRepository.save(CompanionApplication.submit(p1, applicant, "n1", base))
        applicationRepository.save(CompanionApplication.submit(p2, applicant, "n2", base.plusSeconds(10)))
        return listOf(p1, p2, p3) to cp1.uuid
    }

    private fun seedPersonalPlansAndNotices(member: User, base: Instant): List<Notice> {
        val plan1 = planRepository.saveAndFlush(
            Plan(
                "Plan1", base.plus(5, ChronoUnit.DAYS), base.plus(7, ChronoUnit.DAYS),
                "Seoul", 37.5, 127.0, owner = member,
            ),
        )
        val plan2 = planRepository.saveAndFlush(
            Plan(
                "Plan2", base.plus(10, ChronoUnit.DAYS), base.plus(12, ChronoUnit.DAYS),
                "Busan", 35.1, 129.0, owner = member,
            ),
        )
        val t10 = Timestamp.from(base.plusSeconds(10))
        jdbcTemplate.update("UPDATE plan SET updated_at = ? WHERE id = ?", Timestamp.from(base), plan1.id)
        jdbcTemplate.update("UPDATE plan SET updated_at = ? WHERE id = ?", t10, plan2.id)
        val n1 = noticeRepository.saveAndFlush(Notice("Notice1", "Body1"))
        val n2 = noticeRepository.saveAndFlush(Notice("Notice2", "Body2"))
        jdbcTemplate.update("UPDATE notice SET created_at = ? WHERE id = ?", Timestamp.from(base), n1.id)
        jdbcTemplate.update("UPDATE notice SET created_at = ? WHERE id = ?", t10, n2.id)
        return listOf(n2, n1)
    }

    private fun seedFixture(): SortFixture {
        val prefs = seedPreferences()
        val host = seedUser("slhost", Role.USER, prefs)
        val member = seedUser("slmem", Role.USER, prefs)
        val applicant = seedUser("slapp", Role.USER, prefs)
        val admin = seedUser("sladm", Role.ADMIN, prefs)
        val base = Instant.now().minus(ONE_DAY, ChronoUnit.DAYS).truncatedTo(ChronoUnit.SECONDS)
        val (posts, planUuid) = seedPostsAndPlan(host, member, applicant, base)
        val notices = seedPersonalPlansAndNotices(member, base)
        return SortFixture(
            host = host,
            member = member,
            applicant = applicant,
            hostToken = jwtProvider.generateAccessToken(host.uuid, Role.USER),
            memberToken = jwtProvider.generateAccessToken(member.uuid, Role.USER),
            applicantToken = jwtProvider.generateAccessToken(applicant.uuid, Role.USER),
            adminToken = jwtProvider.generateAccessToken(admin.uuid, Role.ADMIN),
            postUuidsByAgeDesc = posts.reversed().map { it.uuid.toString() },
            noticeUuidsByAgeDesc = notices.map { it.uuid.toString() },
            planUuid = planUuid,
        )
    }

    private fun get(path: String, token: String): ResponseEntity<String> {
        val headers = HttpHeaders().apply { setBearerAuth(token) }
        return restTemplate.exchange(
            URI.create("http://localhost:$port/api/v1$path"),
            HttpMethod.GET,
            HttpEntity<Void>(headers),
            String::class.java,
        )
    }

    private fun idsOf(response: ResponseEntity<String>, itemsField: String, idField: String): List<String> {
        var node = objectMapper.readTree(response.body)
        itemsField.split(".").forEach { node = node.get(it) }
        return node.map { it.get(idField).asText() }
    }

    private fun assertRejectedSort(response: ResponseEntity<String>, clue: String) {
        withClue(clue) {
            response.statusCode.value() shouldBe HTTP_BAD_REQUEST
            val body = objectMapper.readTree(response.body)
            body.get("errorCode").asText() shouldBe ErrorCode.INVALID_INPUT_VALUE.name
            body.get("values").map { it.asText() } shouldBe listOf(SORT_PARAM)
        }
    }

    private fun snapshotOperationalAlertCount(): Int =
        Mockito.mockingDetails(discordAlertService).invocations.count { invocation ->
            when (invocation.method.name) {
                "sendAlert" -> (invocation.arguments[1] as? Int ?: 0) >= HTTP_SERVER_ERROR
                "sendObservationAlert", "sendOperationalAlert" -> true
                else -> false
            }
        }

    private fun findMaxPageSize(node: Any?): List<Any?> = when (node) {
        is Map<*, *> -> node.entries.flatMap { (k, v) ->
            val key = k?.toString().orEmpty()
            if (key == MAX_PAGE_SIZE_KEY || key == FULL_MAX_PAGE_SIZE_KEY) listOf(v) else findMaxPageSize(v)
        }
        is List<*> -> node.flatMap { findMaxPageSize(it) }
        else -> emptyList()
    }

    private fun encode(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20")

    init {
        extensions(SpringExtension())

        beforeSpec {
            fixture = seedFixture()
            lists = SortListCatalog.build(fixture)
        }

        given("AC6: all 20 paged lists") {
            `when`("requested without sort and with their explicit default sort") {
                then("AC6: both return 200 with the exact same item order") {
                    lists.forEach { spec ->
                        val withoutSort = get(spec.path, spec.token)
                        val withDefault = get("${spec.path}?sort=${spec.defaultSort}", spec.token)
                        withClue(spec.label) {
                            withoutSort.statusCode.value() shouldBe HTTP_OK
                            withDefault.statusCode.value() shouldBe HTTP_OK
                            val defaultIds = idsOf(withoutSort, spec.itemsField, spec.idField)
                            defaultIds.shouldNotBeEmpty()
                            idsOf(withDefault, spec.itemsField, spec.idField) shouldBe defaultIds
                        }
                    }
                }
            }
        }

        given("AC7: app default post list requests") {
            `when`("GET /posts and GET /posts/author/{uuid} are called with sort=createdAt,DESC") {
                then("AC7: both return 200 ordered newest first") {
                    val lounge = get("/posts?sort=createdAt,DESC", fixture.memberToken)
                    val byAuthor = get("/posts/author/${fixture.host.uuid}?sort=createdAt,DESC", fixture.memberToken)

                    lounge.statusCode.value() shouldBe HTTP_OK
                    byAuthor.statusCode.value() shouldBe HTTP_OK
                    idsOf(lounge, "content", "uuid") shouldBe fixture.postUuidsByAgeDesc
                    idsOf(byAuthor, "content", "uuid") shouldBe fixture.postUuidsByAgeDesc
                }
            }
        }

        given("AC8: every allowed sort name in both ASC and DESC on all 20 lists") {
            `when`("each list is queried with every allowed property in both directions") {
                then("AC8: every call returns 200 and notice lists stay newest first even for ASC") {
                    lists.forEach { spec ->
                        spec.allowed.forEach { name ->
                            listOf("ASC", "DESC").forEach { dir ->
                                val res = get("${spec.path}?sort=$name,$dir", spec.token)
                                withClue("${spec.label} sort=$name,$dir") {
                                    res.statusCode.value() shouldBe HTTP_OK
                                }
                            }
                        }
                    }
                    val noticesAsc = get("/notices?sort=createdAt,ASC", fixture.memberToken)
                    val centerAsc = get("/notification-center/notices?sort=createdAt,ASC", fixture.memberToken)
                    idsOf(noticesAsc, "content", "uuid") shouldBe fixture.noticeUuidsByAgeDesc
                    idsOf(centerAsc, "notices", "uuid") shouldBe fixture.noticeUuidsByAgeDesc
                }
            }
        }

        given("AC9: real entity properties outside the allowlist on all 20 lists") {
            `when`("each list is sorted by a disallowed own or associated property") {
                then("AC9: every call returns 400 INVALID_INPUT_VALUE naming sort with no operational alert") {
                    val alertsBefore = snapshotOperationalAlertCount()
                    lists.forEach { spec ->
                        spec.disallowed.forEach { prop ->
                            val res = get("${spec.path}?sort=$prop,ASC", spec.token)
                            assertRejectedSort(res, "${spec.label} sort=$prop,ASC")
                        }
                    }
                    snapshotOperationalAlertCount() shouldBe alertsBefore
                }
            }
        }

        given("AC10: non-existent, mixed, and multi-property sort parameters") {
            `when`("unknown or mixed allowed+disallowed properties are sent") {
                then("AC10: they return 400 INVALID_INPUT_VALUE naming sort") {
                    listOf(
                        "/posts?sort=noSuchField,DESC",
                        "/posts?sort=party.noSuchField,ASC",
                        "/posts?sort=createdAt,DESC&sort=content,ASC",
                        "/posts?sort=createdAt,content,DESC",
                        "/posts?sort=content,createdAt,DESC",
                    ).forEach { path ->
                        assertRejectedSort(get(path, fixture.memberToken), path)
                    }
                }
            }

            `when`("multiple allowed properties are sent repeatedly or comma-listed") {
                then("AC10: they return 200 in the expected order, while views combined with another sort is 400") {
                    val repeated = get("/posts?sort=joined,ASC&sort=createdAt,DESC", fixture.memberToken)
                    val commaListed = get("/posts?sort=joined,createdAt,DESC", fixture.memberToken)
                    val namedMixed = get("/posts?sort=views&sort=createdAt,DESC", fixture.memberToken)

                    repeated.statusCode.value() shouldBe HTTP_OK
                    commaListed.statusCode.value() shouldBe HTTP_OK
                    val ascOrder = listOf(
                        fixture.postUuidsByAgeDesc[1],
                        fixture.postUuidsByAgeDesc[2],
                        fixture.postUuidsByAgeDesc[0],
                    )
                    idsOf(repeated, "content", "uuid") shouldBe ascOrder
                    idsOf(commaListed, "content", "uuid") shouldBe fixture.postUuidsByAgeDesc
                    namedMixed.statusCode.value() shouldBe HTTP_BAD_REQUEST
                    objectMapper.readTree(namedMixed.body).get("errorCode").asText() shouldBe
                        ErrorCode.INVALID_INPUT_VALUE.name
                }
            }
        }

        given("AC11: malformed sort values across all 20 lists") {
            `when`("name has space or punctuation, last value is invalid, or ignorecase is attached") {
                then("AC11: every list returns 400 INVALID_INPUT_VALUE naming sort with no operational alert") {
                    val alertsBefore = snapshotOperationalAlertCount()
                    lists.forEach { spec ->
                        val base = spec.allowed.first()
                        val badValues = listOf(
                            "$base name",
                            "$base!",
                            "$base,SIDEWAYS",
                            "$base,ASC,ignorecase",
                            "$base,ignorecase",
                        )
                        badValues.forEach { raw ->
                            val res = get("${spec.path}?sort=${encode(raw)}", spec.token)
                            assertRejectedSort(res, "${spec.label} sort=$raw")
                        }
                    }
                    snapshotOperationalAlertCount() shouldBe alertsBefore
                }
            }
        }

        given("AC12: empty sort parameter on all 20 lists") {
            `when`("sort= is sent") {
                then("AC12: every list returns 200 with its default order") {
                    lists.forEach { spec ->
                        val withoutSort = get(spec.path, spec.token)
                        val emptySort = get("${spec.path}?sort=", spec.token)
                        withClue(spec.label) {
                            emptySort.statusCode.value() shouldBe HTTP_OK
                            idsOf(emptySort, spec.itemsField, spec.idField) shouldBe
                                idsOf(withoutSort, spec.itemsField, spec.idField)
                        }
                    }
                }
            }
        }

        given("AC17: default test configuration keeps the 2000 page size cap for existing acceptance tests") {
            `when`("size=2000 is requested under test profile and test YAML files are inspected") {
                then("AC17: GET /posts?size=2000 returns size 2000 and both test configs set max-page-size to 2000") {
                    val res = get("/posts?size=$TEST_MAX_PAGE_SIZE", fixture.memberToken)
                    res.statusCode.value() shouldBe HTTP_OK
                    objectMapper.readTree(res.body).get("size").asInt() shouldBe TEST_MAX_PAGE_SIZE

                    val testDocs = Yaml().loadAll(File(TEST_CONFIG_PATH).readText()).toList()
                    findMaxPageSize(testDocs.first()) shouldBe listOf(TEST_MAX_PAGE_SIZE)

                    val dockerFile = File(DOCKER_TEST_CONFIG_PATH)
                    dockerFile.exists() shouldBe true
                    val dockerDocs = Yaml().loadAll(dockerFile.readText()).toList()
                    dockerDocs.size shouldBe 1
                    findMaxPageSize(dockerDocs.first()) shouldBe listOf(TEST_MAX_PAGE_SIZE)
                }
            }
        }
    }

    private companion object {
        const val HTTP_OK = 200
        const val HTTP_BAD_REQUEST = 400
        const val HTTP_SERVER_ERROR = 500
        const val MAX_NICK_LEN = 10
        const val ONE_DAY = 1L
        const val TWO_DAYS = 2L
        const val SORT_PARAM = "sort"
        const val TEST_MAX_PAGE_SIZE = 2000
        const val MAX_PAGE_SIZE_KEY = "max-page-size"
        const val FULL_MAX_PAGE_SIZE_KEY = "spring.data.web.pageable.max-page-size"
        const val TEST_CONFIG_PATH = "src/test/resources/application-test.yml"
        const val DOCKER_TEST_CONFIG_PATH = "src/dockerTest/resources/application-test.yml"

        val LEGACY_PARTY_NAMES = listOf(
            "name", "uuid", "id", "itinStart", "itinFinish", "destination", "joined", "capacity",
            "createdAt", "lastEditedAt", "regionCode", "tourContentId", "place.name",
            "recruitmentStatus", "progressStatus", "imageState",
        )
    }
}
