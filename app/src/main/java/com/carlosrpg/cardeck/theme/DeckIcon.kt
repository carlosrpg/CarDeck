package com.carlosrpg.cardeck.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

private const val BATTERY_SHAPE = "M4 7h12a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H4a2 2 0 0 1-2-2V9a2 2 0 0 1 2-2zM21 10v4"
private const val CLOUD_HIGH = "M7 14a4 4 0 0 1 0-8 5.5 5.5 0 0 1 10.5 1A3.5 3.5 0 0 1 17.5 14z"

/** Every icon, as 24 x 24 path data: a round line 2 wide, or [filled]. Shared with the prototype and QuickSettings. */
enum class DeckIcon(internal val path: String, private val filled: Boolean = false) {
    // Rail
    HOME("M4 11l8-7 8 7v9h-5v-6H9v6H4z"),
    BACK("M10 6l-6 6 6 6M4 12h16"),
    APPS("M5 5h4v4H5zM15 5h4v4h-4zM5 15h4v4H5zM15 15h4v4h-4z"),
    OPEN_APPS("M8 8h12v12H8zM4 16V4h12"),
    SETTINGS("M4 7h9M17 7h3M4 17h3M11 17h9M17 7a2 2 0 1 1-4 0a2 2 0 1 1 4 0M11 17a2 2 0 1 1-4 0a2 2 0 1 1 4 0"),
    CLUSTER("M3 6h18v11H3zM8 21h8M12 9l3 5-3-1.5L9 14z"),
    FILES("M3 7a2 2 0 0 1 2-2h4l2 3h8a2 2 0 0 1 2 2v7a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
    ANDROID_AUTO("M12 4L21 20H3ZM12 11l4 7H8z"),
    CARPLAY("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M10 8.5v7l6-3.5z"),
    MESSAGE("M5 5h14a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2h-7l-4 3v-3H5a2 2 0 0 1-2-2V7a2 2 0 0 1 2-2z"),
    VOICE("M12 3a3 3 0 0 0-3 3v6a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3zM5 11a7 7 0 0 0 14 0M12 18v3"),
    NOTIFICATIONS("M6 10a6 6 0 0 1 12 0c0 5 2 6.5 2 6.5H4S6 15 6 10zM10 20a2.2 2.2 0 0 0 4 0"),

    RAIL("M4 5h16v14H4zM9.5 5v14"),

    // Car modes and energy
    DRIVE_MODE("M3.5 17a8.5 8.5 0 0 1 17 0M12 17l3.6-5.6M2.5 20h19"),
    REGEN("M20 12a8 8 0 1 1-2.34-5.66M20 4v4.5h-4.5M12.5 8l-2 4h3l-2 4"),
    REGEN_LOW("M6 9l6 6 6-6"),
    REGEN_MEDIUM("M6 6l6 6 6-6M6 12l6 6 6-6"),
    REGEN_HIGH("M6 3l6 6 6-6M6 9l6 6 6-6M6 15l6 6 6-6"),
    BATTERY(BATTERY_SHAPE),
    BATTERY_MODE("$BATTERY_SHAPE M11 9l-2 3h3l-2 3"),
    BATTERY_INITIAL("M12 21.5s-6.5-6-6.5-11.2a6.5 6.5 0 1 1 13 0c0 5.2-6.5 11.2-6.5 11.2M12.9 6.6l-2.4 3.6h3l-2.4 3.6"),
    BATTERY_SMART("M9 18h6M10 21h4M12 3a6 6 0 0 0-3.6 10.8c.7.6 1.1 1.4 1.1 2.2h5c0-.8.4-1.6 1.1-2.2A6 6 0 0 0 12 3"),
    BATTERY_FORCED("M10 2.5h4M8.5 4.5h7a2 2 0 0 1 2 2v13a2 2 0 0 1-2 2h-7a2 2 0 0 1-2-2v-13a2 2 0 0 1 2-2z"),
    CHARGE("M13 3L5 14h6l-1 7 8-11h-6z"),
    FUEL("M4 21V5a2 2 0 0 1 2-2h6a2 2 0 0 1 2 2v16M3 21h12M14 9h2a2 2 0 0 1 2 2v5a1.5 1.5 0 0 0 3 0V8l-3-3M7 8h4"),
    TRIP("M6 19a2 2 0 1 1-4 0a2 2 0 1 1 4 0M22 5a2 2 0 1 1-4 0a2 2 0 1 1 4 0M6 19h9a3.5 3.5 0 0 0 0-7H9a3.5 3.5 0 0 1 0-7h9"),

    // Assistance and tyres
    AUTO_HOLD("M19 12a7 7 0 1 1-14 0a7 7 0 1 1 14 0M9.5 15l2.5-6 2.5 6M10.3 13h3.4"),
    BRAKE("M17 12a5 5 0 1 1-10 0a5 5 0 1 1 10 0M5 7a8 8 0 0 0 0 10M19 7a8 8 0 0 1 0 10M12 10v2M12 14h.01"),
    WARNING("M12 4L21 19H3ZM12 10v4M12 16.5h.01"),
    LANE("M7 20L10 4M17 20L14 4M12 13v3"),
    TYRE("M7.5 4C3 9 3 14 6 18h12c3-4 3-9-1.5-14M12 6v6M12 15h.01M8 18v3M12 18v3M16 18v3"),

    // Climate
    TEMPERATURE("M14 14.76V3.5a2 2 0 0 0-4 0v11.26a4 4 0 1 0 4 0z"),
    FAN("M3 8h10a3 3 0 1 0-3-3M3 12h15a3 3 0 1 1-3 3M3 16h7"),
    AC("M12 3v18M4.2 7.5l15.6 9M19.8 7.5l-15.6 9"),
    AUTO("M5.5 20L12 4l6.5 16M8 14.5h8"),
    ZONES("M9 7H7.5a5 5 0 0 0 0 10H9M15 7h1.5a5 5 0 0 1 0 10H15M8.5 12h7"),
    DEFROST(
        "M3.5 12.5L6 4.5c4-1.4 8-1.4 12 0l2.5 8c-5.5-1.8-11.5-1.8-17 0z" +
            "M7.5 21c-1.6-1.7 1.6-3 0-4.7M12 21c-1.6-1.7 1.6-3 0-4.7M16.5 21c-1.6-1.7 1.6-3 0-4.7",
    ),
    RECIRCULATION("M18.5 9A7 7 0 1 0 19 13.5M19 4.5V9h-4.5"),
    POWER("M12 4v8M7.6 6.6a7 7 0 1 0 8.8 0"),

    // Media
    MUSIC("M9 18V6l10-2v12M9 18a3 3 0 1 1-6 0a3 3 0 1 1 6 0M19 16a3 3 0 1 1-6 0a3 3 0 1 1 6 0"),
    VIDEO("M4 6h16v12H4zM10 9l5 3-5 3z"),
    PLAY("M8 5v14l11-7z", filled = true),
    PAUSE("M7 5h4v14H7zM13 5h4v14h-4z", filled = true),
    PREVIOUS("M6 5h2v14H6zM19 5v14L9 12z", filled = true),
    NEXT("M16 5h2v14h-2zM5 5v14l10-7z", filled = true),
    VOLUME("M4 9h4l5-4v14l-5-4H4zM16 9a4 4 0 0 1 0 6"),
    MUTE("M4 9h4l5-4v14l-5-4H4zM16 9l5 6M21 9l-5 6"),

    // Navigation
    NAVIGATE("M12 2l7 19-7-4-7 4z"),
    PIN("M12 21s-7-6.5-7-11a7 7 0 0 1 14 0c0 4.5-7 11-7 11zM14.5 10a2.5 2.5 0 1 1-5 0a2.5 2.5 0 1 1 5 0"),
    STRAIGHT("M12 20V5M7 10l5-5 5 5"),
    TURN_LEFT("M17 20v-6a4 4 0 0 0-4-4H6M10 6l-4 4 4 4"),
    TURN_RIGHT("M7 20v-6a4 4 0 0 1 4-4h7M14 6l4 4-4 4"),
    KEEP_LEFT("M15 20v-5a5 5 0 0 0-1.5-3.5L7 5M12.5 5H7v5.5"),
    KEEP_RIGHT("M9 20v-5a5 5 0 0 1 1.5-3.5L17 5M11.5 5H17v5.5"),
    SHARP_LEFT("M17 21V4L6 14M6 7.5V14h6.5"),
    SHARP_RIGHT("M7 21V4l11 10M18 7.5V14h-6.5"),
    U_TURN("M17 20V9a5 5 0 0 0-10 0v8M3.5 13.5L7 17l3.5-3.5"),
    ROUNDABOUT("M12 21v-4M16.5 12.5a4.5 4.5 0 1 1-9 0a4.5 4.5 0 1 1 9 0M12 8V3M9.5 5.5L12 3l2.5 2.5"),
    ROUNDABOUT_LEFT("M14 21v-4.5M18.5 12a4.5 4.5 0 1 1-9 0a4.5 4.5 0 1 1 9 0M9.5 12H4M6.5 9.5L4 12l2.5 2.5"),
    ROUNDABOUT_RIGHT("M10 21v-4.5M14.5 12a4.5 4.5 0 1 1-9 0a4.5 4.5 0 1 1 9 0M14.5 12H20M17.5 9.5L20 12l-2.5 2.5"),
    DESTINATION("M6 21V4M6 5h11l-2.5 4L17 13H6"),

    // Weather
    CLEAR("M16 12a4 4 0 1 1-8 0a4 4 0 1 1 8 0M12 3v2M12 19v2M3 12h2M19 12h2M5.6 5.6l1.4 1.4M17 17l1.4 1.4M5.6 18.4L7 17M17 7l1.4-1.4"),
    CLEAR_NIGHT("M20 14.5A8.5 8.5 0 1 1 9.5 4a7 7 0 0 0 10.5 10.5z"),
    PARTLY_CLOUDY("M8 20a3.5 3.5 0 0 1 0-7 5 5 0 0 1 9.5 1A3 3 0 0 1 17 20zM5.5 9.5a4 4 0 0 1 7-3M9 2v1M3 5l.8.8M2 10.5h1"),
    CLOUDY("M7 18a4 4 0 0 1 0-8 5.5 5.5 0 0 1 10.5 1A3.5 3.5 0 0 1 17.5 18z"),
    FOG("$CLOUD_HIGH M5 17.5h14M8 21h8"),
    DRIZZLE("$CLOUD_HIGH M9 17.5v1.5M15 17.5v1.5M12 20v1.5"),
    RAIN("$CLOUD_HIGH M9 17l-1.5 4M13 17l-1.5 4M17 17l-1.5 4"),
    SNOW("$CLOUD_HIGH M8 18h.01M12 18h.01M16 18h.01M10 21h.01M14 21h.01"),
    THUNDER("$CLOUD_HIGH M12.5 15.5L10 19h4l-2.5 3.5"),

    // Messages
    REPLY("M10 7L4 12l6 5v-3.5c5 0 8 1 10 4 0-6-4-9-10-9z"),
    SEND("M4 12L20 4l-5 16-4-6zM11 14L20 4"),
    PHONE("M6 3h4l2 5-3 2c1 2.5 2.5 4 5 5l2-3 5 2v4a2 2 0 0 1-2 2C11 20 4 13 4 5a2 2 0 0 1 2-2z"),

    // Controls
    PLUS("M12 5v14M5 12h14"),
    MINUS("M5 12h14"),
    CHEVRON_LEFT("M15 6l-6 6 6 6"),
    CHEVRON_RIGHT("M9 6l6 6-6 6"),
    CHEVRON_DOWN("M6 9l6 6 6-6"),
    CLOSE("M6 6l12 12M18 6L6 18"),
    CHECK("M5 12.5l5 5L19 7"),
    SEARCH("M17 10.5a6.5 6.5 0 1 1-13 0a6.5 6.5 0 1 1 13 0M15.5 15.5L21 21"),
    ENLARGE("M14 4h6v6M20 4l-7 7M10 20H4v-6M4 20l7-7"),
    RESIZE("M20 10v10H10M20 20L10 10"),
    REDUCE("M20 10h-6V4M14 10l7-7M4 14h6v6M10 14l-7 7"),
    UNDO("M9 14L4 9l5-5M4 9h10.5a5.5 5.5 0 0 1 0 11H11"),
    TURN("M4 3h8v13H4zM15 11h6v8H8v-3"),
    SWAP("M7 4L3 8l4 4M3 8h13M17 12l4 4-4 4M21 16H8"),
    EDIT("M4 20h4L19 9l-4-4L4 16zM13 7l4 4"),
    RENAME("M4 7V5h10v2M9 5v14M7 19h4M16 5c2 0 3 .6 3 2v10c0 1.4-1 2-3 2M22 5c-2 0-3 .6-3 2M22 19c-2 0-3-.6-3-2"),
    COPY("M9 9h11v11H9zM5 15H4V4h11v1"),
    DELETE("M4 7h16M9 7V4h6v3M6 7l1 13h10l1-13M10 11v5M14 11v5"),
    STAR("M12 3.5l2.6 5.4 5.9.8-4.3 4.1 1 5.9-5.2-2.8-5.2 2.8 1-5.9-4.3-4.1 5.9-.8z"),
    CLOCK("M21 12a9 9 0 1 1-18 0a9 9 0 1 1 18 0M12 7v5l3 2"),
    WIDGETS("M5 5h6v6H5zM13 5h6v6h-6zM5 13h6v6H5zM13 13h6v6h-6z"),
    BLUETOOTH("M7 7l10 10-5 4V3l5 4L7 17"),
    WIFI("M5 12.6a10 10 0 0 1 14 0M8.5 16.1a5 5 0 0 1 7 0M2 9a15 15 0 0 1 20 0M12 19.5h.01"),
    SIGNAL("M5 19v-4M10 19v-7M15 19V9M20 19V5");

    val vector: ImageVector by lazy {
        val ink = SolidColor(Color.Black)
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).addPath(
            addPathNodes(path), fill = ink.takeIf { filled }, stroke = ink.takeUnless { filled }, strokeLineWidth = 2f,
            strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
        ).build()
    }
}
