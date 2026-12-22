package com.dogGetDrunk.meetjyou.notification.template

import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import org.springframework.stereotype.Component
import java.util.Locale

@Component
class PartyCreatedTemplate : NotificationTemplate {
    override fun makeTitle(locale: Locale, payload: NotificationPayload): String = "[새 동행 생성]"
    override fun makeBody(locale: Locale, payload: NotificationPayload): String {
        val partyName = payload.bodyArgs["partyName"] ?: "동행"
        return "$partyName 동행이 생성되었어요."
    }
}
