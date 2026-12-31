package com.carlosrpg.cardeck.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Arrangement.spacedBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.shape.ZeroCornerSize
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.model.BuiltinCard
import com.carlosrpg.cardeck.model.DriverSide
import kotlin.math.abs
import kotlin.math.roundToInt

// Three states besides the plain one. Pressed: smaller and tinted. Disabled ([enabled] false): faded, takes no touch. Unavailable (a
// null value, or NaN for a share: the car does not say): full contrast, a dash for the value, takes no touch.

private const val FADED = .4f

/** What is written where the car gave no value: never a 0. */
internal const val NONE = "–"

/** What every touchable thing does: its [shape] and [fill], the pressed look, and what a screen reader needs. */
@Composable
fun Modifier.press(
    shape: Shape, fill: Color, enabled: Boolean = true, role: Role = Role.Button, selected: Boolean? = null, onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale = animateFloatAsState(if (pressed) .96f else 1f)
    val tint = LocalContentColor.current.copy(alpha = if (pressed) .14f else 0f)
    return graphicsLayer {
        scaleX = scale.value
        scaleY = scale.value
    }.clip(shape).background(fill).background(tint).semantics {
        if (selected == null) return@semantics
        if (role == Role.Switch || role == Role.Checkbox) toggleableState = ToggleableState(selected) else this.selected = selected
    }.clickable(source, null, enabled, role = role, onClick = onClick)
}

private fun Modifier.faded(enabled: Boolean) = if (enabled) this else graphicsLayer { alpha = FADED }

@Composable
private fun Ink(color: Color, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalContentColor provides color, content = content)

// Surfaces

/**
 * A card of the deck. [type] gives it its own colours where the skin has them; [trailing] is at the other end of the header. A card one
 * cell high needs less [padding] to keep its buttons at [Space.touch].
 */
@Composable
fun DeckCard(
    modifier: Modifier = Modifier, type: BuiltinCard? = null, title: String? = null, trailing: String? = null,
    padding: PaddingValues = PaddingValues(Space.card), content: @Composable ColumnScope.() -> Unit,
) {
    val style = DeckTheme.style
    WithColors(DeckTheme.palette.card(type)) {
        val colors = DeckTheme.colors
        Column(
            modifier.clip(style.card).background(colors.card).border(1.dp, colors.line, style.card).padding(padding),
            verticalArrangement = spacedBy(8.dp),
        ) {
            if (title != null) {
                Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                    FittedWords(title, Modifier.weight(1f, fill = false).semantics { heading() }, color = colors.muted)
                    trailing?.let {
                        FittedWords(it, Modifier.weight(1.6f, fill = false).padding(start = 8.dp), color = colors.muted, align = TextAlign.End)
                    }
                }
            }
            content()
        }
    }
}

/** The dock's surface. The caller gives its height. */
@Composable
fun DeckBar(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) {
    val shape = DeckTheme.style.dock
    WithColors(DeckTheme.palette.dock) {
        val colors = DeckTheme.colors
        Row(
            modifier.fillMaxWidth().clip(shape).background(colors.dock).border(1.dp, colors.line, shape).padding(horizontal = 10.dp),
            Arrangement.SpaceBetween, Alignment.CenterVertically, content,
        )
    }
}

/**
 * The frame of a page or a sheet. [onClose]: its way out, always at the driver's end of the title; null only where the content has one.
 * [back]: where that leads, when it is to another page and not out. [action] is at the other end.
 */
@Composable
fun SheetFrame(
    title: String, modifier: Modifier = Modifier, onClose: (() -> Unit)? = null, back: String? = null, action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) = SolidFrame(modifier.semantics { paneTitle = title }) {
    Row(Modifier.heightIn(min = Space.touch), spacedBy(Space.gap), Alignment.CenterVertically) {
        val out = @Composable {
            onClose?.let {
                IconButton(if (back == null) DeckIcon.CLOSE else DeckIcon.BACK, back ?: stringResource(R.string.close), onClick = it)
            }
        }
        val left = LocalDriver.current == DriverSide.LEFT
        if (left) out()
        Heading(title, Modifier.weight(1f).semantics { heading() }, maxLines = 1)
        action()
        if (!left) out()
    }
    content()
}

