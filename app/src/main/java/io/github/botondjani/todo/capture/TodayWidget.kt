package io.github.botondjani.todo.capture

import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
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
import io.github.botondjani.todo.data.upcomingChecklist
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
    /** Nothing left for today: the next morning's "ne hagyd otthon" list, in the evening or when it has a one-off item. */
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
    val notify = app.settings.current()
    return WidgetData(
        now = now,
        todos = todos,
        habits = habits,
        checklist = checklistMorning(now, notify.checklistTime, checklistItems, dao.checklistTicks().first()),
        // Like the Ma screen: in the evening, or when something just for that morning is on it; not right after this morning's is ticked.
        tomorrowChecklist = if (todos.isEmpty()) upcomingChecklist(now, notify.checklistTime, notify.eveningTime, checklistItems) else emptyList(),
        categories = dao.categories().first().associateBy { it.id },
        done = dao.doneSinceNow(today.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()),
    )
}

/** Refresh every widget (data changed). */
/**
 * Bumped on every change. While a widget session runs (a while after a tap), Glance only recomposes it and doesn't call
 * provideGlance again: without this, the second, third… tick showed the data from the first.
 */
private val widgetVersion = MutableStateFlow(0)

/** This widget's data, loaded again whenever [updateWidgets] runs. */
@Composable
private fun freshData(context: Context, first: WidgetData): WidgetData {
    val version by widgetVersion.collectAsState()
    val data by produceState(first, version) { value = load(context) }
    return data
}

