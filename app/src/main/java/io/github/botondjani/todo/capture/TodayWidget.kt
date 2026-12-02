package io.github.botondjani.todo.capture

import io.github.botondjani.todo.data.checklistMorning
import io.github.botondjani.todo.data.reopen
import io.github.botondjani.todo.data.complete
import android.content.Context
import android.content.Intent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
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
import androidx.glance.appwidget.lazy.LazyColumn
import androidx.glance.appwidget.lazy.items
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxHeight
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextDecoration
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import io.github.botondjani.todo.App
import io.github.botondjani.todo.MainActivity
import io.github.botondjani.todo.R
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.ChecklistItem
import io.github.botondjani.todo.data.ChecklistTick
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.data.checklistFor
import io.github.botondjani.todo.data.displayedPriority
import io.github.botondjani.todo.data.dueToday
import io.github.botondjani.todo.data.isForToday
import io.github.botondjani.todo.data.sortedForDisplay
import io.github.botondjani.todo.notify.Reminders
import io.github.botondjani.todo.ui.DarkColors
import io.github.botondjani.todo.ui.LightColors
import io.github.botondjani.todo.ui.deadlineLabel
import kotlinx.coroutines.flow.first
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

/** The app's own colours on the home screen too. */
val WidgetColors = ColorProviders(light = LightColors, dark = DarkColors)

internal val ItemKey = ActionParameters.Key<Long>("itemId")
private val dateFormat = DateTimeFormatter.ofPattern("EEEE, MMM d.", Locale.forLanguageTag("hu"))

/** Everything the widgets show, read fresh on each update. */
private class WidgetData(
    val now: LocalDateTime,
    val todos: List<Item>,
    val habits: List<Pair<Habit, Boolean>>,
    /** This morning's list with ticks; stays whole until everything is ticked. */
    val checklist: List<Pair<ChecklistItem, Boolean>>,
    /** Nothing left for today: what tomorrow morning's "ne hagyd otthon" list holds. */
    val tomorrowChecklist: List<ChecklistItem>,
    val categories: Map<Long, Category>,
    val done: List<Item>,
)

private suspend fun load(context: Context): WidgetData {
    val app = context.applicationContext as App
    val dao = app.db.dao()
    val now = LocalDateTime.now()
    val today = now.toLocalDate()
    val logs = dao.habitLogs().first()
    val habits = dao.habits().first().mapNotNull { habit ->
        val done = logs.filter { it.habitId == habit.id }.map { it.date }.toSet()
        (habit to (today in done)).takeIf { habit.dueToday(done, today) || today in done }
    }
    val todos = dao.openTodosNow().filter { isForToday(it, now) }.sortedForDisplay(now)
    val checklistItems = dao.checklistItems().first()
    return WidgetData(
        now = now,
        todos = todos,
        habits = habits,
        checklist = checklistMorning(now, app.settings.current().checklistTime, checklistItems, dao.checklistTicks().first()),
        tomorrowChecklist = if (todos.isEmpty()) checklistFor(today.plusDays(1), checklistItems) else emptyList(),
        categories = dao.categories().first().associateBy { it.id },
        done = dao.doneSinceNow(today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()),
    )
}

/** Refresh every widget (data changed). */
suspend fun updateWidgets(context: Context) {
    TodayWidget().updateAll(context)
    NextWidget().updateAll(context)
}

private fun meta(item: Item, data: WidgetData): String = listOfNotNull(
    displayedPriority(item, data.now).takeIf { it != 3 }?.let { "P$it" },
    item.scheduledAt?.let { deadlineLabel(it.toLocalDate(), it.toLocalTime(), data.now.toLocalDate()) },
    item.deadlineDate?.let { deadlineLabel(it, item.deadlineTime, data.now.toLocalDate()) },
    item.categoryId?.let { data.categories[it]?.name },
).joinToString(" · ")

@Composable
private fun Tick(done: Boolean, label: String, onTick: androidx.glance.action.Action, tint: ColorProvider = GlanceTheme.colors.outline) {
    // 48 dp to tap, 30 dp to see; always at the right end of the row.
    Box(GlanceModifier.size(48.dp).clickable(onTick), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(if (done) R.drawable.ic_check_circle else R.drawable.ic_ring),
            contentDescription = label,
            colorFilter = ColorFilter.tint(if (done) GlanceTheme.colors.primaryContainer else tint),
            modifier = GlanceModifier.size(30.dp),
        )
    }
}

