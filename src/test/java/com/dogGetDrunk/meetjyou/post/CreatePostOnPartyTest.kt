package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyPostAlreadyExistsException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.support.FakeCompanionPlanReader
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import java.util.UUID

/** AT-002-1 AT-002-2 AT-002-4: a post is attached to an existing party by its current host only. */
class CreatePostOnPartyTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val chatRoomRepository = mockk<ChatRoomRepository>(relaxed = true)
    private val companionPlanReader = FakeCompanionPlanReader()
    private val sut = PostService(
        postRepository, userRepository, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        companionPlanReader, companionMemberRepository, mockk(relaxed = true),
        currentUserProvider, chatRoomRepository, mockk(relaxed = true), PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun request(partyUuid: UUID, isPlanPublic: Boolean? = null) = CreatePostRequest(
        partyUuid = partyUuid, title = "Trip", content = "content", isInstant = false,
        companionSpec = null, isPlanPublic = isPlanPublic,
    )

    init {
        val host = UserFixtures.user()
        // Publishing changes it, and InstancePerLeaf shares an instance between some leaves.
        var party = NotificationCenterFixtures.party()

        fun actAs(user: com.dogGetDrunk.meetjyou.user.User, role: CompanionRole?) {
            every { currentUserProvider.uuid } returns user.uuid
            every { userRepository.findByUuid(user.uuid) } returns user
            every {
                companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, user.uuid)
            } returns
                role?.let { CompanionMember(party, user, it) }
        }

        beforeEach {
            clearAllMocks()
            party = NotificationCenterFixtures.party()
            actAs(host, CompanionRole.HOST)
            every { postRepository.lockByLegacyPartyUuid(party.legacyPartyUuid) } returns party
            every { chatRoomRepository.findByPostLegacyPartyUuid(party.legacyPartyUuid) } returns ChatRoom(post = party)
        }

        given("AT-002-1 현재 파티장이 모집글 없는 파티에 쓰면") {
            `when`("요청하면") {
                then("숨은 모집글이 그대로 공개되고 응답의 정원과 일정은 그 값이다") {
                    val response = sut.createPost(request(party.legacyPartyUuid))

                    party.hidden shouldBe false
                    party.author shouldBe host
                    response.uuid shouldBe party.uuid
                    response.capacity shouldBe party.capacity
                    response.itinStart shouldBe party.itinStart
                    response.itinFinish shouldBe party.itinFinish
                    response.authorUuid shouldBe host.uuid
                    response.partyName shouldBe party.title
                }
            }
        }

        given("AT-002-2 쓸 수 없는 경우") {
            `when`("파티원(MEMBER)이 쓰면") {
                then("403이고 공개되지 않는다") {
                    actAs(UserFixtures.user(email = "m@example.com", nickname = "member"), CompanionRole.MEMBER)
                    shouldThrow<PartyUpdateAccessDeniedException> { sut.createPost(request(party.legacyPartyUuid)) }
                    party.hidden shouldBe true
                }
            }

            `when`("파티와 무관한 사용자가 쓰면") {
                then("403") {
                    actAs(UserFixtures.user(email = "s@example.com", nickname = "stranger"), null)
                    shouldThrow<PartyUpdateAccessDeniedException> { sut.createPost(request(party.legacyPartyUuid)) }
                }
            }

            `when`("파티가 없으면") {
                then("404") {
                    val missing = UUID.randomUUID()
                    every { postRepository.lockByLegacyPartyUuid(missing) } returns null
                    shouldThrow<PartyNotFoundException> { sut.createPost(request(missing)) }
                }
            }

            `when`("파티가 완료되었으면") {
                then("409 PARTY_COMPLETED") {
                    party.complete()
                    shouldThrow<PartyCompletedException> { sut.createPost(request(party.legacyPartyUuid)) }
                    party.hidden shouldBe true
                }
            }

            `when`("이미 모집글이 있으면") {
                then("409") {
                    NotificationCenterFixtures.post(party, host)
                    shouldThrow<PartyPostAlreadyExistsException> { sut.createPost(request(party.legacyPartyUuid)) }
                    party.title shouldBe "Test Post"
                }
            }
        }

        given("AT-002-4 계획서 연결") {
            `when`("파티에 계획서가 있고 공개로 쓰면") {
                then("모집글은 계획서를 공개로 표시하고 응답의 planUuid는 파티 계획서다") {
                    val companionPlan = companionPlanReader.link(party)

                    val response = sut.createPost(request(party.legacyPartyUuid, isPlanPublic = true))

                    response.planUuid shouldBe companionPlan.uuid
                    party.isPlanPublic shouldBe true
                }
            }

            `when`("파티에 계획서가 없으면") {
                then("공개로 보내도 planUuid와 공개 여부는 null이다") {
                    val response = sut.createPost(request(party.legacyPartyUuid, isPlanPublic = true))

                    response.planUuid shouldBe null
                    party.isPlanPublic shouldBe null
                }
            }
        }
    }
}
