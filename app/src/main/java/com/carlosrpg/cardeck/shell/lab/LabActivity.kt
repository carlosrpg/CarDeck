package com.carlosrpg.cardeck.shell.lab

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.shell.BackdropActivity
import com.carlosrpg.cardeck.shell.Commands
import com.carlosrpg.cardeck.shell.DeckService
import com.carlosrpg.cardeck.shell.MockButtons
import com.carlosrpg.cardeck.shell.PageLook
import com.carlosrpg.cardeck.shell.Permissions
import com.carlosrpg.cardeck.shell.deck
import com.carlosrpg.cardeck.shell.text
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Heading
import com.carlosrpg.cardeck.theme.Segments
import com.carlosrpg.cardeck.theme.Words
import com.carlosrpg.cardeck.window.Camera
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.HideReason
import com.carlosrpg.cardeck.window.TitleBarChoice
import kotlinx.coroutines.launch

/** "Diagnostics": starts the checks and shows their results, large enough to photograph. The deck stays away while it is in front. */
class LabActivity : ComponentActivity() {
    private val lab get() = deck.lab

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        DeckService.start(this, DeckService.ACTION_IDLE)
        lab.watch()
        setContent { PageLook { Page() } }
    }

    override fun onStart() {
        super.onStart()
        DeckService.ownPage.value = true
    }

    override fun onStop() {
        DeckService.ownPage.value = false
        // With what the log has since the last check: the 360 camera is tried on this page.
        deck.scope.launch { lab.save() }
        super.onStop()
    }

    @Composable
    private fun Page() {
        val state by lab.state.collectAsStateWithLifecycle()
        val raw by deck.signals.raw.collectAsStateWithLifecycle()
        val hidden by DeckService.state.collectAsStateWithLifecycle()
        val access by DeckAccessibilityService.running.collectAsStateWithLifecycle()
        var picking by rememberSaveable { mutableStateOf<Int?>(null) }
        var gallery by rememberSaveable { mutableStateOf(false) }
        val installed = remember { lab.installed() }
        if (gallery) return Gallery { gallery = false }
        val warn = DeckTheme.colors.accent2Text
        val good = DeckTheme.colors.accentText
        val page = Modifier.fillMaxSize().background(DeckTheme.colors.solid).padding(horizontal = 40.dp)
        LazyColumn(page, verticalArrangement = spacedBy(14.dp)) {
            item { Heading(stringResource(R.string.lab_title), Modifier.padding(top = 40.dp), size = 36) }
            picking?.let { place ->
                item { Words(stringResource(R.string.lab_pick, place + 1), size = 26, bold = true) }
                items(installed) { (pkg, label) ->
                    BigButton(label, Modifier.fillMaxWidth(), size = 26) {
                        lab.choose(place, pkg)
                        picking = null
                    }
                }
                return@LazyColumn
            }
            item {
                Row(horizontalArrangement = spacedBy(14.dp)) {
                    BigButton(stringResource(R.string.lab_run_all), Modifier.weight(2f), main = true, size = 28) { run(Check.entries) }
                    BigButton(stringResource(R.string.open_deck), Modifier.weight(1f), size = 24) {
                        startActivity(Intent(this@LabActivity, BackdropActivity::class.java))
                        // Left open, it would come up over the deck when the process is started again.
                        finishAndRemoveTask()
                    }
                    BigButton(stringResource(R.string.leave), Modifier.weight(1f), size = 24) {
                        DeckService.running.value?.leave()
                        finishAndRemoveTask()
                    }
                }
            }
            item { BigButton(stringResource(R.string.gallery_open), Modifier.fillMaxWidth(), size = 24) { gallery = true } }
            if (access == null) item { Words(stringResource(R.string.lab_not_ready), size = 24, color = warn) }
            Permissions.lacking(this@LabActivity).minus(Permissions.ACCESSIBILITY).forEach { item { Commands(it) } }
            item { TitleBarLines() }
            item { Words(stringResource(R.string.lab_apps), size = 22) }
            itemsIndexed(state.apps) { i, pkg ->
                BigButton("${i + 1}: ${installed.firstOrNull { it.first == pkg }?.second ?: pkg}", Modifier.fillMaxWidth(), size = 24) { picking = i }
            }
            item {
                Words(stringResource(R.string.lab_live), size = 26, bold = true)
                Words("gear=${raw.gear} (${deck.signals.gear()})   rvc=${raw.connection}", size = 24)
                val camera = deck.signals.camera()
                Words("VIDEO_SIGNAL=${raw.rvc.video.last}   RVC_STATUS=${raw.rvc.reversing.last}   ($camera)", size = 24)
                Words("read in ${raw.videoMs} ms, ${raw.reversingMs} ms   hidden=${hidden.hidden}", size = 24)
                hidden.hidden?.takeIf { it != HideReason.OWN_PAGE }?.let { Words(stringResource(it.text), size = 26, bold = true, color = warn) }
                when (camera) {
                    Camera.NOT_CONNECTED -> Words(stringResource(R.string.lab_no_camera), size = 22, color = warn)
                    Camera.NOT_REPORTED -> Words(stringResource(R.string.lab_camera_not_reported), size = 22, color = warn)
                    else -> Unit
                }
                Words(stringResource(R.string.lab_try_camera), size = 22)
            }
            deck.mock?.let {
                item { MockButtons(it) }
                item { MockFeedButtons() }
            }
            item { CarValues(deck.car) }
            deck.mock?.let { item { MockCarButtons(it.bus, deck.car) } }
            items(Check.entries) { check ->
                val result = state.results[check]
                Row(horizontalArrangement = spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    BigButton(stringResource(R.string.lab_run), size = 24) { run(listOf(check)) }
                    Words("${check.ordinal + 1}. ${stringResource(check.title)}", Modifier.weight(1f), size = 24, bold = true)
                    Words(
                        result?.let { it.answer?.name ?: "-" }.orEmpty(), size = 24, bold = true,
                        color = if (result?.answer == Answer.NO) warn else good,
                    )
                }
                result?.lines?.forEach { Words(it, size = 20) }
            }
            item { Words(stringResource(R.string.lab_log), size = 26, bold = true) }
            items(state.log.asReversed()) { Words(it, size = 20) }
            item { Words(state.file?.let { stringResource(R.string.lab_saved, it) }.orEmpty(), Modifier.padding(bottom = 40.dp), size = 20) }
        }
    }

    @Composable
    private fun TitleBarLines() = Column(verticalArrangement = spacedBy(14.dp)) {
        val bar = deck.titleBar
        val state by bar.state.collectAsStateWithLifecycle()
        Words(stringResource(R.string.title_bar), size = 26, bold = true)
        Words(stringResource(R.string.title_bar_how), size = 22)
        val measured = bar.measured?.let { "$it px" } ?: stringResource(R.string.title_bar_unknown)
        Words(stringResource(R.string.title_bar_is, measured, "${bar.height} px"), size = 24)
        Segments(TitleBarChoice.entries.map { stringResource(it.title) }, state.choice.ordinal) { bar.choose(TitleBarChoice.entries[it]) }
    }

    private fun run(checks: List<Check>) {
        // The deck, which keeps asking, may not be up.
        Permissions.ask(this)
        if (Permissions.missing().isEmpty()) lab.run(checks) else startActivity(Intent(this, BackdropActivity::class.java))
    }
}
