package com.carlosrpg.cardeck.shell.lab

import android.content.Intent
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.annotation.StringRes
import com.carlosrpg.cardeck.BuildConfig
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.shell.DeckApp
import com.carlosrpg.cardeck.shell.DeckService
import com.carlosrpg.cardeck.shell.Scene
import com.carlosrpg.cardeck.window.AppReport
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.near
import com.carlosrpg.cardeck.window.text
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

enum class Check(@param:StringRes val title: Int) {
    TWO_APPS(R.string.lab_two_apps),
    TAP_APPS(R.string.lab_tap_apps),
    TAP_PANE(R.string.lab_tap_pane),
    SWAP(R.string.lab_swap),
    MOVE(R.string.lab_move),
    ZOOM(R.string.lab_zoom),
    CENTRE(R.string.lab_centre),
    BARS(R.string.lab_bars),
    KEYBOARD(R.string.lab_keyboard),
    REVERSE(R.string.lab_reverse),
}

enum class Answer { YES, NO, SKIP }

data class Result(val answer: Answer?, val lines: List<String>)

/**
 * The checks the owner runs in the car by hand: each shows something, measures what it can, and asks what the eyes see. Results go
 * to the page and to a text file. Nothing here writes to the car.
 */
class Lab(private val app: DeckApp) {
    /** [question] is what the pane asks now; null: working. */
    data class State(
        val running: Check? = null,
        @param:StringRes val question: Int? = null,
        val paneTaps: Int = 0,
        val typing: Boolean = false,
        val results: Map<Check, Result> = emptyMap(),
        val apps: List<String> = emptyList(),
        val log: List<String> = emptyList(),
        val file: String? = null,
    )

    private val _state = MutableStateFlow(State(apps = defaultApps()))
    val state: StateFlow<State> = _state.asStateFlow()

