package com.carlosrpg.cardeck.shell.lab

import com.carlosrpg.cardeck.messages.Chat
import com.carlosrpg.cardeck.messages.Message
import com.carlosrpg.cardeck.messages.MessagesState
import com.carlosrpg.cardeck.notifications.Alert
import com.carlosrpg.cardeck.notifications.AlertAction
import com.carlosrpg.cardeck.notifications.AlertsState
import com.carlosrpg.cardeck.trip.RoutePoint
import com.carlosrpg.cardeck.trip.Trip
import com.carlosrpg.cardeck.trip.TripsState
import kotlin.math.cos
import kotlin.math.sin

// Invented people, messages and trips, for the simulated car and the gallery. Never in the car.

private const val MINUTE = 60_000L
private const val HOUR = 60 * MINUTE
private const val DAY = 24 * HOUR

internal const val DICTATED = "Chego em vinte minutos, pode ir pedindo o jantar"
internal val sampleVoice = "Quanto falta para carregar a bateria?" to "A bateria está em 72%. Dá para rodar 58 km no elétrico."

internal fun sampleAlerts(): AlertsState {
    val now = System.currentTimeMillis()
    return AlertsState(
        ready = true, seen = now - 40 * MINUTE,
        all = listOf(
            Alert(
                "1", "com.example.chat", "Conversas", "Ana Lima", "Você já saiu? O portão da garagem está aberto.", now - 2 * MINUTE,
                message = true, actions = listOf(AlertAction(1, "Marcar como lida")), chat = "ana",
            ),
            Alert(
                "2", "com.example.chat", "Conversas", "Família", "Bruno: trouxe o bolo?", now - 9 * MINUTE, message = true, chat = "familia",
            ),
            Alert(
                "3", "com.example.agenda", "Agenda", "Dentista às 16:30", "Rua das Palmeiras, 120. Saia até 15:55 para chegar na hora.",
                now - 25 * MINUTE, actions = listOf(AlertAction(0, "Adiar")),
            ),
            Alert(
                "4", "com.example.encomendas", "Encomendas", "Seu pedido saiu para entrega",
                "Pacote com 2 itens. O entregador passa entre 14:00 e 18:00 e pede um documento de quem recebe.", now - 3 * HOUR,
            ),
            Alert("5", "com.example.tempo", "Tempo", "Chuva a partir das 18:00", "Até 12 mm no fim da tarde.", now - 26 * HOUR),
        ),
    )
}

internal fun sampleMessages(): MessagesState {
    val now = System.currentTimeMillis()
    fun from(sender: String, text: String, ago: Long, unread: Boolean = false) = Message(sender, text, now - ago, unread = unread)
    fun mine(text: String, ago: Long) = Message("", text, now - ago, mine = true)
    return MessagesState(
        ready = true,
        chats = listOf(
            Chat(
                "ana", "Ana Lima",
                listOf(
                    from("Ana Lima", "Bom dia! Vai passar no mercado hoje?", DAY + HOUR), mine("Vou sim, na volta do trabalho", DAY),
                    from("Ana Lima", "Então traz pão e café, por favor", 3 * HOUR), mine("Combinado", 3 * HOUR - 4 * MINUTE),
                    from("Ana Lima", "Você já saiu?", 3 * MINUTE, true),
                    from("Ana Lima", "O portão da garagem está aberto.", 2 * MINUTE, true),
                ),
            ),
            Chat(
                "familia", "Família",
                listOf(
                    from("Clara", "Almoço no domingo aqui em casa, às 13:00. Quem vem confirma até sexta?", 5 * HOUR),
                    mine("Eu vou!", 4 * HOUR),
                    from("Bruno", "Trouxe o bolo?", 9 * MINUTE, true),
                ),
                group = true,
            ),
            Chat(
                "oficina", "Oficina do Bairro",
                listOf(from("Oficina do Bairro", "Os pneus chegaram. Pode vir a partir de amanhã.", 28 * HOUR)),
            ),
            Chat("carla", "Carla Menezes", listOf(Message("Carla Menezes", "", now - 2 * DAY, voice = true))),
            Chat("numero", "+55 11 5555-0142", listOf(mine("Obrigado, já recebi", 4 * DAY))),
        ),
    )
}

/** Made up, around the centre of São Paulo, and as long as the trips: they follow no street. The one without names has none. */
internal fun sampleRoutes() = sampleTrips().newest.filter { it.from != null }.associate { trip ->
    val way = trip.id.toInt() * 1.1
    val long = trip.km * .8 / 111
    trip.id to List(121) { i ->
        val f = i / 120.0
        val aside = long * (.09 * sin(f * 9) + .03 * sin(f * 31))
        RoutePoint(
            -23.5614 + long * f * sin(way) + aside * cos(way), -46.656 + (long * f * cos(way) - aside * sin(way)) * 1.09,
            engine = trip.litres != null && f > .3 && f <= .75,
        )
    }
}

internal fun sampleTrips(): TripsState {
    val now = System.currentTimeMillis()
    fun speeds(seed: Int) = List(24) { i -> if (i == 0 || i == 23) 0f else 48 + 26 * sin(i * .7f + seed) + 14 * sin(i * 1.9f + seed * 2) }
    fun trip(id: Int, ago: Long, minutes: Int, km: Double, from: String?, to: String?, kwh: Double?, litres: Double?, cost: Double?): Trip {
        val start = now - ago
        return Trip(
            "$id", start, start + minutes * MINUTE, km, (minutes * .9 * MINUTE).toLong(), from, to, kwh, litres,
            kwhPer100 = kwh?.let { it / km * 100 }, kmPerL = litres?.let { km * .45 / it }, electricKm = litres?.let { km * .55 } ?: km,
            maxKmh = 74 + id * 6 % 40, cost = cost, speeds = speeds(id),
        )
    }
    val current = trip(0, 38 * MINUTE, 38, 23.4, "Casa", null, 3.56, .48, null).copy(kwhPer100 = 15.2, kmPerL = 21.8)
    return TripsState(
        ready = true, current = current,
        trips = listOf(
            trip(1, 5 * HOUR, 22, 9.8, "Mercado", "Casa", 1.5, null, 1.4), trip(2, 7 * HOUR, 19, 9.6, "Casa", "Mercado", 1.4, null, 1.3),
            trip(3, DAY + 2 * HOUR, 41, 24.1, "Trabalho", "Casa", 3.4, .6, 6.9),
            trip(4, DAY + 11 * HOUR, 36, 23.8, "Casa", "Trabalho", 3.7, .4, 5.9),
            trip(5, 3 * DAY, 95, 118.0, "Casa", "Praia do Farol Velho", 9.8, 4.1, 34.5),
            trip(6, 12 * DAY, 14, 5.2, null, null, .8, null, null),
        ),
    )
}
