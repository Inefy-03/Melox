package com.melox.player.ui.component.playback

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Shader
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PorterDuff
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.round
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported

private const val DYNAMIC_FLOW_FRAME_INTERVAL_NANOS = 1_000_000_000L / 30
internal const val DYNAMIC_FLOW_DEFAULT_SPEED_TENTHS = 10
private const val DYNAMIC_FLOW_DEFAULT_BLUR = 60f
private const val DYNAMIC_FLOW_FRAME_BUFFER_COUNT = 3
private const val DYNAMIC_FLOW_MESH_COLUMNS = 5
private const val DYNAMIC_FLOW_MESH_ROWS = 5
private const val DYNAMIC_FLOW_MESH_TEMPLATE_COUNT = 6
private const val DYNAMIC_FLOW_MESH_INTERIOR_OFFSET = 0.20f
private const val DYNAMIC_FLOW_MESH_EDGE_OFFSET = 0.06f
private const val DYNAMIC_FLOW_MESH_CORNER_OFFSET = 0.04f
private const val DYNAMIC_FLOW_MESH_DRIFT = 0.63f
private const val DYNAMIC_FLOW_PREVIOUS_FRAME_ALPHA = 64
private const val DYNAMIC_FLOW_HIGH_PRECISION_CHANNEL_SHIFT = 8
private const val DYNAMIC_FLOW_HIGH_PRECISION_CHANNEL_MASK = 0xffffL
internal const val DYNAMIC_FLOW_ARTWORK_SATURATION = 2.5f
internal const val DYNAMIC_FLOW_BACKGROUND_DARKEN_AMOUNT = 0.25f
private val DynamicFlowFallbackColor = Color(0xFF242424)
private val DynamicFlowLightFallbackColor = Color(0xFFF2F2F2)

internal data class DynamicFlowForeground(val color: Color, val lightFraction: Float) {
    fun interpolateTo(target: DynamicFlowForeground, fraction: Float): DynamicFlowForeground = when {
        this == target || fraction <= 0f -> this
        fraction >= 1f -> target
        else -> DynamicFlowForeground(
            color = if (color == target.color) color else lerp(color, target.color, fraction),
            lightFraction = lerp(lightFraction, target.lightFraction, fraction),
        )
    }
}

@Stable
internal class DynamicFlowBackgroundState {
    internal val displayedFrame: Bitmap? get() = currentLayer?.frame
    internal val outgoingFrame: Bitmap? get() = previousLayer?.frame
    private var currentLayer: FrameLayer? = null
    private var previousLayer: FrameLayer? = null
    private val shaderMatrix = Matrix()
    private var frameViewportSize = IntSize.Zero
    private var frameDensityDpi = 0
    private var viewportRenderer: ((IntSize, Int) -> Bitmap)? = null
    internal var elapsedMillis: Long = 0L
    internal var frameRevision by mutableIntStateOf(0)
        private set
    internal var foreground by mutableStateOf<DynamicFlowForeground?>(null)
        private set
    private var startForeground: DynamicFlowForeground? = null
    private var targetForeground: DynamicFlowForeground? = null

    internal fun publishFrame(
        frame: Bitmap,
        viewportSize: IntSize = frameViewportSize,
        densityDpi: Int = frameDensityDpi,
    ) {
        frameViewportSize = viewportSize
        frameDensityDpi = densityDpi
        currentLayer = FrameLayer(frame)
        previousLayer = null
        frameRevision += 1
    }

    internal fun beginTransition(
        frame: Bitmap,
        fallbackColor: Color = DynamicFlowFallbackColor,
        viewportSize: IntSize = frameViewportSize,
        densityDpi: Int = frameDensityDpi,
        foregroundTarget: DynamicFlowForeground? = null,
    ) {
        freezeTransition()
        previousLayer = currentLayer ?: FrameLayer(Bitmap.createBitmap(
            1, 1, Bitmap.Config.ARGB_8888,
        ).apply { eraseColor(fallbackColor.toArgb()) })
        frameViewportSize = viewportSize
        frameDensityDpi = densityDpi
        currentLayer = FrameLayer(frame).also { it.paint.alpha = 0 }
        targetForeground = foregroundTarget
        startForeground = foregroundTarget?.let { foreground ?: it }
        foreground = startForeground
        frameRevision += 1
    }

    internal fun finishTransition() {
        // A resize during the fade may already have replaced the target.
        previousLayer = null
        frameRevision += 1
    }

    internal fun setViewportRenderer(renderer: ((IntSize, Int) -> Bitmap)?) {
        viewportRenderer = renderer
    }

    internal fun prepareViewport(size: IntSize, densityDpi: Int) {
        if (size.width <= 0 || size.height <= 0 ||
            size == frameViewportSize && densityDpi == frameDensityDpi
        ) return
        val renderer = viewportRenderer ?: return
        if (currentLayer == null || !sameDynamicFlowRaster(frameViewportSize, frameDensityDpi, size, densityDpi)) {
            val alpha = currentLayer?.paint?.alpha ?: 255
            // Only a different working raster needs new pixels before this draw.
            currentLayer = FrameLayer(renderer(size, densityDpi)).also { it.paint.alpha = alpha }
        }
        frameViewportSize = size
        frameDensityDpi = densityDpi
    }

    internal fun updateTransition(progress: Float) {
        val paint = currentLayer?.paint ?: return
        val alpha = (progress.coerceIn(0f, 1f) * 255f).roundToInt()
        if (paint.alpha == alpha) return
        paint.alpha = alpha
        val start = startForeground
        val target = targetForeground
        if (start != null && target != null && start != target) {
            foreground = start.interpolateTo(target, alpha / 255f)
        }
        frameRevision += 1
    }

    // A cancelled fade is flattened once, before its source buffers can be reused.
    internal fun freezeTransition() {
        if (previousLayer == null) return
        val current = displayedFrame ?: return
        val snapshot = Bitmap.createBitmap(
            current.width,
            current.height,
            Bitmap.Config.ARGB_8888,
        )
        Canvas(snapshot).apply {
            drawColor(DynamicFlowFallbackColor.toArgb())
            drawTo(this, snapshot.width.toFloat(), snapshot.height.toFloat())
        }
        publishFrame(snapshot)
    }

