package com.melox.player

import com.melox.player.data.update.UpdateRelease
import com.melox.player.data.update.UpdateVersion
import com.melox.player.data.update.compareWithInstalled
import com.melox.player.data.update.eligibleVersion
import com.melox.player.data.update.readReleasePage
import com.melox.player.data.update.fetchUpdateRelease
import com.melox.player.ui.screen.settings.markdownHtml
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class UpdateReleaseTest {
    @Test
    fun onlyShowsNotesFromTheInstalledReleaseWhenNoUpdateIsAvailable() {
        val release = UpdateRelease("v2.2.0", "Melox_2.2.0.apk", "Release notes", "", 42, "a".repeat(64), false)
        val installed = requireNotNull(UpdateVersion.parse("2.2.0-2612261420-debug"))

        val current = release.compareWithInstalled(installed)
        assertNull(current.available)
        assertEquals("Release notes", current.currentNotes)
        assertNull(release.copy(tag = "2.1.0").compareWithInstalled(installed).currentNotes)

        val newer = release.copy(tag = "2.3.0")
        val available = newer.compareWithInstalled(installed)
        assertEquals(newer, available.available)
        assertNull(available.currentNotes)
    }

    @Test
    fun comparesReleaseNumbersWithoutTreatingBuildDatesAsNewVersions() {
        val ordered = listOf("2.1.1-2612211020", "v2.2.0-beta2", "2.2.0-beta10", "2.2.0-rc1", "2.2.0", "2.10.0")
        assertTrue(ordered.map { requireNotNull(UpdateVersion.parse(it)) }.zipWithNext().all { (a, b) -> a < b })
        assertEquals(UpdateVersion.parse("2.2.0"), UpdateVersion.parse("2.2.0-2612261420"))
        assertNull(eligibleVersion("2.3.0-beta1", false, false))
        assertNull(eligibleVersion("2.3.0", true, false))
        assertNotNull(eligibleVersion("2.3.0-beta1", true, true))
        assertNull(eligibleVersion("2.2.0-debug", false, true))
        assertNull(eligibleVersion("../2.2.0", false, true))
    }

    @Test
    fun rejectsMismatchedApkAndMissingDigest() {
        val release = UpdateRelease("2.2.0", "Melox_2.2.0-2612261420.apk", "", "", 13563172, "a".repeat(64), false)
        assertTrue(release.matchesAsset())
        assertEquals("2.2.0-2612261420", release.fullVersion)
        assertFalse(release.copy(digest = "").matchesAsset())
        assertFalse(release.copy(name = "Melox_2.2.0-debug.apk").matchesAsset())
        assertFalse(release.copy(name = "Melox_2.1.1.apk").matchesAsset())
        assertFalse(release.copy(name = "Melox_2.2.0-x86.apk").matchesAsset())
    }

    @Test
    fun directSuccessUsesOneStableRequestWithoutSendingItToMirrors() = runBlocking {
        val release = UpdateRelease("2.2.0", "Melox_2.2.0.apk", "", "", 42, "b".repeat(64), false)
        val requests = mutableListOf<String>()
        val result = fetchUpdateRelease(false, {
            requests.add(it)
            release
        }, { error("Unexpected website request") })
        assertSame(release, result)
        assertEquals(listOf("https://api.github.com/repos/Inefy-03/Melox/releases/latest"), requests)
    }

    @Test
    fun rateLimitRetriesSameChannelThroughMirrorBeforeWebsite() = runBlocking {
        val release = UpdateRelease("2.3.0-beta1", "Melox_2.3.0-beta1.apk", "", "", 42, "b".repeat(64), true)
        val requests = mutableListOf<String>()
        val result = fetchUpdateRelease(true, {
            requests.add(it)
            if (requests.size == 1) throw IOException("403 rate limited")
            release
        }, { error("Unexpected website request") })
        assertSame(release, result)
        assertEquals(2, requests.size)
        assertTrue(requests.first().endsWith("releases?per_page=10"))
        assertEquals("https://gh-proxy.com/" + requests.first(), requests.last())
    }

    @Test
    fun cancellingACheckDoesNotContactAMirror() {
        var requests = 0
        assertThrows(CancellationException::class.java) {
            runBlocking {
                fetchUpdateRelease(false, {
                    requests++
                    throw CancellationException()
                }, { error("Unexpected website request") })
            }
        }
        assertEquals(1, requests)
    }

    @Test
    fun rateLimitedFallbackPairsTheCorrectAssetAndDigest() = runBlocking {
        val page = """<section id="release-2.3.0"><span>Pre-release</span></section>
            <section id="release-2.2.0"><div data-test-selector="body-content">Notes</div></section>"""
        val result = readReleasePage(page, false, { tag ->
            assertEquals("2.2.0", tag)
            """<li><a href="/Inefy-03/Melox/releases/download/2.2.0/source.zip">src</a>sha256:${"a".repeat(64)}</li>
               <li><a href="/Inefy-03/Melox/releases/download/2.2.0/Melox_2.2.0.apk">apk</a>sha256:${"b".repeat(64)}</li>"""
        })
        assertEquals("b".repeat(64), result.digest)
        assertEquals("Notes", result.notes)
    }

    @Test
    fun releaseNotesConvertGithubMarkdown() {
        val html = markdownHtml(
            "### Added\r\n- [Music](https://example.com)\r\n- **Library**\r\n\r\n1. Playback\r\n2. Queue",
        )

        assertTrue(html.contains("<h3>Added</h3>"))
        assertTrue(html.contains("<a href=\"https://example.com\">Music</a>"))
        assertTrue(html.contains("<strong>Library</strong>"))
        assertTrue(html.contains("<ol>"))
        assertTrue(html.contains("<li>Playback</li>"))
        assertFalse(html.contains("###"))
        assertFalse(html.contains("**"))
    }
}
