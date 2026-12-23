package com.dogGetDrunk.meetjyou.acceptance.stability

import com.dogGetDrunk.meetjyou.acceptance.stability.support.StoredRows
import com.dogGetDrunk.meetjyou.acceptance.stability.support.TestApps
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.longs.shouldBeGreaterThan
import io.kotest.matchers.shouldBe

/**
 * Contexts on the default test settings do not share a database, so closing one, which drops its
 * tables, reaches no other context (AC1, AC2, AC3).
 */
class ContextDatabaseAcceptanceTest : BehaviorSpec({

    given("AC1 기본 설정의 컨텍스트 2개") {
        listOf("먼저 뜬", "나중에 뜬").forEachIndexed { closedIndex, label ->
            then("AC1 $label 컨텍스트를 닫아도 남은 쪽의 테이블과 행이 그대로다") {
                TestApps.app().use { first ->
                    TestApps.app().use { second ->
                        val contexts = listOf(first, second)
                        val closed = contexts[closedIndex]
                        val survivor = StoredRows((contexts - closed).single())
                        val row = survivor.save()
                        val regions = survivor.regionCount()

                        closed.close()

                        survivor.has(row) shouldBe true
                        survivor.regionCount() shouldBe regions
                        survivor.has(survivor.save()) shouldBe true
                    }
                }
            }
        }
    }

    given("AC2 기본 설정의 컨텍스트 2개 중 하나에 저장한 행") {
        then("AC2 어느 쪽에서 저장해도 다른 컨텍스트에는 없다") {
            TestApps.app().use { first ->
                TestApps.app().use { second ->
                    val firstRows = StoredRows(first)
                    val secondRows = StoredRows(second)
                    val fromFirst = firstRows.save()
                    val fromSecond = secondRows.save()

                    firstRows.has(fromFirst) shouldBe true
                    secondRows.has(fromSecond) shouldBe true
                    secondRows.has(fromFirst) shouldBe false
                    firstRows.has(fromSecond) shouldBe false
                }
            }
        }
    }

    given("AC3 닫힌 컨텍스트와 같은 설정") {
        then("AC3 다시 띄우면 새 DB에 테이블과 초기 지역 데이터가 채워진다") {
            val (oldRow, seededRegions) = TestApps.app().use { context ->
                val rows = StoredRows(context)
                rows.save() to rows.regionCount()
            }

            TestApps.app().use { context ->
                val rows = StoredRows(context)

                seededRegions shouldBeGreaterThan 0L
                rows.regionCount() shouldBe seededRegions
                rows.regionNames("00", "11") shouldContainExactlyInAnyOrder listOf("미지정", "서울특별시")
                rows.has(oldRow) shouldBe false
                rows.has(rows.save()) shouldBe true
            }
        }
    }
})
