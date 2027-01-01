package com.carlosrpg.cardeck.model

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.io.File
import java.io.IOException
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir

class ConfigStoreTest {
    @TempDir
    lateinit var dir: File
    private val file get() = File(dir, "sub/deck.json")
    private val bad get() = File(dir, "sub/deck.json.bad")

    /** Nothing in it is a default. */
    private val full = DeckConfig()
        .saveAppCard(null, "Conversas \"é\"", listOf("a.b", "c.d")).value.chooseApp("c1", "c.d")
        .run { save(newLayout(Grid.LANDSCAPE).add(AppCardId("c1")).value.add(BuiltinCard.TYRES).value, 1, "Meu").value }
        .duplicate("painel", "Outro").chooseQuick(2, OpenApp("x.y")).chooseQuick(3, BuiltinAction.REGEN)
        .copy(
            skin = Skin.BLOCKS, mode = ThemeMode.AUTO, driverSide = DriverSide.RIGHT, videoWarning = false, answerHome = false,
            startWithCar = false, enabled = false, coverBars = false, autoUpdate = false,
            cluster = ClusterView.WAZE, clusterWidgets = false, messagesInMotion = true, welcomed = true,
            clusterLayout = ClusterLayout(
                listOf(PlacedWidget(ClusterWidget.REGEN, .1f, .701f, 1.37f), PlacedWidget(ClusterWidget.TYRES, 1f, 0f)), 1.2f,
            ),
            favourites = listOf("z.z", "a.b"), videoApps = setOf("disney", "a.b"), litrePrice = 6.49, kwhPrice = 0.0,
        )

    private fun assertValid(c: DeckConfig, what: String) {
        assertWithMessage(what).that(c.layouts.all { it.isValid && it.name != null }).isTrue()
        assertWithMessage(what).that(c.allLayouts.map { it.id }).containsNoDuplicates()
        assertWithMessage(what).that(c.active.toSet()).hasSize(3)
        assertWithMessage(what).that(c.active.all { c.layout(it) != null }).isTrue()
        assertWithMessage(what).that(c.selected in 0..2).isTrue()
        assertWithMessage(what).that(c.quick.toSet()).hasSize(5)
        assertWithMessage(what).that(c.appCards.map { it.id }).containsNoDuplicates()
        assertWithMessage(what).that(c.appCards.all { it.apps.isNotEmpty() }).isTrue()
        val used = c.allLayouts.flatMap { it.portrait.keys + it.landscape.keys }.filterIsInstance<AppCardId>()
        assertWithMessage(what).that(used.all { c.appCard(it) != null }).isTrue()
    }

    private fun changed(change: JSONObject.() -> Unit) = deckConfigFromJson(JSONObject(full.toJson()).apply(change).toString())
    private fun JSONObject.layout(i: Int) = getJSONArray("layouts").getJSONObject(i)

    @Test
    fun `the buttons of a rail stored before stay as they were`() {
        val old = listOf("ac", "files", "android_auto", "carplay", "recirculation")
        val config = deckConfigFromJson(JSONObject(DeckConfig().toJson()).put("quick", JSONArray(old)).toString())
        assertThat(config.quick.map { it.key }).isEqualTo(old)
    }

    @Test
    fun `a file from before the first run existed asks for it`() {
        assertThat(changed { remove("welcomed") }).isEqualTo(full.copy(welcomed = false))
    }

    @Test
    fun `what is no price is not said`() {
        assertThat(changed { put("litrePrice", -1); put("kwhPrice", "x") }).isEqualTo(full.copy(litrePrice = null, kwhPrice = null))
    }

    @Test
    fun `everything survives the round trip`() {
        assertThat(deckConfigFromJson(full.toJson())).isEqualTo(full)
        assertThat(deckConfigFromJson(DeckConfig().toJson())).isEqualTo(DeckConfig())
        assertThat(JSONObject(full.toJson()).getInt("version")).isEqualTo(1)
        assertValid(full, "full")
    }

    @Test
    fun `missing fields are defaults and unknown ones are ignored`() {
        assertThat(deckConfigFromJson("{}")).isEqualTo(DeckConfig())
        assertThat(changed { put("future", JSONObject()); put("version", 99); layout(0).put("x", 1) }).isEqualTo(full)
        assertThat(changed { put("videoApps", emptyList<String>()) }.videoApps).isEmpty()
        assertThat(changed { put("favourites", listOf("a", "", 3, "b", "a")) }.favourites).containsExactly("a", "b").inOrder()
        assertThat(changed { put("skin", "neon"); put("mode", 3) }).isEqualTo(full.copy(skin = Skin.AURORA, mode = ThemeMode.DARK))
    }

