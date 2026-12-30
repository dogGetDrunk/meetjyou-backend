package com.dogGetDrunk.meetjyou.preference

/** The `preference` rows a request selected, in the order it named them, and the names without a row. */
data class PreferenceSelection(val found: List<Preference>, val missing: List<String>)

/**
 * Reads the rows of every selected type in one query. Rows match by type and name: another type may
 * use the same name. Types without a name are allowed and select nothing.
 */
fun PreferenceRepository.findSelection(namesByType: Map<PreferenceType, List<String>>): PreferenceSelection {
    val wanted = namesByType.flatMap { (type, names) -> names.map { name -> type to name } }
    if (wanted.isEmpty()) return PreferenceSelection(emptyList(), emptyList())

    val rows = findAllByTypeIn(wanted.map { (type, _) -> type }.toSet()).associateBy { it.type to it.name }
    return PreferenceSelection(
        found = wanted.mapNotNull { rows[it] },
        missing = wanted.filterNot { it in rows }.map { (_, name) -> name },
    )
}
