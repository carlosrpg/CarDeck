package com.carlosrpg.cardeck.nav

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import java.util.Locale
import org.junit.jupiter.api.Test

class RouteTest {
    private fun read(title: String?, text: String?, sub: String? = null) = routeText(listOf(title, text), sub)

    @Test
    fun `Waze gives the distance, the road and the rest of the trip`() {
        assertThat(read("350 m", "Avenida Paulista", "12 min · 6.8 km"))
            .isEqualTo(RouteText("350 m", "Avenida Paulista", duration = "12 min", remaining = "6.8 km"))
        assertThat(read("1.2 km", "Turn right", null)).isEqualTo(RouteText("1.2 km", "Turn right", Turn.RIGHT))
    }

    @Test
    fun `Google Maps gives the destination and the arrival, in both languages`() {
        assertThat(read("Rua Augusta", "Aeroporto Internacional - Chegada: 05:11 -3 GMT"))
            .isEqualTo(RouteText(street = "Rua Augusta", arrival = "05:11"))
        assertThat(read("Rua Augusta · Arrival 5:40 PM", null)).isEqualTo(RouteText(arrival = "5:40 PM"))
        assertThat(read("200 m", "Vire à direita na Rua Augusta", "12 min · 6,8 km · 20:26 ETA"))
            .isEqualTo(RouteText("200 m", "Rua Augusta", Turn.RIGHT, "20:26", "12 min", "6,8 km"))
        assertThat(read("200 ft · Turn left onto Main St", "1 hr 5 min · 40 mi"))
            .isEqualTo(RouteText("200 ft", "Main St", Turn.LEFT, duration = "1 hr 5 min", remaining = "40 mi"))
    }

    @Test
    fun `the distance can be inside the instruction`() {
        assertThat(read("Em 350 m, vire à esquerda na Rua Direita", null)).isEqualTo(RouteText("350 m", "Rua Direita", Turn.LEFT))
        assertThat(read("In 0.5 mi, keep right", null)).isEqualTo(RouteText("0.5 mi", "keep right", Turn.SLIGHT_RIGHT))
    }

    @Test
    fun `nothing is made up from empty or foreign text`() {
        assertThat(read(null, null)).isEqualTo(RouteText())
        assertThat(read("", " · ")).isEqualTo(RouteText())
        assertThat(read("Rua 25 de Março", null)).isEqualTo(RouteText(street = "Rua 25 de Março"))
        assertThat(read("BR-116", "Km 5 - Centro")).isEqualTo(RouteText(street = "BR-116 - Km 5 - Centro"))
    }

    @Test
    fun `the turn comes from an instruction, never from a street's name`() {
        val turns = mapOf(
            "Vire à direita" to Turn.RIGHT, "Turn left onto Main St" to Turn.LEFT, "Mantenha-se à esquerda" to Turn.SLIGHT_LEFT,
            "Keep right at the fork" to Turn.SLIGHT_RIGHT, "Faça uma curva acentuada à direita" to Turn.SHARP_RIGHT,
            "Take a sharp left" to Turn.SHARP_LEFT, "Faça o retorno" to Turn.U_TURN, "Make a U-turn" to Turn.U_TURN,
            "Na rotatória, pegue a 2ª saída" to Turn.ROUNDABOUT, "At the roundabout, take the 2nd exit" to Turn.ROUNDABOUT,
            "Continue em frente" to Turn.STRAIGHT, "Head north" to Turn.STRAIGHT, "Você chegou" to Turn.ARRIVE,
            "Pegue a saída à direita" to Turn.SLIGHT_RIGHT, "Saia à direita" to Turn.SLIGHT_RIGHT,
            "Rua Direita" to null, "Left Bank Road" to null, "Avenida do Retorno" to null, "Rotatória das Águas" to null,
        )
        turns.forEach { (text, turn) -> assertWithMessage(text).that(turnIn(text)).isEqualTo(turn) }
    }

    @Test
    fun `the names of the patched Waze`() {
        assertThat(turnNamed("PREPARE_TURN_LEFT")).isEqualTo(Turn.LEFT)
        assertThat(turnNamed("EXIT_RIGHT")).isEqualTo(Turn.SLIGHT_RIGHT)
        assertThat(turnNamed("ROUNDABOUT_EXIT_LEFT")).isEqualTo(Turn.ROUNDABOUT_LEFT)
        assertThat(turnNamed("SOMETHING_NEW")).isNull()
        assertThat(turnNamed(null)).isNull()
    }

    @Test
    fun `metres and minutes`() {
        val pt = Locale.forLanguageTag("pt-BR")
        assertThat(listOf(80, 1_240, 123_400).map { metres(it, pt) }).containsExactly("80 m", "1,2 km", "123 km").inOrder()
        assertThat(listOf("12 min", "1 h 5 min", "2 hr", "1 hora e 20 minutos").map(::minutesOf)).containsExactly(12, 65, 120, 80).inOrder()
        assertThat(minutesOf("soon")).isNull()
        assertThat(listOf("99999999999 min", "2147483647 h", "1 h 99999999999 min", "99999 min").mapNotNull(::minutesOf)).isEmpty()
        val absurd = routeText(listOf("99999999999999999999 m", "Rua ${"9".repeat(400)}"), "99999999999 min · 99999999999999 km")
        assertThat(absurd.duration).isEqualTo("99999999999 min")
        assertThat(absurd.distance).isEqualTo("99999999999999999999 m")
    }

    @Test
    fun `an arrow becomes a shape, brightest where the way goes`() {
        val white = 0xFFFFFFFF.toInt()
        val grey = 0xFF777777.toInt()
        val pixels = intArrayOf(0, 0, 0, white, grey, 0, 0, 0, 0)
        assertThat(toShape(pixels, 3)).isTrue()
        assertThat(pixels[3] ushr 24).isEqualTo(255)
        assertThat(pixels[4] ushr 24).isIn(120..200)
        assertThat(pixels[0]).isEqualTo(0)
        // Black on nothing, for a light background.
        val black = intArrayOf(0, 0, 0, 0, 0xFF000000.toInt(), 0, 0, 0, 0)
        assertThat(toShape(black, 3)).isTrue()
        assertThat(black[4] ushr 24).isEqualTo(255)
        // A photo, or nothing at all.
        assertThat(toShape(IntArray(9) { white }, 3)).isFalse()
        assertThat(toShape(IntArray(9), 3)).isFalse()
    }
}
