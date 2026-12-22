package com.dogGetDrunk.meetjyou.chat.connection

import com.dogGetDrunk.meetjyou.chat.ChatReadService
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomAccess
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion
import com.dogGetDrunk.meetjyou.common.exception.business.chat.ChatRoomAccessDeniedException
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.every
import io.mockk.just
import io.mockk.mockk
import io.mockk.runs
import io.mockk.verify
import java.sql.SQLException
import java.util.UUID
import org.hibernate.exception.ConstraintViolationException
import org.springframework.dao.DataIntegrityViolationException

class ChatRoomEntryTest : BehaviorSpec() {

    private val chatSessionTracker = mockk<ChatSessionTracker>(relaxed = true)
    private val chatParticipantService = mockk<ChatParticipantService>()
    private val chatReadService = mockk<ChatReadService>(relaxed = true)
    private val sut = ChatRoomEntry(chatSessionTracker, chatParticipantService, chatReadService)

    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private val roomUuid = UUID.randomUUID()
    private val userUuid = UUID.randomUUID()
    private val companion = ChatRoomCompanion(partyUuid = UUID.randomUUID(), postUuid = UUID.randomUUID())
    private val access = ChatRoomAccess(roomUuid, ROOM_ID, companion, MEMBERSHIP_ID, userUuid, USER_ID)

    private fun violation(constraintName: String) = DataIntegrityViolationException(
        "could not execute statement",
        ConstraintViolationException("Duplicate entry", SQLException("Duplicate entry"), constraintName),
    )

    init {
        given("같은 유저의 동시 connect로 참여자 insert 경합에서 졌을 때") {
            `when`("chat_participant 유니크 제약 위반이면") {
                then("AT-001-1 이미 입장한 것으로 보고 접속 등록을 유지한 채 읽음 처리를 진행한다") {
                    every { chatParticipantService.enterRoom(access) } throws
                        violation("chat_participant.uk_chat_participant_user_room")

                    shouldNotThrowAny { sut.enter(access, SESSION_ID) }

                    verify { chatSessionTracker.connectUser(roomUuid, userUuid, SESSION_ID) }
                    verify(exactly = 0) { chatSessionTracker.disconnectUser(any(), any(), any()) }
                    verify { chatReadService.markLatestMessageAsReadOnEntry(access) }
                }
            }

            `when`("다른 제약 위반이면") {
                then("AT-001-1 접속 등록을 되돌리고 예외를 전파한다") {
                    every { chatParticipantService.enterRoom(access) } throws
                        violation("chat_participant.other")

                    shouldThrow<DataIntegrityViolationException> { sut.enter(access, SESSION_ID) }

                    verify { chatSessionTracker.disconnectUser(roomUuid, userUuid, SESSION_ID) }
                    verify(exactly = 0) { chatReadService.markLatestMessageAsReadOnEntry(any()) }
                }
            }
        }

        given("참여 기록은 됐지만 읽음 처리가 실패할 때") {
            `when`("markLatestMessageAsReadOnEntry가 던지면") {
                then("AT-001-1 접속 등록을 되돌리고 같은 예외를 전파한다") {
                    every { chatParticipantService.enterRoom(access) } just runs
                    every { chatReadService.markLatestMessageAsReadOnEntry(access) } throws
                        ChatRoomAccessDeniedException(userUuid.toString())

                    shouldThrow<ChatRoomAccessDeniedException> { sut.enter(access, SESSION_ID) }

                    verify { chatSessionTracker.connectUser(roomUuid, userUuid, SESSION_ID) }
                    verify { chatSessionTracker.disconnectUser(roomUuid, userUuid, SESSION_ID) }
                }
            }
        }
    }

    companion object {
        private const val SESSION_ID = "session-1"
        private const val ROOM_ID = 10L
        private const val MEMBERSHIP_ID = 20L
        private const val USER_ID = 30L
    }
}
