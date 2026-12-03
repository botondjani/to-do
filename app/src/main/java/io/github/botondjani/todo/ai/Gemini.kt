package io.github.botondjani.todo.ai

import io.github.botondjani.todo.data.movedTo
import io.github.botondjani.todo.capture.wav
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.ChecklistItem
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.Passage
import io.github.botondjani.todo.data.looksQuick
import io.github.botondjani.todo.data.Step
import io.github.botondjani.todo.data.checklistFor
import io.github.botondjani.todo.data.displayedPriority
import io.github.botondjani.todo.data.isForToday
import io.github.botondjani.todo.data.sortedForDisplay
import io.github.botondjani.todo.data.stems
import io.github.botondjani.todo.notify.NotifySettings
import io.github.botondjani.todo.notify.QuietHours
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Base64
import java.util.Locale

/** Blank: pick the newest stable Flash-Lite automatically. Overridable in settings. */
const val DEFAULT_MODEL = ""

/** Tried in order when the model list can't be read (keys are often restricted to generateContent). */
val CANDIDATE_MODELS = listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-2.5-flash-lite")

data class AiResult(
    val title: String?,
    val category: String?,
    val priority: Int?,
    val deadlineDate: LocalDate?,
    val deadlineTime: LocalTime?,
    val scheduledAt: LocalDateTime?,
    /** Quick to do (a few minutes, nothing to prepare); null = not said / not sure. */
    val quick: Boolean? = null,
    /** Into the phone's calendar: true only when asked, false when asked out; null = not said. */
    val calendar: Boolean? = null,
    /** „Rakd át holnapra”: moved to this day, its times kept. */
    val moveTo: LocalDate? = null,
)

/** Bad key / model / request: retrying won't help until the settings change. [message] is Gemini's own. */
class AiRejected(val code: Int, message: String) : Exception(message)

/** What to show the user when a Gemini call fails. */
fun geminiErrorText(e: Throwable): String = when {
    e is AiRejected && e.code == 403 && e.message.orEmpty().contains("blocked") ->
        "A kulcs nincs engedélyezve a Gemini API-hoz (403). Készíts új kulcsot az AI Studióban (aistudio.google.com/apikey), " +
            "vagy a Google Cloud konzolban a kulcs API-korlátozásaihoz add hozzá a Generative Language API-t."
    e is AiRejected && (e.code == 400 || e.code == 401) && e.message.orEmpty().contains("API key", ignoreCase = true) ->
        "Érvénytelen kulcs (${e.code}). Másold be újra a Beállításokban."
    e is AiRejected -> "Gemini-hiba (${e.code}): ${e.message.orEmpty().take(160)}"
    e is IOException -> "Nem értem el a Geminit: ${e.message.orEmpty().take(120)}. Van net?"
    else -> "A Gemini válasza nem volt értelmezhető."
}

private fun context(categories: List<Category>, now: LocalDateTime, knowledge: String): String {
    val day = now.dayOfWeek.getDisplayName(TextStyle.FULL, Locale.forLanguageTag("hu"))
    return listOfNotNull(
        "Személyes teendőlista. Most: ${now.toLocalDate()} ($day) ${now.toLocalTime().withNano(0).withSecond(0)}.",
        "Kategóriák: ${categories.joinToString(", ") { it.name }.ifEmpty { "(nincs)" }}",
        knowledge.takeIf { it.isNotBlank() }?.let { "Amit tudnod kell rólam (nevek, helyek, szavak – így írd őket):\n$it" },
    ).joinToString("\n")
}

private val fieldRules = """
    - title: rövid cím. Nagy kezdőbetű, utána normál magyar helyesírás: tulajdonnév nagybetűvel, minden más kisbetűvel, SOHA nem csupa nagybetű. Dátum, idő, kategória és töltelékszavak nélkül.
    - category: csak a felsorolt kategóriák egyike, és csak ha egyértelmű. Ha bizonytalan vagy nincs illő, null.
    - priority: 1–5, csak ha elhangzik („fontos” = 4, „sürgős”, „mindenképp”, „nagyon fontos” = 5, „ráér” = 2), különben null.
    - A határidő és az időpont KÉT KÜLÖN dolog, lehet mindkettő („péntekig le kell adni, csütörtök 5-kor átnézzük”).
    - deadline_date / deadline_time: határidő („-ig”, „legkésőbb”, „határidő”), vagy ha csak dátum van óra nélkül. „Ma este” = ma 21:00.
    - scheduled_at: konkrét időpont, ha óra szerepel „-ig” nélkül („5-kor”).
    - calendar: true CSAK ha kifejezetten kérem, hogy kerüljön a naptárba („tedd be a naptárba”, „írd be a naptárba is”);
      ilyenkor scheduled_at is kell. Ha kérem, hogy vegye ki a naptárból → false. Minden más esetben null: egy időpont
      vagy határidő magától soha nem kerül a naptárba.
    - Napszak: ha nem mondok „reggel”-t / „hajnal”-t / „délelőtt”-öt, az 1–7 óra délután/este („holnap 6” = 18:00, soha nem
      hajnal 6). 8–11 között a teendőből döntsd el (munka, iskola, orvos inkább délelőtt; vacsora, buli, mozi, hívás este inkább este).
    - quick: MINDEN teendőnél döntsd el: true, ha pár perc alatt, előkészület nélkül megvan. Gyors például: valakit
      megkérdezni valamiről („este megkérdezni a mamát, hova mennek nyáron”), felhívni valakit egy dologért, üzenetet,
      e-mailt küldeni, időpontot foglalni, utalni, befizetni, pénzt kivenni a perselyből, kidobni valamit, egy linket
      elküldeni. Nem gyors: takarítás, nagybevásárlás, prezentáció vagy óraterv elkészítése, edzés, utazás, bármi
      órás. Ha azt mondom, gyors → true; ha azt mondom, nem gyors → false. Módosításnál csak akkor add meg, ha erről beszélek.
    Ami nem derül ki, legyen null. Ne találj ki semmit.
""".trimIndent()

fun prompt(item: Item, categories: List<Category>, now: LocalDateTime, knowledge: String = ""): String {
    val text = item.rawText ?: listOf(item.title, item.note).filter { it.isNotBlank() }.joinToString("\n")
    return context(categories, now, knowledge) + "\nRögzített szöveg: \"$text\"\n\nKészíts belőle strukturált elemet:\n" + fieldRules
}