@Composable
private fun SolidFrame(modifier: Modifier, padding: Int = 22, content: @Composable ColumnScope.() -> Unit) {
    val shape = DeckTheme.style.card
    WithColors(DeckTheme.palette.base) {
        val colors = DeckTheme.colors
        Column(
            modifier.clip(shape).background(colors.solid).border(1.dp, colors.line, shape).padding(padding.dp),
            verticalArrangement = spacedBy(18.dp), content = content,
        )
    }
}

/** A warning or a question over everything around it, which it darkens and closes to touch. [actions] are large buttons side by side. */
@Composable
fun DialogFrame(
    title: String, text: String, modifier: Modifier = Modifier, icon: DeckIcon = DeckIcon.WARNING, actions: @Composable RowScope.() -> Unit,
    extra: @Composable () -> Unit = {},
) = Box(
    modifier.fillMaxSize().background(Color(0xAA000000)).pointerInput(Unit) { awaitEachGesture { awaitFirstDown().consume() } }
        .padding(24.dp),
    Alignment.Center,
) {
    SolidFrame(Modifier.widthIn(max = 640.dp).semantics { paneTitle = title }, padding = 34) {
        Glyph(icon, size = 60, color = DeckTheme.colors.accent2Text)
        Heading(title, Modifier.semantics { heading() })
        Words(text, size = 20)
        extra()
        Row(Modifier.height(72.dp), spacedBy(Space.gap), content = actions)
    }
}

// Buttons

