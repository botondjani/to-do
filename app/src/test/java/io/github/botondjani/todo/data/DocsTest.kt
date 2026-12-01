package io.github.botondjani.todo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocsTest {
    private val docs = listOf(
        KnowledgeDoc(1, "Órarend", "Panni órái: kedden és csütörtökön 10-kor a Petőfi suliban.\n\nAz óraterveket előtte nap kell kinyomtatni."),
        KnowledgeDoc(2, "Lakás", "A kazán szervize évente októberben esedékes.\n\nA közös költség havonta 15-éig fizetendő."),
    )

    @Test fun matchingPassageOnly() {
        val found = relevantPassages(docs, "mikor van Panninak órája?")
        assertEquals(listOf("Órarend"), found.map { it.title })
        assertTrue(found.single().text.contains("kedden"))
    }

    @Test fun nothingWhenOnlyCommonWords() {
        assertTrue(relevantPassages(docs, "holnap el kell vinni a ruhát").isEmpty())
    }

    @Test fun capsTheSize() {
        val big = listOf(KnowledgeDoc(1, "Lakás", (1..20).joinToString("\n\n") { (if (it <= 5) "kazán szerviz " else "egyéb ") + "x".repeat(600) }))
        val found = relevantPassages(big, "kazán szerviz", maxChars = 1500)
        assertTrue(found.sumOf { it.text.length } <= 1500 && found.isNotEmpty())
    }

    @Test fun chunksStayShort() {
        val parts = chunks((1..10).joinToString("\n\n") { "y".repeat(300) } + "\n\n" + "z".repeat(2000))
        assertTrue(parts.all { it.length <= 700 + 2 + 700 })
        assertTrue(parts.joinToString("").count { it == 'z' } == 2000)
    }
}
