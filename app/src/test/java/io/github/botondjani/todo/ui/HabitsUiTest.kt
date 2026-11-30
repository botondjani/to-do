package io.github.botondjani.todo.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Frequency
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.withDay
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class HabitsUiTest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String) {
        val file = File("build/screenshots/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun render() {
        val today = LocalDate.now()
        val sport = Category(1, "Sport", categoryColors[3])
        val habits = listOf(
            Habit(1, "Olvasás", frequency = Frequency.DAILY),
            Habit(2, "Edzés", categoryId = 1, frequency = Frequency.WEEKLY, timesPerWeek = 3, timed = true),
            Habit(3, "Futás", categoryId = 1, frequency = Frequency.DAYS).withDay(DayOfWeek.MONDAY, true).withDay(DayOfWeek.WEDNESDAY, true),
        )
        val done = mapOf(1L to setOf(today, today.minusDays(1), today.minusDays(2)), 2L to setOf(today))
        rule.setContent {
            AppTheme {
                Surface {
                    Column {
                        TimerBarContent("Edzés", 754, {})
                        HabitList(habits, done, listOf(sport), runningHabitId = 2, {}, {}, {})
                    }
                }
            }
        }
    }

    @Test fun light() {
        render()
        shot("habits-light")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-night-xhdpi")
    fun dark() {
        render()
        shot("habits-dark")
    }
}
