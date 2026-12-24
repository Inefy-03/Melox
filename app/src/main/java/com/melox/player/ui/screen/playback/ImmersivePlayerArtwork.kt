package com.melox.player.ui.screen.playback

import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.ColorSpace
import android.graphics.ComposeShader
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.util.Half
import androidx.compose.foundation.layout.Spacer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.graphicsLayer
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.graphics.colorspace.ColorSpaces
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.IntSize
import com.melox.player.ui.component.library.extractArtworkColor
import com.melox.player.ui.component.playback.WeightedCrossfadeFrame
import com.melox.player.ui.component.playback.easeInCubic
import com.melox.player.ui.component.playback.easeOutCubic
import com.melox.player.ui.component.playback.playbackArtworkBackgroundIsDark
import com.melox.player.ui.component.playback.fittedArtworkRect
import com.melox.player.ui.component.playback.portraitLyricsArtworkFrame
import com.melox.player.ui.component.playback.samplePlaybackArtworkColors
import com.melox.player.ui.component.playback.sharedArtworkRect
import com.melox.player.ui.component.playback.sourceOverAlphas
import com.melox.player.ui.component.playback.withPlaybackArtworkSample
import java.nio.ShortBuffer
import java.util.WeakHashMap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import kotlin.coroutines.coroutineContext
import kotlin.math.hypot
import kotlin.math.roundToInt

private val ImmersiveDarkForeground = Color(0xFF18191B)

internal data class ImmersiveArtworkPalette(val background: Color, val dark: Boolean) {
    val foreground: Color get() = foregroundColor()

    fun foregroundColor(lightAccent: Color? = null): Color =
        if (dark) Color.White else lightAccent ?: ImmersiveDarkForeground
}

internal inline fun <T> immersiveForegroundColor(
    frames: List<WeightedCrossfadeFrame<T>>,
    fallback: ImmersiveArtworkPalette,
    lightAccent: Color? = null,
    isBackdropDark: (T) -> Boolean,
): Color {
    var whiteWeight = 0f
    var darkWeight = 0f
    for (frame in frames) {
        val dark = if (frame.isPlaceholder) fallback.dark else isBackdropDark(frame.value)
        if (dark) whiteWeight += frame.alpha else darkWeight += frame.alpha
    }
    val lightForeground = lightAccent ?: ImmersiveDarkForeground
    return when {
        whiteWeight <= 0f && darkWeight <= 0f -> fallback.foregroundColor(lightAccent)
        whiteWeight <= 0f -> lightForeground
        darkWeight <= 0f -> Color.White
        else -> lerp(lightForeground, Color.White, whiteWeight / (darkWeight + whiteWeight))
    }
}

internal fun immersiveArtworkPalette(
    artworkColor: Color?,
    appDark: Boolean,
    lightCoverage: Float? = null,
    forcedDark: Boolean? = null,
): ImmersiveArtworkPalette {
    val dark = forcedDark ?: playbackArtworkBackgroundIsDark(artworkColor, lightCoverage) ?: appDark
    val base = if (dark) Color(0xFF141820) else Color(0xFFF5F3EF)
    return ImmersiveArtworkPalette(
        background = if (artworkColor == null) base else immersiveBackdropTone(lerp(base, artworkColor, 0.70f), dark),
        dark = dark,
    )
}

internal fun immersiveBackdropTone(color: Color, dark: Boolean): Color {
    val luminance = color.luminance()
    val target = when {
        dark && luminance > 0.15f -> 0.15f + (luminance - 0.15f) * 0.06f
        !dark && luminance < 0.25f -> 0.25f - (0.25f - luminance) * 0.12f
        else -> return color
    }
    val linear = color.convert(ColorSpaces.LinearSrgb)
    val neutral = if (dark) 0f else 1f
    val weight = (target - luminance) / (neutral - luminance)
    return Color(
        red = linear.red + (neutral - linear.red) * weight,
        green = linear.green + (neutral - linear.green) * weight,
        blue = linear.blue + (neutral - linear.blue) * weight,
        alpha = linear.alpha,
        colorSpace = ColorSpaces.LinearSrgb,
    ).convert(ColorSpaces.Srgb)
}

private const val ImmersiveColorGridSize = 16
private const val ImmersiveColorGridLastIndex = ImmersiveColorGridSize - 1
private const val ImmersiveToneStrength = 0.85f

internal fun immersiveArtworkFrame(
    viewport: Rect,
    slot: Rect,
    layout: PlayerLayout,
    portraitCenterY: Float = slot.center.y,
): Rect {
    if (viewport.isEmpty || slot.width <= 0f || (layout != PlayerLayout.PORTRAIT && slot.isEmpty)) {
        return Rect.Zero
    }
    val preferredEdge = when (layout) {
        PlayerLayout.PORTRAIT, PlayerLayout.COMPACT_LANDSCAPE -> viewport.width
        PlayerLayout.WIDE_TWO_PANE -> minOf(slot.width, slot.height) * 1.26f
    }
    val compact = layout == PlayerLayout.COMPACT_LANDSCAPE
    val anchored = compact || layout == PlayerLayout.WIDE_TWO_PANE && viewport.width > viewport.height
    val edge = minOf(viewport.width, viewport.height, preferredEdge)
    if (edge <= 0f) return Rect.Zero
    val left = if (anchored) {
        if (slot.center.x <= viewport.center.x) viewport.left else viewport.right - edge
    } else {
        (slot.center.x - edge / 2).coerceIn(viewport.left, viewport.right - edge)
    }
    val top = when (layout) {
        PlayerLayout.PORTRAIT -> portraitCenterY - edge / 2
        PlayerLayout.COMPACT_LANDSCAPE -> viewport.top
        PlayerLayout.WIDE_TWO_PANE -> if (anchored) viewport.top else (slot.center.y - edge / 2).coerceIn(viewport.top, viewport.bottom - edge)
    }
    return Rect(left, top, left + edge, top + edge)
}

