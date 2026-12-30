package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomCompanion
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PostNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.HostBanNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.InactiveMemberBanException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyFullException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinAlreadyMemberException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinBannedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinCancelNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinCancelledCooldownException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinReapplyExhaustedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRejectedCooldownException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyRecruitmentClosedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.SelfBanNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanReadAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationSort
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.application.PostApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.ReapplicationBlock
import com.dogGetDrunk.meetjyou.companion.application.ReapplicationRule
import com.dogGetDrunk.meetjyou.companion.application.acceptedApplicationTimes
import com.dogGetDrunk.meetjyou.companion.dto.CompanionJoinRequestsResponse
import com.dogGetDrunk.meetjyou.companion.dto.CompanionMemberResponse
import com.dogGetDrunk.meetjyou.companion.dto.GetMyPartyResponse
import com.dogGetDrunk.meetjyou.companion.dto.GetPartyResponse
import com.dogGetDrunk.meetjyou.companion.dto.GetPendingJoinRequestsResponse
import com.dogGetDrunk.meetjyou.companion.dto.JoinCompanionResponse
import com.dogGetDrunk.meetjyou.companion.dto.JoinPartyResponse
import com.dogGetDrunk.meetjyou.companion.dto.JoinRequestStatus
import com.dogGetDrunk.meetjyou.companion.dto.MyApplicationResponse
import com.dogGetDrunk.meetjyou.companion.dto.PartyMemberResponse
import com.dogGetDrunk.meetjyou.companion.dto.PendingJoinRequest
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyNameRequest
import com.dogGetDrunk.meetjyou.companion.dto.UpdatePartyResponse
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.companion.plan.canViewPlan
import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.PostStatus
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Propagation
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.util.UUID

