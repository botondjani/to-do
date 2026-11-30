package io.github.botondjani.todo.ai

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.botondjani.todo.App
import io.github.botondjani.todo.notify.withReminder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId

/** Works through every pending item when online; the UI never waits for it. */
class AiWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as App
        val dao = app.db.dao()
        val key = app.settings.geminiKey.first() ?: return Result.success()
        val model = app.settings.geminiModel.first()
        val knowledge = app.settings.knowledge.first()
        while (true) {
            val pending = dao.aiPendingItems().ifEmpty { return Result.success() }
            val categories = dao.categories().first()
            for (item in pending) {
                val result = try {
                    callGemini(key, model, prompt(item, categories, LocalDateTime.now(), knowledge))
                } catch (e: AiRejected) {
                    return Result.failure() // bad key/model: try again when settings change
                } catch (e: IOException) {
                    return Result.retry()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null // unparsable answer: leave this one as it is
                }
                val current = dao.item(item.id) ?: continue // deleted meanwhile
                val updated = result?.let { applyResult(current, it, categories) } ?: current.copy(aiPending = false)
                dao.upsert(updated.withReminder(current, Instant.now(), ZoneId.systemDefault()))
            }
        }
    }

    companion object {
        fun enqueue(context: Context) {
            val request = OneTimeWorkRequestBuilder<AiWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork("ai", ExistingWorkPolicy.KEEP, request)
        }
    }
}