internal fun immersiveCoverBounds(
    square: Rect,
    bitmapWidth: Int,
    bitmapHeight: Int,
    allowRectangular: Boolean,
): Rect = if (allowRectangular && !square.isEmpty && bitmapWidth != bitmapHeight) {
    fittedArtworkRect(square, bitmapWidth, bitmapHeight).let { frame ->
        if (bitmapWidth > bitmapHeight) Rect(square.left, frame.top, square.right, frame.bottom)
        else Rect(frame.left, square.top, frame.right, square.bottom)
    }
} else square

internal data class ImmersiveFeather(val left: Float, val right: Float, val top: Float, val bottom: Float) {
    fun mask(bounds: Rect, strength: Float): Shader? {
        fun gradient(start: Float, end: Float, horizontal: Boolean): Shader? {
            if (start == 0f && end == 0f) return null
            val stops = IntArray(101) { index ->
                val x = index / 100f
                val leading = if (start > 0f) x / start else 1f
                val trailing = if (end > 0f) (1f - x) / end else 1f
                val coverage = smoothImmersiveBlend(minOf(leading, trailing))
                ((1f - strength * (1f - coverage)) * 255f).roundToInt() shl 24
            }
            return LinearGradient(bounds.left, bounds.top,
                if (horizontal) bounds.right else bounds.left,
                if (horizontal) bounds.top else bounds.bottom, stops, null, Shader.TileMode.CLAMP)
        }
        val horizontal = gradient(left, right, true)
        val vertical = gradient(top, bottom, false)
        return when {
            horizontal == null -> vertical
            vertical == null -> horizontal
            else -> ComposeShader(horizontal, vertical, PorterDuff.Mode.DST_IN)
        }
    }

    fun previewMask(strength: Float): Modifier {
        if (strength <= 0f) return Modifier
        return Modifier.graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }.drawWithCache {
            val paint = android.graphics.Paint().apply {
                shader = mask(Rect(Offset.Zero, size), strength)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
            }
            onDrawWithContent {
                drawContent()
                if (paint.shader != null) drawIntoCanvas {
                    it.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
                }
            }
        }
    }
}

internal fun immersiveArtworkFeather(
    frame: Rect,
    viewport: Size,
    allowRectangular: Boolean = false,
): ImmersiveFeather {
    val rectangular = allowRectangular && frame.width.roundToInt() != frame.height.roundToInt()
    val portrait = rectangular && frame.width < frame.height
    return ImmersiveFeather(
        left = if (portrait) 0.14f else if (frame.left.roundToInt() > 0) 0.22f else 0f,
        right = if (portrait) 0.14f else if (frame.right.roundToInt() < viewport.width.roundToInt()) 0.28f else 0f,
        top = if (rectangular || frame.top.roundToInt() > 0) 0.14f else 0f,
        bottom = if (rectangular || frame.bottom.roundToInt() < viewport.height.roundToInt()) 0.14f else 0f,
    )
}

internal data class ImmersiveBackdropRasterSpec(
    val size: IntSize,
    val frame: IntRect,
    val blur: Int,
    val revealsLyrics: Boolean = frame.left <= 0 && frame.right >= size.width,
)

internal data class ImmersiveCoverLayout(
    val viewportSize: IntSize,
    val frame: Rect,
    val backdropFrame: Rect,
    val rasterGeometry: ImmersiveBackdropRasterSpec?,
    val lyricsArtworkTarget: Rect = Rect.Zero,
) {
    fun backdropGeometry(bitmapWidth: Int, bitmapHeight: Int, allowRectangular: Boolean): ImmersiveBackdropRasterSpec? {
        val base = rasterGeometry ?: return null
        if (!allowRectangular || bitmapWidth == bitmapHeight) return base
        val bounds = immersiveCoverBounds(backdropFrame, bitmapWidth, bitmapHeight, allowRectangular)
        val viewport = Size(viewportSize.width.toFloat(), viewportSize.height.toFloat())
        return base.copy(frame = immersiveRasterFrame(viewport, bounds, base.size))
    }
}

/** Map the raster's rounded cover bounds back onto all four edges of the drawn cover. */
internal fun immersiveRasterDrawBounds(
    viewport: Size,
    artwork: Rect,
    rasterSize: IntSize,
    rasterFrame: IntRect?,
): Rect {
    if (rasterFrame == null || rasterFrame.isEmpty || artwork.isEmpty) return Rect(Offset.Zero, viewport)
    val scaleX = artwork.width / rasterFrame.width
    val scaleY = artwork.height / rasterFrame.height
    val left = artwork.left - rasterFrame.left * scaleX
    val top = artwork.top - rasterFrame.top * scaleY
    return Rect(left, top, left + rasterSize.width * scaleX, top + rasterSize.height * scaleY)
}

internal fun immersiveLyricsArtworkFrame(
    artwork: Rect,
    header: Rect,
    progress: Float,
    allowRectangular: Boolean = false,
): Rect {
    if (artwork.isEmpty || header.isEmpty || progress <= 0f) return artwork
    if (allowRectangular) return portraitLyricsArtworkFrame(artwork, header, progress)
    // The landscape sheet helper grows a thumbnail. Run its top-left path in reverse.
    return sharedArtworkRect(header, artwork, 1f - progress, trackContainerEdges = true)
}

internal fun immersiveRasterGeometry(
    viewport: Size,
    frame: Rect,
    blurPx: Float,
    maxEdge: Int = 192,
): ImmersiveBackdropRasterSpec? {
    if (frame.isEmpty || viewport.isEmpty()) return null
    val scale = (maxEdge / maxOf(viewport.width, viewport.height)).coerceAtMost(1f)
    val size = IntSize(
        (viewport.width * scale).roundToInt().coerceAtLeast(1),
        (viewport.height * scale).roundToInt().coerceAtLeast(1),
    )
    val rect = immersiveRasterFrame(viewport, frame, size)
    return ImmersiveBackdropRasterSpec(size, rect,
        (blurPx * scale).roundToInt().coerceIn(1, 25))
}

