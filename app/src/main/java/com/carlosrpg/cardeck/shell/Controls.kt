package com.carlosrpg.cardeck.shell

import android.view.WindowManager
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.PxRect
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.LocalDriver
import com.carlosrpg.cardeck.theme.Wallpaper
import com.carlosrpg.cardeck.theme.isDark

/**
 * The user's theme and the prototype's units (the short side of the screen is 900) for a page. Panes get them from DeckService and
 * PaneHost.
 */
@Composable
internal fun PageLook(content: @Composable () -> Unit) {
    val deck = LocalContext.current.deck
    val state by deck.controller.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    // The whole screen, as for the panes: a page's own metrics leave out the car's bars. Measured again when the screen turns.
    val screen = remember(LocalConfiguration.current) { context.getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds }
    CompositionLocalProvider(LocalDensity provides Density(minOf(screen.width(), screen.height()) / 900f, 1f)) {
        state?.config?.let { DeckTheme(it.skin, it.mode.isDark(), content) }
    }
}

/** Where a pane is on the screen. */
internal data class PanePlace(val bounds: PxRect, val screen: PxRect)

internal val LocalPlace = staticCompositionLocalOf<PanePlace> { error("not in a pane") }

@Composable
internal fun Placed(place: PanePlace, driver: DriverSide, content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalPlace provides place, LocalDriver provides driver, content = content)

/** For the strip and the dock, which have the car's bars behind them: the pane's part of the wallpaper, joining the backdrop's. */
@Composable
internal fun OnWallpaper(content: @Composable BoxScope.() -> Unit) = Box(Modifier.fillMaxSize()) {
    val (bounds, screen) = LocalPlace.current
    Wallpaper(screen = IntSize(screen.width, screen.height), at = IntOffset(bounds.left - screen.left, bounds.top - screen.top))
    content()
}