private fun nullable(type: String) = JSONObject().put("type", JSONArray().put(type).put("null"))

/** Standard JSON Schema for responseJsonSchema. */
private val schema = JSONObject()
    .put("type", "object")
    .put(
        "properties",
        JSONObject()
            .put("title", JSONObject().put("type", "string"))
            .put("category", nullable("string"))
            .put("priority", nullable("integer"))
            .put("deadline_date", nullable("string").put("description", "YYYY-MM-DD"))
            .put("deadline_time", nullable("string").put("description", "HH:MM"))
            .put("scheduled_at", nullable("string").put("description", "YYYY-MM-DDTHH:MM"))
            .put("quick", nullable("boolean"))
            .put("calendar", nullable("boolean"))
            .put("move_to", nullable("string").put("description", "YYYY-MM-DD")),
    )
    .put("required", JSONArray().put("title"))

/** [responseSchema] null: plain text answer. */
fun requestBody(prompt: String, responseSchema: JSONObject? = schema): String = JSONObject()
    .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
    .apply {
        if (responseSchema != null) {
            put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseJsonSchema", responseSchema))
        }
    }
    .toString()

/** The JSON text Gemini answered with. */
private fun answerText(body: String): String = JSONObject(body).getJSONArray("candidates").getJSONObject(0)
    .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")

/** Parses a generateContent response for an item. */
fun parseResponse(body: String): AiResult = parseResult(JSONObject(answerText(body)))

private fun parseResult(json: JSONObject): AiResult {
    fun str(name: String) = json.optString(name).takeIf { json.has(name) && !json.isNull(name) && it.isNotBlank() }
    return AiResult(
        title = str("title"),
        category = str("category"),
        priority = if (json.has("priority") && !json.isNull("priority")) json.getInt("priority").coerceIn(1, 5) else null,
        deadlineDate = str("deadline_date")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
        deadlineTime = str("deadline_time")?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
        scheduledAt = str("scheduled_at")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
        quick = if (json.has("quick") && !json.isNull("quick")) json.optBoolean("quick") else null,
        calendar = if (json.has("calendar") && !json.isNull("calendar")) json.optBoolean("calendar") else null,
        moveTo = str("move_to")?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
    )
}

/**
 * Applies Gemini's answer without overriding anything already set: it only fills the category
 * (if it names an existing one) and, for spoken items, what the offline rules left empty.
 */
fun applyResult(item: Item, result: AiResult, categories: List<Category>): Item {
    // Gemini may say it's quick (or, if it doesn't say, the verbs may); it never takes away a "Gyors" set by hand.
    val quick = result.quick ?: looksQuick(result.title ?: item.title, item.durationMinutes)
    var out = item.copy(aiPending = false, quick = item.quick || quick, inCalendar = item.inCalendar || result.calendar == true)
    if (out.categoryId == null) {
        categories.firstOrNull { it.name.equals(result.category, ignoreCase = true) }?.let { out = out.copy(categoryId = it.id) }
    }
    if (item.rawText != null && item.type == ItemType.TODO) {
        // Deadline and appointment are separate: each is filled on its own if the rules left it empty.
        if (out.scheduledAt == null && result.scheduledAt != null) out = out.copy(scheduledAt = result.scheduledAt)
        if (out.deadlineDate == null && result.deadlineDate != null) out = out.copy(deadlineDate = result.deadlineDate, deadlineTime = result.deadlineTime)
        if (out.priority == 3 && result.priority != null) out = out.copy(priority = result.priority)
    }
    return out
}

fun callGemini(key: String, model: String, prompt: String): AiResult = parseResponse(post(key, model, requestBody(prompt)))

// Voice: Gemini hears the recording and structures it in one step (online, with a key)

/**
 * One thing said: a new todo / idea / "ne hagyd otthon" item (checklist: the morning in deadlineDate),
 * or something done to existing data ([targetId]): edit, done, delete (todos, ideas), habit_done, checklist_delete.
 */
data class AiItem(
    val kind: String,
    val result: AiResult,
    val remindAt: LocalDateTime?,
    val targetId: Long? = null,
    /** The target's title as Gemini read it from the list: a check on (and a fallback for) [targetId]. */
    val targetTitle: String? = null,
    val habit: HabitSpec? = null,
    /** A repeating todo: weekday bits (Monday = bit 0), 0 = once; [repeatUntil] its last day. */
    val repeatDays: Int = 0,
    val repeatUntil: LocalDate? = null,
    /** Small steps inside the todo (new one), or steps to add (edit). */
    val steps: List<String> = emptyList(),
    /** "Megjegyzésbe tedd be, hogy…": the note (added to an existing one on edit). */
    val note: String? = null,
    /** An address or place name; opens in Maps. */
    val location: String? = null,
)

/** "habit": how often. [days]: 1 = Monday. */
data class HabitSpec(val frequency: String, val timesPerWeek: Int?, val days: List<Int>)

/**
 * A spoken settings change ("kapcsold ki az esti értesítést"). [name]: mute, night, work, evening, review, checklist.
 * Only what was said is set; [until] is for mute, [day] (1 = Monday) for review.
 */
data class SettingChange(
    val name: String,
    val on: Boolean? = null,
    val time: LocalTime? = null,
    val end: LocalTime? = null,
    val until: LocalDateTime? = null,
    val day: Int? = null,
)

/** What a recording asked for; [reply] answers a question ("mi van holnap?"). */
/** [question]: Gemini asks back when it can't tell what was meant; then nothing is done yet. */
data class VoiceAnswer(
    val transcript: String,
    val items: List<AiItem>,
    val reply: String?,
    val settings: List<SettingChange> = emptyList(),
    val question: String? = null,
    /** "Ezt mentsd el": keep the recording with what it made. */
    val keepAudio: Boolean = false,
)

/** Asked by name, so a close match will do ("otthoni" → Otthon). */
fun findCategory(name: String?, categories: List<Category>): Category? {
    if (name.isNullOrBlank()) return null
    categories.firstOrNull { it.name.equals(name.trim(), ignoreCase = true) }?.let { return it }
    val wanted = stems(name)
    return categories.firstOrNull { (stems(it.name) intersect wanted).isNotEmpty() }
}

