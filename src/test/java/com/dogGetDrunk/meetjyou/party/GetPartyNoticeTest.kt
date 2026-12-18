package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.party.plan.PartyPlan
import com.dogGetDrunk.meetjyou.party.plan.PartyPlanNoticeService
import com.dogGetDrunk.meetjyou.party.plan.PartyPlanWriteLock
import com.dogGetDrunk.meetjyou.party.plan.support.PartyPlanTestDoubles
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import java.util.UUID

/**
 * Brick 20261218-notice-requires-plan AT-005: the party plan's notice is read by JOINED members only (the
 * host included), also of a completed party. A party without a plan has no notice: 404 before the access
 * check, the same order as the party plan read.
 */
class GetPartyNoticeTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val partyPlanReader = PartyPlanTestDoubles.noPlanReader()
    private val sut = PartyPlanNoticeService(
        mockk<PartyPlanWriteLock>(), partyRepository, partyPlanReader, userPartyRepository, currentUserProvider,
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private val host = UserFixtures.user()
    private val member = UserFixtures.user(email = "member@test.com", nickname = "member", externalId = "ext2")
    private val party = NotificationCenterFixtures.party()
    private val partyPlan: PartyPlan = partyPlanReader.link(party).also { it.notice = NOTICE }

    private fun membership(user: User, role: PartyRole = PartyRole.MEMBER, change: UserParty.() -> Unit = {}) =
        UserParty(party, user, role).apply(change)

    private fun actAs(user: User, membership: UserParty?, target: Party = party) {
        every { currentUserProvider.uuid } returns user.uuid
        every { partyRepository.findByUuid(target.uuid) } returns target
        every { userPartyRepository.findByParty_UuidAndUser_Uuid(target.uuid, user.uuid) } returns membership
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
                    val result = sut.getNotice(party.uuid)
                    result.partyUuid shouldBe party.uuid
                    result.content shouldBe NOTICE
                }
            }
            `when`("파티장이면") {
                then("공지를 받는다") {
                    actAs(host, membership(host, PartyRole.HOST))
                    sut.getNotice(party.uuid).content shouldBe NOTICE
                }
            }
            `when`("완료된 파티의 파티원이면") {
                then("공지를 받는다") {
                    party.complete()
                    actAs(member, membership(member))
                    sut.getNotice(party.uuid).content shouldBe NOTICE
                }
            }
            `when`("공지가 없으면") {
                then("content는 null") {
                    partyPlan.notice = null
                    actAs(member, membership(member))
                    sut.getNotice(party.uuid).content.shouldBeNull()
                }
            }
            `when`("멤버십이 없으면") {
                then("PartyMemberAccessDeniedException") {
                    actAs(member, null)
                    shouldThrow<PartyMemberAccessDeniedException> { sut.getNotice(party.uuid) }
                }
            }
            listOf<Pair<String, UserParty.() -> Unit>>(
                "LEFT" to { leave() },
                "BANNED" to { ban() },
            ).forEach { (status, change) ->
                `when`("멤버십이 $status 이면") {
                    then("PartyMemberAccessDeniedException") {
                        actAs(member, membership(member, change = change))
                        shouldThrow<PartyMemberAccessDeniedException> { sut.getNotice(party.uuid) }
                    }
                }
            }
            `when`("계획서가 없는 파티의 파티원이면") {
                then("PlanNotFoundException(404)") {
                    val planless = NotificationCenterFixtures.party("No Plan")
                    actAs(member, UserParty(planless, member, PartyRole.MEMBER), planless)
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
                    every { partyRepository.findByUuid(unknown) } returns null
                    shouldThrow<PartyNotFoundException> { sut.getNotice(unknown) }
                }
            }
        }
    }
}
