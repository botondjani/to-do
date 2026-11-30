package io.github.botondjani.todo.ai

import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemType
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

/** Cheapest current Flash-Lite; overridable in settings. */
const val DEFAULT_MODEL = "gemini-flash-lite-latest"

data class AiResult(
    val title: String?,
    val category: String?,
    val priority: Int?,
    val deadlineDate: LocalDate?,
    val deadlineTime: LocalTime?,
    val scheduledAt: LocalDateTime?,
)

/** Bad key / quota etc.: retrying won't help until the settings change. */
class AiRejected(message: String) : Exception(message)

fun prompt(item: Item, categories: List<Category>, now: LocalDateTime): String {
    val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("hu"))
    val text = item.rawText ?: listOf(item.title, item.note).filter { it.isNotBlank() }.joinToString("\n")
    return """
        Személyes teendőlista. Most: ${now.toLocalDate()} ($day) ${now.toLocalTime().withNano(0).withSecond(0)}.
        Kategóriák: ${categories.joinToString(", ") { it.name }.ifEmpty { "(nincs)" }}
        Rögzített szöveg: "$text"

        Készíts belőle strukturált elemet:
        - title: rövid cím nagybetűvel, dátum, idő, kategória és töltelékszavak nélkül.
        - category: csak a felsorolt kategóriák egyike, és csak ha egyértelmű. Ha bizonytalan vagy nincs illő, null.
        - priority: 1–5, csak ha elhangzik („fontos” = 4, „sürgős”, „nagyon fontos” = 5, „ráér” = 2), különben null.
        - deadline_date / deadline_time: határidő, ha „-ig” szerepel, vagy csak dátum van óra nélkül.
        - scheduled_at: konkrét időpont, ha óra szerepel „-ig” nélkül („5-kor”). Az 1–7 óra délutánt jelent, ha nincs „reggel”.
        Ami nem derül ki, legyen null. Ne találj ki semmit.
    """.trimIndent()
}

private fun nullable(type: String) = JSONObject().put("type", type).put("nullable", true)

private val schema = JSONObject()
    .put("type", "OBJECT")
    .put(
        "properties",
        JSONObject()
            .put("title", JSONObject().put("type", "STRING"))
            .put("category", nullable("STRING"))
            .put("priority", nullable("INTEGER"))
            .put("deadline_date", nullable("STRING").put("description", "YYYY-MM-DD"))
            .put("deadline_time", nullable("STRING").put("description", "HH:MM"))
            .put("scheduled_at", nullable("STRING").put("description", "YYYY-MM-DDTHH:MM")),
    )
    .put("required", JSONArray().put("title"))

fun requestBody(prompt: String): String = JSONObject()
    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
    .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseSchema", schema))
    .toString()

/** Parses a generateContent response. */
fun parseResponse(body: String): AiResult {
    val text = JSONObject(body).getJSONArray("candidates").getJSONObject(0)
        .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
    val json = JSONObject(text)
    fun str(name: String) = json.optString(name).takeIf { json.has(name) && !json.isNull(name) && it.isNotBlank() }
    return AiResult(
        title = str("title"),
        category = str("category"),
        priority = if (json.has("priority") && !json.isNull("priority")) json.getInt("priority").coerceIn(1, 5) else null,
        deadlineDate = str("deadline_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        deadlineTime = str("deadline_time")?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
        scheduledAt = str("scheduled_at")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
    )
}

/**
 * Applies Gemini's answer without overriding anything already set: it only fills the category
 * (if it names an existing one) and, for spoken items, what the offline rules left empty.
 */
fun applyResult(item: Item, result: AiResult, categories: List<Category>): Item {
    var out = item.copy(aiPending = false)
    if (out.categoryId == null) {
        categories.firstOrNull { it.name.equals(result.category, ignoreCase = true) }?.let { out = out.copy(categoryId = it.id) }
    }
    if (item.rawText != null && item.type == ItemType.TODO) {
        if (out.deadlineDate == null && out.scheduledAt == null) {
            out = if (result.scheduledAt != null) {
                out.copy(scheduledAt = result.scheduledAt)
            } else {
                out.copy(deadlineDate = result.deadlineDate, deadlineTime = result.deadlineTime.takeIf { result.deadlineDate != null })
            }
        }
        if (out.priority == 3 && result.priority != null) out = out.copy(priority = result.priority)
    }
    return out
}

/** Blocking HTTP call; run off the main thread. */
fun callGemini(key: String, model: String, prompt: String): AiResult {
    val connection = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent").openConnection() as HttpURLConnection
    try {
        connection.requestMethod = "POST"
        connection.connectTimeout = 15_000
        connection.readTimeout = 30_000
        connection.doOutput = true
        connection.setRequestProperty("Content-Type", "application/json")
        connection.setRequestProperty("x-goog-api-key", key)
        connection.outputStream.use { it.write(requestBody(prompt).toByteArray()) }
        val code = connection.responseCode
        if (code in 400..499 && code != 408 && code != 429) throw AiRejected("Gemini $code")
        if (code !in 200..299) throw IOException("Gemini $code")
        return parseResponse(connection.inputStream.bufferedReader().readText())
    } finally {
        connection.disconnect()
    }
}