/** An "edit" overrides only what was said; deadline and appointment are separate, setting one keeps the other. */
fun applyEdit(item: Item, result: AiResult, categories: List<Category>): Item {
    var out = item
    result.title?.let { out = out.copy(title = it) }
    findCategory(result.category, categories)?.let { out = out.copy(categoryId = it.id) }
    result.priority?.let { out = out.copy(priority = it) }
    result.quick?.let { out = out.copy(quick = it) } // "ez gyors" / "ez nem gyors"
    result.calendar?.let { out = out.copy(inCalendar = it) } // "tedd be a naptárba" / "vedd ki a naptárból"
    result.moveTo?.let { out = out.movedTo(it) }
    result.scheduledAt?.let { out = out.copy(scheduledAt = it) }
    // Moving already set the day: a bare deadline on that same day would only add a second date.
    result.deadlineDate?.takeIf { it != result.moveTo }?.let { out = out.copy(deadlineDate = it, deadlineTime = result.deadlineTime) }
    return out
}

val VOICE_KINDS = listOf(
    "todo", "idea", "checklist", "goal", "edit", "done", "delete", "habit", "habit_done", "checklist_delete", "knowledge",
    "step_done", "pause", "resume", "checklist_done",
)
val SETTING_NAMES = listOf("mute", "night", "work", "evening", "review", "checklist")

private val settingSchema: JSONObject = JSONObject()
    .put("type", "object")
    .put(
        "properties",
        JSONObject()
            .put("name", JSONObject().put("type", "string").put("enum", JSONArray(SETTING_NAMES)))
            .put("on", nullable("boolean"))
            .put("time", nullable("string").put("description", "HH:MM"))
            .put("end", nullable("string").put("description", "HH:MM"))
            .put("until", nullable("string").put("description", "YYYY-MM-DDTHH:MM"))
            .put("day", nullable("integer").put("description", "1 = hétfő … 7 = vasárnap")),
    )
    .put("required", JSONArray().put("name"))

