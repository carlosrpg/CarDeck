package com.carlosrpg.cardeck.nav

import androidx.compose.ui.graphics.ImageBitmap
import java.text.Normalizer
import java.util.Locale
import kotlin.math.roundToInt

enum class Turn {
    STRAIGHT, LEFT, RIGHT, SLIGHT_LEFT, SLIGHT_RIGHT, SHARP_LEFT, SHARP_RIGHT, U_TURN, ROUNDABOUT, ROUNDABOUT_LEFT, ROUNDABOUT_RIGHT, ARRIVE
}

/** The route that a map app announces, as it says it. Null: the app does not. */
data class Route(
    val app: String,
    val turn: Turn? = null,
    /** The app's own arrow, to be drawn in one colour. */
    val arrow: ImageBitmap? = null,
    /** To the next turn, with its unit. */
    val distance: String? = null,
    val street: String? = null,
    /** The time of day. */
    val arrival: String? = null,
    val duration: String? = null,
    /** To the end of the route. */
    val remaining: String? = null,
)

/** What the texts of a map app's notification say, in English or Portuguese. */
internal data class RouteText(
    val distance: String? = null, val street: String? = null, val turn: Turn? = null, val arrival: String? = null,
    val duration: String? = null, val remaining: String? = null,
)

/**
 * The apps change the order of their texts from version to version, so each piece is known by its form and not by its place: a time of
 * day, a duration, a distance, and the rest is the road. A line with a time or a duration is about the whole trip, and so is [summary]:
 * its distance is what remains, and its words are the destination, not the next road.
 */
internal fun routeText(lines: List<String?>, summary: String?): RouteText {
    var found = RouteText()
    fun trip(pieces: List<String>) = pieces.forEach { piece ->
        found = found.copy(
            arrival = found.arrival ?: TIME.find(piece)?.value,
            duration = found.duration ?: piece.takeIf { DURATION.matches(it) }?.replace(SPACES, " "),
            remaining = found.remaining ?: distanceIn(piece),
        )
    }
    val road = mutableListOf<String>()
    for (line in lines.filterNotNull()) {
        val pieces = pieces(line)
        if (pieces.any { TIME.containsMatchIn(it) || DURATION.matches(it) }) {
            trip(pieces)
            continue
        }
        for (piece in pieces) {
            val whole = distanceIn(piece)
            // "Em 350 m, vire à direita na Rua X"
            val inside = if (whole == null) WITHIN.find(piece) else null
            if (found.distance == null) found = found.copy(distance = whole ?: inside?.let { "${it.groupValues[1]} ${it.groupValues[2]}" })
            val words = if (whole != null) "" else if (inside != null) piece.removeRange(inside.range).trim(' ', ',', '.') else piece
            if (words.isNotEmpty()) road += words
        }
    }
    trip(pieces(summary.orEmpty()))
    val words = road.joinToString(" - ").ifEmpty { null }
    return found.copy(street = words?.let(::streetOf), turn = words?.let(::turnIn))
}

private fun pieces(line: String) = line.split(SEPARATOR).map(String::trim).filter(String::isNotEmpty)

private fun distanceIn(piece: String) = DISTANCE.matchEntire(piece)?.let { "${it.groupValues[1]} ${it.groupValues[2]}" }

private val SEPARATOR = Regex("\\s+[·•|–—-]\\s+|\\n")
private val SPACES = Regex("\\s+")
private val TIME = Regex("\\b\\d{1,2}:\\d{2}(\\s?[ap]\\.?m\\b\\.?)?", RegexOption.IGNORE_CASE)
private const val UNIT = "(km|m|mi|ft|yd|metros?|meters?|quil[oô]metros?|kilometers?|milhas?|miles?|feet|p[eé]s)"
private val DURATION =
    Regex("(\\d+\\s*(h|hr|hrs|horas?|hours?|min|mins|minutos?|minutes?)\\.?\\s*(e\\s+|and\\s+)?)+", RegexOption.IGNORE_CASE)
private val DISTANCE = Regex("(?:in\\s+|em\\s+)?(\\d[\\d.,]*)\\s*$UNIT\\.?", RegexOption.IGNORE_CASE)
private val WITHIN = Regex("\\b(?:in|em|daqui a)\\s+(\\d[\\d.,]*)\\s*$UNIT\\b", RegexOption.IGNORE_CASE)

/** "Turn right onto Main St" is only "Main St" beside an arrow; without a road the words stay as they are. */
private fun streetOf(words: String): String = INSTRUCTION.matchEntire(words)?.groupValues?.get(1) ?: words

private val INSTRUCTION = Regex(
    "(?:turn|keep|continue|take|merge|head|make|slight|sharp|at the|exit|" +
        "vire|vir[ae]r?|mantenha|continue|siga|pegue|fa[cç]a|entre|na rotat[oó]ria|na rotunda|saia)\\b.*?" +
        "\\s(?:onto|on|towards?|na|no|pela|pelo|em dire[cç][aã]o (?:a|à|ao)|sentido|para (?:a|o))\\s+(\\S.*)",
    RegexOption.IGNORE_CASE,
)

