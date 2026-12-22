package com.dogGetDrunk.meetjyou.companion.plan.support

import com.dogGetDrunk.meetjyou.companion.Party
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import io.mockk.mockk
import java.util.UUID

/**
 * An in-memory [CompanionPlanReader] for unit tests: [plans] by party uuid, empty by default. A fake, not
 * a stubbed mock: specs that call clearAllMocks() would wipe the stubs, and a relaxed mock answers
 * "which plan does this party have" with a mock plan instead of none.
 */
class FakeCompanionPlanReader : CompanionPlanReader(
    mockk(relaxed = true), mockk(relaxed = true), PlaceTestDoubles.regionCatalog(),
) {
    val plans = mutableMapOf<UUID, CompanionPlan>()

    fun link(party: Party): CompanionPlan {
        val plan = CompanionPlan("Plan", "Seoul", LAT, LNG, party = party)
        plans[party.uuid] = plan
        return plan
    }

    override fun find(partyUuid: UUID): CompanionPlan? = plans[partyUuid]

    override fun exists(partyUuid: UUID): Boolean = partyUuid in plans

    override fun planUuidsByPartyId(parties: Collection<Party>): Map<Long, UUID> =
        plansByPartyId(parties).mapValues { it.value.uuid }

    override fun plansByPartyId(parties: Collection<Party>): Map<Long, CompanionPlan> =
        parties.mapNotNull { party -> plans[party.uuid]?.let { party.id to it } }.toMap()

    private companion object {
        const val LAT = 37.5
        const val LNG = 127.0
    }
}

object CompanionPlanTestDoubles {
    fun noPlanReader(): FakeCompanionPlanReader = FakeCompanionPlanReader()
}
