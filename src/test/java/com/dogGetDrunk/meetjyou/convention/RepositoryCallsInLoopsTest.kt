package com.dogGetDrunk.meetjyou.convention

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe

private const val SAMPLE_PATH = "a/Sample.kt"

class RepositoryCallsInLoopsTest : BehaviorSpec({

    fun linesOf(code: String): List<String> =
        RepositoryCallsInLoops.find(listOf(SourceText(SAMPLE_PATH, code.trimIndent())))

    given("반복문 안의 리포지토리 호출") {
        mapOf(
            "for 본문" to "fun f() {\n for (x in xs) { userRepository.find(x) }\n}",
            "while 조건" to "fun f() {\n while (userRepository.next()) { go() }\n}",
            "do 본문" to "fun f() {\n do { this.userRepository.next() } while (more)\n}",
            "컬렉션 람다" to "fun f() {\n xs.mapNotNull { userRepository.find(it) }\n}",
            "람다 속 스코프 함수" to "fun f() {\n xs.forEach { x -> x.let { userRepository.find(it) } }\n}",
        ).forEach { (name, code) ->
            then("$name 를 찾는다") { linesOf(code) shouldBe listOf("$SAMPLE_PATH:2") }
        }
        then("같은 파일의 함수를 두 번 거친 호출도 부른 줄로 찾는다") {
            linesOf(
                """
                fun f() {
                    xs.forEach { one(it) }
                }
                private fun one(x: X) = two(x)
                private fun two(x: X) = userRepository.find(x)
                """,
            ) shouldBe listOf("$SAMPLE_PATH:2")
        }
        then("리포지토리 확장 함수 안의 자기 호출을 찾는다") {
            linesOf("fun UserRepository.f() {\n repeat(3) { findNext(it) }\n}") shouldBe listOf("$SAMPLE_PATH:2")
        }
    }

    given("반복되지 않는 호출") {
        mapOf(
            "for 범위" to "fun f() { for (x in userRepository.findAll()) { go(x) } }",
            "반복문 밖" to "fun f() { val m = userRepository.findAll().map { it.id } }",
            "스코프 함수" to "fun f() { x?.let { userRepository.find(it) } }",
            "주석과 문자열" to "fun f() { xs.forEach { go(\"userRepository.find(x)\") /* userRepository.find(x) */ } }",
        ).forEach { (name, code) ->
            then("$name 는 찾지 않는다") { linesOf(code) shouldBe emptyList() }
        }
    }

    given("예외 목록") {
        val source = SourceText(SAMPLE_PATH, "fun f() { for (x in xs) { userRepository.find(x) } }")
        then("적힌 함수는 빼고, 맞는 호출이 없는 항목은 알려 준다") {
            RepositoryCallsInLoops.find(listOf(source), setOf("Sample.f")) shouldBe emptyList()
            RepositoryCallsInLoops.unusedExceptions(listOf(source), setOf("Sample.f", "Sample.g")) shouldBe
                setOf("Sample.g")
        }
    }
})
