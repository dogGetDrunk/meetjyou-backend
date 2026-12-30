package com.dogGetDrunk.meetjyou.preference

import io.kotest.core.spec.style.BehaviorSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify

class PreferenceSelectionTest : BehaviorSpec({

    given("종류별로 고른 선호 이름을 읽을 때") {
        `when`("같은 이름이 다른 종류에도 있으면") {
            then("종류까지 맞는 row만 고르고 다른 종류의 이름은 없는 것으로 본다") {
                val repository = mockk<PreferenceRepository>()
                val diet = Preference(type = PreferenceType.DIET, name = "ANY")
                every { repository.findAllByTypeIn(any()) } returns listOf(diet)

                val selection = repository.findSelection(
                    mapOf(PreferenceType.DIET to listOf("ANY"), PreferenceType.ETC to listOf("ANY")),
                )

                selection.found shouldContainExactly listOf(diet)
                selection.missing shouldContainExactly listOf("ANY")
                verify(exactly = 1) { repository.findAllByTypeIn(any()) }
            }
        }

        `when`("고른 이름이 하나도 없으면") {
            then("DB를 읽지 않는다") {
                val repository = mockk<PreferenceRepository>()

                val selection = repository.findSelection(mapOf(PreferenceType.DIET to emptyList()))

                selection.found.shouldBeEmpty()
                selection.missing.shouldBeEmpty()
                verify(exactly = 0) { repository.findAllByTypeIn(any()) }
            }
        }
    }
})
