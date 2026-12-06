package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.userparty.UserParty

/** Who becomes host when the host leaves a party in progress (team decision 2026-12-02). */
object HostSuccession {
    /**
     * The member accepted first: the earliest `joinedAt` among JOINED members, set once when the
     * accepted application creates the membership. A tie goes to the smaller membership id, i.e. the
     * membership created first.
     */
    fun pick(remainingMembers: Collection<UserParty>): UserParty? =
        remainingMembers.minWithOrNull(compareBy<UserParty>({ it.joinedAt }, { it.id }))
}
