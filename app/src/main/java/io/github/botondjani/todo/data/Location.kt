package io.github.botondjani.todo.data

import android.net.Uri

/** A link opens as it is; an address becomes a Google Maps search. */
fun mapsUri(location: String): Uri =
    if (location.startsWith("http://") || location.startsWith("https://") || location.startsWith("geo:")) {
        Uri.parse(location.trim())
    } else {
        Uri.parse("https://www.google.com/maps/search/?api=1&query=" + Uri.encode(location.trim()))
    }

/** Short text for a row: "Térkép" for a link, the address itself otherwise. */
fun locationLabel(location: String): String = if (location.contains("://") || location.startsWith("geo:")) "Térkép" else location

private val mapsLink = Regex("""https?://(maps\.app\.goo\.gl|goo\.gl/maps|(www\.)?google\.[a-z.]+/maps|maps\.google\.[a-z.]+)\S*""")

/**
 * Text shared from another app (Google Maps: "Place name\nhttps://maps.app.goo.gl/…"):
 * a Maps link becomes the location, the rest the title.
 */
fun itemFromShared(text: String): Item {
    val link = mapsLink.find(text)?.value
    val rest = (if (link != null) text.replace(link, "") else text).lines().map { it.trim() }.filter { it.isNotEmpty() }
    return Item(title = rest.firstOrNull().orEmpty().take(120), note = rest.drop(1).joinToString("\n"), location = link)
}
