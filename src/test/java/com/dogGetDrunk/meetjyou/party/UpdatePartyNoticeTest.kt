package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyCompletedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyNoticeRequest
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.ObjectMapper
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.mockk.clearAllMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.springframework.context.ApplicationEventPublisher
import java.util.UUID

/**
 * AT-006: only the host writes the notice, blank clears it, a completed party is read-only, and the
 * decision is made on the locked row.
 */
class UpdatePartyNoticeTest : BehaviorSpec() {

    private val partyRepository = mockk<PartyRepository>(relaxed = true)
    private val userPartyRepository = mockk<UserPartyRepository>(relaxed = true)
    private val currentUserProvider = mockk<CurrentUserProvider>(relaxed = true)
    private val partyApplicationRepository = mockk<PartyApplicationRepository>(relaxed = true)
    private val applicationInboxRepository = mockk<ApplicationInboxRepository>(relaxed = true)
    private val sut = PartyService(
        partyRepository, mockk<PostRepository>(relaxed = true), mockk<MarkerRepository>(relaxed = true),
        mockk<ChatRoomRepository>(relaxed = true),
        mockk<ChatParticipantService>(relaxed = true), mockk<ChatRoomEventBroadcaster>(relaxed = true),
        userPartyRepository, partyApplicationRepository, applicationInboxRepository,
        mockk<UserRepository>(relaxed = true), mockk<ApplicationEventPublisher>(relaxed = true),
        ObjectMapper(), currentUserProvider, PlaceTestDoubles.regionCatalog(),
    )

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private val host = UserFixtures.user()
    private val member = UserFixtures.user(email = "member@test.com", nickname = "member", externalId = "ext2")
    private val party = NotificationCenterFixtures.party().also { it.notice = NOTICE }

    private fun membership(user: User, role: PartyRole = PartyRole.MEMBER, change: UserParty.() -> Unit = {}) =
        UserParty(party, user, role).apply(change)

    private fun actAs(user: User, membership: UserParty?) {
        every { currentUserProvider.uuid } returns user.uuid
        every { partyRepository.lockByUuid(party.uuid) } returns party
        every { userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, user.uuid) } returns membership
    }

    private companion object {
        const val NOTICE = "준비물: 우산"
    }

    init {
        beforeEach { clearAllMocks() }

        given("공지 저장") {
            `when`("파티장이 저장하면") {
                then("덮어쓰고 저장한 값을 돌려준다") {
                    actAs(host, membership(host, PartyRole.HOST))
                    val result = sut.updatePartyNotice(party.uuid, UpdatePartyNoticeRequest("새 공지"))
                    result.content shouldBe "새 공지"
                    party.notice shouldBe "새 공지"
                }
            }
            listOf(null, "", "   \n").forEach { blank ->
                `when`("파티장이 빈 값(${blank?.let { "\"${it.replace("\n", "\\n")}\"" } ?: "null"})으로 저장하면") {
                    then("공지를 비운다") {
                        actAs(host, membership(host, PartyRole.HOST))
                        sut.updatePartyNotice(party.uuid, UpdatePartyNoticeRequest(blank)).content.shouldBeNull()
                        party.notice.shouldBeNull()
                    }
                }
            }
            `when`("파티장이 아닌 JOINED 파티원이 저장하면") {
                then("PartyUpdateAccessDeniedException, 공지 그대로") {
                    actAs(member, membership(member))
                    shouldThrow<PartyUpdateAccessDeniedException> {
                        sut.updatePartyNotice(party.uuid, UpdatePartyNoticeRequest("바꿈"))
                    }
                    party.notice shouldBe NOTICE
                }
            }
            `when`("파티원이 아닌 사람이 저장하면") {
                then("PartyUpdateAccessDeniedException, 공지 그대로") {
                    actAs(member, null)
                    shouldThrow<PartyUpdateAccessDeniedException> {
                        sut.updatePartyNotice(party.uuid, UpdatePartyNoticeRequest("바꿈"))
                    }
                    party.notice shouldBe NOTICE
                }
            }
            `when`("완료된 파티에 파티장이 저장하면") {
                then("PartyCompletedException(409), 공지 그대로") {
                    party.complete()
                    actAs(host, membership(host, PartyRole.HOST))
                    shouldThrow<PartyCompletedException> {
                        sut.updatePartyNotice(party.uuid, UpdatePartyNoticeRequest("바꿈"))
                    }
                    party.notice shouldBe NOTICE
                }
            }
            `when`("잠그기 전에 읽은 파티는 진행 중이지만 잠금으로 읽은 행이 완료면") {
                then("잠금 행으로 판정해 거절한다") {
                    val stale = NotificationCenterFixtures.party()
                    val locked = NotificationCenterFixtures.party().also {
                        it.complete()
                        it.notice = NOTICE
                    }
                    every { currentUserProvider.uuid } returns host.uuid
                    every { partyRepository.findByUuid(any()) } returns stale
                    every { partyRepository.lockByUuid(party.uuid) } returns locked
                    every {
                        userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, host.uuid)
                    } returns membership(host, PartyRole.HOST)

                    shouldThrow<PartyCompletedException> {
                        sut.updatePartyNotice(party.uuid, UpdatePartyNoticeRequest("바꿈"))
                    }
                    locked.notice shouldBe NOTICE
                    stale.notice.shouldBeNull()
                    verify(exactly = 1) { partyRepository.lockByUuid(party.uuid) }
                }
            }
            `when`("파티가 없으면") {
                then("PartyNotFoundException") {
                    val unknown = UUID.randomUUID()
                    every { partyRepository.lockByUuid(unknown) } returns null
                    shouldThrow<PartyNotFoundException> {
                        sut.updatePartyNotice(unknown, UpdatePartyNoticeRequest("바꿈"))
                    }
                }
            }
        }
    }
}
