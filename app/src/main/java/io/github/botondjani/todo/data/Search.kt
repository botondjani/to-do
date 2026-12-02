package io.github.botondjani.todo.data

import java.text.Normalizer

/** Lower case without accents: "panni orara" finds "Panni órára". */
fun searchKey(text: String): String =
    Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}+"), "")

/**
 * Todos and ideas (open first, then done) matching every word of [query] in the title, note, location,
 * category or a step.
 */
fun search(query: String, items: List<Item>, categories: Map<Long, Category>, steps: Map<Long, List<Step>>): List<Item> {
    val words = searchKey(query).split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return items.filter { item ->
        val text = searchKey(
            listOfNotNull(item.title, item.note, item.location, item.categoryId?.let { categories[it]?.name })
                .plus(steps[item.id].orEmpty().map { it.title })
                .joinToString(" "),
        )
        words.all { it in text }
    }
}
