package io.github.botondjani.todo.ui

import android.content.Context
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ShareTest {
    @Test fun sharedImageHasContentUri() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(File(context.cacheDir, "share").apply { mkdirs() }, "lista.png").apply { writeBytes(byteArrayOf(1)) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        assertEquals("content", uri.scheme)
    }
}
