package com.dogGetDrunk.meetjyou.acceptance

import com.dogGetDrunk.meetjyou.schema.ColumnWidth
import com.dogGetDrunk.meetjyou.schema.ColumnWidths
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldStartWith

class ColumnWidthAcceptanceTest : BehaviorSpec({

    given("AC2 bounded MySQL string columns") {
        `when`("mapped width equals MySQL width") {
            then("AC2 reports no mismatch") {
                val mapped = listOf(ColumnWidth("user.nickname", 10L), ColumnWidth("notice.title", 50L))
                val mySqlBounded = mapOf("user.nickname" to 10L, "notice.title" to 50L)

                ColumnWidths.mismatches(mapped, mySqlBounded, emptySet()).shouldBeEmpty()
            }
        }

        `when`("mapped width is narrower than MySQL width by one") {
            then("AC2 reports table.column and both widths") {
                val mapped = listOf(ColumnWidth("notice.title", 49L))
                val mySqlBounded = mapOf("notice.title" to 50L)

                val mismatches = ColumnWidths.mismatches(mapped, mySqlBounded, emptySet())
                mismatches.shouldHaveSize(1)
                mismatches.single() shouldStartWith "notice.title"
                mismatches.single() shouldContain "49"
                mismatches.single() shouldContain "50"
            }
        }

        `when`("mapped width is wider than MySQL width by one") {
            then("AC2 reports table.column and both widths") {
                val mapped = listOf(ColumnWidth("user.nickname", 11L))
                val mySqlBounded = mapOf("user.nickname" to 10L)

                val mismatches = ColumnWidths.mismatches(mapped, mySqlBounded, emptySet())
                mismatches.shouldHaveSize(1)
                mismatches.single() shouldStartWith "user.nickname"
                mismatches.single() shouldContain "11"
                mismatches.single() shouldContain "10"
            }
        }

        `when`("mapped width uses the default 255 for a narrower MySQL column") {
            then("AC2 reports table.column with 255 and the MySQL width") {
                val mapped = listOf(ColumnWidth("preference.name", 255L))
                val mySqlBounded = mapOf("preference.name" to 20L)

                val mismatches = ColumnWidths.mismatches(mapped, mySqlBounded, emptySet())
                mismatches.shouldHaveSize(1)
                mismatches.single() shouldStartWith "preference.name"
                mismatches.single() shouldContain "255"
                mismatches.single() shouldContain "20"
            }
        }
    }

    given("AC2 unbounded MySQL columns (TEXT and JSON)") {
        `when`("mapped width is exactly 4000") {
            then("AC2 accepts it") {
                val mapped = listOf(ColumnWidth("notification_outbox.data_json", 4000L))

                ColumnWidths.mismatches(mapped, emptyMap(), setOf("notification_outbox.data_json")).shouldBeEmpty()
            }
        }

        `when`("mapped width is above 4000") {
            then("AC2 accepts it") {
                val mapped = listOf(ColumnWidth("notification_outbox.data_json", 5000L))

                ColumnWidths.mismatches(mapped, emptyMap(), setOf("notification_outbox.data_json")).shouldBeEmpty()
            }
        }

        `when`("mapped width is 3999 (one below the floor)") {
            then("AC2 reports table.column with both widths") {
                val mapped = listOf(ColumnWidth("notification_outbox.data_json", 3999L))

                val mismatches = ColumnWidths.mismatches(mapped, emptyMap(), setOf("notification_outbox.data_json"))
                mismatches.shouldHaveSize(1)
                mismatches.single() shouldStartWith "notification_outbox.data_json"
                mismatches.single() shouldContain "3999"
                mismatches.single() shouldContain "4000"
            }
        }
    }

    given("AC2 mixed, unmapped, and empty inputs") {
        `when`("a mapped column is absent from both MySQL sets") {
            then("AC2 ignores it") {
                val mapped = listOf(ColumnWidth("post.id", 10L))

                ColumnWidths.mismatches(mapped, emptyMap(), emptySet()).shouldBeEmpty()
            }
        }

        `when`("mapped columns include a match, a narrow mapping, a wide mapping, and a short unbounded mapping") {
            then("AC2 reports only the three mismatches, each starting with table.column") {
                val mapped = listOf(
                    ColumnWidth("terms.version", 20L),
                    ColumnWidth("terms.content_hash", 32L),
                    ColumnWidth("user.bio", 255L),
                    ColumnWidth("notice.body", 1000L),
                )
                val mySqlBounded = mapOf(
                    "terms.version" to 20L,
                    "terms.content_hash" to 64L,
                    "user.bio" to 50L,
                )
                val mySqlUnbounded = setOf("notice.body")

                val mismatches = ColumnWidths.mismatches(mapped, mySqlBounded, mySqlUnbounded)
                mismatches.shouldHaveSize(3)
                mismatches[0] shouldStartWith "terms.content_hash"
                mismatches[1] shouldStartWith "user.bio"
                mismatches[2] shouldStartWith "notice.body"
            }
        }

        `when`("mapped list is empty") {
            then("AC2 returns an empty list") {
                ColumnWidths.mismatches(emptyList(), mapOf("user.nickname" to 10L), setOf("notice.body")).shouldBeEmpty()
            }
        }
    }
})
