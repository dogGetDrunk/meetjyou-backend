package com.dogGetDrunk.meetjyou.party

import com.dogGetDrunk.meetjyou.userparty.UserParty

/** Who becomes host when the host leaves a party in progress (team decision 2026-12-02). */
object HostSuccession {
    /**
     * The member accepted first: the earliest `statusChangedAt` among JOINED members, which
     * `UserParty.approve()` stamps and nothing changes while the member stays JOINED. A tie goes to
     * the smaller membership id, i.e. the earlier application (intent approval 2026-12-03).
     */
    fun pick(remainingMembers: Collection<UserParty>): UserParty? =
        remainingMembers.minWithOrNull(compareBy<UserParty>({ it.statusChangedAt }, { it.id }))
}
