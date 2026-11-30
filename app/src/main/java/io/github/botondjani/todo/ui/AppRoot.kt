package io.github.botondjani.todo.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import io.github.botondjani.todo.R
import io.github.botondjani.todo.capture.CaptureActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.AppDao
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.Item
import io.github.botondjani.todo.data.streak
import java.time.LocalDate
import io.github.botondjani.todo.data.ItemStatus
import io.github.botondjani.todo.data.ItemType
import io.github.botondjani.todo.data.isForToday
import io.github.botondjani.todo.data.sortedForDisplay
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime

enum class Screen(val title: String) {
    TODAY("Ma"),
    ALL("Összes"),
    INBOX("Beérkezett"),
    HABITS("Szokások"),
    IDEAS("Ötletek"),
    CATEGORIES("Kategóriák"),
    SETTINGS("Beállítások"),
}

private val doneMessages = listOf(
    "Kész. Szép munka.",
    "Pipa. Eggyel kevesebb.",
    "Ez is megvan.",
    "Lezárva. Jöhet a következő.",
    "Kész. Így kell ezt.",
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(openItemId: Long? = null, onItemOpened: () -> Unit = {}) {
    val context = LocalContext.current
    val app = context.applicationContext as App
    val dao = app.db.dao()
    val todos by remember { dao.openTodos() }.collectAsStateWithLifecycle(null)
    val ideas by remember { dao.ideas() }.collectAsStateWithLifecycle(null)
    val categories by remember { dao.categories() }.collectAsStateWithLifecycle(emptyList())
    val habits by remember { dao.habits() }.collectAsStateWithLifecycle(null)
    val logs by remember { dao.habitLogs() }.collectAsStateWithLifecycle(emptyList())
    val running by remember { dao.runningSession() }.collectAsStateWithLifecycle(null)
    val itemTimes by remember { dao.itemTimes() }.collectAsStateWithLifecycle(emptyList())
    val habitDone = remember(logs) { logs.groupBy { it.habitId }.mapValues { (_, l) -> l.map { it.date }.toSet() } }

    var screen by rememberSaveable { mutableStateOf(Screen.TODAY) }
    var filter by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var editingHabit by remember { mutableStateOf<Habit?>(null) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val now = LocalDateTime.now()
    val sorted = todos?.sortedForDisplay(now)

    fun write(block: suspend AppDao.() -> Unit) {
        app.scope.launch { dao.block() }
    }

    fun undoable(message: String, undo: suspend AppDao.() -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            val result = snackbar.showSnackbar(message, actionLabel = "Visszavonás", duration = SnackbarDuration.Short)
            if (result == SnackbarResult.ActionPerformed) write(undo)
        }
    }

    fun complete(item: Item) {
        write {
            delay(350) // let the check animation play before the row leaves
            upsert(item.copy(status = ItemStatus.DONE, completedAt = Instant.now()))
        }
        undoable(doneMessages.random()) { upsert(item) }
    }

    fun toggleHabit(habit: Habit) {
        val today = LocalDate.now()
        val done = habitDone[habit.id].orEmpty()
        write { toggleHabit(habit.id, today) }
        if (today !in done) {
            val message = listOfNotNull("Pipa.", streakLabel(habit, habit.streak(done + today, today))?.let { "$it." }).joinToString(" ")
            scope.launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(message, duration = SnackbarDuration.Short)
            }
        }
    }

    /** Start this timer, or stop it if it is the running one. */
    fun timer(itemId: Long?, habitId: Long?) {
        val stop = running?.let { it.itemId == itemId && it.habitId == habitId } == true
        write { if (stop) stopTimer(Instant.now(), LocalDate.now()) else startTimer(itemId, habitId, Instant.now(), LocalDate.now()) }
    }

    fun newItem(): Item = when (screen) {
        Screen.TODAY -> Item(deadlineDate = now.toLocalDate())
        Screen.ALL -> Item(categoryId = filter)
        Screen.IDEAS -> Item(type = ItemType.IDEA)
        else -> Item()
    }

    LaunchedEffect(openItemId) {
        if (openItemId != null) {
            dao.item(openItemId)?.let { editing = it }
            onItemOpened()
        }
    }

    BackHandler(screen != Screen.TODAY) { screen = Screen.TODAY }

    ModalNavigationDrawer(
        drawerState = drawer,
        drawerContent = {
            ModalDrawerSheet {
                Spacer(Modifier.height(12.dp))
                Screen.entries.forEach { target ->
                    val inboxCount = if (target == Screen.INBOX) todos?.count { it.categoryId == null } ?: 0 else 0
                    NavigationDrawerItem(
                        label = { Text(target.title) },
                        selected = target == screen,
                        onClick = {
                            screen = target
                            filter = null
                            scope.launch { drawer.close() }
                        },
                        badge = if (inboxCount > 0) {
                            { Text("$inboxCount") }
                        } else {
                            null
                        },
                        modifier = Modifier.padding(NavigationDrawerItemDefaults.ItemPadding),
                    )
                }
            }
        },
    ) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = { Text(screen.title) },
                        navigationIcon = {
                            IconButton(onClick = { scope.launch { drawer.open() } }) {
                                Icon(Icons.Default.Menu, contentDescription = "Menü")
                            }
                        },
                    )
                    running?.let { session ->
                        val title = session.habitId?.let { id -> habits?.firstOrNull { it.id == id }?.title }
                            ?: session.itemId?.let { id -> todos?.firstOrNull { it.id == id }?.title }
                            ?: "Időmérő"
                        TimerBar(title, session.startedAt) { write { stopTimer(Instant.now(), LocalDate.now()) } }
                    }
                }
            },
            floatingActionButton = {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    if (screen == Screen.CATEGORIES) {
                        FloatingActionButton(onClick = { editingCategory = Category(name = "", color = categoryColors.first()) }) {
                            Icon(Icons.Default.Add, contentDescription = "Új kategória")
                        }
                    } else if (screen == Screen.HABITS) {
                        FloatingActionButton(onClick = { editingHabit = Habit() }) {
                            Icon(Icons.Default.Add, contentDescription = "Új szokás")
                        }
                    } else if (screen != Screen.SETTINGS) {
                        SmallFloatingActionButton(onClick = { editing = newItem() }) {
                            Icon(Icons.Default.Add, contentDescription = "Új elem")
                        }
                        FloatingActionButton(onClick = { context.startActivity(Intent(context, CaptureActivity::class.java)) }) {
                            Icon(painterResource(R.drawable.ic_mic), contentDescription = "Hangrögzítés")
                        }
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
        ) { padding ->
            Box(Modifier.padding(padding)) {
                val list = @Composable { items: List<Item>?, empty: String, done: Boolean ->
                    ItemList(
                        items = items,
                        categories = categories,
                        now = now,
                        empty = empty,
                        onClick = { editing = it },
                        onDone = if (done) ::complete else null,
                    )
                }
                when (screen) {
                    Screen.TODAY -> TodayScreen(
                        today = sorted?.filter { isForToday(it, now) },
                        all = sorted.orEmpty(),
                        categories = categories,
                        now = now,
                        onClick = { editing = it },
                        onDone = ::complete,
                        habits = habits.orEmpty(),
                        habitDone = habitDone,
                        runningHabitId = running?.habitId,
                        onHabitClick = { editingHabit = it },
                        onHabitToggle = ::toggleHabit,
                        onHabitTimer = { timer(null, it.id) },
                    )
                    Screen.ALL -> Column {
                        CategoryChips(categories, filter, "Mind", { filter = it }, Modifier.padding(horizontal = 16.dp))
                        list(sorted?.filter { filter == null || it.categoryId == filter }, "Nincs itt semmi.", true)
                    }
                    Screen.INBOX -> list(sorted?.filter { it.categoryId == null }, "A Beérkezett üres. Így szép.", true)
                    Screen.HABITS -> HabitList(
                        habits, habitDone, categories, running?.habitId,
                        onClick = { editingHabit = it },
                        onToggle = ::toggleHabit,
                        onTimer = { timer(null, it.id) },
                    )
                    Screen.IDEAS -> list(ideas, "Még nincs ötlet. Majd jön.", false)
                    Screen.CATEGORIES -> CategoryList(categories) { editingCategory = it }
                    Screen.SETTINGS -> SettingsScreen()
                }
            }
        }
    }

    editing?.let { item ->
        ItemEditor(
            initial = item,
            categories = categories,
            onSave = {
                write { upsert(it) }
                editing = null
            },
            onDelete = if (item.id != 0L) {
                {
                    app.scope.launch { app.deleteItem(item) }
                    editing = null
                    undoable("Törölve.") { upsert(item.copy(calendarEventId = null)) }
                }
            } else {
                null
            },
            onDismiss = { editing = null },
            measuredSeconds = itemTimes.firstOrNull { it.itemId == item.id }?.seconds ?: 0,
            timerRunning = running?.itemId == item.id && item.id != 0L,
            onTimer = if (item.id != 0L && item.type == ItemType.TODO) {
                { timer(item.id, null) }
            } else {
                null
            },
        )
    }

    editingHabit?.let { habit ->
        HabitEditor(
            initial = habit,
            categories = categories,
            onSave = {
                write { upsert(it) }
                editingHabit = null
            },
            onDelete = if (habit.id != 0L) {
                {
                    write { delete(habit) }
                    editingHabit = null
                }
            } else {
                null
            },
            onDismiss = { editingHabit = null },
        )
    }

    editingCategory?.let { category ->
        CategoryEditor(
            initial = category,
            onSave = {
                write { upsert(it) }
                editingCategory = null
            },
            onDelete = if (category.id != 0L) {
                {
                    write { delete(category) }
                    editingCategory = null
                }
            } else {
                null
            },
            onDismiss = { editingCategory = null },
        )
    }
}
