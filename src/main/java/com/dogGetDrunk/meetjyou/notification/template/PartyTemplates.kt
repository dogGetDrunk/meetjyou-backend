package com.dogGetDrunk.meetjyou.notification.template

import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import org.springframework.stereotype.Component
import java.util.Locale

@Component
class PartyJoinRequestTemplate : NotificationTemplate {
    override fun makeTitle(locale: Locale, payload: NotificationPayload): String = "[동행 참여 요청]"
    override fun makeBody(locale: Locale, payload: NotificationPayload): String {
        val applicant = payload.bodyArgs["applicant"] ?: "누군가"
        return "${applicant}님이 동행에 참여를 신청하셨어요."
    }
}

@Component
class PartyJoinAcceptedTemplate : NotificationTemplate {
    override fun makeTitle(locale: Locale, payload: NotificationPayload): String = "[동행 참여 신청 승인]"
    override fun makeBody(locale: Locale, payload: NotificationPayload): String = "동행 참여가 수락되었어요."
}

@Component
class PartyJoinRejectedTemplate : NotificationTemplate {
    override fun makeTitle(locale: Locale, payload: NotificationPayload): String = "[동행 참여 신청 거절]"
    override fun makeBody(locale: Locale, payload: NotificationPayload): String = "동행 참여가 거절되었어요."
}

// Sent when a party completes with requests still pending; worded as "closed" rather than
// "rejected" because the host never decided on them.
@Component
class PartyJoinAutoRejectedTemplate : NotificationTemplate {
    override fun makeTitle(locale: Locale, payload: NotificationPayload): String = "[동행 참여 신청 마감]"
    override fun makeBody(locale: Locale, payload: NotificationPayload): String {
        val partyName = payload.bodyArgs["partyName"] ?: return "동행이 완료되어 신청이 마감되었어요."
        return "$partyName 동행이 완료되어 신청이 마감되었어요."
    }
}

@Component
class PartyMemberJoinedTemplate : NotificationTemplate {
    override fun makeTitle(locale: Locale, payload: NotificationPayload): String = "[새 동행 멤버]"
    override fun makeBody(locale: Locale, payload: NotificationPayload): String {
        val member = payload.bodyArgs["member"] ?: "누군가"
        return "${member}님이 동행에 참여하셨어요."
    }
}

// Sent only to the member who became host when the previous host left the party.
@Component
class PartyHostDelegatedTemplate : NotificationTemplate {
    override fun makeTitle(locale: Locale, payload: NotificationPayload): String = "[호스트 위임]"
    override fun makeBody(locale: Locale, payload: NotificationPayload): String {
        val partyName = payload.bodyArgs["partyName"] ?: return "동행의 호스트가 되었어요."
        return "'$partyName' 동행의 호스트가 되었어요."
    }
}

// Sent to each pending applicant when the companion was deleted: its lone host left, withdrew or deleted the post.
@Component
class PartyDeletedTemplate : NotificationTemplate {
    override fun makeTitle(locale: Locale, payload: NotificationPayload): String = "[동행 삭제]"
    override fun makeBody(locale: Locale, payload: NotificationPayload): String {
        val partyName = payload.bodyArgs["partyName"] ?: return "동행이 삭제되어 신청이 취소되었어요."
        return "'$partyName' 동행이 삭제되어 신청이 취소되었어요."
    }
}
