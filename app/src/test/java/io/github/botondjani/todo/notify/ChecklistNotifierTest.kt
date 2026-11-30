package io.github.botondjani.todo.notify

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import io.github.botondjani.todo.App
import io.github.botondjani.todo.data.ChecklistItem
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.LocalDateTime
import java.time.LocalTime

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ChecklistNotifierTest {
    private val app = ApplicationProvider.getApplicationContext<App>()
    private val manager = app.getSystemService(NotificationManager::class.java)

    private fun shown() = shadowOf(manager).allNotifications.filter { !it.isGroupSummary() }.map { it.extras.getString(Notification.EXTRA_TITLE) }
    private fun Notification.isGroupSummary() = flags and Notification.FLAG_GROUP_SUMMARY != 0

    @Test fun stickyEvenWhenMutedUntilTicked() = runBlocking {
        shadowOf(app).grantPermissions(android.Manifest.permission.POST_NOTIFICATIONS)
        // Started already, and muted: the checklist shows anyway.
        app.settings.update { it.copy(checklistTime = LocalTime.MIDNIGHT, muteUntil = LocalDateTime.MAX) }
        app.db.dao().insert(ChecklistItem(title = "Kulcs", daily = true))
        app.db.dao().insert(ChecklistItem(title = "Pénztárca", daily = true))
        ChecklistNotifier.refresh(app)
        assertEquals(setOf("Kulcs", "Pénztárca"), shown().toSet())
        val keys = shadowOf(manager).allNotifications.first { it.extras.getString(Notification.EXTRA_TITLE) == "Kulcs" }
        assertTrue(keys.flags and Notification.FLAG_ONGOING_EVENT != 0)
        assertEquals("Megvan", keys.actions.single().title)

        // "Megvan" from the shade.
        keys.actions.single().actionIntent.send()
        repeat(100) {
            shadowOf(app.mainLooper).idle()
            if (shown() == listOf("Pénztárca")) return@runBlocking
            Thread.sleep(20)
        }
        assertEquals(listOf("Pénztárca"), shown())
    }
}