// One more collaborator than the frozen baseline signature: join applications moved out of
// the membership table into their own, and this service still owns the join flow.
@Suppress("LongParameterList")
@Service
class CompanionService(
    private val postRepository: PostRepository,
    private val companionPlanReader: CompanionPlanReader,
    private val chatRoomRepository: ChatRoomRepository,
    private val chatParticipantService: ChatParticipantService,
    private val chatRoomEventBroadcaster: ChatRoomEventBroadcaster,
    private val companionMemberRepository: CompanionMemberRepository,
    private val companionApplicationRepository: CompanionApplicationRepository,
    private val applicationInboxRepository: ApplicationInboxRepository,
    private val userRepository: UserRepository,
    private val publisher: ApplicationEventPublisher,
    private val currentUserProvider: CurrentUserProvider,
    private val regionCatalog: RegionCatalog,
) {
    private val log = LoggerFactory.getLogger(CompanionService::class.java)

    @Transactional(readOnly = true)
    fun getPartyByUuid(uuid: UUID): GetPartyResponse {
        val post = postRepository.findByLegacyPartyUuid(uuid) ?: throw PartyNotFoundException(uuid)
        val planUuid = companionPlanReader.find(uuid)?.uuid
        return GetPartyResponse.of(post, regionCatalog.response(post.regionCode), planUuid)
    }

    /**
     * The party's own plan as the party screen shows it, cut to the party's current days for everyone (the
     * host and the member who linked it included). A completed party shows the same plan: writes to it stop
     * at completion, so no frozen copy is needed.
     */
    @Transactional(readOnly = true)
    fun getPartyPlan(partyUuid: UUID): GetPlanResponse {
        val post = requireParty(partyUuid)
        val companionPlan = companionPlanReader.find(partyUuid)
            ?: throw PlanNotFoundException(partyUuid, "Party $partyUuid has no plan")
        val viewerUuid = currentUserProvider.uuid
        if (!companionMemberRepository.canViewPlan(post, viewerUuid)) {
            throw PlanReadAccessDeniedException(companionPlan.uuid, viewerUuid)
        }
        return PlanPartyWindow.cut(companionPlanReader.response(post, companionPlan), post.itinStart, post.itinFinish)
    }

    @Transactional(readOnly = true)
    fun getAllParties(pageable: Pageable): Page<GetPartyResponse> {
        return toResponses(postRepository.findAll(LegacyPartySort.ofPartyList(pageable)))
    }

    // Admin: the party a party plan belongs to (none for a personal plan's uuid).
    @Transactional(readOnly = true)
    fun getPartiesByPlanUuid(planUuid: UUID, pageable: Pageable): Page<GetPartyResponse> {
        return toResponses(postRepository.findAllByCompanionPlanUuid(planUuid, LegacyPartySort.ofPartyList(pageable)))
    }

    @Transactional(readOnly = true)
    fun getPartiesByUserUuid(userUuid: UUID, pageable: Pageable): Page<GetPartyResponse> {
        val memberships =
            companionMemberRepository.findAllWithPostByUserUuid(userUuid, LegacyPartySort.ofPartyChildList(pageable))
        return toResponses(memberships.map { it.post })
    }

    private fun toResponses(parties: Page<Post>): Page<GetPartyResponse> {
        val planUuids = companionPlanReader.planUuidsByPostId(parties.content)
        return parties.map { GetPartyResponse.of(it, regionCatalog.response(it.regionCode), planUuids[it.id]) }
    }

    @Transactional(readOnly = true)
    fun getMyParties(pageable: Pageable): Page<GetMyPartyResponse> {
        val userUuid = currentUserProvider.uuid
        val membershipPage = companionMemberRepository.findAllWithPostByUserUuidAndMemberStatus(
            userUuid, MemberStatus.JOINED, LegacyPartySort.ofPartyChildList(pageable),
        )
        val partyUuids = membershipPage.content.map { it.post.legacyPartyUuid }
        val roomByPartyUuid = chatRoomRepository.findAllWithPostByPartyUuidIn(partyUuids)
            .associateBy { it.post.legacyPartyUuid }
        val appliedAt = companionApplicationRepository.acceptedApplicationTimes(membershipPage.content)
        val planUuids = companionPlanReader.planUuidsByPostId(membershipPage.content.map { it.post })
        return membershipPage.map { companionMember ->
            val chatRoom = roomByPartyUuid[companionMember.post.legacyPartyUuid]
                ?: throw ChatRoomNotFoundException(companionMember.post.legacyPartyUuid.toString())
            val region = regionCatalog.response(companionMember.post.regionCode)
            val applied = appliedAt[companionMember.post.id to companionMember.user.id] ?: companionMember.joinedAt
            GetMyPartyResponse.of(companionMember, region, chatRoom, applied, planUuids[companionMember.post.id])
        }
    }

    @Transactional
    fun requestJoinParty(partyUuid: UUID, applicationNote: String?): JoinPartyResponse {
        submitJoinRequest(partyUuid, applicationNote)
        return JoinPartyResponse(partyUuid = partyUuid, status = "PENDING")
    }

    /** [requestJoinParty] for the post routes. */
    @Transactional
    fun requestJoinCompanion(partyUuid: UUID, applicationNote: String?): JoinCompanionResponse =
        JoinCompanionResponse.of(submitJoinRequest(partyUuid, applicationNote))

    private fun submitJoinRequest(partyUuid: UUID, applicationNote: String?): Post {
        val userUuid = currentUserProvider.uuid
        log.info("Party join requested. partyUuid={}, userUuid={}", partyUuid, userUuid)

        // Locked, and the transaction's first read: the recruiting/capacity checks see a completion that
        // committed while we waited, and the REPEATABLE READ snapshot of the plain application read
        // below starts after the lock, so a same-pair request that won the lock is seen (one PENDING).
        val post = postRepository.lockByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        // Before the recruitment check: completing a party also closes recruitment, and a completed
        // party answers every write with the same code so the client can branch on one value.
        post.requireNotCompleted()
        validateJoinable(post)
        validateNotMember(partyUuid, userUuid)

        val application = resolveApplication(post, userUuid, applicationNote)
        notifyHostOfJoinRequest(post, partyUuid, userUuid, application)

        log.info("Party join request submitted. partyUuid={}, userUuid={}", partyUuid, userUuid)
        return post
    }

    private fun validateJoinable(post: Post) {
        if (post.status != PostStatus.RECRUITING) {
            throw PartyRecruitmentClosedException(post.legacyPartyUuid)
        }
        if (post.joined >= post.capacity) {
            throw PartyFullException(post.legacyPartyUuid)
        }
    }

    private fun validateNotMember(partyUuid: UUID, userUuid: UUID) {
        val status =
            companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)?.memberStatus ?: return
        throw when (status) {
            MemberStatus.JOINED -> PartyJoinAlreadyMemberException(partyUuid, userUuid)
            MemberStatus.BANNED -> PartyJoinBannedException(partyUuid, userUuid)
            MemberStatus.LEFT -> PartyJoinNotAllowedException(partyUuid, userUuid)
        }
    }

    // A plain read, never FOR UPDATE: a locking read that matches no row gap-locks the applicant index
    // and would deadlock two first applications to different parties on their inserts.
    private fun resolveApplication(post: Post, userUuid: UUID, applicationNote: String?): CompanionApplication {
        val history =
            companionApplicationRepository.findAllByPostLegacyPartyUuidAndApplicantUuid(post.legacyPartyUuid, userUuid)
        // A lost response can make the client resubmit a request that already landed as PENDING; treat
        // it as the same application, so the notification dedupKey (its id) suppresses the repeat.
        history.firstOrNull { it.isPending() }?.let { return it }
        validateReapplication(history, post.legacyPartyUuid, userUuid)
        // A new row, never a rewrite: an earlier application keeps its note, result and times.
        val user = userRepository.findByUuid(userUuid) ?: throw UserNotFoundException(userUuid)
        return companionApplicationRepository.save(CompanionApplication.submit(post, user, applicationNote))
    }

    private fun validateReapplication(history: List<CompanionApplication>, partyUuid: UUID, userUuid: UUID) {
        val block = ReapplicationRule.blockOf(history, Instant.now()) ?: return
        throw when (block) {
            ReapplicationBlock.EXHAUSTED -> PartyJoinReapplyExhaustedException(partyUuid, userUuid)
            ReapplicationBlock.REJECTED_COOLDOWN -> PartyJoinRejectedCooldownException(partyUuid, userUuid)
            ReapplicationBlock.CANCELLED_COOLDOWN -> PartyJoinCancelledCooldownException(partyUuid, userUuid)
        }
    }

    private fun notifyHostOfJoinRequest(post: Post, partyUuid: UUID, userUuid: UUID, application: CompanionApplication) {
        companionMemberRepository.findByPostLegacyPartyUuidAndRole(partyUuid, CompanionRole.HOST)?.let { host ->
            val applicant = userRepository.findByUuid(userUuid) ?: throw UserNotFoundException(userUuid)
            // The application's time, not a fresh clock read: a resubmitted request keeps its original time.
            val appliedAt = application.appliedAt.toString()
            publisher.publishEvent(
                NotificationEvent(
                    userUuid = host.user.uuid,
                    payload = NotificationPayload(
                        type = NotificationType.PARTY_JOIN_REQUEST,
                        bodyArgs = mapOf("applicant" to applicant.nickname),
                        data = CompanionPushData.of(post, NotificationType.PARTY_JOIN_REQUEST) + mapOf(
                            "applicantUuid" to userUuid.toString(),
                            "applicantNickname" to applicant.nickname,
                            "appliedAt" to appliedAt,
                            // Old key kept for the app's transition; same value as appliedAt.
                            "requestedAt" to appliedAt,
                        ),
                        // Per application: a resubmission is the same row (same key, no repeat push),
                        // a re-application after a cancel or a rejection is a new row (new push).
                        dedupKey = "join_request:${partyUuid}:${userUuid}:${application.id}",
                    ),
                )
            )
        }
    }

    @Transactional
    fun cancelJoinRequest(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        log.info("Party join cancellation requested. partyUuid={}, userUuid={}", partyUuid, userUuid)
        lockNotCompletedPartyForCancel(partyUuid, userUuid)
        // Locked read: a concurrent approve must either finish first (we then see ACCEPTED) or wait
        // for this cancel (it then sees CANCELLED), never approve a request we are cancelling.
        val application = lockLatestApplication(partyUuid, userUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, userUuid)
        if (!application.isPending()) {
            throw PartyJoinCancelNotAllowedException(partyUuid, userUuid)
        }
        // Kept, not deleted: the re-application rule needs to know when it was cancelled.
        application.cancel()
        log.info("Party join cancelled. partyUuid={}, userUuid={}", partyUuid, userUuid)
    }

    // Post lock first, in approve's order (post → application): a completion that committed while
    // we waited is seen here, before its auto-rejection would surface as "cannot cancel". A missing
    // party took its applications with it, so it still answers "no request".
    private fun lockNotCompletedPartyForCancel(partyUuid: UUID, userUuid: UUID) {
        val post = postRepository.lockByLegacyPartyUuid(partyUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, userUuid)
        post.requireNotCompleted()
    }

    @Transactional
    fun approveJoinRequest(partyUuid: UUID, applicantUuid: UUID) {
        val hostUuid = currentUserProvider.uuid
        log.info("Join request approval requested. partyUuid={}, hostUuid={}, applicantUuid={}", partyUuid, hostUuid, applicantUuid)

        requireActiveHostMembership(partyUuid, hostUuid)
        val post = postRepository.lockByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)

        // Read under the lock: a double-clicked approve, or a racing reject/cancel, has committed by
        // now and must be seen, not this transaction's stale snapshot (#222). Status is checked
        // before capacity so a retry of an already-approved request succeeds instead of failing a
        // capacity check that only holds because this applicant is already counted in post.joined.
        val latest = lockLatestApplication(partyUuid, applicantUuid)
        if (isApprovalRetry(latest, partyUuid, applicantUuid)) {
            log.info("Join request already approved; treating retry as success. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
            return
        }
        // After the retry check (an already-reached state stays a success) and before every other
        // failure, so a completed party answers with one code.
        post.requireNotCompleted()
        val request = requirePendingApplication(latest, partyUuid, applicantUuid)
        if (post.joined >= post.capacity) {
            throw PartyFullException(partyUuid)
        }

        val now = Instant.now()
        request.accept(now)
        companionMemberRepository.save(CompanionMember.acceptedMember(post, request.applicant, now))
        post.joined++
        enterChatRoom(post, applicantUuid)
        notifyApplicantApproved(post, partyUuid, applicantUuid)
        notifyExistingMembersOfNewMember(post, applicantUuid)

        log.info("Join request approved. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
    }

    // An accepted application is a retry only while its member is still in.
    private fun isApprovalRetry(request: CompanionApplication?, partyUuid: UUID, applicantUuid: UUID): Boolean =
        request?.status == ApplicationStatus.ACCEPTED &&
            companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, applicantUuid)
                ?.isActiveMember() == true

    // Only a PENDING application can be approved: a rejected one, or an accepted one whose member left or
    // was banned, answers as before the split (their row was no longer a request → not found).
    private fun requirePendingApplication(
        request: CompanionApplication?,
        partyUuid: UUID,
        applicantUuid: UUID,
    ): CompanionApplication =
        request?.takeIf { it.isPending() } ?: throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)

    // The latest application of the pair, locked by primary key: a record lock only, so it never blocks
    // another applicant's insert. Null when there is none, or a concurrent cancel (or withdrawal) took it
    // between the plain read and the lock: a cancelled application is never decided or cancelled again.
    private fun lockLatestApplication(partyUuid: UUID, applicantUuid: UUID): CompanionApplication? {
        val latest = companionApplicationRepository.findLatestNotCancelled(partyUuid, applicantUuid) ?: return null
        return companionApplicationRepository.lockById(latest.id)?.takeIf { it.status != ApplicationStatus.CANCELLED }
    }

    private fun enterChatRoom(post: Post, applicantUuid: UUID) {
        val chatRoom = chatRoomRepository.findByPostLegacyPartyUuid(post.legacyPartyUuid) ?: return
        chatParticipantService.enterRoom(chatRoom.uuid, applicantUuid)
        chatRoomEventBroadcaster.broadcastMemberJoined(
            roomUuid = chatRoom.uuid,
            companion = ChatRoomCompanion.of(post),
            targetUserUuid = applicantUuid,
        )
    }

    private fun notifyApplicantApproved(post: Post, partyUuid: UUID, applicantUuid: UUID) {
        publisher.publishEvent(
            NotificationEvent(
                userUuid = applicantUuid,
                payload = NotificationPayload(
                    type = NotificationType.PARTY_JOIN_ACCEPTED,
                    bodyArgs = mapOf("partyName" to post.title),
                    data = CompanionPushData.of(post, NotificationType.PARTY_JOIN_ACCEPTED),
                    dedupKey = "join_accepted:${partyUuid}:${applicantUuid}",
                ),
            )
        )
    }

    private fun notifyExistingMembersOfNewMember(post: Post, applicantUuid: UUID) {
        val applicant = userRepository.findByUuid(applicantUuid) ?: throw UserNotFoundException(applicantUuid)
        companionMemberRepository.findAllWithUserByPartyUuidAndMemberStatus(post.legacyPartyUuid, MemberStatus.JOINED)
            .filter { it.user.uuid != applicantUuid }
            .forEach { membership ->
                publisher.publishEvent(
                    NotificationEvent(
                        userUuid = membership.user.uuid,
                        payload = NotificationPayload(
                            type = NotificationType.PARTY_MEMBER_JOINED,
                            bodyArgs = mapOf("member" to applicant.nickname),
                            data = CompanionPushData.of(post, NotificationType.PARTY_MEMBER_JOINED),
                        ),
                    )
                )
            }
    }

    @Transactional
    fun rejectJoinRequest(partyUuid: UUID, applicantUuid: UUID) {
        val hostUuid = currentUserProvider.uuid
        log.info("Join request rejection requested. partyUuid={}, hostUuid={}, applicantUuid={}", partyUuid, hostUuid, applicantUuid)

        requireActiveHostMembership(partyUuid, hostUuid)

        // Locked read so a racing approve is either seen as ACCEPTED or waits and then sees REJECTED.
        // The post is not locked first, but the status UPDATE takes a shared lock on its row (the foreign
        // key shares the (post_id, status) index). Overlapping approve or cancel can deadlock: one side
        // is rolled back and answers 409 CONCURRENT_REQUEST_CONFLICT.
        val request = lockLatestApplication(partyUuid, applicantUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)

        when (request.status) {
            ApplicationStatus.REJECTED -> {
                log.info("Join request already rejected; treating retry as success. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
                return
            }
            ApplicationStatus.PENDING -> Unit
            ApplicationStatus.ACCEPTED, ApplicationStatus.CANCELLED ->
                throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)
        }

        request.reject()
        notifyApplicantRejected(request.post, applicantUuid, request, NotificationType.PARTY_JOIN_REJECTED)

        log.info("Join request rejected. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
    }

    private fun notifyApplicantRejected(post: Post, applicantUuid: UUID, application: CompanionApplication, type: NotificationType) {
        publisher.publishEvent(
            NotificationEvent(
                userUuid = applicantUuid,
                payload = NotificationPayload(
                    type = type,
                    bodyArgs = mapOf("partyName" to post.title),
                    data = CompanionPushData.of(post, type),
                    dedupKey = rejectionDedupKey(post.legacyPartyUuid, applicantUuid, application),
                ),
            )
        )
    }

    /**
     * Rejects every PENDING application of [post] and tells each applicant with a [type] notification.
     * The caller must already hold the post row lock (post → application, the order approve uses)
     * and must not have loaded this party's pending applications earlier in the transaction.
     */
    private fun rejectPendingRequests(post: Post, type: NotificationType): List<CompanionApplication> {
        val pending =
            companionApplicationRepository.lockAllByPartyUuidAndStatus(post.legacyPartyUuid, ApplicationStatus.PENDING)
        if (pending.isEmpty()) {
            return pending
        }
        // One batch load instead of initializing each lazy user proxy for its uuid.
        val applicantUuids = userRepository.findAllById(pending.map { it.applicant.id }).associate { it.id to it.uuid }
        pending.forEach { application ->
            application.reject()
            val applicantUuid = applicantUuids[application.applicant.id]
                ?: throw UserNotFoundException(application.applicant.id.toString())
            notifyApplicantRejected(post, applicantUuid, application, type)
        }
        log.info("Pending join requests rejected. partyUuid={}, count={}", post.legacyPartyUuid, pending.size)
        return pending
    }

    @Transactional(readOnly = true)
    fun getPendingJoinRequests(partyUuid: UUID): GetPendingJoinRequestsResponse {
        val pending = loadPendingAsHost(partyUuid)
        val postUuid = postRepository.findByLegacyPartyUuid(partyUuid)?.publicUuid

        return GetPendingJoinRequestsResponse(
            partyUuid = partyUuid,
            postUuid = postUuid,
            requests = pending.map { application ->
                val applicant = UserDisplay.of(application.applicant)
                PendingJoinRequest(
                    userUuid = application.applicant.uuid,
                    nickname = applicant.nickname,
                    hasProfileImage = applicant.hasProfileImage,
                    isWithdrawn = applicant.isWithdrawn,
                    applicationNote = application.note,
                    appliedAt = application.appliedAt,
                )
            },
        )
    }

    /** [getPendingJoinRequests] for the post routes. */
    @Transactional(readOnly = true)
    fun getCompanionJoinRequests(partyUuid: UUID): CompanionJoinRequestsResponse {
        val pending = loadPendingAsHost(partyUuid)
        return CompanionJoinRequestsResponse.of(requireParty(partyUuid), pending)
    }

    private fun loadPendingAsHost(partyUuid: UUID): List<CompanionApplication> {
        requireActiveHostMembership(partyUuid, currentUserProvider.uuid)
        return companionApplicationRepository
            .findAllWithApplicantByPartyUuidAndStatus(partyUuid, ApplicationStatus.PENDING)
            .sortedWith(PENDING_ORDER)
    }

    @Transactional(readOnly = true)
    fun getPartyMembers(partyUuid: UUID): List<PartyMemberResponse> =
        loadMembersAsMember(partyUuid).map { (member, appliedAt) -> PartyMemberResponse.of(member, appliedAt) }

    /** [getPartyMembers] for the post routes. */
    @Transactional(readOnly = true)
    fun getCompanionMembers(partyUuid: UUID): List<CompanionMemberResponse> =
        loadMembersAsMember(partyUuid).map { (member, appliedAt) -> CompanionMemberResponse.of(member, appliedAt) }

    private fun loadMembersAsMember(partyUuid: UUID): List<Pair<CompanionMember, Instant>> {
        val userUuid = currentUserProvider.uuid
        companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)
            ?.takeIf { it.isActiveMember() }
            ?: throw PartyMemberAccessDeniedException(partyUuid, userUuid)

        // Ordered by when each member joined; each item still shows its application time.
        val members =
            companionMemberRepository.findAllWithUserByPartyUuidAndMemberStatus(partyUuid, MemberStatus.JOINED)
            .sortedWith(compareBy<CompanionMember>({ it.joinedAt }, { it.id }))
        val appliedAt = companionApplicationRepository.acceptedApplicationTimes(members)
        return members.map { it to (appliedAt[it.post.id to it.user.id] ?: it.joinedAt) }
    }

    @Transactional(readOnly = true)
    fun getMyApplications(pageable: Pageable): Page<MyApplicationResponse> {
        val applicationPage = applicationInboxRepository.findAllSentByApplicantUuid(
            currentUserProvider.uuid,
            LegacyPartySort.ofPartyChildList(ApplicationSort.translate(pageable)),
        )
        return applicationPage.map { application ->
            MyApplicationResponse(
                partyUuid = application.post.legacyPartyUuid,
                partyName = application.post.title,
                postUuid = application.post.publicUuid,
                status = JoinRequestStatus.valueOf(application.status.name),
                applicationNote = application.note,
                appliedAt = application.appliedAt,
                statusChangedAt = application.statusChangedAt,
            )
        }
    }

    /**
     * The viewer's standing in each party, for post responses: two batch queries whatever the count
     * (memberships, then latest applications), so post lists stay free of per-post lookups.
     */
    @Transactional(readOnly = true)
    fun viewerApplicationStatuses(partyUuids: List<UUID>, viewerUuid: UUID): Map<UUID, PostApplicationStatus> {
        if (partyUuids.isEmpty()) return emptyMap()
        val memberStatus = companionMemberRepository.findAllByPostLegacyPartyUuidInAndUserUuid(partyUuids, viewerUuid)
            .associate { it.post.legacyPartyUuid to it.memberStatus }
        val applicationStatus =
            companionApplicationRepository.findLatestByApplicantUuidAndPartyUuidIn(viewerUuid, partyUuids)
            .associate { it.post.legacyPartyUuid to it.status }
        return partyUuids.mapNotNull { partyUuid ->
            PostApplicationStatus.of(memberStatus[partyUuid], applicationStatus[partyUuid])?.let { partyUuid to it }
        }.toMap()
    }

    // Host check only: a missing party has no membership (false → 403). Callers that write also
    // call Post.requireNotCompleted() after this, so a non-host gets 403 before a completed 409.
    @Transactional(readOnly = true)
    fun verifyPartyHost(partyUuid: UUID, userUuid: UUID): Boolean {
        val companionMember = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)
        return companionMember?.isCurrentHost() == true
    }

    /**
     * Guards the image writes (upload PAR, delete) the controller runs outside a transaction, and returns
     * the uuid the post's image objects are named after. A hidden post keeps that uuid when it is
     * published, so an image uploaded before then shows afterwards.
     */
    @Transactional(readOnly = true)
    fun requireHostedImageOwner(partyUuid: UUID): UUID {
        val userUuid = currentUserProvider.uuid
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        val post = requireParty(partyUuid)
        post.requireNotCompleted()
        return post.uuid
    }

    @Transactional
    fun updatePartyName(partyUuid: UUID, request: UpdatePartyNameRequest): UpdatePartyResponse {
        val userUuid = currentUserProvider.uuid
        log.info("Party name update request received: uuid=$partyUuid by user=$userUuid")

        // Locked before the host check so the entity is read fresh: @DynamicUpdate keeps this flush
        // off `joined`, but two concurrent renames write the same `title` column and are serialized
        // here so the response reflects the committed name.
        val post = postRepository.lockByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        post.requireNotCompleted()

        post.title = request.name
        log.info("Party name is updated: uuid=$partyUuid")
        val planUuid = companionPlanReader.find(partyUuid)?.uuid
        return UpdatePartyResponse.of(post, regionCatalog.response(post.regionCode), planUuid)
    }

    @Transactional
    fun completeParty(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        log.info("Party completion requested. partyUuid={}, userUuid={}", partyUuid, userUuid)

        // Locked so a concurrent PostService.updatePostStatus (which takes the same lock) can't
        // pass its "not completed" check on a stale read and flip the post back to RECRUITING
        // after this completes it: @DynamicUpdate doesn't help there, both write `status`.
        val post = postRepository.lockByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val hostMembership = requireActiveHostMembership(partyUuid, userUuid)

        if (!hostMembership.isActiveMember()) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }

        completeLocked(post, userUuid)
    }

    /**
     * What completing means, for the complete routes and the post status route. The caller holds the post
     * row lock and has checked that [hostUuid] is the current host. A retry changes and sends nothing.
     */
    @Transactional(propagation = Propagation.MANDATORY)
    fun completeLocked(post: Post, hostUuid: UUID) {
        if (post.status == PostStatus.COMPLETED) return

        post.complete()
        rejectPendingRequests(post, NotificationType.PARTY_JOIN_AUTO_REJECTED)
        broadcastPartyCompleted(post, hostUuid)

        log.info("Party completed. partyUuid={}, userUuid={}", post.legacyPartyUuid, hostUuid)
    }

    @Transactional
    fun banMember(
        partyUuid: UUID,
        targetUserUuid: UUID,
    ) {
        val userUuid = currentUserProvider.uuid
        log.info(
            "Party member ban requested. partyUuid={}, userUuid={}, targetUserUuid={}",
            partyUuid,
            userUuid,
            targetUserUuid,
        )

        val post = postRepository.lockByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        requireActiveHostMembership(partyUuid, userUuid)
        post.requireNotCompleted()

        if (userUuid == targetUserUuid) {
            throw SelfBanNotAllowedException(userUuid)
        }

        val targetMembership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, targetUserUuid)
            ?: throw UserNotFoundException(targetUserUuid)

        // A lost response can make the host resubmit a ban that already landed; a member who is
        // already BANNED is exactly the state this call would have produced, so treat it as
        // success instead of InactiveMemberBanException. Any other inactive state (PENDING,
        // REJECTED, LEFT) is a real conflict, not a retry.
        if (targetMembership.memberStatus == MemberStatus.BANNED) {
            log.info("Member already banned; treating retry as success. partyUuid={}, targetUserUuid={}", partyUuid, targetUserUuid)
            return
        }

        if (targetMembership.role == CompanionRole.HOST) {
            throw HostBanNotAllowedException(targetUserUuid)
        }

        if (!targetMembership.isActiveMember()) {
            throw InactiveMemberBanException(targetUserUuid)
        }

        targetMembership.ban()
        post.joined--
        removeFromChatRoom(partyUuid, targetUserUuid, ChatAccessRevocationReason.MEMBER_BANNED)
        chatRoomRepository.findByPostLegacyPartyUuid(partyUuid)?.let { chatRoom ->
            chatRoomEventBroadcaster.broadcastMemberBanned(
                roomUuid = chatRoom.uuid,
                companion = ChatRoomCompanion.of(post),
                actorUserUuid = userUuid,
                targetUserUuid = targetUserUuid,
            )
        }

        log.info(
            "Party member banned. partyUuid={}, userUuid={}, targetUserUuid={}",
            partyUuid,
            userUuid,
            targetUserUuid,
        )
    }

    // Nothing to store: the image belongs to the post, which needs no confirmation. Kept so the app's
    // upload flow still gets its permission checks and its 204.
    @Transactional(readOnly = true)
    fun confirmPartyImage(partyUuid: UUID) {
        requireHostedImageOwner(partyUuid)
    }

    private fun broadcastPartyCompleted(post: Post, actorUserUuid: UUID) {
        val chatRoom = chatRoomRepository.findByPostLegacyPartyUuid(post.legacyPartyUuid) ?: return
        chatRoomEventBroadcaster.broadcastPartyCompleted(
            roomUuid = chatRoom.uuid,
            companion = ChatRoomCompanion.of(post),
            actorUserUuid = actorUserUuid,
        )
    }

    private fun rejectionDedupKey(partyUuid: UUID, applicantUuid: UUID, application: CompanionApplication): String =
        // Per rejection, not per (party, applicant): a re-application is a new row, and its rejection must
        // notify again. Manual and bulk rejection share it, so one application is never rejected twice.
        "join_rejected:${partyUuid}:${applicantUuid}:${application.id}"

    private fun requireParty(partyUuid: UUID): Post {
        return postRepository.findByLegacyPartyUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
    }

    private fun requireActiveHostMembership(
        partyUuid: UUID,
        userUuid: UUID,
    ): CompanionMember {
        val membership = companionMemberRepository.findByPostLegacyPartyUuidAndUserUuid(partyUuid, userUuid)
            ?: throw PartyUpdateAccessDeniedException(partyUuid, userUuid)

        if (!membership.isCurrentHost()) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }

        return membership
    }

    private fun removeFromChatRoom(
        partyUuid: UUID,
        targetUserUuid: UUID,
        reason: ChatAccessRevocationReason,
    ) {
        val chatRoom = chatRoomRepository.findByPostLegacyPartyUuid(partyUuid) ?: return
        chatParticipantService.removeParticipant(chatRoom.uuid, targetUserUuid, reason)
    }

    private companion object {
        // Oldest application first; equal times (whole-second column) fall back to insertion order.
        val PENDING_ORDER: Comparator<CompanionApplication> =
            compareBy<CompanionApplication>({ it.appliedAt }, { it.id })
    }
}