private fun immersiveRasterFrame(viewport: Size, frame: Rect, size: IntSize): IntRect {
    val sx = size.width / viewport.width
    val sy = size.height / viewport.height
    val left = (frame.left * sx).roundToInt()
    val top = (frame.top * sy).roundToInt()
    // Preserve a valid footprint when a narrow edge falls below the raster's pixel size.
    return IntRect(
        left,
        top,
        maxOf(left + 1, (frame.right * sx).roundToInt()),
        maxOf(top + 1, (frame.bottom * sy).roundToInt()),
    )
}

private data class ImmersiveCoverDrawing(
    val bounds: Rect,
    val sharp: Shader,
    val feathered: Shader?,
    val mask: Shader?,
    val backdropGeometry: ImmersiveBackdropRasterSpec?,
)

@Composable
internal fun ImmersivePlayerArtwork(
    placement: State<ImmersiveCoverLayout>,
    artwork: ArtworkBlend,
    backdrops: ImmersiveArtworkBackdrops,
    active: Boolean = true,
    lyricsVisibility: () -> Float,
    showBackdrop: Boolean,
    showArtwork: () -> Boolean,
    modifier: Modifier = Modifier,
    lyricsHeaderAlpha: () -> Float = { 1f },
) {
    val allowRectangular = backdrops.allowRectangular
    val currentBitmap = rememberUpdatedState(artwork.currentBitmap.takeUnless { artwork.isPlaceholder })
    val currentFrames = rememberUpdatedState(artwork.frames)
    val squircleEnabled = isSquircleEnabled()
    val currentPlacement = placement.value
    // Raster preparation and shader caching share the same cover identities across fade frames.
    val covers = remember {
        derivedStateOf(structuralEqualityPolicy()) {
            currentFrames.value().mapNotNull { if (it.isPlaceholder) null else it.value }
        }
    }
    SideEffect { backdrops.placement = currentPlacement }
    LaunchedEffect(active, currentPlacement.backdropFrame, currentPlacement.rasterGeometry, backdrops) {
        if (active && currentPlacement.rasterGeometry != null) {
            snapshotFlow {
                val visible = covers.value
                val current = currentBitmap.value
                buildList {
                    for (bitmap in visible.distinct()) {
                        backdrops[bitmap]?.let { add(bitmap to it) }
                    }
                    if (current != null && current !in visible) {
                        backdrops[current]?.let { add(current to it) }
                    }
                }
            }.collectLatest { visible ->
                visible.forEach { (bitmap, backdrop) -> backdrop.prepareRaster { backdrops.geometryFor(bitmap) } }
            }
        }
    }
    Spacer(modifier.drawWithCache {
        // Read the artwork slot from this layout pass before drawing the resized window.
        val viewportSize = IntSize(size.width.roundToInt(), size.height.roundToInt())
        val drawPlacement = placement.value.takeIf { it.viewportSize == viewportSize }
        val bounds = drawPlacement?.frame ?: Rect.Zero
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        val lyricsBackdropPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
        val coverPaint = android.graphics.Paint(
            android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG,
        )
        val coverPath = Path()
        val add = PorterDuffXfermode(PorterDuff.Mode.ADD)
        val addLayerPaint = android.graphics.Paint().apply { xfermode = add }
        val maskPaint = android.graphics.Paint().apply {
            xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_IN)
        }
        val coverShaders = covers.value.takeUnless { bounds.isEmpty }.orEmpty().associateWith { image ->
            val frame = immersiveCoverBounds(bounds, image.width, image.height, allowRectangular)
            val mask = immersiveArtworkFeather(frame, size, allowRectangular).mask(frame, 1f)
            val scale = maxOf(frame.width / image.width, frame.height / image.height)
            val shader = BitmapShader(image, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            shader.setLocalMatrix(Matrix().apply {
                setScale(scale, scale)
                postTranslate(frame.center.x - image.width * scale / 2, frame.center.y - image.height * scale / 2)
            })
            ImmersiveCoverDrawing(
                frame,
                shader,
                mask?.let { ComposeShader(shader, it, PorterDuff.Mode.DST_IN) },
                mask,
                drawPlacement?.backdropGeometry(image.width, image.height, allowRectangular),
            )
        }
        val artworkMatrix = Matrix()
        val backdropMatrix = Matrix()
        val thumbnailCornerRadius = PORTRAIT_LYRICS_ARTWORK_CORNER_RADIUS.toPx()
        val destination = android.graphics.RectF(0f, 0f, size.width, size.height)
        onDrawBehind {
            val frames = currentFrames.value()
            val target = drawPlacement?.lyricsArtworkTarget ?: Rect.Zero
            val lyrics = if (!target.isEmpty) lyricsVisibility().coerceIn(0f, 1f) else 0f
            val backdropFade = easeOutCubic(lyrics)
            drawRect(backdrops.fallback.background)
            if (showBackdrop) {
                val alphas = sourceOverAlphas(frames) { it.alpha }
                frames.forEachIndexed { index, entry ->
                    val backdrop = if (entry.isPlaceholder) null else backdrops[entry.value]
                    val alpha = alphas[index]
                    if (alpha == 0f) return@forEachIndexed
                    val cover = coverShaders[entry.value]
                    val drawGeometry = cover?.backdropGeometry
                    val detail = backdrop?.rasterFor(drawGeometry)
                    val detailAlpha = if (detail != null) backdrop.detailAlpha else 0f
                    val texture = if (detailAlpha == 1f) detail else backdrop?.previewFor(drawGeometry)
                    val background = backdrop?.palette?.background ?: backdrops.fallback.background
                    if (texture == null) {
                        drawRect(background, alpha = alpha)
                    } else drawIntoCanvas {
                        val canvas = it.nativeCanvas
                        fun drawBackdrop(shader: BitmapShader, opacity: Float, shaderPaint: Paint = paint) {
                            shader.setLocalMatrix(backdropMatrix)
                            shaderPaint.shader = shader
                            shaderPaint.alpha = (255 * opacity).roundToInt()
                            canvas.drawRect(destination, shaderPaint)
                        }
                        fun saveLayer(opacity: Float): Int {
                            paint.shader = null
                            paint.alpha = (255 * opacity).roundToInt()
                            return canvas.saveLayer(destination, paint)
                        }
                        fun drawRaster(raster: ImmersiveRaster, opacity: Float) {
                            val scaleY = size.height / raster.size.height
                            val revealed = raster.revealed
                            val blend = backdropFade
                            val layer = if (blend > 0f && blend < 1f && opacity < 1f) saveLayer(opacity) else -1
                            val rasterOpacity = if (layer >= 0) 1f else opacity
                            if (blend > 0f) {
                                if (revealed != null) {
                                    backdropMatrix.setScale(1f, scaleY)
                                    drawBackdrop(revealed, rasterOpacity, lyricsBackdropPaint)
                                } else {
                                    drawRect(background, alpha = rasterOpacity)
                                }
                            }
                            if (blend < 1f) {
                                val target = immersiveRasterDrawBounds(
                                    size, cover?.bounds ?: Rect.Zero, raster.size, raster.artworkFrame,
                                )
                                backdropMatrix.setScale(target.width / raster.size.width, target.height / raster.size.height)
                                backdropMatrix.postTranslate(target.left, target.top)
                                drawBackdrop(raster.original, rasterOpacity * (1f - blend))
                            }
                            if (layer >= 0) canvas.restoreToCount(layer)
                        }
                        val refining = detail != null && detailAlpha > 0f && detailAlpha < 1f
                        val layer = if (refining && alpha < 1f) saveLayer(alpha) else -1
                        drawRaster(texture, if (layer >= 0) 1f else alpha)
                        if (refining) drawRaster(detail, detailAlpha)
                        if (layer >= 0) canvas.restoreToCount(layer)
                    }
                }
            }
            val coverOpacity = if (lyrics > 0f) 1f - lyrics * (1f - lyricsHeaderAlpha()) else 1f
            if (!bounds.isEmpty && coverShaders.isNotEmpty() && coverOpacity > 0f && showArtwork()) drawIntoCanvas {
                val canvas = it.nativeCanvas
                val reveal = (easeInCubic(lyrics) * 255f).roundToInt()
                val multiple = coverShaders.size > 1
                val blendLayer = if (multiple) {
                    val extent = if (lyrics > 0f) target else bounds
                    canvas.saveLayer(
                        minOf(bounds.left, extent.left), minOf(bounds.top, extent.top),
                        maxOf(bounds.right, extent.right), maxOf(bounds.bottom, extent.bottom), null,
                    )
                } else -1
                if (reveal in 1..254) {
                    // Raise mask coverage toward 1 without fading the artwork itself.
                    maskPaint.colorFilter = PorterDuffColorFilter(reveal shl 24, PorterDuff.Mode.SRC_OVER)
                }
                for (entry in frames) {
                    if (entry.isPlaceholder) continue
                    val cover = coverShaders[entry.value] ?: continue
                    val source = cover.bounds
                    val frame = immersiveLyricsArtworkFrame(source, target, lyrics, allowRectangular)
                    val artworkScale = frame.width / source.width
                    val transform = if (frame != source) canvas.save() else -1
                    if (transform >= 0) {
                        artworkMatrix.setScale(artworkScale, artworkScale)
                        artworkMatrix.postTranslate(
                            frame.left - source.left * artworkScale,
                            frame.top - source.top * artworkScale,
                        )
                        canvas.concat(artworkMatrix)
                    }
                    val radius = thumbnailCornerRadius * lyrics / artworkScale
                    if (radius > 0f) {
                        coverPath.rewind()
                        coverPath.addSquircleRect(source.width, source.height, radius, squircleEnabled = squircleEnabled)
                        coverPath.asAndroidPath().offset(source.left, source.top)
                    }
                    val fadingMask = cover.mask?.takeIf { reveal in 1..254 }
                    val maskLayer = if (fadingMask != null) {
                        canvas.saveLayer(
                            source.left, source.top, source.right, source.bottom,
                            if (multiple) addLayerPaint else null,
                        )
                    } else -1
                    coverPaint.xfermode = if (multiple && maskLayer < 0) add else null
                    coverPaint.shader = if (reveal == 0) cover.feathered ?: cover.sharp else cover.sharp
                    coverPaint.alpha = (255 * entry.alpha * coverOpacity).roundToInt()
                    if (radius > 0f) {
                        canvas.drawPath(coverPath.asAndroidPath(), coverPaint)
                    } else {
                        canvas.drawRect(source.left, source.top, source.right, source.bottom, coverPaint)
                    }
                    if (fadingMask != null) {
                        maskPaint.shader = fadingMask
                        canvas.drawRect(source.left, source.top, source.right, source.bottom, maskPaint)
                        canvas.restoreToCount(maskLayer)
                    }
                    if (transform >= 0) canvas.restoreToCount(transform)
                }
                coverPaint.shader = null
                maskPaint.shader = null
                if (blendLayer >= 0) canvas.restoreToCount(blendLayer)
            }
        }
    })
}

