package io.github.botondjani.todo.data

import android.content.Context
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import io.github.botondjani.todo.App
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import kotlin.system.exitProcess

const val DB_NAME = "todo.db"

/** Whole-database backup file: exact copy, older backups are migrated by Room when opened. */
object Backup {
    fun export(app: App, out: OutputStream) {
        val copy = File(app.cacheDir, "export.db").apply { delete() }
        app.db.openHelper.writableDatabase.execSQL("VACUUM INTO '${copy.path.replace("'", "''")}'") // consistent, WAL included
        copy.inputStream().use { it.copyTo(out) }
        copy.delete()
    }

    /** Copies the chosen file aside; null if it isn't a backup this version can open. */
    fun stage(context: Context, input: InputStream): File? {
        val file = File(context.cacheDir, "import.db")
        input.use { source -> file.outputStream().use { source.copyTo(it) } }
        val ok = runCatching {
            SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                db.version in 1..DB_VERSION &&
                    db.rawQuery("SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'items'", null).use { it.count == 1 }
            }
        }.getOrDefault(false)
        if (!ok) file.delete()
        return file.takeIf { ok }
    }

    /** Swaps the database for [staged]. The open database is closed: restart right after. */
    fun replace(app: App, staged: File) {
        app.db.close()
        val path = app.getDatabasePath(DB_NAME)
        listOf("", "-wal", "-shm", "-journal").forEach { File(path.path + it).delete() }
        staged.copyTo(path, overwrite = true)
        staged.delete()
    }

    fun restart(context: Context) {
        context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            ?.let(context::startActivity)
        exitProcess(0)
    }
}
