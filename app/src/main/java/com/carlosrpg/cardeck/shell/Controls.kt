package com.carlosrpg.cardeck.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Wallpaper
import com.carlosrpg.cardeck.theme.isDark

/**
 * The user's theme and the prototype's units (the short side of the screen is 900) for a page. Panes get them from DeckService and
 * PaneHost.
 */
@Composable
internal fun PageLook(content: @Composable () -> Unit) {
    val deck = LocalContext.current.deck
    val config by produceState<DeckConfig?>(null) { value = deck.config.await() }
    val metrics = LocalContext.current.resources.displayMetrics
    CompositionLocalProvider(LocalDensity provides Density(minOf(metrics.widthPixels, metrics.heightPixels) / 900f, 1f)) {
        config?.let { DeckTheme(it.skin, it.mode.isDark(), content) }
    }
}

/** Where a pane is on the screen. */
internal data class PanePlace(val bounds: PxRect, val screen: PxRect)

internal val LocalPlace = staticCompositionLocalOf<PanePlace> { error("not in a pane") }

/** For a pane that must hide what is behind it, such as the car's bars: its part of the wallpaper, joining the backdrop's. */
@Composable
internal fun OnWallpaper(content: @Composable BoxScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
    val (bounds, screen) = LocalPlace.current
    Wallpaper(screen = IntSize(screen.width, screen.height), at = IntOffset(bounds.left - screen.left, bounds.top - screen.top))
    content()
}
