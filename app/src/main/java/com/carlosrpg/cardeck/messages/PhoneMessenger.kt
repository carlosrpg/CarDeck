package com.carlosrpg.cardeck.messages

import android.content.Context
import androidx.annotation.StringRes
import com.carlosrpg.cardeck.R
import com.carlosrpg.cardeck.notifications.AlertsFeed
import com.carlosrpg.cardeck.voice.Ear
import com.carlosrpg.cardeck.voice.Said
import com.carlosrpg.cardeck.voice.Speaker

/** The real one: the notifications of the messaging apps, the car's voice and what can listen here. [tell] shows a line to the driver. */
class PhoneMessenger(
    private val context: Context, private val feed: AlertsFeed, private val ear: Ear, private val speaker: Speaker,
    private val tell: (String) -> Unit,
) : Messenger {
    override suspend fun read(chat: Chat): Boolean {
        val phrases = Phrases(
            { who, text -> context.getString(R.string.talk_says, who, text) },
            { who, group, text -> context.getString(R.string.talk_says_in, who, group, text) },
            context.getString(R.string.talk_voice_message),
        )
        val said = speaker.say(chat.spoken(phrases))
        said.problem?.let(::tell)
        return said == Said.READ
    }

    override suspend fun dictate(): String? {
        val heard = ear.listen()
        heard.problem?.let(::tell)
        return heard.text
    }

    override suspend fun send(chat: String, text: String): Delivery =
        deliver(feed.whatsApp(chat), { WhatsApp.send(context, it, text) }) { feed.reply(chat, text) }

    override fun lost(delivery: Delivery, gone: Boolean) = tell(
        when {
            delivery == Delivery.UNSURE -> R.string.talk_unsure
            gone -> R.string.talk_not_sent
            else -> R.string.talk_send_again
        },
    )

    override fun markRead(chat: String) = feed.markRead(chat)

    private fun tell(@StringRes text: Int) = tell(context.getString(text))
}

/**
 * [directly] to WhatsApp when the conversation has an [address] there, else, or when nothing was asked there, by the [button] of its
 * notification. Never both: once it may have gone out, the button is left alone.
 */
internal suspend fun deliver(address: Address?, directly: suspend (Address) -> Delivery?, button: () -> Boolean): Delivery =
    address?.let { directly(it) } ?: if (button()) Delivery.SENT else Delivery.NOT_SENT