@Composable
private fun RoundButton(icon: Int, label: String, intent: Intent, size: Int = 52) {
    Box(
        GlanceModifier.size(size.dp).cornerRadius((size / 2).dp).background(GlanceTheme.colors.primaryContainer).clickable(actionStartActivity(intent)),
        contentAlignment = Alignment.Center,
    ) {
        Image(ImageProvider(icon), contentDescription = label, colorFilter = ColorFilter.tint(GlanceTheme.colors.onPrimaryContainer), modifier = GlanceModifier.size((size / 2).dp))
    }
}

/** Category colour as a thin bar on the left of a row. */
@Composable
private fun ColorBar(category: Category?) {
    Box(
        GlanceModifier.width(4.dp).height(32.dp).cornerRadius(2.dp)
            .background(category?.let { ColorProvider(Color(it.color)) } ?: GlanceTheme.colors.surfaceVariant),
    ) {}
}

private fun captureIntent(context: Context) = Intent(context, CaptureActivity::class.java)
private fun newIntent(context: Context) = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_NEW, true)

/** Large "Ma": morning checklist, every todo for today (colour by category), today's habits, all tickable. */
class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = load(context)
        provideContent { GlanceTheme(colors = WidgetColors) { Content(context, data) } }
    }

    @Composable
    private fun Content(context: Context, data: WidgetData) {
        Column(GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(GlanceTheme.colors.surface).padding(12.dp)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight().clickable(actionStartActivity(Intent(context, MainActivity::class.java)))) {
                    Text(
                        if (data.todos.isEmpty()) "Ma" else "Ma · ${data.todos.size}",
                        style = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface),
                    )
                    Text(data.now.format(dateFormat), style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant))
                }
                RoundButton(R.drawable.ic_mic, "Hangrögzítés", captureIntent(context))
                Spacer(GlanceModifier.width(8.dp))
                RoundButton(R.drawable.ic_add, "Új teendő", newIntent(context))
            }
            Spacer(GlanceModifier.height(8.dp))
            LazyColumn(GlanceModifier.defaultWeight()) {
                if (data.checklist.isNotEmpty()) {
                    item {
                        Column(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                            Column(GlanceModifier.fillMaxWidth().cornerRadius(12.dp).background(GlanceTheme.colors.primaryContainer).padding(10.dp)) {
                                Text("Ne hagyd otthon!", style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onPrimaryContainer))
                                data.checklist.forEach { (item, done) ->
                                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            item.title, maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                                            style = TextStyle(
                                                fontSize = 14.sp, color = GlanceTheme.colors.onPrimaryContainer,
                                                textDecoration = if (done) TextDecoration.LineThrough else null,
                                            ),
                                        )
                                        Tick(done, if (done) "Visszavétel: ${item.title}" else "Megvan: ${item.title}", actionRunCallback<ChecklistAction>(actionParametersOf(ItemKey to item.id)), GlanceTheme.colors.onPrimaryContainer)
                                    }
                                }
                            }
                        }
                    }
                }
                if (data.tomorrowChecklist.isNotEmpty()) {
                    item {
                        Column(GlanceModifier.fillMaxWidth().padding(bottom = 6.dp)) {
                            Column(GlanceModifier.fillMaxWidth().cornerRadius(12.dp).background(GlanceTheme.colors.surfaceVariant).padding(10.dp)) {
                                Text("Holnap reggel ne felejtsd", style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurfaceVariant))
                                data.tomorrowChecklist.forEach { item ->
                                    Text("• ${item.title}", maxLines = 1, modifier = GlanceModifier.padding(top = 4.dp), style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurfaceVariant))
                                }
                            }
                        }
                    }
                }
                if (data.todos.isEmpty() && data.habits.isEmpty() && data.checklist.isEmpty() && data.done.isEmpty() && data.tomorrowChecklist.isEmpty()) {
                    item { Text("Nincs mára teendő. Élvezd.", style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurfaceVariant)) }
                }
                items(data.todos, itemId = { it.id }) { item ->
                    Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        ColorBar(item.categoryId?.let { data.categories[it] })
                        Spacer(GlanceModifier.width(8.dp))
                        Column(GlanceModifier.defaultWeight().clickable(actionStartActivity(Reminders.openItemIntent(context, item.id)))) {
                            Text(item.title, maxLines = 2, style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurface))
                            val meta = meta(item, data)
                            if (meta.isNotEmpty()) Text(meta, maxLines = 1, style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
                        }
                        Tick(false, "Kész: ${item.title}", actionRunCallback<DoneAction>(actionParametersOf(ItemKey to item.id)))
                    }
                }
                if (data.habits.isNotEmpty()) {
                    item {
                        Text("Szokások", modifier = GlanceModifier.padding(top = 8.dp, bottom = 2.dp), style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurfaceVariant))
                    }
                    items(data.habits, itemId = { -it.first.id - 1_000_000 }) { (habit, done) ->
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            ColorBar(habit.categoryId?.let { data.categories[it] })
                            Spacer(GlanceModifier.width(8.dp))
                            Text(habit.title, maxLines = 1, modifier = GlanceModifier.defaultWeight(), style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurface))
                            Tick(done, "Szokás: ${habit.title}", actionRunCallback<HabitAction>(actionParametersOf(ItemKey to habit.id)))
                        }
                    }
                }
                if (data.done.isNotEmpty()) {
                    item {
                        Text("Ma kész (${data.done.size})", modifier = GlanceModifier.padding(top = 8.dp, bottom = 2.dp), style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurfaceVariant))
                    }
                    items(data.done, itemId = { -it.id }) { item ->
                        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            ColorBar(item.categoryId?.let { data.categories[it] })
                            Spacer(GlanceModifier.width(8.dp))
                            Text(
                                item.title, maxLines = 1, modifier = GlanceModifier.defaultWeight(),
                                style = TextStyle(fontSize = 14.sp, color = GlanceTheme.colors.onSurfaceVariant, textDecoration = TextDecoration.LineThrough),
                            )
                            Tick(true, "Visszanyitás: ${item.title}", actionRunCallback<ReopenAction>(actionParametersOf(ItemKey to item.id)))
                        }
                    }
                }
            }
        }
    }
}

