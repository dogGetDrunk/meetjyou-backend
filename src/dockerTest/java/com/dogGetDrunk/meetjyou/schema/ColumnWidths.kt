package com.dogGetDrunk.meetjyou.schema

data class ColumnWidth(val key: String, val width: Long)

object ColumnWidths {
    @Suppress("UnusedParameter")
    fun mismatches(
        mapped: List<ColumnWidth>,
        mySqlBounded: Map<String, Long>,
        mySqlUnbounded: Set<String>,
    ): List<String> = emptyList()
}