private val audioSchema: JSONObject = run {
    val item = JSONObject(schema.toString())
    item.getJSONObject("properties")
        .put("kind", JSONObject().put("type", "string").put("enum", JSONArray(VOICE_KINDS)))
        .put("title", nullable("string"))
        .put("target_id", nullable("integer"))
        .put("target_title", nullable("string"))
        .put("steps", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string")))
        .put("note", nullable("string"))
        .put("location", nullable("string"))
        .put("repeat_days", JSONObject().put("type", "array").put("items", JSONObject().put("type", "integer")).put("description", "ismétlődés napjai, 1 = hétfő … 7 = vasárnap; minden nap = 1–7"))
        .put("repeat_until", nullable("string").put("description", "YYYY-MM-DD"))
        .put("habit_frequency", nullable("string").put("description", "daily | weekly | days"))
        .put("times_per_week", nullable("integer"))
        .put("days", JSONObject().put("type", "array").put("items", JSONObject().put("type", "integer")).put("description", "1 = hétfő … 7 = vasárnap"))
        .put("remind_at", nullable("string").put("description", "YYYY-MM-DDTHH:MM"))
    item.put("required", JSONArray().put("kind"))
    JSONObject()
        .put("type", "object")
        .put(
            "properties",
            JSONObject()
                .put("transcript", JSONObject().put("type", "string"))
                .put("items", JSONObject().put("type", "array").put("items", item))
                .put("reply", nullable("string"))
                .put("question", nullable("string"))
                .put("keep_audio", JSONObject().put("type", "boolean"))
                .put("settings", JSONObject().put("type", "array").put("items", settingSchema)),
        )
        .put("required", JSONArray().put("transcript").put("items"))
}

/** What the assistant can see and refer to by id; [passages]: only the document parts that match what was said. */
class VoiceData(
    val items: List<Item> = emptyList(),
    val habits: List<Habit> = emptyList(),
    val checklist: List<ChecklistItem> = emptyList(),
    val settings: NotifySettings? = null,
    val docTitles: List<String> = emptyList(),
    val passages: List<Passage> = emptyList(),
    /** Finished today: so "what's left today" never lists them. */
    val doneToday: List<Item> = emptyList(),
    /** Steps per todo id, so one can be ticked by voice ("a tejet megvettem"). */
    val steps: Map<Long, List<Step>> = emptyMap(),
    /** This morning's checklist items already ticked ("mit vigyek ma?", "megvan a kulcs"). */
    val checklistTicked: Set<Long> = emptySet(),
) {
    fun withPassages(found: List<Passage>) = VoiceData(items, habits, checklist, settings, docTitles, found, doneToday, steps, checklistTicked)
}

/**
 * [heard]: the transcription model's text; null: the recording itself is attached.
 */
/**
 * [heard]: the transcription model's text (null: the recording is attached). [history]: what was said before and
 * what was asked back, when this recording answers a question. [photo]: an image is attached instead of a recording.
 */
fun audioPrompt(
    categories: List<Category>,
    now: LocalDateTime,
    knowledge: String = "",
    data: VoiceData = VoiceData(),
    heard: String? = null,
    history: String? = null,
    photo: Boolean = false,
    /** The screen it was started from: what to make when nothing else is clear ("habit", "goal", "checklist", "idea"). */
    kind: String? = null,
    /** [heard] was shared from another app (text, a link, a message), not said. */
    shared: Boolean = false,
): String {
    val source = when {
        shared -> "Ezt osztottam meg egy másik appból: \"$heard\". Vedd fel belőle, amit tennem kell vele (egy link: a title az, " +
            "amit csinálni kell vele, pl. „Elolvasni: …”, a link a note-ba; Google Maps link: location; egy cikk vagy ötlet: kind \"idea\"). Ebben"
        photo -> "A csatolt képen (cetli, plakát, levél, képernyőkép) lévő teendőket, határidőket, időpontokat vedd fel. A képen"
        heard == null -> "A csatolt magyar hangfelvételen"
        else -> "Ezt mondtam (gépi leirat: \"$heard\"). A leiratban lehet félrehallás – a listák, a kategóriák és a nevek alapján értsd. Ebben"
    }
    val before = history?.let { "\nElőzmény (erre válaszolok most, a kettőt együtt értsd):\n$it" }.orEmpty()
    val screen = KIND_SCREENS[kind]?.let { (name, what) -> "\nA(z) $name képernyőről indítottam: ami nem egyértelműen más, az $what." }.orEmpty()
    return context(categories, now, knowledge) + dataLists(data, categories, now) + before + screen + voiceRules(source)
}

private fun voiceRules(source: String) = """

    Te a személyes segítőm vagy. $source új dolgokat mondok, meglévőket módosítok, törlök, kipipálok,
    vagy kérdezek. transcript: a pontos leirat, helyes magyar helyesírással. items: a teendőim a felvételből, mindegyik külön elem
    (pl. „ma este ki kell nyomtatni, holnap el kell vinni” = két elem). Egy felvételben vegyesen is lehet kipipálás, új
    teendő, módosítás, kérdés: mindegyik külön elem, egyik se maradjon ki. Pl. „a számlát befizettem, pipáld ki, és fel
    kell hívni a bankot” → [{"kind":"done","target_id":…,"target_title":"Számla befizetése"},{"kind":"todo","title":"Bank felhívása"}].
    Új elemek:
    - "todo" teendő; "idea" ötlet vagy „majd egyszer”; "checklist" amit egy adott reggel nem szabad otthon hagyni, el kell
      vinni vagy magaddal kell vinni (pl. „holnap el kell vinni neki az óratervet”). Checklistnél deadline_date annak a
      reggelnek a dátuma, a többi időmező null.
    - remind_at: ha emlékeztetőt kérek, vagy egy teendőhöz reggeli emlékeztető illik, annak időpontja (pl. holnap 07:30), különben null.
    - „Minden reggel emlékeztess, hogy…”, „reggelente ne felejtsem el…”: ez indulás előtti teendő → kind "checklist"
      (reggeli lista), repeat_days = [1,2,3,4,5,6,7], repeat_until az utolsó nap, ha kiderül (pl. adventi kalendárium =
      december 24.), a többi időmező null.
    - Ismétlődő TEENDŐ csak akkor, ha kifejezetten állandó / ismétlődő feladatot kérek, jellemzően órával („minden reggel
      9-re rakj be egy állandó feladatot…”, „minden hétfőn 6-kor…”): kind "todo", repeat_days a napok (minden nap =
      [1,2,3,4,5,6,7], hétköznap = [1,2,3,4,5]), remind_at az első alkalom időpontja, repeat_until ha kiderül,
      deadline és scheduled_at null. Egyszeri dolognál repeat_days üres.
    - „Emlékeztess, hogy holnap 18-kor fel kell hívnom Bencét” / „szólj 5-kor, hogy…”: kind "todo", title a teendő
      („Bence felhívása”), scheduled_at az az időpont, remind_at ugyanaz, deadline null.
    Meglévők: target_id a fenti listák id-ja, target_title az elem címe pontosan úgy, ahogy a listában áll.
    FONTOS: ha egy meglévő elemről beszélek (átsorolás, törlés, prioritás, határidő, kész), arról SOHA ne hozz létre új
    "todo"-t (pl. „X törlése” vagy „X áthelyezése” címmel) – azt a meglévőt módosítsd; a mellette mondott új dolgok
    viszont új elemek. Ha a mondott dolog már szerepel a listában
    (ugyanaz vagy nagyon hasonló cím), az a meglévő módosítása ("edit"), nem új teendő.
    - "edit": teendő vagy ötlet módosítása. Csak a változó mezőket add meg, a többi null; title csak ha átnevezem.
      remind_at, ha emlékeztetőt kérek rá. Példák:
      „a fogorvost tedd át az Otthon kategóriába” → {"kind":"edit","target_id":12,"target_title":"Fogorvos","category":"Otthon"}
      „az emailek legyenek ötös prioritásúak / sürgősek” → {"kind":"edit","target_id":7,"target_title":"Emailek kiküldése","priority":5}
      „a számla ráér, legyen kettes” → {"kind":"edit",…,"priority":2}
      „az óratervnek legkésőbb holnap legyen a határideje” → {"kind":"edit",…,"deadline_date":"<holnap>"}
      „rakd át holnapra”, „tedd át péntekre”, „halaszd el jövő hétre” (másik napra, óra nélkül) →
        {"kind":"edit",…,"move_to":"<az a nap>"} – deadline_date és scheduled_at ilyenkor null (az órája marad).
        Új órával („tedd át holnap 5-re”) → scheduled_at, ha időpontja volt, különben deadline_date + deadline_time.
      „ez legyen minden reggel” → {"kind":"edit",…,"repeat_days":[1,2,3,4,5,6,7],"remind_at":"<első alkalom 08:00>"}
    - "done": teendő kész („a számlát befizettem”, „pipáld ki a…”).
    - "delete": teendő vagy ötlet törlése („töröld a fogorvost”, „a futócipő mégse kell”, „vedd ki a listáról”)
      → {"kind":"delete","target_id":…,"target_title":"…"}
    - "habit": új szokás („minden nap edzeni akarok”, „a futás legyen szokás, heti háromszor”): title, habit_frequency
      (daily / weekly = heti N-szer, times_per_week / days = adott napokon, days). Ha egy meglévő teendőből lesz szokás,
      target_id és target_title is (a teendőt törlöm).
    - "goal": nagy, hosszabb távú cél („cél: lefutni a félmaratont tavaszig”): title, deadline_date a céldátum, ha van.
    - "step_done": egy teendő lépése kész („a tejet megvettem”, „a bevásárlásból a kenyér megvan”): target_id a teendőé,
      title a lépés neve, ahogy a lépések között áll.
    - "pause": ismétlődő teendő szüneteltetése („nyaralás alatt ne legyen”, „jövő hétig szüneteltesd az edzést”):
      target_id az ismétlődő teendő; ha mindet kérem („szabadságon vagyok dec. 28-ig”), target_id null. deadline_date a
      szünet utolsó napja. "resume": a szünet vége előbb („mégis folytassuk”), target_id vagy null = mind.
    - "checklist_done": a mai reggeli listán valami megvan / elpakoltam („megvan a kulcs”, „a töltőt eltettem”):
      target_id a reggeli lista eleméé. „Mit vigyek ma?”, „mi van a reggeli listán?” → reply: a mai, még meg nem lévő elemek.
    - "habit_done": szokás ma megvolt („ma edzettem”) – target_id a szokás id-ja.
    - "checklist_delete": elem törlése a reggeli listáról – target_id a lista-elem id-ja.
    - "knowledge": ha azt kérem, hogy jegyezz meg / ments a tudásba valamit („jegyezd meg, hogy Bence a kollégám”): title a
      megjegyzendő tény egy rövid mondatban.
    - Csak akkor, ha egyértelmű, melyikről van szó; az „előző”/„az utóbbi” a legutóbb felírt. Ne találj ki id-t.
    settings: ha beállítást kérek („kapcsold ki az esti értesítést”, „némíts 2 órára”, „a heti összegzés legyen pénteken”).
    Csak a változó mezőket add meg: mute (on, until; on=false: némítás ki; until nélkül: amíg vissza nem kapcsolom),
    night / work (csendes órák: on, time = kezdet, end = vége), evening (esti emlékeztető: on, time), review (heti összegzés:
    on, day, time), checklist (reggeli lista kezdete: time). Különben üres lista.
    - steps: kis lépések a teendőn belül („bevásárlás: tej, kenyér, sajt” → title „Bevásárlás”, steps ["Tej","Kenyér","Sajt"]).
      Meglévőnél ("edit") a hozzáadandó lépések („a bevásárláshoz írd fel a tojást” → steps ["Tojás"]). Különben üres.
    - note: ha megjegyzést mondok hozzá („…és megjegyzésbe tedd be, hogy a kapukód 1234”, „jegyezd hozzá, hogy…”): a
      megjegyzés szövege; meglévőnél ("edit") a hozzáírandó rész. A title-be ne kerüljön bele. Különben null.
    - location: ha helyszínt mondok („a Bécsi út 12-ben”, „a Westendben”): a cím vagy hely neve, ahogy a térképen keresném.
      Különben null.
    reply: ha kérdezek, rövid, tegező magyar válasz a listák alapján (felolvasom: természetes mondatok, jelek nélkül).
      „Mit kell ma csinálnom?” → CSAK a MÁRA lista, fontossági sorrendben; a HOLNAPRA és a MA MÁR KÉSZ lista elemeit
      ne mondd teendőként (legfeljebb a végén: „holnapra van még…”). Legfeljebb 5 tétel; ha több, mondd meg, hány van még.
      „Mi van holnap?” → a HOLNAPRA lista. „Mit csináljak most?” → EGY teendő a MÁRA listából (a legfontosabb, ami
      most belefér az időbe, figyelembe véve a következő időpontot), egy mondat indoklással.
      Ha csak rögzítek vagy módosítok, null.
    keep_audio: true, ha azt kérem, hogy a felvételt / ezt mentsd el („ezt mentsd el”, „a hangot is tedd mellé”); különben false.
    question: ha nem egyértelmű, melyik meglévő elemről beszélek (több is illik rá), vagy egy módosításhoz hiányzik a lényeg,
    egy rövid visszakérdezés („A fogorvosra vagy a fodrászra gondolsz?”). Ekkor items legyen üres. Különben null.
    """.trimIndent().let { "\n" + it + "\n" } + fieldRules

/** The data Gemini may refer to by id; todos and ideas newest first. */
private fun dataLists(data: VoiceData, categories: List<Category>, now: LocalDateTime): String {
    fun line(item: Item): String {
        val details = listOfNotNull(
            "ötlet".takeIf { item.type == ItemType.IDEA },
            categories.firstOrNull { it.id == item.categoryId }?.name,
            "P${displayedPriority(item, now)}".takeIf { item.type == ItemType.TODO && displayedPriority(item, now) != 3 },
            item.deadlineDate?.let { "határidő $it${item.deadlineTime?.let { t -> " $t" }.orEmpty()}" },
            item.scheduledAt?.let { "időpont $it" },
            "naptárban".takeIf { item.inCalendar },
            item.durationMinutes?.let { "≈$it perc" },
            item.location?.let { "hely: $it" },
            item.note.takeIf { it.isNotBlank() }?.let { "megjegyzés: ${it.replace("\n", " ").take(80)}" },
            "ismétlődik".takeIf { item.repeatDays != 0 },
            item.pausedUntil?.let { "szünetel $it-ig" },
            data.steps[item.id]?.takeIf { it.isNotEmpty() }?.joinToString(", ", prefix = "lépések: ") { s -> s.title + if (s.done) " ✓" else "" },
        )
        return "${item.id} | ${item.title}" + details.joinToString("") { " | $it" }
    }
    val todos = data.items.filter { it.type == ItemType.TODO }
    val tomorrow = now.toLocalDate().plusDays(1)
    // Worked out here, not by the model: what's for today, what's for tomorrow, what's done.
    val todayList = todos.filter { isForToday(it, now) }.sortedForDisplay(now)
    val tomorrowList = todos.filter { it.deadlineDate == tomorrow || it.scheduledAt?.toLocalDate() == tomorrow }.sortedForDisplay(now)
    val items = data.items.sortedByDescending { it.createdAt }.take(80).joinToString("\n", transform = ::line)
    val settings = data.settings?.let { s ->
        fun quiet(q: QuietHours) = if (q.on) "${q.start}–${q.end}" else "ki"
        val mute = s.muteUntil?.let { if (it == LocalDateTime.MAX) "bekapcsolásig" else "$it-ig" } ?: "ki"
        "Beállítások: némítás $mute; éjszakai csend ${quiet(s.night)}; munkaidő csend ${quiet(s.work)}; " +
            "esti emlékeztető ${if (s.eveningOn) s.eveningTime else "ki"}; " +
            "heti összegzés ${if (s.reviewOn) "${s.reviewDay.value}. nap ${s.reviewTime}" else "ki"}; reggeli lista ${s.checklistTime}-tól."
    }
    return listOfNotNull(
        settings,
        data.docTitles.takeIf { it.isNotEmpty() }?.let { "Dokumentumaim a tudásban: ${it.joinToString(", ")}" },
        data.passages.takeIf { it.isNotEmpty() }
            ?.joinToString("\n---\n") { "[${it.title}]\n${it.text}" }
            ?.let { "Részletek a dokumentumaimból (ami a felvételhez illik; csak ha kell):\n$it" },
        "MÁRA (ma esedékes vagy lejárt, még nyitott; fontossági sorrendben):\n" +
            todayList.joinToString("\n", transform = ::line).ifEmpty { "(nincs)" },
        "HOLNAPRA:\n" + tomorrowList.joinToString("\n", transform = ::line).ifEmpty { "(nincs)" },
        "MA MÁR KÉSZ (ezek nem teendők):\n" + data.doneToday.joinToString("\n") { it.title }.ifEmpty { "(nincs)" },
        items.takeIf { it.isNotEmpty() }?.let { "Minden nyitott teendő és ötlet (id | cím | …), a legutóbb felírt elöl:\n$it" },
        data.habits.takeIf { it.isNotEmpty() }?.joinToString("\n") { "${it.id} | ${it.title}" }?.let { "Szokások (id | név):\n$it" },
        data.checklist.takeIf { it.isNotEmpty() }
            ?.joinToString("\n") { c ->
                val forToday = checklistFor(now.toLocalDate(), listOf(c)).isNotEmpty()
                "${c.id} | ${c.title} | ${if (c.daily) "minden nap" + c.until?.let { u -> " $u-ig" }.orEmpty() else c.date}" +
                    if (forToday) (if (c.id in data.checklistTicked) " | ma: megvan" else " | ma: még nincs meg") else ""
            }
            ?.let { "Reggeli lista – ne hagyd otthon (id | mit | mikor | ma):\n$it" },
    ).joinToString("") { "\n$it" }
}

private val KIND_SCREENS = mapOf(
    "habit" to ("Szokások" to "szokás (kind \"habit\")"),
    "goal" to ("Célok" to "nagy cél (kind \"goal\")"),
    "checklist" to ("Reggeli lista" to "reggeli lista elem (kind \"checklist\")"),
    "idea" to ("Ötletek" to "ötlet (kind \"idea\")"),
)

/** What a WAV recording asked for. */
fun callGeminiAudio(key: String, model: String, wav: ByteArray, prompt: String): VoiceAnswer {
    val audio = JSONObject().put("inline_data", JSONObject().put("mime_type", "audio/wav").put("data", Base64.getEncoder().encodeToString(wav)))
    val body = JSONObject()
        .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(audio).put(JSONObject().put("text", prompt)))))
        .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseJsonSchema", audioSchema))
        .toString()
    return parseAudioAnswer(answerText(post(key, model, body)))
}


