package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.post.PostUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.image.cleanup.DeletedImageOwnersEvent
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.dto.UpdatePostRequest
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.context.ApplicationEventPublisher

/**
 * AT-004-1 AT-004-2: edit and delete follow the party's current host (HOST JOINED), not the post's
 * writer. The writer (A) stays a member, B became the host.
 */
class PostHostAuthorizationTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val userRepository = mockk<UserRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val sut = PostService(
        postRepository, userRepository, mockk(relaxed = true), mockk(relaxed = true), mockk(relaxed = true),
        CompanionPlanTestDoubles.noPlanReader(), companionMemberRepository, mockk(relaxed = true),
        currentUserProvider, mockk(relaxed = true), mockk(relaxed = true), PlaceTestDoubles.regionCatalog(),
    )
    private val publisher = mockk<ApplicationEventPublisher>(relaxed = true)

    init {
        sut.eventPublisher = publisher
    }

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private val edit = UpdatePostRequest(title = "Edited", content = "content", isInstant = false, companionSpec = null)

    init {
        val writer = UserFixtures.user(email = "writer@example.com", nickname = "writer")
        val host = UserFixtures.user(email = "host@example.com", nickname = "host")
        val party = NotificationCenterFixtures.party()
        val post = NotificationCenterFixtures.post(party, writer)

        fun actAs(user: User, role: CompanionRole?) {
            every { currentUserProvider.uuid } returns user.uuid
            every { userRepository.findByUuid(user.uuid) } returns user
            every {
                companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, user.uuid)
            } returns
                role?.let { CompanionMember(party, user, it) }
        }

        beforeEach {
            clearAllMocks()
            every { postRepository.lockVisibleByUuid(post.uuid) } returns post
            every { postRepository.findVisibleByUuid(post.uuid) } returns post
        }

        given("AT-004-1 작성자 A는 파티원이고 B가 현재 파티장일 때") {
            `when`("A가 수정하면") {
                then("403이고 바뀌지 않는다") {
                    actAs(writer, CompanionRole.MEMBER)
                    shouldThrow<PostUpdateAccessDeniedException> { sut.updatePost(post.uuid, edit) }
                    post.title shouldBe "Test Post"
                }
            }

            `when`("B가 수정하면") {
                then("성공하고 응답의 대표자는 B다") {
                    actAs(host, CompanionRole.HOST)
                    val response = sut.updatePost(post.uuid, edit)
                    post.title shouldBe "Edited"
                    response.authorUuid shouldBe host.uuid
                    response.partyName shouldBe post.title
                }
            }

            `when`("A가 삭제하면") {
                then("403이고 지우지 않는다") {
                    actAs(writer, CompanionRole.MEMBER)
                    shouldThrow<PostUpdateAccessDeniedException> { sut.deletePost(post.uuid) }
                    post.hidden shouldBe false
                    verify(exactly = 0) { publisher.publishEvent(any<Any>()) }
                }
            }

            `when`("B가 삭제하면") {
                then("숨기고, 커밋 뒤 이미지 정리용 이벤트를 숨기기 전 uuid로 낸다") {
                    actAs(host, CompanionRole.HOST)
                    val listedUuid = post.uuid
                    sut.deletePost(listedUuid)
                    post.hidden shouldBe true
                    post.uuid shouldNotBe listedUuid
                    verify(exactly = 1) { publisher.publishEvent(DeletedImageOwnersEvent(setOf(listedUuid))) }
                }
            }
        }

        given("AT-004-2 그 밖의 호출자") {
            `when`("파티와 무관한 사용자가 수정하면") {
                then("403") {
                    actAs(UserFixtures.user(email = "s@example.com", nickname = "stranger"), null)
                    shouldThrow<PostUpdateAccessDeniedException> { sut.updatePost(post.uuid, edit) }
                }
            }

            `when`("완료된 파티의 현재 파티장이 수정하면") {
                then("409 PARTY_COMPLETED") {
                    actAs(host, CompanionRole.HOST)
                    party.complete()
                    shouldThrow<PartyCompletedException> { sut.updatePost(post.uuid, edit) }
                }
            }

            `when`("완료된 파티의 현재 파티장이 삭제하면") {
                then("409 PARTY_COMPLETED이고 지우지 않는다") {
                    actAs(host, CompanionRole.HOST)
                    party.complete()
                    shouldThrow<PartyCompletedException> { sut.deletePost(post.uuid) }
                    post.hidden shouldBe false
                    verify(exactly = 0) { publisher.publishEvent(any<Any>()) }
                }
            }
        }
    }
}