suspend fun updateWidgets(context: Context) {
    widgetVersion.update { it + 1 }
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
private fun Tick(done: Boolean, label: String, onTick: androidx.glance.action.Action, tint: ColorProvider = GlanceTheme.colors.outline, box: Int = 48, ring: Int = 30) {
    // [box] dp to tap, [ring] dp to see; always at the right end.
    Box(GlanceModifier.size(box.dp).clickable(onTick), contentAlignment = Alignment.Center) {
        Image(
            ImageProvider(if (done) R.drawable.ic_check_circle else R.drawable.ic_ring),
            contentDescription = label,
            colorFilter = ColorFilter.tint(if (done) GlanceTheme.colors.primaryContainer else tint),
            modifier = GlanceModifier.size(ring.dp),
        )
    }
}

/** One compact tile in the two-column list: colour bar, title, tick. Half the widget wide. */
@Composable
private fun Cell(modifier: GlanceModifier, title: String, color: ColorProvider?, done: Boolean, label: String, action: androidx.glance.action.Action, open: androidx.glance.action.Action? = null) {
    Row(
        modifier.cornerRadius(10.dp).background(GlanceTheme.colors.surfaceVariant).padding(start = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(GlanceModifier.width(3.dp).height(22.dp).cornerRadius(2.dp).background(color ?: GlanceTheme.colors.surfaceVariant)) {}
        Spacer(GlanceModifier.width(6.dp))
        Text(
            title,
            maxLines = 2,
            modifier = GlanceModifier.defaultWeight().let { m -> open?.let { m.clickable(it) } ?: m },
            style = TextStyle(
                fontSize = 13.sp,
                color = if (done) GlanceTheme.colors.onSurfaceVariant else GlanceTheme.colors.onSurface,
                textDecoration = if (done) TextDecoration.LineThrough else null,
            ),
        )
        Tick(done, label, action, box = 40, ring = 24)
    }
}

/** Two cells side by side, so a short title doesn't take the whole width. */
@Composable
private fun <T> PairRow(pair: List<T>, cell: @Composable (GlanceModifier, T) -> Unit) {
    Row(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp)) {
        cell(GlanceModifier.defaultWeight(), pair[0])
        Spacer(GlanceModifier.width(4.dp))
        if (pair.size > 1) cell(GlanceModifier.defaultWeight(), pair[1]) else Box(GlanceModifier.defaultWeight()) {}
    }
}

/** [cells] two by two (inside a block: a widget container holds at most 10 children, so only short lists). */
@Composable
private fun <T> Pairs(cells: List<T>, cell: @Composable (GlanceModifier, T) -> Unit) {
    Column(GlanceModifier.fillMaxWidth()) { cells.chunked(2).take(10).forEach { PairRow(it, cell) } }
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
private fun photoIntent(context: Context) = Intent(context, CaptureActivity::class.java).putExtra(CaptureActivity.EXTRA_PHOTO, true)
private fun newIntent(context: Context) = Intent(context, MainActivity::class.java).putExtra(MainActivity.EXTRA_NEW, true)

/** Large "Ma": morning checklist, every todo for today (colour by category), today's habits, all tickable. */
class TodayWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val first = load(context)
        provideContent { GlanceTheme(colors = WidgetColors) { Content(context, freshData(context, first)) } }
    }

    @Composable
    private fun Content(context: Context, data: WidgetData) {
        fun catColor(id: Long?) = id?.let { data.categories[it] }?.let { ColorProvider(Color(it.color)) }
        Column(GlanceModifier.fillMaxSize().cornerRadius(20.dp).background(GlanceTheme.colors.surface).padding(10.dp)) {
            Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(GlanceModifier.defaultWeight().clickable(actionStartActivity(Intent(context, MainActivity::class.java)))) {
                    Text(
                        if (data.todos.isEmpty()) "Ma" else "Ma · ${data.todos.size}",
                        style = TextStyle(fontSize = 17.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurface),
                    )
                    Text(data.now.format(dateFormat), maxLines = 1, style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant))
                }
                // The app's three ways to add, in the same order.
                RoundButton(R.drawable.ic_photo, "Fotóból", photoIntent(context), size = 40)
                Spacer(GlanceModifier.width(6.dp))
                RoundButton(R.drawable.ic_mic, "Hangrögzítés", captureIntent(context), size = 40)
                Spacer(GlanceModifier.width(6.dp))
                RoundButton(R.drawable.ic_add, "Új teendő", newIntent(context), size = 40)
            }
            Spacer(GlanceModifier.height(6.dp))
            LazyColumn(GlanceModifier.defaultWeight()) {
                if (data.checklist.isNotEmpty()) {
                    item {
                        Column(GlanceModifier.fillMaxWidth().padding(bottom = 4.dp)) {
                            Column(GlanceModifier.fillMaxWidth().cornerRadius(12.dp).background(GlanceTheme.colors.primaryContainer).padding(6.dp)) {
                                Text("Ne hagyd otthon!", modifier = GlanceModifier.padding(start = 4.dp, bottom = 4.dp), style = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onPrimaryContainer))
                                Pairs(data.checklist) { m, (item, done) ->
                                    Cell(m, item.title, null, done, if (done) "Visszavétel: ${item.title}" else "Megvan: ${item.title}", actionRunCallback<ChecklistAction>(actionParametersOf(ItemKey to item.id)))
                                }
                            }
                        }
                    }
                }
                if (data.tomorrowChecklist.isNotEmpty()) {
                    item {
                        Text(
                            "Holnap reggel: ${data.tomorrowChecklist.joinToString(", ") { it.title }}",
                            maxLines = 2,
                            modifier = GlanceModifier.padding(start = 4.dp, bottom = 4.dp),
                            style = TextStyle(fontSize = 12.sp, color = GlanceTheme.colors.onSurfaceVariant),
                        )
                    }
                }
                if (data.todos.isEmpty() && data.habits.isEmpty() && data.checklist.isEmpty() && data.done.isEmpty() && data.tomorrowChecklist.isEmpty()) {
                    item { Text("Nincs mára teendő. Élvezd.", style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant)) }
                }
                // One list row per pair: any number of todos.
                items(data.todos.chunked(2), itemId = { it.first().id }) { pair ->
                    PairRow(pair) { m, item ->
                        Cell(
                            m, item.title, catColor(item.categoryId), false, "Kész: ${item.title}",
                            actionRunCallback<DoneAction>(actionParametersOf(ItemKey to item.id)),
                            open = actionStartActivity(Reminders.openItemIntent(context, item.id)),
                        )
                    }
                }
                if (data.habits.isNotEmpty()) {
                    item {
                        Column(GlanceModifier.fillMaxWidth()) {
                            Text("Szokások", modifier = GlanceModifier.padding(start = 4.dp, top = 2.dp, bottom = 4.dp), style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurfaceVariant))
                            Pairs(data.habits) { m, (habit, done) ->
                                Cell(m, habit.title, catColor(habit.categoryId), done, "Szokás: ${habit.title}", actionRunCallback<HabitAction>(actionParametersOf(ItemKey to habit.id)))
                            }
                        }
                    }
                }
                if (data.done.isNotEmpty()) {
                    item {
                        Text("Ma kész · ${data.done.size}", modifier = GlanceModifier.padding(start = 4.dp, top = 2.dp, bottom = 4.dp), style = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = GlanceTheme.colors.onSurfaceVariant))
                    }
                    items(data.done.chunked(2), itemId = { -it.first().id }) { pair ->
                        PairRow(pair) { m, item ->
                            Cell(m, item.title, catColor(item.categoryId), true, "Visszanyitás: ${item.title}", actionRunCallback<ReopenAction>(actionParametersOf(ItemKey to item.id)))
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
        val first = load(context)
        provideContent { GlanceTheme(colors = WidgetColors) { Content(context, freshData(context, first)) } }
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
