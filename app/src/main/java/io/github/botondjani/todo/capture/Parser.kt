package io.github.botondjani.todo.capture

import io.github.botondjani.todo.data.looksQuick
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.EVERY_DAY
import io.github.botondjani.todo.data.WEEKDAYS
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.Place
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.MonthDay

data class Parsed(
    val title: String,
    val type: ItemType = ItemType.TODO,
    val categoryId: Long? = null,
    val priority: Int? = null,
    val date: LocalDate? = null,
    val time: LocalTime? = null,
    /** Time without "-ig": an appointment, not a deadline. */
    val scheduled: Boolean = false,
    val placeId: Long? = null,
    /** "minden reggel", "hétfőnként": weekday bits (see Repeat.kt); [time] is then the daily reminder. */
    val repeatDays: Int = 0,
    /** "Minden reggel emlékeztess…" without a time or "feladat": a daily item on the morning checklist, not a todo. */
    val morningList: Boolean = false,
    /** "…és megjegyzésbe tedd be, hogy XY": XY. */
    val note: String = "",
    /** "…tedd be a naptárba": its appointment goes into the phone's calendar. */
    val calendar: Boolean = false,
) {
    /** A repeating one still needs [startRepeat] (it knows today). */
    fun toItem(): Item {
        val todo = type == ItemType.TODO
        if (todo && repeatDays != 0) {
            return Item(type = type, title = title, categoryId = categoryId, priority = priority ?: 3, placeId = placeId, repeatDays = repeatDays, repeatTime = time, note = note)
        }
        val appointment = todo && scheduled && date != null && time != null
        return Item(
            type = type,
            title = title,
            categoryId = categoryId,
            priority = priority ?: 3,
            deadlineDate = date.takeIf { todo && !appointment },
            deadlineTime = time.takeIf { todo && !appointment && date != null },
            scheduledAt = if (appointment) date.atTime(time) else null,
            placeId = placeId.takeIf { todo },
            note = note,
            quick = todo && looksQuick(title),
            inCalendar = appointment && calendar,
        )
    }
}

private val weekdays = listOf(
    "hétfő" to DayOfWeek.MONDAY, "kedd" to DayOfWeek.TUESDAY, "szerd" to DayOfWeek.WEDNESDAY,
    "csütörtök" to DayOfWeek.THURSDAY, "péntek" to DayOfWeek.FRIDAY, "szombat" to DayOfWeek.SATURDAY,
    "vasárnap" to DayOfWeek.SUNDAY,
)
private val monthPrefixes = listOf("jan", "feb", "márc", "ápr", "máj", "jún", "júl", "aug", "szept", "okt", "nov", "dec")
private val numberWords = mapOf(
    "egy" to 1, "kettő" to 2, "két" to 2, "három" to 3, "négy" to 4, "öt" to 5, "hat" to 6, "hét" to 7,
    "nyolc" to 8, "kilenc" to 9, "tíz" to 10, "tizenegy" to 11, "tizenkettő" to 12,
)
private val dayToken = Regex("""^(\d{1,2})(-\p{L}+)?$""")
private val timeToken = Regex("""^(\d{1,2})(?::(\d{2}))?(-?(kor|ra|re|ig|órakor|órára))?$""")
private val categorySuffixes = setOf(
    "", "i", "ba", "be", "ban", "ben", "ra", "re", "ról", "ről", "hoz", "hez", "höz", "nak", "nek", "nál", "nél",
    "on", "en", "ön", "n", "ok", "ek", "ök", "k", "os", "es", "ös", "as", "ként", "ig", "val", "vel", "ból", "ből",
    "tól", "től", "t", "ot", "et", "öt", "at",
)
private val categoryBefore = setOf("a", "az", "kategória", "projekt")
private val categoryAfter = setOf(
    "alatt", "alá", "kategória", "kategóriába", "kategóriában", "kategóriához", "projekt", "projektbe", "projektben",
    "projekthez", "lista", "listára", "listába", "listához",
)
private val placeBefore = setOf("ha", "a", "az", "amikor", "mikor")
private val placeAfter = setOf("vagy", "leszel", "jársz", "vagyok", "leszek")
private val leadingFillers = setOf(
    "új", "teendő", "feladat", "teendőként", "feladatként", "emlékeztess", "emlékeztető", "hogy", "kell",
)
private val pmWords = setOf("délután", "este")
private val dayPartWords = pmWords + setOf("reggel", "délelőtt", "éjjel")
/** Only the asking form counts ("és megjegyzésbe tedd be, hogy…", "megjegyzés: …"), not the word in a title. */
/** "…, tedd be a naptárba", "és írd be a naptárba is": asks for the calendar; not part of the title. */
private val calendarAsk = Regex("""[,.]?\s*(?:és\s+)?(?:(?:tedd|írd|rakd)\s+(?:be\s+|fel\s+)?)?(?:a\s+)?naptár(?:ba|amba)(?:\s+is)?\b""", RegexOption.IGNORE_CASE)

