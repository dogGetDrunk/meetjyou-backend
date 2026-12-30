package com.dogGetDrunk.meetjyou.convention

import org.jetbrains.kotlin.com.intellij.psi.PsiElement
import org.jetbrains.kotlin.com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.kotlin.psi.KtCallExpression
import org.jetbrains.kotlin.psi.KtDoWhileExpression
import org.jetbrains.kotlin.psi.KtExpression
import org.jetbrains.kotlin.psi.KtFile
import org.jetbrains.kotlin.psi.KtForExpression
import org.jetbrains.kotlin.psi.KtLambdaExpression
import org.jetbrains.kotlin.psi.KtNameReferenceExpression
import org.jetbrains.kotlin.psi.KtNamedFunction
import org.jetbrains.kotlin.psi.KtQualifiedExpression
import org.jetbrains.kotlin.psi.KtThisExpression
import org.jetbrains.kotlin.psi.KtWhileExpression

/**
 * Finds repository calls that run once per loop round: written in the loop, or reached through functions of
 * the same file. Names decide, not types: a repository is anything whose name ends in "Repository". Calls that
 * go through another file, and method references, are not seen.
 */
object RepositoryCallsInLoops {
    /** `path:line` of each call. An exception is `FileNameWithoutExtension.functionName`. */
    fun find(sources: List<SourceText>, exceptions: Set<String> = emptySet()): List<String> =
        sources.flatMap(::callsIn).filterNot { it.function in exceptions }.map { it.location }.distinct()

    fun unusedExceptions(sources: List<SourceText>, exceptions: Set<String>): Set<String> =
        exceptions - sources.flatMap(::callsIn).map { it.function }.toSet()

    private data class LoopCall(val location: String, val function: String)

    private fun callsIn(source: SourceText): List<LoopCall> {
        val file = KotlinSource.parse(source)
        val scan = FileScan(file)
        val fileName = source.path.substringAfterLast('/').substringBeforeLast('.')
        return scan.callsInLoops().map { call ->
            LoopCall(
                location = "${source.path}:${KotlinSource.lineOf(file, call.textRange.startOffset)}",
                function = "$fileName.${call.enclosingFunction()?.name}",
            )
        }
    }
}

private const val REPOSITORY_SUFFIX = "Repository"

private val LOOP_OPERATION = Regex(
    "(forEach|onEach|map|flatMap|filter|associate|group|partition|any|all|none|count|find|first|last|single|" +
        "fold|reduce|sum|max|min|sorted|distinct|takeWhile|dropWhile|removeIf|removeAll|retainAll|repeat|" +
        "generateSequence)(Indexed|NotNull|Not|OrNull|IsInstance|Last|By|With|To|Of|Descending|Values|Keys)*",
)

// Unqualified calls inside a repository extension that are not calls on the repository.
private val NOT_ON_RECEIVER = setOf(
    "let", "run", "also", "apply", "with", "takeIf", "takeUnless", "listOf", "setOf", "mapOf", "emptyList",
    "emptySet", "emptyMap", "buildList", "buildSet", "buildMap", "require", "check", "error", "maxOf", "minOf",
)

private class FileScan(file: KtFile) {
    private val calls = PsiTreeUtil.collectElementsOfType(file, KtCallExpression::class.java).toList()
    private val functions = PsiTreeUtil.collectElementsOfType(file, KtNamedFunction::class.java).toList()
    private val functionNames = functions.mapNotNull { it.name }.toSet()
    private val extensionNames = functions.filter { it.receiverTypeReference != null }.mapNotNull { it.name }.toSet()
    private val reachingRepository = namesReachingRepository()

    fun callsInLoops(): List<KtCallExpression> =
        calls.filter { (isRepositoryCall(it) || localCallee(it) in reachingRepository) && it.isInLoop() }

    private fun namesReachingRepository(): Set<String> {
        val callsByFunction = calls.groupBy { it.enclosingFunction()?.name }
        val reaching = callsByFunction.filterValues { it.any(::isRepositoryCall) }.keys.filterNotNull().toMutableSet()
        do {
            val callers = callsByFunction.filterValues { inside -> inside.any { localCallee(it) in reaching } }
            val grew = reaching.addAll(callers.keys.filterNotNull())
        } while (grew)
        return reaching
    }

    private fun isRepositoryCall(call: KtCallExpression): Boolean {
        val receiver = call.receiver()
        if (receiver != null && receiver !is KtThisExpression) {
            return receiver.lastName()?.endsWith(REPOSITORY_SUFFIX, ignoreCase = true) == true
        }
        return call.isInRepositoryExtension() && call.calleeName()?.let(::isRepositoryMethodName) == true
    }

    private fun isRepositoryMethodName(name: String): Boolean =
        name.first().isLowerCase() && name !in functionNames && name !in NOT_ON_RECEIVER &&
            !LOOP_OPERATION.matches(name)

    // A function of this file called on this object, or an extension function of this file on anything.
    private fun localCallee(call: KtCallExpression): String? {
        val name = call.calleeName()?.takeIf { it in functionNames } ?: return null
        val receiver = call.receiver()
        return name.takeIf { receiver == null || receiver is KtThisExpression || name in extensionNames }
    }
}

private fun KtCallExpression.calleeName(): String? =
    (calleeExpression as? KtNameReferenceExpression)?.getReferencedName()

private fun KtCallExpression.receiver(): KtExpression? =
    (parent as? KtQualifiedExpression)?.takeIf { it.selectorExpression == this }?.receiverExpression

private fun KtExpression.lastName(): String? = when (this) {
    is KtNameReferenceExpression -> getReferencedName()
    is KtQualifiedExpression -> selectorExpression?.lastName()
    else -> null
}

/** The named function a call belongs to; a local function counts as part of the one around it. */
private fun PsiElement.enclosingFunction(): KtNamedFunction? =
    generateSequence(parent) { it.parent }.filterIsInstance<KtNamedFunction>().lastOrNull()

private fun KtCallExpression.isInRepositoryExtension(): Boolean =
    enclosingFunction()?.receiverTypeReference?.text?.substringBefore('<')?.removeSuffix("?")
        ?.endsWith(REPOSITORY_SUFFIX) == true

private fun KtCallExpression.isInLoop(): Boolean =
    generateSequence<PsiElement>(this) { it.parent }.drop(1).any { parent ->
        when (parent) {
            is KtForExpression -> parent.body?.let { PsiTreeUtil.isAncestor(it, this, false) } == true
            is KtWhileExpression, is KtDoWhileExpression -> true
            is KtLambdaExpression -> parent.isLoopBody()
            else -> false
        }
    }

private fun KtLambdaExpression.isLoopBody(): Boolean {
    val call = PsiTreeUtil.getParentOfType(this, KtCallExpression::class.java) ?: return false
    val isArgument = call.valueArguments.any { it.getArgumentExpression() == this }
    return isArgument && call.calleeName()?.let(LOOP_OPERATION::matches) == true
}
