package com.carlosrpg.cardeck.shell.lab

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.shell.Accent
import com.carlosrpg.cardeck.shell.Back
import com.carlosrpg.cardeck.shell.BigButton
import com.carlosrpg.cardeck.shell.Card
import com.carlosrpg.cardeck.shell.DeckService
import com.carlosrpg.cardeck.shell.Ink
import com.carlosrpg.cardeck.shell.MockButtons
import com.carlosrpg.cardeck.shell.Raised
import com.carlosrpg.cardeck.shell.Scene
import com.carlosrpg.cardeck.shell.Words
import com.carlosrpg.cardeck.shell.deck
import kotlinx.coroutines.delay

private const val INFO = "info"

/** Where the checks put things, on either grid. */
enum class Place(private val portrait: CellRect, private val landscape: CellRect) {
    TOP(CellRect(1, 1, 6, 5), CellRect(1, 1, 6, 4)),
    BOTTOM(CellRect(1, 6, 6, 5), CellRect(7, 1, 6, 4)),
    INFO(CellRect(1, 11, 6, 2), CellRect(1, 5, 12, 2)),
    WHOLE(CellRect(1, 1, 6, 10), CellRect(1, 1, 12, 4));

    fun cell(grid: Grid) = if (grid == Grid.PORTRAIT) portrait else landscape
}

/** One check on screen: the apps, a pane with the question (a sheet when [info] is null), the answers in the dock, and the ways out in the rail. */
fun labScene(service: DeckService, lab: Lab, apps: Map<String, Place>, info: Place? = Place.INFO): Scene = Scene(
    service.frame.grid,
    apps = apps.mapValues { it.value.cell(service.frame.grid) },
    panes = info?.let { mapOf(INFO to it.cell(service.frame.grid)) }.orEmpty(),
    focus = Scene.SHEET.takeIf { lab.state.value.typing },
    sheet = if (info == null) { { LabInfo(service, lab) } } else null,
    strip = { LabStrip(lab) },
    rail = { LabRail(service, lab) },
    dock = { LabDock(lab) },
    pane = { LabInfo(service, lab) },
    missing = {
        Column(Modifier.fillMaxSize().background(Card).padding(16.dp), verticalArrangement = spacedBy(8.dp)) {
            Words(stringResource(R.string.app_not_here, it.app), bold = true)
            Words("${it.outcome} ${it.steps.joinToString("; ")}", size = 16)
        }
    },
    again = { labScene(service, lab, apps, info) },
)

@Composable
private fun LabStrip(lab: Lab) {
    val state by lab.state.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxSize().background(Raised).padding(horizontal = 28.dp), verticalAlignment = Alignment.CenterVertically) {
        Words(state.running?.let { "${it.ordinal + 1}/${Check.entries.size}  ${stringResource(it.title)}" }.orEmpty(), bold = true, size = 22)
    }
}

@Composable
private fun LabRail(service: DeckService, lab: Lab) =
    Column(Modifier.fillMaxSize().background(Back).padding(horizontal = 10.dp), verticalArrangement = spacedBy(12.dp)) {
        BigButton(stringResource(R.string.lab_stop), Modifier.weight(1f).fillMaxWidth(), size = 18) { lab.stop() }
        BigButton(stringResource(R.string.leave), Modifier.weight(1f).fillMaxWidth(), size = 18) {
            lab.stop(open = false)
            service.leave()
        }
    }

@Composable
private fun LabDock(lab: Lab) {
    val state by lab.state.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxSize().background(Back).padding(14.dp), horizontalArrangement = spacedBy(14.dp)) {
        if (state.question == null) {
            Words(stringResource(R.string.lab_working), Modifier.align(Alignment.CenterVertically), size = 26)
        } else {
            val button = Modifier.weight(1f).fillMaxHeight()
            BigButton(stringResource(R.string.answer_yes), button, main = true, size = 28) { lab.answer(Answer.YES) }
            BigButton(stringResource(R.string.answer_no), button, size = 28) { lab.answer(Answer.NO) }
            BigButton(stringResource(R.string.answer_skip), button, size = 28) { lab.answer(Answer.SKIP) }
        }
    }
}

@Composable
private fun LabInfo(service: DeckService, lab: Lab) {
    val state by lab.state.collectAsStateWithLifecycle()
    Column(
        Modifier.fillMaxSize().background(Card, RoundedCornerShape(24.dp)).clickable { lab.tapPane() }.verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = spacedBy(10.dp),
    ) {
        Words(stringResource(state.question ?: R.string.lab_working), size = 24, bold = true)
        when (state.running) {
            Check.TAP_PANE -> Words(stringResource(R.string.pane_taps, state.paneTaps), size = 24, color = Accent)
            Check.KEYBOARD -> Field(state.typing, lab::type)
            Check.REVERSE -> {
                state.log.takeLast(2).forEach { Words(it, size = 16) }
                service.deck.mock?.let { MockButtons(it) }
            }
            else -> Unit
        }
    }
}

@Composable
private fun Field(typing: Boolean, type: (Boolean) -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    if (!typing) return BigButton(stringResource(R.string.open_keyboard), main = true, size = 24) { type(true) }
    LaunchedEffect(Unit) {
        // The window has to have the focus before the keyboard can be asked for.
        delay(300)
        focus.requestFocus()
        keyboard?.show()
    }
    BasicTextField(
        text, { text = it }, Modifier.fillMaxWidth().background(Back).padding(18.dp).focusRequester(focus),
        textStyle = TextStyle(Ink, fontSize = 26.sp), cursorBrush = SolidColor(Accent), singleLine = true,
    )
    BigButton(stringResource(R.string.close_keyboard), size = 24) {
        keyboard?.hide()
        type(false)
    }
}