internal class ImmersiveRaster(
    bitmap: Bitmap,
    revealed: Bitmap?,
    val artworkFrame: IntRect? = null,
) {
    val size = IntSize(bitmap.width, bitmap.height)
    val original = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
    val revealed = revealed?.let { BitmapShader(it, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP) }
}

internal class ImmersiveArtworkBackdrop(val palette: ImmersiveArtworkPalette, private val field: ImmersiveColorField) {
    val preview = field.preview()
    private var positionedPreview: Pair<ImmersiveBackdropRasterSpec, ImmersiveRaster>? = null
    private var prepared by mutableStateOf<Pair<ImmersiveBackdropRasterSpec, ImmersiveRaster>?>(null)
    var detailAlpha by mutableFloatStateOf(1f)
        private set

    fun previewFor(target: ImmersiveBackdropRasterSpec?): ImmersiveRaster {
        if (target == null) return preview
        positionedPreview?.takeIf { it.first == target }?.let { return it.second }
        // Render a small texture in this viewport's geometry while the detailed blur is pending.
        val (size, frame, blur) = target
        val coarse = immersiveRasterGeometry(
            Size(size.width.toFloat(), size.height.toFloat()),
            Rect(frame.left.toFloat(), frame.top.toFloat(), frame.right.toFloat(), frame.bottom.toFloat()),
            blur.toFloat(),
            maxEdge = 48,
        )?.copy(revealsLyrics = target.revealsLyrics) ?: return preview
        return field.renderRaster(coarse, palette.dark).also { positionedPreview = target to it }
    }