    @Test
    fun `an unknown card leaves the layout, the rest stays`() {
        val c = changed { layout(1).getJSONObject("portrait").put("radar", listOf(1, 1, 6, 12)).put("app:gone", listOf(1, 1, 6, 12)) }
        assertThat(c).isEqualTo(full)
    }

    @Test
    fun `a broken arrangement is made again from the other one, and with both broken the layout goes`() {
        val broken = listOf(
            listOf(1, 1, 6, 99), listOf(0, 1, 3, 3), listOf(1, 1, 1, 1), listOf(1, 1, 3),
            listOf("a", 1, 3, 3), listOf(1, 5, 6, 3),
        )
        for (rect in broken) {
            val one = changed { layout(1).getJSONObject("portrait").put("clock", rect) }
            assertValid(one, "$rect")
            assertThat(one.layouts[1].landscape).isEqualTo(full.layouts[1].landscape)
            assertThat(one.layouts[1].portrait.keys).isEqualTo(full.layouts[1].landscape.keys)
        }
        val none = changed { layout(0).put("portrait", JSONObject()).put("landscape", "x") }
        assertThat(none.layouts.map { it.id }).containsExactly("u2")
        assertWithMessage("it was active").that(none.active).containsExactly("duo", "mini", "painel").inOrder()
    }

    @Test
    fun `the preset cards always exist, and cards without apps go`() {
        val c = changed { getJSONArray("appCards").getJSONObject(2).put("apps", listOf("", 3)); getJSONArray("appCards").remove(0) }
        assertThat(c.appCard(AppCardId.NAV)).isEqualTo(AppCard.DEFAULTS[0])
        assertThat(c.appCard(AppCardId("c1"))).isNull()
        assertValid(c, "no c1")
    }

    @Test
    fun `repeated or unknown entries of the active layouts and the rail are replaced in place`() {
        val c = changed {
            put("active", listOf("painel", "painel", "gone", "duo"))
            put("selected", 7)
            put("quick", listOf("regen", "nope", "regen", "app:", "cluster"))
        }
        assertThat(c.active).containsExactly("painel", "duo", "mini").inOrder()
        assertThat(c.selected).isEqualTo(2)
        assertThat(c.quick).containsExactly(
            BuiltinAction.REGEN, BuiltinAction.FILES, BuiltinAction.ANDROID_AUTO, BuiltinAction.CARPLAY, BuiltinAction.CLUSTER,
        ).inOrder()
    }

    @Test
    fun `a widget that cannot be read is dropped, and the others stay`() {
        fun entry(vararg parts: Any) = JSONArray(parts.toList())
        val read = changed {
            put("clusterPlaced", JSONArray(listOf(
                entry("fuel", .25, .5, 1), entry("nope", .1, .1, 1), entry("fuel", .9, .9, 1), entry("range", 1.5, .1, 1),
                entry("fan", "x", .1, 1), entry("tyres", 0, 1, 9), entry("trip", .1), "junk",
            )))
            put("clusterScale", 7)
        }.clusterLayout
        assertThat(read).isEqualTo(
            ClusterLayout(listOf(PlacedWidget(ClusterWidget.FUEL, .25f, .5f), PlacedWidget(ClusterWidget.TYRES, 0f, 1f))),
        )
    }

    @Test
    fun `the six places of an older version become positions, and nothing counts as lost`() {
        val old = JSONObject(DeckConfig().toJson()).apply {
            remove("clusterPlaced")
            remove("clusterScale")
            put("clusterPlaces", JSONArray(listOf("fuel", "climate", "speed", "", "fuel", "consumption")))
        }.toString()
        val read = deckConfigFromJson(old)
        assertThat(read.clusterLayout.placed)
            .containsExactly(
                ClusterLayout.at(0, ClusterWidget.FUEL), ClusterLayout.at(1, ClusterWidget.AC_TEMP),
                ClusterLayout.at(5, ClusterWidget.LAST_50),
            ).inOrder()
        assertThat(read.keepsAllOf(old)).isTrue()
    }

    /** Values replaced at random: whatever still parses must load as a valid configuration. */
    @Test
    fun `a damaged file never loads as something invalid`() {
        val random = Random(11)
        val text = full.toJson()
        val tokens = Regex(""""[^"\\]*"|-?\d+|true|false""").findAll(text).map { it.range }.toList()
        val values = listOf(
            "0", "-1", "7", "2147483647", "99999999999", "1.5", "null", "[]", "{}", "\"\"",
            "\"duo\"", "\"nav\"", "true", "\"media\"",
        )
        var loaded = 0
        repeat(5000) {
            var s = text
            tokens.shuffled(random).take(1 + random.nextInt(3)).sortedByDescending { it.first }.forEach {
                s = s.replaceRange(it, values.random(random))
            }
            val c = try { deckConfigFromJson(s) } catch (_: JSONException) { return@repeat }
            loaded++
            assertValid(c, s)
        }
        assertThat(loaded).isGreaterThan(1000)
    }

