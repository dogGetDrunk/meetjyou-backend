package com.dogGetDrunk.meetjyou.notification.template

import com.dogGetDrunk.meetjyou.notification.NotificationType
import org.springframework.stereotype.Component

// One injected template per NotificationType so the exhaustive `when` below fails to compile
// when a type is added without its template.
@Suppress("LongParameterList")
@Component
class NotificationTemplateFactory(
    private val noticeTemplate: NoticeTemplate,
    private val chatMessageTemplate: ChatMessageTemplate,
    private val partyCreatedTemplate: PartyCreatedTemplate,
    private val partyJoinRequestTemplate: PartyJoinRequestTemplate,
    private val partyJoinAcceptedTemplate: PartyJoinAcceptedTemplate,
    private val partyJoinRejectedTemplate: PartyJoinRejectedTemplate,
    private val partyJoinAutoRejectedTemplate: PartyJoinAutoRejectedTemplate,
    private val partyMemberJoinedTemplate: PartyMemberJoinedTemplate,
    private val partyHostDelegatedTemplate: PartyHostDelegatedTemplate,
    private val partyDeletedTemplate: PartyDeletedTemplate,
    private val termsReconsentTemplate: TermsReconsentTemplate,
) {
    fun templateOf(type: NotificationType): NotificationTemplate = when (type) {
        NotificationType.NOTICE -> noticeTemplate
        NotificationType.CHAT_MESSAGE -> chatMessageTemplate
        NotificationType.PARTY_CREATED -> partyCreatedTemplate
        NotificationType.PARTY_JOIN_REQUEST -> partyJoinRequestTemplate
        NotificationType.PARTY_JOIN_ACCEPTED -> partyJoinAcceptedTemplate
        NotificationType.PARTY_JOIN_REJECTED -> partyJoinRejectedTemplate
        NotificationType.PARTY_JOIN_AUTO_REJECTED -> partyJoinAutoRejectedTemplate
        NotificationType.PARTY_MEMBER_JOINED -> partyMemberJoinedTemplate
        NotificationType.PARTY_HOST_DELEGATED -> partyHostDelegatedTemplate
        NotificationType.PARTY_DELETED -> partyDeletedTemplate
        NotificationType.TERMS_RECONSENT -> termsReconsentTemplate
    }
}