    fun rasterFor(target: ImmersiveBackdropRasterSpec?): ImmersiveRaster? =
        prepared?.takeIf { it.first == target }?.second

    suspend fun prepareRaster(currentGeometry: () -> ImmersiveBackdropRasterSpec?) {
        while (true) {
            val target = currentGeometry() ?: return
            if (rasterFor(target) != null) return
            val next = withContext(Dispatchers.Default) { field.render(target, palette.dark) }
            // A resize can finish while this song's old geometry is still being rendered.
            if (currentGeometry() == target) {
                if (rasterFor(target) != null) return
                val refine = positionedPreview?.first == target
                detailAlpha = if (refine) 0f else 1f
                prepared = target to next
                if (refine) {
                    try {
                        animate(0f, 1f, animationSpec = tween(180)) { alpha, _ ->
                            if (rasterFor(target) === next) detailAlpha = alpha
                        }
                    } finally {
                        if (rasterFor(target) === next) detailAlpha = 1f
                    }
                }
                return
            }
        }
    }
}

@Composable
internal fun rememberImmersiveArtworkBackdrops(
    appDark: Boolean,
    forcedDark: Boolean? = null,
    allowRectangular: Boolean = false,
): ImmersiveArtworkBackdrops {
    val currentAppDark = rememberUpdatedState(appDark)
    return remember(forcedDark, allowRectangular) {
        ImmersiveArtworkBackdrops(currentAppDark, forcedDark, allowRectangular)
    }
}

internal class ImmersiveArtworkBackdrops(
    appDark: State<Boolean>,
    private val forcedDark: Boolean? = null,
    val allowRectangular: Boolean = false,
) {
    val fallback by derivedStateOf { immersiveArtworkPalette(null, appDark.value, forcedDark = forcedDark) }
    var placement: ImmersiveCoverLayout? = null
    private val entries = WeakHashMap<Bitmap, ImmersiveArtworkBackdrop?>()
    private var revision by mutableIntStateOf(0)

    operator fun get(bitmap: Bitmap): ImmersiveArtworkBackdrop? = if (revision == 0) null else entries[bitmap]

    fun preparedPalette(bitmap: Bitmap): ImmersiveArtworkPalette? =
        if (revision != 0 && entries.containsKey(bitmap)) entries[bitmap]?.palette ?: fallback else null

    fun geometryFor(bitmap: Bitmap): ImmersiveBackdropRasterSpec? =
        placement?.backdropGeometry(bitmap.width, bitmap.height, allowRectangular)

    suspend fun prepare(bitmap: Bitmap, waitForRaster: Boolean = true) {
        if (entries.containsKey(bitmap)) {
            if (waitForRaster) entries[bitmap]?.prepareRaster { geometryFor(bitmap) }
            return
        }
        val backdrop = withContext(Dispatchers.Default) {
            createImmersiveBackdrop(bitmap, forcedDark, allowRectangular)
        }
        if (waitForRaster) backdrop?.prepareRaster { geometryFor(bitmap) }
        entries[bitmap] = backdrop
        revision++
    }
}

private fun createImmersiveBackdrop(
    source: Bitmap,
    forcedDark: Boolean?,
    allowRectangular: Boolean,
): ImmersiveArtworkBackdrop? =
    withPlaybackArtworkSample(source, cropToSquare = !allowRectangular) { sampled ->
        val colors = sampled.samplePlaybackArtworkColors() ?: return@withPlaybackArtworkSample null
        val palette = immersiveArtworkPalette(
            artworkColor = colors.edgeColor ?: sampled.extractArtworkColor(),
            appDark = false,
            lightCoverage = colors.lightCoverage,
            forcedDark = forcedDark,
        )
        val size = sampled.width
        val pixels = IntArray(size * size)
        sampled.getPixels(pixels, 0, size, 0, 0, size, size)
        val neutral = if (palette.dark) Color(0xFF1C1C1E) else Color(0xFFF2F2F7)
        val field = ImmersiveColorField(immersiveBackdropColorGrid(pixels, size, neutral, palette.dark))
        ImmersiveArtworkBackdrop(palette, field)
    }