/** Only from an instruction: "Rua Direita" is a street. */
internal fun turnIn(words: String): Turn? {
    val text = Normalizer.normalize(words, Normalizer.Form.NFD).replace(ACCENTS, "").lowercase(Locale.ROOT)
    val side = SIDE.find(text)
    val left = side?.groupValues?.get(2) in listOf("left", "esquerda")
    return when {
        ROUNDABOUT.containsMatchIn(text) -> Turn.ROUNDABOUT
        BACK.containsMatchIn(text) -> Turn.U_TURN
        ARRIVES.containsMatchIn(text) -> Turn.ARRIVE
        side == null -> Turn.STRAIGHT.takeIf { AHEAD.containsMatchIn(text) }
        SHARP.containsMatchIn(side.value) -> if (left) Turn.SHARP_LEFT else Turn.SHARP_RIGHT
        SLIGHT.containsMatchIn(side.value) -> if (left) Turn.SLIGHT_LEFT else Turn.SLIGHT_RIGHT
        else -> if (left) Turn.LEFT else Turn.RIGHT
    }
}

private val ACCENTS = Regex("\\p{Mn}+")
private val ROUNDABOUT = Regex("\\b(at|enter|na|no|entre)\\b.{0,10}\\b(roundabout|traffic circle|rotatoria|rotunda)\\b")
private val BACK = Regex("\\bu-turn\\b|\\bfaca\\b.{0,12}\\b(retorno|meia-volta|inversao)")
private val ARRIVES = Regex("^(arrive|you (will|have) arrive|chegou|chegada|voce chegou|voce chegara|seu destino|your destination)")
private val SIDE = Regex(
    "\\b(turn|make|take|keep|bear|slight|sharp|merge|exit|vire|virar|vira|faca|pegue|mantenha|mantenha-se|curva|saia|saida)\\b.{0,24}?" +
        "\\b(left|right|esquerda|direita)\\b",
)
private val SHARP = Regex("\\b(sharp|acentuada|fechada)\\b")
private val SLIGHT = Regex("\\b(slight|keep|bear|merge|exit|leve|suave|levemente|mantenha|saia|saida)\\b")
private val AHEAD = Regex("^(continue|siga|head|go straight|straight|em frente)\\b")

/** The names that the patched Waze gives to its turns. */
internal fun turnNamed(name: String?): Turn? = when (name?.removePrefix("PREPARE_")) {
    "TURN_LEFT" -> Turn.LEFT
    "TURN_RIGHT" -> Turn.RIGHT
    "KEEP_LEFT", "SLIGHT_LEFT", "EXIT_LEFT" -> Turn.SLIGHT_LEFT
    "KEEP_RIGHT", "SLIGHT_RIGHT", "EXIT_RIGHT" -> Turn.SLIGHT_RIGHT
    "SHARP_LEFT" -> Turn.SHARP_LEFT
    "SHARP_RIGHT" -> Turn.SHARP_RIGHT
    "CONTINUE_STRAIGHT", "ENTER_HOV_LANE" -> Turn.STRAIGHT
    "U_TURN", "ROUNDABOUT_U", "ROUNDABOUT_EXIT_U" -> Turn.U_TURN
    "ROUNDABOUT_ENTER", "ROUNDABOUT_EXIT", "ROUNDABOUT_STRAIGHT", "ROUNDABOUT_EXIT_STRAIGHT" -> Turn.ROUNDABOUT
    "ROUNDABOUT_RIGHT", "ROUNDABOUT_EXIT_RIGHT" -> Turn.ROUNDABOUT_RIGHT
    "ROUNDABOUT_LEFT", "ROUNDABOUT_EXIT_LEFT" -> Turn.ROUNDABOUT_LEFT
    "APPROACHING_DESTINATION", "APPROACHING_STOP_POINT" -> Turn.ARRIVE
    else -> null
}

internal fun metres(metres: Int, locale: Locale): String = when {
    metres < 1_000 -> "$metres m"
    metres < 100_000 -> "%.1f km".format(locale, metres / 1_000f)
    else -> "${(metres / 1_000f).roundToInt()} km"
}

/** "1 h 20 min" is 80. Another app wrote it: null for more than a route can take. */
internal fun minutesOf(duration: String): Int? {
    val parts = Regex("(\\d+)\\s*(h?)", RegexOption.IGNORE_CASE).findAll(duration).toList().ifEmpty { return null }
    return parts.sumOf { (it.groupValues[1].toIntOrNull()?.toLong() ?: return null) * if (it.groupValues[2].isEmpty()) 1 else 60 }
        .takeIf { it <= LONGEST_MIN }?.toInt()
}

private const val LONGEST_MIN = 7 * 24 * 60

/**
 * The arrow of an app, whatever its colours, as the shape of what is bright in it (or dark, for one made for a light background): so
 * the way to take stays apart from the paler roads around it. In place; false when the picture is not a shape on a clear background.
 */
internal fun toShape(pixels: IntArray, width: Int): Boolean {
    val corners = listOf(0, width - 1, pixels.size - width, pixels.size - 1)
    if (corners.any { pixels[it] ushr 24 > 16 }) return false
    fun light(p: Int) = ((p shr 16 and 0xFF) * 30 + (p shr 8 and 0xFF) * 59 + (p and 0xFF) * 11) / 100
    val solid = pixels.filter { it ushr 24 > 128 }
    if (solid.isEmpty()) return false
    val dark = solid.maxOf(::light) < 128
    for (i in pixels.indices) {
        val p = pixels[i]
        val strength = if (dark) 255 - light(p) else light(p)
        pixels[i] = (p ushr 24) * (90 + strength * 165 / 255) / 255 shl 24
    }
    return true
}
