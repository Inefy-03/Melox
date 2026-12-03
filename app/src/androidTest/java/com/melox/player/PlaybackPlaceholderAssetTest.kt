package com.melox.player

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.core.net.toUri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.melox.player.data.library.PlaceholderArtworkPalette
import com.melox.player.playback.loadPlaybackPlaceholderData
import com.melox.player.ui.component.library.artworkCacheFileStem
import com.melox.player.ui.component.library.createArtworkCacheKey
import com.melox.player.ui.component.library.legacyArtworkCacheKey
import com.melox.player.ui.component.library.loadArtworkBitmapFromCache
import com.melox.player.ui.component.library.loadPlaceholderArtworkBitmap
import java.io.ByteArrayOutputStream
import java.nio.file.Files
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PlaybackPlaceholderAssetTest {
    @Test
    fun cachedPlaceholderUsesRequestedPalette() = runBlocking {
        val context = themedContext(false)
        for (background in listOf(Color.WHITE, Color.DKGRAY, Color.WHITE)) {
            val palette = PlaceholderArtworkPalette(background, Color.GRAY)
            val bitmap = loadPlaceholderArtworkBitmap(context, palette, 512)!!
            assertEquals(background, bitmap.getPixel(0, 0))
            assertOpaquePixels(bitmap)
        }
    }

    @Test
    fun systemMediaPlaceholderUsesRequestedAppearance() {
        for (dark in listOf(false, true)) {
            val data = themedContext(!dark).loadPlaybackPlaceholderData(dark)!!
            assertArrayEquals(byteArrayOf(0xff.toByte(), 0xd8.toByte()), data.copyOf(2))
            val bitmap = BitmapFactory.decodeByteArray(data, 0, data.size)!!
            assertOpaquePixels(bitmap)
            val expected = themedContext(dark).getColor(R.color.artwork_placeholder_background)
            assertTrue(kotlin.math.abs(Color.red(expected) - Color.red(bitmap.getPixel(0, 0))) <= 1)
            bitmap.recycle()
        }
    }

    @Test
    fun oldArtworkCacheOnlyImportsImagesFromUnchangedContainers() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val cache = context.noBackupFilesDir.resolve("artwork_thumbnails_v2")
        check(cache.isDirectory || cache.mkdirs())
        val fixture = Files.createTempDirectory(context.cacheDir.toPath(), "artwork-cache").toFile()
        val bitmap = Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
        try {
            bitmap.eraseColor(Color.RED)
            val png = ByteArrayOutputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
                it.toByteArray()
            }
            for ((name, header, reusable) in listOf(
                Triple("flac.m4a", "fLaC0000".toByteArray(), true),
                Triple("mp4.mp3", byteArrayOf(0, 0, 0, 12) + "ftypM4A ".toByteArray(), false),
            )) {
                val audio = fixture.resolve(name).apply { writeBytes(header) }
                val uri = audio.toUri().toString()
                val key = createArtworkCacheKey(uri, 1L, audio.length(), 64)
                val legacyKey = checkNotNull(legacyArtworkCacheKey(key))
                val oldFile = cache.resolve("${artworkCacheFileStem(legacyKey)}.png")
                val currentFile = cache.resolve("${artworkCacheFileStem(key)}.png")
                try {
                    oldFile.writeBytes(png)
                    val cached = loadArtworkBitmapFromCache(context, key, sourceUri = uri)
                    if (reusable) {
                        assertEquals(Color.RED, cached?.getPixel(0, 0))
                        assertArrayEquals(png, currentFile.readBytes())
                        assertFalse(oldFile.exists())
                    } else {
                        assertNull(cached)
                        assertFalse(currentFile.exists())
                        currentFile.writeBytes(png)
                        val current = loadArtworkBitmapFromCache(context, key, sourceUri = uri)
                        assertEquals(Color.RED, current?.getPixel(0, 0))
                    }
                } finally {
                    oldFile.delete()
                    currentFile.delete()
                }
            }
        } finally {
            bitmap.recycle()
            fixture.deleteRecursively()
        }
    }

    private fun assertOpaquePixels(bitmap: Bitmap) {
        assertTrue(Color.alpha(bitmap.getPixel(0, 0)) == 255)
        assertTrue(Color.alpha(bitmap.getPixel(bitmap.width / 2, bitmap.height / 4)) == 255)
    }

    private fun themedContext(dark: Boolean): Context {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val configuration = Configuration(context.resources.configuration).apply {
            uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or
                if (dark) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        }
        return context.createConfigurationContext(configuration)
    }
}
