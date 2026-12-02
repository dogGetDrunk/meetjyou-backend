package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.party.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.party.dto.PartyInfoLimits
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import jakarta.validation.Validation
import jakarta.validation.Validator
import java.time.Instant
import java.time.temporal.ChronoUnit

class CreatePartyRequestValidationTest : BehaviorSpec({
    val validator: Validator = Validation.buildDefaultValidatorFactory().validator

    fun buildRequest(itinStart: Instant, capacity: Long = 4) = CreatePartyRequest(
        name = "테스트 여행",
        capacity = capacity.toInt(),
        itinStart = itinStart,
        itinFinish = itinStart.plus(1, ChronoUnit.DAYS),
        location = "제주도",
    )

    fun violations(request: CreatePartyRequest): Set<String> =
        validator.validate(request).map { it.propertyPath.toString() }.toSet()

    fun hasItinStartError(request: CreatePartyRequest): Boolean =
        validator.validate(request).any { it.propertyPath.toString() == "itinStartAfterNow" }

    val nowTruncated = Instant.now().truncatedTo(ChronoUnit.MINUTES)

    Given("itinStart가 허용 범위(분 기준 -2분) 이내일 때") {
        When("itinStart가 현재 시각인 경우") {
            Then("검증 통과") {
                hasItinStartError(buildRequest(Instant.now())) shouldBe false
            }
        }

        When("itinStart가 분 기준으로 정확히 2분 전인 경우 (경계값)") {
            Then("검증 통과") {
                hasItinStartError(buildRequest(nowTruncated.minus(2, ChronoUnit.MINUTES))) shouldBe false
            }
        }

        When("itinStart가 2분 45초 전이지만 분 기준으로는 2분 전인 경우") {
            Then("초 단위는 무시되어 검증 통과") {
                val itinStart = nowTruncated.minus(2, ChronoUnit.MINUTES).plusSeconds(45)
                hasItinStartError(buildRequest(itinStart)) shouldBe false
            }
        }

        When("itinStart가 내일인 경우") {
            Then("검증 통과") {
                hasItinStartError(buildRequest(Instant.now().plus(1, ChronoUnit.DAYS))) shouldBe false
            }
        }
    }

    Given("itinStart가 허용 범위를 초과한 과거일 때") {
        When("itinStart가 분 기준으로 3분 전인 경우") {
            Then("검증 실패") {
                hasItinStartError(buildRequest(nowTruncated.minus(3, ChronoUnit.MINUTES))) shouldBe true
            }
        }

        When("itinStart가 1시간 전인 경우") {
            Then("검증 실패") {
                hasItinStartError(buildRequest(Instant.now().minus(1, ChronoUnit.HOURS))) shouldBe true
            }
        }
    }

    Given("AT-001-4 정원과 일정 범위") {
        val start = Instant.now().plus(1, ChronoUnit.DAYS)

        When("정원이 경계값 1과 최대값이면") {
            Then("검증 통과") {
                violations(buildRequest(start, 1)).contains("capacity") shouldBe false
                violations(buildRequest(start, PartyInfoLimits.MAX_CAPACITY)).contains("capacity") shouldBe false
            }
        }

        When("정원이 0이거나 최대값을 넘으면") {
            Then("검증 실패") {
                violations(buildRequest(start, 0)).contains("capacity") shouldBe true
                violations(buildRequest(start, PartyInfoLimits.MAX_CAPACITY + 1)).contains("capacity") shouldBe true
            }
        }

        When("종료가 시작보다 앞서면") {
            Then("검증 실패") {
                val request = buildRequest(start).copy(itinFinish = start.minusSeconds(1))
                violations(request).contains("itinFinishAfterItinStart") shouldBe true
            }
        }
    }
})