/** Narrow "Következő": the most important thing for today, a tick, and the mic. */
class NextWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val data = load(context)
        provideContent { GlanceTheme(colors = WidgetColors) { Content(context, data) } }
    }

    @Composable
    private fun Content(context: Context, data: WidgetData) {
        val next = data.todos.firstOrNull()
        Row(
            GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(GlanceTheme.colors.surface).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (next != null) {
                ColorBar(next.categoryId?.let { data.categories[it] })
                Spacer(GlanceModifier.width(8.dp))
            }
            Column(GlanceModifier.defaultWeight().fillMaxHeight().clickable(actionStartActivity(Intent(context, MainActivity::class.java))), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    next?.title ?: "Nincs mára teendő",
                    maxLines = 1,
                    style = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface),
                )
                val rest = data.todos.size - 1
                Text(
                    when {
                        data.checklist.isNotEmpty() -> "Ne hagyd otthon: ${data.checklist.filter { !it.second }.joinToString(", ") { it.first.title }}"
                        data.tomorrowChecklist.isNotEmpty() -> "Holnap reggel: ${data.tomorrowChecklist.joinToString(", ") { it.title }}"
                        rest > 0 -> "+$rest még mára"
                        next != null -> meta(next, data).ifEmpty { "Ez az utolsó mára" }
                        else -> "Élvezd."
                    },
                    maxLines = 1,
                    style = TextStyle(fontSize = 12.sp, color = if (data.checklist.isNotEmpty()) GlanceTheme.colors.primary else GlanceTheme.colors.onSurfaceVariant),
                )
            }
            if (next != null) Tick(false, "Kész: ${next.title}", actionRunCallback<DoneAction>(actionParametersOf(ItemKey to next.id)))
            Spacer(GlanceModifier.width(4.dp))
            RoundButton(R.drawable.ic_mic, "Hangrögzítés", captureIntent(context), size = 48)
        }
    }
}

/** Tick a todo from a widget. */
class DoneAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemKey] ?: return
        val dao = (context.applicationContext as App).db.dao()
        dao.item(id)?.let { dao.complete(it) }
        updateWidgets(context)
    }
}

/** Untick a finished todo from a widget. */
class ReopenAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemKey] ?: return
        val dao = (context.applicationContext as App).db.dao()
        dao.item(id)?.let { dao.reopen(it) }
        updateWidgets(context)
    }
}

/** Tick a checklist item from a widget. */
class ChecklistAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemKey] ?: return
        // Tick, or untick if it already was (ticked items stay on the widget until all are done).
        val dao = (context.applicationContext as App).db.dao()
        val tick = ChecklistTick(id, LocalDate.now())
        if (dao.checklistTicks().first().contains(tick)) dao.untick(tick) else dao.tick(tick)
        updateWidgets(context)
    }
}

/** Tick / untick a habit for today from a widget. */
class HabitAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val id = parameters[ItemKey] ?: return
        (context.applicationContext as App).db.dao().toggleHabit(id, LocalDate.now())
        updateWidgets(context)
    }
}

class TodayWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = TodayWidget()
}

class NextWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget = NextWidget()
}
