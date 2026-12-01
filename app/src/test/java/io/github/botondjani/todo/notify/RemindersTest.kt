package io.github.botondjani.todo.notify

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.Item
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant
import java.time.temporal.ChronoUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class RemindersTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val dao = app.db.dao()
    private val notifications = app.getSystemService(NotificationManager::class.java)

    @Before
    fun setUp() = runBlocking {
        shadowOf(app).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        // Tests run at any hour: no quiet time.
        // Today's morning, evening and weekly checks done: only the items under test can ring.
        val today = java.time.LocalDate.now()
        app.settings.update { NotifySettings().let { d -> d.copy(night = d.night.copy(on = false), lastMorning = today, lastEvening = today, lastReview = today) } }
    }

    private fun posted(title: String): Notification? = shadowOf(notifications).allNotifications
        .firstOrNull { it.extras.getString(Notification.EXTRA_TITLE) == title }

    private fun actions(n: Notification) = n.actions.map { it.title.toString() }

    private fun waitFor(condition: suspend () -> Boolean) = runBlocking {
        repeat(100) {
            shadowOf(app.mainLooper).idle()
            if (condition()) return@runBlocking
            Thread.sleep(20)
        }
        error("condition not met")
    }

    @Test
    fun dueReminderIsShownWithButtonsAndCleared() = runBlocking {
        val id = dao.insert(Item(title = "Fogorvos", remindAt = Instant.now().minusSeconds(60)))
        Reminders.fire(app)
        val n = posted("Fogorvos")!!
        assertEquals("Fogorvos", n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(listOf("Kész", "Később", "Holnap"), actions(n))
        assertNull(dao.item(id)!!.remindAt)
    }

    @Test
    fun headsUpThenTheMomentItself() = runBlocking {
        val due = java.time.LocalDateTime.now().plusMinutes(30).withSecond(0).withNano(0)
        val id = dao.insert(Item(title = "Bence felhívása", deadlineDate = due.toLocalDate(), deadlineTime = due.toLocalTime(), remindAt = Instant.now().minusSeconds(1)))
        Reminders.fire(app)
        assertTrue(posted("Bence felhívása") != null)
        assertEquals(due.atZone(java.time.ZoneId.systemDefault()).toInstant(), dao.item(id)!!.remindAt) // re-armed for the moment
    }

    @Test
    fun laterPostponesOneHour() {
        val id = runBlocking { dao.insert(Item(title = "Számla")) }
        app.sendBroadcast(Intent(app, ActionReceiver::class.java).setAction(Action.LATER.name).putExtra("itemId", id))
        waitFor { dao.item(id)!!.postponeCount == 1 }
        val remindAt = runBlocking { dao.item(id)!!.remindAt!! }
        assertTrue(ChronoUnit.MINUTES.between(Instant.now(), remindAt) in 58..60)
    }

    @Test
    fun thirdPostponeAsks() = runBlocking {
        val id = dao.insert(Item(title = "Garázs", postponeCount = 3, remindAt = Instant.now().minusSeconds(1)))
        Reminders.fire(app)
        assertEquals(listOf("Bontsd kisebbre", "Későbbre", "Töröld"), actions(posted("Garázs")!!))
    }

    @Test
    fun alarmIsSetForNextReminder() = runBlocking {
        val at = Instant.now().plus(2, ChronoUnit.HOURS)
        dao.insert(Item(title = "Edzés", remindAt = at))
        Reminders.schedule(app)
        val alarm = shadowOf(app.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm()!!
        assertEquals(at.toEpochMilli() / 1000, alarm.triggerAtTime / 1000)
    }

    @Test
    fun eveningListsWhatIsStillDueToday() = runBlocking {
        app.settings.update { it.copy(eveningTime = java.time.LocalTime.MIDNIGHT, lastEvening = null) }
        dao.insert(Item(title = "Óraterv nyomtatása", deadlineDate = java.time.LocalDate.now()))
        Reminders.fire(app)
        assertEquals("Még ma: 1 teendő", posted("Még ma: 1 teendő")?.extras?.getString(Notification.EXTRA_TITLE))
    }

    @Test
    fun mutedShowsNothing() = runBlocking {
        app.settings.update { it.copy(muteUntil = java.time.LocalDateTime.MAX, eveningTime = java.time.LocalTime.MIDNIGHT, lastEvening = null) }
        dao.insert(Item(title = "Csendben", remindAt = Instant.now().minusSeconds(60), deadlineDate = java.time.LocalDate.now()))
        Reminders.fire(app)
        assertNull(posted("Csendben"))
        assertNull(posted("Még ma: 1 teendő"))
    }
}
