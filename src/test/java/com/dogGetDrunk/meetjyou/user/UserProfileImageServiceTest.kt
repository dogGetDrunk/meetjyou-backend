package com.dogGetDrunk.meetjyou.user

import com.dogGetDrunk.meetjyou.common.exception.business.ExternalServiceException
import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ParResponse
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ProfileImageNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.UserImgService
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
import java.time.Instant
import java.util.UUID

/**
 * AT-001..003: a profile photo PAR is issued only when UserDisplay would show the photo, and the DB
 * read finishes in a read-only transaction before any OCI call.
 */
class UserProfileImageServiceTest : BehaviorSpec() {
    private val repository = mockk<UserProfileImageRepository>()
    private val userImgService = mockk<UserImgService>()
    private val userService = mockk<UserService>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>()
    private val transactionManager = mockk<PlatformTransactionManager>(relaxed = true)
    private val sut = UserProfileImageService(
        repository, userImgService, userService, currentUserProvider, transactionManager,
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun shownUser(i: Int): User {
        val user = UserFixtures.user(email = UserFixtures.email(i), nickname = UserFixtures.nickname(i))
        user.hasProfileImage = true
        return user
    }

    private fun photoLessUser(i: Int) =
        UserFixtures.user(email = UserFixtures.email(i), nickname = UserFixtures.nickname(i))

    private fun par(uuid: UUID) = ParResponse(url = "https://par/$uuid", httpMethod = "GET", expiresAt = Instant.EPOCH)

    init {
        given("원본 다운로드") {
            `when`("사진이 있는 정상 회원이면") {
                then("읽기 전용 트랜잭션을 끝낸 뒤 원본 PAR을 발급한다") {
                    val user = shownUser(1)
                    every { repository.findAllByUuidIn(listOf(user.uuid)) } returns listOf(user)
                    every { userImgService.createUserProfileOriginalImgDownloadPars(user.uuid) } returns par(user.uuid)

                    sut.resolveOriginal(user.uuid) shouldBe par(user.uuid)
                    verifyOrder {
                        transactionManager.getTransaction(match { it.isReadOnly })
                        transactionManager.commit(any())
                        userImgService.createUserProfileOriginalImgDownloadPars(user.uuid)
                    }
                }
            }

            mapOf(
                "탈퇴 신청(유예 중, 사진 플래그 유지)" to UserFixtures.gracedUser(2),
                "완전 탈퇴" to UserFixtures.purgedUser(3),
                "사진 없는 정상 회원" to photoLessUser(4),
            ).forEach { (case, user) ->
                `when`("${case}이면") {
                    then("PROFILE_IMAGE_NOT_FOUND를 던지고 OCI를 부르지 않는다") {
                        every { repository.findAllByUuidIn(listOf(user.uuid)) } returns listOf(user)

                        shouldThrow<ProfileImageNotFoundException> { sut.resolveOriginal(user.uuid) }
                        verify(exactly = 0) { userImgService.createUserProfileOriginalImgDownloadPars(any()) }
                    }
                }
            }

            `when`("없는 UUID이면") {
                then("같은 PROFILE_IMAGE_NOT_FOUND를 던지고 OCI를 부르지 않는다") {
                    val uuid = UUID.randomUUID()
                    every { repository.findAllByUuidIn(listOf(uuid)) } returns emptyList()

                    shouldThrow<ProfileImageNotFoundException> { sut.resolveOriginal(uuid) }
                    verify(exactly = 0) { userImgService.createUserProfileOriginalImgDownloadPars(any()) }
                }
            }
        }

        given("내 프로필 이미지 업로드와 삭제") {
            val me = UUID.randomUUID()
            every { currentUserProvider.uuid } returns me

            `when`("업로드 PAR을 요청하면") {
                then("현재 회원 UUID로 발급한다") {
                    every { userImgService.createUserProfileImgUploadPars(me) } returns listOf(par(me))

                    sut.createUploadPars() shouldContainExactly listOf(par(me))
                }
            }

            `when`("삭제하면") {
                then("오브젝트를 지운 뒤 사진 플래그를 내린다") {
                    every { userImgService.deleteUserProfileImg(me) } returns true

                    sut.delete()
                    verifyOrder {
                        userImgService.deleteUserProfileImg(me)
                        userService.clearProfileImage()
                    }
                }
            }

            `when`("저장소가 파일을 지우지 못하면") {
                then("저장소 장애로 답하고 사진 플래그를 둔다") {
                    every { userImgService.deleteUserProfileImg(me) } returns false

                    shouldThrow<ExternalServiceException> { sut.delete() }.errorCode shouldBe
                        ErrorCode.IMAGE_STORAGE_UNAVAILABLE

                    verify(exactly = 0) { userService.clearProfileImage() }
                }
            }
        }

        given("썸네일 일괄 다운로드") {
            `when`("보여줄 회원과 보여주지 않을 회원이 섞여 있으면") {
                then("요청 순서 그대로, 보여주지 않을 자리는 null이고 OCI는 보여줄 회원에만 부른다") {
                    val shown = shownUser(1)
                    val graced = UserFixtures.gracedUser(2)
                    val purged = UserFixtures.purgedUser(3)
                    val photoLess = photoLessUser(4)
                    val unknown = UUID.randomUUID()
                    val request = listOf(graced.uuid, shown.uuid, purged.uuid, photoLess.uuid, unknown)
                    every { repository.findAllByUuidIn(request) } returns listOf(shown, graced, purged, photoLess)
                    every {
                        userImgService.createUserProfileThumbnailImgDownloadPars(listOf(shown.uuid))
                    } returns listOf(par(shown.uuid))

                    sut.resolveThumbnails(request) shouldContainExactly listOf(null, par(shown.uuid), null, null, null)
                    verify(exactly = 1) { repository.findAllByUuidIn(request) }
                    verify(exactly = 1) { userImgService.createUserProfileThumbnailImgDownloadPars(listOf(shown.uuid)) }
                    verifyOrder {
                        transactionManager.getTransaction(match { it.isReadOnly })
                        transactionManager.commit(any())
                        userImgService.createUserProfileThumbnailImgDownloadPars(listOf(shown.uuid))
                    }
                }
            }

            `when`("같은 회원이 두 번 들어 있으면") {
                then("두 자리 모두 PAR을 채운다") {
                    val shown = shownUser(1)
                    val request = listOf(shown.uuid, shown.uuid)
                    every { repository.findAllByUuidIn(request) } returns listOf(shown)
                    every {
                        userImgService.createUserProfileThumbnailImgDownloadPars(listOf(shown.uuid))
                    } returns listOf(par(shown.uuid))

                    sut.resolveThumbnails(request) shouldContainExactly listOf(par(shown.uuid), par(shown.uuid))
                }
            }
        }
    }
}
