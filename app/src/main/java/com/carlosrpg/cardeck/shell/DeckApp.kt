package com.carlosrpg.cardeck.shell

import android.app.Application
import android.content.Context
import android.util.Log
import app.jconfig.carbus.carinfo.CarBus
import app.jconfig.carbus.carinfo.CarInfoProxy
import app.jconfig.carbus.carinfo.TelemetryIds
import app.jconfig.carbus.carinfo.VDEventCarInfo
import app.jconfig.carbus.mock.MockBus
import app.jconfig.carbus.mock.MockCarBus
import app.jconfig.carbus.mock.MockCarEventTransport
import app.jconfig.carbus.vdbus.CarEventClient
import com.carlosrpg.cardeck.BuildConfig
import com.carlosrpg.cardeck.model.ConfigStore
import com.carlosrpg.cardeck.model.DeckConfig
import com.carlosrpg.cardeck.shell.lab.Lab
import com.carlosrpg.cardeck.window.CarSignals
import com.carlosrpg.cardeck.window.DeckAccessibilityService
import com.carlosrpg.cardeck.window.RvcSignal
import com.desaysv.ivi.vdb.event.id.rvc.VDEventRvc
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What the whole process shares, wired by hand. */
class DeckApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    lateinit var signals: CarSignals private set

    /** The simulated car of the emulator build; null in the car. */
    val mock = if (BuildConfig.USE_MOCK) MockSignals() else null
    lateinit var config: Deferred<DeckConfig> private set
    val lab by lazy { Lab(this) }

    override fun onCreate() {
        super.onCreate()
        val bus: CarBus = mock?.bus ?: CarInfoProxy
        // On the main thread, or the vendor's proxy never connects.
        bus.init(this)
        val events = mock?.let { CarEventClient(MockCarEventTransport(it.events)) } ?: try {
            CarEventClient.create(this)
        } catch (e: RuntimeException) {
            null.also { Log.w(TAG, "no VDBus", e) }
        } catch (e: LinkageError) {
            null.also { Log.w(TAG, "no VDBus", e) }
        }
        signals = CarSignals(bus, events)
        config = scope.async(Dispatchers.IO) { ConfigStore(File(filesDir, "deck.json")).load() }
        scope.launch {
            // Time for the system to bind the service itself: forcing it would cut off one that is just connecting.
            delay(BIND_GRACE_MS)
            DeckAccessibilityService.enable(this@DeckApp)
        }
    }

    private companion object {
        const val TAG = "DeckApp"
        const val BIND_GRACE_MS = 4_000L
    }
}

val Context.deck get() = applicationContext as DeckApp

/** The gear and the camera of a car that is not there. */
class MockSignals {
    val bus = MockCarBus()
    val events = MockBus()

    init {
        setCamera(RvcSignal.OFF)
    }

    fun setGear(code: Int) = bus.sendItemValue(
        VDEventCarInfo.MODULE_READONLY_INFO, TelemetryIds.ITEM_GEAR, code,
    )

    fun setCamera(code: Int) {
        val status = mapOf("status" to code)
        events.set(VDEventRvc.VIDEO_SIGNAL, status)
        events.set(VDEventRvc.RVC_STATUS, status)
    }
}
