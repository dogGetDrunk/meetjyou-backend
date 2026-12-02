package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.chat.connection.ChatAccessRevocationReason
import com.dogGetDrunk.meetjyou.common.exception.business.party.HostBanNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.HostLeaveNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.InactiveMemberBanException
import com.dogGetDrunk.meetjyou.common.exception.business.party.InactiveMemberLeaveException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyFullException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinAlreadyMemberException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinBannedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyJoinRequestNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyMemberAccessDeniedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyNotFoundException
import com.dogGetDrunk.meetjyou.common.exception.business.party.PartyRecruitmentClosedException
import com.dogGetDrunk.meetjyou.common.exception.business.party.SelfBanNotAllowedException
import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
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
import java.time.temporal.ChronoUnit
import java.util.UUID

@Service
class PartyService(
    private val partyRepository: PartyRepository,
    private val postRepository: PostRepository,
    private val markerRepository: MarkerRepository,
    private val chatRoomRepository: ChatRoomRepository,
    private val chatParticipantService: ChatParticipantService,
    private val chatRoomEventBroadcaster: ChatRoomEventBroadcaster,
    private val userPartyRepository: UserPartyRepository,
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
            ?: throw PlanNotFoundException(partyUuid, "Plan ${plan.uuid} shares no day with party $partyUuid")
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
        val membershipPage = userPartyRepository.findAllWithPartyByUserUuidAndMemberStatus(userUuid, MemberStatus.JOINED, pageable)
        val partyUuids = membershipPage.content.map { it.party.uuid }
        val roomByPartyUuid = chatRoomRepository.findAllWithPartyByPartyUuidIn(partyUuids)
            .associateBy { it.party.uuid }
        return membershipPage.map { userParty ->
            val chatRoom = roomByPartyUuid[userParty.party.uuid]
                ?: throw ChatRoomNotFoundException(userParty.party.uuid.toString())
            GetMyPartyResponse.of(userParty, regionCatalog.response(userParty.party.regionCode), chatRoom)
        }
    }

    @Transactional
    fun requestJoinParty(partyUuid: UUID, applicationNote: String?): JoinPartyResponse {
        val userUuid = currentUserProvider.uuid
        log.info("Party join requested. partyUuid={}, userUuid={}", partyUuid, userUuid)

        // Locked so the OPEN/capacity checks see a completion that committed while we waited:
        // an unlocked read could pass on a stale OPEN and leave a PENDING row on a completed party.
        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        validateJoinable(party)

        val existing = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        val membership = applyJoinRequestState(party, userUuid, applicationNote, existing)
        notifyHostOfJoinRequest(party, partyUuid, userUuid, membership)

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

    private fun applyJoinRequestState(party: Party, userUuid: UUID, applicationNote: String?, existing: UserParty?): UserParty {
        val partyUuid = party.uuid
        return when (existing?.memberStatus) {
            // A lost response can make the client resubmit a request that already landed as
            // PENDING; treat it as the same application rather than an error. statusChangedAt is
            // untouched here, so notifyHostOfJoinRequest's dedupKey still suppresses the repeat.
            MemberStatus.PENDING  -> existing
            MemberStatus.JOINED   -> throw PartyJoinAlreadyMemberException(partyUuid, userUuid)
            MemberStatus.BANNED   -> throw PartyJoinBannedException(partyUuid, userUuid)
            MemberStatus.LEFT     -> throw PartyJoinNotAllowedException(partyUuid, userUuid)
            MemberStatus.REJECTED -> {
                if (existing.statusChangedAt.isAfter(Instant.now().minus(24, ChronoUnit.HOURS))) {
                    throw PartyJoinRejectedCooldownException(partyUuid, userUuid)
                }
                existing.applicationNote = applicationNote
                existing.pending()
                existing
            }
            null -> {
                val user = userRepository.findByUuid(userUuid) ?: throw UserNotFoundException(userUuid)
                userPartyRepository.save(
                    UserParty(party, user, PartyRole.MEMBER).also {
                        it.applicationNote = applicationNote
                        it.pending()
                    }
                )
            }
        }
    }

    private fun notifyHostOfJoinRequest(party: Party, partyUuid: UUID, userUuid: UUID, membership: UserParty) {
        userPartyRepository.findByParty_UuidAndRole(partyUuid, PartyRole.HOST)?.let { host ->
            val applicant = userRepository.findByUuid(userUuid) ?: throw UserNotFoundException(userUuid)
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
                            "requestedAt" to Instant.now().toString(),
                        ),
                        // statusChangedAt distinguishes re-applications (cancel + re-apply, or
                        // re-apply after the rejection cooldown) from the original request, so
                        // dedup only suppresses duplicates of the same application.
                        dedupKey = "join_request:${partyUuid}:${userUuid}:${membership.statusChangedAt.toEpochMilli()}",
                    ),
                )
            )
        }
    }

    @Transactional
    fun cancelJoinRequest(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        log.info("Party join cancellation requested. partyUuid={}, userUuid={}", partyUuid, userUuid)
        // Locked read: a concurrent approve must either finish first (we then see JOINED) or wait
        // for this delete (it then finds no row), never approve a request we are deleting.
        val membership = userPartyRepository.lockByPartyUuidAndUserUuid(partyUuid, userUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, userUuid)
        if (membership.memberStatus != MemberStatus.PENDING) {
            throw PartyJoinCancelNotAllowedException(partyUuid, userUuid)
        }
        userPartyRepository.deleteByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        log.info("Party join cancelled. partyUuid={}, userUuid={}", partyUuid, userUuid)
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
        val request = userPartyRepository.lockByPartyUuidAndUserUuid(partyUuid, applicantUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)

        when (request.memberStatus) {
            MemberStatus.JOINED -> {
                log.info("Join request already approved; treating retry as success. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
                return
            }
            MemberStatus.PENDING -> Unit
            else -> throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)
        }

        if (party.joined >= party.capacity) {
            throw PartyFullException(partyUuid)
        }

        request.approve()
        party.joined++

        chatRoomRepository.findByParty_Uuid(partyUuid)?.let { chatRoom ->
            chatParticipantService.enterRoom(chatRoom.uuid, applicantUuid)
            chatRoomEventBroadcaster.broadcastMemberJoined(
                roomUuid = chatRoom.uuid,
                partyUuid = partyUuid,
                targetUserUuid = applicantUuid,
            )
        }

        notifyApplicantApproved(party, partyUuid, applicantUuid)
        notifyExistingMembersOfNewMember(partyUuid, applicantUuid)

        log.info("Join request approved. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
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

        // Locked read so a racing approve is either seen as JOINED or waits and then sees REJECTED.
        // Only the membership row is locked (approve locks party → membership), so no lock cycle.
        val request = userPartyRepository.lockByPartyUuidAndUserUuid(partyUuid, applicantUuid)
            ?: throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)

        when (request.memberStatus) {
            MemberStatus.REJECTED -> {
                log.info("Join request already rejected; treating retry as success. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
                return
            }
            MemberStatus.PENDING -> Unit
            else -> throw PartyJoinRequestNotFoundException(partyUuid, applicantUuid)
        }

        request.reject()
        notifyApplicantRejected(request.party, applicantUuid, request, NotificationType.PARTY_JOIN_REJECTED)

        log.info("Join request rejected. partyUuid={}, applicantUuid={}", partyUuid, applicantUuid)
    }

    private fun notifyApplicantRejected(party: Party, applicantUuid: UUID, membership: UserParty, type: NotificationType) {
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
                    dedupKey = rejectionDedupKey(party.uuid, applicantUuid, membership),
                ),
            )
        )
    }

    /**
     * Rejects every PENDING request of [party] and tells each applicant with a [type] notification.
     * The caller must already hold the party row lock (party → membership, the order approve uses)
     * and must not have loaded this party's pending memberships earlier in the transaction.
     */
    private fun rejectPendingRequests(party: Party, type: NotificationType): List<UserParty> {
        val pending = userPartyRepository.lockAllByPartyUuidAndMemberStatus(party.uuid, MemberStatus.PENDING)
        if (pending.isEmpty()) {
            return pending
        }
        // One batch load instead of initializing each lazy user proxy for its uuid.
        val applicantUuids = userRepository.findAllById(pending.map { it.user.id }).associate { it.id to it.uuid }
        pending.forEach { membership ->
            membership.reject()
            val applicantUuid = applicantUuids[membership.user.id]
                ?: throw UserNotFoundException(membership.user.id.toString())
            notifyApplicantRejected(party, applicantUuid, membership, type)
        }
        log.info("Pending join requests rejected. partyUuid={}, count={}", party.uuid, pending.size)
        return pending
    }

    @Transactional(readOnly = true)
    fun getPendingJoinRequests(partyUuid: UUID): GetPendingJoinRequestsResponse {
        requireActiveHostMembership(partyUuid, currentUserProvider.uuid)

        val pending = userPartyRepository.findAllWithUserByPartyUuidAndMemberStatus(partyUuid, MemberStatus.PENDING)
        val postUuid = postRepository.findByParty_Uuid(partyUuid)?.uuid

        return GetPendingJoinRequestsResponse(
            partyUuid = partyUuid,
            postUuid = postUuid,
            requests = pending.map { up ->
                val applicant = UserDisplay.of(up.user)
                PendingJoinRequest(
                    userUuid = up.user.uuid,
                    nickname = applicant.nickname,
                    hasProfileImage = applicant.hasProfileImage,
                    isWithdrawn = applicant.isWithdrawn,
                    applicationNote = up.applicationNote,
                    requestedAt = up.joinedAt,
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

        return userPartyRepository.findAllWithUserByPartyUuidAndMemberStatus(partyUuid, MemberStatus.JOINED)
            .sortedBy { it.joinedAt }
            .map { PartyMemberResponse.of(it) }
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
        validatePartyWritable(party)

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
        val applicationPage = userPartyRepository.findAllSentApplicationsByUserUuid(currentUserProvider.uuid, pageable)
        val partyUuids = applicationPage.content.map { it.party.uuid }
        val postByPartyUuid = postRepository.findAllByParty_UuidIn(partyUuids).associateBy { it.party.uuid }
        return applicationPage.map { up ->
            val status = when (up.memberStatus) {
                MemberStatus.JOINED   -> JoinRequestStatus.ACCEPTED
                MemberStatus.REJECTED -> JoinRequestStatus.REJECTED
                else                  -> JoinRequestStatus.PENDING
            }
            MyApplicationResponse(
                partyUuid = up.party.uuid,
                partyName = up.party.name,
                postUuid = postByPartyUuid[up.party.uuid]?.uuid,
                status = status,
                applicationNote = up.applicationNote,
                appliedAt = up.joinedAt,
                statusChangedAt = up.statusChangedAt,
            )
        }
    }

    @Transactional(readOnly = true)
    fun verifyPartyHost(partyUuid: UUID, userUuid: UUID): Boolean {
        val party = partyRepository.findByUuid(partyUuid) ?: return false
        if (party.progressStatus == PartyProgressStatus.COMPLETED) {
            return false
        }

        val userParty = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
        return userParty?.isCurrentHost() == true
    }

    @Transactional(readOnly = true)
    fun assertCurrentUserIsHost(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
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

        party.name = request.name
        log.info("Party name is updated: uuid=$partyUuid")
        return UpdatePartyResponse.of(party, regionCatalog.response(party.regionCode))
    }

    @Transactional
    fun deleteParty(partyUuid: UUID) {
        val userUuid = currentUserProvider.uuid
        log.info("Party deletion request received: uuid=$partyUuid")

        // Looked up before the host check so a lost-response retry of an already-completed
        // deletion reports 404 (nothing left to delete) instead of verifyPartyHost's 403, which
        // is meant for "not your party," not "no longer exists."
        val party = partyRepository.findByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        if (!verifyPartyHost(partyUuid, userUuid)) {
            throw PartyUpdateAccessDeniedException(partyUuid, userUuid)
        }
        validatePartyWritable(party)

        // chat_room, post and user_party all hold FK references to party without
        // ON DELETE CASCADE, so every dependent row must go before the party itself.
        chatRoomRepository.findByParty_Uuid(partyUuid)?.let { chatRoom ->
            chatParticipantService.purgeRoomData(chatRoom.uuid)
            chatRoomRepository.delete(chatRoom)
        }
        postRepository.findByParty_Uuid(partyUuid)?.let { postRepository.delete(it) }
        userPartyRepository.deleteAllByParty_Uuid(partyUuid)
        partyRepository.delete(party)
        log.info("Party is deleted: uuid=$partyUuid")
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
        validatePartyWritable(party)
        requireActiveHostMembership(partyUuid, userUuid)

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

    @Transactional
    fun leaveParty(
        partyUuid: UUID,
    ) {
        val userUuid = currentUserProvider.uuid
        log.info("Party leave requested. partyUuid={}, userUuid={}", partyUuid, userUuid)

        val party = partyRepository.lockByUuid(partyUuid) ?: throw PartyNotFoundException(partyUuid)
        validatePartyWritable(party)

        val membership = userPartyRepository.findByParty_UuidAndUser_Uuid(partyUuid, userUuid)
            ?: throw PartyUpdateAccessDeniedException(partyUuid, userUuid)

        // Same idea as banMember: a member who already left is exactly the state this call would
        // have produced, so a lost-response retry succeeds silently instead of throwing.
        if (membership.memberStatus == MemberStatus.LEFT) {
            log.info("Member already left; treating retry as success. partyUuid={}, userUuid={}", partyUuid, userUuid)
            return
        }

        if (membership.role == PartyRole.HOST) {
            throw HostLeaveNotAllowedException(partyUuid, userUuid)
        }

        if (!membership.isActiveMember()) {
            throw InactiveMemberLeaveException(userUuid)
        }

        membership.leave()
        party.joined--
        removeFromChatRoom(partyUuid, userUuid, ChatAccessRevocationReason.MEMBER_LEFT)
        chatRoomRepository.findByParty_Uuid(partyUuid)?.let { chatRoom ->
            chatRoomEventBroadcaster.broadcastMemberLeft(
                roomUuid = chatRoom.uuid,
                partyUuid = partyUuid,
                targetUserUuid = userUuid,
            )
        }

        log.info("Party leave completed. partyUuid={}, userUuid={}", partyUuid, userUuid)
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

        requireParty(partyUuid).imageState = PartyImageState.CUSTOM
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

    private fun rejectionDedupKey(partyUuid: UUID, applicantUuid: UUID, membership: UserParty): String =
        // Per rejection, not per (party, applicant): a re-application rejected again must notify again.
        // Seconds keep the key within dedup_key VARCHAR(100) (98 chars); two rejections of one
        // applicant are at least the 24h re-apply cooldown apart.
        "join_rejected:${partyUuid}:${applicantUuid}:${membership.statusChangedAt.epochSecond}"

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

    private fun validatePartyWritable(party: Party) {
        if (party.progressStatus == PartyProgressStatus.COMPLETED) {
            throw InvalidInputException(
                value = party.uuid.toString(),
                message = "Completed party is read-only.",
            )
        }
    }

    private fun removeFromChatRoom(
        partyUuid: UUID,
        targetUserUuid: UUID,
        reason: ChatAccessRevocationReason,
    ) {
        val chatRoom = chatRoomRepository.findByParty_Uuid(partyUuid) ?: return
        chatParticipantService.removeParticipant(chatRoom.uuid, targetUserUuid, reason)
    }
}
