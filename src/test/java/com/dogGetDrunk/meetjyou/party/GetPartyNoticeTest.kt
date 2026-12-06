package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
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
import org.springframework.context.ApplicationEventPublisher
import java.util.UUID

/** AT-005: the party notice is read by JOINED members only (the host included), also of a completed party. */
class GetPartyNoticeTest : BehaviorSpec() {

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
        every { partyRepository.findByUuid(party.uuid) } returns party
        every { userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, user.uuid) } returns membership
    }

    private companion object {
        const val NOTICE = "준비물: 우산"
    }

    init {
        beforeEach { clearAllMocks() }

        given("공지 조회") {
            `when`("JOINED 파티원이면") {
                then("공지를 받는다") {
                    actAs(member, membership(member))
                    val result = sut.getPartyNotice(party.uuid)
                    result.partyUuid shouldBe party.uuid
                    result.content shouldBe NOTICE
                }
            }
            `when`("파티장이면") {
                then("공지를 받는다") {
                    actAs(host, membership(host, PartyRole.HOST))
                    sut.getPartyNotice(party.uuid).content shouldBe NOTICE
                }
            }
            `when`("완료된 파티의 파티원이면") {
                then("공지를 받는다") {
                    party.complete()
                    actAs(member, membership(member))
                    sut.getPartyNotice(party.uuid).content shouldBe NOTICE
                }
            }
            `when`("공지가 없으면") {
                then("content는 null") {
                    party.notice = null
                    actAs(member, membership(member))
                    sut.getPartyNotice(party.uuid).content.shouldBeNull()
                }
            }
            `when`("멤버십이 없으면") {
                then("PartyMemberAccessDeniedException") {
                    actAs(member, null)
                    shouldThrow<PartyMemberAccessDeniedException> { sut.getPartyNotice(party.uuid) }
                }
            }
            listOf<Pair<String, UserParty.() -> Unit>>(
                "LEFT" to { leave() },
                "BANNED" to { ban() },
            ).forEach { (status, change) ->
                `when`("멤버십이 $status 이면") {
                    then("PartyMemberAccessDeniedException") {
                        actAs(member, membership(member, change = change))
                        shouldThrow<PartyMemberAccessDeniedException> { sut.getPartyNotice(party.uuid) }
                    }
                }
            }
            `when`("파티가 없으면") {
                then("PartyNotFoundException") {
                    val unknown = UUID.randomUUID()
                    every { partyRepository.findByUuid(unknown) } returns null
                    shouldThrow<PartyNotFoundException> { sut.getPartyNotice(unknown) }
                }
            }
        }
    }
}
