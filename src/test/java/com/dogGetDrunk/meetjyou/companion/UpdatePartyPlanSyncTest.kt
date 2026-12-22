package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.idempotency.IdempotencyKeyService
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyInfoRequest
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.support.FakeCompanionPlanReader
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.plan.support.PlanFixtures
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import java.util.UUID

/** The party owns the plan link; its post follows it under the party -> post lock order. */
class UpdatePartyPlanSyncTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val planRepository = mockk<PlanRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val companionPlanReader = FakeCompanionPlanReader()
    private val companionPlanLinker = mockk<CompanionPlanLinker>(relaxed = true)
    private val sut = CompanionInfoService(
        postRepository, planRepository, companionPlanReader, companionPlanLinker, companionMemberRepository,
        mockk<UserRepository>(relaxed = true), mockk<ChatRoomRepository>(relaxed = true), currentUserProvider,
        mockk<IdempotencyKeyService>(relaxed = true), PlaceTestDoubles.resolver(), PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun request(party: Post, planUuid: UUID?) = UpdatePartyInfoRequest(
        capacity = party.capacity, itinStart = party.itinStart, itinFinish = party.itinFinish,
        location = party.destination, planUuid = planUuid,
    )

    init {
        val host = UserFixtures.user()
        val party = NotificationCenterFixtures.party()
        val post = NotificationCenterFixtures.post(party, host)

        beforeEach {
            clearAllMocks()
            every { currentUserProvider.uuid } returns host.uuid
            every { postRepository.lockByLegacyPartyUuid(party.legacyPartyUuid) } returns party
            every {
                companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(party.legacyPartyUuid, host.uuid)
            } returns
                CompanionMember(party, host, CompanionRole.HOST)
        }

        // The linker copies into the party's plan; the fake reader then sees it, as the next read would.
        fun stubCopy(source: Plan, target: Post = party) {
            every { planRepository.findByUuid(source.uuid) } returns source
            every { companionPlanLinker.copyInto(target, source) } answers { companionPlanReader.link(target) }
        }

        given("AT-003-4 파티 정보 수정에 planUuid가 오면") {
            `when`("계획서 없는 파티에 본인 계획서를 연결하면") {
                then("모집글을 잠근 뒤 사본을 만들어 응답하며 모집글은 비공개로 따라간다") {
                    val source = PlanFixtures.plan(owner = host)
                    stubCopy(source)

                    val response = sut.updatePartyInfo(party.legacyPartyUuid, request(party, source.uuid))

                    verifyOrder {
                        postRepository.lockByLegacyPartyUuid(party.legacyPartyUuid)
                        companionPlanLinker.copyInto(party, source)
                    }
                    response.planUuid shouldBe companionPlanReader.find(party.legacyPartyUuid)?.uuid
                    response.planUuid shouldNotBe source.uuid
                    post.isPlanPublic shouldBe false
                }
            }

            `when`("모집글이 공개인 상태에서 다른 본인 계획서로 바꾸면") {
                then("이전 사본을 지운 뒤 새 사본을 만들고 공개 여부는 유지된다") {
                    val oldCopy = companionPlanReader.link(party)
                    post.isPlanPublic = true
                    val source = PlanFixtures.plan(owner = host)
                    stubCopy(source)

                    val response = sut.updatePartyInfo(party.legacyPartyUuid, request(party, source.uuid))

                    verifyOrder {
                        companionPlanLinker.remove(oldCopy)
                        companionPlanLinker.copyInto(party, source)
                    }
                    response.planUuid shouldNotBe oldCopy.uuid
                    post.isPlanPublic shouldBe true
                }
            }

            `when`("파티 계획서 uuid를 그대로 보내면") {
                then("모집글을 잠그지 않고 사본을 지우지도 새로 만들지도 않는다") {
                    val copy = companionPlanReader.link(party)

                    val response = sut.updatePartyInfo(party.legacyPartyUuid, request(party, copy.uuid))

                    verify(exactly = 0) { postRepository.lockVisibleByUuid(any()) }
                    verify(exactly = 0) { companionPlanLinker.remove(any()) }
                    verify(exactly = 0) { companionPlanLinker.copyInto(any(), any()) }
                    response.planUuid shouldBe copy.uuid
                }
            }

            `when`("planUuid가 null이면") {
                then("사본을 지우고 모집글 공개 여부도 비운다") {
                    val copy = companionPlanReader.link(party)
                    post.isPlanPublic = true

                    val response = sut.updatePartyInfo(party.legacyPartyUuid, request(party, null))

                    verify(exactly = 1) { companionPlanLinker.remove(copy) }
                    response.planUuid shouldBe null
                    post.isPlanPublic shouldBe null
                }
            }

            `when`("계획서 없는 파티에 planUuid null이 오면") {
                then("아무것도 지우지 않는다") {
                    sut.updatePartyInfo(party.legacyPartyUuid, request(party, null))

                    verify(exactly = 0) { companionPlanLinker.remove(any()) }
                }
            }

            `when`("모집글이 숨어 있으면") {
                then("사본은 만들어지고 공개 여부는 비어 있다") {
                    val source = PlanFixtures.plan(owner = host)
                    val draft = NotificationCenterFixtures.party()
                    every { postRepository.lockByLegacyPartyUuid(draft.legacyPartyUuid) } returns draft
                    every {
                        companionMemberRepository
                            .findByPostLegacyPartyUuidAndUserUuid(draft.legacyPartyUuid, host.uuid)
                    } returns CompanionMember(draft, host, CompanionRole.HOST)
                    stubCopy(source, draft)

                    sut.updatePartyInfo(draft.legacyPartyUuid, request(draft, source.uuid))

                    verify(exactly = 1) { companionPlanLinker.copyInto(draft, source) }
                    draft.isPlanPublic shouldBe null
                }
            }
        }
    }
}
