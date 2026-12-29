package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.cloud.oracle.OracleObjectStorageService
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.config.OracleProps
import com.dogGetDrunk.meetjyou.image.ImageTarget
import com.dogGetDrunk.meetjyou.image.cloud.oracle.service.UserImgService
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.WithdrawnUserPurgeScheduler
import com.dogGetDrunk.meetjyou.user.WithdrawnUserPurgeService
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.oracle.bmc.model.BmcException
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.objectstorage.requests.DeleteObjectRequest
import com.oracle.bmc.objectstorage.responses.DeleteObjectResponse
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import io.mockk.verifyOrder
import org.springframework.test.util.ReflectionTestUtils

/**
 * AC25, AC26: expired withdrawal purge deletes original and thumbnail profile objects for every
 * target regardless of hasProfileImage, treats 404 as gone, excludes failed targets with one alert,
 * and retries them on the next run.
 */
class WithdrawnUserPurgeAcceptanceTest : BehaviorSpec() {
    private val purgeService = mockk<WithdrawnUserPurgeService>(relaxed = true)
    private val objectStorageClient = mockk<ObjectStorageClient>()
    private val discordAlertService = mockk<DiscordAlertService>(relaxed = true)
    private val oracleProps = OracleProps(
        bucketName = "test-bucket",
        namespace = "test-namespace",
        parExpirationMinutes = 60,
        region = "ap-seoul-1",
    )
    private val userImgService = UserImgService(OracleObjectStorageService(objectStorageClient, oracleProps))
    private val sut = WithdrawnUserPurgeScheduler(purgeService, userImgService, discordAlertService)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun userWith(id: Long, nickname: String, hasImage: Boolean): User {
        val user = UserFixtures.user(email = "$nickname@example.com", nickname = nickname, externalId = nickname)
        user.hasProfileImage = hasImage
        ReflectionTestUtils.setField(user, "id", id)
        return user
    }

    private fun profileObjects(user: User): List<String> = listOf(
        ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(user.uuid),
        ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(user.uuid),
    )

    private fun stubDeletes(failures: Set<String> = emptySet(), absent: Set<String> = emptySet()) {
        every { objectStorageClient.deleteObject(any<DeleteObjectRequest>()) } answers {
            val name = firstArg<DeleteObjectRequest>().objectName
            when (name) {
                in failures -> throw BmcException(OCI_SERVER_ERROR, "Internal error", "InternalError", "req")
                in absent -> throw BmcException(OCI_NOT_FOUND, "Not found", "ObjectNotFound", "req")
                else -> DeleteObjectResponse.builder().build()
            }
        }
    }

    init {
        beforeEach { clearAllMocks() }

        given("AC25 탈퇴 30일이 지난 회원이 사진 표시 켜짐·꺼짐으로 섞여 있으면") {
            val withPhoto = userWith(1L, "img", hasImage = true)
            val withoutPhoto = userWith(2L, "noimg", hasImage = false)
            val withPhotoObjects = profileObjects(withPhoto)
            val withoutPhotoObjects = profileObjects(withoutPhoto)

            `when`("정리 스케줄러가 돌면") {
                then("AC25 둘 다 원본과 썸네일을 지운 뒤 DB를 정리하고(404는 성공) 알림을 보내지 않는다") {
                    every { purgeService.findPurgeTargets(any()) } returns listOf(withPhoto, withoutPhoto)
                    stubDeletes(absent = withoutPhotoObjects.toSet())

                    sut.purgeExpiredWithdrawals()

                    verifyOrder {
                        objectStorageClient.deleteObject(match { it.objectName == withPhotoObjects[0] })
                        objectStorageClient.deleteObject(match { it.objectName == withPhotoObjects[1] })
                        objectStorageClient.deleteObject(match { it.objectName == withoutPhotoObjects[0] })
                        objectStorageClient.deleteObject(match { it.objectName == withoutPhotoObjects[1] })
                        purgeService.purge(listOf(withPhoto.id, withoutPhoto.id), any())
                    }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("AC26 일부 회원의 프로필 파일 삭제가 실패하면") {
            val failedWithPhoto = userWith(1L, "fimg", hasImage = true)
            val failedNoPhoto = userWith(2L, "fnoimg", hasImage = false)
            val okWithPhoto = userWith(3L, "okimg", hasImage = true)
            val okNoPhoto = userWith(4L, "oknoimg", hasImage = false)

            `when`("첫 실행에서 실패하고 다음 날 복구 후 재실행하면") {
                then("AC26 실패한 둘만 제외하고 알림 1건을 보내며 다음 날 둘을 삭제·정리한다") {
                    val allTargets = listOf(failedWithPhoto, failedNoPhoto, okWithPhoto, okNoPhoto)
                    every { purgeService.findPurgeTargets(any()) } returns allTargets
                    stubDeletes(
                        failures = setOf(
                            ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(failedWithPhoto.uuid),
                            ImageTarget.USER_PROFILE_THUMBNAIL.toObjectName(failedNoPhoto.uuid),
                        ),
                        absent = profileObjects(okNoPhoto).toSet(),
                    )
                    val summary = slot<String>()
                    val detail = slot<String>()

                    sut.purgeExpiredWithdrawals()

                    verify(exactly = 1) { purgeService.purge(listOf(okWithPhoto.id, okNoPhoto.id), any()) }
                    verify(exactly = 1) {
                        discordAlertService.sendOperationalAlert(any(), any(), capture(summary), capture(detail))
                    }
                    val alertText = "${summary.captured} ${detail.captured}"
                    summary.captured shouldContain "2"
                    alertText shouldContain failedWithPhoto.uuid.toString()
                    alertText shouldContain failedNoPhoto.uuid.toString()
                    alertText shouldNotContain okWithPhoto.uuid.toString()
                    alertText shouldNotContain okNoPhoto.uuid.toString()

                    clearAllMocks()
                    every { purgeService.findPurgeTargets(any()) } returns listOf(failedWithPhoto, failedNoPhoto)
                    stubDeletes()

                    sut.purgeExpiredWithdrawals()

                    verify(exactly = 1) { purgeService.purge(listOf(failedWithPhoto.id, failedNoPhoto.id), any()) }
                    verify(exactly = 0) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }

        given("AC26 사진 표시 꺼짐 회원만 있고 파일 삭제가 실패하면") {
            val onlyTarget = userWith(1L, "onlynoimg", hasImage = false)

            `when`("정리 스케줄러가 돌면") {
                then("AC26 DB 정리를 부르지 않고 알림 1건을 보낸다") {
                    every { purgeService.findPurgeTargets(any()) } returns listOf(onlyTarget)
                    stubDeletes(failures = setOf(ImageTarget.USER_PROFILE_ORIGINAL.toObjectName(onlyTarget.uuid)))

                    sut.purgeExpiredWithdrawals()

                    verify(exactly = 0) { purgeService.purge(any(), any()) }
                    verify(exactly = 1) { discordAlertService.sendOperationalAlert(any(), any(), any(), any()) }
                }
            }
        }
    }

    private companion object {
        const val OCI_SERVER_ERROR = 500
        const val OCI_NOT_FOUND = 404
    }
}
