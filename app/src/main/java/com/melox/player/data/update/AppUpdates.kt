package com.melox.player.data.update

import android.content.Context
import com.melox.player.BuildConfig
import com.melox.player.R
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle
import java.util.Locale

internal data class UpdateAsset(val name: String, val url: String)
internal data class AppRelease(val tag: String, val notes: String, val asset: UpdateAsset?, val version: LocalDateTime?)
internal data class UpdateDownload(
    val tag: String,
    val progress: Float? = null,
    val downloading: Boolean = false,
    val file: File? = null,
)

internal fun AppRelease.isNewerThan(installed: String): Boolean =
    isNewerBuild(version, tag, installed)

internal class AppUpdates(private val context: Context) {
    private val assetsByTag = mutableMapOf<String, UpdateAsset>()
    private val checkCache = context.getSharedPreferences("app_update_check_cache", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val mutableDownload = MutableStateFlow<UpdateDownload?>(null)
    val downloadState: StateFlow<UpdateDownload?> = mutableDownload.asStateFlow()
    var onDownloadFinished: (() -> Unit)? = null
    var onDownloadFailed: ((String) -> Unit)? = null

    fun startDownload(release: AppRelease): Boolean {
        if (mutableDownload.value?.downloading == true) return false
        mutableDownload.value = UpdateDownload(tag = release.tag, downloading = true)
        scope.launch {
            try {
                val file = download(release) { fraction ->
                    mutableDownload.value = UpdateDownload(
                        tag = release.tag,
                        progress = fraction,
                        downloading = true,
                    )
                }
                val previous = mutableDownload.value?.file
                if (previous != file) previous?.delete()
                mutableDownload.value = UpdateDownload(tag = release.tag, progress = 1f, file = file)
                onDownloadFinished?.invoke()
            } catch (_: UpdateAssetUnavailable) {
                mutableDownload.value = null
                onDownloadFailed?.invoke(context.getString(R.string.about_update_apk_pending))
            } catch (error: Exception) {
                mutableDownload.value = null
                val detail = error.message ?: error.javaClass.simpleName
                onDownloadFailed?.invoke(context.getString(R.string.about_update_download_failed, detail))
            }
        }
        return true
    }

    fun claimAutomaticCheck(date: LocalDate): Boolean = synchronized(checkCache) {
        val key = date.toString()
        if (checkCache.getString("automatic_check_date", null) == key) {
            false
        } else {
            checkCache.edit().putString("automatic_check_date", key).apply()
            true
        }
    }

    fun cachedUpdateAvailable(date: LocalDate): Boolean =
        checkCache.getString("available_for", null) == availabilityKey(date)

    fun cacheAvailability(date: LocalDate, available: Boolean) {
        checkCache.edit().putString("available_for", if (available) availabilityKey(date) else null).apply()
    }

    private fun availabilityKey(date: LocalDate): String = "$date/${BuildConfig.VERSION_NAME}"

    suspend fun check(): AppRelease? = withContext(Dispatchers.IO) {
        JSONArray(request("$RELEASES?per_page=1"))
            .optJSONObject(0)?.takeUnless { it.optBoolean("draft") }?.toRelease()
    }

    suspend fun download(release: AppRelease, onProgress: suspend (Float?) -> Unit): File =
        withContext(Dispatchers.IO) {
            val asset = assetsByTag[release.tag] ?: run {
                val tag = android.net.Uri.encode(release.tag)
                val updated = JSONObject(request("$RELEASES/tags/$tag")).toRelease()
                if (updated.tag != release.tag) throw IOException("Release tag changed")
                updated.asset ?: throw UpdateAssetUnavailable()
            }
            val apk = File(context.filesDir, "update-${release.tag}.apk")
            try {
                val connection = connect(asset.url)
                try {
                    val length = connection.getHeaderField("Content-Length")?.toLongOrNull()
                    var received = 0L
                    onProgress(if (length != null && length > 0L) 0f else null)
                    connection.inputStream.use { input ->
                        FileOutputStream(apk).use { output ->
                            val buffer = ByteArray(64 * 1024)
                            var reportedPercent = 0
                            while (true) {
                                ensureActive()
                                val count = input.read(buffer)
                                if (count < 0) break
                                output.write(buffer, 0, count)
                                received += count
                                if (length != null && length > 0L) {
                                    val percent = (received * 100 / length).toInt().coerceAtMost(100)
                                    if (percent != reportedPercent) {
                                        reportedPercent = percent
                                        onProgress(percent / 100f)
                                    }
                                }
                            }
                        }
                    }
                    if (length != null && received != length) throw IOException("Incomplete APK")
                } finally {
                    connection.disconnect()
                }
                apk
            } catch (error: Exception) {
                apk.delete()
                throw error
            }
        }

    private fun JSONObject.toRelease(): AppRelease {
        val tag = getString("tag_name")
        val firstApk = optJSONArray("assets")?.let { assets ->
            (0 until assets.length()).asSequence().mapNotNull(assets::optJSONObject)
                .firstOrNull { it.optString("name").endsWith(".apk", ignoreCase = true) }
        }
        val assetName = firstApk?.optString("name").orEmpty()
        val asset = firstApk?.takeIf { it.optString("state", "uploaded") == "uploaded" }
            ?.optString("browser_download_url")?.takeIf { it.isNotBlank() }?.let { url ->
            UpdateAsset(assetName, url)
        }
        if (asset == null) assetsByTag.remove(tag) else assetsByTag[tag] = asset
        return AppRelease(
            tag, optString("body", "").takeUnless { it == "null" }.orEmpty(), asset,
            updateVersion(assetName) ?: updateVersion(optString("name")) ?: updateVersion(tag),
        )
    }

    private fun request(url: String): String {
        val connection = connect(url)
        return try {
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }

    private fun connect(url: String): HttpURLConnection {
        val endpoint = URL(url)
        if (endpoint.protocol != "https") throw IOException("HTTPS required")
        val connection = endpoint.openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 15_000
            connection.readTimeout = 30_000
            connection.setRequestProperty("Accept-Encoding", "identity")
            connection.setRequestProperty("Accept", if (endpoint.host == "api.github.com") "application/vnd.github+json" else "application/octet-stream")
            if (connection.responseCode !in 200..299) throw IOException("HTTP ${connection.responseCode}")
            if (connection.url.protocol != "https") throw IOException("HTTPS required")
            connection
        } catch (error: Exception) {
            connection.disconnect()
            throw error
        }
    }
}

internal class UpdateAssetUnavailable : IOException()

private const val RELEASES = "https://api.github.com/repos/Inefy-03/Melox/releases"
private val versionSuffix = Regex("-(\\d{10})$")
private val versionFormat = DateTimeFormatter.ofPattern("uuMMddHHmm", Locale.ROOT).withResolverStyle(ResolverStyle.STRICT)
private val releaseTag = Regex("(?i)^v?(\\d+(?:\\.\\d+)*)(?:[-.]?(alpha|beta|rc)[.-]?(\\d*))?$")

internal fun updateVersion(name: String): LocalDateTime? {
    val suffix = versionSuffix.find(name.trim().replace(Regex("(?i)\\.apk$"), ""))?.groupValues?.get(1) ?: return null
    return runCatching { LocalDateTime.parse(suffix, versionFormat) }.getOrNull()
}

internal fun isNewerBuild(remoteTime: LocalDateTime?, remoteTag: String, installed: String): Boolean {
    val localTime = updateVersion(installed)
    if (remoteTime != null && localTime != null) return remoteTime > localTime

    fun parse(value: String) = releaseTag.matchEntire(
        value.trim().substringBefore('+').replace(versionSuffix, ""),
    )
    val remote = parse(remoteTag) ?: return false
    val local = parse(installed) ?: return false
    val remoteParts = remote.groupValues[1].split('.')
    val localParts = local.groupValues[1].split('.')
    for (index in 0 until maxOf(remoteParts.size, localParts.size)) {
        val comparison = (remoteParts.getOrNull(index)?.toLongOrNull() ?: 0L)
            .compareTo(localParts.getOrNull(index)?.toLongOrNull() ?: 0L)
        if (comparison != 0) return comparison > 0
    }
    val stages = listOf("alpha", "beta", "rc", "")
    val remoteStage = stages.indexOf(remote.groupValues[2].lowercase(Locale.ROOT))
    val localStage = stages.indexOf(local.groupValues[2].lowercase(Locale.ROOT))
    if (remoteStage != localStage) return remoteStage > localStage
    return (remote.groupValues[3].toLongOrNull() ?: 0L) > (local.groupValues[3].toLongOrNull() ?: 0L)
}
