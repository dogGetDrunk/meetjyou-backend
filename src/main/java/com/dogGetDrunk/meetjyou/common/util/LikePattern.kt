package com.dogGetDrunk.meetjyou.common.util

/** Builds `LIKE` patterns that take user text literally. Pair with `ESCAPE '!'`. */
object LikePattern {
    // Not a backslash: MySQL string literals and LIKE both consume those.
    const val ESCAPE = "!"

    // The escape character goes first, or it would escape the escapes added for the others.
    private val SPECIALS = listOf(ESCAPE, "%", "_")

    fun contains(text: String): String {
        val escaped = SPECIALS.fold(text) { acc, special -> acc.replace(special, "$ESCAPE$special") }
        return "%$escaped%"
    }
}
