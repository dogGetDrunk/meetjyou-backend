package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder

class WithdrawnUserActivityPurgerTest : BehaviorSpec() {

    private val companionApplicationRepository = mockk<CompanionApplicationRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val planRepository = mockk<PlanRepository>(relaxed = true)
    private val markerRepository = mockk<MarkerRepository>(relaxed = true)
    private val sut = WithdrawnUserActivityPurger(
        companionApplicationRepository, companionMemberRepository, planRepository, markerRepository,
    )

    private val userIds = listOf(1L, 2L)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }

        given("연결되지 않은 계획서가 있는 정리 대상이면") {
            `when`("파티 기록과 계획서를 정리하면") {
                then("신청 행 전부, 멤버십 행 전부, 미연결 계획서의 장소, 계획서 순으로 일괄 삭제한다") {
                    every { planRepository.findIdsByOwnerIdIn(userIds) } returns listOf(10L, 11L)

                    sut.deletePartyRecordsAndPlans(userIds)

                    verifyOrder {
                        companionApplicationRepository.deleteAllByApplicantIdIn(userIds)
                        companionMemberRepository.deleteAllByUserIdIn(userIds)
                        markerRepository.deleteAllByPlanIdIn(listOf(10L, 11L))
                        planRepository.deleteAllByIdIn(listOf(10L, 11L))
                    }
                }
            }
        }

        given("연결되지 않은 계획서가 없는 정리 대상이면") {
            `when`("파티 기록과 계획서를 정리하면") {
                then("신청과 멤버십 행만 지우고 장소와 계획서 삭제 쿼리는 보내지 않는다") {
                    every { planRepository.findIdsByOwnerIdIn(userIds) } returns emptyList()

                    sut.deletePartyRecordsAndPlans(userIds)

                    verify { companionApplicationRepository.deleteAllByApplicantIdIn(userIds) }
                    verify { companionMemberRepository.deleteAllByUserIdIn(userIds) }
                    verify(exactly = 0) { markerRepository.deleteAllByPlanIdIn(any()) }
                    verify(exactly = 0) { planRepository.deleteAllByIdIn(any()) }
                }
            }
        }
    }
}
