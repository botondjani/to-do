package io.github.botondjani.todo.capture

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.ui.AppTheme
import io.github.botondjani.todo.ui.categoryColors
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class CaptureCardTest {
    @get:Rule val rule = createComposeRule()

    private val category = Category(1, "Startupok", categoryColors[5], "🚀")
    private val saved = Item(1, title = "Emailek kiküldése", categoryId = 1, deadlineDate = LocalDate.now().plusDays(4), deadlineTime = LocalTime.of(17, 0))

    private fun show(state: CaptureState, onEdit: () -> Unit = {}) = rule.setContent {
        AppTheme { CaptureCard(state, listOf(category), { 0.4f }, {}, {}, {}, onEdit, {}) }
    }

    private fun shot(name: String) {
        val file = File("build/screenshots/$name.png").apply { parentFile?.mkdirs() }
        file.outputStream().use { rule.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun listening() {
        show(CaptureState.Listening("a startupok alatt új teendő", 0.6f))
        shot("capture-listening")
    }

    @Test fun failed() {
        show(CaptureState.Failed(speechErrorMessage(android.speech.SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, online = true)))
        shot("capture-failed")
    }

    @Test fun savedTapEdits() {
        var edited = false
        show(CaptureState.Saved(listOf(saved))) { edited = true }
        shot("capture-saved")
        rule.onNodeWithText("Emailek kiküldése").performClick()
        assertTrue(edited)
    }

    @Test @Config(qualifiers = "w390dp-h844dp-night-xhdpi")
    fun savedDark() {
        show(CaptureState.Saved(listOf(saved), listOf(io.github.botondjani.todo.data.ChecklistItem(1, "Óraterv Panninak", date = LocalDate.now().plusDays(1)))))
        shot("capture-saved-dark")
    }
}
