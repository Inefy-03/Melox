package com.melox.player.data.update

import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response

internal const val RELEASES_API = "https://api.github.com/repos/Inefy-03/Melox/releases"
private const val API_MIRROR = "https://gh-proxy.com/"
internal const val APK_MIRROR = "https://ghproxy.net/"

internal suspend fun fetchUpdateRelease(
    includeBeta: Boolean,
    fetch: suspend (String) -> UpdateRelease,
    website: suspend () -> UpdateRelease,
): UpdateRelease {
    val url = if (includeBeta) "$RELEASES_API?per_page=10" else "$RELEASES_API/latest"
    for (endpoint in listOf(url, API_MIRROR + url)) {
        try {
            return fetch(endpoint)
        } catch (_: IOException) {
            currentCoroutineContext().ensureActive()
        }
    }
    return website()
}

internal object UpdateHttp {
    private val hosts = setOf(
        "api.github.com", "github.com", "release-assets.githubusercontent.com", "objects.githubusercontent.com",
        API_MIRROR.toHttpUrl().host, APK_MIRROR.toHttpUrl().host,
    )
    private val client = OkHttpClient.Builder()
        .connectTimeout(3, TimeUnit.SECONDS)
        .readTimeout(5, TimeUnit.SECONDS)
        .callTimeout(4, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()
    private val downloads = client.newBuilder()
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .build()

    // Both callers use Dispatchers.IO. Cancel the socket even during a blocking body read.
    suspend fun <T : Any> request(address: String, apk: Boolean = false, read: (Response) -> T): T {
        var url = address.toHttpUrl()
        repeat(6) {
            currentCoroutineContext().ensureActive()
            if (!url.isHttps || url.port != 443 || url.host !in hosts || url.username.isNotEmpty() || url.password.isNotEmpty()) {
                throw IOException("Unsupported update URL")
            }
            val request = Request.Builder().url(url).header("User-Agent", "Melox-Updates").apply {
                if (apk) header("Accept-Encoding", "identity")
            }.build()
            val call = (if (apk) downloads else client).newCall(request)
            val result = suspendCancellableCoroutine<T?> { continuation ->
                continuation.invokeOnCancellation { call.cancel() }
                continuation.resumeWith(runCatching {
                    call.execute().use { response ->
                        when {
                            response.isRedirect -> {
                                val location = response.header("Location") ?: throw IOException("Missing redirect")
                                url = url.resolve(location) ?: throw IOException("Invalid redirect")
                                null
                            }
                            response.code == 200 -> read(response)
                            else -> throw IOException("Update HTTP ${response.code}")
                        }
                    }
                })
            }
            if (result != null) return result
        }
        throw IOException("Too many redirects")
    }

    suspend fun text(url: String): String = request(url) { response ->
        val source = response.body.source()
        if (source.request(4_000_001)) throw IOException("Oversized release metadata")
        source.readUtf8()
    }
}
