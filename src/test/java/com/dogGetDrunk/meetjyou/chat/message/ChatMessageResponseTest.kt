package com.dogGetDrunk.meetjyou.chat.message

import com.dogGetDrunk.meetjyou.chat.dto.ChatRoomSummaryResponse
import com.dogGetDrunk.meetjyou.chat.dto.GetChatMessagesResponse
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.post.PostStatus
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.SerializationFeature
import io.kotest.assertions.assertSoftly
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder
import java.time.Instant
import java.util.UUID

// AT-003 (unit): chat sender follows the shared display rule, masked from the withdrawal request on.
class ChatMessageResponseTest : BehaviorSpec({

    fun messageFrom(sender: User): ChatMessage =
        ChatMessage(room = ChatRoom(post = NotificationCenterFixtures.party()), sender = sender, body = "hi")

    given("채팅 메시지 응답을 만들 때") {
        `when`("발신자가 정상(NORMAL) 회원이면") {
            then("원래 닉네임과 isWithdrawn=false를 담는다") {
                val response = ChatMessageResponse.of(messageFrom(UserFixtures.user(nickname = NICKNAME)), 0)

                response.senderNickname shouldBe NICKNAME
                response.isWithdrawn shouldBe false
            }
        }

        `when`("발신자가 탈퇴 유예 기간 중(DELETED)이면") {
            then("탈퇴 신청부터 탈퇴 문구로 가리고 isWithdrawn=true를 담는다") {
                val sender = UserFixtures.user(nickname = NICKNAME).apply { withdraw(Instant.now()) }

                val response = ChatMessageResponse.of(messageFrom(sender), 0)

                response.senderUuid shouldBe sender.uuid.toString()
                response.senderNickname shouldBe UserDisplay.WITHDRAWN_NICKNAME
                response.isWithdrawn shouldBe true
            }
        }

        `when`("발신자가 완전 탈퇴(PURGED)했으면") {
            then("탈퇴 문구로 가리고 isWithdrawn=true를 담는다") {
                val sender = UserFixtures.user(nickname = NICKNAME).apply {
                    withdraw(Instant.now())
                    anonymize()
                }

                val response = ChatMessageResponse.of(messageFrom(sender), 0)

                response.senderUuid shouldBe sender.uuid.toString()
                response.senderNickname shouldBe UserDisplay.WITHDRAWN_NICKNAME
                response.isWithdrawn shouldBe true
            }
        }
    }

    given("채팅 메시지 응답을 JSON으로 바꿀 때") {
        fun responseAt(createdAt: String): ChatMessageResponse =
            ChatMessageResponse.of(messageFrom(UserFixtures.user(nickname = NICKNAME)), 0)
                .copy(createdAt = Instant.parse(createdAt))

        then("createdAt은 소수 초가 0이어도, 3자리를 넘어도 항상 3자리다") {
            assertSoftly {
                CREATED_AT_JSON.forEach { (createdAt, expected) ->
                    mapper.valueToTree<JsonNode>(responseAt(createdAt)).path("createdAt").asText() shouldBe expected
                }
            }
        }

        then("다른 필드와 공지 수정 시각, 채팅방 목록의 마지막 메시지 시각은 원래 표기 그대로다") {
            val wholeSecond = Instant.parse(WHOLE_SECOND)
            val response = responseAt(WHOLE_SECOND)
            val page = mapper.valueToTree<JsonNode>(GetChatMessagesResponse(listOf(response), null, wholeSecond))
            val room = mapper.valueToTree<JsonNode>(roomSummary(wholeSecond))

            val message = page.path("messages").single()
            message.fieldNames().asSequence().toList() shouldContainExactlyInAnyOrder MESSAGE_FIELDS
            message.path("messageId").asLong() shouldBe response.messageId
            message.path("uuid").asText() shouldBe response.uuid
            message.path("body").asText() shouldBe response.body
            page.path("noticeUpdatedAt").asText() shouldBe WHOLE_SECOND
            room.path("lastMessageAt").asText() shouldBe WHOLE_SECOND
        }
    }
}) {
    companion object {
        private const val NICKNAME = "sender1"
        private const val WHOLE_SECOND = "2026-12-31T01:02:03Z"
        private val CREATED_AT_JSON = mapOf(
            WHOLE_SECOND to "2026-12-31T01:02:03.000Z",
            "2026-12-31T01:02:03.120Z" to "2026-12-31T01:02:03.120Z",
            "2026-12-31T01:02:03.789123Z" to "2026-12-31T01:02:03.789Z",
            "2026-12-31T01:02:03.999999Z" to "2026-12-31T01:02:03.999Z",
        )
        private val MESSAGE_FIELDS = listOf(
            "messageId", "uuid", "roomUuid", "senderUuid", "senderNickname", "isWithdrawn", "body", "createdAt",
            "unreadCount",
        )

        // Built the way Spring Boot builds the mapper that HTTP and the chat broker share.
        private val mapper: ObjectMapper = Jackson2ObjectMapperBuilder.json()
            .featuresToDisable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS)
            .build()

        private fun roomSummary(lastMessageAt: Instant) = ChatRoomSummaryResponse(
            roomUuid = UUID.randomUUID(),
            partyUuid = UUID.randomUUID(),
            postUuid = null,
            partyName = "party",
            title = "title",
            status = PostStatus.entries.first(),
            itinStart = lastMessageAt,
            itinFinish = lastMessageAt,
            lastMessage = "hi",
            lastMessageAt = lastMessageAt,
            unreadCount = 0,
        )
    }
}