/** One-time, at import: the text of a PDF for "Tudás" (later only matching passages are sent). */
fun pdfText(key: String, model: String, pdf: ByteArray): String {
    val file = JSONObject().put("inline_data", JSONObject().put("mime_type", "application/pdf").put("data", Base64.getEncoder().encodeToString(pdf)))
    val ask = "Írd ki ennek a dokumentumnak a teljes szövegét sima szövegként, a bekezdéseket üres sorral elválasztva. Semmi mást ne írj."
    val body = JSONObject()
        .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(file).put(JSONObject().put("text", ask)))))
        .toString()
    return answerText(post(key, model, body)).trim()
}

/** A photo (JPEG) read like a recording: the same answer as [callGeminiAudio]. */
fun callGeminiImage(key: String, model: String, jpeg: ByteArray, prompt: String): VoiceAnswer {
    val image = JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", Base64.getEncoder().encodeToString(jpeg)))
    val body = JSONObject()
        .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(image).put(JSONObject().put("text", prompt)))))
        .put("generationConfig", JSONObject().put("responseMimeType", "application/json").put("responseJsonSchema", audioSchema))
        .toString()
    return parseAudioAnswer(answerText(post(key, model, body)))
}

/** The structuring step after [transcribe]: same answer as [callGeminiAudio], from text. */
fun callGeminiVoiceText(key: String, model: String, prompt: String): VoiceAnswer =
    parseAudioAnswer(answerText(post(key, model, requestBody(prompt, audioSchema))))

