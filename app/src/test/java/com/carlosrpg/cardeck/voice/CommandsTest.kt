package com.carlosrpg.cardeck.voice

import com.carlosrpg.cardeck.shell.Page
import com.google.common.truth.Truth.assertThat
import org.junit.jupiter.api.Test

class CommandsTest {
    private val apps = listOf(
        "Waze" to "waze", "Google Maps" to "maps", "Google Play Store" to "store", "WhatsApp Automotive" to "whats", "YouTube" to "tube",
        "Rádio" to "radio", "Open Camera" to "camera",
    )
    private val layouts = listOf("Duo", "Navegar", "Viagem longa")
    private fun said(text: String) = command(text, apps, layouts)

    @Test
    fun `an app is opened by its name, in both languages`() {
        listOf("Abrir o Waze", "abre o waze, por favor", "Open Waze.", "please launch the Waze app", "waze", "vai abrir o Waze").forEach {
            assertThat(said(it)).isEqualTo(Command.Open("waze"))
        }
        assertThat(said("abre o radio")).isEqualTo(Command.Open("radio"))
        assertThat(said("open you tube")).isEqualTo(Command.Open("tube"))
        assertThat(said("abrir o whats app")).isEqualTo(Command.Open("whats"))
        assertThat(said("open open camera")).isEqualTo(Command.Open("camera"))
    }

    @Test
    fun `a part of a name needs a verb and must fit one app only`() {
        assertThat(said("abrir maps")).isEqualTo(Command.Open("maps"))
        assertThat(said("maps")).isNull()
        assertThat(said("open google")).isNull()
        // Two under one name: neither is the one that was meant.
        assertThat(command("open waze", apps + ("Waze" to "waze.beta"), layouts)).isNull()
        assertThat(said("abrir a")).isNull()
    }

    @Test
    fun `layouts by place, by name and by turn`() {
        listOf("próximo layout", "next layout", "trocar de layout", "mudar o layout", "switch layout").forEach {
            assertThat(said(it)).isEqualTo(Command.Turn(1))
        }
        assertThat(said("layout anterior")).isEqualTo(Command.Turn(-1))
        assertThat(said("previous layout")).isEqualTo(Command.Turn(-1))
        listOf("layout um", "mostrar o layout um", "layout 1", "primeiro layout").forEach {
            assertThat(said(it)).isEqualTo(Command.Show(0))
        }
        assertThat(said("segundo layout")).isEqualTo(Command.Show(1))
        assertThat(said("go to layout three")).isEqualTo(Command.Show(2))
        assertThat(said("mostrar o layout viagem longa")).isEqualTo(Command.Show(2))
        assertThat(said("Navegar")).isEqualTo(Command.Show(1))
        assertThat(said("layout cinema")).isNull()
        assertThat(command("layout 3", apps, layouts.take(2))).isNull()
    }

    @Test
    fun `pages and home`() {
        assertThat(said("mensagens")).isEqualTo(Command.Go(Page.MESSAGES))
        assertThat(said("show my messages")).isEqualTo(Command.Go(Page.MESSAGES))
        assertThat(said("Abrir as notificações")).isEqualTo(Command.Go(Page.NOTIFICATIONS))
        assertThat(said("ir para os ajustes")).isEqualTo(Command.Go(Page.SETTINGS))
        assertThat(said("painel de instrumentos")).isEqualTo(Command.Go(Page.CLUSTER))
        assertThat(said("open apps")).isEqualTo(Command.Go(Page.APPS))
        assertThat(said("show the open apps")).isEqualTo(Command.Go(Page.OPEN_APPS))
        assertThat(said("apps abertos")).isEqualTo(Command.Go(Page.OPEN_APPS))
        assertThat(said("voltar para o início")).isEqualTo(Command.Home)
        assertThat(said("go home")).isEqualTo(Command.Home)
        for (back in listOf("voltar", "volta", "back", "go back")) assertThat(said(back)).isEqualTo(Command.Back)
        assertThat(said("voltar ao layout")).isEqualTo(Command.Home)
    }

    @Test
    fun `anything else is nothing, the controls of the car included`() {
        listOf("", "por favor", "ligar o ar condicionado", "turn off emergency braking", "abrir", "qual é a minha autonomia").forEach {
            assertThat(said(it)).isNull()
        }
    }
}