    internal fun drawTo(canvas: Canvas, width: Float, height: Float) {
        fun draw(layer: FrameLayer?) {
            if (layer == null) return
            layer.fit(shaderMatrix, width, height)
            canvas.drawRect(0f, 0f, width, height, layer.paint)
        }
        draw(previousLayer)
        draw(currentLayer)
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    internal fun drawDitheredTo(
        canvas: Canvas,
        width: Float,
        height: Float,
        painter: DynamicFlowDitherPainter,
        lightFraction: Float = 0f,
    ): Boolean {
        val current = currentLayer ?: return false
        val progress = current.paint.alpha / 255f
        val currentShader = current.fit(shaderMatrix, width, height, linear = true)
        val previousShader = if (progress < 1f) {
            previousLayer?.fit(shaderMatrix, width, height, linear = true)
        } else null
        painter.draw(
            canvas, width, height, currentShader, previousShader, progress,
            lightFraction = lightFraction,
        )
        return true
    }

    private class FrameLayer(val frame: Bitmap) {
        val paint = Paint(Paint.FILTER_BITMAP_FLAG)
        private var fittedShader: BitmapShader? = null
        private var fittedWidth = Float.NaN
        private var fittedHeight = Float.NaN
        private var linearFiltering = false

        fun fit(matrix: Matrix, width: Float, height: Float, linear: Boolean = false): BitmapShader {
            val filter = linearFiltering || linear
            val existing = fittedShader
            if (existing != null && fittedWidth == width && fittedHeight == height && filter == linearFiltering) {
                return existing
            }
            // A bound RuntimeShader input retains its native shader and matrix.
            val shader = BitmapShader(frame, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            if (filter && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                shader.setFilterMode(BitmapShader.FILTER_MODE_LINEAR)
            }
            val scale = max(width / frame.width, height / frame.height)
            matrix.setScale(scale, scale)
            matrix.postTranslate((width - frame.width * scale) / 2f, (height - frame.height * scale) / 2f)
            shader.setLocalMatrix(matrix)
            fittedWidth = width
            fittedHeight = height
            linearFiltering = filter
            fittedShader = shader
            paint.shader = shader
            return shader
        }
    }
}

@Composable
internal fun rememberDynamicFlowBackgroundState(): DynamicFlowBackgroundState =
    remember { DynamicFlowBackgroundState() }

/** Multi-layer cover background. */
@Composable
internal fun DynamicFlowBackground(
    state: DynamicFlowBackgroundState,
    artwork: DynamicFlowArtwork?,
    animate: Boolean,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    artworkLoading: Boolean = false,
    dark: Boolean = true,
    onFrameReady: () -> Unit = {},
    foregroundTarget: DynamicFlowForeground? = null,
) {
    val fallbackColor = if (dark) DynamicFlowFallbackColor else DynamicFlowLightFallbackColor
    val densityDpi = LocalContext.current.resources.displayMetrics.densityDpi
    val lifecycleState by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val animationEnabled by rememberUpdatedState(
        animate && lifecycleState.isAtLeast(Lifecycle.State.RESUMED),
    )
    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    val currentDensityDpi by rememberUpdatedState(densityDpi)
    val frameBufferPool = remember { DynamicFlowFrameBufferPool() }
    val ditherPainter = remember {
        if (isRuntimeShaderSupported()) DynamicFlowDitherPainter() else null
    }
    val targetLight = if (dark) 0f else 1f
    val scrim = remember(targetLight) { dynamicFlowScrim(targetLight) }

    DisposableEffect(state) {
        onDispose { state.setViewportRenderer(null) }
    }
    LaunchedEffect(artwork, artworkLoading, backgroundColor, dark, foregroundTarget) {
        if (artworkLoading) return@LaunchedEffect
        state.freezeTransition()
        // Keep the outgoing image uniformly cropped while the new source takes over the pool.
        state.setViewportRenderer(null)
        val initialSize = snapshotFlow { viewportSize }.first { it.width > 0 && it.height > 0 }
        val initialDensity = currentDensityDpi
        val initialTime = state.elapsedMillis
        val visible = state.displayedFrame
        val source = DynamicFlowSource(artwork, backgroundColor, dark, frameBufferPool)
        val target = withContext(Dispatchers.Default) {
            ensureActive()
            source.render(initialSize, initialDensity, initialTime, visible, resetHistory = true)
        }
        state.beginTransition(target, fallbackColor = fallbackColor,
            viewportSize = initialSize, densityDpi = initialDensity, foregroundTarget = foregroundTarget)
        if (artwork != null) {
            state.setViewportRenderer { size, density ->
                source.render(size, density, state.elapsedMillis, state.displayedFrame, state.outgoingFrame)
            }
        }
        Animatable(0f).animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = PLAYBACK_BACKGROUND_TRANSITION_DURATION_MILLIS,
                easing = PLAYER_TRACK_ARTWORK_CROSSFADE_EASING,
            ),
        ) {
            state.updateTransition(value)
        }
        state.finishTransition()
        onFrameReady()
        if (artwork == null) return@LaunchedEffect

        var previousFrameNanos: Long? = null
        while (true) {
            if (!animationEnabled) {
                previousFrameNanos = null
                // prepareViewport owns paused resizes, including the first draw after rotation.
                snapshotFlow { animationEnabled }.first { it }
            }
            val frameNanos = withFrameNanos { it }
            if (!animationEnabled || !shouldRenderDynamicFlowFrame(previousFrameNanos, frameNanos)) continue
            val size = viewportSize
            if (size.width <= 0 || size.height <= 0) continue
            val density = currentDensityDpi
            val elapsed = advanceDynamicFlowClockMillis(state.elapsedMillis, previousFrameNanos, frameNanos)
            state.elapsedMillis = elapsed
            previousFrameNanos = frameNanos
            val displayed = state.displayedFrame
            val frame = withContext(Dispatchers.Default) {
                source.render(size, density, elapsed, displayed)
            }
            if (displayed === state.displayedFrame && sameDynamicFlowRaster(size, density, viewportSize, currentDensityDpi)) {
                state.publishFrame(frame, viewportSize, currentDensityDpi)
            }
        }
    }

    Box(
        modifier = modifier
            .background(fallbackColor)
            .clipToBounds()
            .onSizeChanged { viewportSize = it },
    ) {
        ComposeCanvas(modifier = Modifier.fillMaxSize()) {
            // Snapshot observation stays in the draw phase, so frame publication
            // invalidates only this background node.
            state.frameRevision
            state.prepareViewport(IntSize(size.width.roundToInt(), size.height.roundToInt()), densityDpi)
            val canvas = drawContext.canvas.nativeCanvas
            val light = if (foregroundTarget != null) state.foreground?.lightFraction ?: targetLight else targetLight
            val dithered = isRuntimeShaderSupported() && ditherPainter != null && canvas.isHardwareAccelerated &&
                state.drawDitheredTo(canvas, size.width, size.height, ditherPainter, lightFraction = light)
            if (!dithered) {
                state.drawTo(canvas, size.width, size.height)
                drawRect(if (light == targetLight) scrim else dynamicFlowScrim(light))
            }
        }
    }
}

