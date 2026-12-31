package com.carlosrpg.cardeck.messages

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** What became of an answer. [UNSURE]: it may have gone out, so it must not be sent again without a look. */
enum class Delivery { SENT, NOT_SENT, UNSURE }

/** A conversation of WhatsApp, and the account it is with: two phones in the car may both know it. */
internal data class Address(val chat: String, val account: String)

/**
 * WhatsApp Automotive (same owner). It knows nothing of an account whose phone is not in the car, so nobody here has to check that. Its
 * messages come as notifications, like those of any other app; only an answer goes to it directly, because it then says whether the
 * answer went out.
 */
internal object WhatsApp {
    const val PACKAGE = "com.carlosrpg.whatsappauto"

    /** In its notifications: the conversation, its account, and of each message what it is. */
    const val CHAT = "$PACKAGE.CHAT"
    const val ACCOUNT = "$PACKAGE.ACCOUNT"
    const val TYPE = "$PACKAGE.TYPE"
    val VOICE = setOf("ptt", "audio")

    /** Null: nothing was sent, and the button of the notification, which belongs to one account, has to do it. */
    suspend fun send(context: Context, to: Address, text: String): Delivery? = withContext(Dispatchers.IO) {
        val app = OwnApp(context, "$PACKAGE.assistant")
        if (!isOnly(to.account, app.ask("status", "{}")?.getOrNull()?.getString("json"))) return@withContext null
        val args = JSONObject().put("chat", to.chat).put("account", to.account).put("text", text)
        val answer = app.ask("send", args.toString()) ?: return@withContext null
        answer.onFailure { Log.w("DeckWhatsApp", "send: ${it.javaClass.simpleName}") }
        delivery(answer.getOrNull()?.getString("json"))
    }

    /**
     * Whether [account] is the only one open, by the answer to "status". With another one open WhatsApp may take that for the sender: it
     * goes by the chat, and does not look at the account that it is given.
     */
    fun isOnly(account: String, status: String?): Boolean {
        val open = status?.let { runCatching { JSONObject(it) }.getOrNull() }?.optJSONArray("accounts") ?: return false
        return account.isNotEmpty() && open.length() == 1 && open.optJSONObject(0)?.optString("id") == account
    }

    /** Of the [answer] in JSON. An error that is not known to come before the sending leaves it open. */
    fun delivery(answer: String?): Delivery? {
        val json = answer?.let { runCatching { JSONObject(it) }.getOrNull() } ?: return Delivery.UNSURE
        return when {
            json.optBoolean("ok") -> Delivery.SENT
            json.optString("error") == "not_allowed" -> null
            json.optString("error") in BEFORE_SENDING -> Delivery.NOT_SENT
            else -> Delivery.UNSURE
        }
    }

    private val BEFORE_SENDING = setOf("locked", "not_linked", "not_ready", "no_chat", "no_text", "bad_args", "unknown_method")
}
