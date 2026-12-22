package com.dogGetDrunk.meetjyou.post

import com.dogGetDrunk.meetjyou.common.exception.business.InvalidInputException
import org.springframework.data.domain.Sort

/**
 * Lounge orders that are not a post property. Each has one fixed direction: a bare `sort=views` arrives as
 * ascending, so a requested direction cannot be told from a missing one.
 */
enum class NamedPostSort(val key: String) {
    VIEWS("views"),
    DEADLINE("deadline"),
    ;

    companion object {
        fun of(sort: Sort): NamedPostSort? {
            val orders = sort.toList()
            val named = entries.firstOrNull { entry -> orders.any { it.property == entry.key } } ?: return null
            if (orders.size > 1) {
                throw InvalidInputException(value = sort.toString(), message = "${named.key} must be the only sort.")
            }
            return named
        }
    }
}
