package io.github.botondjani.todo.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import io.github.botondjani.todo.App
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** Phase 10 criterion: export → data changes/lost → import → everything is back. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class BackupTest {
    private val app = ApplicationProvider.getApplicationContext<App>()

    @Test fun exportThenRestore() = runBlocking {
        val dao = app.db.dao()
        dao.upsert(Category(1, "Otthon", 0))
        dao.insert(Item(title = "Rendrakás", categoryId = 1))
        dao.upsert(Habit(1, "Edzés"))
        dao.toggleHabit(1, java.time.LocalDate.of(2026, 11, 30))
        dao.upsert(Goal(1, "Balatonman 2027"))

        val backup = ByteArrayOutputStream().also { Backup.export(app, it) }.toByteArray()

        dao.insert(Item(title = "Később jött"))
        dao.delete(Habit(1, "Edzés"))

        assertNull(Backup.stage(app, ByteArrayInputStream("nem adatbázis".toByteArray())))
        val staged = assertNotNullAndGet(Backup.stage(app, ByteArrayInputStream(backup)))
        Backup.replace(app, staged)

        val restored = Room.databaseBuilder(app, AppDatabase::class.java, DB_NAME).allowMainThreadQueries().build()
        val r = restored.dao()
        assertEquals(listOf("Rendrakás"), r.openTodosNow().map { it.title })
        assertEquals(listOf("Edzés"), r.habits().first().map { it.title })
        assertEquals(1, r.habitLogs().first().size)
        assertEquals(listOf("Balatonman 2027"), r.openGoals().first().map { it.title })
        assertEquals(listOf("Otthon"), r.categories().first().map { it.name })
        restored.close()
    }

    private fun <T> assertNotNullAndGet(value: T?): T {
        assertNotNull(value)
        return value!!
    }
}
