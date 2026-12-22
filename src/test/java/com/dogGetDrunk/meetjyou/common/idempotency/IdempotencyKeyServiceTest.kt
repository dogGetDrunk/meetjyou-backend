package com.dogGetDrunk.meetjyou.common.idempotency

import com.dogGetDrunk.meetjyou.common.exception.business.idempotency.IdempotencyKeyConflictException
import com.dogGetDrunk.meetjyou.companion.dto.CreatePartyRequest
import com.dogGetDrunk.meetjyou.post.dto.CreatePostRequest
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule
import com.fasterxml.jackson.module.kotlin.registerKotlinModule
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import java.util.UUID

class IdempotencyKeyServiceTest : BehaviorSpec() {

    // The post create body as it was hashed while a post could only be attached to an existing party.
    private data class OldCreatePostBody(
        val partyUuid: UUID,
        val title: String,
        val content: String,
        val isInstant: Boolean,
        val companionSpec: Any? = null,
        val isPlanPublic: Boolean? = null,
    )

    private val idempotencyKeyRepository = mockk<IdempotencyKeyRepository>(relaxed = true)
    private val objectMapper = ObjectMapper().registerKotlinModule().registerModule(JavaTimeModule())
    private val sut = IdempotencyKeyService(idempotencyKeyRepository, objectMapper)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    // The party create request is the hashed body that carries Instant.now()-dependent validators.
    private fun samplePartyRequest(itinStart: Instant = Instant.now().plusSeconds(3600)) = CreatePartyRequest(
        name = "Trip",
        capacity = 4,
        itinStart = itinStart,
        itinFinish = itinStart.plusSeconds(3600),
        location = "Seoul",
    )

    init {
        beforeEach { clearAllMocks() }

        given("hashRequest 호출 시") {
            `when`("같은 요청 바디를 시간차를 두고 두 번 해싱하면") {
                then("동일한 해시가 나온다 (isItinStartAfterNow의 Instant.now() 의존성이 새어 들어가지 않음을 검증)") {
                    val request = samplePartyRequest()

                    val first = sut.hashRequest(request)
                    val second = sut.hashRequest(request)

                    first shouldBe second
                }
            }

            `when`("companion 칸이 없는 옛 앱의 모집글 작성 본문을 해싱하면") {
                then("그 칸이 생기기 전 본문의 해시와 같다 (배포를 사이에 둔 재시도가 409가 되지 않음)") {
                    val partyUuid = UUID.randomUUID()
                    val now = CreatePostRequest(
                        partyUuid = partyUuid, title = "Trip", content = "content",
                        isInstant = false, companionSpec = null,
                    )
                    val before = OldCreatePostBody(partyUuid, "Trip", "content", isInstant = false)

                    sut.hashRequest(now) shouldBe sut.hashRequest(before)
                }
            }

            `when`("직렬화 결과를 들여다보면") {
                then("@AssertTrue 검증 메서드 유래 프로퍼티가 섞여있지 않다 (@JsonIgnore 회귀 방지)") {
                    val json = objectMapper.writeValueAsString(samplePartyRequest())
                    // Jackson keeps the method's "is" prefix verbatim in the property name
                    // (isItinStartAfterNow, not itinStartAfterNow) - a lowercase-i substring
                    // check would silently never match and pass even with @JsonIgnore missing,
                    // so this parses the actual key set instead of pattern-matching the raw string.
                    val keys = objectMapper.readValue(json, Map::class.java).keys

                    keys shouldNotContain "isItinStartAfterNow"
                    keys shouldNotContain "isItinFinishAfterItinStart"
                }
            }

            `when`("바디가 다르면") {
                then("다른 해시가 나온다") {
                    val a = sut.hashRequest(samplePartyRequest(Instant.parse("2026-05-01T00:00:00Z")))
                    val b = sut.hashRequest(samplePartyRequest(Instant.parse("2026-06-01T00:00:00Z")))

                    a shouldBe a
                    (a == b) shouldBe false
                }
            }
        }

        given("resolveExisting 호출 시") {
            val user = UserFixtures.user()
            val hash = "hash-value"

            `when`("매치되는 row가 없으면") {
                then("null을 반환한다") {
                    every {
                        idempotencyKeyRepository.findByScopeAndUser_IdAndIdempotencyKey(
                            IdempotencyScope.CREATE_POST, user.id, "key-1",
                        )
                    } returns null

                    val result = sut.resolveExisting(IdempotencyScope.CREATE_POST, user, "key-1", hash)

                    result shouldBe null
                }
            }

            `when`("매치되는 row가 있고 해시가 같으면") {
                then("기존 resourceUuid를 반환한다") {
                    val resourceUuid = UUID.randomUUID()
                    val existing = IdempotencyKey(
                        scope = IdempotencyScope.CREATE_POST,
                        user = user,
                        idempotencyKey = "key-2",
                        resourceUuid = resourceUuid,
                        requestHash = hash,
                    )
                    every {
                        idempotencyKeyRepository.findByScopeAndUser_IdAndIdempotencyKey(
                            IdempotencyScope.CREATE_POST, user.id, "key-2",
                        )
                    } returns existing

                    val result = sut.resolveExisting(IdempotencyScope.CREATE_POST, user, "key-2", hash)

                    result shouldBe resourceUuid
                }
            }

            `when`("매치되는 row가 있는데 해시가 다르면") {
                then("IdempotencyKeyConflictException을 던진다") {
                    val existing = IdempotencyKey(
                        scope = IdempotencyScope.CREATE_POST,
                        user = user,
                        idempotencyKey = "key-3",
                        resourceUuid = UUID.randomUUID(),
                        requestHash = "old-hash",
                    )
                    every {
                        idempotencyKeyRepository.findByScopeAndUser_IdAndIdempotencyKey(
                            IdempotencyScope.CREATE_POST, user.id, "key-3",
                        )
                    } returns existing

                    shouldThrow<IdempotencyKeyConflictException> {
                        sut.resolveExisting(IdempotencyScope.CREATE_POST, user, "key-3", "new-hash")
                    }
                }
            }
        }

        given("record 호출 시") {
            `when`("정상적으로 호출되면") {
                then("IdempotencyKeyRepository.save가 1회 호출된다") {
                    val user = UserFixtures.user()
                    val resourceUuid = UUID.randomUUID()
                    every { idempotencyKeyRepository.save(any()) } returnsArgument 0

                    sut.record(IdempotencyScope.CREATE_POST, user, "key-4", resourceUuid, "hash-4")

                    verify(exactly = 1) { idempotencyKeyRepository.save(any()) }
                }
            }
        }
    }
}
