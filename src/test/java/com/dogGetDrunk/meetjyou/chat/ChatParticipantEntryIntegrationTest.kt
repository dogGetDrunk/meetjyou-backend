package com.dogGetDrunk.meetjyou.chat

import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.support.ChatTestDataHelper
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.google.firebase.FirebaseApp
import com.oracle.bmc.auth.AuthenticationDetailsProvider
import com.oracle.bmc.objectstorage.ObjectStorageClient
import com.oracle.bmc.workrequests.WorkRequestClient
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.extensions.spring.SpringExtension
import io.kotest.matchers.shouldBe
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.test.mock.mockito.MockBean
import org.springframework.messaging.simp.SimpMessagingTemplate
import org.springframework.test.context.ActiveProfiles
import java.util.UUID

/**
 * The participant row entry point that party approval calls (and CONNECT reaches through the room
 * entry): it records the first entry once and refuses users who are not members of the party.
 */
@SpringBootTest
@ActiveProfiles("test")
@MockBean(
    FirebaseApp::class,
    AuthenticationDetailsProvider::class,
    ObjectStorageClient::class,
    WorkRequestClient::class,
    SimpMessagingTemplate::class,
)
class ChatParticipantEntryIntegrationTest : BehaviorSpec() {

    @Autowired private lateinit var chatParticipantService: ChatParticipantService
    @Autowired private lateinit var chatTestDataHelper: ChatTestDataHelper

    init {
        extensions(SpringExtension())

        afterEach { chatTestDataHelper.cleanup() }

        given("a joined member without a participant row") {
            `when`("AT-001-4 enterRoom runs twice") {
                then("the first call inserts the row and the second changes nothing") {
                    val data = chatTestDataHelper.createTestData()

                    chatParticipantService.enterRoom(data.roomUuid, data.userUuid)
                    chatTestDataHelper.hasParticipant(data.roomUuid, data.userUuid) shouldBe true
                    shouldNotThrowAny { chatParticipantService.enterRoom(data.roomUuid, data.userUuid) }
                }
            }
        }

        listOf(MemberStatus.LEFT, MemberStatus.BANNED).forEach { status ->
            given("a $status member without a participant row") {
                `when`("AT-001-5 enterRoom runs") {
                    then("it is refused and no row is written") {
                        val data = chatTestDataHelper.createTestData()
                        val removed = chatTestDataHelper.addMember(data.roomUuid, "removed-member", status)

                        shouldThrow<ChatRoomAccessDeniedException> {
                            chatParticipantService.enterRoom(data.roomUuid, removed)
                        }
                        chatTestDataHelper.hasParticipant(data.roomUuid, removed) shouldBe false
                    }
                }
            }
        }

        given("a room that does not exist") {
            `when`("AT-001-5 enterRoom runs") {
                then("it is refused with ChatRoomNotFoundException") {
                    val data = chatTestDataHelper.createTestData()

                    shouldThrow<ChatRoomNotFoundException> {
                        chatParticipantService.enterRoom(UUID.randomUUID(), data.userUuid)
                    }
                }
            }
        }
    }
}
