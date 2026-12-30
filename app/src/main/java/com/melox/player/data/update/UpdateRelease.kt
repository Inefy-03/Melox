package com.melox.player.data.update

import java.util.Locale

internal const val RELEASES_URL = "https://github.com/Inefy-03/Melox/releases"
internal const val MAX_APK_SIZE = 256L * 1024 * 1024

internal data class UpdateCheck(
    val available: UpdateRelease? = null,
    val currentNotes: String? = null,
)

internal fun UpdateRelease.compareWithInstalled(installed: UpdateVersion): UpdateCheck {
    val published = requireNotNull(UpdateVersion.parse(tag))
    return when {
        published > installed -> UpdateCheck(available = this)
        published == installed -> UpdateCheck(currentNotes = notes.takeIf(String::isNotBlank))
        else -> UpdateCheck()
    }
}

internal data class UpdateRelease(
    val tag: String,
    val name: String,
    val notes: String,
    val date: String,
    val size: Long,
    val digest: String,
    val prerelease: Boolean,
) {
    val fullVersion: String
        get() = name.removePrefix("Melox_").removeSuffix(".apk").removeSuffix("-arm64-v8a")

    val url get() = "$RELEASES_URL/download/$tag/$name"

    fun matchesAsset(): Boolean {
        if (size !in 0..MAX_APK_SIZE || !digest.matches(Regex("[a-fA-F0-9]{64}"))) return false
        val base = Regex.escape(tag.removePrefix("v"))
        return name.matches(Regex("""Melox_${base}(?:-\d{10})?(?:-arm64-v8a)?\.apk"""))
    }
}

internal data class UpdateVersion(
    val major: Int, val minor: Int, val patch: Int, val stage: Int, val revision: Int,
) : Comparable<UpdateVersion> {
    override fun compareTo(other: UpdateVersion) = compareValuesBy(
        this, other, { it.major }, { it.minor }, { it.patch }, { it.stage }, { it.revision },
    )

    companion object {
        private val pattern = Regex("""v?(\d+)\.(\d+)\.(\d+)(?:-(alpha|beta|rc)(\d+))?(?:-\d{10})?""", RegexOption.IGNORE_CASE)

        fun parse(name: String): UpdateVersion? {
            val parts = pattern.matchEntire(name.removeSuffix("-debug"))?.groupValues ?: return null
            val stage = listOf("alpha", "beta", "rc", "").indexOf(parts[4].lowercase(Locale.ROOT))
            return UpdateVersion(
                parts[1].toIntOrNull() ?: return null,
                parts[2].toIntOrNull() ?: return null,
                parts[3].toIntOrNull() ?: return null,
                stage, parts[5].ifEmpty { "0" }.toIntOrNull() ?: return null,
            )
        }
    }
}

internal fun eligibleVersion(tag: String, prerelease: Boolean, includeBeta: Boolean): UpdateVersion? {
    if (tag.endsWith("-debug")) return null
    val version = UpdateVersion.parse(tag) ?: return null
    return version.takeIf { includeBeta || (!prerelease && it.stage == 3) }
}

internal suspend fun readReleasePage(
    html: String,
    includeBeta: Boolean,
    loadAssets: suspend (String) -> String,
): UpdateRelease {
    val sections = html.split("<section id=\"release-").drop(1)
    val sorted = sections.mapNotNull { section ->
        val tag = section.substringBefore('"')
        val beta = section.substringBefore("body-content").contains(">Pre-release<")
        val version = eligibleVersion(tag, beta, includeBeta) ?: return@mapNotNull null
        Triple(version, tag, section.substringBefore("</section>"))
    }.sortedByDescending { it.first }
    check(sorted.isNotEmpty())
    for ((version, tag, section) in sorted.take(4)) {
        val assets = loadAssets(tag)
        for (entry in assets.split("href=\"/Inefy-03/Melox/releases/download/$tag/").drop(1)) {
            val name = entry.substringBefore('"')
            val digest = Regex("sha256:([a-fA-F0-9]{64})").find(entry.substringBefore("</li>")) ?: continue
            val body = section.substringAfter("data-test-selector=\"body-content\"", "")
                .substringAfter('>').substringBefore("</div>")
            val notes = body.take(32768).trim()
            val date = section.substringAfter("datetime=\"", "").take(10)
            val release = UpdateRelease(tag, name, notes, date, 0, digest.groupValues[1],
                version.stage < 3 || section.substringBefore("body-content").contains(">Pre-release<"))
            if (release.matchesAsset()) return release
        }
    }
    error("No compatible APK")
}
