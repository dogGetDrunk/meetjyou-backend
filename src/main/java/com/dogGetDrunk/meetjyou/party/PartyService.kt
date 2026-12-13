package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.common.exception.business.party.HostBanNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.InactiveMemberBanException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyFullException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinAlreadyMemberException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinBannedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyRecruitmentClosedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.SelfBanNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.ChatRoomNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PostNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.UserNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyUpdateAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.plan.PlanReadAccessDeniedException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantService
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.chat.event.ChatRoomEventBroadcaster
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinCancelNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRejectedCooldownException
import com.dogGetDrunk.meetjyou.common.exception.business.notFound.PlanNotFoundException
import com.dogGetDrunk.meetjyou.notification.NotificationPayload
import com.dogGetDrunk.meetjyou.notification.NotificationType
import com.dogGetDrunk.meetjyou.notification.event.NotificationEvent
import com.dogGetDrunk.meetjyou.party.dto.GetMyPartyResponse
import com.dogGetDrunk.meetjyou.party.dto.GetPartyResponse
import com.dogGetDrunk.meetjyou.party.dto.GetPendingJoinRequestsResponse
import com.dogGetDrunk.meetjyou.party.dto.JoinPartyResponse
import com.dogGetDrunk.meetjyou.party.dto.JoinRequestStatus
import com.dogGetDrunk.meetjyou.party.dto.MyApplicationResponse
import com.dogGetDrunk.meetjyou.party.dto.PartyMemberResponse
import com.dogGetDrunk.meetjyou.party.dto.PartyNoticeResponse
import com.dogGetDrunk.meetjyou.party.dto.PendingJoinRequest
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyNameRequest
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyNoticeRequest
import com.dogGetDrunk.meetjyou.party.dto.UpdatePartyResponse
import com.dogGetDrunk.meetjyou.place.RegionCatalog
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanPartyWindow
import com.dogGetDrunk.meetjyou.plan.dto.GetPlanResponse
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.UserRepository
import com.dogGetDrunk.meetjyou.user.dto.UserDisplay
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationInboxRepository
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationSort
import com.dogGetDrunk.meetjyou.partyapplication.ApplicationStatus
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplication
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplicationRepository
import com.dogGetDrunk.meetjyou.partyapplication.PostApplicationStatus
import com.dogGetDrunk.meetjyou.userparty.MemberStatus
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
import com.dogGetDrunk.meetjyou.userparty.UserPartyRepository
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.context.ApplicationEventPublisher
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.time.Instant
import java.time.Duration
import java.util.UUID

