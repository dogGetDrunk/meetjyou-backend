package com.dogGetDrunk.meetjyou.companion.plan.support

import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlan
import com.dogGetDrunk.meetjyou.companion.plan.CompanionPlanReader
import com.dogGetDrunk.meetjyou.place.support.PlaceTestDoubles
import com.dogGetDrunk.meetjyou.post.Post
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

    fun link(post: Post): CompanionPlan {
        val plan = CompanionPlan("Plan", "Seoul", LAT, LNG, post = post)
        plans[post.legacyPartyUuid] = plan
        return plan
    }

    override fun find(partyUuid: UUID): CompanionPlan? = plans[partyUuid]

    override fun exists(partyUuid: UUID): Boolean = partyUuid in plans

    override fun planUuidsByPostId(parties: Collection<Post>): Map<Long, UUID> =
        plansByPostId(parties).mapValues { it.value.uuid }

    override fun plansByPostId(parties: Collection<Post>): Map<Long, CompanionPlan> =
        parties.mapNotNull { post -> plans[post.legacyPartyUuid]?.let { post.id to it } }.toMap()

    private companion object {
        const val LAT = 37.5
        const val LNG = 127.0
    }
}

object CompanionPlanTestDoubles {
    fun noPlanReader(): FakeCompanionPlanReader = FakeCompanionPlanReader()
}
