package com.dogGetDrunk.meetjyou.post.dto

import com.dogGetDrunk.meetjyou.preference.Age
import com.dogGetDrunk.meetjyou.preference.Diet
import com.dogGetDrunk.meetjyou.preference.Etc
import com.dogGetDrunk.meetjyou.preference.Gender
import com.dogGetDrunk.meetjyou.preference.Personality
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import com.dogGetDrunk.meetjyou.preference.TravelStyle
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.AssertTrue

/** Optional conditions of the lounge list, all ANDed. A condition left out, or sent empty, filters nothing. */
data class PostListFilter(
    @field:Parameter(description = "제목, 내용, 여행지(지역 이름 포함)에 든 글자. 최대 50자")
    val keyword: String? = null,
    @field:Parameter(description = "true: 번개 글만, false: 번개가 아닌 글만")
    val isInstant: Boolean? = null,
    val gender: List<Gender> = emptyList(),
    val age: List<Age> = emptyList(),
    val personalities: List<Personality> = emptyList(),
    val travelStyles: List<TravelStyle> = emptyList(),
    val diet: List<Diet> = emptyList(),
    val etc: List<Etc> = emptyList(),
) {
    @AssertTrue(message = "검색어는 50자 이하여야 합니다.")
    @Schema(hidden = true)
    fun isKeywordWithinLimit(): Boolean = searchText().orEmpty().length <= KEYWORD_MAX_LENGTH

    fun searchText(): String? = keyword?.trim()?.takeIf { it.isNotEmpty() }

    /** Wanted names per category. "Don't care" asks for nothing, so it is left out. */
    fun wantedPreferences(): Map<PreferenceType, List<String>> = CompanionSpec(
        gender = gender,
        age = age,
        personalities = personalities,
        travelStyles = travelStyles,
        diet = diet,
        etc = etc.filter { it != Etc.DONT_CARE },
    ).formalizeTypesToNames()

    companion object {
        const val KEYWORD_MAX_LENGTH = 50
    }
}
