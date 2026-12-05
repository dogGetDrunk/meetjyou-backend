package com.dogGetDrunk.meetjyou.place

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk

// Region candidates: the region filter must apply before the result limit, or regions that sort
// earlier elsewhere use up every slot (q=경상, region=경남 used to drop 경남's districts).
class PlaceSearchRegionFilterTest : BehaviorSpec() {
    init {
        given("이름이 맞는 지역이 두 시·도에 걸쳐 제한 개수보다 많을 때") {
            then("뒤에 정렬되는 시·도로 거르면 그 시·도 후보로 제한 개수를 채운다") {
                val regions = service().search(QUERY, SOUTH, SIZE).regions.map { it.code }

                regions shouldBe listOf(SOUTH) + districts(SOUTH).take(REGION_LIMIT - 1)
            }
            then("거르지 않으면 지금처럼 전국 순서로 제한 개수만큼 나온다") {
                val regions = service().search(QUERY, null, SIZE).regions.map { it.code }

                regions shouldBe listOf(NORTH, SOUTH) + districts(NORTH).take(REGION_LIMIT - 2)
            }
        }
    }

    private fun service(): PlaceSearchService {
        val regions = listOf(
            Region(NORTH, "경상북도", "경상북도", RegionLevel.SIDO, null, true),
            Region(SOUTH, "경상남도", "경상남도", RegionLevel.SIDO, null, true),
        ) + districtRegions(NORTH, "경상북도") + districtRegions(SOUTH, "경상남도")
        val catalog = RegionCatalog(mockk<RegionRepository> { every { findAll() } returns regions })
        return PlaceSearchService(catalog, mockk<PlaceSearchRepository>(relaxed = true))
    }

    private fun districtRegions(sido: String, sidoName: String): List<Region> =
        districts(sido).mapIndexed { index, code ->
            val name = "시군$index"
            Region(code, name, "$sidoName $name", RegionLevel.SIGUNGU, sido, true)
        }

    // More districts per 시·도 than the limit, so one 시·도 alone can fill it.
    private fun districts(sido: String): List<String> =
        (1..REGION_LIMIT + 1).map { "$sido${DISTRICT_BASE + it * DISTRICT_STEP}" }

    private companion object {
        const val QUERY = "경상"
        const val NORTH = "47"
        const val SOUTH = "48"
        const val SIZE = 20
        // PlaceSearchService.REGION_RESULT_LIMIT
        const val REGION_LIMIT = 10
        const val DISTRICT_BASE = 100
        const val DISTRICT_STEP = 10
    }
}
