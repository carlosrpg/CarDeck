package com.carlosrpg.cardeck.shell

import com.carlosrpg.cardeck.model.ConfigStore
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class DeckControllerTest {
    @Test
    fun `a change made as soon as the configuration is read is saved`(@TempDir folder: File) = runBlocking {
        val store = ConfigStore(File(folder, "deck.json"))
        // Unconfined: the change is made inside the assignment, before the saving begins.
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = DeckController(store, scope)
        scope.launch {
            controller.ready()
            controller.send(DeckEvent.Configure { it.copy(showRail = false) })
        }
        controller.start { emptySet() }
        withTimeout(5_000) { while (store.load().showRail) delay(20) }
        scope.cancel()
        assertThat(store.load().showRail).isFalse()
    }
}