    private val answers = Channel<Answer>(Channel.CONFLATED)
    private var job: Job? = null
    private var watching: Job? = null
    private val name = "lab-${DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss").format(LocalDateTime.now())}.txt"

    fun answer(answer: Answer) {
        answers.trySend(answer)
    }

    fun tapPane() = _state.update { it.copy(paneTaps = it.paneTaps + 1) }

    /** The text field needs the keyboard, and with it the focus. */
    fun type(on: Boolean) {
        _state.update { it.copy(typing = on) }
        DeckService.running.value?.let { service -> service.show(keyboardScene(service)) }
    }

    fun choose(place: Int, packageName: String) = _state.update { s ->
        val old = s.apps[place]
        // The same app in two places is no test: they change places.
        s.copy(apps = s.apps.mapIndexed { i, a -> if (i == place) packageName else if (a == packageName) old else a })
    }

    /** Installed apps that can be opened, without this one: package to label. */
    fun installed(): List<Pair<String, String>> {
        val pm = app.packageManager
        return pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
            .filter { it.activityInfo.packageName != app.packageName }
            .map { it.activityInfo.packageName to it.loadLabel(pm).toString() }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
    }

    private fun defaultApps(): List<String> {
        val all = installed().map { it.first }
        val first = listOf(listOf("com.carlosrpg.waze", "com.waze"), listOf("com.google.android.youtube", "com.google.android.apps.automotive.youtube"))
            .mapNotNull { names -> names.firstOrNull { it in all } }
        return (first + (all - first.toSet())).take(3)
    }

    /** Keeps a log of the gear, the camera and the deck's own hiding, with times. */
    fun watch() {
        if (watching != null) return
        watching = app.scope.launch {
            combine(app.signals.raw, DeckService.state) { raw, deck ->
                // The answer's own time changes with every reading.
                listOf("gear=${raw.gear}", "rvc=${raw.connection}", "video=${raw.video}", "reversing=${raw.reversing}", "hidden=${deck.hidden}")
            }.distinctUntilChanged().collect { now ->
                val line = "${LocalTime.now().truncatedTo(ChronoUnit.MILLIS)}  ${now.joinToString("  ")}"
                _state.update { it.copy(log = (it.log + line).takeLast(LOG_LINES)) }
            }
        }
    }

    /** Runs [checks] one by one over the deck, then comes back to the page. */
    fun run(checks: List<Check>) {
        job?.cancel()
        job = app.scope.launch {
            val service = DeckService.running.first { it != null }!!
            try {
                for (check in checks) {
                    while (answers.tryReceive().isSuccess) Unit
                    _state.update { it.copy(running = check, question = null, paneTaps = 0, typing = false) }
                    val lines = mutableListOf<String>()
                    Log.i(TAG, "$check")
                    val answer = Steps(service, lines).perform(check)
                    Log.i(TAG, "$check $answer $lines")
                    _state.update { it.copy(results = it.results + (check to Result(answer, lines))) }
                    save()
                }
            } finally {
                service.coverOverride = null
                _state.update { it.copy(running = null, question = null, typing = false) }
            }
            app.startActivity(Intent(app, LabActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    /** Back to the page, with what was done so far. */
    fun stop(open: Boolean = true) {
        job?.cancel()
        if (open) app.startActivity(Intent(app, LabActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    /** Everything as text. In English: it is read by the developer. */
    fun report(): String = buildString {
        val s = _state.value
        appendLine("CarDeck ${BuildConfig.VERSION_NAME} mock=${BuildConfig.USE_MOCK} ${Build.MODEL} ${Build.DISPLAY}")
        DeckService.running.value?.let { d ->
            val f = d.frame
            appendLine("screen ${f.screen.text()} bars ${d.bars} usable ${f.usable.text()} centre ${f.centre.text()}")
            appendLine("strip ${f.strip.height} dock ${f.dock.height} density ${app.resources.displayMetrics.densityDpi}")
        }
        appendLine("apps ${s.apps}")
        s.results.forEach { (check, r) ->
            appendLine("== $check: ${r.answer}")
            r.lines.forEach { appendLine("   $it") }
        }
        appendLine("== log")
        s.log.forEach { appendLine(it) }
    }

    suspend fun save() {
        val text = report()
        val saved = withContext(Dispatchers.IO) {
            try {
                File(app.getExternalFilesDir(null), name).apply { writeText(text) }.path
            } catch (e: IOException) {
                Log.w(TAG, "save", e)
                null
            }
        }
        _state.update { it.copy(file = saved) }
    }

    private fun keyboardScene(service: DeckService) =
        labScene(service, this, emptyMap(), info = if (service.frame.grid == Grid.PORTRAIT) CellRect(1, 1, 6, 3) else CellRect(1, 1, 12, 2))

    private inner class Steps(private val service: DeckService, private val lines: MutableList<String>) {
        private val apps = _state.value.apps
        private val portrait = service.frame.grid == Grid.PORTRAIT
        private val top = if (portrait) CellRect(1, 1, 6, 5) else CellRect(1, 1, 6, 4)
        private val bottom = if (portrait) CellRect(1, 6, 6, 5) else CellRect(7, 1, 6, 4)
        private val info = if (portrait) CellRect(1, 11, 6, 2) else CellRect(1, 5, 12, 2)
        private val whole = if (portrait) CellRect(1, 1, 6, 10) else CellRect(1, 1, 12, 4)
        private val two = if (apps.size >= 2) mapOf(apps[0] to top, apps[1] to bottom) else emptyMap()

        suspend fun perform(check: Check): Answer? {
            if (apps.size < 3 && check !in setOf(Check.KEYBOARD, Check.REVERSE)) {
                lines += "needs three apps"
                return null
            }
            return when (check) {
                Check.TWO_APPS -> {
                    show(two)
                    val answer = ask(R.string.ask_two_apps)
                    lines += "title bar with buttons: ${ask(R.string.ask_caption)}"
                    answer
                }
                Check.TAP_APPS -> {
                    show(two, quiet = true)
                    ask(R.string.ask_tap_apps).also { stay(two) }
                }
                Check.TAP_PANE -> {
                    show(two, quiet = true)
                    val answer = ask(R.string.ask_tap_pane)
                    lines += "pane taps ${_state.value.paneTaps}"
                    stay(two)
                    answer
                }
                Check.SWAP -> {
                    show(two, quiet = true)
                    show(mapOf(apps[0] to bottom, apps[1] to top))
                    ask(R.string.ask_swap)
                }
                Check.MOVE -> {
                    show(mapOf(apps[0] to top), quiet = true)
                    val to = service.frame.cell(bottom)
                    for (byTask in listOf(false, true)) {
                        val got = service.engine.tryMove(apps[0], to, byTask)
                        lines += "by ${if (byTask) "task" else "intent"}: asked ${to.text()} got ${got?.text()}: " +
                            if (got?.near(to) == true) "MOVES" else "REFUSED"
                    }
                    null
                }
                Check.ZOOM -> {
                    show(two, quiet = true)
                    show(mapOf(apps[0] to whole))
                    val zoomed = ask(R.string.ask_zoom)
                    show(two)
                    if (zoomed == Answer.YES) ask(R.string.ask_two_apps) else zoomed
                }
                Check.CENTRE -> {
                    show(two, quiet = true)
                    show(mapOf(apps[2] to whole))
                    val opened = ask(R.string.ask_centre)
                    show(two)
                    if (opened == Answer.YES) ask(R.string.ask_two_apps) else opened
                }
                Check.BARS -> bars()
                Check.KEYBOARD -> keyboard()
                Check.REVERSE -> {
                    present(labScene(service, this@Lab, emptyMap(), whole))
                    val from = LocalTime.now().toString()
                    // The log keeps only the last lines, so by time and not by place.
                    ask(R.string.ask_reverse).also { lines += _state.value.log.filter { it > from } }
                }
            }
        }

        private suspend fun bars(): Answer? {
            var answer: Answer? = null
            for (cover in listOf(false, true)) {
                service.coverOverride = cover
                show(two)
                val f = service.frame
                lines += "${if (cover) "cover" else "fit"}: bars ${service.bars} usable ${f.usable.text()} strip ${f.strip.height} dock ${f.dock.height}"
                val seen = ask(if (cover) R.string.ask_cover else R.string.ask_fit)
                lines += "${if (cover) "cover" else "fit"}: $seen"
                if (answer != Answer.NO) answer = seen
            }
            service.coverOverride = null
            return answer
        }

        private suspend fun keyboard(): Answer? {
            present(keyboardScene(service))
            val watch = app.scope.launch {
                DeckAccessibilityService.screen.collect { s -> s?.keyboard?.let { k -> "keyboard ${k.text()}".let { if (it !in lines) lines += it } } }
            }
            return try {
                ask(R.string.ask_keyboard)
            } finally {
                watch.cancel()
            }
        }

        private suspend fun show(cells: Map<String, CellRect>, quiet: Boolean = false) =
            present(labScene(service, this@Lab, cells, info), quiet)

        private suspend fun present(scene: Scene, quiet: Boolean = false) {
            _state.update { it.copy(question = null) }
            val start = SystemClock.elapsedRealtime()
            service.show(scene, front = DeckService.ownPage.value)
            val done = withTimeoutOrNull(PRESENT_MS) { service.arranged.first { it?.scene === scene } }
            if (done == null) lines += "NOT SHOWN: hidden=${DeckService.state.value.hidden}"
            if (quiet && done?.reports.orEmpty().all { it.bounds?.near(it.target) == true }) return
            done?.reports.orEmpty().forEach { lines += it.line() }
            lines += "${SystemClock.elapsedRealtime() - start} ms, tasks ${service.engine.taskCounts(scene.apps.keys)?.values}"
        }

        private suspend fun stay(cells: Map<String, CellRect>) {
            delay(STAY_MS)
            val seen = DeckAccessibilityService.current()?.apps
            cells.forEach { (app, cell) ->
                val at = seen?.firstOrNull { it.packageName == app }?.bounds
                lines += "$app ${if (at?.near(service.frame.cell(cell)) == true) "STAYS" else "GONE, now ${at?.text()}"}"
            }
        }

        private suspend fun ask(@StringRes question: Int): Answer {
            while (answers.tryReceive().isSuccess) Unit
            _state.update { it.copy(question = question) }
            Log.i(TAG, "ASK ${app.resources.getResourceEntryName(question)}")
            return answers.receive().also { _state.update { s -> s.copy(question = null) } }
        }

        private fun AppReport.line() = "$app $outcome wanted ${target.text()} got ${bounds?.let(PxRect::text)} [${steps.joinToString("; ")}]"
    }

    private companion object {
        const val TAG = "DeckLab"
        const val LOG_LINES = 200
        const val PRESENT_MS = 90_000L
        const val STAY_MS = 800L
    }
}
