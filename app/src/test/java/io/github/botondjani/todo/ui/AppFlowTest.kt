package io.github.botondjani.todo.ui

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import io.github.botondjani.todo.App
import io.github.botondjani.todo.MainActivity
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.startRepeat
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
// No explicit screen size here: with w/h qualifiers Robolectric never idles while an AlertDialog is open.
@Config(sdk = [35], qualifiers = "xhdpi")
class AppFlowTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()

    private fun waitFor(text: String) = rule.waitUntilAtLeastOneExists(hasText(text), 5_000)

    private fun shot(name: String) {
        rule.waitForIdle()
        val file = File("build/screenshots/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun addEditComplete() {
        waitFor("Ma nincs teendő. Élvezd.")

        rule.onNodeWithContentDescription("Menü", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Kategóriák").performScrollTo().performClick()
        rule.onNodeWithContentDescription("Új elem").performClick()
        rule.onNode(hasText("Név") and hasSetTextAction()).performTextInput("Otthon")
        rule.onNodeWithText("Mentés").performClick()
        waitFor("Otthon")

        rule.onNode(hasText("Ma") and isSelectable()).performClick()
        rule.onNodeWithContentDescription("Új elem").performClick()
        rule.onNode(hasText("Mi a teendő?") and hasSetTextAction()).performTextInput("Emailek kiküldése")
        // The sheet is short on this small test screen: click through semantics, not by position.
        rule.onNodeWithText("Otthon").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.onNodeWithText("5").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.onNodeWithText("Mentés").performClick()
        waitFor("P5")

        rule.onNodeWithText("Emailek kiküldése").performClick()
        rule.onNode(hasText("Emailek kiküldése") and hasSetTextAction()).performTextReplacement("Emailek kiküldése péntekig")
        rule.onNodeWithText("Mentés").performClick()
        waitFor("Emailek kiküldése péntekig")

        // The tick may sit under the floating buttons on this small screen: click through semantics.
        rule.onNode(isToggleable()).performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        waitFor("Ma kész · 1") // no message; finished items stay visible at the bottom and can be reopened
        rule.onNodeWithText("Ma kész · 1").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick) // folded by default
        // The row may sit under the floating buttons here; click through semantics.
        rule.onNodeWithContentDescription("Visszanyitás").performSemanticsAction(androidx.compose.ui.semantics.SemanticsActions.OnClick)
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Ma kész · 1")).fetchSemanticsNodes().isEmpty() }
    }

    @Test
    @Config(qualifiers = "w390dp-h844dp-night-xhdpi")
    fun screenshotsDark() = screenshots("dark")

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun screenshotsLight() = screenshots("light")

    @Test
    @Config(qualifiers = "w390dp-h844dp-xhdpi")
    fun tomorrowLight() = tomorrow("light")

    @Test
    @Config(qualifiers = "w390dp-h844dp-night-xhdpi")
    fun tomorrowDark() = tomorrow("dark")

    /** Nothing left for today: tomorrow's todos, finished ones in short lines; settings with documents. */
    private fun tomorrow(mode: String) {
        val dao = (rule.activity.application as App).db.dao()
        val tomorrow = LocalDate.now().plusDays(1)
        runBlocking {
            dao.upsert(Item(title = "Óraterv leadása", priority = 4, deadlineDate = tomorrow, deadlineTime = LocalTime.of(9, 0)))
            dao.upsert(Item(title = "Fogorvos", scheduledAt = tomorrow.atTime(14, 0)))
            dao.upsert(Item(title = "Adventi kalendárium").startRepeat(io.github.botondjani.todo.data.EVERY_DAY, LocalDate.of(2026, 12, 24), LocalTime.of(7, 0), java.time.LocalDateTime.now(), java.time.ZoneId.systemDefault()).copy(deadlineDate = tomorrow))
            dao.upsert(Item(title = "Szekrény összeszerelése", deadlineDate = tomorrow.plusDays(5), createdAt = java.time.Instant.now().minusSeconds(86_400 * 2)))
            listOf("Számla befizetése", "Bevásárlás", "Emailek kiküldése").forEach {
                dao.upsert(Item(title = it, status = io.github.botondjani.todo.data.ItemStatus.DONE, completedAt = java.time.Instant.now()))
            }
            dao.insert(io.github.botondjani.todo.data.KnowledgeDoc(title = "Órarend", text = "Panni órái kedden."))
        }
        waitFor("Óraterv leadása")
        shot("tomorrow-$mode")
        rule.onNodeWithContentDescription("Menü", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Beállítások").performScrollTo().performClick()
        rule.onNodeWithText("Dokumentum hozzáadása").performScrollTo()
        shot("knowledge-$mode")
    }

    private fun screenshots(mode: String) {
        val dao = (rule.activity.application as App).db.dao()
        val today = LocalDate.now()
        runBlocking {
            dao.upsert(Category(id = 1, name = "Startupok", color = categoryColors[5], icon = "🚀"))
            dao.upsert(Category(id = 2, name = "Otthon", color = categoryColors[3]))
            dao.upsert(Item(title = "Emailek kiküldése", categoryId = 1, priority = 3, deadlineDate = today))
            dao.insert(io.github.botondjani.todo.data.Step(itemId = 1, title = "Ajánlat csatolása", done = true))
            dao.insert(io.github.botondjani.todo.data.Step(itemId = 1, title = "Befektetői lista"))
            dao.upsert(Item(title = "Számla befizetése", priority = 2, deadlineDate = today.minusDays(1)))
            dao.upsert(Item(title = "Rendrakás", categoryId = 2, priority = 2, deadlineDate = today, deadlineTime = LocalTime.of(18, 0)))
            dao.upsert(Item(title = "Pitch deck átnézése", categoryId = 1, priority = 4, deadlineDate = today.plusDays(2)))
            val shop = dao.insert(io.github.botondjani.todo.data.Place(name = "bolt", latitude = 47.5, longitude = 19.0))
            dao.upsert(Item(title = "Futócipő vásárlás", priority = 1, durationMinutes = 60, placeId = shop))
            dao.upsert(Item(title = "Pénz kivétele a perselyből", quick = true, deadlineDate = today))
            dao.upsert(Item(title = "Fogorvos", scheduledAt = today.atTime(23, 30), location = "Bécsi út 12", note = "Leletek"))
            dao.upsert(Item(title = "NFC-s edzésindító", type = ItemType.IDEA))
            dao.upsert(Item(title = "Számlák rendezése", categoryId = 2, status = io.github.botondjani.todo.data.ItemStatus.DONE, completedAt = java.time.Instant.now()))
            dao.upsert(io.github.botondjani.todo.data.Habit(1, "Edzés", frequency = io.github.botondjani.todo.data.Frequency.WEEKLY, timesPerWeek = 3))
            dao.toggleHabit(1, today)
            (rule.activity.application as App).settings.update { it.copy(reviewDay = today.dayOfWeek) }
            dao.upsert(io.github.botondjani.todo.data.TimeSession(itemId = 1, startedAt = java.time.Instant.now().minusSeconds(5400), endedAt = java.time.Instant.now()))
        }
        waitFor("Emailek kiküldése")
        shot("today-$mode")
        rule.onNodeWithText("Összes").performClick()
        waitFor("Pitch deck átnézése")
        shot("all-$mode")
        rule.onNodeWithContentDescription("Menü", useUnmergedTree = true).performClick()
        shot("drawer-$mode")
        rule.onNodeWithText("Heti összegzés").performScrollTo().performClick()
        waitFor("1. Elvégezve (1)")
        shot("review-$mode")
        rule.onNodeWithContentDescription("Menü", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Beállítások").performScrollTo().performClick()
        waitFor("Csendes órák")
        shot("settings-$mode")
        runBlocking {
            dao.insert(io.github.botondjani.todo.data.ChecklistItem(title = "Kulcs", daily = true))
            dao.insert(io.github.botondjani.todo.data.ChecklistItem(title = "Edzőcucc", date = today.plusDays(1)))
        }
        rule.onNodeWithContentDescription("Menü", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Reggeli lista").performScrollTo().performClick()
        waitFor("Kulcs")
        shot("checklist-$mode")
        rule.onNodeWithContentDescription("Menü", useUnmergedTree = true).performClick()
        rule.onNodeWithText("Naptár").performScrollTo().performClick()
        waitFor("Fogorvos")
        shot("calendar-$mode")
        rule.onNodeWithContentDescription("Keresés").performClick()
        rule.onNode(hasSetTextAction()).performTextInput("becsi")
        rule.waitForIdle()
        shot("search-$mode")
        rule.onNodeWithText("Összes").performClick()
        waitFor("Pitch deck átnézése")
        rule.onNodeWithText("Emailek kiküldése").performClick()
        shot("editor-$mode")
        rule.onNodeWithText("Mentés").performClick() // closes the editor
        rule.onNode(hasText("Szokások") and isSelectable()).performClick()
        rule.onNodeWithText("Edzés").performClick()
        waitFor("Mikor csináltad")
        shot("habit-$mode")
    }
}
