package com.dogGetDrunk.meetjyou.convention

import org.jetbrains.kotlin.lexer.KotlinLexer
import org.jetbrains.kotlin.lexer.KtTokens

/**
 * Finds comments written in Korean. One Korean word in an English sentence (a domain term) is fine; two in a
 * row, outside quotes, make a Korean phrase.
 */
object KoreanComments {
    // Not a separator and not Hangul, so a removed part never joins the words around it.
    private const val REMOVED = "\u0000"
    private const val HANGUL = "[\uAC00-\uD7A3]+"
    private val PHRASE = Regex("""$HANGUL(?:[\s/(),]+$HANGUL)+""")

    // A single quote next to a letter is an apostrophe (don't).
    private val QUOTED = Regex("""\"[^\"]*\"|`[^`]*`|(?<![A-Za-z])'[^']*'(?![A-Za-z])""")

    /** `path:line` of each comment line. An exception is an exact phrase, blanked out before the check. */
    fun find(sources: List<SourceText>, exceptions: Set<String> = emptySet()): List<String> =
        sources.flatMap { source -> linesIn(source, exceptions).map { "${source.path}:$it" } }

    // Tokens, not the syntax tree: the tree walk skips line comments at file level.
    private fun linesIn(source: SourceText, exceptions: Set<String>): List<Int> {
        val text = source.text
        val lexer = KotlinLexer().apply { start(text) }
        return generateSequence { lexer.tokenType?.let { type -> type to lexer.tokenStart to lexer.tokenText } }
            .onEach { lexer.advance() }
            .filter { (token, _) -> token.first in KtTokens.COMMENTS }
            .flatMap { (token, comment) ->
                val firstLine = text.lineNumberAt(token.second)
                comment.lineSequence().withIndex()
                    .filter { isKorean(it.value, exceptions) }
                    .map { firstLine + it.index }
            }
            .distinct()
            .toList()
    }

    private fun String.lineNumberAt(offset: Int): Int = substring(0, offset).count { it == '\n' } + 1

    // Longer phrases first: one may contain another.
    private fun isKorean(line: String, exceptions: Set<String>): Boolean {
        val masked = exceptions.sortedByDescending { it.length }
            .fold(line) { text, name -> text.replace(name, REMOVED) }
        return PHRASE.containsMatchIn(masked.replace(QUOTED, REMOVED))
    }
}
