package com.dogGetDrunk.meetjyou.acceptance.stability

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import org.springframework.test.context.cache.ContextCacheUtils

private const val MEASUREMENT_PROPERTY = "meetjyou.measurement"
private const val CAP_PROPERTY = "spring.test.context.cache.maxSize"
private const val REGULAR_CAP = "8"

/**
 * The number of contexts the test JVM keeps (AC4). A measurement run (PIT, Kover) sets its own cap and
 * runs this test too, so there it only checks that the cap the build passed is the one in force.
 */
class ContextCacheCapAcceptanceTest : BehaviorSpec({

    given("AC4 이 테스트 JVM의 컨텍스트 캐시 상한") {
        then("AC4 측정 설정이 없으면 8이고, 측정 실행이면 빌드가 넘긴 값이다") {
            val measuring = System.getProperty(MEASUREMENT_PROPERTY) != null
            val expected = if (measuring) System.getProperty(CAP_PROPERTY) else REGULAR_CAP

            ContextCacheUtils.retrieveMaxCacheSize().toString() shouldBe expected
        }
    }
})
