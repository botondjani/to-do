package io.github.botondjani.todo

import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ManifestTest {
    /** Without INTERNET every Gemini call failed silently. */
    @Test fun requestsWhatTheFeaturesNeed() {
        val context = ApplicationProvider.getApplicationContext<App>()
        val requested = context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS).requestedPermissions.orEmpty().toSet()
        listOf("INTERNET", "RECORD_AUDIO", "POST_NOTIFICATIONS", "USE_EXACT_ALARM", "READ_CALENDAR", "WRITE_CALENDAR", "ACCESS_FINE_LOCATION", "ACCESS_BACKGROUND_LOCATION")
            .forEach { assertTrue(it, "android.permission.$it" in requested) }
    }
}
