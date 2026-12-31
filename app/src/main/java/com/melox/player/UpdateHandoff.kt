package com.melox.player

import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.melox.player.data.playback.MiniPlaybackSnapshotStore
import com.melox.player.ui.TaskNavigation
import com.melox.player.ui.viewmodel.MeloxViewModel
import com.melox.player.ui.viewmodel.UpdateViewModel
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.withContext

private const val UPDATE_WINDOW_MS = 30_000L
private const val HANDOFF_MS = 5_000L
private const val REPLACE_TASK = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK

internal fun inUpdateWindow(installed: Long, now: Long): Boolean = now - installed in 0..UPDATE_WINDOW_MS

internal fun isUpdateReplacement(
    firstInstall: Long, installed: Long, created: Long, elapsed: Long,
    launcher: Boolean, flags: Int,
): Boolean = launcher && flags and REPLACE_TASK == REPLACE_TASK && elapsed in 0..HANDOFF_MS &&
    installed > firstInstall && inUpdateWindow(installed, created)

// Normally owned by one Activity's ViewModelStore. During a system task replacement the
// outgoing and incoming activities can overlap, or the old one can be destroyed first.
internal class MainSession : ViewModelStoreOwner {
    override val viewModelStore = ViewModelStore()
    private val scope = MainScope()
    private var owners = 1
    private var startup: Deferred<MeloxViewModel>? = null
    private var playbackRequested = false

    fun updates(app: MeloxApplication): UpdateViewModel =
        ViewModelProvider(this, viewModelFactory { initializer { UpdateViewModel(app) } })[UpdateViewModel::class.java]

    suspend fun model(app: MeloxApplication): MeloxViewModel {
        startup?.let { return it.await() }
        val load = scope.async(start = CoroutineStart.UNDISPATCHED) {
            val factory = withContext(Dispatchers.IO) {
                val settings = app.settingsRepository.loadSettings()
                val snapshot = MiniPlaybackSnapshotStore(app).loadCommitted()
                val hasSavedPlaylists = app.playlistRepository.hasSavedPlaylists()
                viewModelFactory { initializer { MeloxViewModel(app, settings, snapshot, hasSavedPlaylists) } }
            }
            ViewModelProvider(this@MainSession, factory)[MeloxViewModel::class.java]
        }
        startup = load
        return load.await()
    }

    fun applyStartupPlayback(model: MeloxViewModel, allowAutoPlay: Boolean) {
        if (playbackRequested) return
        playbackRequested = true
        model.applyStartupPlayback(allowAutoPlay)
    }

    fun retain() { owners++ }

    fun release() {
        if (--owners == 0) {
            scope.cancel()
            viewModelStore.clear()
        }
    }
}

internal class MainSessionOwner : ViewModel() {
    lateinit var session: MainSession
        private set

    fun attach(incoming: MainSession?): Boolean {
        if (::session.isInitialized) return false
        session = incoming ?: MainSession()
        return true
    }

    override fun onCleared() {
        if (::session.isInitialized) session.release()
    }
}

// Main thread only. Never retain an Activity, a Compose tree, or a previous APK's classes.
internal class UpdateHandoff(
    val session: MainSession,
    val navigation: TaskNavigation?,
    val installed: Long,
) {
    val pausedAt = SystemClock.elapsedRealtime()
    private val handler = Handler(Looper.getMainLooper())
    private var expiry: Runnable? = null

    fun offer(app: MeloxApplication) {
        app.updateHandoff?.discard(app)
        session.retain()
        app.updateHandoff = this
        expiry = Runnable { discard(app) }.also { handler.postDelayed(it, HANDOFF_MS) }
    }

    fun take(app: MeloxApplication) {
        expiry?.let(handler::removeCallbacks)
        expiry = null
        app.updateHandoff = null
    }

    fun discard(app: MeloxApplication) {
        if (app.updateHandoff !== this) return
        take(app)
        session.release()
    }
}