internal fun immersiveBackdropColorGrid(pixels: IntArray, size: Int, fallback: Color, dark: Boolean = true): List<Color> {
    val cellSize = size / ImmersiveColorGridSize
    val cellPixels = cellSize * cellSize
    val coverage = FloatArray(ImmersiveColorGridSize * ImmersiveColorGridSize)
    val grid = List(ImmersiveColorGridSize * ImmersiveColorGridSize) { cell ->
        val left = cell % ImmersiveColorGridSize * cellSize
        val top = cell / ImmersiveColorGridSize * cellSize
        var red = 0f
        var green = 0f
        var blue = 0f
        var alpha = 0f
        for (row in top until top + cellSize) {
            for (column in left until left + cellSize) {
                val pixel = Color(pixels[row * size + column])
                alpha += pixel.alpha
                red += pixel.red * pixel.alpha
                green += pixel.green * pixel.alpha
                blue += pixel.blue * pixel.alpha
            }
        }
        coverage[cell] = alpha / cellPixels
        if (alpha == 0f) fallback else Color(red / alpha, green / alpha, blue / alpha)
    }
    if (dark) return grid.mapIndexed { index, color -> mixImmersiveRgb(fallback, color, coverage[index]) }
    val labs = grid.map { it.convert(ColorSpaces.Oklab) }
    return grid.mapIndexed { index, color ->
        val opacity = coverage[index]
        if (opacity == 0f) return@mapIndexed fallback
        val luminance = color.luminance()
        if (luminance >= 0.38f) return@mapIndexed mixImmersiveRgb(fallback, color, opacity)
        val lab = labs[index]
        val lift = ((0.38f - luminance) / 0.12f).coerceAtMost(1f)
        val x = index % ImmersiveColorGridSize
        val y = index / ImmersiveColorGridSize
        var a = 0f
        var b = 0f
        var weight = 0f
        for (row in maxOf(0, y - 2)..minOf(ImmersiveColorGridLastIndex, y + 2)) {
            for (column in maxOf(0, x - 2)..minOf(ImmersiveColorGridLastIndex, x + 2)) {
                val neighborIndex = row * ImmersiveColorGridSize + column
                val neighbor = labs[neighborIndex]
                val chroma = hypot(neighbor.green, neighbor.blue)
                if (neighbor.red <= 0.12f || chroma <= 0.015f) continue
                val dx = column - x
                val dy = row - y
                val w = coverage[neighborIndex] * ((chroma - 0.015f) / 0.03f).coerceAtMost(1f) /
                    (1 + dx * dx + dy * dy)
                a += w * neighbor.green
                b += w * neighbor.blue
                weight += w
            }
        }
        val blend = (1f - lab.red / 0.4f).coerceAtLeast(0f) * 0.65f * lift
        a = lab.green + ((if (weight > 0f) a / weight else 0f) - lab.green) * blend
        b = lab.blue + ((if (weight > 0f) b / weight else 0f) - lab.blue) * blend
        val chroma = hypot(a, b)
        val scale = if (chroma > 0.14f) 1f - (1f - 0.14f / chroma) * lift else 1f
        val tint = lab.copy(green = a * scale, blue = b * scale)
        var low = lab.red
        var high = 1f
        repeat(15) {
            val mid = (low + high) / 2
            if (tint.copy(red = mid).convert(ColorSpaces.Srgb).luminance() >= 0.38f) high = mid else low = mid
        }
        val lifted = mixImmersiveRgb(color, tint.copy(red = high).convert(ColorSpaces.Srgb), ImmersiveToneStrength)
        mixImmersiveRgb(fallback, lifted, opacity)
    }
}

private fun immersiveBackdropBlur(
    source: IntArray,
    width: Int,
    height: Int,
    radius: Int,
    checkActive: () -> Unit,
): IntArray {
    // A separable triangular kernel. Keep the horizontal sum unrounded for the vertical pass.
    val taps = 2 * radius + 1
    val weights = IntArray(taps) { radius + 1 - kotlin.math.abs(it - radius) }
    val xSamples = IntArray(width * taps) { (it / taps + it % taps - radius).coerceIn(0, width - 1) }
    val ySamples = IntArray(height * taps) { (it / taps + it % taps - radius).coerceIn(0, height - 1) * width }
    val weight = (radius + 1) * (radius + 1)
    val divisor = weight * weight
    val horizontal = IntArray(source.size)
    val output = IntArray(source.size) { 0xff000000.toInt() }
    for (shift in 0..16 step 8) {
        for (y in 0 until height) {
            checkActive()
            val start = y * width
            for (x in 0 until width) {
                var sum = 0
                for (i in weights.indices) {
                    val pixel = source[start + xSamples[x * taps + i]]
                    sum += ((pixel ushr shift) and 255) * weights[i]
                }
                horizontal[start + x] = sum
            }
        }
        for (y in 0 until height) {
            checkActive()
            for (x in 0 until width) {
                var sum = 0
                for (i in weights.indices) sum += horizontal[ySamples[y * taps + i] + x] * weights[i]
                val index = y * width + x
                output[index] = output[index] or (((sum + divisor / 2) / divisor) shl shift)
            }
        }
    }
    return output
}

internal fun immersiveLyricsGradient(pixels: IntArray, width: Int, mean: Color): List<Color> {
    val height = pixels.size / width
    fun averageRow(start: Int): Color {
        var red = 0f
        var green = 0f
        var blue = 0f
        for (x in 0 until width) {
            val color = Color(pixels[start + x])
            red += color.red
            green += color.green
            blue += color.blue
        }
        return Color(red / width, green / width, blue / width, colorSpace = ColorSpaces.ExtendedSrgb)
    }
    // Interpolate across the viewport so neither artwork edge anchors a band in the lyric backdrop.
    val upper = averageRow(0)
    val lower = averageRow(pixels.size - width)
    return List(height) { row ->
        val progress = row.toFloat() / (height - 1).coerceAtLeast(1)
        val edge = if (progress <= 0.5f) upper else lower
        val mix = smoothImmersiveBlend(2 * minOf(progress, 1f - progress))
        Color(
            red = edge.red + (mean.red - edge.red) * mix,
            green = edge.green + (mean.green - edge.green) * mix,
            blue = edge.blue + (mean.blue - edge.blue) * mix,
            colorSpace = ColorSpaces.ExtendedSrgb,
        )
    }
}