    @Test
    fun `saves and loads, replacing the old file and leaving nothing beside it`() {
        val store = ConfigStore(file)
        assertThat(store.load()).isEqualTo(DeckConfig())
        assertThat(store.save(DeckConfig())).isTrue()
        assertThat(store.save(full)).isTrue()
        assertThat(ConfigStore(file).load()).isEqualTo(full)
        assertThat(file.parentFile!!.list()).asList().containsExactly("deck.json")
    }

    @Test
    fun `an unreadable file is set aside and defaults are used`() {
        file.parentFile!!.mkdirs()
        bad.writeText("older")
        for (text in listOf("", "not json", "[]", full.toJson().dropLast(40), """{"x":""" + "[".repeat(100_000))) {
            file.writeText(text)
            assertThat(ConfigStore(file).load()).isEqualTo(DeckConfig())
            assertThat(file.exists()).isFalse()
            assertThat(bad.readText()).isEqualTo(text)
            assertThrows<JSONException> { deckConfigFromJson(text) }
        }
    }

    @Test
    fun `a file that cannot be opened is set aside too`() {
        File(file, "x").mkdirs()
        val store = ConfigStore(file)
        assertThat(store.load()).isEqualTo(DeckConfig())
        assertThat(File(bad, "x").exists()).isTrue()
        assertThat(store.save(full)).isTrue()
        assertThat(store.load()).isEqualTo(full)
    }

    @Test
    fun `the only copy of a bad or repaired file is never replaced`() {
        val repaired = JSONObject(full.toJson()).apply { layout(0).put("portrait", 1).put("landscape", 1) }.toString()
        for (text in listOf("not json", repaired)) {
            File(bad, "in the way").mkdirs()
            file.writeText(text)
            val store = ConfigStore(file)
            val config = store.load()
            assertThat(store.save(config)).isFalse()
            assertThat(file.readText()).isEqualTo(text)
            bad.deleteRecursively()
            assertWithMessage("tried again").that(store.save(config)).isTrue()
            assertThat(bad.readText()).isEqualTo(text)
            assertThat(store.load()).isEqualTo(config)
            bad.delete()
        }
    }

    @Test
    fun `a file that lost something on reading is also kept`() {
        file.parentFile!!.mkdirs()
        val text = JSONObject(full.toJson()).apply { layout(0).put("portrait", 1).put("landscape", 1) }.toString()
        file.writeText(text)
        assertThat(ConfigStore(file).load().layouts).hasSize(1)
        assertThat(bad.readText()).isEqualTo(text)
    }

    @Test
    fun `a file without a newer field or button is whole, and leaves no copy`() {
        file.parentFile!!.mkdirs()
        val older = JSONObject(full.toJson()).apply {
            remove("showRail")
            getJSONArray("quick").remove(4)
        }
        file.writeText(older.toString(2))
        val store = ConfigStore(file)
        store.load()
        assertThat(store.damage).isNull()
        assertThat(bad.exists()).isFalse()
        file.writeText(older.put("favourites", listOf("a", "", "b")).toString())
        assertThat(store.load().favourites).containsExactly("a", "b")
        assertThat(store.damage).isEqualTo(Damage.IN_PART)
        assertThat(bad.exists()).isTrue()
    }

    @Test
    fun `an error that passes costs nothing, one that stays sets the file aside`() {
        ConfigStore(file).save(full)
        var errors = 1
        val store = ConfigStore(file) { if (errors-- > 0) throw IOException("Too many open files") else it.readText() }
        assertThat(store.load()).isEqualTo(full)
        assertThat(store.damage).isNull()
        assertThat(file.exists()).isTrue()
        errors = 2
        assertThat(store.load()).isEqualTo(DeckConfig())
        assertThat(store.damage).isEqualTo(Damage.UNREADABLE)
        assertThat(deckConfigFromJson(bad.readText())).isEqualTo(full)
        file.writeText("not json")
        store.load()
        assertThat(store.damage).isEqualTo(Damage.NOT_JSON)
    }

    @Test
    fun `a failed save says so and keeps the old file`() {
        val store = ConfigStore(file)
        store.save(full)
        File(file.path + ".tmp").mkdirs()
        assertThat(store.save(DeckConfig())).isFalse()
        assertThat(store.load()).isEqualTo(full)
    }
}
