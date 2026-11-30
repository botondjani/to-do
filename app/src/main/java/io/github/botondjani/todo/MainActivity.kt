package io.github.botondjani.todo

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.mutableStateOf
import io.github.botondjani.todo.notify.Reminders
import io.github.botondjani.todo.ui.AppRoot
import io.github.botondjani.todo.ui.AppTheme

class MainActivity : ComponentActivity() {
    /** Item to open in the editor (from a notification tap). */
    private val openItemId = mutableStateOf<Long?>(null)
    private val openReview = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            openItemId.value = Reminders.itemIdFrom(intent)
            openReview.value = Reminders.isReview(intent)
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 0)
            }
        }
        setContent {
            AppTheme {
                AppRoot(
                    openItemId = openItemId.value,
                    onItemOpened = { openItemId.value = null },
                    openReview = openReview.value,
                    onReviewOpened = { openReview.value = false },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openItemId.value = Reminders.itemIdFrom(intent)
        openReview.value = Reminders.isReview(intent)
    }
}
