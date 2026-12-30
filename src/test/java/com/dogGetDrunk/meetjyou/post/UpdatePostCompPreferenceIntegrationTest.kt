package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PreferenceNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.dto.CompanionSpec
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.preference.CompPreference
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.mockk.every
import io.mockk.mockk
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.test.context.ActiveProfiles
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.util.UUID

/**
 * The comp_preference unique index lives on the entity too, so H2 enforces it: replacing the
 * preferences while keeping one used to insert it before the old row's DELETE ran.
 */
@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class UpdatePostCompPreferenceIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var users: UserRepository
    @Autowired private lateinit var parties: PostRepository
    @Autowired private lateinit var posts: PostRepository
    @Autowired private lateinit var companionPlanReader: CompanionPlanReader
    @Autowired private lateinit var rooms: ChatRoomRepository
    @Autowired private lateinit var memberships: CompanionMemberRepository
    @Autowired private lateinit var companionApplications: CompanionApplicationRepository
    @Autowired private lateinit var applicationInbox: ApplicationInboxRepository
    @Autowired private lateinit var compPreferences: CompPreferenceRepository
    @Autowired private lateinit var preferences: PreferenceRepository
    @Autowired private lateinit var manager: PlatformTransactionManager

    private val provider = mockk<CurrentUserProvider>()
    private val tx by lazy { TransactionTemplate(manager) }
    private val companionService by lazy {
        CompanionService(parties, companionPlanReader, rooms, mockk(relaxed = true), mockk(relaxed = true),
            memberships, companionApplications, applicationInbox, users, mockk(relaxed = true),
            provider, PlaceTestDoubles.regionCatalog())
    }
    private val service by lazy {
        PostService(posts, users, compPreferences, preferences, companionService, companionPlanReader, memberships,
            mockk(relaxed = true), provider, rooms, mockk(relaxed = true), PlaceTestDoubles.regionCatalog())
    }

    private class Seed(val host: UUID, val post: UUID, val kept: Preference, val added: Preference)

    private fun seed(): Seed = tx.execute {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        val host = users.save(
            User(email = "$tag@example.com", nickname = "h$tag", authProvider = AuthProvider.KAKAO, externalId = tag),
        )
        val party = parties.save(Post(itinStart = START, itinFinish = FINISH, destination = LOCATION,
            joined = 1, capacity = CAPACITY, title = "Party"))
        memberships.save(CompanionMember(party, host, CompanionRole.HOST))
        val post = party.also { it.publish(host, "Title", "content", isInstant = false) }
        posts.save(post)
        val kept = preferences.save(Preference(PreferenceType.GENDER, uniquePreferenceName()))
        val added = preferences.save(Preference(PreferenceType.GENDER, uniquePreferenceName()))
        compPreferences.save(CompPreference(post, kept))
        Seed(host.uuid, post.uuid, kept, added)
    } ?: error("seed failed")

    private fun requestKeeping(seed: Seed): UpdatePostRequest {
        val companion = mockk<CompanionSpec>()
        every { companion.formalizeTypesToNames() } returns
            mapOf(PreferenceType.GENDER to listOf(seed.kept.name, seed.added.name))
        return UpdatePostRequest("Title", "content", false, companion)
    }

    init {
        extensions(SpringExtension())

        given("동행 조건에 선호 항목 하나가 저장된 게시글") {
            `when`("그 항목을 유지한 채 다른 항목을 추가해 수정하면") {
                then("AT-4-1 유니크 제약 위반 없이 새 조건으로 교체된다") {
                    val seed = seed()
                    every { provider.uuid } returns seed.host

                    shouldNotThrowAny {
                        tx.executeWithoutResult { service.updatePost(seed.post, requestKeeping(seed)) }
                    }

                    tx.executeWithoutResult {
                        val post = posts.findVisibleByUuid(seed.post) ?: error("post missing")
                        compPreferences.findAllByPost(post).map { it.preference.id } shouldContainExactlyInAnyOrder
                            listOf(seed.kept.id, seed.added.id)
                    }
                }
            }
            `when`("선호 항목에 없는 이름을 섞어 수정하면") {
                then("PreferenceNotFoundException을 던지고 저장된 조건은 그대로다") {
                    val seed = seed()
                    every { provider.uuid } returns seed.host
                    val companion = mockk<CompanionSpec>()
                    every { companion.formalizeTypesToNames() } returns
                        mapOf(PreferenceType.GENDER to listOf(seed.added.name, "no-such-name"))

                    shouldThrow<PreferenceNotFoundException> {
                        tx.executeWithoutResult {
                            service.updatePost(seed.post, UpdatePostRequest("Title", "content", false, companion))
                        }
                    }

                    tx.executeWithoutResult {
                        val post = posts.findVisibleByUuid(seed.post) ?: error("post missing")
                        compPreferences.findAllByPost(post).map { it.preference.id } shouldContainExactlyInAnyOrder
                            listOf(seed.kept.id)
                    }
                }
            }
        }
    }

    companion object {
        private const val TAG_LENGTH = 8
        private const val CAPACITY = 4
        private const val LOCATION = "Busan"
        private val START = Instant.parse("2030-05-01T00:00:00Z")
        private val FINISH = Instant.parse("2030-05-03T00:00:00Z")
    }
}

private const val PREFERENCE_NAME_LENGTH = 20

private fun uniquePreferenceName(): String = UUID.randomUUID().toString().take(PREFERENCE_NAME_LENGTH)