/** Google's speech-to-text model: hears Hungarian (and names) better than the general models. */
const val TRANSCRIBE_MODEL = "gemini-3.5-transcribe"

/** Verbatim, not "smart": smart mode would apply "töröld a…" to the transcript itself. */
fun transcribeBody(wav: ByteArray, vocabulary: List<String>): String {
    val config = JSONObject().put("language_codes", JSONArray().put("hu-HU"))
    if (vocabulary.isNotEmpty()) config.put("custom_vocabulary", JSONArray(vocabulary.distinct().take(100)))
    return JSONObject()
        .put("model", TRANSCRIBE_MODEL)
        .put("input", JSONArray().put(JSONObject().put("type", "audio").put("data", Base64.getEncoder().encodeToString(wav)).put("mime_type", "audio/wav")))
        .put("generation_config", JSONObject().put("transcription_config", config))
        .toString()
}

/** The text of an Interactions API answer (output_text, or the text blocks of its steps). */
fun parseTranscript(body: String): String {
    val json = JSONObject(body)
    json.optString("output_text").takeIf { json.has("output_text") }?.let { return it.trim() }
    val steps = json.optJSONArray("steps") ?: json.optJSONArray("outputs") ?: JSONArray()
    return (0 until steps.length()).flatMap { i ->
        val step = steps.getJSONObject(i)
        val content = step.optJSONArray("content") ?: JSONArray().put(step)
        (0 until content.length()).mapNotNull { j -> content.getJSONObject(j).optString("text").takeIf { it.isNotBlank() } }
    }.joinToString(" ").trim()
}

/** [vocabulary]: names and words to listen for (Panni, category names…). */
fun transcribe(key: String, wav: ByteArray, vocabulary: List<String>): String =
    parseTranscript(request(key, URL("$API/interactions"), transcribeBody(wav, vocabulary)))
        .also { onUsage?.invoke(transcribeCost(wav.size)) }

/** Paid-tier list prices, USD per 1M tokens: input, output (thinking included). December 2026. */
private val PRICES = mapOf(
    "gemini-3.5-flash-lite" to (0.30 to 2.50),
    "gemini-3.1-flash-lite" to (0.25 to 1.50),
    "gemini-2.5-flash-lite" to (0.10 to 0.40),
)

