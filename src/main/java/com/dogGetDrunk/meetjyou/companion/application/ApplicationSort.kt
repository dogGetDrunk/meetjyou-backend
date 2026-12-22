package com.dogGetDrunk.meetjyou.companion.application

import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort

/**
 * Application lists used to sort by the membership row's `joinedAt`, which held the application
 * time. Clients still send `sort=joinedAt`; it now means [CompanionApplication.appliedAt]. Every other
 * property passes through, so an unknown one still fails the way it did.
 */
object ApplicationSort {
    private const val OLD_APPLIED_AT_PROPERTY = "joinedAt"
    private const val APPLIED_AT_PROPERTY = "appliedAt"

    fun translate(pageable: Pageable): Pageable {
        if (pageable.sort.none { it.property == OLD_APPLIED_AT_PROPERTY }) return pageable
        val orders = pageable.sort.map { order ->
            if (order.property == OLD_APPLIED_AT_PROPERTY) order.withProperty(APPLIED_AT_PROPERTY) else order
        }.toList()
        return PageRequest.of(pageable.pageNumber, pageable.pageSize, Sort.by(orders))
    }
}