private fun dynamicFlowScrim(lightFraction: Float): Brush {
    val color = Color(lightFraction, lightFraction, lightFraction)
    return Brush.verticalGradient(
        colors = listOf(color.copy(alpha = 0.18f), color.copy(alpha = 0f), color.copy(alpha = 0.30f)),
    )
}

internal fun scaledDynamicFlowTimeMs(elapsedMillis: Long, speedTenths: Int): Long =
    elapsedMillis.coerceAtLeast(0L) * speedTenths.coerceIn(5, 60) / 10L

internal fun advanceDynamicFlowClockMillis(
    elapsedMillis: Long,
    previousFrameNanos: Long?,
    frameNanos: Long,
): Long {
    if (previousFrameNanos == null) return elapsedMillis.coerceAtLeast(0L)
    val deltaMillis = ((frameNanos - previousFrameNanos).coerceAtLeast(0L)) / 1_000_000L
    return elapsedMillis.coerceAtLeast(0L) + deltaMillis
}

private fun Bitmap.scaledForDynamicFlowSource(maxDimension: Int = 256): Bitmap {
    val longest = max(width, height)
    if (longest <= maxDimension || longest <= 0) return this
    val scale = maxDimension.toFloat() / longest
    return Bitmap.createScaledBitmap(
        this,
        (width * scale).roundToInt().coerceAtLeast(1),
        (height * scale).roundToInt().coerceAtLeast(1),
        true,
    )
}

internal fun dynamicFlowDownsampleFactor(densityDpi: Int): Float =
    if (densityDpi >= 420) 20f else 16f

internal fun dynamicFlowBlurRadius(blur: Float, densityDpi: Int): Int {
    val baseRadius = (
        ((blur.coerceIn(30f, 100f) - 30f) / 70f) * 17f + 8f
    ).roundToInt().coerceIn(8, 25)
    return if (densityDpi >= 420) {
        (baseRadius * 24f / dynamicFlowDownsampleFactor(densityDpi))
            .roundToInt()
            .coerceIn(8, 25)
    } else {
        baseRadius
    }
}

private fun dynamicFlowWorkingSize(viewport: IntSize, densityDpi: Int): IntSize {
    val downsample = dynamicFlowDownsampleFactor(densityDpi)
    return IntSize(
        ((viewport.width * 1.3f) / downsample).roundToInt().coerceAtLeast(1),
        ((viewport.height * 1.3f) / downsample).roundToInt().coerceAtLeast(1),
    )
}

internal fun sameDynamicFlowRaster(first: IntSize, firstDpi: Int, second: IntSize, secondDpi: Int): Boolean {
    if (first == second && firstDpi == secondDpi) return true
    return dynamicFlowBlurRadius(DYNAMIC_FLOW_DEFAULT_BLUR, firstDpi) ==
        dynamicFlowBlurRadius(DYNAMIC_FLOW_DEFAULT_BLUR, secondDpi) &&
        dynamicFlowWorkingSize(first, firstDpi) == dynamicFlowWorkingSize(second, secondDpi)
}

internal class DynamicFlowArtwork(artwork: Bitmap) {
    val cover = artwork.scaledForDynamicFlowSource()
    val meshSeed = cover.dynamicFlowMeshSeed()
}

/**
 * 用播放页 DynamicFlow 同一管线烘焙一帧静态流光图（桌面小组件与设置页预览共用）：
 * 输出尺寸与实时渲染的工作缓冲一致（按屏幕密度降采样），由调用方缩放到目标卡片。
 */
internal fun generateDynamicFlowStaticFrame(
    cover: Bitmap,
    dark: Boolean,
    widthPx: Int,
    heightPx: Int,
    densityDpi: Int,
): Bitmap {
    val artwork = DynamicFlowArtwork(cover)
    val backgroundColor = dynamicFlowBackgroundColor(artwork.cover, dark)
    val workingSize = dynamicFlowWorkingSize(IntSize(widthPx, heightPx), densityDpi)
    return DynamicFlowFrameBufferPool().render(
        displayedFrame = null,
        cover = artwork.cover,
        meshSeed = artwork.meshSeed,
        width = workingSize.width,
        height = workingSize.height,
        timeMillis = scaledDynamicFlowTimeMs(9_000L, DYNAMIC_FLOW_DEFAULT_SPEED_TENTHS),
        blurRadius = dynamicFlowBlurRadius(DYNAMIC_FLOW_DEFAULT_BLUR, densityDpi),
        washPrimaryArgb = dynamicFlowPrimaryWashColor(backgroundColor, dark).toArgb(),
        washSecondaryArgb = dynamicFlowSecondaryWashColor(dark).toArgb(),
        backgroundArgb = backgroundColor.toArgb(),
    )
}

private class DynamicFlowSource(
    artwork: DynamicFlowArtwork?,
    backgroundColor: Color,
    dark: Boolean,
    private val pool: DynamicFlowFrameBufferPool,
) {
    private val cover = artwork?.cover
    private val meshSeed = artwork?.meshSeed ?: 0
    private val washPrimaryArgb = dynamicFlowPrimaryWashColor(backgroundColor, dark).toArgb()
    private val washSecondaryArgb = dynamicFlowSecondaryWashColor(dark).toArgb()
    private val backgroundArgb = backgroundColor.toArgb()

    fun render(
        size: IntSize,
        density: Int,
        elapsedMillis: Long,
        displayed: Bitmap?,
        outgoing: Bitmap? = null,
        resetHistory: Boolean = false,
    ): Bitmap {
        if (cover == null) return Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).apply {
            eraseColor(backgroundArgb)
        }
        val workingSize = dynamicFlowWorkingSize(size, density)
        return pool.render(
            displayedFrame = displayed,
            cover = cover,
            meshSeed = meshSeed,
            width = workingSize.width,
            height = workingSize.height,
            timeMillis = scaledDynamicFlowTimeMs(elapsedMillis, DYNAMIC_FLOW_DEFAULT_SPEED_TENTHS),
            blurRadius = dynamicFlowBlurRadius(DYNAMIC_FLOW_DEFAULT_BLUR, density),
            washPrimaryArgb = washPrimaryArgb,
            washSecondaryArgb = washSecondaryArgb,
            backgroundArgb = backgroundArgb,
            outgoingFrame = outgoing,
            resetHistory = resetHistory,
        )
    }
}

