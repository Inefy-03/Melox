package com.melox.player.playback

import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.melox.player.data.lyrics.LyricsParser
import com.melox.player.model.AppSettings
import com.melox.player.model.LyricAuxiliaryText
import com.melox.player.model.LyricLine
import com.melox.player.model.LyricsDocument
import com.melox.player.model.LyricsFormat
import com.melox.player.model.LyricsSource
import com.melox.player.model.LyricsTranslationLanguage
import com.melox.player.model.PlaybackMode
import com.melox.player.model.PlaybackQueueItem
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackArtworkMetadataTest {
    @Test
    fun mediaSessionLyricsKeepLineTimestampsAndFlattenMultilineText() {
        val first = LyricLine("first", 370, 1000, "First line\ncontinued", emptyList(), null)
        val second = LyricLine("second", 63_225, 64_000, "Second line", emptyList(), null)

        val document = LyricsDocument(listOf(first, second), LyricsFormat.LRC, LyricsSource.EMBEDDED)
        assertEquals("[00:00.370]First line continued\n[01:03.225]Second line\n",
            document.sessionLyrics(colorOs = false)?.lineLrc)
    }

    @Test
    fun mediaSessionCanPublishLyricsFromWordTimedTtml() {
        val document = requireNotNull(LyricsParser.parse(
            """
            <tt xmlns="http://www.w3.org/ns/ttml"><body><div>
              <p begin="1.250s" end="2.5s"><span begin="1.250s" end="1.7s">Hello</span> <span begin="1.7s" end="2.5s">world</span></p>
            </div></body></tt>
            """.trimIndent(),
            source = LyricsSource.SIDECAR,
            preferredFormat = LyricsFormat.TTML,
        ))

        assertEquals("[00:01.250]Hello world\n", document.sessionLyrics(colorOs = true)?.lineLrc)
    }

    @Test
    fun notificationLyricIsAvailableInBothSystemTitleFields() {
        val song = MediaMetadata.Builder().setTitle("Song").setArtist("Artist")
            .setArtworkData(byteArrayOf(1, 2, 3), MediaMetadata.PICTURE_TYPE_FRONT_COVER).build()
        val active = song.withNotificationLyric(NotificationLyricText("Current line", null))
        assertEquals("Current line", active.title)
        assertEquals("Current line", active.displayTitle)
        assertEquals("Artist", active.subtitle)
        assertEquals(song.artist, active.artist)
        assertArrayEquals(song.artworkData, active.artworkData)
        assertEquals("Song", song.title)
    }

    @Test
    fun notificationTranslationUsesTheLyricsPageSettingsAndReplacesTheArtistFields() {
        val song = MediaMetadata.Builder().setTitle("Song").setArtist("Artist").setSubtitle("Subtitle").build()
        val line = LyricLine("main", 1_000, 2_000, "Current line", emptyList(), null,
            translations = listOf(LyricAuxiliaryText("译文", "zh"), LyricAuxiliaryText("Translation", "en")))
        val settings = AppSettings(
            showLyricsTranslation = true,
            showDesktopLyricsTranslation = false,
            lyricsTranslationLanguage = LyricsTranslationLanguage.CHINESE,
        )
        val translated = song.withNotificationLyric(line.forNotification(settings, "en"))
        assertEquals("Current line", translated.title)
        assertEquals("译文", translated.artist)
        assertEquals("译文", translated.subtitle)

        val shared = song.withNotificationLyric(line.forNotification(settings.copy(lsposedLyricsEnabled = true), "en"))
        assertEquals("Song", shared.title)
        assertEquals("Artist", shared.artist)
        assertEquals("Current line", shared.displayTitle)
        assertEquals("译文", shared.subtitle)

        val originalArtist = song.withNotificationLyric(
            line.forNotification(settings.copy(showLyricsTranslation = false, showDesktopLyricsTranslation = true), "en"),
        )
        assertEquals("Artist", originalArtist.artist)
        assertEquals("Subtitle", originalArtist.subtitle)
    }

    @Test
    fun artistPictureDoesNotSatisfyPlaybackCoverFallback() {
        val metadata = MediaMetadata.Builder()
            .setArtworkData(byteArrayOf(1), MediaMetadata.PICTURE_TYPE_ARTIST_PERFORMER)
            .build()
        assertFalse(metadata.hasCoverArtwork())
        assertTrue(
            metadata.buildUpon()
                .setArtworkData(byteArrayOf(2), MediaMetadata.PICTURE_TYPE_FRONT_COVER)
                .build()
                .hasCoverArtwork(),
        )
    }

    @Test
    fun withArtworkData_preservesTrackMetadataAndAddsFrontCover() {
        val original = MediaItem.Builder()
            .setMediaId("track-1")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle("Title")
                    .setArtist("Artist")
                    .build(),
            )
            .build()
        val artworkData = byteArrayOf(1, 2, 3)

        val updated = original.withArtworkData(artworkData)

        assertEquals("track-1", updated.mediaId)
        assertEquals("Title", updated.mediaMetadata.title)
        assertEquals("Artist", updated.mediaMetadata.artist)
        assertArrayEquals(artworkData, updated.mediaMetadata.artworkData)
        assertEquals(
            MediaMetadata.PICTURE_TYPE_FRONT_COVER,
            updated.mediaMetadata.artworkDataType,
        )
    }

    @Test
    fun onlyMissingArtworkOrAPlaceholderFromAnotherThemeNeedsAnUpdate() {
        for (dark in listOf(false, true)) {
            assertTrue(needsPlaybackArtwork(!dark, dark, hasCoverArtwork = true))
            assertFalse(needsPlaybackArtwork(dark, dark, hasCoverArtwork = true))
            assertTrue(needsPlaybackArtwork(null, dark, hasCoverArtwork = false))
            assertFalse(needsPlaybackArtwork(null, dark, hasCoverArtwork = true))
        }
    }

    @Test
    fun playbackArtworkKey_changesWhenArtworkSourceChanges() {
        val item = PlaybackQueueItem(
            mediaId = "track-1",
            trackId = 1L,
            contentUri = "content://media/1",
            title = "Title",
            artist = null,
            album = null,
            durationMs = 1_000L,
            dateModifiedEpochSeconds = 10L,
            fileSizeBytes = 20L,
            sourceOrder = 0.0,
            playbackMode = PlaybackMode.ORDER,
        )

        assertEquals(
            PlaybackArtworkKey(
                contentUri = "content://media/1",
                dateModifiedEpochSeconds = 10L,
                fileSizeBytes = 20L,
            ),
            item.toPlaybackArtworkKey(),
        )
        assertEquals(
            11L,
            item.copy(dateModifiedEpochSeconds = 11L)
                .toPlaybackArtworkKey()
                .dateModifiedEpochSeconds,
        )
    }
}
