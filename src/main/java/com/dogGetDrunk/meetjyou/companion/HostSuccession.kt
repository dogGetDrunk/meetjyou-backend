package com.dogGetDrunk.meetjyou.companion

import com.dogGetDrunk.meetjyou.companion.member.CompanionMember

/** Who becomes host when the host leaves a party in progress (team decision 2026-12-02). */
object HostSuccession {
    /**
     * The member accepted first: the earliest `joinedAt` among JOINED members, set once when the
     * accepted application creates the membership. A tie goes to the smaller membership id, i.e. the
     * membership created first.
     */
    fun pick(remainingMembers: Collection<CompanionMember>): CompanionMember? =
        remainingMembers.minWithOrNull(compareBy<CompanionMember>({ it.joinedAt }, { it.id }))
}
