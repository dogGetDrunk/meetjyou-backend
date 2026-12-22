package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.PostImgService
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID
import kotlin.reflect.full.findAnnotation
import kotlin.reflect.full.functions

/**
 * Which object's image a party shows (its visible post's), and that the DB reads finish in a read-only
 * transaction before any OCI call.
 */
class CompanionImageServiceTest : BehaviorSpec() {
    private val postRepository = mockk<PostRepository>()
    private val postImgService = mockk<PostImgService>()
    private val transactionManager = mockk<PlatformTransactionManager>(relaxed = true)
    private val sut = CompanionImageService(postRepository, postImgService, transactionManager)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun hiddenPost(): Post = NotificationCenterFixtures.party()

    private fun visiblePost(): Post = NotificationCenterFixtures.post(hiddenPost(), UserFixtures.user())

    private fun par(name: String) =
        ParResponse(url = "https://par/$name", httpMethod = "GET", expiresAt = Instant.EPOCH)

    init {
        given("원본 다운로드") {
            `when`("공개된 모집글이면") {
                then("트랜잭션을 끝낸 뒤 모집글 PAR을 발급한다") {
                    val post = visiblePost()
                    every { postRepository.findByLegacyPartyUuid(post.legacyPartyUuid) } returns post
                    every { postImgService.createPostOriginalImgDownloadPars(post.uuid) } returns par("post")

                    sut.resolveOriginal(post.legacyPartyUuid) shouldBe par("post")
                    verifyOrder {
                        transactionManager.getTransaction(match { it.isReadOnly })
                        transactionManager.commit(any())
                        postImgService.createPostOriginalImgDownloadPars(post.uuid)
                    }
                }
            }

            `when`("숨은 모집글이면") {
                then("null이고 OCI를 부르지 않는다") {
                    val post = hiddenPost()
                    every { postRepository.findByLegacyPartyUuid(post.legacyPartyUuid) } returns post

                    sut.resolveOriginal(post.legacyPartyUuid) shouldBe null
                    verify(exactly = 0) { postImgService.createPostOriginalImgDownloadPars(any()) }
                }
            }

            `when`("파티가 없으면") {
                then("PartyNotFoundException") {
                    val uuid = UUID.randomUUID()
                    every { postRepository.findByLegacyPartyUuid(uuid) } returns null

                    shouldThrow<PartyNotFoundException> { sut.resolveOriginal(uuid) }
                }
            }
        }

        given("썸네일 일괄 다운로드") {
            `when`("공개된 모집글, 없는 파티, 숨은 모집글을 섞으면") {
                then("입력 순서와 길이를 지키고, 쿼리 1번 뒤 이미지가 있는 것만 OCI를 부른다") {
                    val visible = visiblePost()
                    val hidden = hiddenPost()
                    val uuids = listOf(hidden.legacyPartyUuid, UUID.randomUUID(), visible.legacyPartyUuid)
                    every { postRepository.findAllByLegacyPartyUuidIn(uuids) } returns listOf(visible, hidden)
                    every {
                        postImgService.createPostThumbnailImgDownloadPars(listOf(visible.uuid))
                    } returns listOf(par("post"))

                    sut.resolveThumbnails(uuids) shouldContainExactly listOf(null, null, par("post"))
                    verify(exactly = 1) { postRepository.findAllByLegacyPartyUuidIn(uuids) }
                    verify(exactly = 1) { postImgService.createPostThumbnailImgDownloadPars(any()) }
                    verifyOrder {
                        transactionManager.commit(any())
                        postImgService.createPostThumbnailImgDownloadPars(listOf(visible.uuid))
                    }
                }
            }
        }

        given("트랜잭션 경계") {
            then("클래스와 공개 메서드에 @Transactional이 없다 (OCI 호출 중 커넥션 점유 방지)") {
                CompanionImageService::class.findAnnotation<Transactional>() shouldBe null
                listOf("resolveOriginal", "resolveThumbnails").forEach { name ->
                    CompanionImageService::class.functions.single { it.name == name }
                        .findAnnotation<Transactional>() shouldBe null
                }
            }
        }
    }
}
