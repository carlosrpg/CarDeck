package com.carlosrpg.cardeck.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import com.carlosrpg.cardeck.model.PxRect
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** One card of the whole deck in a frame. */
private val turns = Mutex()

/**
 * Several [cards], by their pixels on the screen, in one window on the wallpaper. One that is new here waits for a frame of its own: all in
 * one would hold the main thread for so long that Android calls the app dead. The window takes the touches there meanwhile.
 */
@Composable
internal fun AreaCards(cards: Map<String, PxRect>, card: @Composable (String) -> Unit) = OnWallpaper {
    val window = LocalPlace.current.bounds
    val ready = remember { mutableStateListOf<String>() }
    LaunchedEffect(cards.keys) {
        ready.retainAll(cards.keys)
        for (id in cards.keys - ready.toSet()) turns.withLock {
            withFrameNanos { }
            ready += id
        }
    }
    cards.forEach { (id, at) ->
        // Cut at its edge, as in a window of its own.
        if (id in ready) key(id) { Box(Modifier.at(at, window).clipToBounds()) { card(id) } }
    }
}

/** To the pixel, also where the window is smaller than what is in it. */
private fun Modifier.at(bounds: PxRect, window: PxRect) = layout { inner, constraints ->
    val placed = inner.measure(Constraints.fixed(bounds.width, bounds.height))
    layout(constraints.maxWidth, constraints.maxHeight) { placed.place(bounds.left - window.left, bounds.top - window.top) }
}