/** The button. [main]: the one to press, or the choice that is on. */
@Composable
fun BigButton(
    text: String, modifier: Modifier = Modifier, main: Boolean = false, size: Int = TextSize.BODY, icon: DeckIcon? = null,
    enabled: Boolean = true, onClick: () -> Unit,
) = Ink(if (main) DeckTheme.colors.onAccent else DeckTheme.colors.text) {
    Row(
        modifier.faded(enabled).sizeIn(minWidth = Space.touch, minHeight = Space.touch)
            .press(DeckTheme.style.button, if (main) DeckTheme.colors.accent else DeckTheme.colors.button, enabled, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 8.dp),
        spacedBy(8.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
    ) {
        icon?.let { Glyph(it) }
        Words(text, size = size, bold = true, align = TextAlign.Center)
    }
}

/** A button with only an icon; [label] says what it does. [shape] and [size]: the play button is `style.play` and 34. */
@Composable
fun IconButton(
    icon: DeckIcon, label: String, modifier: Modifier = Modifier, main: Boolean = false, enabled: Boolean = true, size: Int = 26,
    shape: Shape = DeckTheme.style.button,
    fill: Color = if (main) DeckTheme.colors.accent else DeckTheme.colors.button, onClick: () -> Unit,
) = Ink(if (main) DeckTheme.colors.onAccent else DeckTheme.colors.text) {
    Box(
        modifier.faded(enabled).sizeIn(minWidth = Space.touch, minHeight = Space.touch)
            .press(shape, fill, enabled, onClick = onClick),
        Alignment.Center,
    ) { Glyph(icon, label = label, size = size) }
}

/**
 * A button of the rail. The [fixed] ones look different. [on]: its page is open. Its [text] is never cut.
 * [onCard]: a button of a card, for a choice or something that is [on] or off. [alike]: the texts of its row, for letters of one size.
 * [picture], an app's own icon, takes the place of [icon]. [size]: of the letters, where they fit.
 */
@Composable
fun RailButton(
    icon: DeckIcon, text: String, modifier: Modifier = Modifier, on: Boolean = false, fixed: Boolean = false, enabled: Boolean = true,
    picture: ImageBitmap? = null, onCard: Boolean = false, alike: List<String> = emptyList(), size: Int = TextSize.SMALL,
    onClick: () -> Unit,
) {
    val colors = DeckTheme.colors
    val (fill, ink) = when {
        on -> colors.accent to colors.onAccent
        else -> (if (fixed) colors.solid else if (onCard) colors.button else colors.card) to colors.text
    }
    Ink(ink) {
        BoxWithConstraints(
            modifier.faded(enabled).sizeIn(minWidth = Space.touch, minHeight = Space.touch)
                .press(DeckTheme.style.button, fill, enabled, selected = on, onClick = onClick)
                .border(1.dp, if (onCard) Color.Transparent else colors.line, DeckTheme.style.button).padding(horizontal = 2.dp),
            Alignment.Center,
        ) {
            // Two lines of text take 38 of a low one.
            val low = maxHeight < 76.dp
            val side = when {
                low -> 25
                onCard -> 30
                // The rail's eight: 121 high on a portrait screen, 84 on a landscape one.
                maxHeight < 100.dp -> 28
                else -> 44
            }
            val gap = if (side <= 28) 2.dp else 6.dp
            // Not from edge to edge.
            val width = with(LocalDensity.current) { (maxWidth - if (onCard) 8.dp else 16.dp).roundToPx() }
            val height = with(LocalDensity.current) { (maxHeight - side.dp - gap).roundToPx() }
            Column(verticalArrangement = spacedBy(gap), horizontalAlignment = Alignment.CenterHorizontally) {
                if (picture == null) Glyph(icon, size = side) else Image(picture, null, Modifier.size(side.dp))
                FittedWords(text, width, height, size, alike = alike)
            }
        }
    }
}

/** A picture over a name: an app, a layout, a skin, an action. [selected] draws a border; null: a plain button, not a choice. */
@Composable
fun Tile(
    text: String, modifier: Modifier = Modifier, selected: Boolean? = null, enabled: Boolean = true, onClick: () -> Unit,
    picture: @Composable () -> Unit,
) {
    val colors = DeckTheme.colors
    val shape = DeckTheme.style.tile
    Column(
        modifier.faded(enabled).sizeIn(minWidth = Space.touch, minHeight = Space.touch)
            .press(shape, colors.button, enabled, if (selected == null) Role.Button else Role.RadioButton, selected, onClick)
            .then(if (selected == true) Modifier.border(3.dp, colors.accent, shape) else Modifier)
            .padding(horizontal = 8.dp, vertical = 12.dp),
        spacedBy(10.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
    ) {
        picture()
        Words(text, size = TextSize.LABEL, bold = true, align = TextAlign.Center, maxLines = 2)
    }
}

/** One of a few. [selected] is an index; none is on when it is out of range. [alike]: as in [FittedWords], with other rows under it. */
@Composable
fun Segments(
    options: List<String>, selected: Int, modifier: Modifier = Modifier, enabled: Boolean = true, alike: List<String> = options,
    mark: @Composable BoxScope.(Int) -> Unit = {}, onSelect: (Int) -> Unit,
) {
    val colors = DeckTheme.colors
    Row(modifier.faded(enabled).selectableGroup(), spacedBy(6.dp)) {
        options.forEachIndexed { i, option ->
            val on = i == selected
            val fill = if (on) colors.accent else colors.button
            Ink(if (on) colors.onAccent else colors.text) {
                Box(
                    Modifier.weight(1f).heightIn(min = Space.touch)
                        .press(DeckTheme.style.button, fill, enabled, Role.RadioButton, on) { onSelect(i) }
                        .padding(horizontal = 6.dp),
                    Alignment.Center,
                ) {
                    FittedWords(option, Modifier, bold = true, align = TextAlign.Center, alike = alike)
                    mark(i)
                }
            }
        }
    }
}

// Values

/**
 * Less, the value, more: the same for temperature, fan and volume. [value] null: unavailable; empty: only the [icon], and narrower.
 * [label] names what it changes. [canLess] and [canMore] are false at the ends of the range. [onValue]: a tap on the value, also on one
 * that is unavailable; [action] says what it does.
 */
@Composable
fun Stepper(
    value: String?, label: String, modifier: Modifier = Modifier, icon: DeckIcon? = null, enabled: Boolean = true, canLess: Boolean = true,
    canMore: Boolean = true, action: String? = null, onValue: (() -> Unit)? = null, onLess: () -> Unit, onMore: () -> Unit,
) {
    val narrow = value?.isEmpty() == true
    val works = enabled && value != null
    val unavailable = stringResource(R.string.unavailable)
    Row(
        modifier.size(if (narrow) 172.dp else 192.dp, 72.dp).background(DeckTheme.colors.button, DeckTheme.style.button),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // An icon alone gets as much as the buttons, to be touched.
        val end = Modifier.weight(if (narrow) 1f else 58f).fillMaxHeight()
        val tap = if (onValue == null) Modifier else {
            Modifier.semantics { onClick(action, null) }.press(DeckTheme.style.button, Color.Transparent, onClick = onValue)
        }
        IconButton(
            DeckIcon.MINUS, stringResource(R.string.less, label), end, enabled = works && canLess, fill = Color.Transparent,
            onClick = onLess,
        )
        Row(
            Modifier.weight(if (narrow) 1f else 76f).fillMaxHeight().faded(enabled).then(tap).clearAndSetSemantics {
                contentDescription = label
                stateDescription = value ?: unavailable
            },
            spacedBy(6.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
        ) {
            icon?.let { Glyph(it, size = if (narrow) 26 else 20) }
            if (!narrow) Numeral(value ?: NONE, 36)
        }
        IconButton(
            DeckIcon.PLUS, stringResource(R.string.more, label), end, enabled = works && canMore, fill = Color.Transparent,
            onClick = onMore,
        )
    }
}

/**
 * The switch of the dock: arrows, each off when nothing comes on its side, the name, and a dot for each of [count]. [onName]: a tap on
 * the name.
 */
@Composable
fun Pager(name: String, count: Int, selected: Int, modifier: Modifier = Modifier, onName: () -> Unit, onTurn: (Int) -> Unit) {
    val colors = DeckTheme.colors
    Row(modifier.size(244.dp, 72.dp).background(colors.button, DeckTheme.style.button), verticalAlignment = Alignment.CenterVertically) {
        val end = Modifier.width(58.dp).fillMaxHeight()
        IconButton(DeckIcon.CHEVRON_LEFT, stringResource(R.string.dock_previous), end, enabled = selected > 0, fill = Color.Transparent) {
            onTurn(-1)
        }
        Column(
            Modifier.weight(1f).fillMaxHeight().press(DeckTheme.style.button, Color.Transparent, onClick = onName),
            spacedBy(8.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
        ) {
            Words(name, size = 17, bold = true, maxLines = 1)
            val dot = if (count > 5) 6.dp else 9.dp
            Row(horizontalArrangement = spacedBy(if (count > 5) 4.dp else 7.dp)) {
                repeat(count) { i ->
                    val on = i == selected
                    Spacer(Modifier.size(if (on) dot * 2.5f else dot, dot).background(if (on) colors.accent else colors.track, CircleShape))
                }
            }
        }
        val more = selected < count - 1
        IconButton(DeckIcon.CHEVRON_RIGHT, stringResource(R.string.dock_next), end, enabled = more, fill = Color.Transparent) {
            onTurn(1)
        }
    }
}

/** How far something is, 0..1. Not touchable. */
@Composable
fun ProgressLine(value: Float?, modifier: Modifier = Modifier) {
    val colors = DeckTheme.colors
    val share = value.share()
    Spacer(
        modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(colors.track)
            .semantics { share?.let { progressBarRangeInfo = ProgressBarRangeInfo(it, 0f..1f) } }
            .drawBehind { share?.let { drawRect(colors.accent, size = Size(size.width * it, size.height)) } },
    )
}

/**
 * A value set by a tap or a drag, 0..1. [onRelease] is called once, when the finger leaves: a write to the car must not follow every
 * move of it; [onMove] is only for what is shown beside it, and gets null when the finger has left. A vertical swipe that starts here
 * changes nothing. After the release it shows [value] again: a caller that polls the car must pass the asked value until the car
 * answers, or the knob jumps back.
 */
@Composable
fun DeckSlider(
    value: Float?, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onMove: (Float?) -> Unit = {},
    onRelease: (Float) -> Unit,
) {
    val colors = DeckTheme.colors
    var held by remember { mutableStateOf<Float?>(null) }
    val shown = held ?: value.share()
    Spacer(
        modifier.faded(enabled).fillMaxWidth().height(Space.touch)
            .slide(shown, label, enabled && value.share() != null, 0, onMove = { held = it; onMove(it) }, onRelease)
            .drawBehind {
                val line = 10.dp.toPx()
                val knob = 16.dp.toPx()
                val top = (size.height - line) / 2
                val radius = CornerRadius(line / 2)
                drawRoundRect(colors.track, Offset(0f, top), Size(size.width, line), radius)
                if (shown == null) return@drawBehind
                val x = knob + (size.width - 2 * knob) * shown
                drawRoundRect(colors.accent, Offset(0f, top), Size(x, line), radius)
                drawCircle(colors.accent, knob, Offset(x, size.height / 2))
            },
    )
}

/**
 * The fan's rising bars: [level] of [count], picked by a tap or a slide over them. The whole row is one target. As with [DeckSlider],
 * the caller shows the asked level until the car answers.
 */
@Composable
fun LevelBars(level: Int?, count: Int, label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onRelease: (Int) -> Unit) {
    val colors = DeckTheme.colors
    val flag = DeckTheme.style.flag
    var held by remember { mutableStateOf<Int?>(null) }
    val shown = held ?: level
    Row(
        modifier.faded(enabled).fillMaxWidth().height(Space.touch).slide(
            shown?.let { it.toFloat() / count }, label, enabled && level != null, count - 1,
            onMove = { x -> held = x?.let { levelAt(it, count) } }, onRelease = { onRelease(levelAt(it, count)) },
        ),
        spacedBy(5.dp), Alignment.Bottom,
    ) {
        repeat(count) { i ->
            val fill = if (shown != null && i < shown) colors.accent else colors.track
            Spacer(Modifier.weight(1f).fillMaxHeight(.2f + .8f * (i + 1) / count).background(fill, flag))
        }
    }
}

/** The bar under a touch at [x], a share of the width. */
internal fun levelAt(x: Float, count: Int) = (x * count + .5f).roundToInt().coerceIn(1, count)

/** Where to touch for the [value] a screen reader asks for: with [steps], the middle of its bar. */
internal fun touchFor(value: Float, steps: Int) = (if (steps > 0) value - .5f / (steps + 1) else value).coerceIn(0f, 1f)

/** By the whole movement: what is over the slop is zero when the finger lands exactly on it. */
internal fun isSideways(moved: Offset) = abs(moved.x) >= abs(moved.y)

/** A horizontal touch as a share of the width: [onMove] while it lasts, null when it ends; [onRelease] once, unless it went up or down. */
@Composable
private fun Modifier.slide(
    value: Float?, label: String, works: Boolean, steps: Int, onMove: (Float?) -> Unit, onRelease: (Float) -> Unit,
): Modifier {
    val move by rememberUpdatedState(onMove)
    val release by rememberUpdatedState(onRelease)
    val unavailable = stringResource(R.string.unavailable)
    return semantics {
        contentDescription = label
        if (value == null) stateDescription = unavailable else progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f, steps)
        if (!works) return@semantics disabled()
        setProgress {
            release(touchFor(it, steps))
            true
        }
    }.then(if (!works) Modifier else Modifier.pointerInput(Unit) {
        awaitEachGesture {
            fun share(x: Float) = (x / size.width).coerceIn(0f, 1f)
            val down = awaitFirstDown()
            var last = share(down.position.x)
            move(last)
            var done = false
            var vertical = false
            try {
                val drag = awaitTouchSlopOrCancellation(down.id) { change, _ ->
                    if (!vertical && isSideways(change.position - down.position)) {
                        change.consume()
                    } else {
                        vertical = true
                        move(null)
                    }
                }
                if (drag == null) {
                    // Lifted without moving: a tap. Otherwise the list around has taken it, or would have.
                    done = !vertical && currentEvent.changes.none { it.isConsumed || it.pressed }
                } else {
                    last = share(drag.position.x)
                    move(last)
                    done = horizontalDrag(drag.id) {
                        it.consume()
                        last = share(it.position.x)
                        move(last)
                    }
                }
            } finally {
                move(null)
            }
            if (done) release(last)
        }
    })
}

/** On, off, or a dash when the car does not say. [text] in place of the usual words. [alike]: as in [FittedWords]. */
@Composable
fun Flag(
    on: Boolean?, modifier: Modifier = Modifier, text: String = stringResource(if (on == true) R.string.active else R.string.inactive),
    alike: List<String> = emptyList(),
) {
    val colors = DeckTheme.colors
    FittedWords(
        if (on == null) NONE else text,
        modifier.background(if (on == true) colors.accent else colors.track, DeckTheme.style.flag)
            .padding(horizontal = 12.dp, vertical = 6.dp).clearAndSetSemantics { },
        TextSize.LABEL, color = if (on == true) colors.onAccent else colors.text, alike = alike,
    )
}

/**
 * A line of a list: [leading], the name with [detail] under it, [trailing]. [filled]: with a button's surface, as outside a card.
 * [selected] draws a border.
 */
@Composable
fun ListRow(
    text: String, modifier: Modifier = Modifier, detail: String? = null, selected: Boolean? = null, filled: Boolean = true,
    enabled: Boolean = true, leading: @Composable () -> Unit = {}, trailing: @Composable () -> Unit = {}, onClick: () -> Unit,
) = RowLine(text, modifier, detail, selected, filled, enabled, enabled, Role.Button, leading, trailing, onClick)

@Composable
private fun RowLine(
    text: String, modifier: Modifier, detail: String?, selected: Boolean?, filled: Boolean, enabled: Boolean, works: Boolean, role: Role,
    leading: @Composable () -> Unit, trailing: @Composable () -> Unit, onClick: () -> Unit,
) {
    val colors = DeckTheme.colors
    val shape = DeckTheme.style.tile
    Row(
        modifier.faded(enabled).fillMaxWidth().heightIn(min = Space.touch)
            .press(shape, if (filled) colors.button else Color.Transparent, works, role, selected, onClick)
            .then(if (selected == true && role == Role.Button) Modifier.border(3.dp, colors.accent, shape) else Modifier)
            .padding(horizontal = if (filled) 18.dp else 4.dp, vertical = 6.dp),
        spacedBy(Space.gap), Alignment.CenterVertically,
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Words(text, bold = true, maxLines = 2)
            detail?.let { Words(it, size = TextSize.SMALL, color = colors.muted, maxLines = 1) }
        }
        trailing()
    }
}

/** A function of the car or a setting that is on or off. [on] null: unavailable. */
@Composable
fun ToggleRow(
    text: String, on: Boolean?, modifier: Modifier = Modifier, icon: DeckIcon? = null, filled: Boolean = false, enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    val unavailable = stringResource(R.string.unavailable)
    RowLine(
        text, modifier.semantics { if (on == null) stateDescription = unavailable }, null, on, filled, enabled,
        works = enabled && on != null, Role.Switch, { icon?.let { Glyph(it) } }, { Flag(on) },
    ) { onChange(on != true) }
}

/** A box to tick, for the dialogs. */
@Composable
fun CheckRow(text: String, checked: Boolean, modifier: Modifier = Modifier, onChange: (Boolean) -> Unit) {
    val colors = DeckTheme.colors
    val shape = RoundedCornerShape(9.dp)
    RowLine(text, modifier, null, checked, false, true, true, Role.Checkbox, {
        Box(
            Modifier.size(36.dp).background(if (checked) colors.accent else Color.Transparent, shape)
                .border(3.dp, if (checked) colors.accent else colors.muted, shape),
            Alignment.Center,
        ) { if (checked) Glyph(DeckIcon.CHECK, color = colors.onAccent) }
    }, {}) { onChange(!checked) }
}

/**
 * The top of an app's card, which is one button. [mirrored]: the app's name is at the other end, where the driver is. [onBack]: the app
 * has the whole centre, and a button at the driver's end leads back to the layout.
 */
@Composable
fun AppHeader(
    icon: @Composable () -> Unit, name: String, label: String, modifier: Modifier = Modifier, mirrored: Boolean = false,
    onBack: (() -> Unit)? = null, onClick: () -> Unit,
) {
    val colors = DeckTheme.colors
    val shape = DeckTheme.style.card.copy(bottomStart = ZeroCornerSize, bottomEnd = ZeroCornerSize)
    val back = @Composable {
        if (onBack != null) Ink(colors.onAccent) {
            Row(
                Modifier.fillMaxHeight().press(RectangleShape, colors.accent, onClick = onBack).padding(horizontal = 22.dp),
                spacedBy(8.dp), Alignment.CenterVertically,
            ) {
                Glyph(DeckIcon.BACK)
                Words(stringResource(R.string.back_to_layout), size = TextSize.LABEL, bold = true, maxLines = 1)
            }
        }
    }
    Row(modifier.clip(shape).background(colors.solid).border(1.dp, colors.line, shape)) {
        if (!mirrored) back()
        Ink(colors.text) {
            Row(
                Modifier.weight(1f).fillMaxHeight().semantics { contentDescription = label }
                    .press(RectangleShape, Color.Transparent, onClick = onClick).padding(horizontal = 18.dp),
                spacedBy(10.dp), Alignment.CenterVertically,
            ) {
                val arrow = @Composable { Glyph(DeckIcon.CHEVRON_DOWN, size = 22, color = colors.muted) }
                if (mirrored) arrow() else icon()
                Words(
                    name, Modifier.weight(1f).clearAndSetSemantics { }, TextSize.LABEL, bold = true, maxLines = 1,
                    align = if (mirrored) TextAlign.End else null,
                )
                if (mirrored) icon() else arrow()
            }
        }
        if (mirrored) back()
    }
}

/** One line of text to type in. [onEnter]: the keyboard gets a key for a search. */
@Composable
fun TextLine(
    text: String, label: String, modifier: Modifier = Modifier, icon: DeckIcon? = null, hint: String = label,
    keyboard: KeyboardType = KeyboardType.Text, onEnter: (() -> Unit)? = null, onChange: (String) -> Unit,
) {
    val colors = DeckTheme.colors
    val shape = DeckTheme.style.tile
    BasicTextField(
        text, onChange, modifier, singleLine = true, cursorBrush = SolidColor(colors.accent),
        textStyle = TextStyle(colors.text, 20.sp, FontWeight.Medium, fontFamily = DeckTheme.style.font),
        keyboardOptions = KeyboardOptions(
            keyboardType = keyboard, imeAction = if (onEnter == null) ImeAction.Default else ImeAction.Search,
        ),
        keyboardActions = KeyboardActions(onSearch = { onEnter?.invoke() }),
    ) { field ->
        Row(
            Modifier.fillMaxWidth().height(60.dp).background(colors.button, shape).border(1.dp, colors.line, shape)
                .padding(horizontal = 18.dp),
            spacedBy(Space.gap), Alignment.CenterVertically,
        ) {
            icon?.let { Glyph(it, color = colors.muted) }
            Box(Modifier.weight(1f)) {
                // Always there for a screen reader, which reads it with the typed text.
                Words(
                    hint,
                    Modifier.clearAndSetSemantics { contentDescription = label }.drawWithContent { if (text.isEmpty()) drawContent() }, 20,
                    color = colors.muted, maxLines = 1,
                )
                field()
            }
        }
    }
}
