package com.carlosrpg.cardeck.update

import com.google.common.truth.Truth.assertThat
import java.io.File
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir

class UpdateTest {
    private val hash = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad" // of "abc"

    @Test
    fun `the published file is taken only when every part of it makes sense`() {
        fun json(version: String = "1.2.3", size: Any = 3, sha: String = hash) = """{"version":"$version","size":$size,"sha256":"$sha"}"""
        assertThat(parseUpdate(json())).isEqualTo(Update("1.2.3", 3, hash))
        assertThat(parseUpdate(json(sha = hash.uppercase()))).isEqualTo(Update("1.2.3", 3, hash))
        val bad = listOf(
            "", "<html>", "[]", """{"version":"1.2.3"}""", json(version = "1.2"), json(version = "../1.2.3"), json(size = 0), json(size = -1),
            json(size = 999_999_999_999), json(size = "\"many\""), json(sha = "abc"), json(sha = hash.dropLast(1) + "g"),
        )
        bad.forEach { assertThat(parseUpdate(it)).isNull() }
    }

    @Test
    fun `only a higher version is offered, whatever its suffix`() {
        assertThat(isNewer("0.1.10", "0.1.9")).isTrue()
        assertThat(isNewer("0.2.0", "0.1.99")).isTrue()
        assertThat(isNewer("1.0.0", "0.9.9-dev")).isTrue()
        assertThat(isNewer("0.1.9", "0.1.9-dev")).isFalse()
        assertThat(isNewer("0.1.8", "0.1.9")).isFalse()
        assertThat(isNewer("0.1.8", "what is this")).isFalse()
        assertThat(isNewer("0.1.1000", "0.1.8")).isFalse()
        assertThat(code("1.22.333")).isEqualTo(1_022_333)
    }

    @Test
    fun `a tap installs what is published by then`() {
        val offered = Update("0.2.1", 3, hash)
        val newer = Update("0.2.2", 4, hash)
        assertThat(toInstall(offered, newer)).isEqualTo(newer)
        // Published again under the same number.
        assertThat(toInstall(offered, offered.copy(size = 5))).isEqualTo(offered.copy(size = 5))
        // Could not be read, or an old answer from some cache.
        assertThat(toInstall(offered, null)).isEqualTo(offered)
        assertThat(toInstall(offered, Update("0.2.0", 2, hash))).isEqualTo(offered)
    }

    @Test
    fun `it looks again a day after an answer and an hour after a failure`() {
        val now = 100 * DAY_MS
        assertThat(isDue(now, 0, 0)).isTrue()
        assertThat(isDue(now, now - DAY_MS + 1, now - DAY_MS + 1)).isFalse()
        assertThat(isDue(now, now - DAY_MS, now - DAY_MS)).isTrue()
        assertThat(isDue(now, 0, now - HOUR_MS + 1)).isFalse()
        assertThat(isDue(now, 0, now - HOUR_MS)).isTrue()
        // The car's clock was wrong, in the future.
        assertThat(isDue(now, now + DAY_MS, now + DAY_MS)).isTrue()
    }

    @Test
    fun `a file counts only byte for byte`(@TempDir dir: File) {
        val file = File(dir, "update.apk")
        val update = Update("1.2.3", 3, hash)
        assertThat(update.matches(file)).isFalse()
        file.writeText("ab")
        assertThat(update.matches(file)).isFalse()
        file.writeText("abd")
        assertThat(update.matches(file)).isFalse()
        file.writeText("abc")
        assertThat(update.matches(file)).isTrue()
    }
}
