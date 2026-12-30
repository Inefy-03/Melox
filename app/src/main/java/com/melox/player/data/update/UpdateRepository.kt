package com.melox.player.data.update

import android.content.Context
import android.content.pm.PackageManager
import com.melox.player.BuildConfig
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.zip.ZipFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

internal class UpdateRepository(private val context: Context) {
    private val folder = File(context.cacheDir, "updates")
    private val current = requireNotNull(UpdateVersion.parse(BuildConfig.VERSION_NAME))

    suspend fun check(includeBeta: Boolean): UpdateCheck = withContext(Dispatchers.IO) {
        val best = withTimeoutOrNull(10_000L) {
            fetchUpdateRelease(
                includeBeta,
                fetch = { url -> parseReleases(UpdateHttp.text(url), includeBeta) },
                website = {
                    readReleasePage(UpdateHttp.text(RELEASES_URL), includeBeta, { tag ->
                        UpdateHttp.text("$RELEASES_URL/expanded_assets/$tag")
                    })
                },
            )
        } ?: throw IOException("Update check timed out")
        val result = best.compareWithInstalled(current)
        if (result.available != null || result.currentNotes != null) return@withContext result
        result.copy(currentNotes = withTimeoutOrNull(4_000L) { installedReleaseNotes() })
    }

    private suspend fun installedReleaseNotes(): String? {
        val tag = BuildConfig.VERSION_NAME.removeSuffix("-debug").replace(Regex("-\\d{10}$"), "")
        for (candidate in listOf(tag, "v${tag.removePrefix("v")}").distinct()) {
            try {
                val release = JSONObject(UpdateHttp.text("$RELEASES_API/tags/$candidate"))
                if (!release.optBoolean("draft") && UpdateVersion.parse(release.optString("tag_name")) == current) {
                    return release.optString("body", "").take(16_384).takeIf(String::isNotBlank)
                }
            } catch (_: IOException) {
                currentCoroutineContext().ensureActive()
            } catch (_: JSONException) {
                // Missing release notes do not change the result of the update check.
            }
        }
        return null
    }

    private fun parseReleases(body: String, includeBeta: Boolean): UpdateRelease {
        val releases = try {
            if (includeBeta) JSONArray(body) else JSONArray().put(JSONObject(body))
        } catch (failure: JSONException) {
            throw IOException("Invalid release metadata", failure)
        }
        val candidates = mutableListOf<UpdateRelease>()
        for (i in 0 until releases.length()) {
            val item = releases.optJSONObject(i) ?: continue
            if (item.optBoolean("draft")) continue
            val tag = item.optString("tag_name")
            val beta = item.optBoolean("prerelease")
            val version = eligibleVersion(tag, beta, includeBeta) ?: continue
            val assets = item.optJSONArray("assets") ?: continue
            for (j in 0 until assets.length()) {
                val asset = assets.optJSONObject(j) ?: continue
                val candidate = UpdateRelease(
                    tag, asset.optString("name"), item.optString("body").take(16_384),
                    item.optString("published_at").take(10), asset.optLong("size"),
                    asset.optString("digest").removePrefix("sha256:"), beta || version.stage < 3,
                )
                if (candidate.matchesAsset() && asset.optString("browser_download_url") == candidate.url) {
                    candidates.add(candidate)
                }
            }
        }
        return candidates.maxByOrNull { UpdateVersion.parse(it.tag)!! } ?: throw IOException("No compatible APK")
    }

    fun apk(release: UpdateRelease) = File(folder, "${release.digest}.apk")

    suspend fun cached(release: UpdateRelease): Boolean = withContext(Dispatchers.IO) {
        val file = apk(release)
        if (!file.isFile) return@withContext false
        val valid = try {
            verify(file, release)
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
            false
        }
        if (!valid) file.delete()
        valid
    }

