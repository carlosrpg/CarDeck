package com.carlosrpg.cardeck.update

import com.carlosrpg.cardeck.shell.Permissions
import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.jupiter.api.Test

class PublishedCommandsTest {
    /** The site gives the car the commands written on its page, so a missing one is a permission it never grants. */
    @Test
    fun `the site, the kit and the README have every command of the app`() {
        val shown = Permissions.entries.flatMap { it.commands(10) }
        listOf("docs/index.html", "docs/pt/index.html", "README.md").forEach { name ->
            val commands = Regex("adb shell (?:appops set|pm grant|cmd notification) [^<\n`]+").findAll(File("../$name").readText())
            assertThat(commands.map { it.value.trim() }.toSet()).containsExactlyElementsIn(shown)
        }
        val kit = Regex("'((?:appops set|pm grant|cmd notification) [^']+)'").findAll(File("../install/First-Install.ps1").readText())
        assertThat(kit.map { "adb shell " + it.groupValues[1].replace("USER", "10") }.toList()).containsExactlyElementsIn(shown)
    }
}
