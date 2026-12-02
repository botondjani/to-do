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
    private val openNew = mutableStateOf(false)
    /** Text shared from another app (a place from Google Maps): opens as a new todo. */
    private val shared = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) {
            openItemId.value = Reminders.itemIdFrom(intent)
            openReview.value = Reminders.isReview(intent)
            openNew.value = intent.getBooleanExtra(EXTRA_NEW, false)
            shared.value = sharedText(intent)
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
                    openNew = openNew.value,
                    onNewOpened = { openNew.value = false },
                    shared = shared.value,
                    onSharedOpened = { shared.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        openItemId.value = Reminders.itemIdFrom(intent)
        openReview.value = Reminders.isReview(intent)
        openNew.value = intent.getBooleanExtra(EXTRA_NEW, false)
        shared.value = sharedText(intent)
    }

    private fun sharedText(intent: Intent) =
        intent.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT)?.takeIf { it.isNotBlank() }

    companion object {
        /** Open the editor for a new todo (widget "+"). */
        const val EXTRA_NEW = "new"
    }
}