// One more collaborator than the frozen baseline signature: join applications moved out of
// user_party into their own table, and this service still owns the join flow.
@Suppress("LongParameterList")
@Service
class PartyService(
    private val partyRepository: PartyRepository,
    private val postRepository: PostRepository,
    private val markerRepository: MarkerRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val chatParticipantService: ChatParticipantService,
    private val chatRoomEventBroadcaster: ChatRoomEventBroadcaster,
    private val userPartyRepository: UserPartyRepository,
    private val partyApplicationRepository: PartyApplicationRepository,
    private val applicationInboxRepository: ApplicationInboxRepository,
    private val userRepository: UserRepository,
    private val publisher: ApplicationEventPublisher,
    private val objectMapper: ObjectMapper,
    private val currentUserProvider: CurrentUserProvider,
    private val regionCatalog: RegionCatalog,
) {
    private val log = LoggerFactory.getLogger(PartyService::class.java)

    @Transactional(readOnly = true)
    fun getPartyByUuid(uuid: UUID): GetPartyResponse {
        val party = partyRepository.findByUuid(uuid) ?: throw PartyNotFoundException(uuid)
        val snapshot = readPlanSnapshot(party)?.let { resolveSnapshotView(party, it) }

        return GetPartyResponse.of(party, regionCatalog.response(party.regionCode), snapshot)
    }

    /**
     * The plan as the party screen shows it: the completion snapshot once the party is COMPLETED (edits the
     * owner makes afterwards stay out), the linked plan before that. Non-owners get it cut to the party's days.
     */
    @Transactional(readOnly = true)
    fun getPartyPlan(partyUuid: UUID): GetPlanResponse {
        val party = requireParty(partyUuid)
        val plan = resolvePartyPlan(party) ?: throw PlanNotFoundException(partyUuid, "Party $partyUuid has no plan")
        val viewerUuid = currentUserProvider.uuid
        if (plan.userUuid == viewerUuid) return plan
        validatePartyPlanAccess(party, plan, viewerUuid)
        return PlanPartyWindow.cut(plan, party.itinStart, party.itinFinish)
    }

    /** The stored completion snapshot; null when there is none or it can't be read (logged). Runs no query. */
    fun readPlanSnapshot(party: Party): GetPlanResponse? {
        val snapshot = party.planSnapshot ?: return null
        return runCatching { objectMapper.readValue(snapshot, GetPlanResponse::class.java) }
            .onFailure { log.warn("Failed to deserialize plan snapshot. partyUuid={}", party.uuid, it) }
            .getOrNull()
    }

    // A completed party never falls back to the live plan: that would show edits made after completion.
    private fun resolvePartyPlan(party: Party): GetPlanResponse? {
        if (party.progressStatus == PartyProgressStatus.COMPLETED) return readPlanSnapshot(party)
        return party.plan?.let { buildPlanResponse(it) }
    }

    private fun resolveSnapshotView(party: Party, snapshot: GetPlanResponse): GetPlanResponse? {
        val viewerUuid = currentUserProvider.uuid
        return when {
            snapshot.userUuid == viewerUuid -> snapshot
            canViewPartyPlan(party, viewerUuid) -> PlanPartyWindow.cut(snapshot, party.itinStart, party.itinFinish)
            else -> null
        }
    }

    private fun validatePartyPlanAccess(party: Party, plan: GetPlanResponse, viewerUuid: UUID) {
        if (!canViewPartyPlan(party, viewerUuid)) {
            throw PlanReadAccessDeniedException(plan.uuid, viewerUuid)
        }
    }

    // JOINED member, or the party's post shows its plan publicly.
    // A party outlives its deleted post: no post means not public.
    private fun canViewPartyPlan(party: Party, viewerUuid: UUID): Boolean {
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(party.uuid, viewerUuid)
        if (membership?.memberStatus == MemberStatus.JOINED) return true
        return postRepository.findByParty_Uuid(party.uuid)?.isPlanPublic == true
    }

    private fun buildPlanResponse(plan: Plan): GetPlanResponse {
        val markers = markerRepository.findAllByPlan_UuidOrderByDayNumAscIdxAsc(plan.uuid)
        return GetPlanResponse.of(plan, markers, regionCatalog.response(plan.regionCode))
    }

    @Transactional(readOnly = true)
    fun getAllParties(pageable: Pageable): Page<GetPartyResponse> {
        return partyRepository.findAllWithPlan(pageable).map { toResponse(it) }
    }

    @Transactional(readOnly = true)
    fun getPartiesByPlanUuid(planUuid: UUID, pageable: Pageable): Page<GetPartyResponse> {
        return partyRepository.findAllByPlanUuidWithPlan(planUuid, pageable).map { toResponse(it) }
    }

    @Transactional(readOnly = true)
    fun getPartiesByUserUuid(userUuid: UUID, pageable: Pageable): Page<GetPartyResponse> {
        return userPartyRepository.findAllWithPartyByUserUuid(userUuid, pageable).map { toResponse(it.party) }
    }

    private fun toResponse(party: Party): GetPartyResponse =
        GetPartyResponse.of(party, regionCatalog.response(party.regionCode))

    @Transactional(readOnly = true)
    fun getMyParties(pageable: Pageable): Page<GetMyPartyResponse> {
        val userUuid = currentUserProvider.uuid
        val membershipPage =
            userPartyRepository.findAllWithPartyByUserUuidAndMemberStatus(userUuid, MemberStatus.JOINED, pageable)
        val partyUuids = membershipPage.content.map { it.party.uuid }
        val roomByPartyUuid = chatRoomRepository.findAllWithPartyByPartyUuidIn(partyUuids)
            .associateBy { it.party.uuid }
        val appliedAt = acceptedApplicationTimes(membershipPage.content)
        return membershipPage.map { userParty ->
            val chatRoom = roomByPartyUuid[userParty.party.uuid]
                ?: throw ChatRoomNotFoundException(userParty.party.uuid.toString())
            val region = regionCatalog.response(userParty.party.regionCode)
            val applied = appliedAt[userParty.party.id to userParty.user.id] ?: userParty.joinedAt
            GetMyPartyResponse.of(userParty, region, chatRoom, applied)
        }
    }

    @Transactional
    fun requestJoinParty(partyUuid: UUID, applicationNote: String?): JoinPartyResponse {
        val userUuid = currentUserProvider.uuid
        log.info("Party join requested. partyUuid={}, userUuid={}", partyUuid, userUuid)

        // Locked, and the transaction's first read: the OPEN/capacity checks see a completion that
        // committed while we waited, and the REPEATABLE READ snapshot of the plain application read
        // below starts after the lock, so a same-pair request that won the lock is seen (one PENDING).
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        // Before the recruitment check: completing a party also closes recruitment, and a completed
        // party answers every write with the same code so the client can branch on one value.
        party.requireNotCompleted()
        validateJoinable(party)
        validateNotMember(partyUuid, userUuid)

        val application = resolveApplication(party, userUuid, applicationNote)
        notifyHostOfJoinRequest(party, partyUuid, userUuid, application)

        log.info("Party join request submitted. partyUuid={}, userUuid={}", partyUuid, userUuid)
        return JoinPartyResponse(partyUuid = partyUuid, status = "PENDING")
    }

    private fun validateJoinable(party: Party) {
        if (party.recruitmentStatus != PartyRecruitmentStatus.OPEN) {
            throw PartyRecruitmentClosedException(party.uuid)
        }
        if (party.joined >= party.capacity) {
            throw PartyFullException(party.uuid)
        }
    }

    private fun validateNotMember(partyUuid: UUID, userUuid: UUID) {
        val status = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)?.memberStatus ?: return
        throw when (status) {
            MemberStatus.JOINED -> PartyJoinAlreadyMemberException(partyUuid, userUuid)
            MemberStatus.BANNED -> PartyJoinBannedException(partyUuid, userUuid)
            MemberStatus.LEFT -> PartyJoinNotAllowedException(partyUuid, userUuid)
        }
    }

    // A plain read, never FOR UPDATE: a locking read that matches no row gap-locks the applicant index
    // and would deadlock two first applications to different parties on their inserts.
    private fun resolveApplication(party: Party, userUuid: UUID, applicationNote: String?): PartyApplication {
        val latest = partyApplicationRepository.findFirstByPartyUuidAndApplicantUuidOrderByIdDesc(party.uuid, userUuid)
        // A lost response can make the client resubmit a request that already landed as PENDING; treat
        // it as the same application, so the notification dedupKey (its id) suppresses the repeat.
        if (latest?.isPending() == true) return latest
        if (latest?.status == ApplicationStatus.REJECTED &&
            latest.statusChangedAt.isAfter(Instant.now().minus(REAPPLY_COOLDOWN))
        ) {
            throw PartyJoinRejectedCooldownException(party.uuid, userUuid)
        }
        // A new row, never a rewrite: an earlier application keeps its note, result and times.
        val user = userRepository.findByUuid(userUuid) ?: throw UserNotFoundException(userUuid)
        return partyApplicationRepository.save(PartyApplication.submit(party, user, applicationNote))
    }

    private fun notifyHostOfJoinRequest(party: Party, partyUuid: UUID, userUuid: UUID, application: PartyApplication) {
        userPartyRepository.findByParty_UuidAndRole(partyUuid, PartyRole.HOST)?.let { host ->
            val applicant = userRepository.findByUuid(userUuid) ?: throw UserNotFoundException(userUuid)
            // The application's time, not a fresh clock read: a resubmitted request keeps its original time.
            val appliedAt = application.appliedAt.toString()
            publisher.publishEvent(
                NotificationEvent(
                    userUuid = host.user.uuid,
                    payload = NotificationPayload(
                        type = NotificationType.PARTY_JOIN_REQUEST,
                        bodyArgs = mapOf("applicant" to applicant.nickname),
                        data = mapOf(
                            "partyUuid" to partyUuid.toString(),
                            "partyName" to party.name,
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
        // for this delete (it then finds no row), never approve a request we are deleting.
        val application = lockLatestApplication(partyUuid, userUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, userUuid)
        if (!application.isPending()) {
            throw PartyJoinCancelNotAllowedException(partyUuid, userUuid)
        }
        partyApplicationRepository.deleteAllByIdIn(listOf(application.id))
        log.info("Party join cancelled. partyUuid={}, userUuid={}", partyUuid, userUuid)
    }

    // Party lock first, in approve's order (party → application): a completion that committed while
    // we waited is seen here, before its auto-rejection would surface as "cannot cancel". A missing
    // party took its applications with it, so it still answers "no request".
    private fun lockNotCompletedPartyForCancel(partyUuid: UUID, userUuid: UUID) {
        val party = partyRepository.lockByUuid(partyUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, userUuid)
        party.requireNotCompleted()
    }

    @Transactional
    fun approveJoinRequest(partyUuid: UUID, applicantUuid: UUID) {
        val hostUuid = currentUserProvider.uuid
        log.info("Join request approval requested. partyUuid={}, hostUuid={}, applicantUuid={}", partyUuid, hostUuid, applicantUuid)

        requireActiveHostMembership(partyUuid, hostUuid)
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)

        // Read under the lock: a double-clicked approve, or a racing reject/cancel, has committed by
        // now and must be seen, not this transaction's stale snapshot (#222). Status is checked
        // before capacity so a retry of an already-approved request succeeds instead of failing a
        // capacity check that only holds because this applicant is already counted in party.joined.
        val latest = lockLatestApplication(partyUuid, applicantUuid)
        if (isApprovalRetry(latest, partyUuid, applicantUuid)) {
            log.info("Join request already approved; treating retry as success. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
            return
        }
        // After the retry check (an already-reached state stays a success) and before every other
        // failure, so a completed party answers with one code.
        party.requireNotCompleted()
        val request = requirePendingApplication(latest, partyUuid, applicantUuid)
        if (party.joined >= party.capacity) {
            throw PartyFullException(partyUuid)
        }

        val now = Instant.now()
        request.accept(now)
        userPartyRepository.save(UserParty.acceptedMember(party, request.applicant, now))
        party.joined++
        enterChatRoom(partyUuid, applicantUuid)
        notifyApplicantApproved(party, partyUuid, applicantUuid)
        notifyExistingMembersOfNewMember(partyUuid, applicantUuid)

        log.info("Join request approved. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
    }

    // An accepted application is a retry only while its member is still in.
    private fun isApprovalRetry(request: PartyApplication?, partyUuid: UUID, applicantUuid: UUID): Boolean =
        request?.status == ApplicationStatus.ACCEPTED &&
            userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, applicantUuid)?.isActiveMember() == true

    // Only a PENDING application can be approved: a rejected one, or an accepted one whose member left or
    // was banned, answers as before the split (their row was no longer a request → not found).
    private fun requirePendingApplication(
        request: PartyApplication?,
        partyUuid: UUID,
        applicantUuid: UUID,
    ): PartyApplication =
        request?.takeIf { it.isPending() } ?: throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)

    // The latest application of the pair, locked by primary key: a record lock only, so it never blocks
    // another applicant's insert. Null when there is none, or a concurrent cancel deleted it.
    private fun lockLatestApplication(partyUuid: UUID, applicantUuid: UUID): PartyApplication? {
        val latest =
            partyApplicationRepository.findFirstByPartyUuidAndApplicantUuidOrderByIdDesc(partyUuid, applicantUuid)
            ?: return null
        return partyApplicationRepository.lockById(latest.id)
    }

    private fun enterChatRoom(partyUuid: UUID, applicantUuid: UUID) {
        val chatRoom = chatRoomRepository.findByParty_Uuid(partyUuid) ?: return
        chatParticipantService.enterRoom(chatRoom.uuid, applicantUuid)
        chatRoomEventBroadcaster.broadcastMemberJoined(
            roomUuid = chatRoom.uuid,
            partyUuid = partyUuid,
            targetUserUuid = applicantUuid,
        )
    }

    private fun notifyApplicantApproved(party: Party, partyUuid: UUID, applicantUuid: UUID) {
        publisher.publishEvent(
            NotificationEvent(
                userUuid = applicantUuid,
                payload = NotificationPayload(
                    type = NotificationType.PARTY_JOIN_ACCEPTED,
                    bodyArgs = mapOf("partyName" to party.name),
                    data = mapOf(
                        "type" to "PARTY_JOIN_ACCEPTED",
                        "partyUuid" to partyUuid.toString(),
                        "partyName" to party.name,
                    ),
                    dedupKey = "join_accepted:${partyUuid}:${applicantUuid}",
                ),
            )
        )
    }

    private fun notifyExistingMembersOfNewMember(partyUuid: UUID, applicantUuid: UUID) {
        val applicant = userRepository.findByUuid(applicantUuid) ?: throw UserNotFoundException(applicantUuid)
        userPartyRepository.findAllWithUserByPartyUuidAndMemberStatus(partyUuid, MemberStatus.JOINED)
            .filter { it.user.uuid != applicantUuid }
            .forEach { membership ->
                publisher.publishEvent(
                    NotificationEvent(
                        userUuid = membership.user.uuid,
                        payload = NotificationPayload(
                            type = NotificationType.PARTY_MEMBER_JOINED,
                            bodyArgs = mapOf("member" to applicant.nickname),
                            data = mapOf("partyUuid" to partyUuid.toString()),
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
        // Only the application row is locked (approve locks party → application), so no lock cycle.
        val request = lockLatestApplication(partyUuid, applicantUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)

        when (request.status) {
            ApplicationStatus.REJECTED -> {
                log.info("Join request already rejected; treating retry as success. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
                return
            }
            ApplicationStatus.PENDING -> Unit
            ApplicationStatus.ACCEPTED -> throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)
        }

        request.reject()
        notifyApplicantRejected(request.party, applicantUuid, request, NotificationType.PARTY_JOIN_REJECTED)

        log.info("Join request rejected. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
    }

    private fun notifyApplicantRejected(party: Party, applicantUuid: UUID, application: PartyApplication, type: NotificationType) {
        publisher.publishEvent(
            NotificationEvent(
                userUuid = applicantUuid,
                payload = NotificationPayload(
                    type = type,
                    bodyArgs = mapOf("partyName" to party.name),
                    data = mapOf(
                        "type" to type.name,
                        "partyUuid" to party.uuid.toString(),
                        "partyName" to party.name,
                    ),
                    dedupKey = rejectionDedupKey(party.uuid, applicantUuid, application),
                ),
            )
        )
    }

    /**
     * Rejects every PENDING application of [party] and tells each applicant with a [type] notification.
     * The caller must already hold the party row lock (party → application, the order approve uses)
     * and must not have loaded this party's pending applications earlier in the transaction.
     */
    private fun rejectPendingRequests(party: Party, type: NotificationType): List<PartyApplication> {
        val pending = partyApplicationRepository.lockAllByPartyUuidAndStatus(party.uuid, ApplicationStatus.PENDING)
        if (pending.isEmpty()) {
            return pending
        }
        // One batch load instead of initializing each lazy user proxy for its uuid.
        val applicantUuids = userRepository.findAllById(pending.map { it.applicant.id }).associate { it.id to it.uuid }
        pending.forEach { application ->
            application.reject()
            val applicantUuid = applicantUuids[application.applicant.id]
                ?: throw UserNotFoundException(application.applicant.id.toString())
            notifyApplicantRejected(party, applicantUuid, application, type)
        }
        log.info("Pending join requests rejected. partyUuid={}, count={}", party.uuid, pending.size)
        return pending
    }

    @Transactional(readOnly = true)
    fun getPendingJoinRequests(partyUuid: UUID): GetPendingJoinRequestsResponse {
        requireActiveHostMembership(partyUuid, currentUserProvider.uuid)

        val pending = partyApplicationRepository
            .findAllWithApplicantByPartyUuidAndStatus(partyUuid, ApplicationStatus.PENDING)
            .sortedWith(PENDING_ORDER)
        val postUuid = postRepository.findByParty_Uuid(partyUuid)?.uuid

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

    @Transactional(readOnly = true)
    fun getPartyMembers(partyUuid: UUID): List<PartyMemberResponse> {
        val userUuid = currentUserProvider.uuid
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        if (membership == null || !membership.isActiveMember()) {
            throw PartyMemberAccessDeniedException(partyUuid, userUuid)
        }

        // Ordered by when each member joined; each item still shows its application time.
        val members = userPartyRepository.findAllWithUserByPartyUuidAndMemberStatus(partyUuid, MemberStatus.JOINED)
            .sortedWith(compareBy<UserParty>({ it.joinedAt }, { it.id }))
        val appliedAt = acceptedApplicationTimes(members)
        return members.map { PartyMemberResponse.of(it, appliedAt[it.party.id to it.user.id] ?: it.joinedAt) }
    }

    /**
     * Application time of each membership's accepted application, keyed by (party id, user id), in one
     * query. A membership without one (the host, who never applied) shows its own joinedAt instead.
     */
    private fun acceptedApplicationTimes(memberships: List<UserParty>): Map<Pair<Long, Long>, Instant> {
        if (memberships.isEmpty()) return emptyMap()
        return partyApplicationRepository.findAllByPartyIdInAndApplicantIdInAndStatus(
            memberships.map { it.party.id }.toSet(),
            memberships.map { it.user.id }.toSet(),
            ApplicationStatus.ACCEPTED,
        ).associate { (it.party.id to it.applicant.id) to it.appliedAt }
    }

    /** JOINED members (the host included) read the notice, also of a COMPLETED party. */
    @Transactional(readOnly = true)
    fun getPartyNotice(partyUuid: UUID): PartyNoticeResponse {
        val party = requireParty(partyUuid)
        val userUuid = currentUserProvider.uuid
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        if (membership == null || !membership.isActiveMember()) {
            throw PartyMemberAccessDeniedException(partyUuid, userUuid)
        }
        return PartyNoticeResponse.of(party)
    }

    /**
     * Host-only overwrite; null, empty or blank clears the notice. Decided on the locked row, so a
     * concurrent completeParty (same lock) either runs first and is seen here, or waits for this write.
     */
    @Transactional
    fun updatePartyNotice(partyUuid: UUID, request: UpdatePartyNoticeRequest): PartyNoticeResponse {
        val userUuid = currentUserProvider.uuid
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        requireActiveHostMembership(partyUuid, userUuid)
        party.requireNotCompleted()

        party.notice = request.content?.takeIf { it.isNotBlank() }
        log.info(
            "Party notice updated. partyUuid={}, userUuid={}, length={}",
            partyUuid,
            userUuid,
            party.notice?.length ?: 0,
        )
        return PartyNoticeResponse.of(party)
    }

    @Transactional(readOnly = true)
    fun getMyApplications(pageable: Pageable): Page<MyApplicationResponse> {
        val applicationPage = applicationInboxRepository.findAllSentByApplicantUuid(
            currentUserProvider.uuid,
            ApplicationSort.translate(pageable),
        )
        val partyUuids = applicationPage.content.map { it.party.uuid }
        val postByPartyUuid = postRepository.findAllByParty_UuidIn(partyUuids).associateBy { it.party.uuid }
        return applicationPage.map { application ->
            MyApplicationResponse(
                partyUuid = application.party.uuid,
                partyName = application.party.name,
                postUuid = postByPartyUuid[application.party.uuid]?.uuid,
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
        val memberStatus = userPartyRepository.findAllByParty_UuidInAndUser_Uuid(partyUuids, viewerUuid)
            .associate { it.party.uuid to it.memberStatus }
        val applicationStatus =
            partyApplicationRepository.findLatestByApplicantUuidAndPartyUuidIn(viewerUuid, partyUuids)
            .associate { it.party.uuid to it.status }
        return partyUuids.mapNotNull { partyUuid ->
            PostApplicationStatus.of(memberStatus[partyUuid], applicationStatus[partyUuid])?.let { partyUuid to it }
        }.toMap()
    }

    // Host check only: a missing party has no membership (false → 403). Callers that write also
    // call Party.requireNotCompleted() after this, so a non-host gets 403 before a completed 409.
    @Transactional(readOnly = true)
    fun verifyPartyHost(partyUuid: UUID, userUuid: UUID): Boolean {
        val userParty = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        return userParty?.isCurrentHost() == true
    }

    // Guards the image writes (upload PAR, delete) the controller runs outside a party transaction.
    @Transactional(readOnly = true)
    fun assertCurrentUserIsHost(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        requireParty(partyUuid).requireNotCompleted()
    }

    @Transactional
    fun updatePartyName(partyUuid: UUID, request: UpdatePartyNameRequest): UpdatePartyResponse {
        val userUuid = currentUserProvider.uuid
        log.info("Party name update request received: uuid=$partyUuid by user=$userUuid")

        // Locked before the host check so the entity is read fresh: @DynamicUpdate keeps this flush
        // off `joined`, but two concurrent renames write the same `name` column and are serialized
        // here so the response reflects the committed name.
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        party.requireNotCompleted()

        party.name = request.name
        log.info("Party name is updated: uuid=$partyUuid")
        return UpdatePartyResponse.of(party, regionCatalog.response(party.regionCode))
    }

    @Transactional
    fun completeParty(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        log.info("Party completion requested. partyUuid={}, userUuid={}", partyUuid, userUuid)

        // Locked so a concurrent PostService.updatePostStatus (which takes the same lock) can't
        // pass its "not completed" check on a stale read and flip the post back to RECRUITING
        // after this completes it — @DynamicUpdate doesn't help there, both write `status`.
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        val hostMembership = requireActiveHostMembership(partyUuid, userUuid)

        if (!hostMembership.isActiveMember()) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }

        if (party.progressStatus == PartyProgressStatus.COMPLETED) {
            return
        }

        party.complete()
        snapshotPlan(party)
        postRepository.findByParty_Uuid(partyUuid)?.completeRecruitment()
        rejectPendingRequests(party, NotificationType.PARTY_JOIN_AUTO_REJECTED)
        broadcastPartyCompleted(partyUuid, userUuid)

        log.info("Party completed. partyUuid={}, userUuid={}", partyUuid, userUuid)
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

        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        requireActiveHostMembership(partyUuid, userUuid)
        party.requireNotCompleted()

        if (userUuid == targetUserUuid) {
            throw SelfBanNotAllowedException(userUuid)
        }

        val targetMembership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, targetUserUuid)
            ?: throw UserNotFoundException(targetUserUuid)

        // A lost response can make the host resubmit a ban that already landed; a member who is
        // already BANNED is exactly the state this call would have produced, so treat it as
        // success instead of InactiveMemberBanException. Any other inactive state (PENDING,
        // REJECTED, LEFT) is a real conflict, not a retry.
        if (targetMembership.memberStatus == MemberStatus.BANNED) {
            log.info("Member already banned; treating retry as success. partyUuid={}, targetUserUuid={}", partyUuid, targetUserUuid)
            return
        }

        if (targetMembership.role == PartyRole.HOST) {
            throw HostBanNotAllowedException(targetUserUuid)
        }

        if (!targetMembership.isActiveMember()) {
            throw InactiveMemberBanException(targetUserUuid)
        }

        targetMembership.ban()
        party.joined--
        removeFromChatRoom(partyUuid, targetUserUuid, ChatAccessRevocationReason.MEMBER_BANNED)
        chatRoomRepository.findByParty_Uuid(partyUuid)?.let { chatRoom ->
            chatRoomEventBroadcaster.broadcastMemberBanned(
                roomUuid = chatRoom.uuid,
                partyUuid = partyUuid,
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

    // Locks the row of the post's party for a caller about to write post state that completeParty
    // guards with the same lock (see PostService.updatePostStatus). lockByUuid re-reads the party
    // under the lock, so the caller's completed-party check sees the committed state.
    @Transactional
    fun lockPartyOfPost(postUuid: UUID) {
        val partyUuid = partyRepository.findUuidByPostUuid(postUuid) ?: throw PostNotFoundException(postUuid)
        partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
    }

    @Transactional
    fun confirmPartyImage(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        val party = requireParty(partyUuid)
        party.requireNotCompleted()

        party.imageState = PartyImageState.CUSTOM
        log.info("Party image confirmed: uuid=$partyUuid")
    }

    @Transactional
    fun clearPartyImageState(partyUuid: UUID) {
        requireParty(partyUuid).imageState = PartyImageState.NONE
        log.info("Party image cleared: uuid=$partyUuid")
    }

    private fun broadcastPartyCompleted(partyUuid: UUID, actorUserUuid: UUID) {
        val chatRoom = chatRoomRepository.findByParty_Uuid(partyUuid) ?: return
        chatRoomEventBroadcaster.broadcastPartyCompleted(
            roomUuid = chatRoom.uuid,
            partyUuid = partyUuid,
            actorUserUuid = actorUserUuid,
        )
    }

    private fun snapshotPlan(party: Party) {
        val plan = party.plan ?: return
        party.planSnapshot = objectMapper.writeValueAsString(buildPlanResponse(plan))
    }

    private fun rejectionDedupKey(partyUuid: UUID, applicantUuid: UUID, application: PartyApplication): String =
        // Per rejection, not per (party, applicant): a re-application is a new row, and its rejection must
        // notify again. Manual and bulk rejection share it, so one application is never rejected twice.
        "join_rejected:${partyUuid}:${applicantUuid}:${application.id}"

    private fun requireParty(partyUuid: UUID): Party {
        return partyRepository.findByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
    }

    private fun requireActiveHostMembership(
        partyUuid: UUID,
        userUuid: UUID,
    ): UserParty {
        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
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
        val chatRoom = chatRoomRepository.findByParty_Uuid(partyUuid) ?: return
        chatParticipantService.removeParticipant(chatRoom.uuid, targetUserUuid, reason)
    }

    private companion object {
        // Oldest application first; equal times (whole-second column) fall back to insertion order.
        val PENDING_ORDER: Comparator<PartyApplication> = compareBy<PartyApplication>({ it.appliedAt }, { it.id })
        val REAPPLY_COOLDOWN: Duration = Duration.ofHours(24)
    }
}
