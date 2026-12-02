package io.github.botondjani.todo.data

import org.junit.Assert.assertEquals
import org.junit.Test

class QuickTest {
    @Test fun fewMinuteJobs() {
        listOf(
            "Este meg kell kérdezni a mamát, hova mennek nyáron",
            "Mama megkérdezése a nyári útról",
            "Pénz kivétele a perselyből",
            "Felhívni Bencét",
            "Számla befizetése",
            "Időpont lefoglalása a fodrászhoz",
        ).forEach { assertEquals(it, true, looksQuick(it)) }
    }

    @Test fun notQuick() {
        listOf("Takarítás", "Óraterv kinyomtatása", "Prezentáció elkészítése", "Edzés").forEach { assertEquals(it, false, looksQuick(it)) }
        assertEquals(false, looksQuick("Felhívni a szolgáltatót", minutes = 60)) // a long estimate overrules
    }
}
