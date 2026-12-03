package com.dogGetDrunk.meetjyou.image.cleanup

import com.dogGetDrunk.meetjyou.cloud.oracle.OracleObjectStorageService
import com.dogGetDrunk.meetjyou.cloud.oracle.dto.ObjectNamePage
import com.dogGetDrunk.meetjyou.common.discord.DiscordAlertService
import com.dogGetDrunk.meetjyou.image.ImageTarget
import com.dogGetDrunk.meetjyou.party.PartyRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.oracle.bmc.model.BmcException
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.springframework.dao.DataAccessResourceFailureException
import java.util.UUID

/** AT-004: the daily sweep deletes only images whose party or post row is gone. */
class OrphanImageSweepSchedulerTest : BehaviorSpec() {
    private val storage = mockk<OracleObjectStorageService>()
    private val partyRepository = mockk<PartyRepository>()
    private val postRepository = mockk<PostRepository>()
    private val alerts = mockk<DiscordAlertService>(relaxed = true)
    private val sut = OrphanImageSweepScheduler(storage, partyRepository, postRepository, alerts)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private val deleted = mutableListOf<String>()

    private fun names(vararg targets: ImageTarget, uuid: UUID) = targets.map { it.toObjectName(uuid) }

    private fun partyNames(uuid: UUID) = names(ImageTarget.PARTY_ORIGINAL, ImageTarget.PARTY_THUMBNAIL, uuid = uuid)

    private fun postNames(uuid: UUID) = names(ImageTarget.POST_ORIGINAL, ImageTarget.POST_THUMBNAIL, uuid = uuid)

    private fun listing(prefix: String, vararg pages: List<String>) {
        pages.forEachIndexed { index, page ->
            val start = if (index == 0) null else "$prefix$index"
            val next = if (index == pages.lastIndex) null else "$prefix${index + 1}"
            every { storage.listObjectNames(prefix, start) } returns ObjectNamePage(page, next)
        }
    }

    private fun existing(parties: Set<UUID> = emptySet(), posts: Set<UUID> = emptySet()) {
        every { partyRepository.findExistingUuids(any()) } answers { firstArg<Collection<UUID>>().filter { it in parties } }
        every { postRepository.findExistingUuids(any()) } answers { firstArg<Collection<UUID>>().filter { it in posts } }
    }

    init {
        beforeEach {
            clearAllMocks()
            deleted.clear()
            every { storage.deleteObject(any()) } answers {
                deleted += firstArg<String>()
                true
            }
        }

        given("파티와 모집글 파일이 섞여 있을 때") {
            val liveParty = UUID.randomUUID()
            val goneParty = UUID.randomUUID()
            val livePost = UUID.randomUUID()
            val gonePost = UUID.randomUUID()
            val odd = listOf(
                "image/party/notes.txt",
                "image/party/${goneParty}-original.png",
                "image/party/1-2-3-4-5-original.jpg",
                "image/party/${goneParty}-other.jpg",
            )

            `when`("정리를 한 번 돌리면") {
                then("행이 없는 파티와 모집글의 원본과 썸네일만 지우고, 형식이 다른 이름과 살아 있는 행은 남긴다") {
                    listing(PARTY_PREFIX, partyNames(liveParty) + partyNames(goneParty) + odd)
                    listing(POST_PREFIX, postNames(livePost) + postNames(gonePost))
                    existing(parties = setOf(liveParty), posts = setOf(livePost))

                    sut.sweep()

                    deleted shouldContainExactlyInAnyOrder partyNames(goneParty) + postNames(gonePost)
                    verify(exactly = 0) { alerts.sendOperationalAlert(any(), any(), any(), any()) }
                }
                then("파티와 모집글 두 접두사만 조회한다") {
                    listing(PARTY_PREFIX, emptyList())
                    listing(POST_PREFIX, emptyList())
                    existing()
                    val prefixes = mutableListOf<String>()
                    every { storage.listObjectNames(capture(prefixes), any()) } answers { ObjectNamePage(emptyList(), null) }

                    sut.sweep()

                    prefixes shouldContainExactlyInAnyOrder listOf(PARTY_PREFIX, POST_PREFIX)
                    verify(exactly = 0) { partyRepository.findExistingUuids(any()) }
                    verify(exactly = 0) { postRepository.findExistingUuids(any()) }
                }
            }
        }

        given("파티 파일 목록이 두 페이지일 때") {
            `when`("정리를 돌리면") {
                then("존재 확인 쿼리는 파일 수가 아니라 페이지마다 한 번이다") {
                    val first = (1..3).flatMap { partyNames(UUID.randomUUID()) }
                    val second = (1..3).flatMap { partyNames(UUID.randomUUID()) }
                    listing(PARTY_PREFIX, first, second)
                    listing(POST_PREFIX, emptyList())
                    existing()

                    sut.sweep()

                    verify(exactly = 2) { partyRepository.findExistingUuids(any()) }
                    deleted shouldContainExactlyInAnyOrder first + second
                }
            }
        }

        given("고아 파일 삭제가 실패하면") {
            val gone = UUID.randomUUID()

            `when`("정리를 두 번 돌리면") {
                then("첫 실행은 알림 1건을 보내고, 다음 실행에서 같은 파일을 다시 지운다") {
                    listing(PARTY_PREFIX, partyNames(gone))
                    listing(POST_PREFIX, emptyList())
                    existing()
                    val failing = partyNames(gone).first()
                    var failOnce = true
                    every { storage.deleteObject(any()) } answers {
                        val name = firstArg<String>()
                        if (name == failing && failOnce) {
                            failOnce = false
                            false
                        } else {
                            deleted += name
                            true
                        }
                    }

                    sut.sweep()
                    verify(exactly = 1) { alerts.sendOperationalAlert(SOURCE, any(), any(), any()) }

                    sut.sweep()
                    verify(exactly = 1) { alerts.sendOperationalAlert(SOURCE, any(), any(), any()) }
                    deleted.count { it == failing } shouldBe 1
                }
            }
        }

        given("목록 조회가 실패하면") {
            `when`("정리를 돌리면") {
                then("예외를 밖으로 던지지 않고 알림 1건을 보낸다") {
                    every { storage.listObjectNames(PARTY_PREFIX, null) } throws
                        BmcException(503, "unavailable", "ServiceUnavailable", "req")

                    sut.sweep()

                    val exceptionClass = slot<String>()
                    verify(exactly = 1) { alerts.sendOperationalAlert(SOURCE, capture(exceptionClass), any(), any()) }
                    exceptionClass.captured shouldBe "BmcException"
                    verify(exactly = 0) { storage.deleteObject(any()) }
                }
            }
        }

        given("존재 확인 쿼리가 실패하면") {
            `when`("정리를 돌리면") {
                then("예외를 밖으로 던지지 않고 알림 1건을 보내며 그 페이지는 지우지 않는다") {
                    listing(PARTY_PREFIX, partyNames(UUID.randomUUID()))
                    every { partyRepository.findExistingUuids(any()) } throws DataAccessResourceFailureException("down")

                    sut.sweep()

                    verify(exactly = 1) { alerts.sendOperationalAlert(SOURCE, any(), any(), any()) }
                    verify(exactly = 0) { storage.deleteObject(any()) }
                }
            }
        }
    }

    private companion object {
        const val PARTY_PREFIX = "image/party/"
        const val POST_PREFIX = "image/post/"
        const val SOURCE = "OrphanImageSweepScheduler"
    }
}
