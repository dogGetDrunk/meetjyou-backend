package com.dogGetDrunk.meetjyou.companion

import io.kotest.assertions.withClue
import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Pageable
import org.springframework.data.domain.Sort

class LegacyPartySortTest : BehaviorSpec({
    fun sorted(vararg orders: Sort.Order): Pageable = PageRequest.of(2, PAGE_SIZE, Sort.by(*orders))

    /** Old party property to the post's own path, for ascending order. */
    val translations = mapOf(
        "name" to Sort.Order.asc("title"),
        "uuid" to Sort.Order.asc("legacyPartyUuid"),
                "id" to Sort.Order.asc("id"),
        "itinStart" to Sort.Order.asc("itinStart"),
        "itinFinish" to Sort.Order.asc("itinFinish"),
        "destination" to Sort.Order.asc("destination"),
        "joined" to Sort.Order.asc("joined"),
        "capacity" to Sort.Order.asc("capacity"),
        "createdAt" to Sort.Order.asc("createdAt"),
        "lastEditedAt" to Sort.Order.asc("lastEditedAt"),
        "regionCode" to Sort.Order.asc("regionCode"),
        "tourContentId" to Sort.Order.asc("tourContentId"),
        "place.name" to Sort.Order.asc("place.name"),
    )

    given("옛 파티 필드로 정렬할 때") {
        then("파티, 모집글, 멤버십과 신청 목록에서 모집글의 필드로 바뀐다") {
            translations.forEach { (old, expected) ->
                withClue(old) {
                    LegacyPartySort.ofPartyList(sorted(Sort.Order.asc(old))).sort.toList() shouldBe listOf(expected)
                    LegacyPartySort.ofPostList(sorted(Sort.Order.asc("party.$old"))).sort.toList() shouldBe
                        listOf(expected)
                    LegacyPartySort.ofPartyChildList(sorted(Sort.Order.asc("party.$old"))).sort.toList() shouldBe
                        listOf(expected.withProperty("post.${expected.property}"))
                }
            }
        }

        then("상태로 정렬하면 같은 상태끼리 페이지마다 순서가 달라지지 않게 id가 마지막 정렬과 같은 방향으로 붙는다") {
            mapOf(
                "recruitmentStatus" to Sort.Order.desc("recruitmentOrder"),
                "progressStatus" to Sort.Order.asc("progressOrder"),
            ).forEach { (old, expected) ->
                withClue(old) {
                    val onPost = listOf(expected, expected.withProperty("id"))
                    LegacyPartySort.ofPartyList(sorted(Sort.Order.asc(old))).sort.toList() shouldBe onPost
                    LegacyPartySort.ofPostList(sorted(Sort.Order.asc("party.$old"))).sort.toList() shouldBe onPost
                    LegacyPartySort.ofPartyChildList(sorted(Sort.Order.asc("party.$old"))).sort.toList() shouldBe
                        onPost.map { it.withProperty("post.${it.property}") }
                }
            }
            LegacyPartySort.ofPartyList(sorted(Sort.Order.asc("progressStatus"), Sort.Order.desc("id")))
                .sort.toList() shouldBe listOf(Sort.Order.asc("progressOrder"), Sort.Order.desc("id"))
        }

        then("모집글 목록이 직접 받던 상태 이름도 옛 순서의 필드로 바뀐다") {
            LegacyPartySort.ofPostList(sorted(Sort.Order.desc("status"), Sort.Order.asc("progressStatus")))
                .sort.toList() shouldBe
                listOf(Sort.Order.desc("recruitmentOrder"), Sort.Order.asc("progressOrder"), Sort.Order.asc("id"))
        }

        then("페이지와 다른 정렬 키는 그대로고, 값이 하나뿐인 이미지 상태는 빠진다") {
            val translated = LegacyPartySort.ofPartyChildList(
                sorted(Sort.Order.desc("party.imageState"), Sort.Order.desc("joinedAt"), Sort.Order.asc("party.name")),
            )

            translated.pageNumber shouldBe 2
            translated.pageSize shouldBe PAGE_SIZE
            translated.sort.toList() shouldBe listOf(Sort.Order.desc("joinedAt"), Sort.Order.asc("post.title"))
        }
    }

    given("옛 파티에 없던 필드로 정렬할 때") {
        then("이름이 같은 모집글 필드에 닿지 않고 없는 경로로 남는다") {
            LegacyPartySort.ofPartyList(sorted(Sort.Order.asc("content"))).sort.toList() shouldBe
                listOf(Sort.Order.asc("party.content"))
            LegacyPartySort.ofPostList(sorted(Sort.Order.asc("party.content"))).sort.toList() shouldBe
                listOf(Sort.Order.asc("party.content"))
            LegacyPartySort.ofPartyChildList(sorted(Sort.Order.asc("post.title"))).sort.toList() shouldBe
                listOf(Sort.Order.asc("party.post.title"))
        }
    }
}) {
    private companion object {
        const val PAGE_SIZE = 20
    }
}
