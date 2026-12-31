package com.carlosrpg.cardeck.model

/** The five buttons that are always on the rail, in order. */
enum class FixedButton { HOME, BACK, APPS, OPEN_APPS, SETTINGS }

/** What the user can put in one of the other five. */
sealed interface QuickAction {
    val key: String

    companion object {
        /** Offered besides [OpenApp] with any installed app. */
        val OFFERED: List<QuickAction> = BuiltinAction.entries.filter { it.works }

        /** The prototype's are Cluster, Files, Android Auto, CarPlay and Messages: put the first and the last back when they work. */
        val DEFAULTS: List<QuickAction> = listOf(
            BuiltinAction.AC, BuiltinAction.FILES, BuiltinAction.ANDROID_AUTO, BuiltinAction.CARPLAY, BuiltinAction.RECIRCULATION,
        )

        internal fun of(key: String): QuickAction? = BuiltinAction.entries.find { it.key == key && it.works }
            ?: key.takeIf { it.startsWith(APP_PREFIX) }?.removePrefix(APP_PREFIX)?.takeIf(String::isNotBlank)?.let(::OpenApp)
    }
}

/**
 * The names are stored in the user's file. [works] false: its feature does not exist yet, so it is neither offered nor kept on the rail.
 * To add one: its part in the shell's `Quick.kt`, then drop the flag here.
 */
enum class BuiltinAction(val works: Boolean = true) : QuickAction {
    CLUSTER(works = false), FILES, ANDROID_AUTO, CARPLAY, MESSAGES(works = false), DRIVE_MODE, BATTERY_MODE, REGEN, AUTO_HOLD,
    RECIRCULATION, AC, VOICE(works = false), NOTIFICATIONS(works = false);

    override val key get() = name.lowercase()
}

data class OpenApp(val packageName: String) : QuickAction {
    override val key get() = "$APP_PREFIX$packageName"
}
