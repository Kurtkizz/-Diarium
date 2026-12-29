package com.legendjournal.app

/** Ids 0 to 7 are the first quests, 8 is Aura, and your own traits start at 9. */
data class Trait(val id: Int, val name: String, val quest: String)

private fun customIds(data: Map<String, String>) = data.filter { it.key.startsWith("tname_") && it.value.isNotBlank() }
    .keys.map { it.removePrefix("tname_").toInt() }.filter { it >= 9 }.sorted()

/** All shown traits, with Aura last. */
fun traitsFrom(data: Map<String, String>): List<Trait> = ((0..7) + customIds(data) + 8).map { id ->
    val base = TRAITS.getOrNull(id)
    Trait(id, data["tname_$id"]?.ifBlank { null } ?: base?.first ?: "Trait", base?.second ?: "My daily quest")
}

fun traitNames(dao: JournalDao) = dao.matching("tname_*").associate { it.name to it.content }
