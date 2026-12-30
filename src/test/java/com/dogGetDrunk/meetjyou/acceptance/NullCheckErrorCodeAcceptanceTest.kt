package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.common.exception.ErrorCode
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.CompanionService
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.place.PlaceRepository
import com.dogGetDrunk.meetjyou.place.PlaceSearchRepository
import com.dogGetDrunk.meetjyou.place.PlaceSearchService
import com.dogGetDrunk.meetjyou.place.Region
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.place.RegionLevel
import com.dogGetDrunk.meetjyou.place.RegionRepository
import com.dogGetDrunk.meetjyou.place.TravelDestination
import com.dogGetDrunk.meetjyou.place.TravelDestinationResolver
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.User
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import java.time.Instant
import java.util.UUID

class NullCheckErrorCodeAcceptanceTest : BehaviorSpec({

    val regions = listOf(
        Region("00", "미지정", "미지정", RegionLevel.SIDO, null, false),
        Region("11", "서울특별시", "서울특별시", RegionLevel.SIDO, null, true),
    )

    fun regionCatalog() = RegionCatalog(mockk<RegionRepository> { every { findAll() } returns regions })

    given("AC11 PlaceSearchService region check") {
        listOf("99999" to "unknown", "00" to "unsearchable").forEach { (code, label) ->
            `when`("searching with an $label region code") {
                then("AC11 throws INVALID_INPUT_VALUE without calling PlaceSearchRepository") {
                    val repo = mockk<PlaceSearchRepository>(relaxed = true)
                    val service = PlaceSearchService(regionCatalog(), repo)

                    val error = shouldThrow<InvalidInputException> { service.search("카페", code, 10) }

                    error.errorCode shouldBe ErrorCode.INVALID_INPUT_VALUE
                    verify(exactly = 0) { repo.findExact(any(), any(), any()) }
                    verify(exactly = 0) { repo.searchFullText(any(), any(), any()) }
                    verify(exactly = 0) { repo.searchRegionIndex(any(), any(), any()) }
                }
            }
        }

        `when`("searching with a valid searchable region code") {
            then("AC11 succeeds") {
                val repo = mockk<PlaceSearchRepository>(relaxed = true)
                val service = PlaceSearchService(regionCatalog(), repo)

                val result = service.search("카페", "11", 10)

                result.places shouldBe emptyList()
            }
        }
    }

    given("AC11 TravelDestinationResolver region check") {
        listOf("99999" to "unknown", "00" to "unsearchable").forEach { (code, label) ->
            `when`("resolving an $label region code") {
                then("AC11 throws INVALID_INPUT_VALUE") {
                    val resolver = TravelDestinationResolver(regionCatalog(), mockk<PlaceRepository>(relaxed = true))

                    val error = shouldThrow<InvalidInputException> { resolver.resolve(code, null) }

                    error.errorCode shouldBe ErrorCode.INVALID_INPUT_VALUE
                }
            }
        }

        `when`("resolving a valid searchable region code") {
            then("AC11 returns the destination with that region") {
                val resolver = TravelDestinationResolver(regionCatalog(), mockk<PlaceRepository>(relaxed = true))

                resolver.resolve("11", null) shouldBe TravelDestination("11", null)
            }
        }
    }

    given("AC11 CompanionService member access check") {
        val partyUuid = UUID.randomUUID()
        val callerUuid = UUID.randomUUID()
        val post = Post(
            itinStart = Instant.parse("2030-05-01T00:00:00Z"),
            itinFinish = Instant.parse("2030-05-03T00:00:00Z"),
            destination = "Seoul",
            joined = 1,
            capacity = 4,
            title = "Trip",
        )
        val user = User(null, "tester", AuthProvider.KAKAO, "ext-1")

        fun buildService(
            memberRepo: CompanionMemberRepository,
            applicationRepo: CompanionApplicationRepository,
        ): CompanionService {
            val current = mockk<CurrentUserProvider> { every { uuid } returns callerUuid }
            return CompanionService(
                postRepository = mockk(relaxed = true),
                companionPlanReader = mockk(relaxed = true),
                chatRoomRepository = mockk(relaxed = true),
                chatParticipantService = mockk(relaxed = true),
                chatRoomEventBroadcaster = mockk(relaxed = true),
                companionMemberRepository = memberRepo,
                companionApplicationRepository = applicationRepo,
                applicationInboxRepository = mockk(relaxed = true),
                userRepository = mockk(relaxed = true),
                publisher = mockk(relaxed = true),
                currentUserProvider = current,
                regionCatalog = regionCatalog(),
            )
        }

        listOf(
            "no membership" to null,
            "LEFT membership" to CompanionMember(post, user, CompanionRole.MEMBER).also { it.leave() },
            "BANNED membership" to CompanionMember(post, user, CompanionRole.MEMBER).also { it.ban() },
        ).forEach { (label, membership) ->
            `when`("caller has $label") {
                then("AC11 throws ACCESS_DENIED on getCompanionMembers and does not query applications") {
                    val memberRepo = mockk<CompanionMemberRepository> {
                        every { findByPostLegacyPartyUuidAndUserUuid(partyUuid, callerUuid) } returns membership
                    }
                    val appRepo = mockk<CompanionApplicationRepository>(relaxed = true)
                    val service = buildService(memberRepo, appRepo)

                    val error = shouldThrow<PartyMemberAccessDeniedException> {
                        service.getCompanionMembers(partyUuid)
                    }

                    error.errorCode shouldBe ErrorCode.ACCESS_DENIED
                    verify(exactly = 0) { appRepo.findAllByPostIdInAndApplicantIdInAndStatus(any(), any(), any()) }
                }
            }
        }

        `when`("caller has no membership on getPartyMembers") {
            then("AC11 throws ACCESS_DENIED") {
                val memberRepo = mockk<CompanionMemberRepository> {
                    every { findByPostLegacyPartyUuidAndUserUuid(partyUuid, callerUuid) } returns null
                }
                val service = buildService(memberRepo, mockk(relaxed = true))

                val error = shouldThrow<PartyMemberAccessDeniedException> { service.getPartyMembers(partyUuid) }

                error.errorCode shouldBe ErrorCode.ACCESS_DENIED
            }
        }

        `when`("caller is a JOINED member") {
            then("AC11 returns the companion members") {
                val joined = CompanionMember(post, user, CompanionRole.HOST)
                val memberRepo = mockk<CompanionMemberRepository> {
                    every { findByPostLegacyPartyUuidAndUserUuid(partyUuid, callerUuid) } returns joined
                    every {
                        findAllWithUserByPartyUuidAndMemberStatus(partyUuid, MemberStatus.JOINED)
                    } returns listOf(joined)
                }
                val appRepo = mockk<CompanionApplicationRepository>(relaxed = true)
                val service = buildService(memberRepo, appRepo)

                service.getCompanionMembers(partyUuid).shouldHaveSize(1)
            }
        }
    }
})
