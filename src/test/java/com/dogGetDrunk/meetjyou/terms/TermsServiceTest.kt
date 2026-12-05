package com.dogGetDrunk.meetjyou.terms

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.TermsNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.DuplicateTermsVersionException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.InactiveTermsAccessException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.TermsContentVerificationException
import com.dogGetDrunk.meetjyou.common.exception.business.terms.TermsEffectiveAtBeforeCurrentException
import com.dogGetDrunk.meetjyou.notification.broadcast.TermsReconsentBroadcaster
import com.dogGetDrunk.meetjyou.notification.event.TermsReconsentEvent
import com.dogGetDrunk.meetjyou.terms.dto.PublishTermsRequest
import com.dogGetDrunk.meetjyou.terms.dto.TermsUploadPar
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.MockKMatcherScope
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.unmockkAll
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.context.ApplicationEventPublisher
import org.springframework.http.HttpStatus
import org.springframework.transaction.PlatformTransactionManager
import java.time.Instant

class TermsServiceTest : BehaviorSpec() {
    private val termsRepository = mockk<TermsRepository>(relaxed = true)
    private val userTermsRepository = mockk<UserTermsRepository>(relaxed = true)
    private val termsContentUrlGenerator = mockk<TermsContentUrlGenerator>(relaxed = true)
    private val publisher = mockk<ApplicationEventPublisher>(relaxed = true)

