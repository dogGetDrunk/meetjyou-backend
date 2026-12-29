package com.dogGetDrunk.meetjyou.chat.connection

/**
 * Keys of the per-connection attributes: [ChatConnectHandler] sets who and which room,
 * [ChatSessionLimits] what it counts.
 */
object ChatSessionAttributes {
    const val ROOM_UUID = "roomUuid"
    const val USER_UUID = "userUuid"
    const val SEND_BUCKET = "sendBucket"
    const val SUBSCRIPTION_IDS = "subscriptionIds"
}
