package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanNoticeService
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanWriteLock
import com.dogGetDrunk.meetjyou.companion.plan.support.CompanionPlanTestDoubles
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import java.time.Instant
import java.util.UUID

/**
 * Brick 20261218-notice-requires-plan AT-005: the party plan's notice is read by JOINED members only (the
 * host included), also of a completed party. A party without a plan has no notice: 404 before the access
 * check, the same order as the party plan read.
 */
class GetPartyNoticeTest : BehaviorSpec() {

    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val companionPlanReader = CompanionPlanTestDoubles.noPlanReader()
    private val sut = CompanionPlanNoticeService(
        mockk<CompanionPlanWriteLock>(), postRepository,
        companionPlanReader, companionMemberRepository, currentUserProvider,
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private val host = UserFixtures.user()
    private val member = UserFixtures.user(email = "member@test.com", nickname = "member", externalId = "ext2")
    private val post = NotificationCenterFixtures.party()
    private val companionPlan: CompanionPlan =
        companionPlanReader.link(post).also { it.changeNotice(NOTICE, Instant.now()) }

    private fun membership(
        user: User,
        role: CompanionRole = CompanionRole.MEMBER,
        change: CompanionMember.() -> Unit = {},
    ) =
        CompanionMember(post, user, role).apply(change)

    private fun actAs(user: User, membership: CompanionMember?, target: Post = post) {
        every { currentUserProvider.uuid } returns user.uuid
        every { postRepository.findByLegacyPartyUuid(target.legacyPartyUuid) } returns target
        every {
            companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(target.legacyPartyUuid, user.uuid)
        } returns membership
    }

    private companion object {
        const val NOTICE = "준비물: 우산"
    }

    init {
        beforeEach { clearAllMocks() }

        given("공지 조회") {
            `when`("JOINED 파티원이면") {
                then("공지를 받는다") {
                    actAs(member, membership(member))
                    val result = sut.getNotice(post.legacyPartyUuid)
                    result.partyUuid shouldBe post.legacyPartyUuid
                    result.content shouldBe NOTICE
                }
            }
            `when`("파티장이면") {
                then("공지를 받는다") {
                    actAs(host, membership(host, CompanionRole.HOST))
                    sut.getNotice(post.legacyPartyUuid).content shouldBe NOTICE
                }
            }
            `when`("완료된 파티의 파티원이면") {
                then("공지를 받는다") {
                    post.complete()
                    actAs(member, membership(member))
                    sut.getNotice(post.legacyPartyUuid).content shouldBe NOTICE
                }
            }
            `when`("공지가 없으면") {
                then("content는 null") {
                    companionPlan.changeNotice(null, Instant.now())
                    actAs(member, membership(member))
                    sut.getNotice(post.legacyPartyUuid).content.shouldBeNull()
                }
            }
            `when`("멤버십이 없으면") {
                then("PartyMemberAccessDeniedException") {
                    actAs(member, null)
                    shouldThrow<PartyMemberAccessDeniedException> { sut.getNotice(post.legacyPartyUuid) }
                }
            }
            listOf<Pair<String, CompanionMember.() -> Unit>>(
                "LEFT" to { leave() },
                "BANNED" to { ban() },
            ).forEach { (status, change) ->
                `when`("멤버십이 $status 이면") {
                    then("PartyMemberAccessDeniedException") {
                        actAs(member, membership(member, change = change))
                        shouldThrow<PartyMemberAccessDeniedException> { sut.getNotice(post.legacyPartyUuid) }
                    }
                }
            }
            `when`("계획서가 없는 파티의 파티원이면") {
                then("PlanNotFoundException(404)") {
                    val planless = NotificationCenterFixtures.party("No Plan")
                    actAs(member, CompanionMember(planless, member, CompanionRole.MEMBER), planless)
                    shouldThrow<PlanNotFoundException> { sut.getNotice(planless.uuid) }
                }
            }
            `when`("계획서가 없는 파티를 파티원이 아닌 사람이 읽으면") {
                then("권한 403보다 계획서 없음 404가 먼저다") {
                    val planless = NotificationCenterFixtures.party("No Plan")
                    actAs(member, null, planless)
                    shouldThrow<PlanNotFoundException> { sut.getNotice(planless.uuid) }
                }
            }
            `when`("파티가 없으면") {
                then("PartyNotFoundException") {
                    val unknown = UUID.randomUUID()
                    every { postRepository.findByLegacyPartyUuid(unknown) } returns null
                    shouldThrow<PartyNotFoundException> { sut.getNotice(unknown) }
                }
            }
        }
    }
}
