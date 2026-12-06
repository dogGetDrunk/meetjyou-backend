package com.dogGetDrunk.meetjyou.notificationcenter.support

import com.dogGetDrunk.meetjyou.notice.Notice
import com.dogGetDrunk.meetjyou.party.Party
import com.dogGetDrunk.meetjyou.partyapplication.PartyApplication
import com.dogGetDrunk.meetjyou.post.Post
import com.dogGetDrunk.meetjyou.user.User
import com.dogGetDrunk.meetjyou.userparty.PartyRole
import com.dogGetDrunk.meetjyou.userparty.UserParty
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
    ): PartyApplication {
        val application = PartyApplication.submit(party, user, note, appliedAt)
        ReflectionTestUtils.setField(application, "id", id)
        return application
    }

    fun memberUserParty(party: Party, user: User, joinedAt: Instant = Instant.now()): UserParty =
        UserParty.acceptedMember(party, user, joinedAt)

    fun hostUserParty(party: Party, host: User): UserParty =
        UserParty(party, host, PartyRole.HOST)
}
