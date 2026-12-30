package com.carlosrpg.cardeck.window

import android.os.SystemClock
import android.util.Log
import app.jconfig.carbus.carinfo.CarBus
import app.jconfig.carbus.carinfo.Gear
import app.jconfig.carbus.carinfo.TelemetryIds
import app.jconfig.carbus.carinfo.VDEventCarInfo
import app.jconfig.carbus.vdbus.CarEventClient
import app.jconfig.carbus.vdbus.ConnectionState
import com.desaysv.ivi.vdb.event.id.rvc.VDEventRvc
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * The gear and the camera, the signals that take the deck off the screen. Read only: writing `AVM_ICON_PRESS` in the same domain opens
 * the camera. [events] is null when the vendor's bus could not be started.
 */
class CarSignals(private val bus: CarBus, private val events: CarEventClient?) {
    /** As the car sent them, with the time of the last answer about the gear. */
    data class Raw(
        val gear: Int? = null, val gearAt: Long = 0,
        val connection: ConnectionState = ConnectionState.DISCONNECTED,
        val rvc: CameraState = CameraState(),
    )

    private val _raw = MutableStateFlow(Raw())
    val raw: StateFlow<Raw> = _raw.asStateFlow()

    /** Unknown when the reading thread is stuck in a call: an old value is no value. */
    fun gear() = _raw.value.let { if (it.gearAt != 0L && now() - it.gearAt < STALE_MS) Gear.fromCode(it.gear) else Gear.UNKNOWN }

    fun camera() = _raw.value.rvc.camera(now())

    /** From the main thread, where the vendor's client must be bound. Runs until [scope] ends. */
    fun start(scope: CoroutineScope) {
        try {
            events?.bindDomain(DOMAIN)
        } catch (e: LinkageError) {
            Log.w(TAG, "bind $DOMAIN", e)
        }
        // One loop each: a call that never returns must not freeze the other signal.
        scope.launch(Dispatchers.IO) {
            while (true) {
                val gear = bus.getItemValueOrNull(VDEventCarInfo.MODULE_READONLY_INFO, TelemetryIds.ITEM_GEAR)
                val parked = Gear.fromCode(gear) == Gear.P
                _raw.update { it.copy(gear = gear, gearAt = now(), rvc = if (parked) it.rvc.parked() else it.rvc) }
                delay(GEAR_MS)
            }
        }
        if (events == null) return
        scope.launch(Dispatchers.IO) {
            events.connectionState(DOMAIN).collect { state ->
                val connected = state == ConnectionState.CONNECTED
                _raw.update { it.copy(connection = state, rvc = if (connected) it.rvc.copy(connected = true) else it.rvc.disconnected()) }
                if (connected) Signal.entries.forEach { signal ->
                    events.subscribeRaw(signal.id) { p -> change(signal) { it.pushed(status(p), now()) } }
                }
            }
        }
        // One loop each here too: the car's service can take seconds to answer one of them.
        Signal.entries.forEach { signal -> scope.launch(Dispatchers.IO) { poll(events, signal) } }
    }

    private enum class Signal(val id: Int, val of: (CameraState) -> RvcSignal, val with: (CameraState, RvcSignal) -> CameraState) {
        VIDEO(VDEventRvc.VIDEO_SIGNAL, { it.video }, { s, v -> s.copy(video = v) }),
        REVERSING(VDEventRvc.RVC_STATUS, { it.reversing }, { s, v -> s.copy(reversing = v) }),
    }

    private suspend fun poll(events: CarEventClient, signal: Signal) {
        while (true) {
            val asked = signal.of(_raw.value.rvc).changes
            // No vendor call unless connected: the client would bind again by itself, and a refused bind kills the process.
            if (events.connectionState(DOMAIN).value == ConnectionState.CONNECTED) {
                val status = status(events.pollRawValue(signal.id))
                change(signal) { it.read(status, asked, now()) }
            }
            delay(CAMERA_MS)
        }
    }

    private fun change(signal: Signal, by: (RvcSignal) -> RvcSignal) =
        _raw.update { it.copy(rvc = signal.with(it.rvc, by(signal.of(it.rvc)))) }

    private fun status(payload: Map<String, Any>?) = payload?.get("status") as? Int

    private fun now() = SystemClock.elapsedRealtime()

    private companion object {
        const val TAG = "DeckSignals"
        const val DOMAIN = "rvc"
        const val GEAR_MS = 500L
        const val CAMERA_MS = 1_000L
        const val STALE_MS = 4_000L
    }
}
