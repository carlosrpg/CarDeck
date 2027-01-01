package com.carlosrpg.cardeck.cluster

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.carlosrpg.cardeck.model.ClusterLayout
import com.carlosrpg.cardeck.model.ClusterWidget
import com.carlosrpg.cardeck.model.PlacedWidget
import com.google.common.truth.Truth.assertThat
import kotlin.math.abs
import org.junit.jupiter.api.Test

class ClusterLayoutTest {
    private val empty = ClusterLayout(emptyList())

    @Test
    fun `a widget keeps its size when it is moved, is there once, and stays on the cluster`() {
        val layout = empty.with(ClusterWidget.TRIP, .5f, .5f).with(ClusterWidget.FUEL, .25f, .25f).resized(ClusterWidget.TRIP, 1.5f)
        val moved = layout.with(ClusterWidget.TRIP, 1.4f, -1f)
        assertThat(moved.placed)
            .containsExactly(PlacedWidget(ClusterWidget.FUEL, .25f, .25f), PlacedWidget(ClusterWidget.TRIP, 1f, 0f, 1.5f)).inOrder()
        assertThat(moved.without(ClusterWidget.TRIP)[ClusterWidget.TRIP]).isNull()
    }

    @Test
    fun `sizes stay in their range, for one or for all`() {
        val layout = empty.with(ClusterWidget.TRIP, .5f, .5f)
        assertThat(layout.resized(ClusterWidget.TRIP, 9f, .701f, -.2f).placed)
            .containsExactly(PlacedWidget(ClusterWidget.TRIP, .701f, 0f, 2f))
        assertThat(layout.resized(null, .1f)).isEqualTo(layout.copy(scale = .5f))
    }

    @Test
    fun `a tap puts every widget where it covers no other`() {
        val layout = ClusterWidget.entries.fold(empty) { all, widget -> all.withAdded(widget) { .125f to .1f } }
        assertThat(layout.placed.map { it.widget }).containsExactlyElementsIn(ClusterWidget.entries)
        for ((i, a) in layout.placed.withIndex()) for (b in layout.placed.drop(i + 1)) {
            // 240 x 72 units, less what the grid may take.
            assertThat(abs(a.x - b.x) * 1920 > 230 || abs(a.y - b.y) * 720 > 60).isTrue()
        }
    }

    @Test
    fun `the first places are inside the oval and clear of the maps' own parts`() {
        fun inside(x: Float, y: Float) = (x - 960) / 768 * ((x - 960) / 768) + (y - 360) / 360 * ((y - 360) / 360) <= 1
        for ((x, y) in ClusterLayout.PLACES) {
            val spot = Rect(x * 1920 - 115, y * 720 - 36, x * 1920 + 115, y * 720 + 36)
            for (side in listOf(spot.topLeft, spot.topRight, spot.bottomLeft, spot.bottomRight)) assertThat(inside(side.x, side.y)).isTrue()
            // The turn card, and the car with its speed and the trip below it.
            assertThat(spot.overlaps(Rect(358f, 216f, 808f, 390f))).isFalse()
            assertThat(spot.overlaps(Rect(680f, 420f, 1240f, 720f))).isFalse()
        }
    }

    private val box = Rect(100f, 100f, 300f, 160f)

    @Test
    fun `a pulled corner leaves the one across where it is`() {
        val (times, centre) = box.pulled(Offset(1f, 1f), Offset(100f, 0f), .5f..2f)
        assertThat(times).isEqualTo(1.5f)
        assertThat(centre - Offset(box.width, box.height) * (times / 2)).isEqualTo(box.topLeft)
        val (least, middle) = box.pulled(Offset(-1f, -1f), Offset(500f, 500f), .5f..2f)
        assertThat(least).isEqualTo(.5f)
        assertThat(middle + Offset(box.width, box.height) * (least / 2)).isEqualTo(box.bottomRight)
    }

    @Test
    fun `a corner is taken near it, and the middle moves the widget`() {
        assertThat(box.cornerAt(Offset(310f, 95f), 28f)).isEqualTo(Offset(1f, -1f))
        assertThat(box.cornerAt(box.center, 500f)).isNull()
        assertThat(box.cornerAt(Offset(200f, 100f), 28f)).isNull()
    }
}
