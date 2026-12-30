package com.dogGetDrunk.meetjyou.convention

object UniqueConstraintNames {
    @Suppress("UnusedParameter")
    fun unnamed(entities: Collection<Class<*>>): List<String> = emptyList()

    @Suppress("UnusedParameter")
    fun undeclared(
        names: Set<String>,
        entities: Collection<Class<*>>,
        mySqlOnly: Set<String> = emptySet(),
    ): List<String> = emptyList()
}