    private val sut = TermsService(
        termsRepository,
        userTermsRepository,
        termsContentUrlGenerator,
        publisher,
        mockk<TermsReconsentBroadcaster>(),
        mockk<PlatformTransactionManager>(relaxed = true),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    init {
        beforeEach { clearAllMocks() }
        afterSpec { unmockkAll() }

        // ── saveUserTerms ────────────────────────────────────────────────────

        given("saveUserTerms 호출 시") {
            val user = UserFixtures.user()

            `when`("agreedTerms에 마케팅 약관 타입이 포함되면") {
                then("User의 marketingSnsConsented/marketingEmailConsented가 함께 갱신된다") {
                    val agreedTerms = listOf(
                        termsOf(TermsType.TERMS_OF_SERVICE),
                        termsOf(TermsType.MARKETING_SNS_EVENTS),
                    )

                    sut.saveUserTerms(user, agreedTerms)

                    user.marketingSnsConsented shouldBe true
                    user.marketingEmailConsented shouldBe false
                }
            }

            `when`("agreedTerms에 마케팅 약관 타입이 없으면") {
                then("User의 marketingSnsConsented/marketingEmailConsented는 false로 유지된다") {
                    val agreedTerms = listOf(termsOf(TermsType.TERMS_OF_SERVICE))

                    sut.saveUserTerms(user, agreedTerms)

                    user.marketingSnsConsented shouldBe false
                    user.marketingEmailConsented shouldBe false
                }
            }
        }

        // ── recordConsentChange ──────────────────────────────────────────────

        given("recordConsentChange 호출 시") {
            val user = UserFixtures.user()

            `when`("이전 동의 이력이 없고 agreed=true로 호출되면") {
                then("AGREED 액션으로 UserTerms가 저장된다") {
                    val activeTerms = termsOf(TermsType.MARKETING_SNS_EVENTS)
                    every {
                        userTermsRepository.findTopByUser_IdAndTerms_TypeOrderByIdDesc(user.id, TermsType.MARKETING_SNS_EVENTS)
                    } returns null
                    every { currentTermsOf(TermsType.MARKETING_SNS_EVENTS) } returns activeTerms

                    val saved = slot<UserTerms>()
                    every { userTermsRepository.save(capture(saved)) } answers { saved.captured }

                    sut.recordConsentChange(user, TermsType.MARKETING_SNS_EVENTS, true)

                    saved.captured.action shouldBe TermsAgreementAction.AGREED
                }
            }

            `when`("최신 이력의 action이 요청과 동일하면") {
                then("새 UserTerms row를 저장하지 않는다") {
                    val activeTerms = termsOf(TermsType.MARKETING_EMAIL_EVENTS)
                    val latest = UserTerms(terms = activeTerms, user = user, action = TermsAgreementAction.WITHDRAWN)
                    every {
                        userTermsRepository.findTopByUser_IdAndTerms_TypeOrderByIdDesc(user.id, TermsType.MARKETING_EMAIL_EVENTS)
                    } returns latest

                    sut.recordConsentChange(user, TermsType.MARKETING_EMAIL_EVENTS, false)

                    verify(exactly = 0) { userTermsRepository.save(any()) }
                }
            }

            `when`("해당 타입의 시행 중인 약관이 존재하지 않으면") {
                then("TermsNotFoundException을 던진다") {
                    every {
                        userTermsRepository.findTopByUser_IdAndTerms_TypeOrderByIdDesc(user.id, TermsType.MARKETING_SNS_EVENTS)
                    } returns null
                    every { currentTermsOf(TermsType.MARKETING_SNS_EVENTS) } returns null

                    shouldThrow<TermsNotFoundException> {
                        sut.recordConsentChange(user, TermsType.MARKETING_SNS_EVENTS, true)
                    }
                }
            }
        }

        // ── publishTerms ─────────────────────────────────────────────────────

        given("publishTerms 호출 시") {
            val request = PublishTermsRequest(
                type = TermsType.TERMS_OF_SERVICE,
                version = "2.0",
                displayText = "이용약관",
                required = true,
                contentHash = "hash-v2",
            )
            val publishedKey = "terms/published/7d0c2f0e-0000-4000-8000-000000000000.html"

            `when`("동일한 타입·버전의 약관이 이미 존재하면") {
                then("DuplicateTermsVersionException을 던지고 약관 저장이나 재동의 이벤트가 없다") {
                    every {
                        termsContentUrlGenerator.publishContent(request.type, request.version, request.contentHash)
                    } returns publishedKey
                    every {
                        termsRepository.existsByTypeAndVersion(TermsType.TERMS_OF_SERVICE, "2.0")
                    } returns true

                    shouldThrow<DuplicateTermsVersionException> {
                        sut.publishTerms(request)
                    }

                    verify(exactly = 0) { termsRepository.save(any()) }
                    verify(exactly = 0) { termsRepository.saveAndFlush(any()) }
                    verify(exactly = 0) { publisher.publishEvent(any<TermsReconsentEvent>()) }
                }
            }

            `when`("본문이 없거나 해시가 달라 게시 경로에 복사하지 못하면") {
                then("TermsContentVerificationException을 던지고 DB를 건드리지 않는다") {
                    every {
                        termsContentUrlGenerator.publishContent(request.type, request.version, request.contentHash)
                    } returns null

                    shouldThrow<TermsContentVerificationException> {
                        sut.publishTerms(request)
                    }

                    verify(exactly = 0) { termsRepository.existsByTypeAndVersion(any(), any()) }
                    verify(exactly = 0) { termsRepository.save(any()) }
                }
            }

            `when`("동일 타입의 기존 활성 약관이 없으면") {
                then("게시 경로를 가리키는 새 약관만 저장하고 재동의 이벤트는 발행하지 않는다") {
                    val saved = slot<Terms>()
                    every {
                        termsContentUrlGenerator.publishContent(request.type, request.version, request.contentHash)
                    } returns publishedKey
                    every {
                        termsRepository.findByTypeAndStatus(TermsType.TERMS_OF_SERVICE, TermsStatus.ACTIVE)
                    } returns null
                    every { termsRepository.save(capture(saved)) } answers { firstArg() }

                    sut.publishTerms(request)

                    saved.captured.contentObjectKey shouldBe publishedKey
                    saved.captured.contentHash shouldBe request.contentHash
                    verify(exactly = 0) { publisher.publishEvent(any<TermsReconsentEvent>()) }
                }
            }

            `when`("동일 타입의 기존 활성 약관이 있으면") {
                then("기존 약관을 INACTIVE로 먼저 flush한 뒤 새 약관을 저장하고 재동의 이벤트를 발행한다") {
                    val previousTerms = termsOf(TermsType.TERMS_OF_SERVICE)
                    every {
                        termsContentUrlGenerator.publishContent(request.type, request.version, request.contentHash)
                    } returns publishedKey
                    every {
                        termsRepository.findByTypeAndStatus(TermsType.TERMS_OF_SERVICE, TermsStatus.ACTIVE)
                    } returns previousTerms
                    every { termsRepository.saveAndFlush(any()) } answers { firstArg() }
                    every { termsRepository.save(any()) } answers { firstArg() }

                    sut.publishTerms(request)

                    previousTerms.status shouldBe TermsStatus.INACTIVE
                    verifyOrder {
                        termsRepository.saveAndFlush(previousTerms)
                        termsRepository.save(match { it.contentObjectKey == publishedKey })
                    }
                    verify(exactly = 1) { publisher.publishEvent(any<TermsReconsentEvent>()) }
                }
            }
        }

        given("현재 시행 버전이 있는 타입에 시행일을 지정해 publishTerms 호출 시") {
            val current = termsOf(TermsType.TERMS_OF_SERVICE, effectiveAt = Instant.parse("2026-12-01T00:00:00Z"))
            fun requestAt(effectiveAt: Instant) = PublishTermsRequest(
                type = TermsType.TERMS_OF_SERVICE,
                version = "2.0",
                displayText = "이용약관",
                required = true,
                contentHash = "hash-v2",
                effectiveAt = effectiveAt,
            )

            `when`("시행일이 현재 버전보다 이르면") {
                then("본문 복사 전에 TermsEffectiveAtBeforeCurrentException을 던지고 저장과 재동의 이벤트가 없다") {
                    every { currentTermsOf(TermsType.TERMS_OF_SERVICE) } returns current

                    val error = shouldThrow<TermsEffectiveAtBeforeCurrentException> {
                        sut.publishTerms(requestAt(current.effectiveAt.minusSeconds(1)))
                    }

                    error.errorCode.status shouldBe HttpStatus.BAD_REQUEST
                    error.errorCode.message shouldBe "Terms effective date must not precede the current version"

                    verify(exactly = 0) { termsContentUrlGenerator.publishContent(any(), any(), any()) }
                    verify(exactly = 0) { termsRepository.save(any()) }
                    verify(exactly = 0) { termsRepository.saveAndFlush(any()) }
                    verify(exactly = 0) { publisher.publishEvent(any<TermsReconsentEvent>()) }
                }
            }

            `when`("시행일이 현재 버전과 같으면") {
                then("게시해 새 약관을 저장한다") {
                    val request = requestAt(current.effectiveAt)
                    every { currentTermsOf(TermsType.TERMS_OF_SERVICE) } returns current
                    every {
                        termsContentUrlGenerator.publishContent(request.type, request.version, request.contentHash)
                    } returns "terms/published/7d0c2f0e-0000-4000-8000-000000000001.html"
                    every {
                        termsRepository.findByTypeAndStatus(TermsType.TERMS_OF_SERVICE, TermsStatus.ACTIVE)
                    } returns null
                    every { termsRepository.save(any()) } answers { firstArg() }

                    sut.publishTerms(request)

                    verify(exactly = 1) { termsRepository.save(match { it.effectiveAt == current.effectiveAt }) }
                }
            }
        }

        // ── getTermsContentUrl ──────────────────────────────────────────────

        given("getTermsContentUrl 호출 시") {
            val now = Instant.now()
            val current = termsOf(TermsType.TERMS_OF_SERVICE, effectiveAt = now.minusSeconds(HOUR))
            val superseded = termsOf(TermsType.TERMS_OF_SERVICE, effectiveAt = now.minusSeconds(2 * HOUR))
            val scheduled = termsOf(TermsType.TERMS_OF_SERVICE, effectiveAt = now.plusSeconds(HOUR))
            val par = ParResponse(url = "https://example.com/download", httpMethod = "GET", expiresAt = now)

            `when`("현재 시행 버전이면") {
                then("다운로드 URL을 발급한다") {
                    every { termsRepository.findByUuid(current.uuid) } returns current
                    every { currentTermsOf(TermsType.TERMS_OF_SERVICE) } returns current
                    every { termsContentUrlGenerator.generateDownloadPar(current.contentObjectKey) } returns par

                    sut.getTermsContentUrl(current.uuid.toString()).downloadUrl shouldBe par.url
                }
            }

            `when`("시행 예정 버전이면") {
                then("다운로드 URL을 발급한다") {
                    every { termsRepository.findByUuid(scheduled.uuid) } returns scheduled
                    every { currentTermsOf(TermsType.TERMS_OF_SERVICE) } returns current
                    every { termsContentUrlGenerator.generateDownloadPar(scheduled.contentObjectKey) } returns par

                    sut.getTermsContentUrl(scheduled.uuid.toString()).downloadUrl shouldBe par.url
                }
            }

            `when`("더 늦은 버전에 밀려난 버전이면") {
                then("상태 거부(409) INACTIVE_TERMS_ACCESS를 던지고 URL을 발급하지 않는다") {
                    every { termsRepository.findByUuid(superseded.uuid) } returns superseded
                    every { currentTermsOf(TermsType.TERMS_OF_SERVICE) } returns current

                    val exception = shouldThrow<InactiveTermsAccessException> {
                        sut.getTermsContentUrl(superseded.uuid.toString())
                    }

                    exception.errorCode shouldBe ErrorCode.INACTIVE_TERMS_ACCESS
                    exception.errorCode.status shouldBe HttpStatus.CONFLICT

                    verify(exactly = 0) { termsContentUrlGenerator.generateDownloadPar(any()) }
                }
            }
        }

        // ── createContentUploadPar ──────────────────────────────────────────

        given("createContentUploadPar 호출 시") {
            `when`("타입과 버전이 주어지면") {
                then("생성기가 반환한 업로드 PAR를 그대로 반환한다") {
                    val uploadPar = TermsUploadPar(
                        objectKey = "terms/service/v2.0.html",
                        par = ParResponse(
                            url = "https://example.com/upload",
                            httpMethod = "PUT",
                            expiresAt = Instant.now(),
                        ),
                    )
                    every {
                        termsContentUrlGenerator.generateUploadPar(TermsType.TERMS_OF_SERVICE, "2.0")
                    } returns uploadPar

                    val result = sut.createContentUploadPar(TermsType.TERMS_OF_SERVICE, "2.0")

                    result shouldBe uploadPar
                }
            }
        }
    }

    private fun termsOf(type: TermsType, effectiveAt: Instant = Instant.now()): Terms = Terms(
        type = type,
        version = "1.0",
        displayText = "$type display text",
        required = false,
        contentObjectKey = type.toObjectKey("1.0"),
        contentHash = "hash-${type.name}",
        effectiveAt = effectiveAt,
    )

    // Stub target for "the version of this type in force now", whatever the clock reads.
    private fun MockKMatcherScope.currentTermsOf(type: TermsType): Terms? =
        termsRepository.findFirstByTypeAndEffectiveAtLessThanEqualOrderByEffectiveAtDescIdDesc(type, any())

    private companion object {
        const val HOUR = 3600L
    }
}
