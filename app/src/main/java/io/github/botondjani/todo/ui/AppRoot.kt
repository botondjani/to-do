package io.github.botondjani.todo.ui

import androidx.compose.material.icons.filled.Done
import io.github.botondjani.todo.notify.withReminder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import io.github.botondjani.todo.data.whatNow
import io.github.botondjani.todo.data.NowPick
import io.github.botondjani.todo.data.upcomingChecklist
import io.github.botondjani.todo.data.checklistEditDate
import io.github.botondjani.todo.data.checklistMorning
import io.github.botondjani.todo.data.reopen
import io.github.botondjani.todo.data.complete
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import io.github.botondjani.todo.R
import io.github.botondjani.todo.capture.CaptureActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.botondjani.todo.App
import io.github.botondjani.todo.notify.MORNING
import io.github.botondjani.todo.data.AppDao
import io.github.botondjani.todo.data.Category
import io.github.botondjani.todo.ai.stepsPrompt
import io.github.botondjani.todo.ai.suggestSteps
import io.github.botondjani.todo.data.Goal
import io.github.botondjani.todo.data.Habit
import io.github.botondjani.todo.data.Milestone
import io.github.botondjani.todo.data.ChecklistTick
import io.github.botondjani.todo.data.checklistFor
import io.github.botondjani.todo.data.dueToday
import io.github.botondjani.todo.data.weekStart
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import kotlinx.coroutines.Dispatchers
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.text.style.TextOverflow
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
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

enum class Screen(val title: String, val icon: ImageVector, val group: String) {
    TODAY("Ma", Icons.Default.Home, "Napi"),
    CHECKLIST("Reggeli lista", Icons.Default.Notifications, "Napi"),
    ALL("Összes", Icons.AutoMirrored.Filled.List, "Napi"),
    CALENDAR("Naptár", Icons.Default.DateRange, "Napi"),
    INBOX("Beérkezett", Icons.Default.Email, "Napi"),
    SEARCH("Keresés", Icons.Default.Search, "Napi"),
    QUICK("Gyors teendők", Icons.Default.Done, "Napi"),
    HABITS("Szokások", Icons.Default.Refresh, "Hosszabb távon"),
    GOALS("Célok", Icons.Default.Star, "Hosszabb távon"),
    IDEAS("Ötletek", Icons.Default.Create, "Hosszabb távon"),
    REVIEW("Heti összegzés", Icons.Default.Info, "Visszanézés"),
    TROPHIES("Trófeafal", Icons.Default.ThumbUp, "Visszanézés"),
    CATEGORIES("Kategóriák", Icons.Default.Build, "Beállítás"),
    SETTINGS("Beállítások", Icons.Default.Settings, "Beállítás"),
}

