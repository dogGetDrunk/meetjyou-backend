package com.dogGetDrunk.meetjyou.notificationcenter.support

import com.dogGetDrunk.meetjyou.companion.application.CompanionApplication
import com.dogGetDrunk.meetjyou.companion.member.CompanionMember
import com.dogGetDrunk.meetjyou.companion.member.CompanionRole
import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import org.springframework.test.util.ReflectionTestUtils
import java.time.Instant

object NotificationCenterFixtures {

    /** A companion as the old party create leaves it: a hidden post. */
    fun party(name: String = "Test Party"): Post = Post(
        itinStart = Instant.now(),
        itinFinish = Instant.now().plusSeconds(86400),
        destination = "Seoul",
        joined = 1,
        capacity = 5,
        title = name,
    )

    /** Publishes [party]: from then on it is the visible post, the same object. */
    fun post(party: Post, author: User): Post =
        party.also { it.publish(author, "Test Post", "Test content", isInstant = false) }

    fun notice(title: String = "Notice Title", body: String = "Notice Body"): Notice =
        Notice(title = title, body = body)

    /** A PENDING application; [id] stands in for the database id unit tests never get. */
    fun pendingApplication(
        party: Post,
        user: User,
        note: String? = null,
        id: Long = 0,
        appliedAt: Instant = Instant.now(),
    ): CompanionApplication {
        val application = CompanionApplication.submit(party, user, note, appliedAt)
        ReflectionTestUtils.setField(application, "id", id)
        return application
    }

    fun memberCompanionMember(party: Post, user: User, joinedAt: Instant = Instant.now()): CompanionMember =
        CompanionMember.acceptedMember(party, user, joinedAt)

    fun hostCompanionMember(party: Post, host: User): CompanionMember =
        CompanionMember(party, host, CompanionRole.HOST)
}
