package com.dogGetDrunk.meetjyou.schema

data class ColumnWidth(val key: String, val width: Long)

/** Compares the string widths of the entity mapping with MySQL's. Keys are `table.column`. */
object ColumnWidths {
    // TEXT and JSON have no practical limit on MySQL; the H2 mapping only has to hold realistic payloads.
    private const val UNBOUNDED_FLOOR = 4000L

    fun mismatches(
        mapped: List<ColumnWidth>,
        mySqlBounded: Map<String, Long>,
        mySqlUnbounded: Set<String>,
    ): List<String> = mapped.mapNotNull { column ->
        val bounded = mySqlBounded[column.key]
        when {
            bounded != null && column.width != bounded -> "${column.key}: mapped ${column.width}, MySQL $bounded"
            column.key in mySqlUnbounded && column.width < UNBOUNDED_FLOOR ->
                "${column.key}: mapped ${column.width}, MySQL unbounded, needs $UNBOUNDED_FLOOR"
            else -> null
        }
    }
}
