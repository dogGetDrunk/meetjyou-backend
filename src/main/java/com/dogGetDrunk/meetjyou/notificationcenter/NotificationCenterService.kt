package com.dogGetDrunk.meetjyou.notificationcenter

import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.notificationcenter.dto.ApplicationStatus
import com.dogGetDrunk.meetjyou.notificationcenter.dto.NoticeItem
import com.dogGetDrunk.meetjyou.notificationcenter.dto.NoticesSectionResponse
import com.dogGetDrunk.meetjyou.notificationcenter.dto.ReceivedApplicationItem
import com.dogGetDrunk.meetjyou.notificationcenter.dto.ReceivedApplicationsSectionResponse
import com.dogGetDrunk.meetjyou.notificationcenter.dto.SentApplicationItem
import com.dogGetDrunk.meetjyou.notificationcenter.dto.SentApplicationsSectionResponse
import com.dogGetDrunk.meetjyou.notice.NoticeRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationSort
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import org.slf4j.LoggerFactory
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant

@Service
class NotificationCenterService(
    private val noticeRepository: NoticeRepository,
    private val applicationInboxRepository: ApplicationInboxRepository,
    private val postRepository: PostRepository,
    private val currentUserProvider: CurrentUserProvider,
) {
    private val log = LoggerFactory.getLogger(NotificationCenterService::class.java)

    @Transactional(readOnly = true)
    fun getNotices(pageable: Pageable): NoticesSectionResponse {
        val user = currentUserProvider.user
        val lastViewed = user.lastNoticesViewedAt
        val unreadCount = if (lastViewed == null) {
            noticeRepository.count().toInt()
        } else {
            noticeRepository.countByCreatedAtAfter(lastViewed).toInt()
        }
        val page = noticeRepository.findAllByOrderByCreatedAtDesc(pageable)
        val items = page.content
            .map { NoticeItem(uuid = it.uuid, title = it.title, body = it.body, createdAt = it.createdAt) }
        return NoticesSectionResponse(unreadCount = unreadCount, totalCount = page.totalElements, notices = items)
    }

    @Transactional
    fun markNoticesRead() {
        val user = currentUserProvider.user
        user.lastNoticesViewedAt = Instant.now()
        log.info("Notices marked as read for user={}", user.uuid)
    }

    @Transactional(readOnly = true)
    fun getReceivedApplications(pageable: Pageable): ReceivedApplicationsSectionResponse {
        val userUuid = currentUserProvider.uuid
        val unreadCount = applicationInboxRepository.countUnreadPendingForHost(userUuid)
        val page = applicationInboxRepository.findAllPendingForHost(userUuid, ApplicationSort.translate(pageable))
        val partyUuids = page.content.map { it.party.uuid }
        val postByPartyUuid = postRepository.findAllByParty_UuidIn(partyUuids).associateBy { it.party.uuid }
        val items = page.content.map { application ->
            val applicant = UserDisplay.of(application.applicant)
            ReceivedApplicationItem(
                userUuid = application.applicant.uuid,
                nickname = applicant.nickname,
                hasProfileImage = applicant.hasProfileImage,
                isWithdrawn = applicant.isWithdrawn,
                partyUuid = application.party.uuid,
                partyName = application.party.name,
                postUuid = postByPartyUuid[application.party.uuid]?.uuid,
                applicationNote = application.note,
                appliedAt = application.appliedAt,
                read = application.hostRead,
            )
        }
        return ReceivedApplicationsSectionResponse(unreadCount = unreadCount.toInt(), totalCount = page.totalElements, applications = items)
    }

    @Transactional
    fun markReceivedApplicationsRead() {
        val userUuid = currentUserProvider.uuid
        val pending = applicationInboxRepository.findAllPendingForHost(userUuid)
        pending.filter { !it.hostRead }.forEach { it.markHostRead() }
        log.info("Received applications marked as read for host={}", userUuid)
    }

    @Transactional(readOnly = true)
    fun getSentApplications(pageable: Pageable): SentApplicationsSectionResponse {
        val userUuid = currentUserProvider.uuid
        val pendingCount = applicationInboxRepository.countPendingSent(userUuid)
        val changedCount = applicationInboxRepository.countChangedUnreadSent(userUuid)
        val page = applicationInboxRepository.findAllSentByApplicantUuid(userUuid, ApplicationSort.translate(pageable))
        val partyUuids = page.content.map { it.party.uuid }
        val postByPartyUuid = postRepository.findAllByParty_UuidIn(partyUuids).associateBy { it.party.uuid }
        val items = page.content.map { application ->
            SentApplicationItem(
                partyUuid = application.party.uuid,
                partyName = application.party.name,
                postUuid = postByPartyUuid[application.party.uuid]?.uuid,
                status = ApplicationStatus.valueOf(application.status.name),
                applicationNote = application.note,
                appliedAt = application.appliedAt,
                statusChangedAt = application.statusChangedAt,
                // A decision the applicant has not seen yet; a pending application has nothing new.
                read = application.isPending() || application.applicantRead,
            )
        }
        return SentApplicationsSectionResponse(
            pendingCount = pendingCount.toInt(),
            changedCount = changedCount.toInt(),
            totalCount = page.totalElements,
            applications = items,
        )
    }

    @Transactional
    fun markSentApplicationsRead() {
        val userUuid = currentUserProvider.uuid
        val applications = applicationInboxRepository.findAllSentByApplicantUuid(userUuid)
        applications.filter { !it.applicantRead }.forEach { it.markApplicantRead() }
        log.info("Sent applications marked as read for user={}", userUuid)
    }
}
