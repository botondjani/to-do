package io.github.botondjani.todo.notify

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import androidx.test.core.app.ApplicationProvider
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.Item
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Instant

/** Android 12: no POST_NOTIFICATIONS / USE_EXACT_ALARM; reminders must still work. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class RemindersApi31Test {
    private val app = ApplicationProvider.getApplicationContext<App>()

    @Test fun notifiesAndSchedulesWithoutTheAndroid13Permissions() = runBlocking {
        app.settings.update { NotifySettings().let { d -> d.copy(night = d.night.copy(on = false)) } }
        app.db.dao().insert(Item(title = "Fogorvos", remindAt = Instant.now().minusSeconds(60)))
        Reminders.fire(app)
        val titles = shadowOf(app.getSystemService(NotificationManager::class.java)).allNotifications
            .map { it.extras.getString(Notification.EXTRA_TITLE) }
        assertEquals(listOf("Fogorvos"), titles.filter { it == "Fogorvos" })
        assertNotNull(shadowOf(app.getSystemService(AlarmManager::class.java)).peekNextScheduledAlarm())
    }
}
