package com.carlosrpg.cardeck.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Process
import android.util.Log
import com.carlosrpg.cardeck.car.Item
import com.carlosrpg.cardeck.model.AppCardId
import com.carlosrpg.cardeck.model.BuiltinAction
import com.carlosrpg.cardeck.model.ClusterView
import com.carlosrpg.cardeck.model.DriverSide
import com.carlosrpg.cardeck.model.Skin
import com.carlosrpg.cardeck.model.ThemeMode
import com.carlosrpg.cardeck.shell.DeckEvent
import com.carlosrpg.cardeck.shell.DeckService
import com.carlosrpg.cardeck.shell.Page
import com.carlosrpg.cardeck.shell.Sheet
import com.carlosrpg.cardeck.shell.deck
import com.carlosrpg.cardeck.shell.lab.MockFeeds
import com.carlosrpg.cardeck.shell.openApp

/** The simulated car and the deck's state by adb, for the rounds on the emulator: `am broadcast -n <app>/.debug.DebugReceiver --es ...`. */
class DebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val deck = context.deck
        fun has(name: String, then: (String) -> Unit) = intent.getStringExtra(name)?.let(then)
        fun send(event: DeckEvent) = deck.controller.send(event)
        deck.mock?.let { mock ->
            has("gear") { mock.setGear(it.toInt()) }
            has("camera") { mock.setCamera(it.toInt()) }
            has("speed") { mock.bus.setSpeed(it.toInt()) }
            has("ignition") { mock.bus.setIgnition(it == "1") }
            has("silent") { mock.bus.silent = it == "1" }
            // Of a real car only a tap may ask for it.
            has("cluster") { deck.cluster.show(ClusterView.valueOf(it)) }
            has("item") { text -> text.split(":").let { (name, value) -> mock.bus.put(Item.valueOf(name), value.toInt()) } }
        }
        has("feed") {
            val feeds = MockFeeds(context.applicationContext)
            when (it) {
                "play" -> feeds.play()
                "stop" -> feeds.stop()
                "waze" -> feeds.waze()
                "maps" -> feeds.maps()
                "end" -> feeds.end()
            }
        }
        has("skin") { skin -> send(DeckEvent.Configure { it.copy(skin = Skin.valueOf(skin)) }) }
        has("mode") { mode -> send(DeckEvent.Configure { it.copy(mode = ThemeMode.valueOf(mode)) }) }
        has("side") { side -> send(DeckEvent.Configure { it.copy(driverSide = DriverSide.valueOf(side)) }) }
        has("rail") { on -> send(DeckEvent.Configure { it.copy(showRail = on == "1") }) }
        // Never the Back that goes on to the app in use.
        has("event") { send(if (it == "home") DeckEvent.Home else if (it == "back") DeckEvent.Back else DeckEvent.Turn(it.toInt())) }
        has("page") { send(DeckEvent.Open(Page.valueOf(it), intent.getStringExtra("detail"))) }
        has("edit") { send(DeckEvent.EditLayout(it.toInt(), "Teste")) }
        has("sheet") {
            val sheet = when (it) {
                "rail" -> Sheet.Rail
                "voice" -> Sheet.Voice
                in BuiltinAction.entries.map { a -> a.name } -> Sheet.Choice(BuiltinAction.valueOf(it))
                else -> Sheet.Switcher(AppCardId(it))
            }
            send(DeckEvent.ToggleSheet(sheet))
        }
        has("app") { DeckService.running.value?.openApp(it) }
        has("tell") {
            val s = deck.controller.state.value
            Log.i(
                "DeckDebug",
                "page=${s?.page} detail=${s?.detail} sheet=${s?.sheet} centre=${s?.centre} editor=${s?.editor != null} " +
                    "form=${s?.form != null} leaving=${s?.leaving} moving=${s?.moving} warning=${s?.warning} grid=${s?.grid} " +
                    "hidden=${DeckService.state.value.hidden} cluster=${deck.cluster.state.value} " +
                    "trips=${deck.trips.state.value.run { "${trips.size} now ${current?.id} ${current?.km}" }} " +
                    "alerts=${deck.alerts.state.value.all.size} chats=${deck.messages.state.value.chats.size}",
            )
        }
        // As Android does it: nothing is told before.
        has("kill") { Process.killProcess(Process.myPid()) }
    }
}