internal class DynamicFlowFrameBufferPool {
    // render() is serialized. Only the finished frames need separate history buffers.
    private val sourceBuffer = DynamicFlowSourceBuffer()
    private val warpBuffer = DynamicFlowWarpBuffer()
    private val buffers = List(DYNAMIC_FLOW_FRAME_BUFFER_COUNT) { DynamicFlowFrameBuffer(warpBuffer) }
    private var mesh: DynamicFlowMesh? = null
    private var nextBufferIndex = 0
    private var previousCompleteFrame: Bitmap? = null

    @Synchronized
    fun resetHistory() {
        previousCompleteFrame = null
    }

    @Synchronized
    fun render(
        displayedFrame: Bitmap?,
        cover: Bitmap,
        meshSeed: Int,
        width: Int,
        height: Int,
        timeMillis: Long,
        blurRadius: Int,
        washPrimaryArgb: Int,
        washSecondaryArgb: Int,
        backgroundArgb: Int,
        outgoingFrame: Bitmap? = null,
        resetHistory: Boolean = false,
    ): Bitmap {
        if (resetHistory) previousCompleteFrame = null
        var bufferIndex = nextBufferIndex
        for (offset in buffers.indices) {
            val candidateIndex = (nextBufferIndex + offset) % buffers.size
            val candidate = buffers[candidateIndex].outputBitmap
            if (candidate == null || (candidate !== displayedFrame && candidate !== previousCompleteFrame &&
                    candidate !== outgoingFrame)
            ) {
                bufferIndex = candidateIndex
                break
            }
        }
        nextBufferIndex = (bufferIndex + 1) % buffers.size
        val previousFrame = previousCompleteFrame
            ?.takeIf { it !== buffers[bufferIndex].outputBitmap }
        val currentMesh = mesh?.takeIf { it.seed == meshSeed } ?: DynamicFlowMesh(meshSeed).also { mesh = it }
        return buffers[bufferIndex].render(
            sourceBuffer = sourceBuffer,
            cover = cover,
            mesh = currentMesh,
            previousFrame = previousFrame,
            width = width,
            height = height,
            timeMillis = timeMillis,
            blurRadius = blurRadius,
            washPrimaryArgb = washPrimaryArgb,
            washSecondaryArgb = washSecondaryArgb,
            backgroundArgb = backgroundArgb,
        ).also { previousCompleteFrame = it }
    }
}

private class DynamicFlowSourceBuffer {
    val canvas = Canvas()
    private var bitmap: Bitmap? = null

    fun prepare(width: Int, height: Int, backgroundArgb: Int): Bitmap {
        val source = bitmap?.takeIf { it.width == width && it.height == height }
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                canvas.setBitmap(it)
                bitmap = it
            }
        canvas.drawColor(backgroundArgb, PorterDuff.Mode.SRC)
        return source
    }
}

private class DynamicFlowFrameBuffer(private val warpBuffer: DynamicFlowWarpBuffer) {
    var outputBitmap: Bitmap? = null
        private set
    private val outputCanvas = Canvas()
    private val artworkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        colorFilter = ColorMatrixColorFilter(
            ColorMatrix().apply { setSaturation(DYNAMIC_FLOW_ARTWORK_SATURATION) },
        )
    }
    private val previousFramePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        alpha = DYNAMIC_FLOW_PREVIOUS_FRAME_ALPHA
        isFilterBitmap = true
    }
    private val firstLayerMatrix = Matrix()
    private val secondLayerMatrix = Matrix()
    private val thirdLayerMatrix = Matrix()

    fun render(
        sourceBuffer: DynamicFlowSourceBuffer,
        cover: Bitmap,
        mesh: DynamicFlowMesh,
        previousFrame: Bitmap?,
        width: Int,
        height: Int,
        timeMillis: Long,
        blurRadius: Int,
        washPrimaryArgb: Int,
        washSecondaryArgb: Int,
        backgroundArgb: Int,
    ): Bitmap {
        ensureCapacity(width, height)
        val source = sourceBuffer.prepare(width, height, backgroundArgb)
        val sourceCanvas = sourceBuffer.canvas
        val output = requireNotNull(outputBitmap)

        val diagonal = (max(width, height) * 1.3f).roundToInt().coerceAtLeast(1).toFloat()
        val coverScale = diagonal / max(cover.height, 1)
        val translateX = -(diagonal - width) / 2f
        val translateY = -(diagonal - height) / 2f
        val rotatePivot = diagonal / 2f
        drawDynamicFlowLayer(
            canvas = sourceCanvas,
            cover = cover,
            paint = artworkPaint,
            matrix = firstLayerMatrix,
            scale = coverScale,
            rotatePivot = rotatePivot,
            translateX = translateX,
            translateY = translateY,
            viewWidth = width.toFloat(),
            viewHeight = height.toFloat(),
            rotation = (timeMillis % 120_000L) / 120_000f * -360f,
            offsetXFactor = dynamicFlowLayerMotion(timeMillis, 0, 0) * 0.10f,
            offsetYFactor = dynamicFlowLayerMotion(timeMillis, 0, 1) * 0.10f,
        )
        drawDynamicFlowLayer(
            canvas = sourceCanvas,
            cover = cover,
            paint = artworkPaint,
            matrix = secondLayerMatrix,
            scale = coverScale,
            rotatePivot = rotatePivot,
            translateX = translateX,
            translateY = translateY,
            viewWidth = width.toFloat(),
            viewHeight = height.toFloat(),
            rotation = (timeMillis % 90_000L) / 90_000f * 360f,
            offsetXFactor = -0.95f + dynamicFlowLayerMotion(timeMillis, 1, 0) * 0.28f,
            offsetYFactor = -0.7f + dynamicFlowLayerMotion(timeMillis, 1, 1) * 0.28f,
        )
        drawDynamicFlowLayer(
            canvas = sourceCanvas,
            cover = cover,
            paint = artworkPaint,
            matrix = thirdLayerMatrix,
            scale = coverScale,
            rotatePivot = rotatePivot,
            translateX = translateX,
            translateY = translateY,
            viewWidth = width.toFloat(),
            viewHeight = height.toFloat(),
            rotation = (timeMillis % 70_000L) / 70_000f * 360f,
            offsetXFactor = -0.5f + dynamicFlowLayerMotion(timeMillis, 2, 0) * 0.32f,
            offsetYFactor = 0.7f + dynamicFlowLayerMotion(timeMillis, 2, 1) * 0.32f,
            extraRotation = (timeMillis % 70_000L) / 70_000f * 360f,
        )

        val blurred = warpBuffer.render(source, mesh, timeMillis, blurRadius, washPrimaryArgb, washSecondaryArgb, backgroundArgb)
        outputCanvas.drawBitmap(
            blurred,
            -((blurred.width - output.width) / 2).toFloat(),
            -((blurred.height - output.height) / 2).toFloat(),
            null,
        )
        if (previousFrame?.width == output.width && previousFrame.height == output.height) {
            outputCanvas.drawBitmap(previousFrame, 0f, 0f, previousFramePaint)
        }
        return output
    }

    private fun ensureCapacity(width: Int, height: Int) {
        val cropWidth = (width / 1.3f).roundToInt().coerceIn(1, width)
        val cropHeight = (height / 1.3f).roundToInt().coerceIn(1, height)
        if (outputBitmap?.width == cropWidth && outputBitmap?.height == cropHeight) return
        outputBitmap = Bitmap.createBitmap(cropWidth, cropHeight, Bitmap.Config.ARGB_8888)
        outputCanvas.setBitmap(outputBitmap)
    }
}

