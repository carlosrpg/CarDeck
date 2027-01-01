package com.carlosrpg.cardeck.shell

import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.shell.lab.LabActivity
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.SheetFrame
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Wallpaper
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.HideReason
import com.carlosrpg.cardeck.window.RvcSignal
import com.carlosrpg.cardeck.window.WindowEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The wallpaper behind the deck. While the deck is on screen no touch reaches it: a tap would bring it in front of the app windows.
 * Otherwise it says what is missing or why the deck is hidden. The car's own bars always stay visible here, so that its Home button
 * is there whatever happens to the deck.
 */
class BackdropActivity : ComponentActivity() {
    /** How often the deck has brought this page in front of an app. */
    private val covers = MutableStateFlow(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setDecorFitsSystemWindows(false)
        setContent { PageLook { Page() } }
        // With no app open Back comes here, and closing this page would take the deck with it.
        val stay = onBackPressedDispatcher.addCallback(this, enabled = false) {}
        lifecycleScope.launch {
            combine(DeckService.state, covers) { state, _ -> state }.collectLatest {
                stay.isEnabled = it.wanted
                val floats = it.wanted && it.hidden == null
                window.setFlags(if (floats) WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE else 0, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
                // The graphics can keep back what this window drew while many opened at once, or while an app covered it ("Opening
                // Waze..." gone, but still seen when the app goes), until it draws again once it is seen.
                for (wait in REDRAW_MS) {
                    delay(wait)
                    window.decorView.invalidate()
                }
            }
        }
        if (savedInstanceState == null) opened(intent) else ifEnabled { DeckService.start(this, DeckService.ACTION_RETURN) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        opened(intent)
    }

    /** By the user, or by the deck itself, which only wants it in front. */
    private fun opened(intent: Intent) {
        if (intent.action == WindowEngine.ACTION_COVER) return covers.update { it + 1 }
        ifEnabled(::show)
    }

    private fun ifEnabled(start: () -> Unit) {
        lifecycleScope.launch { if (deck.controller.ready().config.enabled) start() }
    }

    private fun show() {
        DeckAccessibilityService.retry()
        DeckService.start(this, DeckService.ACTION_SHOW)
    }

    /** Opened while the deck is switched off. */
    @Composable
    private fun Off() = Box(Modifier.fillMaxSize().padding(60.dp), Alignment.Center) {
        SheetFrame(stringResource(R.string.off_title)) {
            Words(stringResource(R.string.off_how), size = 24)
            BigButton(stringResource(R.string.off_end), main = true, size = 24) {
                deck.controller.send(DeckEvent.Configure { it.copy(enabled = true) })
                show()
            }
        }
    }

    @Composable
    private fun Page() {
        val stored by deck.controller.state.collectAsStateWithLifecycle()
        if (stored?.config?.enabled == false) {
            Wallpaper()
            return Off()
        }
        val state by DeckService.state.collectAsStateWithLifecycle()
        var missing by remember { mutableStateOf(Permissions.missing()) }
        var asked by remember { mutableStateOf(false) }
        // Granted from a computer, with no callback to the app.
        LaunchedEffect(Unit) {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) {
                    withContext(Dispatchers.IO) { Permissions.ask(this@BackdropActivity) }
                    missing = Permissions.missing()
                    asked = true
                    if (Permissions.ACCESSIBILITY in missing) DeckAccessibilityService.enable(this@BackdropActivity)
                    delay(1_000)
                }
            }
        }
        Wallpaper()
        // The deck cannot float without the accessibility service, so a list from a second ago that still misses it is wrong.
        val floats = state.wanted && state.hidden == null && Permissions.OVERLAY !in missing
        // Only the service is missing, and the deck is switching it on.
        val mending = missing == listOf(Permissions.ACCESSIBILITY) && DeckAccessibilityService.mayEnable(this)
        var late by remember { mutableStateOf(false) }
        LaunchedEffect(floats, mending) {
            // From the start again when an app over the whole screen goes: the deck is about to come up.
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                late = false
                delay(if (mending) MEND_MS else QUIET_MS)
                // At a slow start the first answer comes later, and until then every permission seems to be missing.
                snapshotFlow { asked }.first { it }
                late = true
            }
        }
        if (floats) return Opening()
        // What is true only while the deck is starting is not worth a page, which would be seen between the cards for a moment.
        if (!late) return
        val why = state.hidden?.takeIf { it != HideReason.OWN_PAGE }
        val title = when {
            missing.isNotEmpty() -> R.string.missing_title
            why != null -> R.string.hidden_title
            else -> R.string.app_name
        }
        Box(Modifier.fillMaxSize().padding(60.dp), Alignment.Center) {
            SheetFrame(stringResource(title)) {
                if (missing.isNotEmpty()) {
                    Words(stringResource(R.string.missing_how), size = 22)
                    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = spacedBy(20.dp)) {
                        Permissions.lacking(this@BackdropActivity).forEach { Commands(it) }
                    }
                } else if (why != null) {
                    Words(stringResource(why.text), size = 24)
                }
                Row(horizontalArrangement = spacedBy(Space.gap)) {
                    BigButton(stringResource(R.string.open_deck), main = true, size = 24) { show() }
                    BigButton(stringResource(R.string.lab_title), size = 24) {
                        startActivity(Intent(this@BackdropActivity, LabActivity::class.java))
                    }
                    BigButton(stringResource(R.string.leave), size = 24) {
                        DeckService.running.value?.leave()
                        finishAndRemoveTask()
                    }
                }
                deck.mock?.let { MockButtons(it) }
            }
        }
    }
}

