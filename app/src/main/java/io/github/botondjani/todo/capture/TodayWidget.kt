package io.github.botondjani.todo.capture

import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionParametersOf
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.MainActivity
import io.github.botondjani.todo.R
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.data.isForToday
import io.github.botondjani.todo.data.sortedForDisplay
import io.github.botondjani.todo.notify.Reminders
import io.github.botondjani.todo.ui.DarkColors
import io.github.botondjani.todo.ui.LightColors
import java.time.Instant
import java.time.LocalDateTime

/** The app's own colours on the home screen too. */
val WidgetColors = ColorProviders(light = LightColors, dark = DarkColors)

private val ItemKey = ActionParameters.Key<Long>("itemId")

/** Home screen "Ma": today's todos with a tap-to-tick circle, mic and "+" at the bottom. */
class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val app = context.applicationContext as App
        val now = LocalDateTime.now()
        val today = app.db.dao().openTodosNow().filter { isForToday(it, now) }.sortedForDisplay(now)
        provideContent { GlanceTheme(colors = WidgetColors) { Content(context, today) } }
    }

    @Composable
    private fun Content(context: Context, today: List<Item>) {
        Column(
            GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(GlanceTheme.colors.surface).padding(14.dp),
        ) {
            Text(
                if (today.isEmpty()) "Ma" else "Ma · ${today.size} teendő",
                style = TextStyle(fontSize = 18.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface),
                modifier = GlanceModifier.clickable(actionStartActivity(Intent(context, MainActivity::class.java))),
            )
            Spacer(GlanceModifier.height(6.dp))
            if (today.isEmpty()) {
                Text("Nincs mára teendő. Élvezd.", style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurfaceVariant))
            }
            today.take(5).forEach { item ->
                Row(GlanceModifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Image(
                        ImageProvider(R.drawable.ic_ring),
                        contentDescription = "Kész: ${item.title}",
                        colorFilter = ColorFilter.tint(GlanceTheme.colors.outline),
                        modifier = GlanceModifier.size(24.dp).clickable(actionRunCallback<DoneAction>(actionParametersOf(ItemKey to item.id))),
                    )
                    Spacer(GlanceModifier.width(10.dp))
                    Text(
                        item.title,
                        maxLines = 1,
                        style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurface),
                        modifier = GlanceModifier.defaultWeight().clickable(actionStartActivity(Reminders.openItemIntent(context, item.id))),
                    )
                }
            }
            Spacer(GlanceModifier.defaultWeight())
            Row(GlanceModifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                RoundButton(R.drawable.ic_mic, "Hangrögzítés", Intent(context, CaptureActivity::class.java))
                Spacer(GlanceModifier.width(10.dp))
                RoundButton(R.drawable.ic_add, "Új teendő", Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_NEW, true))
            }
        }
    }

    @Composable
    private fun RoundButton(icon: Int, label: String, intent: Intent) {
        Box(
            GlanceModifier.size(44.dp).cornerRadius(22.dp).background(GlanceTheme.colors.primaryContainer).clickable(actionStartActivity(intent)),
            contentAlignment = Alignment.Center,
        ) {
            Image(ImageProvider(icon), contentDescription = label, colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer), modifier = GlanceModifier.size(22.dp))
        }
    }
}

/** Tick from the widget. */
class DoneAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemKey] ?: return
        val dao = (context.applicationContext as App).db.dao()
        dao.item(id)?.let { dao.upsert(it.copy(status = ItemStatus.DONE, completedAt = Instant.now())) }
        TodayWidget().update(context, glanceId)
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TodayWidget()
}
