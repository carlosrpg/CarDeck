package com.carlosrpg.cardeck.window

import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class ServicesListTest {
    @Test
    fun `the others are kept, ours is taken out in either spelling`() {
        val list = "a.b/.C:own/.window.Eyes::own/own.window.Eyes:own.more/.X"
        assertThat(otherServices(list, "own", anyOn = true)).containsExactly("a.b/.C", "own.more/.X").inOrder()
    }

    @Test
    fun `a list that cannot be read is not written while some service is on`() {
        assertThat(otherServices(null, "own", anyOn = true)).isNull()
        assertThat(otherServices(null, "own", anyOn = false)).isEmpty()
        assertThat(otherServices("", "own", anyOn = false)).isEmpty()
    }
}