private fun halfChannel(value: Float): Short = Half.toHalf(value.coerceIn(0f, 1f))

private fun immersiveLyricsTexture(
    gradient: List<Color>,
    transform: (Color) -> Color = { it },
): Bitmap {
    // The gradient is constant across each row. Keep its precision through bitmap filtering.
    val bitmap = Bitmap.createBitmap(
        1, gradient.size, Bitmap.Config.RGBA_F16, false, ColorSpace.get(ColorSpace.Named.EXTENDED_SRGB),
    )
    val pixels = ShortBuffer.allocate(bitmap.byteCount / Short.SIZE_BYTES)
    val rowStride = bitmap.rowBytes / Short.SIZE_BYTES
    val opaque = halfChannel(1f)
    gradient.forEachIndexed { row, sample ->
        val color = transform(sample)
        val start = row * rowStride
        pixels.put(start, halfChannel(color.red))
        pixels.put(start + 1, halfChannel(color.green))
        pixels.put(start + 2, halfChannel(color.blue))
        pixels.put(start + 3, opaque)
    }
    bitmap.copyPixelsFromBuffer(pixels)
    return bitmap
}

internal class ImmersiveColorField(private val cells: List<Color>) {
    private val horizontal = smoothGrid(cells, true)
    private val vertical = smoothGrid(cells, false)
    private val soft = smoothGrid(horizontal, false)
    private val across = fitGrid(vertical, true)
    private val down = fitGrid(horizontal, false)
    private val mean = Color(cells.map { it.red }.average().toFloat(), cells.map { it.green }.average().toFloat(),
        cells.map { it.blue }.average().toFloat())

    fun preview(): ImmersiveRaster {
        val edge = ImmersiveColorGridSize
        val pixels = IntArray(soft.size) { soft[it].toArgb() }
        val original = Bitmap.createBitmap(pixels, edge, edge, Bitmap.Config.ARGB_8888)
        val revealed = immersiveLyricsTexture(immersiveLyricsGradient(pixels, edge, mean))
        return ImmersiveRaster(original, revealed)
    }

    private fun smoothGrid(source: List<Color>, horizontal: Boolean): List<Color> = List(source.size) { index ->
        val i = if (horizontal) index % ImmersiveColorGridSize else index / ImmersiveColorGridSize
        val stride = if (horizontal) 1 else ImmersiveColorGridSize
        var red = 0f
        var green = 0f
        var blue = 0f
        var total = 0
        for (offset in maxOf(-4, -i)..minOf(4, ImmersiveColorGridLastIndex - i)) {
            val weight = 5 - kotlin.math.abs(offset)
            total += weight
            val sample = source[index + stride * offset]
            red += sample.red * weight
            green += sample.green * weight
            blue += sample.blue * weight
        }
        Color(red / total, green / total, blue / total)
    }

    // Least-squares color ramp along each row or column of the smoothed grid.
    private fun fitGrid(source: List<Color>, horizontal: Boolean): List<Color> {
        val result = source.toMutableList()
        val stride = if (horizontal) 1 else ImmersiveColorGridSize
        val positions = IntArray(ImmersiveColorGridSize) { 2 * it - ImmersiveColorGridLastIndex }
        val variance = positions.sumOf { it * it }
        for (line in positions.indices) {
            val start = if (horizontal) line * ImmersiveColorGridSize else line
            val row = List(ImmersiveColorGridSize) { source[start + it * stride] }
            fun channel(at: Int, component: (Color) -> Float): Float {
                var sum = 0f
                var slope = 0f
                for (i in row.indices) {
                    val v = component(row[i])
                    sum += v
                    slope += v * positions[i]
                }
                return (sum / ImmersiveColorGridSize + slope * positions[at] / variance).coerceIn(0f, 1f)
            }
            for (i in row.indices) result[start + i * stride] =
                Color(channel(i) { it.red }, channel(i) { it.green }, channel(i) { it.blue })
        }
        return result
    }

    fun sample(x: Float, y: Float): Color {
        val u = x.coerceIn(0f, 1f)
        val v = y.coerceIn(0f, 1f)
        val dx = x - u
        val dy = y - v
        val distance = hypot(dx, dy)
        if (distance == 0f) return sampleGrid(cells, u, v)
        val direction = dy * dy / (distance * distance)
        val corner = dx != 0f && dy != 0f
        // At a corner, bring each adjacent edge into the diagonal instead of clamping
        // both samples to the single corner texel. At either axis this reduces to its edge.
        val sideY = if (corner) v - dy.coerceIn(-0.25f, 0.25f) else v
        val sideX = if (corner) u - dx.coerceIn(-0.25f, 0.25f) else u
        val edge = if (corner) {
            mixImmersiveRgb(sampleGrid(cells, u, sideY), sampleGrid(cells, sideX, v), direction)
        } else sampleGrid(cells, u, v)
        fun directional(a: Float, b: Float) =
            mixImmersiveRgb(sampleGrid(down, a, b), sampleGrid(across, a, b), direction)
        val spread = smoothImmersiveBlend(distance / 0.15f)
        val softened = if (corner) {
            mixImmersiveRgb(sampleGrid(soft, u, sideY), sampleGrid(soft, sideX, v), direction)
        } else sampleGrid(soft, u, v)
        val ramp = if (corner) {
            mixImmersiveRgb(sampleGrid(down, u, sideY), sampleGrid(across, sideX, v), direction)
        } else directional(u, v)
        val outer = mixImmersiveRgb(softened, ramp, spread)
        val innerX = u - dx * 0.25f / distance
        val innerY = v - dy * 0.25f / distance
        val inner = mixImmersiveRgb(sampleGrid(soft, innerX, innerY), directional(innerX, innerY), spread)
        fun difference(color: Color) = maxOf(kotlin.math.abs(edge.red - color.red),
            kotlin.math.abs(edge.green - color.green), kotlin.math.abs(edge.blue - color.blue))
        val contrast = smoothImmersiveBlend(maxOf(difference(softened), difference(ramp)) * 2.3181818f)
        val local = mixImmersiveRgb(edge, outer, smoothImmersiveBlend(distance / (0.24f - 0.18f * contrast)))
        val gain = distance / (distance + 0.25f)
        fun extend(base: Float, a: Float, b: Float) =
            (base + ((a - b) * gain).coerceIn(-20f / 255, 20f / 255)).coerceIn(0f, 1f)
        val extended = Color(extend(local.red, outer.red, inner.red), extend(local.green, outer.green, inner.green),
            extend(local.blue, outer.blue, inner.blue))
        return mixImmersiveRgb(extended, mean, 0.82f * smoothImmersiveBlend(distance / 0.55f))
    }

