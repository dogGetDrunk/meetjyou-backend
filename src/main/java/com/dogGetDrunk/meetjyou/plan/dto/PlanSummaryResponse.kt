package com.dogGetDrunk.meetjyou.plan.dto

import com.dogGetDrunk.meetjyou.plan.Plan
import java.time.Instant
import java.util.UUID

data class PlanSummaryResponse(
    val uuid: UUID,
    val title: String,
    val lastModifiedAt: Instant,
    val favorite: Boolean,
) {
    companion object {
        fun of(plan: Plan) = PlanSummaryResponse(
            uuid = plan.uuid,
            title = plan.title,
            lastModifiedAt = plan.updatedAt,
            favorite = plan.favorite,
        )
    }
}