/** Always one tap away at the bottom; the rest is under "Több". */
private val bottomScreens = listOf(Screen.TODAY, Screen.ALL, Screen.HABITS, Screen.GOALS)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppRoot(
    openItemId: Long? = null,
    onItemOpened: () -> Unit = {},
    openReview: Boolean = false,
    onReviewOpened: () -> Unit = {},
    openNew: Boolean = false,
    onNewOpened: () -> Unit = {},
) {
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
    val goals by remember { dao.openGoals() }.collectAsStateWithLifecycle(null)
    val milestones by remember { dao.milestones() }.collectAsStateWithLifecycle(emptyList())
    val goalItems by remember { dao.goalItems() }.collectAsStateWithLifecycle(emptyList())
    val achievements by remember { dao.achievements() }.collectAsStateWithLifecycle(null)
    val places by remember { dao.places() }.collectAsStateWithLifecycle(emptyList())
    val allSteps by remember { dao.steps() }.collectAsStateWithLifecycle(emptyList())
    val allItems by remember { dao.allItems() }.collectAsStateWithLifecycle(emptyList())
    val checklist by remember { dao.checklistItems() }.collectAsStateWithLifecycle(emptyList())
    val checklistTicks by remember { dao.checklistTicks() }.collectAsStateWithLifecycle(emptyList())
    val notifySettings by remember { app.settings.notify }.collectAsStateWithLifecycle(null)
    val habitDone = remember(logs) { logs.groupBy { it.habitId }.mapValues { (_, l) -> l.map { it.date }.toSet() } }

    var screen by rememberSaveable { mutableStateOf(Screen.TODAY) }
    /** The bottom tab a secondary screen (from the menu) goes back to. */
    var lastTab by rememberSaveable { mutableStateOf(Screen.TODAY) }
    var filter by rememberSaveable { mutableStateOf<Long?>(null) }
    var editing by remember { mutableStateOf<Item?>(null) }
    var editingCategory by remember { mutableStateOf<Category?>(null) }
    var editingHabit by remember { mutableStateOf<Habit?>(null) }
    /** Habit details (week, calendar, history); editing from there. */
    var viewingHabitId by remember { mutableStateOf<Long?>(null) }
    /** The todo being turned into [editingHabit]: deleted once the habit is saved. */
    var habitFrom by remember { mutableStateOf<Item?>(null) }
    var openGoalId by rememberSaveable { mutableStateOf<Long?>(null) }
    val openGoal = goals?.firstOrNull { it.id == openGoalId }.takeIf { screen == Screen.GOALS }
    var editingGoal by remember { mutableStateOf<Goal?>(null) }
    var addingChecklist by remember { mutableStateOf(false) }
    /** The todo in focus mode (full screen). */
    var focusingId by remember { mutableStateOf<Long?>(null) }
    /** "Mit csináljak most?": the suggestion shown, and the ones passed over. */
    var nowPick by remember { mutableStateOf<NowPick?>(null) }
    var nowSkipped by remember { mutableStateOf(emptySet<Long>()) }
    var editingMilestone by remember { mutableStateOf<Milestone?>(null) }
    var sharing by remember { mutableStateOf<Triple<String, String, List<ShareLine>>?>(null) }
    val reviews by remember { dao.reviews() }.collectAsStateWithLifecycle(emptyList())
    var steps by remember { mutableStateOf(emptyList<String>()) }
    var stepsLoading by remember { mutableStateOf(false) }
    val drawer = rememberDrawerState(DrawerValue.Closed)
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    // Re-read on resume so "today" is right after the app sat open overnight.
    var resumes by remember { mutableIntStateOf(0) }
    LifecycleResumeEffect(Unit) {
        resumes++
        onPauseOrDispose {}
    }
    val now = resumes.let { LocalDateTime.now() }
    val sorted = todos?.sortedForDisplay(now)
    val todayStart = now.toLocalDate().atStartOfDay(java.time.ZoneId.systemDefault()).toInstant()
    val doneToday by remember(todayStart) { dao.doneSince(todayStart) }.collectAsStateWithLifecycle(emptyList())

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
        val timing = running?.itemId == item.id
        write {
            if (timing) stopTimer(Instant.now(), LocalDate.now())
            delay(350) // let the check animation play before the row leaves
            this.complete(item) // the DAO one (next occurrence of a repeating todo), not this function
        }
        // No message: the tick is enough, and "Ma kész" can reopen it.
    }

    fun delete(item: Item) {
        app.scope.launch { app.deleteItem(item) }
        undoable("Törölve.") { upsert(item.copy(calendarEventId = null)) }
    }

    fun toggleHabit(habit: Habit) {
        val today = LocalDate.now()
        val done = habitDone[habit.id].orEmpty()
        write { toggleHabit(habit.id, today) }
    }

    /** Start this timer, or stop it if it is the running one. */
    fun timer(itemId: Long?, habitId: Long?) {
        val stop = running?.let { it.itemId == itemId && it.habitId == habitId } == true
        write { if (stop) stopTimer(Instant.now(), LocalDate.now()) else startTimer(itemId, habitId, Instant.now(), LocalDate.now()) }
    }

    fun message(text: String) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(text, duration = SnackbarDuration.Short)
        }
    }

    /** "Javasolj lépéseket": only on request, needs a key and the network. */
    fun suggestStepsFor(goal: Goal) {
        scope.launch {
            val key = app.settings.geminiKey.first() ?: return@launch message("Ehhez Gemini-kulcs kell (Beállítások).")
            stepsLoading = true
            val existing = milestones.filter { it.goalId == goal.id }.map { it.title }
            runCatching {
                withContext(Dispatchers.IO) {
                    suggestSteps(key, app.settings.geminiModel.first(), stepsPrompt(goal.title, goal.targetDate, existing, LocalDate.now()))
                }
            }.onSuccess { steps = it.filter { step -> step !in existing } }.onFailure { message("Most nem sikerült. Van net?") }
            stepsLoading = false
        }
    }

    fun newItem(): Item = when (screen) {
        Screen.TODAY -> Item(deadlineDate = now.toLocalDate())
        Screen.ALL -> Item(categoryId = filter)
        Screen.IDEAS -> Item(type = ItemType.IDEA)
        Screen.QUICK -> Item(quick = true)
        Screen.GOALS -> Item(goalId = openGoal?.id)
        else -> Item()
    }

    LaunchedEffect(openItemId) {
        if (openItemId != null) {
            dao.item(openItemId)?.let { editing = it }
            onItemOpened()
        }
    }

    LaunchedEffect(openNew) {
        if (openNew) {
            screen = Screen.TODAY
            editing = Item(deadlineDate = LocalDate.now())
            onNewOpened()
        }
    }

    LaunchedEffect(openReview) {
        if (openReview) {
            screen = Screen.REVIEW
            onReviewOpened()
        }
    }

    BackHandler(screen != Screen.TODAY) { screen = if (screen in bottomScreens) Screen.TODAY else lastTab }
    BackHandler(drawer.isOpen) { scope.launch { drawer.close() } }
    BackHandler(openGoal != null) {
        openGoalId = null
        steps = emptyList()
    }

    CompositionLocalProvider(
        LocalPlaces provides places.associateBy { it.id },
        LocalSteps provides allSteps.groupBy { it.itemId }.mapValues { (_, s) -> s.count { it.done } to s.size },
    ) {
    // The menu slides in from the right, where its button is. Swiping only closes it: a swipe from the
    // right edge would otherwise clash with swipe-to-delete on the rows.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            // Full height, rounded on the side facing the content (it comes from the right).
            ModalDrawerSheet(drawerShape = RoundedCornerShape(topStart = 16.dp, bottomStart = 16.dp)) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Teendők", Modifier.padding(start = 28.dp, top = 20.dp, bottom = 8.dp), style = MaterialTheme.typography.headlineSmall)
                val drawerScreens = Screen.entries - bottomScreens.toSet()
                drawerScreens.forEachIndexed { index, target ->
                    if (index == 0 || drawerScreens[index - 1].group != target.group) {
                        Text(
                            target.group,
                            Modifier.padding(start = 28.dp, top = 16.dp, bottom = 4.dp),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                    val inboxCount = if (target == Screen.INBOX) todos?.count { it.categoryId == null } ?: 0 else 0
                    NavigationDrawerItem(
                        icon = { Icon(target.icon, contentDescription = null) },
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
            }
            }
        },
    ) {
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Scaffold(
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            if (screen == Screen.TODAY) {
                                Column {
                                    Text(screen.title)
                                    Text(
                                        now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d.", Locale.forLanguageTag("hu"))),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            } else {
                                Text(openGoal?.title ?: screen.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        },
                        actions = {
                            val shareable = when (screen) {
                                Screen.TODAY -> Triple(
                                    "Ma",
                                    now.format(DateTimeFormatter.ofPattern("EEEE, MMMM d.", Locale.forLanguageTag("hu"))),
                                    sorted.orEmpty().filter { isForToday(it, now) }.map { ShareLine(it.title, shareMeta(it, categories, now)) } +
                                        habits.orEmpty().filter { h -> habitDone[h.id].orEmpty().let { h.dueToday(it, now.toLocalDate()) || now.toLocalDate() in it } }
                                            .map { ShareLine(it.title, frequencyLabel(it), done = now.toLocalDate() in habitDone[it.id].orEmpty()) },
                                )
                                Screen.ALL -> Triple(
                                    categories.firstOrNull { it.id == filter }?.name ?: "Összes",
                                    now.format(DateTimeFormatter.ofPattern("yyyy. MMMM d.", Locale.forLanguageTag("hu"))),
                                    sorted.orEmpty().filter { filter == null || it.categoryId == filter }.map { ShareLine(it.title, shareMeta(it, categories, now)) },
                                )
                                else -> null
                            }
                            if (shareable != null) {
                                IconButton(onClick = { sharing = shareable }) { Icon(Icons.Default.Share, contentDescription = "Megosztás képként") }
                            }
                            if (screen != Screen.SEARCH && screen != Screen.SETTINGS) {
                                IconButton(onClick = { screen = Screen.SEARCH }) { Icon(Icons.Default.Search, contentDescription = "Keresés") }
                            }
                            IconButton(onClick = { scope.launch { drawer.open() } }) { Icon(Icons.Default.Menu, contentDescription = "Menü") }
                        },
                        navigationIcon = {
                            if (openGoal != null) {
                                IconButton(onClick = {
                                    openGoalId = null
                                    steps = emptyList()
                                }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Vissza") }
                            } else if (screen !in bottomScreens) {
                                IconButton(onClick = { screen = lastTab }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Vissza") }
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
                // The same three on every screen (but Settings): photo, voice, typing. What they add follows the screen:
                // a habit on Szokások, a goal on Célok, a morning item on the Reggeli lista, a todo elsewhere.
                if (screen != Screen.SETTINGS) {
                    val kind = when (screen) {
                        Screen.HABITS -> "habit"
                        Screen.GOALS -> if (openGoal == null) "goal" else null
                        Screen.CHECKLIST -> "checklist"
                        Screen.IDEAS -> "idea"
                        else -> null
                    }
                    fun capture(photo: Boolean) = context.startActivity(
                        Intent(context, CaptureActivity::class.java).putExtra(CaptureActivity.EXTRA_PHOTO, photo).putExtra(CaptureActivity.EXTRA_KIND, kind),
                    )
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        AppFab({ capture(photo = true) }, painterResource(R.drawable.ic_photo), "Fotóból")
                        AppFab({ capture(photo = false) }, painterResource(R.drawable.ic_mic), "Hangrögzítés")
                        AppFab(
                            {
                                when {
                                    screen == Screen.CATEGORIES -> editingCategory = Category(name = "", color = categoryColors.first())
                                    screen == Screen.HABITS -> editingHabit = Habit()
                                    screen == Screen.GOALS && openGoal == null -> editingGoal = Goal()
                                    screen == Screen.CHECKLIST -> addingChecklist = true
                                    else -> editing = newItem()
                                }
                            },
                            rememberVectorPainter(Icons.Default.Add),
                            "Új elem",
                        )
                    }
                }
            },
            snackbarHost = { SnackbarHost(snackbar) },
            bottomBar = {
                NavigationBar {
                    bottomScreens.forEach { target ->
                        NavigationBarItem(
                            selected = screen == target,
                            onClick = {
                                screen = target
                                lastTab = target
                                filter = null
                                openGoalId = null
                            },
                            icon = { Icon(target.icon, contentDescription = null) },
                            label = { Text(target.title) },
                        )
                    }
                }
            },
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
                        onDelete = ::delete,
                    )
                }
                when (screen) {
                    Screen.TODAY -> TodayScreen(
                        today = sorted?.filter { isForToday(it, now) },
                        categories = categories,
                        now = now,
                        onClick = { editing = it },
                        onDone = ::complete,
                        doneToday = doneToday,
                        onReopen = { item -> write { reopen(item) } },
                        onDelete = ::delete,
                        quickCount = todos.orEmpty().count { it.quick },
                        onQuick = { screen = Screen.QUICK },
                        onWhatNow = {
                            nowSkipped = emptySet()
                            nowPick = whatNow(todos.orEmpty(), now)
                            if (nowPick == null) message("Nincs nyitott teendő. Pihenj.")
                        },
                        others = sorted.orEmpty().filter { !isForToday(it, now) },
                        tomorrow = now.toLocalDate().plusDays(1).let { day ->
                            // Ordered as it will stand tomorrow morning: what's urgent then comes first.
                            todos.orEmpty().filter { it.deadlineDate == day || it.scheduledAt?.toLocalDate() == day }
                                .sortedForDisplay(day.atTime(MORNING))
                        },
                        checklist = notifySettings?.let { checklistMorning(now, it.checklistTime, checklist, checklistTicks) }.orEmpty(),
                        onChecklistTick = { item, done ->
                            write { ChecklistTick(item.id, now.toLocalDate()).let { if (done) untick(it) else tick(it) } }
                        },
                        // The next morning's list: as soon as something just for that morning is on it (put there during the
                        // day), and in the evening anyway.
                        tomorrowChecklist = notifySettings?.let { upcomingChecklist(now, it.checklistTime, it.eveningTime, checklist) }.orEmpty(),
                        tomorrowIsToday = notifySettings?.let { checklistEditDate(now, it.checklistTime) == now.toLocalDate() } == true,
                        onOpenChecklist = { screen = Screen.CHECKLIST },
                        focus = reviews.firstOrNull { it.weekStart == weekStart(now.toLocalDate()).minusWeeks(1) }?.focus.orEmpty(),
                        habits = habits.orEmpty(),
                        habitDone = habitDone,
                        runningHabitId = running?.habitId,
                        onHabitClick = { viewingHabitId = it.id },
                        onHabitToggle = ::toggleHabit,
                        onHabitTimer = { timer(null, it.id) },
                    )
                    Screen.ALL -> Column {
                        CategoryChips(categories, filter, "Mind", { filter = it }, Modifier.padding(horizontal = 16.dp))
                        list(sorted?.filter { filter == null || it.categoryId == filter }, "Nincs itt semmi.", true)
                    }
                    Screen.INBOX -> list(sorted?.filter { it.categoryId == null }, "A Beérkezett üres. Így szép.", true)
                    Screen.QUICK -> list(sorted?.filter { it.quick }, "Nincs gyors teendő. Mondd: „ez gyors”, vagy jelöld a szerkesztőben.", true)
                    Screen.HABITS -> HabitList(
                        habits, habitDone, categories, running?.habitId,
                        onClick = { viewingHabitId = it.id },
                        onToggle = ::toggleHabit,
                        onTimer = { timer(null, it.id) },
                    )
                    Screen.GOALS -> if (openGoal == null) {
                        GoalList(goals, milestones, goalItems, onOpen = { openGoalId = it.id }, onNew = { editingGoal = Goal() })
                    } else {
                        val goal = openGoal
                        GoalDetail(
                            goal = goal,
                            milestones = milestones.filter { it.goalId == goal.id },
                            items = goalItems.filter { it.goalId == goal.id }.sortedBy { it.status },
                            categories = categories,
                            now = now,
                            steps = steps,
                            stepsLoading = stepsLoading,
                            onEditGoal = { editingGoal = goal },
                            onNewMilestone = { editingMilestone = Milestone(goalId = goal.id) },
                            onEditMilestone = { editingMilestone = it },
                            onToggleMilestone = { m -> write { upsert(m.copy(completedAt = if (m.completedAt == null) Instant.now() else null)) } },
                            onNewItem = { m -> editing = Item(goalId = goal.id, milestoneId = m?.id) },
                            onEditItem = { editing = it },
                            onDoneItem = ::complete,
                            onSuggest = { suggestStepsFor(goal) },
                            onAcceptStep = { step ->
                                write { upsert(Milestone(goalId = goal.id, title = step)) }
                                steps = steps - step
                            },
                            onDismissStep = { steps = steps - it },
                            onComplete = {
                                write { completeGoal(goal, Instant.now(), LocalDate.now()) }
                                openGoalId = null
                                steps = emptyList()
                                message("Gratulálok! Felkerült a Trófeafalra.")
                            },
                        )
                    }
                    Screen.TROPHIES -> TrophyWall(achievements)
                    Screen.CHECKLIST -> ChecklistScreen(now, ::message)
                    Screen.REVIEW -> ReviewScreen(
                        categories = categories,
                        now = now,
                        onEditItem = { editing = it },
                        onDoneItem = ::complete,
                        onShare = { title, subtitle, lines -> sharing = Triple(title, subtitle, lines) },
                        onMessage = ::message,
                        onDeleteItem = ::delete,
                    )
                    Screen.IDEAS -> list(ideas, "Még nincs ötlet. Majd jön.", false)
                    Screen.CATEGORIES -> CategoryList(categories) { editingCategory = it }
                    Screen.SETTINGS -> SettingsScreen()
                    Screen.SEARCH -> SearchScreen(
                        allItems, categories, allSteps.groupBy { it.itemId }, now,
                        onClick = { editing = it },
                        onDone = ::complete,
                        onReopen = { item -> write { reopen(item) } },
                    )
                    Screen.CALENDAR -> CalendarScreen(
                        todos.orEmpty(), categories, now,
                        onClick = { editing = it },
                        onDone = ::complete,
                        onMove = { item, day ->
                            // An appointment keeps its time, a deadline its time of day.
                            val moved = if (item.scheduledAt != null) item.copy(scheduledAt = day.atTime(item.scheduledAt.toLocalTime())) else item.copy(deadlineDate = day)
                            write { upsert(moved.withReminder(item, Instant.now(), java.time.ZoneId.systemDefault())) }
                            message("Áthelyezve: ${dateLabel(day, now.toLocalDate())}")
                        },
                    )
                }
            }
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
                    delete(item)
                    editing = null
                }
            } else {
                null
            },
            onDismiss = { editing = null },
            onFocus = if (item.id != 0L && item.type == ItemType.TODO) {
                {
                    editing = null
                    focusingId = item.id
                }
            } else {
                null
            },
            onMakeHabit = if (item.id != 0L && item.type == ItemType.TODO) {
                {
                    habitFrom = item
                    editingHabit = Habit(title = item.title, categoryId = item.categoryId)
                    editing = null
                }
            } else {
                null
            },
            measuredSeconds = itemTimes.firstOrNull { it.itemId == item.id }?.seconds ?: 0,
            timerRunning = running?.itemId == item.id && item.id != 0L,
            onTimer = if (item.id != 0L && item.type == ItemType.TODO) {
                { timer(item.id, null) }
            } else {
                null
            },
        )
    }

    viewingHabitId?.let { id -> habits?.firstOrNull { it.id == id } }?.let { habit ->
        HabitDetail(
            habit = habit,
            done = habitDone[habit.id].orEmpty(),
            onToggleDay = { day -> write { toggleHabit(habit.id, day) } },
            onEdit = {
                viewingHabitId = null
                editingHabit = habit
            },
            onDismiss = { viewingHabitId = null },
        )
    }

    editingHabit?.let { habit ->
        HabitEditor(
            initial = habit,
            categories = categories,
            onSave = {
                write { upsert(it) }
                editingHabit = null
                // A todo turned into this habit goes away (undo brings it back).
                habitFrom?.let { item ->
                    app.scope.launch { app.deleteItem(item) }
                    undoable("Szokás lett belőle.") { upsert(item.copy(calendarEventId = null)) }
                }
                habitFrom = null
            },
            onDelete = if (habit.id != 0L) {
                {
                    write { delete(habit) }
                    editingHabit = null
                }
            } else {
                null
            },
            onDismiss = {
                editingHabit = null
                habitFrom = null
            },
        )
    }

    sharing?.let { (title, subtitle, lines) -> SharePreview(title, subtitle, lines) { sharing = null } }
    }

    nowPick?.let { pick ->
        AlertDialog(
            onDismissRequest = { nowPick = null },
            title = { Text("Most ezt:") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(pick.item.title, style = MaterialTheme.typography.titleLarge)
                    Text(pick.reason, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    nowPick = null
                    focusingId = pick.item.id
                }) { Text("Kezdjük (fókusz)") }
            },
            dismissButton = {
                TextButton(onClick = {
                    nowSkipped = nowSkipped + pick.item.id
                    nowPick = whatNow(todos.orEmpty(), now, nowSkipped) ?: run { message("Nincs több ötletem."); null }
                }) { Text("Másikat") }
            },
        )
    }

    focusingId?.let { id -> todos?.firstOrNull { it.id == id } }?.let { item ->
        // The clock runs while in focus (it's the todo's own timer, so the time is kept).
        LaunchedEffect(item.id) { if (running?.itemId != item.id) timer(item.id, null) }
        FocusScreen(
            item = item,
            startedAt = running?.takeIf { it.itemId == item.id }?.startedAt,
            onDone = {
                focusingId = null
                complete(item)
            },
            onExit = {
                focusingId = null
                if (running?.itemId == item.id) timer(item.id, null)
            },
        )
    }

    if (addingChecklist) {
        ChecklistAddDialog(
            date = notifySettings?.let { checklistEditDate(now, it.checklistTime) } ?: now.toLocalDate().plusDays(1),
            today = now.toLocalDate(),
            onAdd = { write { insertChecklist(it) } },
            onDismiss = { addingChecklist = false },
        )
    }

    editingGoal?.let { goal ->
        TitleDateEditor(
            label = "Mi a nagy cél?",
            initialTitle = goal.title,
            initialDate = goal.targetDate,
            onSave = { title, date ->
                write { upsert(goal.copy(title = title, targetDate = date)) }
                editingGoal = null
            },
            onDelete = if (goal.id != 0L) {
                {
                    write { delete(goal) }
                    editingGoal = null
                    openGoalId = null
                }
            } else {
                null
            },
            onDismiss = { editingGoal = null },
        )
    }

    editingMilestone?.let { milestone ->
        TitleDateEditor(
            label = "Mérföldkő",
            initialTitle = milestone.title,
            initialDate = milestone.targetDate,
            onSave = { title, date ->
                write { upsert(milestone.copy(title = title, targetDate = date)) }
                editingMilestone = null
            },
            onDelete = if (milestone.id != 0L) {
                {
                    write { delete(milestone) }
                    editingMilestone = null
                }
            } else {
                null
            },
            onDismiss = { editingMilestone = null },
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

/** "ma 17:00 · Startupok" for the shared image. */
private fun shareMeta(item: Item, categories: List<Category>, now: LocalDateTime): String = listOfNotNull(
    item.scheduledAt?.let { deadlineLabel(it.toLocalDate(), it.toLocalTime(), now.toLocalDate()) },
    item.deadlineDate?.let { "határidő: " + deadlineLabel(it, item.deadlineTime, now.toLocalDate()) },
    categories.firstOrNull { it.id == item.categoryId }?.name,
).joinToString(" · ")
