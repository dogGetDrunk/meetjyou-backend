package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.convention.RepositoryCallsInLoops
import com.dogGetDrunk.meetjyou.convention.SourceText
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe

// The project's line reference check reads this file too, so no literal joins a file name and a line.
private fun at(path: String, line: Int): String = "$path:$line"

class RepositoryCallsInLoopsAcceptanceTest : BehaviorSpec({

    given("AC8 direct repository calls inside loop constructs") {
        `when`("a repository is called inside for, while, do-while, and repeat loops") {
            then("AC8 reports the path and line in each loop body") {
                val source = SourceText(
                    "LoopSamples.kt",
                    """
                    package sample
                    class LoopSamples(private val userRepository: UserRepository) {
                        fun forLoop(ids: List<Long>) {
                            for (id in ids) {
                                userRepository.findById(id)
                            }
                        }
                        fun whileLoop(cond: Boolean, id: Long) {
                            while (cond) {
                                userRepository.findById(id)
                            }
                        }
                        fun doWhileLoop(cond: Boolean, id: Long) {
                            do {
                                userRepository.findById(id)
                            } while (cond)
                        }
                        fun repeatLoop(id: Long) {
                            repeat(3) {
                                userRepository.findById(id)
                            }
                        }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("LoopSamples.kt", 5),
                    at("LoopSamples.kt", 10),
                    at("LoopSamples.kt", 15),
                    at("LoopSamples.kt", 20),
                )
            }
        }

        `when`("a repository is called inside collection operations and their variants") {
            listOf(
                "forEach" to "ids.forEach { userRepository.findById(it) }",
                "onEach" to "ids.onEach { userRepository.findById(it) }",
                "map" to "ids.map { userRepository.findById(it) }",
                "flatMap" to "ids.flatMap { userRepository.findAllById(listOf(it)) }",
                "filter" to "ids.filter { userRepository.existsById(it) }",
                "associate" to "ids.associate { it to userRepository.findById(it) }",
                "groupBy" to "ids.groupBy { userRepository.findById(it) }",
                "partition" to "ids.partition { userRepository.existsById(it) }",
                "any" to "ids.any { userRepository.existsById(it) }",
                "all" to "ids.all { userRepository.existsById(it) }",
                "none" to "ids.none { userRepository.existsById(it) }",
                "count" to "ids.count { userRepository.existsById(it) }",
                "find" to "ids.find { userRepository.existsById(it) }",
                "first" to "ids.first { userRepository.existsById(it) }",
                "last" to "ids.last { userRepository.existsById(it) }",
                "single" to "ids.single { userRepository.existsById(it) }",
                "fold" to "ids.fold(0) { acc, it -> acc + userRepository.countBy(it) }",
                "reduce" to "ids.reduce { acc, it -> userRepository.pick(acc, it) }",
                "sumOf" to "ids.sumOf { userRepository.countBy(it) }",
                "maxOf" to "ids.maxOf { userRepository.countBy(it) }",
                "minOf" to "ids.minOf { userRepository.countBy(it) }",
                "sortedBy" to "ids.sortedBy { userRepository.countBy(it) }",
                "distinctBy" to "ids.distinctBy { userRepository.findById(it) }",
                "takeWhile" to "ids.takeWhile { userRepository.existsById(it) }",
                "dropWhile" to "ids.dropWhile { userRepository.existsById(it) }",
                "removeIf" to "ids.toMutableList().removeIf { userRepository.existsById(it) }",
                "generateSequence" to "generateSequence { userRepository.findFirst() }",
                "forEachIndexed" to "ids.forEachIndexed { _, it -> userRepository.findById(it) }",
                "mapNotNull" to "ids.mapNotNull { userRepository.findById(it) }",
                "firstOrNull" to "ids.firstOrNull { userRepository.existsById(it) }",
                "associateBy" to "ids.associateBy { userRepository.findById(it) }",
                "associateWith" to "ids.associateWith { userRepository.findById(it) }",
                "mapTo" to "ids.mapTo(mutableListOf()) { userRepository.findById(it) }",
            ).forEach { (operation, body) ->
                then("AC8 flags $operation") {
                    val source = SourceText(
                        "Op.kt",
                        """
                        package sample
                        class Op(private val userRepository: UserRepository) {
                            fun run(ids: List<Long>) {
                                $body
                            }
                        }
                        """.trimIndent(),
                    )

                    RepositoryCallsInLoops.find(listOf(source)) shouldContainExactly listOf(at("Op.kt", 4))
                }
            }
        }
    }

    given("AC8 non-loop and non-repository calls") {
        `when`("the call is in a for range expression, outside loops, or on another receiver") {
            then("AC8 reports nothing") {
                val source = SourceText(
                    "Allowed.kt",
                    """
                    package sample
                    class Allowed(private val userRepository: UserRepository, private val helper: Helper) {
                        fun run(ids: List<Long>) {
                            userRepository.findAll()
                            for (user in userRepository.findAll()) {
                                helper.process(user)
                            }
                            ids.forEach { helper.save(it) }
                        }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)).shouldBeEmpty()
            }
        }
    }

    given("AC8 extension functions on a Repository receiver") {
        `when`("a loop makes an unqualified or explicit this call inside a Repository extension") {
            then("AC8 flags both calls") {
                val source = SourceText(
                    "RepoExt.kt",
                    """
                    package sample
                    fun UserRepository.loadAll(ids: List<Long>) {
                        ids.forEach { findById(it) }
                        ids.forEach { this.findById(it) }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("RepoExt.kt", 3),
                    at("RepoExt.kt", 4),
                )
            }
        }

        `when`("a loop there calls only a scope function or a clean same-file helper") {
            then("AC8 reports nothing") {
                val source = SourceText(
                    "RepoExtClean.kt",
                    """
                    package sample
                    fun UserRepository.formatAll(ids: List<Long>): List<String> =
                        ids.map { id -> id.let { format(it) } }

                    private fun format(id: Long): String = id.toString()
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)).shouldBeEmpty()
            }
        }
    }

    given("AC8 same-file helper calls") {
        `when`("a loop calls a helper that directly or transitively calls a repository") {
            then("AC8 reports the call site in the loop") {
                val source = SourceText(
                    "Helpers.kt",
                    """
                    package sample
                    class Helpers(private val userRepository: UserRepository) {
                        fun run(ids: List<Long>) {
                            ids.forEach { directHelper(it) }
                            ids.forEach { outerHelper(it) }
                            ids.forEach { cleanHelper(it) }
                        }
                        private fun directHelper(id: Long) = userRepository.findById(id)
                        private fun outerHelper(id: Long) = directHelper(id)
                        private fun cleanHelper(id: Long) = id.toString()
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactlyInAnyOrder listOf(
                    at("Helpers.kt", 4),
                    at("Helpers.kt", 5),
                )
            }
        }

        `when`("same-file helpers recurse mutually and reach a repository") {
            then("AC8 terminates and reports the loop call site") {
                val source = SourceText(
                    "Recursive.kt",
                    """
                    package sample
                    class Recursive(private val userRepository: UserRepository) {
                        fun run(ids: List<Long>) {
                            ids.forEach { first(it) }
                        }
                        private fun first(id: Long) { second(id) }
                        private fun second(id: Long) {
                            userRepository.findById(id)
                            first(id)
                        }
                    }
                    """.trimIndent(),
                )

                RepositoryCallsInLoops.find(listOf(source)) shouldContainExactly listOf(at("Recursive.kt", 4))
            }
        }
    }

    given("AC8 exceptions and unusedExceptions") {
        val source = SourceText(
            "Batch.kt",
            """
            package sample
            class Batch(private val userRepository: UserRepository) {
                fun allowed(ids: List<Long>) {
                    ids.forEach { userRepository.findById(it) }
                }
                fun forbidden(ids: List<Long>) {
                    ids.forEach { userRepository.findById(it) }
                }
            }
            """.trimIndent(),
        )

        `when`("an exception matches a real violation and another matches nothing") {
            then("AC8 suppresses only the matched function and reports the unused exception") {
                val exceptions = setOf("Batch.allowed", "Batch.stale")

                RepositoryCallsInLoops.find(listOf(source), exceptions) shouldContainExactly
                    listOf(at("Batch.kt", 7))
                RepositoryCallsInLoops.unusedExceptions(listOf(source), exceptions) shouldBe setOf("Batch.stale")
            }
        }

        `when`("all exceptions match violations") {
            then("AC8 returns an empty unusedExceptions set") {
                val exceptions = setOf("Batch.allowed")

                RepositoryCallsInLoops.unusedExceptions(listOf(source), exceptions) shouldBe emptySet<String>()
            }
        }

        `when`("sources are empty") {
            then("AC8 returns no findings and marks every exception unused") {
                val exceptions = setOf("Batch.allowed")

                RepositoryCallsInLoops.find(emptyList(), exceptions).shouldBeEmpty()
                RepositoryCallsInLoops.unusedExceptions(emptyList(), exceptions) shouldBe exceptions
            }
        }
    }
})
