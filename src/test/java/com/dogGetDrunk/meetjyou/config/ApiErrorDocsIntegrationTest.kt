package com.dogGetDrunk.meetjyou.config

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.place.TRAVEL_DESTINATION_H2_URL
import com.dogGetDrunk.meetjyou.place.support.CountingTourConfig
import com.fasterxml.jackson.databind.ObjectMapper
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.assertSoftly
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.boot.test.web.client.TestRestTemplate
import org.springframework.context.annotation.Import
import org.springframework.http.HttpStatus
import org.springframework.test.context.ActiveProfiles

/**
 * AT-001, AT-002: the Swagger front page tells the client how errors look, lists every error code
 * from the enum and explains what a completed party still accepts. Read over HTTP without a token,
 * as the front end reads it.
 */
// Same context settings as PartyNoticeIntegrationTest on purpose: one cached context.
@SpringBootTest(
    webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties = [
        "spring.datasource.url=$TRAVEL_DESTINATION_H2_URL", "spring.jpa.properties.hibernate.generate_statistics=true",
    ],
)
@ActiveProfiles("test")
@Import(CountingTourConfig::class)
@MockBean(
    FirebaseApp::class, AuthenticationDetailsProvider::class, ObjectStorageClient::class, WorkRequestClient::class,
)
class ApiErrorDocsIntegrationTest : BehaviorSpec() {
    @Autowired private lateinit var rest: TestRestTemplate
    @Autowired private lateinit var mapper: ObjectMapper

    private fun description(): String {
        val response = rest.getForEntity("/v3/api-docs", String::class.java)
        response.statusCode shouldBe HttpStatus.OK
        return mapper.readTree(response.body).path("info").path("description").asText()
    }

    init {
        extensions(SpringExtension())

        given("AT-001 Swagger 문서의 첫 화면 설명") {
            then("모든 에러 코드가 이름, HTTP 상태, 메시지 행으로 들어 있다") {
                val text = description()

                assertSoftly {
                    ErrorCode.entries.forEach { code ->
                        text shouldContain "| `${code.name}` | ${code.status.value()} | ${code.message} |"
                    }
                }
            }
            then("응답 형식의 네 필드와 errorCode로 분기하라는 안내, Spring 기본 예외 안내가 있다") {
                val text = description()

                listOf("`status`", "`errorCode`", "`message`", "`values`", "분기는 `errorCode` 로", "Spring 기본 예외")
                    .forEach { text shouldContain it }
            }
        }

        given("AT-001 칸 안에 파이프가 든 값") {
            then("표가 깨지지 않게 이스케이프된다") {
                ApiErrorDocs.row("A|B", HTTP_CONFLICT, "x | y") shouldBe "| `A\\|B` | 409 | x \\| y |"
            }
        }

        given("AT-002 Swagger 문서의 종료된 파티 절") {
            then("거절 코드, 허용되는 요청과 채팅 전송 거절이 적혀 있다") {
                val text = description()

                assertSoftly {
                    COMPLETED_PARTY_TERMS.forEach { text shouldContain it }
                }
            }
        }
    }

    private companion object {
        const val HTTP_CONFLICT = 409
        val COMPLETED_PARTY_TERMS = listOf(
            "PARTY_COMPLETED", "나가기", "거절 재시도", "완료 재호출", "수락 재시도", "Idempotency-Key", "이미지 다운로드",
            "채팅 읽음", "알림 센터", "조회수", "계획서 수정", "CHATROOM_ACCESS_DENIED",
        )
    }
}
