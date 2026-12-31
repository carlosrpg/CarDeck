package com.carlosrpg.cardeck.editor

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.cards.CardActions
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.CardId
import com.carlosrpg.cardeck.model.CellRect
import com.carlosrpg.cardeck.model.CellSize
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.DragKind
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Drop
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Preset
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.model.Refusal
import com.carlosrpg.cardeck.model.freeName
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckState
import com.carlosrpg.cardeck.shell.label
import com.carlosrpg.cardeck.theme.BigButton
import com.carlosrpg.cardeck.theme.DeckBar
import com.carlosrpg.cardeck.theme.DeckIcon
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.DialogFrame
import com.carlosrpg.cardeck.theme.FittedWords
import com.carlosrpg.cardeck.theme.Glyph
import com.carlosrpg.cardeck.theme.IconButton
import com.carlosrpg.cardeck.theme.Space
import com.carlosrpg.cardeck.theme.Words
import kotlin.math.roundToInt

/** To edit what is in place [slot] of the dock, or a new layout for it. A preset becomes a copy with a name of its own. */
internal fun Context.editEvent(config: DeckConfig, slot: Int, blank: Boolean = false): DeckEvent {
    val preset = Preset.of(config.active[slot]).takeIf { !blank }
    val name = if (preset == null) getString(R.string.layout_mine) else getString(R.string.layout_my, getString(preset.label))
    return DeckEvent.EditLayout(slot, freeName(name, config.layouts.map { it.name }), blank)
}

/**
 * The layout being changed, over the whole centre: every card is where it will be, and drawn as it is. It is all in one window, so nothing
 * but this moves with the finger; the apps' own windows stay where they are, below, until it is saved. [covered]: by the keyboard.
 */
@Composable
internal fun EditorPage(state: DeckState, editor: Editor, actions: CardActions, covered: Dp, send: (DeckEvent) -> Unit) =
    Box(Modifier.fillMaxSize()) {
        val edit: ((Editor) -> Editor) -> Unit = { send(DeckEvent.Edit(it)) }
        key(editor.grid) { Stage(state, editor, actions, edit) }
        when (val panel = editor.panel) {
            Panel.Add -> CardPicker(state, editor, actions, edit)
            is Panel.AppForm -> {
                val card = panel.id?.let(::AppCardId)
                val spare = card != null && state.config.isSpare(card) && !editor.uses(card)
                AppCardForm(state.config, panel.id, spare, actions.apps, covered, { edit { it.copy(panel = null) } }, send)
            }
            null -> Unit
        }
        if (state.leaving != null) DialogFrame(
            stringResource(R.string.edit_leave_title), stringResource(R.string.edit_leave_text), icon = DeckIcon.EDIT,
            actions = {
                val button = Modifier.weight(1f).fillMaxHeight()
                BigButton(stringResource(R.string.save), button, main = true) { send(DeckEvent.EndEdit(save = true)) }
                BigButton(stringResource(R.string.edit_discard), button) { send(DeckEvent.EndEdit(save = false)) }
                BigButton(stringResource(R.string.edit_go_on), button) { send(DeckEvent.StayInEditor) }
            },
        )
    }

