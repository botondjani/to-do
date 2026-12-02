package io.github.botondjani.todo.capture

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.widget.FrameLayout
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.glance.ExperimentalGlanceApi
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.runComposition
import androidx.test.core.app.ApplicationProvider
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.Item
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** Renders widgets to real RemoteViews and inflates them, as the launcher would. */
@OptIn(ExperimentalGlanceApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w390dp-h844dp-xhdpi")
class WidgetRenderTest {
    private val app = ApplicationProvider.getApplicationContext<App>()

    private fun render(widget: GlanceAppWidget, size: DpSize, name: String): Unit = runBlocking {
        val views = widget.runComposition(app, sizes = listOf(size)).first()
        val root = FrameLayout(app)
        val view = views.apply(app, root)
        val density = app.resources.displayMetrics.density
        val w = (size.width.value * density).toInt()
        val h = (size.height.value * density).toInt()
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bitmap))
        File("build/screenshots/widget-$name.png").apply { parentFile?.mkdirs() }.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun today() {
        runBlocking {
            app.db.dao().insert(Item(title = "Emailek kiküldése", deadlineDate = LocalDate.now()))
            app.db.dao().insert(Item(title = "Óraterv nyomtatása Panninak", deadlineDate = LocalDate.now(), priority = 5, categoryId = 1))
            app.db.dao().upsert(io.github.botondjani.todo.data.Category(1, "Panni", 0xFF64B5F6.toInt()))
            app.db.dao().upsert(io.github.botondjani.todo.data.Habit(1, "Edzés"))
            app.db.dao().toggleHabit(1, LocalDate.now())
        }
        render(TodayWidget(), DpSize(320.dp, 150.dp), "today")
        render(NextWidget(), DpSize(300.dp, 70.dp), "next")
    }

    /** The tick on the widget really finishes the todo. */
    @Test fun tickFromWidget() = runBlocking {
        val id = app.db.dao().insert(Item(title = "x", deadlineDate = LocalDate.now()))
        DoneAction().onAction(app, object : androidx.glance.GlanceId {}, androidx.glance.action.actionParametersOf(ItemKey to id))
        org.junit.Assert.assertEquals(io.github.botondjani.todo.data.ItemStatus.DONE, app.db.dao().item(id)?.status)
    }

    /** Nothing left for today: tomorrow morning's list shows up. */
    @Test fun tomorrowChecklist() {
        runBlocking { app.db.dao().insert(io.github.botondjani.todo.data.ChecklistItem(title = "Óraterv", date = LocalDate.now().plusDays(1))) }
        render(NextWidget(), DpSize(300.dp, 70.dp), "next-tomorrow")
    }

    @Test fun mic() {
        render(CaptureWidget(), DpSize(80.dp, 80.dp), "mic")
    }
}
