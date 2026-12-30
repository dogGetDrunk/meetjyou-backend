package com.dogGetDrunk.meetjyou.companion.support

import com.dogGetDrunk.meetjyou.chat.message.ChatMessage
import com.dogGetDrunk.meetjyou.chat.message.ChatMessageRepository
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipant
import com.dogGetDrunk.meetjyou.chat.participant.ChatParticipantRepository
import com.dogGetDrunk.meetjyou.chat.room.ChatRoom
import com.dogGetDrunk.meetjyou.chat.room.ChatRoomRepository
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanLinker
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanRepository
import com.dogGetDrunk.meetjyou.plan.Marker
import com.dogGetDrunk.meetjyou.plan.MarkerRepository
import com.dogGetDrunk.meetjyou.plan.Plan
import com.dogGetDrunk.meetjyou.plan.PlanRepository
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.post.PostStatus
import com.dogGetDrunk.meetjyou.post.view.PostViewCount
import com.dogGetDrunk.meetjyou.post.view.PostViewCountRepository
import com.dogGetDrunk.meetjyou.post.view.PostViewLog
import com.dogGetDrunk.meetjyou.post.view.PostViewLogId
import com.dogGetDrunk.meetjyou.post.view.PostViewLogRepository
import com.dogGetDrunk.meetjyou.preference.CompPreference
import com.dogGetDrunk.meetjyou.preference.CompPreferenceRepository
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.user.AuthProvider
import com.dogGetDrunk.meetjyou.user.Role
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.user.UserRepository
import org.springframework.context.ApplicationContext
import org.springframework.transaction.PlatformTransactionManager
import org.springframework.transaction.support.TransactionTemplate
import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.UUID

/** Party-exit test data: members with acceptance times, plans with markers, posts with child rows. */
class CompanionExitSeeder(private val context: ApplicationContext) {
    private inline fun <reified T : Any> bean(): T = context.getBean(T::class.java)
    private val tx = TransactionTemplate(context.getBean(PlatformTransactionManager::class.java))

    class PartyArgs(
        val start: Instant = PARTY_START,
        val finish: Instant = PARTY_FINISH,
        val completed: Boolean = false,
    )

    fun user(): User {
        val tag = UUID.randomUUID().toString().take(TAG_LENGTH)
        return bean<UserRepository>().save(User(null, tag, AuthProvider.KAKAO, tag, Role.USER))
    }

    /** [joinedCount] keeps the hand-maintained counter equal to the JOINED rows the test adds. */
    fun party(joinedCount: Int, args: PartyArgs = PartyArgs()): Post {
        val party = Post(args.start, args.finish, "제주", joinedCount, CAPACITY, PARTY_NAME)
        if (args.completed) party.complete()
        return bean<PostRepository>().save(party)
    }

    /** [acceptedAt] is the join time, which picks the successor when the host leaves. */
    fun member(
        party: Post, user: User, role: CompanionRole, status: MemberStatus, acceptedAt: Instant? = null,
    ): CompanionMember {
        val membership = CompanionMember(party, user, role, acceptedAt ?: Instant.now())
        when (status) {
            MemberStatus.LEFT -> membership.leave()
            MemberStatus.BANNED -> membership.ban()
            MemberStatus.JOINED -> Unit
        }
        return bean<CompanionMemberRepository>().save(membership)
    }

    fun application(
        party: Post, user: User, status: ApplicationStatus = ApplicationStatus.PENDING,
    ): CompanionApplication {
        val application = CompanionApplication.submit(party, user, null)
        when (status) {
            ApplicationStatus.ACCEPTED -> application.accept()
            ApplicationStatus.REJECTED -> application.reject()
            ApplicationStatus.CANCELLED -> application.cancel()
            ApplicationStatus.PENDING -> Unit
        }
        return bean<CompanionApplicationRepository>().save(application)
    }

    fun room(party: Post, participants: List<User>, messageFrom: User? = null): ChatRoom = tx.execute {
        val managed = bean<PostRepository>().findById(party.id).orElseThrow()
        val room = bean<ChatRoomRepository>().save(ChatRoom(post = managed))
        participants.forEach { bean<ChatParticipantRepository>().save(ChatParticipant(user = it, room = room)) }
        messageFrom?.let { bean<ChatMessageRepository>().save(ChatMessage(room = room, sender = it, body = "hi")) }
        room
    } ?: error("room not saved")

    /** Markers: one per (date, memo), day numbers counted from [start]'s KST date. */
    fun plan(owner: User, start: Instant, finish: Instant, markers: List<Pair<Instant, String?>>): Plan {
        val plan = bean<PlanRepository>().save(
            Plan("계획", start, finish, "제주", LAT, LNG, memo = PLAN_MEMO, owner = owner),
        )
        val firstDay = start.atZone(KST).toLocalDate()
        markers.forEachIndexed { idx, (date, memo) ->
            val day = java.time.temporal.ChronoUnit.DAYS.between(firstDay, date.atZone(KST).toLocalDate()).toInt() + 1
            bean<MarkerRepository>().save(Marker(LAT, LNG, date, day, idx, "장소$idx", memo = memo, plan = plan))
        }
        return plan
    }

    /** Links [plan] the way the party-info update does: the party gets its own copy. */
    fun linkPlan(party: Post, plan: Plan): CompanionPlan = tx.execute {
        val managedParty = bean<PostRepository>().findById(party.id).orElseThrow()
        val managedPlan = bean<PlanRepository>().findById(plan.id).orElseThrow()
        bean<CompanionPlanLinker>().copyInto(managedParty, managedPlan)
    } ?: error("party plan not saved")

    /** A post with a companion preference, a view count and a view log, so a party delete must clear them. */
    fun post(party: Post, author: User, isPlanPublic: Boolean? = null): Post {
        // Publishing opens recruitment, and the app never publishes a completed companion.
        val completed = party.status == PostStatus.COMPLETED
        party.publish(author, "모집", "같이 가요", isInstant = false)
        if (completed) party.complete()
        party.followPlan(
            bean<CompanionPlanRepository>().existsByPostLegacyPartyUuid(party.legacyPartyUuid), isPlanPublic,
        )
        val saved = bean<PostRepository>().save(party)
        // A real Gender name: the post lists (shared test DB) map it back to the enum.
        val preferences = bean<PreferenceRepository>()
        val preference = preferences.findAllByTypeAndNameIn(PreferenceType.GENDER, listOf(Gender.M.name)).firstOrNull()
            ?: preferences.save(Preference(PreferenceType.GENDER, Gender.M.name))
        bean<CompPreferenceRepository>().save(CompPreference(saved, preference))
        bean<PostViewCountRepository>().save(PostViewCount(saved.id, 1))
        bean<PostViewLogRepository>().save(PostViewLog(PostViewLogId(author.id, saved.id), Instant.now()))
        return saved
    }

    companion object {
        val KST: ZoneId = ZoneId.of("Asia/Seoul")
        val PARTY_START: Instant = ZonedDateTime.of(2027, 11, 1, 9, 0, 0, 0, KST).toInstant()
        val PARTY_FINISH: Instant = ZonedDateTime.of(2027, 11, 3, 18, 0, 0, 0, KST).toInstant()
        const val PARTY_NAME = "제주 동행"
        const val PLAN_MEMO = "내 메모"
        private const val TAG_LENGTH = 10
        private const val CAPACITY = 6
        private const val LAT = 33.4
        private const val LNG = 126.5

        fun kst(month: Int, day: Int): Instant = ZonedDateTime.of(2027, month, day, 12, 0, 0, 0, KST).toInstant()
    }
}
