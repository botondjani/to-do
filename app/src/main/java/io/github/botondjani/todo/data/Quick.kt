package io.github.botondjani.todo.data

/**
 * Sounds like a few-minute job: asking, calling, a message, paying, booking, taking something out.
 * The backup for Gemini (and its only judge offline); a long estimate overrules it.
 */
private val quickVerbs = listOf(
    "megkerdez", "kerdezd", "kerdezz", "kerdezni", "felhiv", "hivd fel", "hivj", "szolj", "szolni", "uzen", "uzenj",
    "irj ", "irjak", "visszair", "kuldd", "kuldj", "kuldeni", "elkuld", "utal", "befizet", "fizesd", "kivesz", "kivenni",
    "kivet", "kidob", "lefoglal", "foglalj", "foglalni", "lemond", "visszaigazol", "megrendel", "rendeld", "kifizet",
)

fun looksQuick(text: String, minutes: Int? = null): Boolean {
    if (minutes != null && minutes > 15) return false
    val key = searchKey(text) + " "
    return quickVerbs.any { it in key }
}
