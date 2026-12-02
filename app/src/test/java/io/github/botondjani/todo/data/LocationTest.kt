package io.github.botondjani.todo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocationTest {
    @Test fun sharedFromMaps() {
        val item = itemFromShared("Westend\nVáci út 1-3, Budapest\nhttps://maps.app.goo.gl/AbC123")
        assertEquals("Westend", item.title)
        assertEquals("https://maps.app.goo.gl/AbC123", item.location)
        assertEquals("Váci út 1-3, Budapest", item.note)
    }

    @Test fun sharedPlainText() {
        val item = itemFromShared("Megnézni ezt a cikket")
        assertEquals("Megnézni ezt a cikket", item.title)
        assertNull(item.location)
    }

    @Test fun addressOrLink() {
        assertEquals("https://maps.app.goo.gl/AbC123", mapsUri("https://maps.app.goo.gl/AbC123").toString())
        assertEquals("Bécsi út 12", mapsUri("Bécsi út 12").getQueryParameter("query"))
        assertEquals("Térkép", locationLabel("https://maps.app.goo.gl/AbC123"))
        assertEquals("Bécsi út 12", locationLabel("Bécsi út 12"))
    }
}
