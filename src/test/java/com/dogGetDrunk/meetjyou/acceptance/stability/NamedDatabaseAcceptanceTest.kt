package com.dogGetDrunk.meetjyou.acceptance.stability

import com.dogGetDrunk.meetjyou.acceptance.stability.support.BareApp
import com.dogGetDrunk.meetjyou.acceptance.stability.support.BrokenApp
import com.dogGetDrunk.meetjyou.acceptance.stability.support.BrokenInitializer
import com.dogGetDrunk.meetjyou.acceptance.stability.support.StoredRows
import com.dogGetDrunk.meetjyou.acceptance.stability.support.TestApps
import com.dogGetDrunk.meetjyou.acceptance.stability.support.causes
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import java.util.UUID

private const val H2_MEMORY = "jdbc:h2:mem:"
private const val H2_OPTIONS = ";MODE=MySQL;DB_CLOSE_DELAY=-1;NON_KEYWORDS=USER,VALUE"

// Never connected to: the bare application has no data source.
private const val MYSQL_URL = "jdbc:mysql://localhost/acceptance_shared"

// Makes the second context a different configuration from the first.
private val OTHER_CONFIGURATION = "acceptance.variant" to "second"

/**
 * Two live contexts on one named H2 database would drop each other's tables on close, so the second one
 * must not start (AC13). The main path runs the whole application; the rules on names and on failed
 * starts run an empty one, to which the same start-up check applies.
 */
class NamedDatabaseAcceptanceTest : BehaviorSpec({

    given("AC13 이름을 정한 H2 DB를 쓰는 살아 있는 앱") {
        then("AC13 설정이 다른 두 번째 컨텍스트는 DB 이름을 알리며 기동에 실패하고 첫 번째의 데이터는 그대로다") {
            val name = newName()
            TestApps.app(TestApps.DATABASE_URL to urlOf(name)).use { first ->
                val rows = StoredRows(first)
                val row = rows.save()

                val failure = shouldThrowAny {
                    TestApps.app(TestApps.DATABASE_URL to urlOf(name), OTHER_CONFIGURATION).close()
                }

                conflictMessage(failure) shouldContain "$H2_MEMORY$name"
                rows.has(row) shouldBe true
            }
        }

        then("AC13 첫 번째가 닫힌 뒤에는 두 번째 컨텍스트가 뜨고 테이블을 쓴다") {
            val name = newName()
            TestApps.app(TestApps.DATABASE_URL to urlOf(name)).close()

            TestApps.app(TestApps.DATABASE_URL to urlOf(name), OTHER_CONFIGURATION).use { second ->
                val rows = StoredRows(second)

                rows.regionCount() shouldBeGreaterThan 0L
                rows.has(rows.save()) shouldBe true
            }
        }
    }

    given("AC13 거절된 기동") {
        then("AC13 거절된 기동 뒤에도 첫 번째가 이름을 쥐고 있어 다음 기동도 실패한다") {
            val name = newName()
            TestApps.bare(urlOf(name)).use {
                repeat(2) {
                    val failure = shouldThrowAny { TestApps.bare(urlOf(name)).close() }

                    conflictMessage(failure) shouldContain "$H2_MEMORY$name"
                }
            }
        }

        then("AC13 거절된 컨텍스트는 이름을 쥐지 않아 첫 번째가 닫히면 새 컨텍스트가 뜬다") {
            val name = newName()
            TestApps.bare(urlOf(name)).use {
                shouldThrowAny { TestApps.bare(urlOf(name)).close() }
            }

            TestApps.bare(urlOf(name)).use { it.isActive shouldBe true }
        }
    }

    given("AC13 DB 이름 비교") {
        then("AC13 세미콜론 뒤 옵션이 달라도 이름이 같으면 실패한다") {
            val name = newName()
            TestApps.bare(urlOf(name)).use {
                val failure = shouldThrowAny { TestApps.bare("$H2_MEMORY$name").close() }

                conflictMessage(failure) shouldContain "$H2_MEMORY$name"
            }
        }

        listOf(
            "대소문자만 다른 이름" to { newName().let { urlOf(it.lowercase()) to urlOf(it.uppercase()) } },
            "이름 없는 H2 주소" to { H2_MEMORY to H2_MEMORY },
            "H2 메모리 DB가 아닌 같은 주소" to { MYSQL_URL to MYSQL_URL },
        ).forEach { (label, urls) ->
            then("AC13 $label 는 함께 떠도 된다") {
                val (firstUrl, secondUrl) = urls()
                TestApps.bare(firstUrl).use { first ->
                    TestApps.bare(secondUrl).use { second ->
                        first.isActive shouldBe true
                        second.isActive shouldBe true
                    }
                }
            }
        }
    }

    given("AC13 이름을 정한 컨텍스트가 다른 이유로 기동에 실패함") {
        then("AC13 빈을 만들다 기동에 실패한 컨텍스트는 이름을 놓는다") {
            val name = newName()
            val failure = shouldThrowAny { TestApps.bare(urlOf(name), BrokenApp::class.java).close() }
            messagesOf(failure) shouldContain BrokenApp.REASON

            TestApps.bare(urlOf(name)).use { it.isActive shouldBe true }
        }

        then("AC13 초기화 단계에서 기동에 실패한 컨텍스트는 이름을 놓는다") {
            val name = newName()
            val failure = shouldThrowAny {
                TestApps.bare(urlOf(name), BareApp::class.java, listOf(BrokenInitializer)).close()
            }
            messagesOf(failure) shouldContain BrokenInitializer.REASON

            TestApps.bare(urlOf(name)).use { it.isActive shouldBe true }
        }
    }
})

/** A name no other test uses. The letters matter: a name of digits alone has no upper case. */
private fun newName(): String = "acceptance_${UUID.randomUUID().toString().replace("-", "")}"

private fun urlOf(name: String): String = "$H2_MEMORY$name$H2_OPTIONS"

private fun conflictMessage(failure: Throwable): String =
    failure.causes().filterIsInstance<IllegalStateException>().joinToString("\n") { it.message.orEmpty() }

private fun messagesOf(failure: Throwable): String =
    failure.causes().joinToString("\n") { it.message.orEmpty() }
