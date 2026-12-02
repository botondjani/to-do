package io.github.botondjani.todo.data

import androidx.test.core.app.ApplicationProvider
import io.github.botondjani.todo.App
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StepsTest {
    @Test fun stepsGoWithTheirTodo() = runBlocking {
        val dao = ApplicationProvider.getApplicationContext<App>().db.dao()
        val id = dao.insert(Item(title = "Bevásárlás"))
        dao.insert(Step(itemId = id, title = "Tej"))
        dao.insert(Step(itemId = id, title = "Kenyér", done = true))
        assertEquals(listOf("Tej", "Kenyér"), dao.steps(id).first().map { it.title })
        dao.delete(dao.item(id)!!)
        assertEquals(emptyList<Step>(), dao.steps().first())
    }
}