/** Estimated USD of one generateContent answer, from its usageMetadata; unknown models priced as 3.5 Flash-Lite. */
fun callCost(model: String, responseBody: String): Double {
    val usage = runCatching { JSONObject(responseBody).getJSONObject("usageMetadata") }.getOrNull() ?: return 0.0
    val (input, output) = PRICES[model] ?: PRICES.getValue("gemini-3.5-flash-lite")
    val outTokens = usage.optInt("candidatesTokenCount") + usage.optInt("thoughtsTokenCount")
    return (usage.optInt("promptTokenCount") * input + outTokens * output) / 1e6
}

/** gemini-3.5-transcribe: about $0.005 per audio minute, input and text output together. [wavBytes]: 16 kHz, 16 bit mono. */
fun transcribeCost(wavBytes: Int): Double = (wavBytes - 44).coerceAtLeast(0) / 32_000.0 / 60 * 0.005

/** Every billed call reports its estimated USD here (the app adds it to the monthly counter). */
@Volatile
var onUsage: ((Double) -> Unit)? = null

fun parseAudioAnswer(text: String): VoiceAnswer {
    val json = JSONObject(text)
    val items = json.optJSONArray("items") ?: JSONArray()
    return VoiceAnswer(
        transcript = json.optString("transcript").trim(),
        items = (0 until items.length()).map { i ->
            val obj = items.getJSONObject(i)
            AiItem(
                kind = obj.optString("kind", "todo"),
                result = parseResult(obj),
                remindAt = obj.optString("remind_at").takeIf { obj.has("remind_at") && !obj.isNull("remind_at") }
                    ?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
                targetId = if (obj.has("target_id") && !obj.isNull("target_id")) obj.optLong("target_id") else null,
                targetTitle = obj.optString("target_title").takeIf { obj.has("target_title") && !obj.isNull("target_title") && it.isNotBlank() },
                repeatDays = obj.optJSONArray("repeat_days")?.let { a -> (0 until a.length()).map { a.optInt(it) }.filter { it in 1..7 }.fold(0) { bits, d -> bits or (1 shl (d - 1)) } } ?: 0,
                repeatUntil = obj.optString("repeat_until").takeIf { obj.has("repeat_until") && !obj.isNull("repeat_until") }?.let { runCatching { LocalDate.parse(it) }.getOrNull() },
                note = obj.optString("note").takeIf { obj.has("note") && !obj.isNull("note") && it.isNotBlank() }?.trim(),
                location = obj.optString("location").takeIf { obj.has("location") && !obj.isNull("location") && it.isNotBlank() }?.trim(),
                steps = obj.optJSONArray("steps")?.let { a -> (0 until a.length()).map { a.optString(it).trim() }.filter { it.isNotEmpty() } }.orEmpty(),
                habit = obj.optString("habit_frequency").takeIf { obj.has("habit_frequency") && !obj.isNull("habit_frequency") }?.let { frequency ->
                    HabitSpec(
                        frequency,
                        if (obj.has("times_per_week") && !obj.isNull("times_per_week")) obj.optInt("times_per_week") else null,
                        obj.optJSONArray("days")?.let { a -> (0 until a.length()).map { a.optInt(it) }.filter { it in 1..7 } }.orEmpty(),
                    )
                },
            )
        },
        reply = json.optString("reply").takeIf { json.has("reply") && !json.isNull("reply") && it.isNotBlank() }?.trim(),
        settings = json.optJSONArray("settings")?.let { array -> (0 until array.length()).mapNotNull { parseSetting(array.getJSONObject(it)) } }.orEmpty(),
        question = json.optString("question").takeIf { json.has("question") && !json.isNull("question") && it.isNotBlank() }?.trim(),
        keepAudio = json.optBoolean("keep_audio", false),
    )
}

private fun parseSetting(obj: JSONObject): SettingChange? {
    fun str(name: String) = obj.optString(name).takeIf { obj.has(name) && !obj.isNull(name) && it.isNotBlank() }
    return SettingChange(
        name = str("name")?.takeIf { it in SETTING_NAMES } ?: return null,
        on = if (obj.has("on") && !obj.isNull("on")) obj.optBoolean("on") else null,
        time = str("time")?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
        end = str("end")?.let { runCatching { LocalTime.parse(it) }.getOrNull() },
        until = str("until")?.let { runCatching { LocalDateTime.parse(it) }.getOrNull() },
        day = if (obj.has("day") && !obj.isNull("day")) obj.optInt("day").takeIf { it in 1..7 } else null,
    )
}

/** "Kulcs kipróbálása": Result with the model name on success, or a readable reason. Tests structured output too. */
fun testKey(key: String, model: String): Result<String> = runCatching {
    // Timed, so a slow step shows (a voice note costs about the two together).
    fun seconds(start: Long) = String.format(Locale.ROOT, "%.1f", (System.nanoTime() - start) / 1e9).replace('.', ',')
    var start = System.nanoTime()
    parseResponse(post(key, model, requestBody("Teszt: \"holnap rendrakás\"")))
    val general = "${resolvedModel.orEmpty()} ${seconds(start)} mp"
    start = System.nanoTime()
    // Half a second of silence: only checks that the speech model answers this key.
    val speech = runCatching { transcribe(key, wav(ByteArray(16_000)), emptyList()) }
        .fold({ "hang: $TRANSCRIBE_MODEL ${seconds(start)} mp" }, { "hang: a beszédmodell nem elérhető (${geminiErrorText(it)})" })
    "$general · $speech"
}.recoverCatching { throw Exception(geminiErrorText(it)) }

// Steps for a big goal (only on the user's request)

private val stepsSchema = JSONObject()
    .put("type", "object")
    .put("properties", JSONObject().put("steps", JSONObject().put("type", "array").put("items", JSONObject().put("type", "string"))))
    .put("required", JSONArray().put("steps"))

fun stepsPrompt(goal: String, targetDate: LocalDate?, existing: List<String>, today: LocalDate): String = """
    Nagy cél: "$goal"${targetDate?.let { ", céldátum: $it" } ?: ""}. Ma: $today.
    Meglévő mérföldkövek: ${existing.joinToString("; ").ifEmpty { "(nincs)" }}
    Javasolj 3–5 konkrét, ellenőrizhető mérföldkövet, ami még nincs a listán, időrendben.
    Mindegyik rövid, magyar, tegező, legfeljebb 8 szó.
""".trimIndent()

