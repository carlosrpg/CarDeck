package com.carlosrpg.cardeck.model

import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import org.json.JSONException

/** The configuration in [file]. Reads and writes the disk: call it off the main thread. */
class ConfigStore(private val file: File) {
    private val bad = File(file.path + ".bad")
    private val tmp = File(file.path + ".tmp")

    @Synchronized
    fun load(): DeckConfig {
        val text = try {
            file.readText()
        } catch (_: FileNotFoundException) {
            return DeckConfig()
        } catch (_: IOException) {
            return setAside()
        }
        val config = try {
            deckConfigFromJson(text)
        } catch (_: JSONException) {
            return setAside()
        }
        // Something was dropped or repaired (or the file is from another version): the next save would lose it.
        if (config.toJson() != text) runCatching { file.copyTo(bad, overwrite = true) }
        return config
    }

    private fun setAside(): DeckConfig {
        runCatching { Files.move(file.toPath(), bad.toPath(), REPLACE_EXISTING) }
        return DeckConfig()
    }

    /** False: not saved, and the previous file is whole. Synced before the rename because the car cuts the power without notice. */
    @Synchronized
    fun save(config: DeckConfig): Boolean = try {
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
