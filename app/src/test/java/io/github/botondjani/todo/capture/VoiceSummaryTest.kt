package io.github.botondjani.todo.capture

import io.github.botondjani.todo.data.ChecklistItem
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemType
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the notification says when the capture screen was closed before the result came. */
class VoiceSummaryTest {
    @Test fun oneThing() = assertEquals("Mentve" to "Bence felhívása", Voice.summary(CaptureState.Saved(listOf(Item(title = "Bence felhívása")))))

    @Test fun severalThings() {
        val saved = CaptureState.Saved(
            listOf(Item(title = "Óraterv nyomtatása"), Item(title = "Társas", type = ItemType.IDEA)),
            listOf(ChecklistItem(title = "Óraterv")),
            listOf(Change("Fogorvos", "Törölve") {}),
        )
        assertEquals(
            "Mentve: 4 dolog" to "Óraterv nyomtatása\nÖtlet: Társas\nReggeli lista: Óraterv\nTörölve: Fogorvos",
            Voice.summary(saved),
        )
    }

    @Test fun answer() = assertEquals("Holnap 9-kor fogorvos." to "Holnap 9-kor fogorvos.", Voice.summary(CaptureState.Saved(emptyList(), reply = "Holnap 9-kor fogorvos.")))
}
