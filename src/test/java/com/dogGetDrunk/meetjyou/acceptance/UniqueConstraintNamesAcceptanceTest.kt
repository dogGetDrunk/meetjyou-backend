package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.convention.UniqueConstraintNames
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import jakarta.persistence.Column
import jakarta.persistence.Table
import jakarta.persistence.UniqueConstraint

@Table(uniqueConstraints = [UniqueConstraint(columnNames = ["a", "b"])])
private class UnnamedDefaultEntity

@Table(uniqueConstraints = [UniqueConstraint(name = "", columnNames = ["a"])])
private class UnnamedEmptyEntity

@Table(uniqueConstraints = [UniqueConstraint(name = "uk_valid", columnNames = ["a"])])
private class NamedConstraintEntity

@Table(
    uniqueConstraints = [
        UniqueConstraint(name = "uk_first", columnNames = ["a"]),
        UniqueConstraint(columnNames = ["b"]),
    ],
)
private class MixedConstraintEntity

private class WithoutTableEntity

@Table
private class EmptyConstraintsEntity

@Table
private class UniqueColumnOnlyEntity(
    @Column(unique = true)
    val token: String,
)

class UniqueConstraintNamesAcceptanceTest : BehaviorSpec({

    given("AC4 UniqueConstraintNames.unnamed") {
        `when`("an entity omits the constraint name") {
            then("AC4 reports its simple name") {
                UniqueConstraintNames.unnamed(listOf(UnnamedDefaultEntity::class.java)) shouldContainExactly
                    listOf("UnnamedDefaultEntity")
            }
        }

        `when`("an entity declares an empty constraint name") {
            then("AC4 reports its simple name") {
                UniqueConstraintNames.unnamed(listOf(UnnamedEmptyEntity::class.java)) shouldContainExactly
                    listOf("UnnamedEmptyEntity")
            }
        }

        `when`("an entity mixes one named and one unnamed constraint") {
            then("AC4 reports its simple name") {
                UniqueConstraintNames.unnamed(listOf(MixedConstraintEntity::class.java)) shouldContainExactly
                    listOf("MixedConstraintEntity")
            }
        }

        `when`("entities have named constraints, no table annotation, no constraints, or unique columns only") {
            then("AC4 reports nothing") {
                val allowed = listOf(
                    NamedConstraintEntity::class.java,
                    WithoutTableEntity::class.java,
                    EmptyConstraintsEntity::class.java,
                    UniqueColumnOnlyEntity::class.java,
                )

                UniqueConstraintNames.unnamed(allowed).shouldBeEmpty()
            }
        }

        `when`("valid and invalid entities are passed together") {
            then("AC4 reports only the offending entity simple names") {
                val mixed = listOf(
                    NamedConstraintEntity::class.java,
                    UnnamedDefaultEntity::class.java,
                    UniqueColumnOnlyEntity::class.java,
                    MixedConstraintEntity::class.java,
                )

                UniqueConstraintNames.unnamed(mixed) shouldContainExactlyInAnyOrder
                    listOf("UnnamedDefaultEntity", "MixedConstraintEntity")
            }
        }
    }

    given("AC4 UniqueConstraintNames.undeclared") {
        val entities = listOf(NamedConstraintEntity::class.java, MixedConstraintEntity::class.java)

        `when`("a mapped name is declared on an entity") {
            then("AC4 reports nothing") {
                UniqueConstraintNames.undeclared(setOf("uk_valid", "uk_first"), entities).shouldBeEmpty()
            }
        }

        `when`("a mapped name is absent from all entities and not in mySqlOnly") {
            then("AC4 reports the missing constraint name") {
                UniqueConstraintNames.undeclared(setOf("uk_missing"), entities) shouldContainExactly
                    listOf("uk_missing")
            }
        }

        `when`("a mapped name is absent from all entities but listed in mySqlOnly") {
            then("AC4 exempts it") {
                UniqueConstraintNames.undeclared(
                    names = setOf("uk_terms_active_type"),
                    entities = entities,
                    mySqlOnly = setOf("uk_terms_active_type"),
                ).shouldBeEmpty()
            }
        }

        `when`("declared, mySqlOnly, and missing names are mixed") {
            then("AC4 reports only the missing names") {
                val undeclared = UniqueConstraintNames.undeclared(
                    names = setOf("uk_valid", "uk_terms_active_type", "uk_ghost_one", "uk_ghost_two"),
                    entities = entities,
                    mySqlOnly = setOf("uk_terms_active_type"),
                )

                undeclared shouldContainExactlyInAnyOrder listOf("uk_ghost_one", "uk_ghost_two")
            }
        }

        `when`("names is empty") {
            then("AC4 reports nothing") {
                UniqueConstraintNames.undeclared(emptySet(), entities).shouldBeEmpty()
            }
        }
    }
})