private class DynamicFlowWarpBuffer {
    private var bitmap: Bitmap? = null
    private val canvas = Canvas()
    private val meshPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { isFilterBitmap = true }
    private val vertices = FloatArray((DYNAMIC_FLOW_MESH_COLUMNS + 1) * (DYNAMIC_FLOW_MESH_ROWS + 1) * 2)
    private var pixels = IntArray(0)
    private var highPrecision = LongArray(0)
    private var temporary = LongArray(0)
    private var cachedRadius = -1
    private var boxSizes = IntArray(0)

    fun render(
        source: Bitmap,
        mesh: DynamicFlowMesh,
        timeMillis: Long,
        radius: Int,
        washPrimaryArgb: Int,
        washSecondaryArgb: Int,
        backgroundArgb: Int,
    ): Bitmap {
        val width = source.width
        val height = source.height
        val warped = bitmap?.takeIf { it.width == width && it.height == height }
            ?: Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
                canvas.setBitmap(it)
                bitmap = it
            }
        if (pixels.size != width * height) {
            pixels = IntArray(width * height)
            highPrecision = LongArray(pixels.size)
            temporary = LongArray(pixels.size)
        }
        if (cachedRadius != radius) {
            boxSizes = dynamicFlowGaussianBoxSizes(radius)
            cachedRadius = radius
        }
        mesh.fillVertices(vertices, width, height, timeMillis)
        // Reset the entire buffer, including pixels outside the mesh.
        warped.eraseColor(backgroundArgb or 0xff000000.toInt())
        canvas.drawBitmapMesh(source, DYNAMIC_FLOW_MESH_COLUMNS, DYNAMIC_FLOW_MESH_ROWS, vertices, 0, null, 0, meshPaint)
        canvas.drawColor(washPrimaryArgb)
        canvas.drawColor(washSecondaryArgb)
        blurDynamicFlowBitmap(warped, pixels, highPrecision, temporary, boxSizes)
        return warped
    }
}

private fun drawDynamicFlowLayer(
    canvas: Canvas,
    cover: Bitmap,
    paint: Paint,
    matrix: Matrix,
    scale: Float,
    rotatePivot: Float,
    translateX: Float,
    translateY: Float,
    viewWidth: Float,
    viewHeight: Float,
    rotation: Float,
    offsetXFactor: Float = 0f,
    offsetYFactor: Float = 0f,
    extraRotation: Float? = null,
) {
    matrix.setScale(scale, scale)
    matrix.postRotate(rotation, rotatePivot, rotatePivot)
    matrix.postTranslate(translateX, translateY)
    if (offsetXFactor != 0f || offsetYFactor != 0f) {
        matrix.postTranslate(viewWidth * offsetXFactor, viewHeight * offsetYFactor)
    }
    if (extraRotation != null) {
        matrix.postRotate(extraRotation, viewWidth / 2f, viewHeight / 2f)
    }
    canvas.drawBitmap(cover, matrix, paint)
}

/** Bounded, independent motion without frame-random noise or phase resets. */
internal fun dynamicFlowLayerMotion(timeMillis: Long, layer: Int, axis: Int): Float {
    val seconds = timeMillis.toDouble() / 1000.0
    val phase = layer * 1.73 + axis * 2.31
    val period = 23.0 + layer * 7.0 + axis * 5.0
    return (sin(seconds * 2.0 * PI / period + phase) * 0.65 +
        sin(seconds * 2.0 * PI / (period * 1.61) + phase * 0.73) * 0.35).toFloat()
}

internal class DynamicFlowMesh(val seed: Int) {
    private val templateIndex = ((seed.toLong() and 0x7fffffffL) % DYNAMIC_FLOW_MESH_TEMPLATE_COUNT).toInt()
    private val vertices = Array((DYNAMIC_FLOW_MESH_COLUMNS + 1) * (DYNAMIC_FLOW_MESH_ROWS + 1)) { index ->
        Vertex(index % (DYNAMIC_FLOW_MESH_COLUMNS + 1), index / (DYNAMIC_FLOW_MESH_COLUMNS + 1), seed,
            DYNAMIC_FLOW_MESH_TEMPLATE_SEEDS[templateIndex])
    }

    private class Vertex(val column: Int, val row: Int, seed: Int, templateSeed: Int) {
        val horizontalPhase = dynamicFlowMeshPhase(seed, templateSeed, column, row, axis = 4)
        val verticalPhase = dynamicFlowMeshPhase(seed, templateSeed, column, row, axis = 5)
        val horizontalSpeed = dynamicFlowMeshSpeed(seed, templateSeed, column, row, axis = 6)
        val verticalSpeed = dynamicFlowMeshSpeed(seed, templateSeed, column, row, axis = 7)
        val maxOffset: Float
        init {
            val edgeX = column == 0 || column == DYNAMIC_FLOW_MESH_COLUMNS
            val edgeY = row == 0 || row == DYNAMIC_FLOW_MESH_ROWS
            maxOffset = when {
                edgeX && edgeY -> DYNAMIC_FLOW_MESH_CORNER_OFFSET
                edgeX || edgeY -> DYNAMIC_FLOW_MESH_EDGE_OFFSET
                else -> DYNAMIC_FLOW_MESH_INTERIOR_OFFSET
            }
        }
    }

