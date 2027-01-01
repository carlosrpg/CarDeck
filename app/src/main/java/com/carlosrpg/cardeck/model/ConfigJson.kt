package com.carlosrpg.cardeck.model

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** Raise it when an old file needs more than defaults for what is missing, and convert in [deckConfigFromJson]. */
private const val VERSION = 1

fun DeckConfig.toJson(): String = JSONObject()
    .put("version", VERSION)
    .put("layouts", JSONArray(layouts.map {
        JSONObject().put("id", it.id).put("name", it.name).put("portrait", it.portrait.toJson()).put("landscape", it.landscape.toJson())
    }))
    .put("appCards", JSONArray(appCards.map {
        JSONObject().put("id", it.id).put("name", it.name).put("apps", JSONArray(it.apps)).put("chosen", it.chosen)
    }))
    .put("favourites", JSONArray(favourites))
    .put("videoApps", JSONArray(videoApps))
    .put("active", JSONArray(active))
    .put("selected", selected)
    .put("quick", JSONArray(quick.map { it.key }))
    .put("showRail", showRail)
    .put("skin", skin.key)
    .put("mode", mode.key)
    .put("driverSide", driverSide.key)
    .put("videoWarning", videoWarning)
    .put("answerHome", answerHome)
    .put("startWithCar", startWithCar)
    .put("enabled", enabled)
    .put("coverBars", coverBars)
    .put("autoUpdate", autoUpdate)
    .put("cluster", cluster.key)
    .put("clusterWidgets", clusterWidgets)
    .put("clusterPlaced", JSONArray(clusterLayout.placed.map { JSONArray(listOf(it.widget.key, it.x, it.y, it.scale)) }))
    .put("clusterScale", clusterLayout.scale)
    .put("messagesInMotion", messagesInMotion)
    .put("welcomed", welcomed)
    .putOpt("litrePrice", litrePrice)
    .putOpt("kwhPrice", kwhPrice)
    .toString()

/**
 * The result is always valid. What is missing or wrong becomes the default, an unknown card is left out, a broken arrangement is made
 * again from the layout's other one, and a layout with both broken is dropped.
 */
@Throws(JSONException::class)
fun deckConfigFromJson(text: String): DeckConfig {
    val json = try {
        JSONObject(text)
    } catch (_: StackOverflowError) {
        // Android's parser has no nesting limit of its own.
        throw JSONException("Nested too deep")
    }
    val default = DeckConfig()
    val appCards = json.objects("appCards").mapNotNull(::readAppCard).distinctBy { it.id }
        .let { read -> read + AppCard.DEFAULTS.filter { d -> read.none { it.id == d.id } } }
    val cardIds = (BuiltinCard.entries + appCards.map { AppCardId(it.id) }).associateBy { it.key }
    val layouts = json.objects("layouts").mapNotNull { readLayout(it, cardIds) }.distinctBy { it.id }
    val layoutIds = Preset.entries.map { it.id }
    val known = layoutIds + layouts.map { it.id }
    return DeckConfig(
        layouts = layouts,
        appCards = appCards,
        favourites = json.optJSONArray("favourites").packages(),
        videoApps = json.optJSONArray("videoApps")?.packages()?.toSet() ?: default.videoApps,
        active = json.optJSONArray("active")?.let { a ->
            fillSlots(a.items().map { id -> known.find { it == id } }, default.active.size, layoutIds)
        } ?: default.active,
        selected = (json.opt("selected") as? Int ?: default.selected).coerceIn(default.active.indices),
        quick = json.optJSONArray("quick")?.let { q ->
            fillSlots(q.items().map { (it as? String)?.let(QuickAction::of) }, default.quick.size, QuickAction.DEFAULTS)
        } ?: default.quick,
        showRail = json.optBoolean("showRail", default.showRail),
        skin = json.enum("skin", default.skin),
        mode = json.enum("mode", default.mode),
        driverSide = json.enum("driverSide", default.driverSide),
        videoWarning = json.optBoolean("videoWarning", default.videoWarning),
        answerHome = json.optBoolean("answerHome", default.answerHome),
        startWithCar = json.optBoolean("startWithCar", default.startWithCar),
        enabled = json.optBoolean("enabled", default.enabled),
        coverBars = json.optBoolean("coverBars", default.coverBars),
        autoUpdate = json.optBoolean("autoUpdate", default.autoUpdate),
        cluster = json.enum("cluster", default.cluster),
        clusterWidgets = json.optBoolean("clusterWidgets", default.clusterWidgets),
        clusterLayout = ClusterLayout(
            json.optJSONArray("clusterPlaced")?.let(::readPlaced) ?: json.optJSONArray(OLD_PLACES)?.let(::readPlaces)
                ?: default.clusterLayout.placed,
            json.opt("clusterScale").within(ClusterLayout.SCALES) ?: default.clusterLayout.scale,
        ),
        messagesInMotion = json.optBoolean("messagesInMotion", default.messagesInMotion),
        welcomed = json.optBoolean("welcomed", default.welcomed),
        litrePrice = json.optDouble("litrePrice").takeIf { it >= 0 },
        kwhPrice = json.optDouble("kwhPrice").takeIf { it >= 0 },
    )
}

