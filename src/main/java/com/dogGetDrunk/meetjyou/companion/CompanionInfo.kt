package com.dogGetDrunk.meetjyou.companion

import java.time.Instant
import java.util.UUID

/** What a host decides about a companion, whichever route sent it. [planUuid] null means no plan. */
data class CompanionInfo(
    val capacity: Int,
    val itinStart: Instant,
    val itinFinish: Instant,
    val location: String,
    val regionCode: String?,
    val placeId: Long?,
    val tourContentId: String?,
    val planUuid: UUID?,
)
