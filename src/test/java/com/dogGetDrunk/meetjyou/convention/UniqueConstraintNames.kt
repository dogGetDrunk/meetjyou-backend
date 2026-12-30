package com.dogGetDrunk.meetjyou.convention

import jakarta.persistence.Table

/** Checks the names of `@Table(uniqueConstraints)`: a lost race is mapped to its error code by that name. */
object UniqueConstraintNames {
    /** Simple names of the entities that declare a unique constraint without a name. */
    fun unnamed(entities: Collection<Class<*>>): List<String> =
        entities.filter { entity -> namesOn(entity).any { it.isBlank() } }.map { it.simpleName }

    /** The [names] no entity declares, without those that exist on MySQL only. */
    fun undeclared(
        names: Set<String>,
        entities: Collection<Class<*>>,
        mySqlOnly: Set<String> = emptySet(),
    ): List<String> = (names - entities.flatMap(::namesOn).toSet() - mySqlOnly).toList()

    private fun namesOn(entity: Class<*>): List<String> =
        entity.getAnnotation(Table::class.java)?.uniqueConstraints.orEmpty().map { it.name }
}