    private class ShapeNoise(seed: Int, templateSeed: Int, vertex: Vertex) {
        val localX = dynamicFlowMeshUnitNoise(seed, templateSeed, vertex.column, vertex.row, 0)
        val localY = dynamicFlowMeshUnitNoise(seed, templateSeed, vertex.column, vertex.row, 1)
        val coarseX = dynamicFlowMeshUnitNoise(seed, templateSeed, vertex.column / 2, vertex.row / 2, 2)
        val coarseY = dynamicFlowMeshUnitNoise(seed, templateSeed, vertex.column / 2, vertex.row / 2, 3)
    }

    // Prepare each template only when playback reaches it. All coordinates remain time-dependent.
    private val templates = arrayOfNulls<Array<ShapeNoise>>(DYNAMIC_FLOW_MESH_TEMPLATE_COUNT)
    private fun template(index: Int): Array<ShapeNoise> = templates[index] ?: Array(vertices.size) {
        ShapeNoise(seed, DYNAMIC_FLOW_MESH_TEMPLATE_SEEDS[index], vertices[it])
    }.also { templates[index] = it }

    fun fillVertices(output: FloatArray, width: Int, height: Int, timeMillis: Long) {
        require(output.size == vertices.size * 2)
        val phase = timeMillis.toDouble() / 30_000.0 * (PI * 2.0)
        val segment = timeMillis.coerceAtLeast(0L) / 24_000L
        val fraction = (timeMillis.coerceAtLeast(0L) % 24_000L) / 24_000f
        val blend = fraction * fraction * (3f - 2f * fraction)
        val from = template(((templateIndex + segment) % templates.size).toInt())
        val to = template(((templateIndex + segment + 1) % templates.size).toInt())
        fun interpolate(a: Float, b: Float) = a + (b - a) * blend
        for (index in vertices.indices) {
            val vertex = vertices[index]
            val first = from[index]
            val next = to[index]
            val staticHorizontal = interpolate(first.localX, next.localX) * 0.68f +
                interpolate(first.coarseX, next.coarseX) * 0.32f
            val staticVertical = interpolate(first.localY, next.localY) * 0.68f +
                interpolate(first.coarseY, next.coarseY) * 0.32f
            val horizontalDrift = sin(phase * vertex.horizontalSpeed + vertex.horizontalPhase).toFloat()
            val verticalDrift = cos(phase * vertex.verticalSpeed + vertex.verticalPhase).toFloat()
            val x = width * vertex.column.toFloat() / DYNAMIC_FLOW_MESH_COLUMNS
            val y = height * vertex.row.toFloat() / DYNAMIC_FLOW_MESH_ROWS
            output[index * 2] = x + (staticHorizontal * 0.55f + horizontalDrift * DYNAMIC_FLOW_MESH_DRIFT) * width * vertex.maxOffset
            output[index * 2 + 1] = y + (staticVertical * 0.55f + verticalDrift * DYNAMIC_FLOW_MESH_DRIFT) * height * vertex.maxOffset
        }
    }
}

private val DYNAMIC_FLOW_MESH_TEMPLATE_SEEDS = intArrayOf(
    0x13579BDF,
    0x2468ACE1,
    0x5A17C0DE,
    0x6D2B79F5,
    0x1B873593,
    0x9E3779B9.toInt(),
)

private fun dynamicFlowMeshHash(
    seed: Int,
    templateSeed: Int,
    column: Int,
    row: Int,
    axis: Int,
): Int {
    var value = seed xor templateSeed
    value = value xor (column + 1) * 0x45D9F3B
    value = value xor (row + 1) * 0x119DE1F3
    value = value xor (axis + 1) * 0x27D4EB2D
    value = (value xor (value ushr 16)) * 0x7FEB352D
    value = (value xor (value ushr 15)) * 0x846CA68B.toInt()
    return value xor (value ushr 16)
}

private fun dynamicFlowMeshUnitNoise(
    seed: Int,
    templateSeed: Int,
    column: Int,
    row: Int,
    axis: Int,
): Float {
    val value = dynamicFlowMeshHash(seed, templateSeed, column, row, axis)
    return ((value ushr 8) and 0xffff) / 32_767.5f - 1f
}

private fun dynamicFlowMeshPhase(
    seed: Int,
    templateSeed: Int,
    column: Int,
    row: Int,
    axis: Int,
): Float {
    val value = dynamicFlowMeshHash(seed, templateSeed, column, row, axis)
    return ((value ushr 8) and 0xffff) / 65_535f * (PI * 2f).toFloat()
}

private fun dynamicFlowMeshSpeed(
    seed: Int,
    templateSeed: Int,
    column: Int,
    row: Int,
    axis: Int,
): Float {
    val value = dynamicFlowMeshHash(seed, templateSeed, column, row, axis)
    return 0.42f + ((value ushr 8) and 0xffff) / 65_535f * 0.34f
}

private fun Bitmap.dynamicFlowMeshSeed(): Int {
    val positions = intArrayOf(
        0, 0,
        width / 2, height / 2,
        width - 1, height - 1,
    )
    var hash = 17
    for (index in positions.indices step 2) {
        hash = hash * 31 + getPixel(positions[index], positions[index + 1])
    }
    return hash
}

internal fun shouldRenderDynamicFlowFrame(previousFrameNanos: Long?, frameNanos: Long): Boolean =
    previousFrameNanos == null ||
        // Allow display-clock rounding without scheduling extra frames after a stall.
        frameNanos - previousFrameNanos >= DYNAMIC_FLOW_FRAME_INTERVAL_NANOS - 1_000_000L

