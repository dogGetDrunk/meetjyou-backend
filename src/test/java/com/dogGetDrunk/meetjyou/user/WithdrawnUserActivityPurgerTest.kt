package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder

class WithdrawnUserActivityPurgerTest : BehaviorSpec() {

    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val planRepository = mockk<PlanRepository>(relaxed = true)
    private val markerRepository = mockk<MarkerRepository>(relaxed = true)
    private val sut = WithdrawnUserActivityPurger(userPartyRepository, planRepository, markerRepository)

    private val userIds = listOf(1L, 2L)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }

        given("연결되지 않은 계획서가 있는 정리 대상이면") {
            `when`("파티 기록과 계획서를 정리하면") {
                then("멤버십 행 전부, 미연결 계획서의 장소, 계획서 순으로 일괄 삭제한다") {
                    every { planRepository.findUnlinkedIdsByOwnerIdIn(userIds) } returns listOf(10L, 11L)

                    sut.deletePartyRecordsAndUnlinkedPlans(userIds)

                    verifyOrder {
                        userPartyRepository.deleteAllByUserIdIn(userIds)
                        markerRepository.deleteAllByPlanIdIn(listOf(10L, 11L))
                        planRepository.deleteAllByIdIn(listOf(10L, 11L))
                    }
                }
            }
        }

        given("연결되지 않은 계획서가 없는 정리 대상이면") {
            `when`("파티 기록과 계획서를 정리하면") {
                then("멤버십 행만 지우고 장소와 계획서 삭제 쿼리는 보내지 않는다") {
                    every { planRepository.findUnlinkedIdsByOwnerIdIn(userIds) } returns emptyList()

                    sut.deletePartyRecordsAndUnlinkedPlans(userIds)

                    verify { userPartyRepository.deleteAllByUserIdIn(userIds) }
                    verify(exactly = 0) { markerRepository.deleteAllByPlanIdIn(any()) }
                    verify(exactly = 0) { planRepository.deleteAllByIdIn(any()) }
                }
            }
        }
    }
}
