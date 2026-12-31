package com.carlosrpg.cardeck.window

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Debug
import android.os.ParcelFileDescriptor
import android.os.Process
import android.util.Log
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** One of the system's tasks. [display] 0 is the centre one; the instrument cluster is another. [alive]: its app is still in memory. */
data class AppTask(val id: Int, val packageName: String, val display: Int, val alive: Boolean = false)

/**
 * The tasks of every app, topmost first, from the system's own report: Android has no other way to give an app the id of another
 * app's task, and without it a window that exists cannot be moved. Needs the two permissions checked by [readable], given over adb.
 */
class Tasks(private val context: Context, private val scope: CoroutineScope) {
    /** Null: not allowed, or the report could not be read. */
    suspend fun read(): List<AppTask>? {
        return withContext(Dispatchers.IO) {
            if (!readable(context)) return@withContext null
            try {
                val (out, into) = ParcelFileDescriptor.createPipe()
                // Another thread: the pipe is much smaller than the report.
                scope.launch(Dispatchers.IO) { into.use { Debug.dumpService("activity", it.fileDescriptor, arrayOf("activities")) } }
                val text = ParcelFileDescriptor.AutoCloseInputStream(out).use { it.readBytes().decodeToString() }
                tasksFrom(text, userId = Process.myUid() / UIDS_PER_USER).takeIf { it.isNotEmpty() }
            } catch (e: IOException) {
                null.also { Log.w("DeckTasks", e) }
            } catch (e: RuntimeException) {
                null.also { Log.w("DeckTasks", e) }
            }
        }
    }

    companion object {
        private const val UIDS_PER_USER = 100_000

        fun readable(context: Context) = listOf(Manifest.permission.DUMP, Manifest.permission.PACKAGE_USAGE_STATS)
            .all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }
}

/**
 * From the text of `dumpsys activity activities`, topmost first. Android 11 names the app of a task before its processes; Android 15 has
 * only the lines of the activities, where the process comes first. Whatever does not look like either is skipped.
 */
fun tasksFrom(dump: String, userId: Int): List<AppTask> {
    val found = mutableListOf<AppTask>()
    var display: Int? = null
    var task: MatchResult? = null
    /** In [found], the task these lines are of; -1: one that is left out. */
    var last = -1
    var alive = false
    for (line in dump.lineSequence()) {
        DISPLAY.find(line)?.let { display = it.groupValues[1].toIntOrNull() }
        TASK.find(line)?.let {
            task = it
            last = -1
            alive = false
        }
        if (PROCESS in line) {
            alive = true
            if (last >= 0) found[last] = found[last].copy(alive = true)
        }
        val (id, user) = task?.destructured ?: continue
        val owner = OWNER.find(line)?.groupValues?.get(1) ?: continue
        display?.let {
            if (user.toInt() == userId) {
                found += AppTask(id.toInt(), owner, it, alive)
                last = found.lastIndex
            }
        }
        // The lines after it are of the activities in the task, which may be other apps'.
        task = null
    }
    return found
}

private val DISPLAY = Regex("""^Display #(\d+)""")
private val TASK = Regex("""^\s*\* Task\{\S+ #(\d+) .*\bU=(\d+)""")
private const val PROCESS = " app=ProcessRecord{"
private val OWNER = Regex("""^\s*mActivityComponent=([^/\s]+)/""")