private val noteTail = Regex("""[,.]?\s*(?:(?:és\s+)?(?:a\s+)?megjegyzés\p{L}*\s+(?:tedd|írd|rakd)\s+(?:be|bele|hozzá)|és\s+(?:a\s+)?megjegyzés\p{L}*|megjegyzés\s*:)\s*,?\s*(?:hogy\s+)?(.*)$""", RegexOption.IGNORE_CASE)

/** Asking for a standing task ("állandó feladat") makes a repeating todo, not a checklist item. */
private val taskWords = listOf("feladat", "teendő", "állandó", "ismétlődő")
private val partTimes = mapOf(
    "reggel" to LocalTime.of(8, 0), "délelőtt" to LocalTime.of(10, 0), "délután" to LocalTime.of(15, 0),
    "este" to LocalTime.of(20, 0), "éjjel" to LocalTime.of(22, 0),
)

/** Capitalized words in the knowledge text ("Panni a barátnőm, Bence a kollégám") are names to spell right. */
fun knowledgeNames(knowledge: String): List<String> =
    Regex("""\b\p{Lu}[\p{L}-]{2,}""").findAll(knowledge).map { it.value }
        .filter { it.lowercase() !in sentenceStarters }.distinct().toList()

/** Capitalized only because a sentence starts with them. */
private val sentenceStarters = setOf("az", "egy", "ez", "ezt", "ha", "ma", "holnap", "nem", "igen", "minden", "amikor", "mert", "hogy", "neki", "nekem", "én", "te", "ő", "mi", "ti", "ők")

/**
 * Normal Hungarian casing: not ALL CAPS, first letter capital, known names capitalized
 * with their suffixes ("panninak" → "Panninak").
 */
fun tidyTitle(title: String, names: List<String> = emptyList()): String {
    val letters = title.filter { it.isLetter() }
    var t = if (letters.length > 3 && letters.all { it.isUpperCase() }) title.lowercase() else title
    t = t.split(" ").joinToString(" ") { word ->
        val lower = word.lowercase()
        val isName = names.any { name ->
            val n = name.lowercase()
            // Suffixes may lengthen the last vowel: Bence → Bencét, Panna → Pannának.
            val stems = listOf(n) + if (n.last() in "ae") listOf(n.dropLast(1) + if (n.last() == 'a') "á" else "é") else emptyList()
            stems.any { lower.startsWith(it) && lower.length - it.length <= 6 }
        }
        if (isName) word.replaceFirstChar { it.uppercaseChar() } else word
    }
    return t.trim().replaceFirstChar { it.uppercaseChar() }
}

/**
 * Rule-based Hungarian parser for offline capture. Unknown parts stay in the title.
 * Example: "a startupok alatt új teendő, emailek kiküldése péntekig".
 */
