package com.dogGetDrunk.meetjyou.notificationcenter.support

import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import org.springframework.test.util.ReflectionTestUtils
import java.time.Instant

object NotificationCenterFixtures {

    fun party(name: String = "Test Party"): Party = Party(
        itinStart = Instant.now(),
        itinFinish = Instant.now().plusSeconds(86400),
        destination = "Seoul",
        joined = 1,
        capacity = 5,
        name = name,
    )

    fun post(party: Party, author: User): Post = Post(
        party = party,
        isInstant = false,
        title = "Test Post",
        content = "Test content",
    ).also { it.author = author }

    fun notice(title: String = "Notice Title", body: String = "Notice Body"): Notice =
        Notice(title = title, body = body)

    /** A PENDING application; [id] stands in for the database id unit tests never get. */
    fun pendingApplication(
        party: Party,
        user: User,
        note: String? = null,
        id: Long = 0,
        appliedAt: Instant = Instant.now(),
    ): CompanionApplication {
        val application = CompanionApplication.submit(party, user, note, appliedAt)
        ReflectionTestUtils.setField(application, "id", id)
        return application
    }

    fun memberCompanionMember(party: Party, user: User, joinedAt: Instant = Instant.now()): CompanionMember =
        CompanionMember.acceptedMember(party, user, joinedAt)

    fun hostCompanionMember(party: Party, host: User): CompanionMember =
        CompanionMember(party, host, CompanionRole.HOST)
}
