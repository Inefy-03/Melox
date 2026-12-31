package com.melox.player

import android.app.Application
import android.content.ComponentCallbacks2
import android.util.Log
import com.melox.player.data.backup.BackupRepository
import com.melox.player.data.backup.RESTORE_JOURNAL_DIRECTORY
import com.melox.player.data.lyrics.LyricReadings
import com.melox.player.data.playback.ListeningStatisticsStore
import com.melox.player.data.repository.PlaylistRepository
import com.melox.player.data.repository.LyricsRepository
import com.melox.player.data.repository.SettingsRepository
import com.melox.player.memory.FairMemoryManager
import com.melox.player.playback.PlaybackUiVisibility
import com.melox.player.ui.component.library.trimArtworkMemoryCache
import com.melox.player.ui.component.playback.trimBlurredArtworkMemoryCache
import com.melox.player.ui.locale.setAppLanguage
import com.melox.player.widget.PlaybackWidgetProvider
import com.melox.player.playback.playbackDevices
import com.melox.player.playback.selectedDevice
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

class MeloxApplication : Application() {
    internal val listeningStatistics by lazy { ListeningStatisticsStore(this) }
    internal val playlistRepository by lazy { PlaylistRepository(this) }
    internal val lyricsRepository by lazy { LyricsRepository(this) }
    internal val lyricReadings by lazy { LyricReadings { assets.open("readings/$it") } }
    internal val playbackDevice by lazy {
        playbackDevices(this).stateIn(MainScope(), SharingStarted.Eagerly, selectedDevice(this))
    }
    internal var updateHandoff: UpdateHandoff? = null
    internal var visibleHost: Any? = null
    internal val playbackUiVisibility = MutableStateFlow(PlaybackUiVisibility.BACKGROUND)
    internal val settingsRepository by lazy { SettingsRepository(this) }
    internal val backupRepository by lazy { BackupRepository(this, playlistRepository, settingsRepository) { listeningStatistics } }
    internal var checkpointListening: (() -> Unit)? = null
    internal var backupRecoveryFailed = false
        private set

    internal lateinit var fairMemoryManager: FairMemoryManager
        private set

    override fun onCreate() {
        super.onCreate()
        if (noBackupFilesDir.resolve(RESTORE_JOURNAL_DIRECTORY).isDirectory) {
            try {
                val language = runBlocking(Dispatchers.IO) { backupRepository.recoverInterruptedRestore() }
                if (language != null) {
                    setAppLanguage(this, language)
                    runBlocking { backupRepository.finishRestoreLanguage() }
                }
            } catch (failure: Exception) {
                backupRecoveryFailed = true
                Log.e("MeloxBackup", "Could not recover interrupted restore", failure)
            }
        }
        fairMemoryManager = FairMemoryManager(::trimImageCaches)
        fairMemoryManager.register(this)
        PlaybackWidgetProvider.observeArtworkPalette(this)
        PlaybackWidgetProvider.observeWidgetAppearance(this)
    }

    @Suppress("DEPRECATION")
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE,
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW -> {
                trimArtworkMemoryCache(severe = false)
                trimBlurredArtworkMemoryCache()
            }
            else -> trimImageCaches()
        }
    }

    @Suppress("DEPRECATION")
    override fun onLowMemory() {
        super.onLowMemory()
        trimImageCaches()
    }

    private fun trimImageCaches() {
        trimArtworkMemoryCache()
        trimBlurredArtworkMemoryCache()
    }
}
