package com.carlosrpg.cardeck.shell

import android.util.Log
import com.carlosrpg.cardeck.model.ConfigStore
import com.carlosrpg.cardeck.model.Damage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The only holder of the deck's state and of the user's configuration, for the service, the pages and the backdrop alike. Main thread
 * only. A change of the configuration is saved by itself, off the main thread.
 */
class DeckController(private val store: ConfigStore, private val scope: CoroutineScope) {
    private val _state = MutableStateFlow<DeckState?>(null)

    /** Null until the stored configuration is read. */
    val state: StateFlow<DeckState?> = _state.asStateFlow()

    /** What was wrong with the stored configuration, which the user has not been told yet. */
    var damage: Damage? = null

    private val _unsaved = MutableStateFlow(false)

    /** The last change of the configuration could not be saved: it is lost when the deck ends. */
    val unsaved: StateFlow<Boolean> = _unsaved.asStateFlow()

    /** The tab of the settings that was open last, for the next time while the deck runs. */
    private var tab: String? = null

    /** [installed] reads the packages that can be opened. */
    fun start(installed: suspend () -> Set<String>) {
        scope.launch {
            val stored = withContext(Dispatchers.IO) { store.load() }
            store.damage?.let { Log.w("DeckController", "configuration: $it, kept as .bad") }
            damage = store.damage
            _state.value = DeckState(stored, installed(), page = Page.WELCOME.takeIf { !stored.welcomed })
            withContext(Dispatchers.IO) {
                // Not "all but the first": the user may have changed it by now.
                var saved = stored
                _state.filterNotNull().map { it.config }.collect {
                    if (it == saved) return@collect
                    saved = it
                    _unsaved.value = !store.save(it)
                    if (_unsaved.value) Log.w("DeckController", "configuration not saved")
                }
            }
        }
    }

    suspend fun ready() = state.filterNotNull().first()

    /** True: Back is for the app in use. */
    fun send(event: DeckEvent): Boolean {
        val step = (_state.value ?: return false).on(event)
        val next = step.state.run { if (page == Page.SETTINGS && detail == null) copy(detail = tab) else this }
        if (next.page == Page.SETTINGS) tab = next.detail
        _state.value = next
        return step.back
    }
}