private fun blurDynamicFlowBitmap(
    bitmap: Bitmap,
    pixels: IntArray,
    highPrecisionPixels: LongArray,
    highPrecisionTemporaryPixels: LongArray,
    boxSizes: IntArray,
) {
    val width = bitmap.width
    val height = bitmap.height
    if (boxSizes.isEmpty() || width <= 1 || height <= 1) return

    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    for (index in pixels.indices) {
        highPrecisionPixels[index] = highPrecisionDynamicFlowPixel(pixels[index])
    }
    for (boxSize in boxSizes) {
        if (boxSize == 1) continue
        val radius = boxSize / 2
        blurDynamicFlowHorizontal(
            source = highPrecisionPixels,
            target = highPrecisionTemporaryPixels,
            width = width,
            height = height,
            radius = radius,
        )
        blurDynamicFlowVertical(
            source = highPrecisionTemporaryPixels,
            target = highPrecisionPixels,
            width = width,
            height = height,
            radius = radius,
        )
    }
    for (index in pixels.indices) {
        pixels[index] = dynamicFlowArgbPixel(highPrecisionPixels[index])
    }
    bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
}

internal fun dynamicFlowGaussianBoxSizes(radius: Int): IntArray {
    val boundedRadius = radius.coerceIn(1, 25)
    val sourceWidth = boundedRadius * 2 + 1
    val targetVariance = (sourceWidth * sourceWidth - 1) / 12f
    val passCount = 3
    val idealWidth = sqrt((12f * targetVariance / passCount) + 1f)
    var lowerWidth = floor(idealWidth).toInt()
    if (lowerWidth % 2 == 0) lowerWidth -= 1
    val upperWidth = lowerWidth + 2
    val lowerPassCount = round(
        (12f * targetVariance -
            passCount * lowerWidth * lowerWidth -
            4f * passCount * lowerWidth -
            3f * passCount) /
            (-4f * lowerWidth - 4f),
    ).toInt().coerceIn(0, passCount)
    return IntArray(passCount) { index ->
        if (index < lowerPassCount) lowerWidth else upperWidth
    }
}

internal fun blurDynamicFlowHorizontal(
    source: LongArray,
    target: LongArray,
    width: Int,
    height: Int,
    radius: Int,
) {
    val window = radius * 2 + 1
    for (y in 0 until height) {
        val rowStart = y * width
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val pixel = source[rowStart + offset.coerceIn(0, width - 1)]
            alpha += dynamicFlowHighPrecisionChannel(pixel, 48)
            red += dynamicFlowHighPrecisionChannel(pixel, 32)
            green += dynamicFlowHighPrecisionChannel(pixel, 16)
            blue += dynamicFlowHighPrecisionChannel(pixel, 0)
        }
        for (x in 0 until width) {
            target[rowStart + x] = packDynamicFlowHighPrecisionPixel(
                alpha = (alpha + window / 2) / window,
                red = (red + window / 2) / window,
                green = (green + window / 2) / window,
                blue = (blue + window / 2) / window,
            )
            val outgoing = source[rowStart + (x - radius).coerceIn(0, width - 1)]
            val incoming = source[rowStart + (x + radius + 1).coerceIn(0, width - 1)]
            alpha += dynamicFlowHighPrecisionChannel(incoming, 48) -
                dynamicFlowHighPrecisionChannel(outgoing, 48)
            red += dynamicFlowHighPrecisionChannel(incoming, 32) -
                dynamicFlowHighPrecisionChannel(outgoing, 32)
            green += dynamicFlowHighPrecisionChannel(incoming, 16) -
                dynamicFlowHighPrecisionChannel(outgoing, 16)
            blue += dynamicFlowHighPrecisionChannel(incoming, 0) -
                dynamicFlowHighPrecisionChannel(outgoing, 0)
        }
    }
}

internal fun blurDynamicFlowVertical(
    source: LongArray,
    target: LongArray,
    width: Int,
    height: Int,
    radius: Int,
) {
    val window = radius * 2 + 1
    for (x in 0 until width) {
        var alpha = 0
        var red = 0
        var green = 0
        var blue = 0
        for (offset in -radius..radius) {
            val pixel = source[offset.coerceIn(0, height - 1) * width + x]
            alpha += dynamicFlowHighPrecisionChannel(pixel, 48)
            red += dynamicFlowHighPrecisionChannel(pixel, 32)
            green += dynamicFlowHighPrecisionChannel(pixel, 16)
            blue += dynamicFlowHighPrecisionChannel(pixel, 0)
        }
        for (y in 0 until height) {
            target[y * width + x] = packDynamicFlowHighPrecisionPixel(
                alpha = (alpha + window / 2) / window,
                red = (red + window / 2) / window,
                green = (green + window / 2) / window,
                blue = (blue + window / 2) / window,
            )
            val outgoing = source[(y - radius).coerceIn(0, height - 1) * width + x]
            val incoming = source[(y + radius + 1).coerceIn(0, height - 1) * width + x]
            alpha += dynamicFlowHighPrecisionChannel(incoming, 48) -
                dynamicFlowHighPrecisionChannel(outgoing, 48)
            red += dynamicFlowHighPrecisionChannel(incoming, 32) -
                dynamicFlowHighPrecisionChannel(outgoing, 32)
            green += dynamicFlowHighPrecisionChannel(incoming, 16) -
                dynamicFlowHighPrecisionChannel(outgoing, 16)
            blue += dynamicFlowHighPrecisionChannel(incoming, 0) -
                dynamicFlowHighPrecisionChannel(outgoing, 0)
        }
    }
}

private fun highPrecisionDynamicFlowPixel(pixel: Int): Long = packDynamicFlowHighPrecisionPixel(
    alpha = (pixel ushr 24 and 0xff) shl DYNAMIC_FLOW_HIGH_PRECISION_CHANNEL_SHIFT,
    red = (pixel ushr 16 and 0xff) shl DYNAMIC_FLOW_HIGH_PRECISION_CHANNEL_SHIFT,
    green = (pixel ushr 8 and 0xff) shl DYNAMIC_FLOW_HIGH_PRECISION_CHANNEL_SHIFT,
    blue = (pixel and 0xff) shl DYNAMIC_FLOW_HIGH_PRECISION_CHANNEL_SHIFT,
)

private fun packDynamicFlowHighPrecisionPixel(
    alpha: Int,
    red: Int,
    green: Int,
    blue: Int,
): Long =
    // Inputs are byte channels shifted by eight, or rounded averages of them.
    // Both stay in 0..65280, so per-channel saturation is unnecessary.
    (alpha.toLong() shl 48) or
        (red.toLong() shl 32) or
        (green.toLong() shl 16) or
        blue.toLong()

private fun dynamicFlowHighPrecisionChannel(pixel: Long, shift: Int): Int =
    ((pixel ushr shift) and DYNAMIC_FLOW_HIGH_PRECISION_CHANNEL_MASK).toInt()

