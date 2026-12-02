package io.github.botondjani.todo.ui

import android.graphics.Bitmap
import androidx.compose.material3.Surface
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onRoot
import io.github.botondjani.todo.data.Achievement
import io.github.botondjani.todo.data.AchievementType
import io.github.botondjani.todo.data.Goal
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.data.Milestone
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class GoalsUiTest {
    @get:Rule val rule = createComposeRule()

    private fun shot(name: String) {
        val file = File("build/screenshots/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private val goal = Goal(1, "Balatonman 2027", LocalDate.of(2027, 7, 3))
    private val milestones = listOf(
        Milestone(1, 1, "Úszóbérlet", completedAt = Instant.EPOCH),
        Milestone(2, 1, "10 km futás egyben", LocalDate.of(2027, 3, 1)),
    )
    private val items = listOf(
        Item(1, title = "Bérlet megvétele", goalId = 1, milestoneId = 1, status = ItemStatus.DONE),
        Item(2, title = "Edzésterv letöltése", goalId = 1, milestoneId = 2),
        Item(3, title = "Bringa szerviz", goalId = 1),
    )

    private fun detail() = rule.setContent {
        AppTheme {
            Surface {
                GoalDetail(
                    goal, milestones, items, emptyList(), LocalDateTime.now(),
                    steps = listOf("Táv-szimuláció április végén"), stepsLoading = false,
                    {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                )
            }
        }
    }

    @Test fun detailLight() {
        detail()
        shot("goal-light")
    }

    @Test @Config(qualifiers = "w390dp-h844dp-night-xhdpi")
    fun detailDark() {
        detail()
        shot("goal-dark")
    }

    @Test fun checklistCard() {
        rule.mainClock.autoAdvance = false // the card pulses forever
        rule.setContent {
            AppTheme {
                Surface {
                    ChecklistCard(listOf(io.github.botondjani.todo.data.ChecklistItem(1, "Kulcs", daily = true) to true, io.github.botondjani.todo.data.ChecklistItem(2, "Edzőcucc") to false), { _, _ -> })
                }
            }
        }
        rule.mainClock.advanceTimeBy(900)
        shot("checklist-card")
    }

    @Test fun shareCard() {
        rule.setContent {
            AppTheme {
                Surface {
                    ShareCard(
                        "Ma", "hétfő, november 30.",
                        listOf(ShareLine("Emailek kiküldése", "ma · Startupok"), ShareLine("Edzés", "Heti 3×", done = true)),
                    )
                }
            }
        }
        shot("share-card")
    }

    @Test fun listAndTrophies() {
        rule.setContent {
            AppTheme {
                Surface {
                    androidx.compose.foundation.layout.Column {
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                            GoalList(listOf(goal), milestones, items, {}, {})
                        }
                        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
                            TrophyWall(listOf(Achievement(1, AchievementType.GOAL, LocalDate.of(2026, 9, 6), "Félmaraton")))
                        }
                    }
                }
            }
        }
        shot("goals-trophies")
    }

    @Test fun habitRow() {
        val today = LocalDate.now()
        val weekly = io.github.botondjani.todo.data.Habit(1, "Edzés", frequency = io.github.botondjani.todo.data.Frequency.WEEKLY, timesPerWeek = 3)
        rule.setContent {
            AppTheme {
                Surface {
                    HabitRow(weekly, null, setOf(today, today.minusDays(9)), false, {}, {}, {})
                }
            }
        }
        rule.waitForIdle()
        val file = File("build/screenshots/habit-row.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
