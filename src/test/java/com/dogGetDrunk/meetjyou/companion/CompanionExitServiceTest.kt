package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.common.exception.business.ConcurrentRequestConflictException
import com.dogGetDrunk.meetjyou.common.util.CurrentUserProvider
import com.dogGetDrunk.meetjyou.companion.application.ApplicationStatus
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplicationRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionMemberRepository
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.MemberStatus
import com.dogGetDrunk.meetjyou.notificationcenter.support.NotificationCenterFixtures
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.post.PostRepository
import com.dogGetDrunk.meetjyou.user.support.UserFixtures
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.IsolationMode
import io.kotest.core.spec.style.BehaviorSpec
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

/**
 * AT-006-U: the withdrawal's own decisions on what it locked. A JOINED membership in a party it did
 * not lock (approved after its snapshot) → 409 before any write; a party whose membership is no longer
 * JOINED (banned meanwhile) is left out; pending requests are deleted in one statement.
 */
class CompanionExitServiceTest : BehaviorSpec() {
    private val postRepository = mockk<PostRepository>(relaxed = true)
    private val companionMemberRepository = mockk<CompanionMemberRepository>(relaxed = true)
    private val companionApplicationRepository = mockk<CompanionApplicationRepository>(relaxed = true)
    private val processor = mockk<CompanionExitProcessor>(relaxed = true)
    private val events = mockk<CompanionExitEvents>(relaxed = true)
    private val sut = CompanionExitService(
        postRepository, companionMemberRepository, companionApplicationRepository, processor, events,
        mockk<CurrentUserProvider>(relaxed = true),
    )

    // A fresh instance (and fresh mocks) per leaf; each leaf makes its own call.
    override fun isolationMode() = IsolationMode.InstancePerLeaf

    private fun partyWithId(id: Long): Post {
        val post = NotificationCenterFixtures.party()
        Post::class.java.getDeclaredField("id").apply { isAccessible = true }.setLong(post, id)
        return post
    }

    init {
        val user = UserFixtures.user()
        val locked = partyWithId(1)
        val approvedLater = partyWithId(2)

        given("스냅샷 뒤에 승인되어 잠그지 않은 파티에 JOINED 멤버십이 보이면") {
            every {
                companionMemberRepository.findPostIdsByUserIdAndMemberStatus(user.id, MemberStatus.JOINED)
            } returns listOf(1L)
            every { postRepository.lockAllByIdIn(listOf(1L)) } returns listOf(locked)
            every { companionMemberRepository.lockAllByUserIdAndMemberStatusIn(user.id, any()) } returns listOf(
                CompanionMember(locked, user, CompanionRole.MEMBER),
                CompanionMember(approvedLater, user, CompanionRole.MEMBER),
            )

            `when`("회원 탈퇴가 파티를 나가면") {
                then("409로 실패하고 아무것도 쓰지 않는다") {
                    shouldThrow<ConcurrentRequestConflictException> { sut.exitAllParties(user) }
                    verify(exactly = 0) { companionApplicationRepository.deleteAllByIdIn(any()) }
                    verify(exactly = 0) { processor.exit(any(), any(), any()) }
                }
            }
        }

        given("잠근 파티의 내 멤버십이 그 사이 JOINED가 아니게 되고(강퇴) 다른 파티에 대기 신청만 남았으면") {
            val pending = NotificationCenterFixtures.pendingApplication(approvedLater, user, id = 9)
            every {
                companionMemberRepository.findPostIdsByUserIdAndMemberStatus(user.id, MemberStatus.JOINED)
            } returns listOf(1L)
            every { postRepository.lockAllByIdIn(listOf(1L)) } returns listOf(locked)
            // The locked read asks for JOINED rows only, so the banned membership is not among them.
            every {
                companionMemberRepository.lockAllByUserIdAndMemberStatusIn(user.id, listOf(MemberStatus.JOINED))
            } returns emptyList()
            every {
                companionApplicationRepository.lockAllByApplicantIdAndStatus(user.id, ApplicationStatus.PENDING)
            } returns listOf(pending)

            `when`("회원 탈퇴가 파티를 나가면") {
                then("대기 신청은 한 번에 지우고, 나갈 파티는 없다") {
                    sut.exitAllParties(user)
                    verify(exactly = 1) { companionApplicationRepository.deleteAllByIdIn(listOf(9L)) }
                    verify(exactly = 1) { processor.exit(user, emptyList(), any()) }
                }
            }
        }
    }
}