private val REDRAW_MS = listOf(400L, 1_600L, 8_000L)
private const val QUIET_MS = 1_500L
private const val MEND_MS = 12_000L

/** What is in the place of each app until its window comes over it. */
@Composable
private fun Opening() {
    val service by DeckService.running.collectAsStateWithLifecycle()
    val cells by (service ?: return).cells.collectAsStateWithLifecycle()
    cells.forEach { (app, at) ->
        val size = with(LocalDensity.current) { DpSize(at.width.toDp(), at.height.toDp()) }
        OpeningCard(app, Modifier.absoluteOffset { IntOffset(at.left, at.top) }.requiredSize(size))
    }
}

/** One missing permission, large enough to copy by hand. */
@Composable
internal fun Commands(what: Permissions, title: Boolean = true) = Column(verticalArrangement = spacedBy(8.dp)) {
    if (title) {
        Words(stringResource(what.title), size = 24, bold = true)
        Words(stringResource(what.gives), size = 20)
    }
    val field = Modifier.background(DeckTheme.colors.button, DeckTheme.style.tile).padding(16.dp)
    remember { what.commands() }.forEach {
        // Smaller where a name would not fit in a line, never cut.
        FittedWords(toRead(it), field, size = 26, maxLines = 5, color = DeckTheme.colors.accentText)
    }
}

internal val HideReason.text
    get() = when (this) {
        HideReason.REVERSE -> R.string.hidden_reverse
        HideReason.CAMERA -> R.string.hidden_camera
        HideReason.CAR_UNKNOWN -> R.string.hidden_car_unknown
        HideReason.OWN_PAGE -> R.string.hidden_own_page
        HideReason.PROJECTION -> R.string.hidden_projection
        HideReason.OTHER_APP -> R.string.hidden_other_app
        HideReason.SCREEN_UNKNOWN -> R.string.hidden_screen_unknown
    }

/** Flips the simulated car's signals. Never in the build for the car. */
@Composable
internal fun MockButtons(mock: MockSignals) = Column(verticalArrangement = spacedBy(8.dp)) {
    Words(stringResource(R.string.mock_title))
    Row(horizontalArrangement = spacedBy(8.dp)) {
        listOf("P" to 1, "R" to 2, "N" to 3, "D" to 4).forEach { (name, code) -> BigButton(name) { mock.setGear(code) } }
        BigButton(stringResource(R.string.mock_camera_on)) { mock.setCamera(RvcSignal.ON) }
        BigButton(stringResource(R.string.mock_camera_off)) { mock.setCamera(RvcSignal.OFF) }
        BigButton(stringResource(R.string.mock_camera_none)) { mock.setCamera(100) }
    }
}
