package com.dogGetDrunk.meetjyou.chat.room

import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import java.util.UUID

/** Result of [ChatRoomRepository.findAccess]; the membership columns are null for a non-member. */
interface ChatRoomAccessRow {
    val roomId: Long
    val partyUuid: UUID
    val userId: Long?
    val membershipId: Long?
    val memberStatus: MemberStatus?
}
