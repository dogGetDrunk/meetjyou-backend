package com.dogGetDrunk.meetjyou.companion.application

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeSameInstanceAs
import org.springframework.data.domain.PageRequest
import org.springframework.data.domain.Sort

class ApplicationSortTest : BehaviorSpec({
    given("신청 목록 정렬을 바꿀 때") {
        `when`("옛 정렬 키 joinedAt이 있으면") {
            then("appliedAt으로 바꾸고 방향, 다른 키, 페이지는 그대로 둔다") {
                val pageable = PageRequest.of(
                    2, PAGE_SIZE, Sort.by(Sort.Order.desc("joinedAt"), Sort.Order.asc("statusChangedAt")),
                )

                val translated = ApplicationSort.translate(pageable)

                translated.pageNumber shouldBe 2
                translated.pageSize shouldBe PAGE_SIZE
                translated.sort.toList() shouldBe
                    listOf(Sort.Order.desc("appliedAt"), Sort.Order.asc("statusChangedAt"))
            }
        }

        `when`("joinedAt이 없으면") {
            then("받은 그대로 돌려준다(없는 키는 이전처럼 실패하도록)") {
                val pageable = PageRequest.of(0, PAGE_SIZE, Sort.by("unknownField"))

                ApplicationSort.translate(pageable) shouldBeSameInstanceAs pageable
            }
        }
    }
}) {
    private companion object {
        const val PAGE_SIZE = 20
    }
}
