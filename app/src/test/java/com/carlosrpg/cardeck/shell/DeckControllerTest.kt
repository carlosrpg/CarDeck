package com.carlosrpg.cardeck.shell

import com.carlosrpg.cardeck.model.ConfigStore
import com.carlosrpg.cardeck.model.Damage
import com.google.common.truth.Truth.assertThat
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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

    /** On a scope that runs everything at once, except what goes to the disk. */
    private fun started(store: ConfigStore, test: suspend (DeckController) -> Unit) = runBlocking {
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val controller = DeckController(store, scope)
        controller.start { emptySet() }
        try {
            withTimeout(5_000) {
                controller.ready()
                test(controller)
            }
        } finally {
            scope.cancel()
        }
    }

    @Test
    fun `the settings open on the tab that was open last`(@TempDir folder: File) = started(ConfigStore(File(folder, "deck.json"))) {
        it.send(DeckEvent.Toggle(Page.SETTINGS))
        assertThat(it.state.value!!.detail).isNull()
        it.send(DeckEvent.Open(Page.SETTINGS, "CAR"))
        it.send(DeckEvent.Home)
        it.send(DeckEvent.Toggle(Page.TRIPS))
        assertThat(it.state.value!!.detail).isNull()
        it.send(DeckEvent.Toggle(Page.SETTINGS))
        assertThat(it.state.value!!.detail).isEqualTo("CAR")
        it.send(DeckEvent.Back)
        assertThat(it.state.value!!.page).isNull()
    }

    @Test
    fun `a configuration that was read in part is told apart from one that is lost`(@TempDir folder: File) {
        val file = File(folder, "deck.json")
        for ((text, damage) in listOf("not json" to Damage.NOT_JSON, """{"favourites":["a","","b"]}""" to Damage.IN_PART, "{}" to null)) {
            file.writeText(text)
            started(ConfigStore(file)) { assertThat(it.damage).isEqualTo(damage) }
        }
    }

    @Test
    fun `a change that cannot be saved is said, until one can`(@TempDir folder: File) {
        val inTheWay = File(folder, "deck.json.tmp").apply { mkdirs() }
        started(ConfigStore(File(folder, "deck.json"))) { controller ->
            assertThat(controller.unsaved.value).isFalse()
            controller.send(DeckEvent.Configure { it.copy(showRail = false) })
            controller.unsaved.first { it }
            inTheWay.delete()
            controller.send(DeckEvent.Configure { it.copy(answerHome = false) })
            controller.unsaved.first { !it }
        }
    }
}