    suspend fun render(geometry: ImmersiveBackdropRasterSpec, dark: Boolean): ImmersiveRaster {
        val context = coroutineContext
        return renderRaster(geometry, dark, context::ensureActive)
    }

    fun renderPixels(geometry: ImmersiveBackdropRasterSpec, dark: Boolean, checkActive: () -> Unit = {}): IntArray {
        val (width, height) = geometry.size
        val frame = geometry.frame
        val source = IntArray(width * height)
        for (row in 0 until height) {
            checkActive()
            val y = (row + 0.5f - frame.top) / frame.height
            for (column in 0 until width) {
                val x = (column + 0.5f - frame.left) / frame.width
                source[row * width + column] = sample(x, y).toArgb()
            }
        }
        val pixels = immersiveBackdropBlur(source, width, height, geometry.blur, checkActive)
        val neutral = if (dark) Color.Black else Color.White
        val strength = if (dark) 0.34f else 0.30f
        fun edgeTravel(p: Float, start: Int, end: Int, extent: Int) = when {
            p < start -> 1f - p / start
            p > end -> (p - end) / (extent - end)
            else -> 0f
        }
        val horizontalTravel = FloatArray(width) { edgeTravel(it + 0.5f, frame.left, frame.right, width) }
        for (row in 0 until height) {
            checkActive()
            val verticalTravel = edgeTravel(row + 0.5f, frame.top, frame.bottom, height)
            for (column in 0 until width) {
                val amount = immersiveOuterShade(horizontalTravel[column], verticalTravel, strength)
                val i = row * width + column
                if (amount < 1f) pixels[i] = mixImmersiveRgb(neutral, Color(pixels[i]), amount).toArgb()
            }
        }
        return pixels
    }

    fun renderRaster(geometry: ImmersiveBackdropRasterSpec, dark: Boolean, checkActive: () -> Unit = {}): ImmersiveRaster {
        val (width, height) = geometry.size
        val pixels = renderPixels(geometry, dark, checkActive)
        val original = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        if (!geometry.revealsLyrics) return ImmersiveRaster(original, null, geometry.frame)

        val chroma = cells.map { maxOf(it.red, it.green, it.blue) - minOf(it.red, it.green, it.blue) }.average().toFloat()
        val threshold = if (dark) 0.62f + 0.13f * smoothImmersiveBlend((chroma - 0.06f) / 0.14f)
            else 1f - Math.cbrt(0.38).toFloat()
        val knee = if (dark) 0.075f else 0.22f
        val revealed = immersiveLyricsTexture(immersiveLyricsGradient(pixels, width, mean)) { color ->
            checkActive()
            val lab = color.convert(ColorSpaces.Oklab)
            val excess = (if (dark) lab.red else 1f - lab.red) - threshold
            if (excess <= 0f) color else {
                val reduction = (excess - excess / (1f + excess / knee)) * ImmersiveToneStrength
                lab.copy(red = lab.red + if (dark) -reduction else reduction).convert(ColorSpaces.ExtendedSrgb)
            }
        }
        return ImmersiveRaster(original, revealed, geometry.frame)
    }
}

internal fun immersiveOuterShade(horizontalTravel: Float, verticalTravel: Float, strength: Float): Float =
    (1f - strength * horizontalTravel) * (1f - strength * verticalTravel)

private fun sampleGrid(field: List<Color>, x: Float, y: Float): Color {
    val gx = (x * ImmersiveColorGridSize - 0.5f).coerceIn(0f, ImmersiveColorGridLastIndex.toFloat())
    val gy = (y * ImmersiveColorGridSize - 0.5f).coerceIn(0f, ImmersiveColorGridLastIndex.toFloat())
    val left = gx.toInt()
    val right = (left + 1).coerceAtMost(ImmersiveColorGridLastIndex)
    val top = gy.toInt() * ImmersiveColorGridSize
    val bottom = (gy.toInt() + 1).coerceAtMost(ImmersiveColorGridLastIndex) * ImmersiveColorGridSize
    return mixImmersiveRgb(
        mixImmersiveRgb(field[top + left], field[top + right], gx - left),
        mixImmersiveRgb(field[bottom + left], field[bottom + right], gx - left), gy % 1f)
}

private fun mixImmersiveRgb(from: Color, to: Color, fraction: Float): Color = Color(
    red = from.red + (to.red - from.red) * fraction,
    green = from.green + (to.green - from.green) * fraction,
    blue = from.blue + (to.blue - from.blue) * fraction,
)

private fun smoothImmersiveBlend(value: Float): Float {
    val fraction = value.coerceIn(0f, 1f)
    return fraction * fraction * (3f - 2f * fraction)
}