/** The cells and the cards. The other orientation is drawn smaller, in its own proportions. */
@Composable
private fun Stage(state: DeckState, editor: Editor, actions: CardActions, edit: ((Editor) -> Editor) -> Unit) = BoxWithConstraints(
    Modifier.fillMaxSize(), Alignment.Center,
) {
    val grid = editor.grid
    val draft = editor.draft
    val here = grid == state.grid
    val real = if (here) DpSize(maxWidth, maxHeight) else DpSize(grid.centre.width.dp, grid.centre.height.dp)
    val scale = if (here) 1f else minOf(1f, maxWidth / real.width, maxHeight / real.height)
    val area = with(LocalDensity.current) {
        PxRect(0, 0, (real.width * scale).toPx().roundToInt(), (real.height * scale).toPx().roundToInt())
    }
    val density = LocalDensity.current.density
    val gap = (Space.gap.value * density * scale).toInt()
    val tool = if (here) 64.dp else Space.touch
    val toolPx = tool.value * density
    // How far the finger has gone from where it touched.
    var moved by remember { mutableStateOf(Offset.Zero) }
    val latest by rememberUpdatedState(draft)
    val drag = draft.drag
    val colors = DeckTheme.colors
    Box(
        Modifier.size((area.width / density).dp, (area.height / density).dp)
            .pointerInput(area, gap) {
                // On what stands still: a card's own coordinates would move with the finger.
                fun x(at: Offset) = at.x / (area.width + gap) * grid.cols
                fun y(at: Offset) = at.y / (area.height + gap) * grid.rows
                awaitEachGesture {
                    // The buttons on a card have taken theirs.
                    val down = awaitFirstDown()
                    val at = down.position
                    val (id, place) = latest.cards.mapValues { grid.toPx(it.value, area, gap) }.entries
                        .find { (_, r) -> at.x >= r.left && at.x < r.right && at.y >= r.top && at.y < r.bottom } ?: return@awaitEachGesture
                    val handle = at.x > place.right - toolPx && at.y > place.bottom - toolPx
                    down.consume()
                    moved = Offset.Zero
                    edit { it.down(id, if (handle) DragKind.RESIZE else DragKind.MOVE, x(at), y(at)) }
                    var done = false
                    try {
                        done = drag(down.id) { change ->
                            moved = change.position - at
                            change.consume()
                            edit { it.move(x(change.position), y(change.position)) }
                        }
                    } finally {
                        // Taken away by the camera, or by anything else that hides the deck: as if it had not been there.
                        edit { if (done) it.up() else it.cancelDrag() }
                    }
                }
            }
            .drawBehind {
                for (row in 1..grid.rows) for (col in 1..grid.cols) {
                    val r = grid.toPx(CellRect(col, row, 1, 1), area, gap)
                    drawRoundRect(
                        colors.line, Offset(r.left.toFloat(), r.top.toFloat()), Size(r.width.toFloat(), r.height.toFloat()),
                        CornerRadius(10.dp.toPx()), Stroke(1.5.dp.toPx()),
                    )
                }
            },
    ) {
        fun size(r: PxRect) = DpSize((r.width / density).dp, (r.height / density).dp)
        if (draft.cards.isEmpty()) Words(
            stringResource(R.string.edit_empty),
            Modifier.align(Alignment.Center).background(colors.solid, DeckTheme.style.tile).padding(24.dp),
            size = 22, bold = true, align = TextAlign.Center,
        )
        draft.cards.forEach { (id, cell) ->
            key(id) {
                val held = drag?.id == id
                val carried = held && drag!!.kind == DragKind.MOVE
                val place = grid.toPx(if (carried) drag!!.from else cell, area, gap)
                val target = IntOffset(place.left, place.top)
                val finger = if (carried) target + IntOffset(moved.x.roundToInt(), moved.y.roundToInt()) else null
                val slide = remember { Animatable(target, IntOffset.VectorConverter) }
                // It goes on from the finger when that lets go.
                LaunchedEffect(target, finger) { if (finger != null) slide.snapTo(finger) else slide.animateTo(target, tween(SLIDE_MS)) }
                Box(
                    Modifier.zIndex(if (held) 2f else 0f).offset { finger ?: slide.value }.size(size(place))
                        .graphicsLayer { if (finger != null) alpha = .85f },
                ) {
                    CardPicture(id, CellSize(cell.cols, cell.rows), size(place) / scale, state.config, actions, scale)
                    Tools(id, state.config, tool, size(place), edit)
                }
            }
        }
        if (drag != null) {
            val landing = when (draft.drop) {
                Drop.SWAP -> listOf(draft.cards.getValue(drag.over!!), drag.from) to colors.accent2
                Drop.BLOCKED -> listOf(drag.at) to colors.warning
                else -> listOf(drag.at) to colors.accent
            }
            landing.first.forEach { cell ->
                val r = grid.toPx(cell, area, gap)
                Box(
                    Modifier.zIndex(1f).offset { IntOffset(r.left, r.top) }.size(size(r))
                        .background(landing.second.copy(alpha = .22f), DeckTheme.style.card)
                        .border(4.dp, landing.second, DeckTheme.style.card),
                    Alignment.Center,
                ) {
                    val icon = if (draft.drop == Drop.SWAP) DeckIcon.SWAP else DeckIcon.CLOSE.takeIf { draft.drop == Drop.BLOCKED }
                    icon?.let {
                        Box(Modifier.background(colors.solid, DeckTheme.style.tile).padding(10.dp)) {
                            Glyph(it, size = 34, color = if (it == DeckIcon.SWAP) colors.accent2Text else colors.warning)
                        }
                    }
                }
            }
        }
    }
}

private const val SLIDE_MS = 160

