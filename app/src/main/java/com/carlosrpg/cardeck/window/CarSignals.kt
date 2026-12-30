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
import java.util.concurrent.atomic.AtomicInteger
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
    /** As the car sent them, with the time of the last answer of each. */
    data class Raw(
        val gear: Int? = null, val gearAt: Long = 0,
        val connection: ConnectionState = ConnectionState.DISCONNECTED,
        val video: Int? = null, val reversing: Int? = null, val cameraAt: Long = 0,
    )

    private val _raw = MutableStateFlow(Raw())
    val raw: StateFlow<Raw> = _raw.asStateFlow()

    /** Unknown when the reading thread is stuck in a call: an old value is no value. */
    fun gear() = _raw.value.let { if (fresh(it.gearAt)) Gear.fromCode(it.gear) else Gear.UNKNOWN }

    fun camera(): Camera {
        val r = _raw.value
        val connected = r.connection == ConnectionState.CONNECTED
        if (connected && !fresh(r.cameraAt)) return if (r.video == 2 || r.reversing == 2) Camera.ON else Camera.SILENT
        return cameraFrom(connected, r.video, r.reversing)
    }

    /** Counts what the car pushed, so that an answer read just before a push does not replace it. */
    private val pushes = AtomicInteger()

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
                _raw.update { it.copy(gear = gear, gearAt = SystemClock.elapsedRealtime()) }
                delay(GEAR_MS)
            }
        }
        if (events != null) scope.launch(Dispatchers.IO) { watchCamera(events) }
    }

    private suspend fun watchCamera(events: CarEventClient) {
        var subscribed = false
        while (true) {
            val state = events.connectionState(DOMAIN).value
            // No vendor call unless connected: the client would bind again by itself, and a refused bind kills the process.
            if (state == ConnectionState.CONNECTED) {
                if (!subscribed) {
                    subscribed = true
                    events.subscribeRaw(VDEventRvc.VIDEO_SIGNAL) { p -> pushed(p) { r, v -> r.copy(video = v) } }
                    events.subscribeRaw(VDEventRvc.RVC_STATUS) { p -> pushed(p) { r, v -> r.copy(reversing = v) } }
                }
                val before = pushes.get()
                val video = status(events.pollRawValue(VDEventRvc.VIDEO_SIGNAL))
                val reversing = status(events.pollRawValue(VDEventRvc.RVC_STATUS))
                val pushed = pushes.get() != before
                // No answer: what was pushed last still holds.
                _raw.update {
                    it.copy(
                        connection = state, cameraAt = SystemClock.elapsedRealtime(),
                        video = if (pushed || video == null) it.video else video,
                        reversing = if (pushed || reversing == null) it.reversing else reversing,
                    )
                }
            } else {
                subscribed = false
                _raw.update { it.copy(connection = state, video = null, reversing = null) }
            }
            delay(CAMERA_MS)
        }
    }

    private fun pushed(payload: Map<String, Any>, change: (Raw, Int) -> Raw) {
        val value = status(payload) ?: return
        pushes.incrementAndGet()
        _raw.update { change(it, value) }
    }

    private fun status(payload: Map<String, Any>?) = payload?.get("status") as? Int

    private fun fresh(at: Long) = at != 0L && SystemClock.elapsedRealtime() - at < STALE_MS

    private companion object {
        const val TAG = "DeckSignals"
        const val DOMAIN = "rvc"
        const val GEAR_MS = 500L
        const val CAMERA_MS = 1_000L
        const val STALE_MS = 4_000L
    }
}
