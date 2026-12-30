package com.carlosrpg.cardeck.theme

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class DrawingTest {
    @Test
    fun `a touch picks the bar under it, and a screen reader any level`() {
        assertThat(listOf(0f, .099f, .101f, .55f, .999f, 1f).map { levelAt(it, 10) }).isEqualTo(listOf(1, 1, 2, 6, 10, 10))
        for (count in listOf(2, 7, 10)) for (level in 1..count) {
            assertThat(levelAt(touchFor(level.toFloat() / count, count - 1), count)).isEqualTo(level)
        }
        assertThat(touchFor(0f, 9)).isEqualTo(0f)
        assertThat(touchFor(.3f, 0)).isEqualTo(.3f)
    }

    @Test
    fun `a drag of exactly the slop counts, and a vertical one does not`() {
        val slop = 8f
        assertThat(isSideways(Offset(slop, 0f))).isTrue()
        assertThat(isSideways(Offset(-slop, 0f))).isTrue()
        assertThat(isSideways(Offset(0f, slop))).isFalse()
        assertThat(isSideways(Offset(-5f, -7f))).isFalse()
    }

    @Test
    fun `a share that is not a number is no value`() {
        assertThat(listOf(null, Float.NaN, -1f, .4f, 2f).map { it.share() }).isEqualTo(listOf(null, null, 0f, .4f, 1f))
    }

    @Test
    fun `every icon is a valid path`() {
        DeckIcon.entries.forEach { assertWithMessage(it.name).that(it.vector.root.size).isEqualTo(1) }
    }

    @Test
    fun `every dot glyph has seven rows of one width`() {
        DotGlyphs.forEach { (char, rows) ->
            assertWithMessage("$char").that(rows).hasSize(7)
            assertWithMessage("$char").that(rows.map { it.length }.distinct()).hasSize(1)
        }
    }

    @Test
    fun `softening spreads a point and keeps a plain colour`() {
        val plain = IntArray(400) { 0xFF336699.toInt() }
        assertThat(soften(plain, 20, 20)).isEqualTo(plain)
        val point = IntArray(400) { 0xFF000000.toInt() }.also { it[10 * 20 + 10] = 0xFFFFFFFF.toInt() }
        val soft = soften(point, 20, 20)
        assertThat(soft[10 * 20 + 10] and 255).isLessThan(40)
        assertThat(soft[10 * 20 + 13] and 255).isGreaterThan(0)
        assertThat(soft[10 * 20 + 13]).isEqualTo(soft[13 * 20 + 10])
    }
}
