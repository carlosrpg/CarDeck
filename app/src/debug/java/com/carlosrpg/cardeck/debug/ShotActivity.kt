package com.carlosrpg.cardeck.debug

import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.carlosrpg.cardeck.model.Skin
import com.carlosrpg.cardeck.shell.DeckService
import com.carlosrpg.cardeck.shell.lab.GalleryPart
import com.carlosrpg.cardeck.shell.lab.Start
import com.carlosrpg.cardeck.theme.DeckTheme
import com.carlosrpg.cardeck.theme.Wallpaper
import java.util.Locale

/** One place of the gallery, without its own header, for pictures by adb: every start with other extras shows another. */
class ShotActivity : ComponentActivity() {
    private var shown by mutableStateOf<Intent?>(null)

    override fun attachBaseContext(base: Context) {
        // Some texts go by the process's own language, not by the context's.
        val language = lang?.let(Locale::forLanguageTag) ?: return super.attachBaseContext(base)
        Locale.setDefault(language)
        super.attachBaseContext(base.createConfigurationContext(Configuration(base.resources.configuration).apply { setLocale(language) }))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        take(intent)
        setContent {
            val it = shown ?: return@setContent
            val screen = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
            CompositionLocalProvider(LocalDensity provides Density(minOf(screen.width(), screen.height()) / 900f, 1f)) {
                DeckTheme(Skin.entries[it.getIntExtra("skin", 0)], !it.getBooleanExtra("light", false)) {
                    Wallpaper()
                    key(it) {
                        Box(Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
                            GalleryPart(
                                it.getIntExtra("part", 4),
                                Start(
                                    it.getIntExtra("page", 0), it.getIntExtra("content", 0), it.getBooleanExtra("moving", false),
                                    it.getBooleanExtra("right", false), it.getIntExtra("item", 0),
                                ),
                            )
                        }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        take(intent)
    }

    private fun take(intent: Intent) {
        val before = lang
        lang = intent.getStringExtra("lang") ?: "pt-BR"
        if (lang != before) recreate() else shown = intent
    }

    override fun onStart() {
        super.onStart()
        DeckService.ownPage.value = true
    }

    override fun onStop() {
        DeckService.ownPage.value = false
        super.onStop()
    }

    private companion object {
        var lang: String? = null
    }
}
