package com.dogGetDrunk.meetjyou.terms

import com.dogGetDrunk.meetjyou.cloud.oracle.OracleObjectStorageService
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import java.security.MessageDigest
import java.time.Instant

class TermsContentUrlGeneratorImplTest : BehaviorSpec() {
    private val storage = mockk<OracleObjectStorageService>(relaxed = true)
    private val sut = TermsContentUrlGeneratorImpl(storage)

    private val type = TermsType.PRIVACY_COLLECTION_USE
    private val version = "3.1"
    private val stagingKey = TermsContentKeys.staging(type, version)
    private val content = "<html>개인정보 수집 이용 동의 v3.1</html>".toByteArray()

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }
        afterSpec { unmockkAll() }

        given("업로드 PAR 발급") {
            `when`("타입과 버전이 주어지면") {
                then("스테이징 키로만 PAR을 발급하고 그 키를 돌려준다") {
                    val par = ParResponse(
                        url = "https://example.com/p/x",
                        httpMethod = "PUT",
                        expiresAt = Instant.now(),
                    )
                    every { storage.createUploadPar(stagingKey) } returns par

                    val result = sut.generateUploadPar(type, version)

                    result.objectKey shouldBe stagingKey
                    result.objectKey shouldStartWith TermsContentKeys.STAGING_ROOT
                    result.par shouldBe par
                    verify(exactly = 1) { storage.createUploadPar(stagingKey) }
                }
            }
        }

        given("본문 게시") {
            `when`("스테이징 본문의 해시가 일치하면(대소문자 무관)") {
                then("읽은 바이트 그대로 새 게시 키에 조건부 저장하고 그 키를 돌려준다") {
                    val putKey = slot<String>()
                    val putBody = slot<ByteArray>()
                    every { storage.getObjectContent(stagingKey) } returns content
                    every { storage.putObjectIfAbsent(capture(putKey), capture(putBody), any()) } returns Unit

                    val result = sut.publishContent(type, version, sha256Hex(content).uppercase())

                    result shouldBe putKey.captured
                    putKey.captured shouldStartWith TermsContentKeys.PUBLISHED_ROOT
                    putBody.captured shouldBe content
                }
            }

            `when`("두 번 게시하면") {
                then("매번 다른 게시 키에 저장한다") {
                    every { storage.getObjectContent(stagingKey) } returns content

                    val first = sut.publishContent(type, version, sha256Hex(content))
                    val second = sut.publishContent(type, version, sha256Hex(content))

                    first shouldNotBe second
                }
            }

            `when`("해시가 다르면") {
                then("null을 돌려주고 아무것도 저장하지 않는다") {
                    every { storage.getObjectContent(stagingKey) } returns content

                    sut.publishContent(type, version, sha256Hex("other".toByteArray())) shouldBe null

                    verify(exactly = 0) { storage.putObjectIfAbsent(any(), any(), any()) }
                }
            }

            `when`("스테이징 본문이 없으면") {
                then("null을 돌려주고 아무것도 저장하지 않는다") {
                    every { storage.getObjectContent(stagingKey) } returns null

                    sut.publishContent(type, version, sha256Hex(content)) shouldBe null

                    verify(exactly = 0) { storage.putObjectIfAbsent(any(), any(), any()) }
                }
            }
        }
    }

    private fun sha256Hex(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
