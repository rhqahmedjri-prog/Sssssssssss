package com.ahmed.majra

import android.app.Application
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import androidx.room.Room
import com.ahmed.majra.data.AppDatabase
import com.ahmed.majra.data.DownloadRepository
import com.ahmed.majra.data.Migrations
import com.ahmed.majra.data.Settings
import com.ahmed.majra.download.NetworkMonitor
import com.ahmed.majra.download.Notifier
import com.ahmed.majra.download.QueueManager
import com.ahmed.majra.engine.YtDlpEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Manual dependency container (simple and reliable; no DI framework needed for this app). */
class MajraApp : Application() {
    lateinit var settings: Settings
        private set
    lateinit var repo: DownloadRepository
        private set
    lateinit var engine: YtDlpEngine
        private set
    lateinit var notifier: Notifier
        private set
    lateinit var network: NetworkMonitor
        private set
    lateinit var queue: QueueManager
        private set

    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        settings = Settings(this)
        applyThemeAndLanguage()

        val db = Room.databaseBuilder(this, AppDatabase::class.java, "majra.db")
            .addMigrations(*Migrations.ALL)
            .build()
        repo = DownloadRepository(db)

        notifier = Notifier(this, settings)
        notifier.ensureChannels()
        network = NetworkMonitor(this).also { it.start() }
        engine = YtDlpEngine(this, settings)
        queue = QueueManager(this, repo, engine, settings, notifier, network)

        engine.warmUp() // keep yt-dlp / ffmpeg initialised in the background
        appScope.launch {
            queue.recover()
            autoUpdateEngine()
        }
    }

    private suspend fun autoUpdateEngine() {
        val sixHours = 6 * 60 * 60 * 1000L
        if (System.currentTimeMillis() - settings.lastEngineCheck < sixHours) return
        try {
            engine.ensureReady()
            engine.update()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            // Offline or engine not ready: try again at the next launch.
        }
    }

    private fun applyThemeAndLanguage() {
        AppCompatDelegate.setDefaultNightMode(
            when (settings.value.theme) {
                "light" -> AppCompatDelegate.MODE_NIGHT_NO
                "dark" -> AppCompatDelegate.MODE_NIGHT_YES
                else -> AppCompatDelegate.MODE_NIGHT_FOLLOW_SYSTEM
            }
        )
        // Arabic is the default language. Set it once; afterwards AppCompat remembers the user's choice.
        if (!settings.languageInitialized) {
            AppCompatDelegate.setApplicationLocales(LocaleListCompat.forLanguageTags(settings.value.language))
            settings.languageInitialized = true
        }
    }
}
