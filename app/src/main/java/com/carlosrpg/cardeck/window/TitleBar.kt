package com.carlosrpg.cardeck.window

import android.content.Context
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.annotation.StringRes
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.PxRect
import kotlin.math.ceil
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** What the user says of the title bar that Android may draw in the top of a freeform window. */
enum class TitleBarChoice(@param:StringRes val title: Int) {
    AUTO(R.string.title_bar_auto), WITH(R.string.title_bar_with), WITHOUT(R.string.title_bar_without),
}

/**
 * In pixels. [measured] null: not known here. [usual]: Android's own bar. Up to Android 13 every app draws it itself; from 14 on that is
 * off, and whether the system draws one is up to the maker of the car.
 */
fun titleBarHeight(choice: TitleBarChoice, measured: Int?, sdk: Int, usual: Int) = when (choice) {
    TitleBarChoice.WITHOUT -> 0
    TitleBarChoice.WITH -> measured?.takeIf { it > 0 } ?: usual
    TitleBarChoice.AUTO -> measured ?: if (sdk <= Build.VERSION_CODES.TIRAMISU) usual else 0
}

/** When to measure, in a start of the app. [waits]: how many starts to leave out, after one in which it failed. */
class Attempts(private var waits: Int, private val keep: (Int) -> Unit) {
    /** Null: not asked in this start. */
    private var left: Int? = null

    /** Each time that it was cut short, but not for ever. */
    fun may(): Boolean {
        val n = left ?: if (waits > 0) 0.also { keep(--waits) } else TRIES
        left = maxOf(n - 1, 0)
        return n > 0
    }

    /** Each failure holds back the first app for seconds: a system that refuses the window is not asked at every start. */
    fun failed() {
        left = 0
        waits = STARTS
        keep(waits)
    }

    private companion object {
        const val TRIES = 3
        const val STARTS = 5
    }
}

/** The height of that bar: measured once for each version of the system, unless the user knows better. */
class TitleBar(private val context: Context) {
    /** [system]: where [height] was measured. */
    data class State(val choice: TitleBarChoice, val height: Int?, val system: String?)

    private val store = context.getSharedPreferences("title bar", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(
        State(
            TitleBarChoice.entries.find { it.name == store.getString("choice", null) } ?: TitleBarChoice.AUTO,
            store.getInt("height", -1).takeIf { it >= 0 }, store.getString("system", null),
        ),
    )
    val state: StateFlow<State> = _state.asStateFlow()
    private val density get() = context.resources.displayMetrics.density
    private val system get() = "${Build.FINGERPRINT} $density"
    private val attempts = Attempts(if (store.getString("failed on", null) == system) store.getInt("waits", 0) else 0) { waits ->
        store.edit { putInt("waits", waits).putString("failed on", system) }
    }

    /** Null: not measured on this version of the system. */
    val measured get() = _state.value.run { height.takeIf { system == this@TitleBar.system } }
    val height get() = titleBarHeight(_state.value.choice, measured, Build.VERSION.SDK_INT, ceil(USUAL_DP * density).toInt())

    fun mayMeasure() = measured == null && attempts.may()

    fun choose(choice: TitleBarChoice) {
        store.edit { putString("choice", choice.name) }
        _state.update { it.copy(choice = choice) }
    }

    /** Null: it did not work. */
    fun measured(height: Int?) {
        if (height == null) return attempts.failed()
        val here = system
        store.edit { putInt("height", height).putString("system", here) }
        _state.update { it.copy(height = height, system = here) }
    }

    private companion object {
        /** 57 pixels on the Android 11 emulator. */
        const val USUAL_DP = 42
    }
}

/** For [WindowEngine.titleBar]: an app window of our own that nobody sees, for a moment. It says where its content begins. */
class ProbeActivity : ComponentActivity() {
    /** [bounds]: where the window came up. */
    data class Seen(val bounds: PxRect, val titleBar: Int)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.attributes = window.attributes.apply { alpha = 0f }
        window.addFlags(WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        val content = View(this)
        setContentView(content)
        // Counts from the moment that the window is there. A bar of the system's own may come a little after it.
        val turn = intent.getIntExtra(TURN, 0)
        content.postDelayed({ if (wanted.value == turn) look(content)?.let { seen.value = it } }, SETTLE_MS)
        lifecycleScope.launch {
            wanted.first { it != turn }
            finishAndRemoveTask()
        }
    }

    /** Null: the window has gone. */
    private fun look(content: View): Seen? {
        val insets = content.rootWindowInsets ?: return null
        val at = windowManager.currentWindowMetrics.bounds
        val top = IntArray(2).also(content::getLocationInWindow)[1] - insets.getInsets(WindowInsets.Type.statusBars()).top
        val told = insets.getInsets(WindowInsets.Type.captionBar()).top
        return Seen(PxRect(at.left, at.top, at.right, at.bottom), maxOf(top, told, 0))
    }

    companion object {
        private const val SETTLE_MS = 400L

        internal const val TURN = "turn"

        /** The number of the window that is waited for, each has its own; any other goes, also one that comes up too late. 0: none. */
        internal val wanted = MutableStateFlow(0)
        internal val seen = MutableStateFlow<Seen?>(null)
    }
}