    suspend fun download(release: UpdateRelease, progress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        check(release.matchesAsset() && UpdateVersion.parse(release.tag)!! > current)
        folder.mkdirs()
        val part = File.createTempFile("download-", ".part.apk", folder)
        try {
            try {
                transfer(release.url, part, release.size, progress)
            } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                if (failure is LocalWriteFailure || failure is InvalidUpdate) throw failure
                progress(0)
                transfer(APK_MIRROR + release.url, part, release.size, progress)
            }
            progress(100)
            if (!verify(part, release)) throw InvalidUpdate()
            currentCoroutineContext().ensureActive()
            check(part.renameTo(apk(release)))
            clean(release)
        } finally {
            part.delete()
        }
    }

    private suspend fun transfer(address: String, part: File, expected: Long, progress: (Int) -> Unit) {
        val jobContext = currentCoroutineContext()
        UpdateHttp.request(address, apk = true) { response ->
            val total = expected.takeIf { it > 0 } ?: response.body.contentLength()
            if (total > MAX_APK_SIZE) throw InvalidUpdate()
            val input = response.body.byteStream()
            var received = 0L
            var lastPercent = -1
            val buffer = ByteArray(65536)
            val output = try {
                part.outputStream()
            } catch (failure: IOException) {
                throw LocalWriteFailure(failure)
            }
            output.use {
                while (true) {
                    jobContext.ensureActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    received += count
                    if (received > MAX_APK_SIZE || total > 0 && received > total) throw InvalidUpdate()
                    try {
                        it.write(buffer, 0, count)
                    } catch (failure: IOException) {
                        throw LocalWriteFailure(failure)
                    }
                    if (total > 0) {
                        val percent = (received * 100 / total).toInt()
                        if (percent != lastPercent) progress(percent)
                        lastPercent = percent
                    }
                }
                if (total > 0 && received != total) throw IOException("Incomplete download")
                try {
                    it.fd.sync()
                } catch (failure: IOException) {
                    throw LocalWriteFailure(failure)
                }
            }
        }
    }

    fun clean(keep: UpdateRelease?) {
        val target = keep?.let(::apk)
        val legacy = File(context.filesDir, "updates")
        if (legacy.isDirectory) {
            if (target != null && !target.exists()) {
                folder.mkdirs()
                File(legacy, target.name).renameTo(target)
            }
            legacy.listFiles()?.filter { it.extension == "apk" }?.forEach { it.delete() }
            legacy.delete()
        }
        folder.listFiles()?.filter { it != target && it.extension == "apk" }
            ?.forEach { it.delete() }
    }

    private suspend fun verify(file: File, release: UpdateRelease): Boolean {
        if (file.length() !in 1..MAX_APK_SIZE || release.size > 0 && file.length() != release.size) return false
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(65536)
            while (true) {
                currentCoroutineContext().ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                digest.update(buffer, 0, n)
            }
        }
        if (!digest.digest().toHexString().equals(release.digest, ignoreCase = true)) return false
        val compatible = ZipFile(file).use { zip ->
            zip.entries().asSequence().any { it.name.startsWith("lib/arm64-v8a/") && it.name.endsWith(".so") }
        }
        if (!compatible) return false
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES
        val archive = pm.getPackageArchiveInfo(file.path, flags) ?: return false
        val installed = pm.getPackageInfo(context.packageName, flags)
        val signers = installed.signingInfo?.apkContentsSigners?.toSet().orEmpty()
        return archive.packageName == context.packageName &&
            archive.applicationInfo?.minSdkVersion?.let { it <= android.os.Build.VERSION.SDK_INT } == true &&
            archive.longVersionCode > installed.longVersionCode &&
            UpdateVersion.parse(archive.versionName.orEmpty()) == UpdateVersion.parse(release.tag) &&
            signers.isNotEmpty() && archive.signingInfo?.apkContentsSigners?.toSet() == signers
    }
}

private class LocalWriteFailure(cause: IOException) : IOException(cause)

internal class InvalidUpdate : IOException("Invalid update package")