/** Over a card: its name, the way out, its apps, and the corner that changes its size, which the stage itself listens to. */
@Composable
private fun BoxScope.Tools(id: CardId, config: DeckConfig, tool: Dp, size: DpSize, edit: ((Editor) -> Editor) -> Unit) {
    val colors = DeckTheme.colors
    val shape = DeckTheme.style.card
    val name = id.title(config)
    Box(
        Modifier.matchParentSize().clip(shape).background(colors.background.copy(alpha = .45f)).drawWithContent {
            drawContent()
            val line = 3.dp.toPx()
            drawOutline(
                shape.createOutline(this.size, layoutDirection, this), colors.accent,
                style = Stroke(line * 2, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4 * line, 3 * line))),
            )
        },
    )
    // One cell high: all in a line.
    val low = size.height < tool * 2 + 8.dp
    val high = minOf(tool, size.height)
    Box(
        Modifier.align(if (low) Alignment.CenterStart else Alignment.Center)
            .padding(start = if (low && id is AppCardId) tool + 16.dp else 10.dp, end = if (low) tool * 2 + 16.dp else 10.dp)
            .background(colors.solid, DeckTheme.style.tile).padding(horizontal = 14.dp, vertical = 6.dp),
    ) { Words(name, size = 19, bold = true, maxLines = 1) }
    if (id is AppCardId) IconButton(
        DeckIcon.APPS, stringResource(R.string.edit_apps_of, name),
        Modifier.align(if (low) Alignment.CenterStart else Alignment.TopStart).size(tool, high), fill = colors.solid,
    ) { edit { it.copy(panel = Panel.AppForm(id.id)) } }
    IconButton(
        DeckIcon.CLOSE, stringResource(R.string.edit_remove, name),
        Modifier.align(if (low) Alignment.CenterEnd else Alignment.TopEnd).padding(end = if (low) tool + 6.dp else 0.dp).size(tool, high),
        fill = colors.solid,
    ) { edit { it.remove(id) } }
    val resize = stringResource(R.string.edit_resize, name)
    Box(
        Modifier.align(Alignment.BottomEnd).size(tool, high).background(colors.accent, DeckTheme.style.button)
            .semantics { contentDescription = resize },
        Alignment.Center,
    ) { Glyph(DeckIcon.RESIZE, size = 28, color = colors.onAccent) }
}

/** In the dock's place while a layout is being changed. [say] tells what the save left out. */
@Composable
internal fun EditBar(state: DeckState, editor: Editor, send: (DeckEvent) -> Unit, say: (String) -> Unit) =
    DeckBar(Modifier.fillMaxSize().padding(start = 14.dp, top = 12.dp, end = 14.dp, bottom = 14.dp)) {
        val edit: ((Editor) -> Editor) -> Unit = { send(DeckEvent.Edit(it)) }
        val left = editor.leftOut(state.config).map { it.title(state.config) }
        val without = if (left.isEmpty()) null else stringResource(R.string.edit_left_out, left.joinToString())
        val free = editor.panel == null && state.leaving == null
        val parts = listOf<@Composable () -> Unit>(
            {
                BigButton(stringResource(R.string.edit_card), Modifier.fillMaxHeight(), icon = DeckIcon.PLUS, enabled = free) {
                    edit { it.copy(panel = Panel.Add, hint = null) }
                }
            },
            {
                IconButton(
                    DeckIcon.UNDO, stringResource(R.string.edit_undo), Modifier.width(64.dp).fillMaxHeight(),
                    enabled = free && editor.past.isNotEmpty(),
                ) { edit(Editor::undo) }
            },
            {
                IconButton(
                    DeckIcon.TURN, stringResource(if (editor.grid == Grid.PORTRAIT) R.string.edit_landscape else R.string.edit_portrait),
                    Modifier.width(64.dp).fillMaxHeight(), main = editor.grid != state.grid, enabled = free,
                ) { edit { it.turn(state.config, it.grid.other) } }
            },
            {
                val (text, wrong) = hint(state, editor)
                FittedWords(
                    text, Modifier.weight(1f).fillMaxHeight().padding(horizontal = 6.dp), 17, maxLines = 3, bold = true,
                    color = if (wrong) DeckTheme.colors.warning else DeckTheme.colors.muted,
                )
            },
            {
                BigButton(stringResource(R.string.cancel), Modifier.fillMaxHeight()) {
                    if (editor.isChanged) send(DeckEvent.Back.takeIf { state.leaving == null } ?: DeckEvent.StayInEditor)
                    else send(DeckEvent.EndEdit(save = false))
                }
            },
            {
                BigButton(stringResource(R.string.save), Modifier.fillMaxHeight(), main = true) {
                    send(DeckEvent.EndEdit(save = true))
                    without?.let(say)
                }
            },
        )
        Row(Modifier.fillMaxSize().padding(vertical = 11.dp), spacedBy(8.dp), Alignment.CenterVertically) {
            (if (state.config.driverSide == DriverSide.LEFT) parts else parts.asReversed()).forEach { it() }
        }
    }

/** What to say, and whether it is about something that was not done. */
@Composable
private fun hint(state: DeckState, editor: Editor): Pair<String, Boolean> {
    when (editor.draft.drop) {
        Drop.SWAP -> return stringResource(R.string.edit_will_swap) to false
        Drop.BLOCKED -> return stringResource(R.string.edit_blocked) to true
        else -> Unit
    }
    return when (val hint = editor.hint) {
        null -> stringResource(R.string.edit_how) to false
        is Hint.Added -> stringResource(R.string.edit_added, hint.card.title(state.config)) to false
        is Hint.LeftOut -> stringResource(R.string.edit_left_out, hint.cards.map { it.title(state.config) }.joinToString()) to true
        is Hint.Refused -> stringResource(
            when (hint.why) {
                Refusal.SWAP_DOES_NOT_FIT -> R.string.edit_no_swap
                Refusal.NO_FREE_SPACE -> R.string.edit_no_space
                Refusal.EMPTY_LAYOUT -> R.string.edit_no_cards
                Refusal.NO_APPS -> R.string.form_no_apps
            },
        ) to true
    }
}
