package io.github.botondjani.todo.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlin.math.ln

/** A document saved to "Tudás". Never sent whole: only the passages that match what was said. */
@Entity(tableName = "knowledge_docs")
data class KnowledgeDoc(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val text: String,
)

class Passage(val title: String, val text: String)

private const val CHUNK = 700

/** Paragraphs packed into chunks of about [CHUNK] characters (long paragraphs are cut). */
fun chunks(text: String): List<String> {
    val out = mutableListOf<String>()
    var current = StringBuilder()
    for (paragraph in text.split(Regex("\\n\\s*\\n")).map { it.trim() }.filter { it.isNotEmpty() }) {
        for (piece in paragraph.chunked(CHUNK)) {
            if (current.isNotEmpty() && current.length + piece.length > CHUNK) {
                out += current.toString()
                current = StringBuilder()
            }
            if (current.isNotEmpty()) current.append("\n\n")
            current.append(piece)
        }
    }
    if (current.isNotEmpty()) out += current.toString()
    return out
}

/** Crude Hungarian stemming: the first 5 letters ("Panninak" and "Panni" meet, so do "óratervet" and "óraterv"). */
fun stems(text: String): Set<String> =
    Regex("[\\p{L}\\d]{3,}").findAll(text.lowercase()).map { it.value.take(5) }.filter { it !in STOP }.toSet()

private val STOP = setOf("hogy", "kell", "majd", "még", "van", "nincs", "volt", "lesz", "akkor", "aztán", "vagy", "mert", "csak", "ezt", "azt", "egy", "nem", "meg", "mit", "mikor")

/**
 * The passages that best match [query]: words rare across all documents weigh more (IDF).
 * Weak matches (only common words) are left out, so most recordings send nothing.
 */
fun relevantPassages(docs: List<KnowledgeDoc>, query: String, maxChars: Int = 3000): List<Passage> {
    val asked = stems(query)
    if (asked.isEmpty()) return emptyList()
    val all = docs.flatMap { doc -> chunks(doc.text).map { Triple(doc.title, it, stems(it) + stems(doc.title)) } }
    if (all.isEmpty()) return emptyList()
    fun idf(stem: String) = ln((all.size + 1.0) / all.count { stem in it.third }.coerceAtLeast(1))
    var room = maxChars
    return all.map { chunk -> chunk to asked.filter { it in chunk.third }.sumOf(::idf) }
        .filter { it.second >= 1.0 }
        .sortedByDescending { it.second }
        .take(3)
        .mapNotNull { (chunk, _) -> chunk.second.takeIf { it.length <= room }?.also { room -= it.length }?.let { Passage(chunk.first, it) } }
}
