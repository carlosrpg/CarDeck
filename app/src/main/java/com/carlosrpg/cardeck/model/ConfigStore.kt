package com.carlosrpg.cardeck.model

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import org.json.JSONException

/** What was wrong with the stored configuration. [lost]: nothing of it could be used. */
enum class Damage(val lost: Boolean) { UNREADABLE(true), NOT_JSON(true), IN_PART(false) }

/** The configuration in [file]. Reads and writes the disk: call it off the main thread. */
class ConfigStore(private val file: File, private val read: (File) -> String = { it.readText() }) {
    private val bad = File(file.path + ".bad")
    private val tmp = File(file.path + ".tmp")

    /** Keeps the file as `.bad`. Set while that has not worked yet: the file is then the only copy, and [save] must not replace it. */
    private var pendingKeep: (() -> Unit)? = null

    /** What the last [load] found; null: nothing wrong. */
    var damage: Damage? = null
        private set

    @Synchronized
    fun load(): DeckConfig {
        pendingKeep = null
        damage = null
        if (!file.exists()) return DeckConfig()
        // Once more after a moment: too many open files, for example, passes, and the file is good.
        val text = readOrNull() ?: run {
            Thread.sleep(AGAIN_MS)
            readOrNull() ?: return setAside(Damage.UNREADABLE)
        }
        val config = try {
            deckConfigFromJson(text)
        } catch (_: JSONException) {
            return setAside(Damage.NOT_JSON)
        }
        // Something was dropped or repaired: the next save would lose it.
        if (!config.keepsAllOf(text)) {
            damage = Damage.IN_PART
            keepBad { file.copyTo(bad, overwrite = true).also(::sync) }
        }
        return config
    }

    private fun readOrNull(): String? = try {
        read(file)
    } catch (_: IOException) {
        null
    }

    /** The car cuts the power without notice, and the good file is replaced by the next save. */
    private fun sync(file: File) = RandomAccessFile(file, "rw").use { it.fd.sync() }

    private fun setAside(why: Damage): DeckConfig {
        damage = why
        keepBad { Files.move(file.toPath(), bad.toPath(), REPLACE_EXISTING) }
        return DeckConfig()
    }

    private fun keepBad(how: () -> Unit): Boolean = try {
        if (file.exists()) how()
        pendingKeep = null
        true
    } catch (_: IOException) {
        pendingKeep = how
        false
    }

    /** False: not saved, and the previous file is whole. Synced before the rename because the car cuts the power without notice. */
    @Synchronized
    fun save(config: DeckConfig): Boolean {
        if (pendingKeep?.let(::keepBad) == false) return false
        return try {
            file.absoluteFile.parentFile?.mkdirs()
            tmp.outputStream().use {
                it.write(config.toJson().toByteArray())
                it.fd.sync()
            }
            Files.move(tmp.toPath(), file.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            true
        } catch (_: IOException) {
            false
        }
    }

    private companion object {
        const val AGAIN_MS = 300L
    }
}
