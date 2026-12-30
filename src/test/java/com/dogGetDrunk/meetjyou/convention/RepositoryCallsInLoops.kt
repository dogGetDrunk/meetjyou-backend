package com.dogGetDrunk.meetjyou.convention

object RepositoryCallsInLoops {
    @Suppress("UnusedParameter")
    fun find(sources: List<SourceText>, exceptions: Set<String> = emptySet()): List<String> = emptyList()

    @Suppress("UnusedParameter")
    fun unusedExceptions(sources: List<SourceText>, exceptions: Set<String>): Set<String> = emptySet()
}