/** Whether everything in [text], which this was read from, would be saved again. A field that [text] does not have yet loses nothing. */
fun DeckConfig.keepsAllOf(text: String) = JSONObject(toJson()).keeps(JSONObject(text).apply { remove(OLD_PLACES) })

/** Until 0.1.2 the cluster had six places, with a widget's name or an empty text in each. */
private const val OLD_PLACES = "clusterPlaces"

/** By its key, or by the one it had until 0.1.2. The speed of that version is gone: the cluster shows its own. */
private fun widgetOf(key: Any?) = when (key) {
    "climate" -> ClusterWidget.AC_TEMP
    "consumption" -> ClusterWidget.LAST_50
    else -> ClusterWidget.entries.find { it.key == key }
}

private fun readPlaces(json: JSONArray) = json.items().take(ClusterLayout.PLACES.size).mapIndexedNotNull { i, name ->
    widgetOf(name)?.let { ClusterLayout.at(i, it) }
}.distinctBy { it.widget }

private fun readPlaced(json: JSONArray) = json.items().mapNotNull { entry ->
    val (name, x, y, scale) = (entry as? JSONArray)?.items()?.takeIf { it.size == 4 } ?: return@mapNotNull null
    PlacedWidget(
        widgetOf(name) ?: return@mapNotNull null,
        x.within(0f..1f) ?: return@mapNotNull null, y.within(0f..1f) ?: return@mapNotNull null, scale.within(ClusterLayout.SCALES) ?: 1f,
    )
}.distinctBy { it.widget }

private fun Any?.within(range: ClosedFloatingPointRange<Float>) = (this as? Number)?.toFloat()?.takeIf { it in range }

private fun Any?.keeps(old: Any?): Boolean = when {
    this is JSONObject && old is JSONObject -> old.keys().asSequence().all { opt(it).keeps(old.opt(it)) }
    // More at the end: a card or a button that is new.
    this is JSONArray && old is JSONArray -> length() >= old.length() && old.items().withIndex().all { (i, it) -> opt(i).keeps(it) }
    else -> this == old
}

private fun Cards.toJson() = JSONObject().also { json ->
    forEach { (id, r) -> json.put(id.key, JSONArray(listOf(r.col, r.row, r.cols, r.rows))) }
}

private fun readAppCard(json: JSONObject): AppCard? {
    val id = json.text("id") ?: return null
    val apps = json.optJSONArray("apps").packages()
    if (apps.isEmpty()) return null
    return AppCard(id, json.text("name"), apps, json.text("chosen")?.takeIf { it in apps })
}

private fun readLayout(json: JSONObject, cardIds: Map<String, CardId>): Layout? {
    val id = json.text("id")?.takeIf { Preset.of(it) == null } ?: return null
    fun cards(grid: Grid, key: String) = json.optJSONObject(key)?.let { o ->
        o.keys().asSequence().mapNotNull { k -> cardIds[k]?.let { it to readRect(o.optJSONArray(k)) } }.toMap()
    }?.takeIf { it.isValid(grid) }

    val portrait = cards(Grid.PORTRAIT, "portrait")
    val landscape = cards(Grid.LANDSCAPE, "landscape")
    return Layout(
        id, json.text("name") ?: id,
        portrait ?: landscape?.arrangedOn(Grid.PORTRAIT) ?: return null,
        landscape ?: portrait?.arrangedOn(Grid.LANDSCAPE) ?: return null,
    )
}

/** Anything but four whole numbers gives a rectangle that no grid accepts. */
private fun readRect(json: JSONArray?): CellRect {
    val n = json?.items().orEmpty().map { it as? Int ?: 0 }
    return if (n.size == 4) CellRect(n[0], n[1], n[2], n[3]) else CellRect(0, 0, 0, 0)
}

private val Enum<*>.key get() = name.lowercase()

private inline fun <reified T : Enum<T>> JSONObject.enum(key: String, default: T): T =
    enumValues<T>().find { it.key == opt(key) } ?: default

private fun JSONObject.text(key: String) = (opt(key) as? String)?.takeIf(String::isNotBlank)
private fun JSONArray.items(): List<Any?> = List(length(), ::opt)
private fun JSONArray?.packages() = this?.items().orEmpty().filterIsInstance<String>().filter(String::isNotBlank).distinct()
private fun JSONObject.objects(key: String) = optJSONArray(key)?.items().orEmpty().filterIsInstance<JSONObject>()