private fun dynamicFlowArgbPixel(pixel: Long): Int {
    fun channel(shift: Int): Int = (
        dynamicFlowHighPrecisionChannel(pixel, shift) +
            (1 shl (DYNAMIC_FLOW_HIGH_PRECISION_CHANNEL_SHIFT - 1))
        ) ushr DYNAMIC_FLOW_HIGH_PRECISION_CHANNEL_SHIFT
    return (channel(48) shl 24) or
        (channel(32) shl 16) or
        (channel(16) shl 8) or
        channel(0)
}

private fun defaultDynamicFlowBackgroundColor(): Color = Color(0xFF0B0B0D)

internal fun dynamicFlowArtworkAccent(bitmap: Bitmap?): Color? =
    representativeDynamicFlowAccent(bitmap)?.toDynamicFlowAccent()

internal fun dynamicFlowBackgroundColor(
    bitmap: Bitmap?,
    dark: Boolean = true,
    accent: Color? = dynamicFlowArtworkAccent(bitmap),
): Color {
    if (accent == null) return if (!dark) {
        DynamicFlowLightFallbackColor
    } else if (bitmap == null) {
        DynamicFlowFallbackColor
    } else {
        defaultDynamicFlowBackgroundColor()
    }
    return if (dark) accent.darken(DYNAMIC_FLOW_BACKGROUND_DARKEN_AMOUNT)
    else accent.lighten(DYNAMIC_FLOW_BACKGROUND_DARKEN_AMOUNT)
}

internal fun dynamicFlowPrimaryWashColor(backgroundColor: Color, dark: Boolean): Color =
    if (dark) {
        blendDynamicFlowColors(backgroundColor, Color.Black, 0.24f).copy(alpha = 0.24f)
    } else {
        Color.White.copy(alpha = 0.44f)
    }

internal fun dynamicFlowSecondaryWashColor(dark: Boolean): Color =
    if (dark) Color(0xFF121316).copy(alpha = 0.16f) else Color.White.copy(alpha = 0.16f)

private fun representativeDynamicFlowAccent(bitmap: Bitmap?): Color? {
    if (bitmap == null || bitmap.width <= 0 || bitmap.height <= 0) return null
    val sampleStep = (min(bitmap.width, bitmap.height) / 36).coerceAtLeast(1)
    val buckets = linkedMapOf<Int, LongArray>()
    val fallback = LongArray(4)
    val hsv = FloatArray(3)
    var sampled = 0
    var brightNeutral = 0
    var eligible = 0

    var y = 0
    while (y < bitmap.height) {
        var x = 0
        while (x < bitmap.width) {
            val pixel = bitmap.getPixel(x, y)
            if (AndroidColor.alpha(pixel) > 24) {
                val red = AndroidColor.red(pixel)
                val green = AndroidColor.green(pixel)
                val blue = AndroidColor.blue(pixel)
                AndroidColor.RGBToHSV(red, green, blue, hsv)
                val saturation = hsv[1]
                val value = hsv[2]

                sampled += 1
                fallback[0] += 1L
                fallback[1] += red.toLong()
                fallback[2] += green.toLong()
                fallback[3] += blue.toLong()
                if (value > 0.78f && saturation < 0.18f) brightNeutral += 1

                if (value > 0.08f && !(value > 0.94f && saturation < 0.20f)) {
                    eligible += 1
                    val key = ((red ushr 4) shl 8) or
                        ((green ushr 4) shl 4) or
                        (blue ushr 4)
                    val bucket = buckets.getOrPut(key) { LongArray(4) }
                    bucket[0] += 1L
                    bucket[1] += red.toLong()
                    bucket[2] += green.toLong()
                    bucket[3] += blue.toLong()
                }
            }
            x += sampleStep
        }
        y += sampleStep
    }
    if (fallback[0] == 0L) return null
    if (
        sampled > 0 &&
        brightNeutral.toFloat() / sampled > 0.56f &&
        eligible.toFloat() / sampled < 0.24f
    ) {
        val count = fallback[0].coerceAtLeast(1L)
        return Color(
            (fallback[1] / count).toInt(),
            (fallback[2] / count).toInt(),
            (fallback[3] / count).toInt(),
        )
    }

    val best = buckets.values.maxByOrNull { bucket ->
        val count = bucket[0].coerceAtLeast(1L)
        val red = (bucket[1] / count).toInt()
        val green = (bucket[2] / count).toInt()
        val blue = (bucket[3] / count).toInt()
        AndroidColor.RGBToHSV(red, green, blue, hsv)
        val luminance = (0.2126f * red + 0.7152f * green + 0.0722f * blue) / 255f
        val balance = 1f - abs(luminance - 0.50f).coerceIn(0f, 0.50f) * 1.25f
        count.toFloat() * (0.55f + hsv[1] * 1.65f) * (0.75f + balance * 0.55f)
    } ?: fallback
    val count = best[0].coerceAtLeast(1L)
    return Color(
        (best[1] / count).toInt(),
        (best[2] / count).toInt(),
        (best[3] / count).toInt(),
    )
}

private fun Color.toDynamicFlowAccent(): Color {
    val hsv = FloatArray(3)
    AndroidColor.RGBToHSV(
        (red * 255f).toInt().coerceIn(0, 255),
        (green * 255f).toInt().coerceIn(0, 255),
        (blue * 255f).toInt().coerceIn(0, 255),
        hsv,
    )
    if (hsv[1] < 0.12f) return Color(0xFF4D72B8)
    hsv[1] = hsv[1].coerceAtLeast(0.34f)
    hsv[2] = hsv[2].coerceIn(0.46f, 0.88f)
    return Color(AndroidColor.HSVToColor(hsv))
}

private fun Color.darken(amount: Float): Color = Color(
    red = red * (1f - amount),
    green = green * (1f - amount),
    blue = blue * (1f - amount),
    alpha = 1f,
)

private fun Color.lighten(amount: Float): Color = Color(
    red = red + (1f - red) * amount,
    green = green + (1f - green) * amount,
    blue = blue + (1f - blue) * amount,
    alpha = alpha,
)

private fun blendDynamicFlowColors(first: Color, second: Color, amount: Float): Color {
    val fraction = amount.coerceIn(0f, 1f)
    return Color(
        red = first.red + (second.red - first.red) * fraction,
        green = first.green + (second.green - first.green) * fraction,
        blue = first.blue + (second.blue - first.blue) * fraction,
        alpha = first.alpha + (second.alpha - first.alpha) * fraction,
    )
}
