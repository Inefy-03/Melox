package com.melox.player.ui.viewmodel

import android.app.Application
import android.content.Context
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.melox.player.BuildConfig
import com.melox.player.data.update.*
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONObject

internal enum class UpdateStep { IDLE, CHECKING, CURRENT, AVAILABLE, DOWNLOADING, VERIFYING, READY, CHECK_FAILED, DOWNLOAD_FAILED, INVALID }

internal data class UpdateState(
    val automatic: Boolean,
    val reminders: Boolean,
    val beta: Boolean,
    val release: UpdateRelease?,
    val step: UpdateStep = if (release == null) UpdateStep.IDLE else UpdateStep.AVAILABLE,
    val progress: Int = 0,
    val prompt: Boolean = false,
    val refreshFailed: Boolean = false,
    val currentNotes: String? = null,
) {
    val busy get() = step == UpdateStep.DOWNLOADING || step == UpdateStep.VERIFYING || step == UpdateStep.CHECKING
}

internal class UpdateViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("updates", Context.MODE_PRIVATE)
    private val repository = UpdateRepository(app)
    private val initialBeta = prefs.getBoolean("beta", false)
    private val mutable = MutableStateFlow(UpdateState(
        prefs.getBoolean("automatic", true), prefs.getBoolean("reminders", true), initialBeta, readRelease(),
        currentNotes = prefs.getString("currentNotes", null)?.takeIf {
            it.isNotBlank() && prefs.getString("checkedVersion", null) == BuildConfig.VERSION_NAME
        },
    ))
    val state = mutable.asStateFlow()
    private var download: Job? = null

    private val cleanup = viewModelScope.launch(Dispatchers.IO) { repository.clean(state.value.release) }

    private fun readRelease(): UpdateRelease? = runCatching {
        val json = JSONObject(prefs.getString("release", null) ?: return null)
        val tag = json.getString("tag")
        val beta = json.getBoolean("beta")
        val version = eligibleVersion(tag, beta, initialBeta) ?: return null
        if (version <= UpdateVersion.parse(BuildConfig.VERSION_NAME)!!) return null
        UpdateRelease(tag, json.getString("name"), json.getString("notes"), json.getString("date"),
            json.getLong("size"), json.getString("digest"), beta).takeIf { it.matchesAsset() }
    }.getOrNull()

    fun setAutomatic(enabled: Boolean) {
        prefs.edit { putBoolean("automatic", enabled) }
        mutable.update { it.copy(automatic = enabled) }
    }

    fun setReminders(enabled: Boolean) {
        prefs.edit { putBoolean("reminders", enabled) }
        mutable.update { it.copy(reminders = enabled) }
    }

    fun setBeta(enabled: Boolean) {
        if (state.value.busy) return
        prefs.edit {
            putBoolean("beta", enabled)
            remove("release")
            remove("checked")
            remove("checkedAt")
        }
        mutable.update { it.copy(beta = enabled, release = null, step = UpdateStep.IDLE) }
        check()
    }

    fun dismiss(ignore: Boolean = false) {
        if (ignore) prefs.edit { putString("ignored", state.value.release?.tag) }
        mutable.update { it.copy(prompt = false) }
    }

    fun openPage() {
        dismiss()
        val before = state.value
        if (before.busy) return
        if (before.step == UpdateStep.READY && before.release != null) {
            if (repository.apk(before.release).isFile) return
            mutable.update { it.copy(step = UpdateStep.AVAILABLE) }
        }
        val lastCheck = prefs.getLong("checkedAt", 0L)
        val age = System.currentTimeMillis() - lastCheck
        if (prefs.getString("checkedVersion", null) == BuildConfig.VERSION_NAME &&
            age in 0L until TimeUnit.MINUTES.toMillis(10) && before.step != UpdateStep.CHECK_FAILED
        ) {
            if (before.release == null && (prefs.contains("release") || !prefs.contains("currentNotes"))) {
                check()
            } else if (before.release == null) {
                mutable.update { it.copy(step = UpdateStep.CURRENT) }
            } else if (!BuildConfig.DEBUG) {
                viewModelScope.launch {
                    cleanup.join()
                    val cached = repository.cached(before.release)
                    mutable.update {
                        if (cached && !it.busy && it.release == before.release) it.copy(step = UpdateStep.READY) else it
                    }
                }
            }
            return
        }
        check()
    }

    fun check(automatic: Boolean = false) {
        val before = state.value
        if (before.busy) return
        val today = LocalDate.now().toString()
        val sameBuild = prefs.getString("checkedVersion", null) == BuildConfig.VERSION_NAME
        if (automatic && (!before.automatic || (sameBuild && prefs.getString("checked", null) == today))) return
        mutable.update { it.copy(step = UpdateStep.CHECKING, prompt = false, refreshFailed = false) }
        viewModelScope.launch {
            try {
                cleanup.join()
                val result = repository.check(before.beta)
                val release = result.available
                val currentNotes = result.currentNotes ?: before.currentNotes
                val cached = release != null && repository.cached(release)
                withContext(Dispatchers.IO) { repository.clean(release) }
                val json = release?.let {
                    JSONObject().put("tag", it.tag).put("name", it.name).put("notes", it.notes)
                        .put("date", it.date).put("size", it.size).put("digest", it.digest).put("beta", it.prerelease)
                }
                prefs.edit {
                    putString("checked", today)
                    putString("checkedVersion", BuildConfig.VERSION_NAME)
                    putLong("checkedAt", System.currentTimeMillis())
                    putString("release", json?.toString())
                    putString("currentNotes", currentNotes.orEmpty())
                }
                val step = when {
                    release == null -> UpdateStep.CURRENT
                    cached -> UpdateStep.READY
                    else -> UpdateStep.AVAILABLE
                }
                mutable.update {
                    it.copy(release = release, step = step, currentNotes = currentNotes, prompt = automatic && it.automatic && it.reminders &&
                        release != null && release.tag != prefs.getString("ignored", null))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                val fallback = when {
                    before.step == UpdateStep.READY -> UpdateStep.READY
                    before.release != null -> UpdateStep.AVAILABLE
                    else -> UpdateStep.CHECK_FAILED
                }
                mutable.update { it.copy(step = fallback, refreshFailed = before.release != null) }
            }
        }
    }

    fun download() {
        val release = state.value.release ?: return
        if (state.value.busy || BuildConfig.DEBUG) return
        mutable.update { it.copy(step = UpdateStep.DOWNLOADING, progress = 0, refreshFailed = false) }
        download = viewModelScope.launch {
            try {
                cleanup.join()
                if (!repository.cached(release)) {
                    repository.download(release) { percent ->
                        mutable.update { it.copy(progress = percent, step = if (percent == 100) UpdateStep.VERIFYING else UpdateStep.DOWNLOADING) }
                    }
                }
                mutable.update { it.copy(step = UpdateStep.READY) }
            } catch (e: CancellationException) {
                mutable.update { it.copy(step = UpdateStep.AVAILABLE) }
                throw e
            } catch (e: Exception) {
                mutable.update { it.copy(step = if (e is InvalidUpdate) UpdateStep.INVALID else UpdateStep.DOWNLOAD_FAILED) }
            }
        }
    }

    fun cancelDownload() { download?.cancel() }

    suspend fun verifiedApk(): java.io.File? {
        val release = state.value.release ?: return null
        if (state.value.step != UpdateStep.READY || BuildConfig.DEBUG) return null
        mutable.update { it.copy(step = UpdateStep.VERIFYING) }
        try {
            if (repository.cached(release)) return repository.apk(release)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            // The cached file may have been removed.
        } finally {
            mutable.update { it.copy(step = UpdateStep.READY) }
        }
        mutable.update { it.copy(step = UpdateStep.INVALID) }
        return null
    }
}
