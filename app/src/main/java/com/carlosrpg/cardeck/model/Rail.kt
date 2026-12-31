package com.carlosrpg.cardeck.model

/** What the user can put in one of the five places of the rail that are not fixed. */
sealed interface QuickAction {
    val key: String

    companion object {
        /** Offered besides [OpenApp] with any installed app. */
        val OFFERED: List<QuickAction> = BuiltinAction.entries

        val DEFAULTS: List<QuickAction> = listOf(
            BuiltinAction.CLUSTER, BuiltinAction.FILES, BuiltinAction.ANDROID_AUTO, BuiltinAction.CARPLAY, BuiltinAction.MESSAGES,
        )

        internal fun of(key: String): QuickAction? = BuiltinAction.entries.find { it.key == key }
            ?: key.takeIf { it.startsWith(APP_PREFIX) }?.removePrefix(APP_PREFIX)?.takeIf(String::isNotBlank)?.let(::OpenApp)
    }
}

/** The names are stored in the user's file. What each does is in the shell's `Quick.kt`. */
enum class BuiltinAction : QuickAction {
    CLUSTER, FILES, ANDROID_AUTO, CARPLAY, MESSAGES, DRIVE_MODE, BATTERY_MODE, REGEN, AUTO_HOLD, RECIRCULATION, AC, VOICE, NOTIFICATIONS,
    TRIPS, HOME, BACK;

    override val key get() = name.lowercase()
}

data class OpenApp(val packageName: String) : QuickAction {
    override val key get() = "$APP_PREFIX$packageName"
}
