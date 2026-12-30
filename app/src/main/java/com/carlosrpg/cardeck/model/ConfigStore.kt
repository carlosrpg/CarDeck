package com.carlosrpg.cardeck.model

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import org.json.JSONException

/** The configuration in [file]. Reads and writes the disk: call it off the main thread. */
class ConfigStore(private val file: File) {
    private val bad = File(file.path + ".bad")
    private val tmp = File(file.path + ".tmp")

    /** Keeps the file as `.bad`. Set while that has not worked yet: the file is then the only copy, and [save] must not replace it. */
    private var pendingKeep: (() -> Unit)? = null

    @Synchronized
    fun load(): DeckConfig {
        pendingKeep = null
        if (!file.exists()) return DeckConfig()
        val text = try {
            file.readText()
        } catch (_: IOException) {
            return setAside()
        }
        val config = try {
            deckConfigFromJson(text)
        } catch (_: JSONException) {
            return setAside()
        }
        // Something was dropped or repaired (or the file is from another version): the next save would lose it.
        if (config.toJson() != text) keepBad { file.copyTo(bad, overwrite = true).also(::sync) }
        return config
    }

    /** The car cuts the power without notice, and the good file is replaced by the next save. */
    private fun sync(file: File) = RandomAccessFile(file, "rw").use { it.fd.sync() }

    private fun setAside(): DeckConfig {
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
}
