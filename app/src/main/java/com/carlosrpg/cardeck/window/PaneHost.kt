package com.carlosrpg.cardeck.window

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.AbsoluteAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.carlosrpg.cardeck.model.PxRect

/**
 * How long a Back for the app has to wait for the focus: the system tells nobody when the app has it again, only a moment after our
 * window has gone. [held]: one of ours has it still. [lost]: when the last one that had it went.
 */
fun focusReturnsIn(held: Boolean, lost: Long, now: Long) = if (held) FOCUS_MS else (lost + FOCUS_MS - now).coerceIn(0, FOCUS_MS)

private const val FOCUS_MS = 150L

/**
 * Our windows over the screen. Each one takes every touch in its bounds, drawn or not, unless it says otherwise. Main thread only. If
 * the system refuses one, all are removed and [onFailure] is called: a deck with a hole would let a tap reach what is behind it.
 * [onBack]: Android's own Back, which only a pane that has the focus gets; without one it goes to the app in front.
 */
class PaneHost<T>(private val owner: T, private val onBack: () -> Unit, private val onFailure: (Throwable) -> Unit)
    where T : Context, T : LifecycleOwner, T : SavedStateRegistryOwner {

    /** [context] made the window and has to remove it: the accessibility service for [bar] ones. */
    private class Pane(
        val view: PaneView, val context: Context, val bar: Boolean, var bounds: PxRect, var focusable: Boolean = false,
        var off: Boolean = false, val touchable: Boolean = true, var reach: PxRect? = null,
    )

    private class PaneView(context: Context, private val onBack: () -> Unit) : AbstractComposeView(context) {
        var content by mutableStateOf<@Composable () -> Unit>({})

        @Composable
        override fun Content() = content()

        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (super.dispatchKeyEvent(event)) return true
            if (event.keyCode != KeyEvent.KEYCODE_BACK) return false
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBack()
            return true
        }
    }

    private val panes = LinkedHashMap<String, Pane>()

    private var lostFocus = -FOCUS_MS

    /** As in [focusReturnsIn]. */
    fun focusReturnsIn() = focusReturnsIn(panes.values.any { it.focusable }, lostFocus, SystemClock.elapsedRealtime())

    /** Stopped while [hidden], so that what the panes collect with the lifecycle, the car's values above all, is not read then. */
    private val onScreen = object : LifecycleOwner {
        override val lifecycle = LifecycleRegistry(this).apply { currentState = Lifecycle.State.CREATED }
    }

    /** Off the screen at once, kept for later: no touch, no drawing. */
    var hidden = true
        set(value) {
            field = value
            panes.values.forEach(::setVisibility)
            onScreen.lifecycle.currentState = if (value) Lifecycle.State.CREATED else Lifecycle.State.RESUMED
        }

    /**
     * Adds the pane [id], or moves and redraws it. Its content is measured in the prototype's units (1.dp is one pixel of the 900 wide
     * drawing). [bar]: above the car's own bars, through the accessibility service. A later pane is above an earlier one.
     * [off]: not drawn and not touched, but it keeps its place in that order. [touchable] false: only a picture, touches go through it.
     * [reach]: from the same corner, the larger area where it takes the touches for now; what it draws stays in [bounds].
     */
    fun show(
        id: String, bounds: PxRect, unit: Float, bar: Boolean = false, focusable: Boolean = false, off: Boolean = false,
        touchable: Boolean = true, reach: PxRect? = null, content: @Composable () -> Unit,
    ) {
        if (bounds.width <= 0 || bounds.height <= 0) return remove(id)
        val drawn: @Composable () -> Unit = {
            CompositionLocalProvider(LocalDensity provides Density(unit, 1f), LocalLifecycleOwner provides onScreen) {
                // As large as [bounds] also while the window is larger ([reach]): the root layout would fill it without wrapContentSize.
                val size = Modifier.wrapContentSize(AbsoluteAlignment.TopLeft).size((bounds.width / unit).dp, (bounds.height / unit).dp)
                Box(size, propagateMinConstraints = true) { content() }
            }
        }
        guarded {
            val old = panes[id]
            if (old != null && old.bar == bar) {
                old.view.content = drawn
                old.off = off
                setVisibility(old)
                if (old.bounds != bounds || old.focusable != focusable || old.reach != reach) {
                    val had = old.focusable
                    old.bounds = bounds
                    old.focusable = focusable
                    old.reach = reach
                    old.update()
                    if (had && !focusable) lostFocus = SystemClock.elapsedRealtime()
                }
                return
            }
            remove(id)
            val context: Context = if (bar) checkNotNull(DeckAccessibilityService.running.value) { "no accessibility service" } else owner
            val view = PaneView(context, onBack).apply {
                setViewTreeLifecycleOwner(owner)
                setViewTreeSavedStateRegistryOwner(owner)
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                this.content = drawn
            }
            add(id, Pane(view, context, bar, bounds, focusable, off, touchable, reach))
        }
    }

    private fun add(id: String, pane: Pane) {
        setVisibility(pane)
        pane.context.windows().addView(pane.view, params(pane, id))
        panes[id] = pane
    }

    /** Above all that it touches, where only a window added after them can be. Its content starts again if it has to move there. */
    fun showOnTop(id: String, bounds: PxRect, unit: Float, focusable: Boolean, content: @Composable () -> Unit) {
        val later = panes.entries.dropWhile { it.key != id }.drop(1)
        if (later.any { !it.value.bar && it.value.bounds.overlaps(bounds) }) remove(id)
        show(id, bounds, unit, focusable = focusable, content = content)
    }

    /** Before [over] are shown at these bounds: takes them away, to come back on top, when one of the panes [under] would hide a part. */
    fun raise(over: Map<String, PxRect>, under: Set<String>) {
        if (hides(panes.filterValues { !it.bar }.map { (id, pane) -> id to pane.bounds }, under, over)) over.keys.forEach(::remove)
    }

    fun remove(id: String) {
        val pane = panes.remove(id) ?: return
        // The system has already taken the windows of an accessibility service that stopped.
        runCatching { pane.context.windows().removeViewImmediate(pane.view) }.onFailure { Log.w(TAG, "remove $id", it) }
        if (pane.focusable) lostFocus = SystemClock.elapsedRealtime()
    }

    /** Removes every pane not in [ids]. */
    fun retain(ids: Set<String>) = (panes.keys - ids).forEach(::remove)

    fun removeAll() = retain(emptySet())

    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (e: RuntimeException) {
            Log.e(TAG, "pane refused", e)
            removeAll()
            onFailure(e)
        }
    }

    private fun setVisibility(pane: Pane) {
        pane.view.visibility = if (hidden || pane.off) View.GONE else View.VISIBLE
    }

    private fun Pane.update() = context.windows().updateViewLayout(view, params(this, null))

    private fun Context.windows() = getSystemService(WindowManager::class.java)

    @SuppressLint("RtlHardcoded")
    private fun params(pane: Pane, title: String?): LayoutParams {
        val old = pane.view.layoutParams as? LayoutParams
        val at = pane.reach ?: pane.bounds
        return LayoutParams(
            at.width, at.height, at.left, at.top,
            if (pane.bar) LayoutParams.TYPE_ACCESSIBILITY_OVERLAY else LayoutParams.TYPE_APPLICATION_OVERLAY,
            LayoutParams.FLAG_NOT_TOUCH_MODAL or LayoutParams.FLAG_LAYOUT_IN_SCREEN or LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                (if (pane.focusable) 0 else LayoutParams.FLAG_NOT_FOCUSABLE) or if (pane.touchable) 0 else LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.LEFT
            // The bounds are of the whole screen, bars included.
            setFitInsetsTypes(0)
            layoutInDisplayCutoutMode = LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            this.title = title?.let { "CarDeck $it" } ?: old?.title
        }
    }

    private companion object {
        const val TAG = "DeckPanes"
    }
}
