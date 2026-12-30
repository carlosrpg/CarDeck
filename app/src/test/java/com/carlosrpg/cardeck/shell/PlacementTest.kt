package com.carlosrpg.cardeck.shell

import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.model.Grid
import com.carlosrpg.cardeck.model.Preset
import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import org.junit.jupiter.api.Test

class PlacementTest {
    @Test
    fun `every cell belongs to the grid it was asked for, so a turned screen needs a new scene`() {
        for (preset in Preset.entries) for (grid in Grid.entries) for (installed in listOf(true, false)) {
            val config = DeckConfig(active = listOf(preset.id), selected = 0)
            val (apps, rest) = config.placement(grid) { installed }
            val cells = apps.values + rest.values
            assertThat(cells).hasSize(preset.layout[grid].size)
            cells.forEach { assertWithMessage("$preset $grid $it").that(it.isInside(grid)).isTrue() }
            if (!installed) assertThat(apps).isEmpty()
        }
    }
}