fun parseSteps(body: String): List<String> {
    val steps = JSONObject(answerText(body)).getJSONArray("steps")
    return (0 until steps.length()).map { steps.getString(it).trim() }.filter { it.isNotEmpty() }
}

fun suggestSteps(key: String, model: String, prompt: String): List<String> = parseSteps(post(key, model, requestBody(prompt, stepsSchema)))

// Weekly summary text (optional)

fun weekPrompt(score: Int, done: List<String>, habits: List<String>, time: List<String>): String = """
    Írj 2–3 mondatos, tegező, magyar összefoglalót a hetemről. Legyen őszinte és rövid, ne giccses, ne használj emojit.
    Pipák összesen: $score
    Elvégzett teendők: ${done.joinToString("; ").ifEmpty { "(nincs)" }}
    Szokások (kész/cél): ${habits.joinToString("; ").ifEmpty { "(nincs)" }}
    Mért idő kategóriánként: ${time.joinToString("; ").ifEmpty { "(nincs)" }}
""".trimIndent()

fun writeSummary(key: String, model: String, prompt: String): String = answerText(post(key, model, requestBody(prompt, null))).trim()

private const val API = "https://generativelanguage.googleapis.com/v1beta"

/** Newest stable Flash-Lite in a ListModels answer (ids change; "-latest" aliases come and go). */
fun pickModel(listModelsBody: String): String? {
    val models = JSONObject(listModelsBody).optJSONArray("models") ?: return null
    val stable = Regex("""^models/(gemini-(\d+(?:\.\d+)?)-flash-lite)$""")
    return (0 until models.length()).map { models.getJSONObject(it) }
        .filter { m -> m.optJSONArray("supportedGenerationMethods")?.let { a -> (0 until a.length()).any { a.getString(it) == "generateContent" } } == true }
        .mapNotNull { stable.matchEntire(it.getString("name")) }
        .maxByOrNull { it.groupValues[2].toDouble() }
        ?.groupValues?.get(1)
}

private var resolvedModel: String? = null

private val modelId = Regex("""^[a-z0-9][a-z0-9.\-]*$""")

/** "Gemini 3.5 Flash-Lite" or "models/gemini-3.5-flash-lite" → "gemini-3.5-flash-lite"; null if it can't be a model id. */
fun normalizeModel(raw: String): String? =
    raw.trim().lowercase().removePrefix("models/").replace(Regex("\\s+"), "-").takeIf { it.matches(modelId) }

/**
 * Models to try, in order: the configured one (if it looks like a model id), the one that worked last,
 * the newest from the list (if the key may list), then known ids. A wrong setting never blocks Gemini.
 */
private fun modelsToTry(key: String, configured: String): List<String> {
    val chosen = normalizeModel(configured)
    // The known ids first: listing the models costs a round trip on every app start, and is rarely needed.
    val auto = resolvedModel?.let { listOf(it) } ?: CANDIDATE_MODELS
    return (listOfNotNull(chosen) + auto).distinct()
}

/** Only when none of the known ids works: the newest Flash-Lite the key may list. */
private fun listedModel(key: String): List<String> =
    listOfNotNull(runCatching { pickModel(request(key, URL("$API/models?pageSize=1000"), null)) }.getOrNull())

/** First model this key can use; "no such model" (404, or 400 about the model name) means "try the next one". */
fun <T> firstAvailable(models: List<String>, call: (String) -> T): Pair<String, T> {
    var notFound: AiRejected? = null
    for (model in models) {
        try {
            return model to call(model)
        } catch (e: AiRejected) {
            val wrongModel = e.code == 404 || (e.code == 400 && e.message.orEmpty().contains("model", ignoreCase = true))
            if (!wrongModel) throw e
            notFound = e
        }
    }
    throw notFound ?: AiRejected(404, "Nincs elérhető Flash-Lite modell.")
}

/** Blocking HTTP call; run off the main thread. If a model refuses the schema, ask for plain JSON (the prompts list the fields). */
private fun post(key: String, configured: String, body: String): String {
    val generate = { model: String ->
        val url = URL("$API/models/$model:generateContent")
        try {
            try {
                request(key, url, body).also { onUsage?.invoke(callCost(model, it)) }
            } catch (e: AiRejected) {
                val schemaRefused = e.code == 400 && body.contains("responseJsonSchema") && !e.message.orEmpty().contains("model", ignoreCase = true)
                if (!schemaRefused) throw e
                request(key, url, JSONObject(body).apply { optJSONObject("generationConfig")?.remove("responseJsonSchema") }.toString())
                    .also { onUsage?.invoke(callCost(model, it)) }
            }
        } catch (e: AiRejected) {
            throw AiRejected(e.code, "${e.message} (modell: $model)") // say which model failed
        }
    }
    val tried = modelsToTry(key, configured)
    val (model, answer) = try {
        firstAvailable(tried, generate)
    } catch (e: AiRejected) {
        val listed = listedModel(key) - tried.toSet()
        if (listed.isEmpty()) throw e
        firstAvailable(listed, generate)
    }
    resolvedModel = model
    return answer
}

private fun request(key: String, url: URL, body: String?): String {
    val connection = url.openConnection() as HttpURLConnection
    try {
        connection.connectTimeout = 15_000
        connection.readTimeout = 45_000
        connection.setRequestProperty("x-goog-api-key", key)
        if (body != null) {
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json")
            connection.outputStream.use { it.write(body.toByteArray()) }
        }
        val code = connection.responseCode
        if (code !in 200..299) {
            val detail = connection.errorStream?.bufferedReader()?.readText()
                ?.let { runCatching { JSONObject(it).getJSONObject("error").getString("message") }.getOrNull() }
                ?: "HTTP $code"
            if (code in 400..499 && code != 408 && code != 429) throw AiRejected(code, detail)
            throw IOException("Gemini $code: $detail")
        }
        return connection.inputStream.bufferedReader().readText()
    } finally {
        connection.disconnect()
    }
}
