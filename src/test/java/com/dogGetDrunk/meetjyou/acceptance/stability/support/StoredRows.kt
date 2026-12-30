package com.dogGetDrunk.meetjyou.acceptance.stability.support

import com.dogGetDrunk.meetjyou.place.RegionRepository
import com.dogGetDrunk.meetjyou.preference.Preference
import com.dogGetDrunk.meetjyou.preference.PreferenceRepository
import com.dogGetDrunk.meetjyou.preference.PreferenceType
import org.springframework.context.ApplicationContext
import java.util.UUID

/** Reads and writes the database one context uses, through that context's own repositories. */
class StoredRows(context: ApplicationContext) {
    private val preferences = context.getBean(PreferenceRepository::class.java)
    private val regions = context.getBean(RegionRepository::class.java)

    /** Saves one row under a name nothing else uses and returns the name. */
    fun save(): String {
        val name = "$NAME_PREFIX${UUID.randomUUID().toString().replace(DASH, "").take(NAME_SUFFIX_LENGTH)}"
        preferences.save(Preference(PreferenceType.ETC, name))
        return name
    }

    fun has(name: String): Boolean =
        preferences.findAllByTypeAndNameIn(PreferenceType.ETC, listOf(name)).isNotEmpty()

    fun regionCount(): Long = regions.count()

    fun regionNames(vararg codes: String): List<String> = regions.findAllById(codes.toList()).map { it.name }

    private companion object {
        const val NAME_PREFIX = "row-"
        const val DASH = "-"
        const val NAME_SUFFIX_LENGTH = 16
    }
}
