package com.dogGetDrunk.meetjyou.place.tour

import com.dogGetDrunk.meetjyou.auth.social.kakao.HeldResponseServer
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.longs.shouldBeLessThan
import io.kotest.matchers.shouldBe
import org.springframework.web.client.RestClient
import java.time.Duration
import java.util.concurrent.TimeUnit

/**
 * The 관광공사 client built by TourApiConfig applies its configured timeouts. TourApiClientTest cannot
 * show this: MockRestServiceServer.bindTo swaps the request factory that carries the timeouts.
 */
class TourApiClientTimeoutTest : BehaviorSpec({

    given("관광공사 timeout 기본값") {
        then("connect 1s, read 2s") {
            val defaults = TourApiProperties()
            defaults.connectTimeout shouldBe Duration.ofSeconds(1)
            defaults.readTimeout shouldBe Duration.ofSeconds(2)
        }
    }

    given("관광공사가 요청을 받고 응답을 보류하면") {
        then("설정 빈으로 만든 클라이언트가 read timeout 뒤 UNREACHABLE로 1초 안에 실패한다") {
            HeldResponseServer().use { server ->
                val props = TourApiProperties(
                    baseUrl = server.baseUrl,
                    serviceKey = "test-key",
                    readTimeout = Duration.ofMillis(READ_TIMEOUT_MS),
                )
                val client = TourApiConfig(props).tourPlaceSource(RestClient.builder(), ObjectMapper())

                val startedNs = System.nanoTime()
                val error = shouldThrow<TourApiException> { client.searchKeyword("경주", null, null, PAGE_SIZE) }
                val elapsedMs = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNs)

                server.received.count shouldBe 0L
                error.reason shouldBe TourApiException.Reason.UNREACHABLE
                elapsedMs shouldBeLessThan MAX_ELAPSED_MS
            }
        }
    }
}) {
    private companion object {
        const val READ_TIMEOUT_MS = 200L
        const val MAX_ELAPSED_MS = 1_000L
        const val PAGE_SIZE = 10
    }
}