fun parse(text: String, categories: List<Category>, now: LocalDateTime, places: List<Place> = emptyList(), names: List<String> = emptyList()): Parsed {
    // "…és megjegyzésbe tedd be, hogy XY": XY is the note; the rest is parsed as usual.
    val noteMatch = noteTail.find(text)
    if (noteMatch != null && noteMatch.groupValues[1].isNotBlank()) {
        return parse(text.substring(0, noteMatch.range.first), categories, now, places, names).copy(note = noteMatch.groupValues[1].trim().replaceFirstChar { it.uppercase() })
    }
    calendarAsk.find(text)?.let { asked ->
        return parse(text.removeRange(asked.range), categories, now, places, names).copy(calendar = true)
    }
    val raw = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    val words = raw.map { it.lowercase().trim(',', '.', '!', '?', ':', ';') }
    val used = BooleanArray(words.size)
    val today = now.toLocalDate()
    fun at(i: Int) = words.getOrNull(i)
    fun free(i: Int) = i in words.indices && !used[i]
    fun use(vararg indices: Int) = indices.forEach { if (it in words.indices) used[it] = true }

    // Type
    var type = ItemType.TODO
    if (words.firstOrNull()?.startsWith("ötlet") == true) {
        type = ItemType.IDEA
        use(0)
    }
    for (i in words.indices) if (words[i] == "majd" && at(i + 1) == "egyszer") {
        type = ItemType.IDEA
        use(i, i + 1)
    }

    // Priority
    var priority: Int? = null
    for (i in words.indices) {
        if (!free(i)) continue
        val pair = "${words[i]} ${at(i + 1)}"
        when {
            pair == "nagyon fontos" -> { priority = 5; use(i, i + 1) }
            pair == "nem sürgős" -> { priority = 2; use(i, i + 1) }
            words[i] == "sürgős" || words[i] == "sürgősen" -> { priority = 5; use(i) }
            words[i] == "fontos" -> { priority = priority ?: 4; use(i) }
            words[i] == "ráér" -> { priority = 2; use(i) }
        }
    }

    /** Index range of [name] in the words (suffixed last word allowed), or null. */
    fun find(name: String): IntRange? {
        val parts = name.lowercase().split(Regex("\\s+"))
        val last = parts.last()
        val bases = listOf(last) + if (last.length > 3 && last.last() in "ae") {
            listOf(last.dropLast(1) + if (last.last() == 'a') "á" else "é")
        } else {
            emptyList()
        }
        for (i in words.indices) {
            val end = i + parts.size - 1
            if (end >= words.size || (i..end).any { used[it] }) continue
            val prefixOk = (0 until parts.size - 1).all { words[i + it] == parts[it] }
            if (prefixOk && bases.any { words[end].startsWith(it) && words[end].removePrefix(it) in categorySuffixes }) return i..end
        }
        return null
    }

    // Place ("ha a boltnál vagy")
    var placeId: Long? = null
    for (place in places) {
        val range = find(place.name) ?: continue
        placeId = place.id
        range.forEach { use(it) }
        var b = range.first - 1
        while (free(b) && words[b] in placeBefore) use(b--)
        if (free(range.last + 1) && words[range.last + 1] in placeAfter) use(range.last + 1)
        break
    }

    // Category
    var categoryId: Long? = null
    val categoryTokens = mutableListOf<Int>()
    run {
        for (category in categories) {
            val name = category.name.lowercase().split(Regex("\\s+"))
            val last = name.last()
            val bases = listOf(last) + if (last.length > 3 && last.last() in "ae") {
                listOf(last.dropLast(1) + if (last.last() == 'a') "á" else "é")
            } else {
                emptyList()
            }
            for (i in words.indices) {
                val end = i + name.size - 1
                if (end >= words.size || (i..end).any { used[it] }) continue
                val prefixOk = (0 until name.size - 1).all { words[i + it] == name[it] }
                val lastOk = bases.any { words[end].startsWith(it) && words[end].removePrefix(it) in categorySuffixes }
                if (prefixOk && lastOk) {
                    categoryId = category.id
                    (i..end).forEach { categoryTokens += it; use(it) }
                    var b = i - 1
                    while (free(b) && words[b] in categoryBefore) use(b--)
                    if (free(end + 1) && words[end + 1] in categoryAfter) use(end + 1)
                    return@run
                }
            }
        }
    }

    // Repeat: "minden reggel", "naponta", "hétköznap", "minden hétfőn" (the time of day is read below)
    var repeatDays = 0
    var repeatPart: Int? = null
    for (i in words.indices) {
        if (!free(i)) continue
        val w = words[i]
        val next = at(i + 1)
        when {
            w == "naponta" || w == "mindennap" || w == "mindennapra" -> { repeatDays = EVERY_DAY; use(i) }
            w.startsWith("hétköznap") -> { repeatDays = WEEKDAYS; use(i) }
            w == "reggelente" -> { repeatDays = EVERY_DAY; use(i); repeatPart = -1 }
            w.endsWith("nként") && weekdays.any { (stem, _) -> w.startsWith(stem) } ->
                weekdays.first { (stem, _) -> w.startsWith(stem) }.let { repeatDays = repeatDays or (1 shl (it.second.value - 1)); use(i) }
            w == "minden" && next != null -> {
                val weekday = weekdays.firstOrNull { (stem, _) -> next.startsWith(stem) && next.length - stem.length <= 4 }
                when {
                    weekday != null -> { repeatDays = repeatDays or (1 shl (weekday.second.value - 1)); use(i, i + 1) }
                    next.startsWith("nap") -> { repeatDays = EVERY_DAY; use(i, i + 1) }
                    next in dayPartWords -> { repeatDays = EVERY_DAY; use(i); repeatPart = i + 1 }
                }
            }
        }
    }

    // Date
    var date: LocalDate? = null
    var until = false // "-ig": a deadline
    fun setDate(d: LocalDate, vararg indices: Int) {
        if (date == null) {
            date = d
            until = indices.any { words[it].endsWith("ig") }
        }
        use(*indices)
    }
    for (i in words.indices) {
        if (!free(i)) continue
        val w = words[i]
        val next = at(i + 1)
        val count = w.toIntOrNull() ?: numberWords[w]
        when {
            w == "ma" || w == "mára" -> setDate(today, i)
            w == "estig" -> setDate(today, i)
            w == "holnapután" || w == "holnaputánra" -> setDate(today.plusDays(2), i)
            w.startsWith("holnap") -> setDate(today.plusDays(1), i)
            w.startsWith("hétvég") -> setDate(today.plusDays(daysUntil(today, DayOfWeek.SATURDAY, true)), i)
            w == "jövő" && next in setOf("hét", "héten", "hétre", "hétig") ->
                setDate(today.plusDays(daysUntil(today, DayOfWeek.MONDAY, false)), i, i + 1)
            count != null && next?.startsWith("nap") == true && at(i + 2) == "múlva" ->
                setDate(today.plusDays(count.toLong()), i, i + 1, i + 2)
            count != null && next == "hét" && at(i + 2) == "múlva" ->
                setDate(today.plusWeeks(count.toLong()), i, i + 1, i + 2)
            else -> {
                val weekday = weekdays.firstOrNull { (stem, _) -> w.startsWith(stem) && w.length - stem.length <= 4 }
                val month = monthPrefixes.indexOfFirst { w.startsWith(it) } + 1
                val day = next?.let { dayToken.matchEntire(it) }?.groupValues?.get(1)?.toInt()
                if (weekday != null) {
                    var d = today.plusDays(daysUntil(today, weekday.second, w.endsWith("ig")))
                    val nextWeek = at(i - 1) == "jövő" && free(i - 1)
                    if (nextWeek) d = d.plusWeeks(if (d.minusWeeks(1) >= today) 0 else 1)
                    setDate(d, i)
                    if (nextWeek) use(i - 1)
                } else if (month > 0 && day != null && runCatching { MonthDay.of(month, day) }.isSuccess) {
                    var d = MonthDay.of(month, day).atYear(today.year)
                    if (d < today) d = d.plusYears(1)
                    setDate(d, i, i + 1)
                }
            }
        }
    }

    // Time
    var time: LocalTime? = null
    for (i in words.indices) {
        if (!free(i) || time != null) continue
        val w = words[i]
        val next = at(i + 1)
        var hour: Int? = null
        var minute = 0
        val indices = mutableListOf(i)
        val match = timeToken.matchEntire(w)
        val unitNext = next in setOf("órakor", "óra", "órára", "kor")
        if (w == "délben") {
            hour = 12
        } else if (match != null && (match.groupValues[2].isNotEmpty() || match.groupValues[3].isNotEmpty() || unitNext)) {
            hour = match.groupValues[1].toInt()
            minute = match.groupValues[2].toIntOrNull() ?: 0
            if (unitNext) indices += i + 1
        } else if (w.endsWith("kor") && numberWords.containsKey(w.removeSuffix("kor"))) {
            hour = numberWords.getValue(w.removeSuffix("kor"))
        } else if (numberWords.containsKey(w) && unitNext) {
            hour = numberWords.getValue(w)
            indices += i + 1
        }
        if (hour == null || hour > 23 || minute > 59) continue
        if (at(i - 1) == "fél" && free(i - 1)) {
            hour = (hour + 23) % 24
            minute = 30
            indices += i - 1
        }
        val partIndex = listOf(indices.min() - 1, indices.max() + 1).firstOrNull { free(it) && words[it] in dayPartWords }
        val part = partIndex?.let { words[it] }
        if (partIndex != null) indices += partIndex
        if (hour in 1..11 && (part in pmWords || (part == null && hour <= 7 && w != "délben"))) hour += 12
        time = LocalTime.of(hour, minute)
        if (w.endsWith("ig")) until = true
        use(*indices.toIntArray())
    }
    // Every morning, no time, no "feladat": something to do before leaving → the morning checklist.
    val morningList = repeatDays == EVERY_DAY && time == null && (repeatPart == -1 || repeatPart?.let { words[it] } == "reggel") &&
        words.none { w -> taskWords.any { w.startsWith(it) } }
    if (repeatDays != 0) {
        // "minden reggel" without a time: the part of the day decides.
        val part = repeatPart?.takeIf { free(it) }
        if (time == null && part != null) time = partTimes[words[part]]
        part?.let { use(it) }
    } else if (time != null && date == null) {
        date = if (time > now.toLocalTime()) today else today.plusDays(1)
    }

    // Title
    var rest = words.indices.filter { !used[it] }
    rest = rest.dropWhile { words[it] in leadingFillers }
    if (rest.isEmpty()) rest = categoryTokens
    val title = if (rest.isEmpty()) text.trim() else rest.joinToString(" ") { raw[it] }
    return Parsed(
        title = tidyTitle(title.trim(' ', ',', '.', ':', ';', '-'), names),
        type = type,
        categoryId = categoryId,
        priority = priority,
        date = date,
        time = time,
        scheduled = time != null && !until && repeatDays == 0,
        repeatDays = repeatDays,
        morningList = morningList,
        placeId = placeId,
    )
}

/** Days until the next [target] weekday; 0 if today and [includeToday]. */
private fun daysUntil(today: LocalDate, target: DayOfWeek, includeToday: Boolean): Long {
    val d = ((target.value - today.dayOfWeek.value + 7) % 7).toLong()
    return if (d == 0L && !includeToday) 7 else d
}
