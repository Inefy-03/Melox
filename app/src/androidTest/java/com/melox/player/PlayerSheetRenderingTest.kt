package com.melox.player

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.Rect as AndroidRect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.PixelCopy
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.model.PlaybackUiState
import com.melox.player.playback.acceptTrackSkip
import com.melox.player.playback.shouldRestartPreviousTrack
import com.melox.player.ui.component.animation.InteractiveHighlight
import com.melox.player.ui.component.liquid.miniPlayerSurface
import com.melox.player.ui.component.liquid.rememberCombinedBackdrop
import com.melox.player.ui.component.playback.PlayerSheetContentOverlay
import com.melox.player.ui.component.playback.PlayerSheetDragInputOverlay
import com.melox.player.ui.component.playback.PlayerSheetTransitionState
import com.melox.player.ui.component.playback.SwipeableMetadata
import com.melox.player.ui.component.playback.playerSheetBarAlpha
import com.melox.player.ui.component.playback.playerSheetMiniContentAlpha
import com.melox.player.ui.component.playback.playerSheetVerticalTravel
import com.melox.player.ui.component.playback.recordPlayerLayer
import com.melox.player.ui.component.playback.recordPlayerContentLayer
import com.melox.player.ui.component.playback.sharedContainerRenderRect
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

@RunWith(AndroidJUnit4::class)
class PlayerSheetRenderingTest {
    @Test
    fun miniPlayerSwipeKeepsLiveMetadataOnRestartAndIgnoredSkips() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val queue = listOf("Alpha", "Bravo", "Charlie").map { title ->
            PlaybackQueueItem(title, null, "content://music/$title", title, "$title artist", null, 30_000L, 0L, 0L)
        }
        val playback = mutableStateOf(PlaybackUiState(queue = queue, currentIndex = 1))
        val lastSkip = AtomicLong(Long.MIN_VALUE)
        var commandTime = 0L
        var positionMs = 5_001L
        val dragBounds = AtomicReference(Rect.Zero)
        val laidOut = CountDownLatch(1)
        lateinit var view: ComposeView

        fun willRestart() = shouldRestartPreviousTrack(enabled = true, positionMs = positionMs)

        fun dispatch(action: Int, downTime: Long, fraction: Float) {
            val bounds = dragBounds.get()
            val event = MotionEvent.obtain(
                downTime, SystemClock.uptimeMillis(), action,
                bounds.left + bounds.width * fraction, bounds.center.y, 0,
            )
            try { view.dispatchTouchEvent(event) } finally { event.recycle() }
        }

        fun dragRight(): Long = SystemClock.uptimeMillis().also { downTime ->
            dispatch(MotionEvent.ACTION_DOWN, downTime, 0.1f)
            dispatch(MotionEvent.ACTION_MOVE, downTime, 0.5f)
            dispatch(MotionEvent.ACTION_MOVE, downTime, 0.9f)
        }

        fun containsText(node: AccessibilityNodeInfo?, text: String): Boolean = node != null &&
            (node.text?.toString() == text || (0 until node.childCount).any { containsText(node.getChild(it), text) })

        fun awaitText(text: String, visible: Boolean = true) {
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            do {
                instrumentation.waitForIdleSync()
                if (containsText(instrumentation.uiAutomation.rootInActiveWindow, text) == visible) return
                SystemClock.sleep(16)
            } while (SystemClock.elapsedRealtime() < deadline)
            error("Expected visibility of '$text' to be $visible")
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        MiuixTheme {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                SwipeableMetadata(
                                    playback = playback.value,
                                    onPrevious = { restarts ->
                                        if (restarts) {
                                            positionMs = 0L
                                        } else if (acceptTrackSkip(lastSkip, commandTime)) {
                                            val previous = (playback.value.currentIndex + queue.lastIndex) % queue.size
                                            playback.value = playback.value.copy(currentIndex = previous)
                                        }
                                    },
                                    willRestartOnPrevious = ::willRestart,
                                    onNext = {},
                                    onSwipeStart = {},
                                    onSwipeDrag = {},
                                    onSwipeRelease = {},
                                    titleStyle = MiuixTheme.textStyles.subtitle,
                                    artistStyle = MiuixTheme.textStyles.footnote1,
                                    modifier = Modifier.fillMaxWidth().onGloballyPositioned {
                                        dragBounds.set(it.boundsInRoot())
                                        laidOut.countDown()
                                    },
                                )
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(laidOut.await(5, TimeUnit.SECONDS))
            awaitText("Bravo")
            var downTime = 0L
            scenario.onActivity { downTime = dragRight() }
            awaitText(view.context.getString(R.string.restart_current_track))
            scenario.onActivity {
                dispatch(MotionEvent.ACTION_UP, downTime, 0.9f)
                assertEquals(0L, positionMs)
            }
            awaitText(view.context.getString(R.string.restart_current_track), visible = false)
            awaitText("Bravo")
            awaitText("Bravo artist")
            awaitText("Alpha", visible = false)

            scenario.onActivity {
                positionMs = 5_000L
                commandTime = 1_000L
                downTime = dragRight()
            }
            awaitText(view.context.getString(R.string.previous_track))
            scenario.onActivity { dispatch(MotionEvent.ACTION_UP, downTime, 0.9f) }
            awaitText("Alpha")
            awaitText("Alpha artist")
            scenario.onActivity {
                commandTime = 1_300L
                dispatch(MotionEvent.ACTION_UP, dragRight(), 0.9f)
                assertEquals(0, playback.value.currentIndex)
            }
            SystemClock.sleep(240)
            awaitText("Charlie", visible = false)
            awaitText("Alpha")
            awaitText("Alpha artist")
            scenario.onActivity {
                commandTime = 1_601L
                dispatch(MotionEvent.ACTION_UP, dragRight(), 0.9f)
            }
            awaitText("Charlie")
            awaitText("Charlie artist")
        }
    }

    @Test
    fun glassWithoutBlurFadesOnlyTheSurfaceDuringBothDirectionsOfTheHandoff() {
        val progress = mutableStateOf(0f)
        val wideBar = mutableStateOf(false)
        lateinit var view: ComposeView

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        MiuixTheme(colors = lightColorScheme(surfaceContainer = Color.White)) {
                            BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
                                Box(
                                    modifier = Modifier.align(Alignment.Center)
                                        .size(maxWidth * if (wideBar.value) 0.9f else 0.6f, 64.dp)
                                        .miniPlayerSurface(
                                            cornerRadius = 20.dp,
                                            backdrop = null,
                                            blurActive = false,
                                            liquidGlassActive = false,
                                            isDark = false,
                                            followsNavigationBar = false,
                                            style = BottomBarStyle.GLASS,
                                            showGlassStroke = false,
                                            highlightAlpha = playerSheetBarAlpha(progress.value),
                                        ),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Canvas(Modifier.size(20.dp)) { drawRect(Color.Magenta) }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }

            for (wide in listOf(false, true)) {
                for (step in listOf(0f, 0.1f, 0.2f, 0.1f, 0f)) {
                    scenario.onActivity {
                        wideBar.value = wide
                        progress.value = step
                    }
                    val frame = copyFrame(scenario, view)
                    try {
                        val center = frame.getPixel(frame.width / 2, frame.height / 2)
                        val fill = frame.getPixel(frame.width / 4, frame.height / 2)
                        val expectedFill = (playerSheetBarAlpha(step) * 255).roundToInt()
                        assertEquals(AndroidColor.MAGENTA, center)
                        assertEquals(expectedFill.toFloat(), AndroidColor.red(fill).toFloat(), 1f)
                    } finally {
                        frame.recycle()
                    }
                }
            }
        }
    }

    @Test
    fun expandedRoundTripPreparesCurrentFramesBeforeCollapsing() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val transition = PlayerSheetTransitionState(initialProgress = 1f).apply {
            updateSharedArtworkAvailable(false)
        }
        val landscape = mutableStateOf(false)
        val viewport = mutableStateOf(IntSize.Zero)
        val readyWindows = LinkedBlockingQueue<IntSize>()
        val intermediate = CountDownLatch(1)
        val collapsed = CountDownLatch(1)
        lateinit var view: ComposeView

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        val miniContentLayer = rememberGraphicsLayer()
                        val fullLayer = rememberGraphicsLayer()
                        val fullContentLayer = rememberGraphicsLayer()
                        val scope = rememberCoroutineScope()
                        val highlight = remember(scope) { InteractiveHighlight(scope) }
                        val window = viewport.value
                        LaunchedEffect(transition.sharedLayersReady, window) {
                            if (transition.sharedLayersReady) readyWindows.offer(window)
                        }
                        LaunchedEffect(transition.animationRequest, transition.canSettle) {
                            if (transition.canSettle && !transition.isDragging) {
                                withFrameNanos { }
                                transition.animateToTarget()
                            }
                        }
                        LaunchedEffect(transition.isMounted) {
                            if (!transition.isMounted) collapsed.countDown()
                        }
                        BoxWithConstraints(Modifier.fillMaxSize()) {
                            val edge = minOf(maxWidth, maxHeight)
                            Box(Modifier.size(
                                width = if (landscape.value) edge else edge / 2,
                                height = if (landscape.value) edge / 2 else edge,
                            ).onSizeChanged {
                                viewport.value = it
                                transition.updateWindowSize(it)
                                transition.updateFullPlayerBounds(
                                    Rect(0f, 0f, it.width.toFloat(), it.height.toFloat()), it,
                                )
                            }) {
                                Canvas(Modifier.fillMaxSize().recordPlayerLayer(
                                    layer = fullLayer,
                                    drawInPlace = transition.fullPlayerDrawsInPlace,
                                    recordingGeneration = transition.currentFrameRecordingGeneration,
                                    recordInPlace = transition.fullPlayerFramesNeedRecording,
                                    onRecorded = { generation, size ->
                                        transition.markFullFrameRecorded(window, generation, size)
                                    },
                                )) { drawRect(Color.Green) }
                                Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(64.dp)
                                    .onGloballyPositioned { transition.updateMiniPlayerBounds(it.boundsInRoot(), window) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Canvas(Modifier.fillMaxWidth().height(48.dp)
                                        .onGloballyPositioned {
                                            transition.updateMiniPlayerContentBounds(it.boundsInRoot(), window)
                                        }
                                        .recordPlayerContentLayer(
                                            layer = miniContentLayer,
                                            drawInPlace = !transition.isMounted || !transition.sharedLayersReady,
                                            recordForTransition = transition.isMounted,
                                            recordingGeneration = transition.currentFrameRecordingGeneration,
                                            inPlaceAlpha = { playerSheetMiniContentAlpha(transition.progress) },
                                            onRecorded = { generation, size ->
                                                transition.markMiniContentFrameRecorded(window, generation, size)
                                            },
                                        )) { drawRect(Color.Magenta) }
                                }
                                MiuixTheme {
                                    PlayerSheetContentOverlay(
                                        playbackState = remember { kotlinx.coroutines.flow.MutableStateFlow(PlaybackUiState()) },
                                        transition = transition,
                                        miniPlayerContentLayer = miniContentLayer,
                                        fullPlayerBackgroundLayer = fullLayer,
                                        fullPlayerContentLayer = fullContentLayer,
                                        miniPlayerChrome = null,
                                        miniPlayerInteractiveHighlight = highlight,
                                        collapsedCornerRadius = 18.dp,
                                        floatingMiniPlayer = false,
                                        isDark = false,
                                        immersiveArtwork = true,
                                    )
                                }
                                Canvas(Modifier.fillMaxSize()) {
                                    if (transition.progress in 0.04f..0.15f && fullLayer.size == window &&
                                        miniContentLayer.size.width == window.width &&
                                        miniContentLayer.alpha > 0f && miniContentLayer.alpha < 1f
                                    ) {
                                        intermediate.countDown()
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            repeat(3) { step ->
                if (step > 0) {
                    instrumentation.waitForIdleSync()
                    readyWindows.clear()
                    scenario.onActivity { landscape.value = step == 1 }
                }
                val readyWindow = readyWindows.poll(5, TimeUnit.SECONDS)
                assertTrue("Expanded viewport $step did not prepare current frames", readyWindow != null)
                scenario.onActivity {
                    assertEquals(viewport.value, readyWindow)
                    assertTrue(transition.fullPlayerDrawsInPlace)
                    assertTrue(transition.sharedLayersReady)
                    assertEquals(1f, transition.progress, 0f)
                }
            }
            var sample = Offset.Zero
            scenario.onActivity {
                val miniBounds = transition.overlayMiniPlayerBounds
                val fullBounds = transition.fullPlayerBounds
                transition.beginFullPlayerDrag()
                transition.dragBy(playerSheetVerticalTravel(miniBounds, fullBounds) * 0.8f)
                assertEquals(0.2f, transition.progress, 0.001f)
                val panel = sharedContainerRenderRect(miniBounds, fullBounds, transition.progress)
                sample = Offset(
                    x = miniBounds.center.x,
                    y = panel.top + transition.miniPlayerContentBounds.center.y - miniBounds.top,
                )
            }
            val frame = copyFrame(scenario, view)
            try {
                val pixel = frame.getPixel(sample.x.roundToInt(), sample.y.roundToInt())
                assertTrue("Opaque player backdrop hid the returning mini-player content", AndroidColor.red(pixel) > 0)
                assertTrue("The player backdrop should still be visible behind the mini player", AndroidColor.green(pixel) > 0)
            } finally {
                frame.recycle()
            }
            scenario.onActivity { transition.close() }
            assertTrue("Mini-player content did not fade in before settling", intermediate.await(5, TimeUnit.SECONDS))
            assertTrue("Resized player did not finish collapsing", collapsed.await(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun inPlacePreparationDrawsOnceAtFullOpacityThenReturnsToLiveDrawing() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val preparing = mutableStateOf(true)
        val firstDraw = CountDownLatch(1)
        var recordings = 0
        var contentDraws = 0
        var preparedRecordings = 0
        lateinit var view: ComposeView

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        val layer = rememberGraphicsLayer()
                        Canvas(Modifier.fillMaxSize().recordPlayerLayer(
                            layer = layer,
                            drawInPlace = true,
                            recordInPlace = preparing.value,
                            onRecorded = { _, _ ->
                                recordings++
                                firstDraw.countDown()
                            },
                        )) {
                            contentDraws++
                            drawRect(Color.Green)
                            drawRect(Color.Magenta, Offset(0f, size.height / 2f),
                                Size(size.width, size.height / 2f))
                        }
                        SideEffect { if (preparing.value) layer.alpha = 0f }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(firstDraw.await(5, TimeUnit.SECONDS))
            assertCompleteFrame(scenario, view)
            scenario.onActivity {
                assertEquals(recordings, contentDraws)
                preparedRecordings = recordings
                preparing.value = false
            }
            assertCompleteFrame(scenario, view)
            scenario.onActivity { assertEquals(preparedRecordings, recordings) }
        }
    }

    @Test
    fun visibleMiniPlayerBootstrapsSharedRecordingReadiness() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val transition = PlayerSheetTransitionState()
        val viewport = mutableStateOf(IntSize.Zero)
        val ready = CountDownLatch(1)
        val intermediate = CountDownLatch(1)
        var idleContentSize = IntSize.Zero

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        val miniContentLayer = rememberGraphicsLayer()
                        val fullLayer = rememberGraphicsLayer()
                        val window = viewport.value
                        LaunchedEffect(transition.sharedLayersReady) {
                            if (transition.sharedLayersReady) ready.countDown()
                        }
                        LaunchedEffect(transition.animationRequest) {
                            if (transition.targetOpen) transition.animateToTarget()
                        }
                        Box(Modifier.fillMaxSize().onSizeChanged {
                            viewport.value = it
                            transition.updateWindowSize(it)
                            transition.updateFullPlayerBounds(
                                Rect(0f, 0f, it.width.toFloat(), it.height.toFloat()), it,
                            )
                        }) {
                            Canvas(Modifier.fillMaxSize().recordPlayerLayer(
                                layer = fullLayer,
                                drawInPlace = transition.fullPlayerDrawsInPlace,
                                recordingGeneration = transition.currentFrameRecordingGeneration,
                                onRecorded = { generation, size ->
                                    transition.markFullFrameRecorded(window, generation, size)
                                },
                            )) { drawRect(Color.Green) }
                            Canvas(Modifier.align(Alignment.BottomCenter)
                                .fillMaxWidth().height(64.dp)
                                .onGloballyPositioned {
                                    transition.updateMiniPlayerBounds(it.boundsInRoot(), window)
                                    transition.updateMiniPlayerContentBounds(it.boundsInRoot(), window)
                                }
                                .recordPlayerContentLayer(
                                    layer = miniContentLayer,
                                    drawInPlace = !transition.isMounted || !transition.sharedLayersReady,
                                    recordForTransition = transition.isMounted,
                                    recordingGeneration = transition.currentFrameRecordingGeneration,
                                    onRecorded = { generation, size ->
                                        if (!transition.isMounted) {
                                            idleContentSize = size
                                        }
                                        transition.markMiniContentFrameRecorded(window, generation, size)
                                    },
                                )) { drawRect(Color.Magenta) }
                            Canvas(Modifier.fillMaxSize()) {
                                if (transition.progress in 0.1f..0.9f && transition.sharedLayersReady) {
                                    intermediate.countDown()
                                }
                            }
                        }
                    }
                })
            }
            assertTrue("Visible mini player never prepared the transition", ready.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertTrue(idleContentSize.width > 0 && idleContentSize.height > 0)
                transition.open()
            }
            assertTrue("No drawable intermediate transition frame", intermediate.await(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun settledContentIsNotRecordedBeforeBeingDrawnLive() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val firstDraw = CountDownLatch(1)
        var recordings = 0
        lateinit var view: ComposeView

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        val layer = rememberGraphicsLayer()
                        Canvas(
                            Modifier.fillMaxSize().recordPlayerLayer(
                                layer = layer,
                                drawInPlace = true,
                                onRecorded = { _, _ -> recordings++ },
                            ),
                        ) {
                            drawRect(Color.Green)
                            drawRect(Color.Magenta, Offset(0f, size.height / 2f),
                                Size(size.width, size.height / 2f))
                            firstDraw.countDown()
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(firstDraw.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            assertCompleteFrame(scenario, view)
            scenario.onActivity {
                assertEquals("A settled frame must not also record its content", 0, recordings)
            }
        }
    }

    @Test
    fun recordingHostHandoffStaysCompleteAcrossReopenings() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val live = mutableStateOf(false)
        val active = mutableStateOf(true)
        val upperColor = mutableStateOf(Color.Green)
        val firstDraw = CountDownLatch(1)
        var contentDraws = 0
        lateinit var view: ComposeView

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        val layer = rememberGraphicsLayer()
                        Box(Modifier.fillMaxSize()) {
                            Canvas(Modifier.fillMaxSize()) { drawRect(Color.Red) }
                            Canvas(
                                Modifier.fillMaxSize().zIndex(if (live.value) 1f else -1f)
                                    .recordPlayerLayer(layer, drawInPlace = live.value, active = active.value) { _, _ ->
                                        firstDraw.countDown()
                                    },
                            ) {
                                contentDraws++
                                drawRect(upperColor.value)
                                drawRect(Color.Magenta, Offset(0f, size.height / 2f),
                                    Size(size.width, size.height / 2f))
                            }
                            if (active.value && !live.value) {
                                Canvas(Modifier.fillMaxSize()) { drawLayer(layer) }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(firstDraw.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            repeat(3) {
                scenario.onActivity { live.value = true }
                assertCompleteFrame(scenario, view)
                scenario.onActivity { live.value = false }
                instrumentation.waitForIdleSync()
            }
            scenario.onActivity { active.value = false }
            copyFrame(scenario, view).let { bitmap ->
                try {
                    assertEquals(AndroidColor.RED, bitmap.getPixel(bitmap.width / 2, bitmap.height / 4))
                } finally {
                    bitmap.recycle()
                }
            }
            var drawsAtRest = 0
            scenario.onActivity {
                drawsAtRest = contentDraws
                upperColor.value = Color.Blue
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertEquals(drawsAtRest, contentDraws)
                active.value = true
            }
            assertCompleteFrame(scenario, view, upperColor = AndroidColor.BLUE)
        }
    }

    @Test
    fun settledDrawingDoesNotDependOnTheTransitionLayersTransform() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val live = mutableStateOf(false)
        val firstDraw = CountDownLatch(1)
        lateinit var recording: GraphicsLayer
        lateinit var view: ComposeView

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        val layer = rememberGraphicsLayer()
                        recording = layer
                        Box(Modifier.fillMaxSize()) {
                            Canvas(
                                Modifier.fillMaxSize().recordPlayerLayer(
                                    layer = layer,
                                    drawInPlace = live.value,
                                    onRecorded = { _, _ -> firstDraw.countDown() },
                                ),
                            ) {
                                drawRect(Color.Green)
                                drawRect(
                                    Color.Magenta,
                                    topLeft = Offset(0f, size.height / 2f),
                                    size = Size(size.width, size.height / 2f),
                                )
                            }
                            if (!live.value) {
                                Canvas(Modifier.fillMaxSize()) { drawLayer(layer) }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(firstDraw.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()

            repeat(3) {
                scenario.onActivity {
                    recording.alpha = 1f
                    recording.scaleY = 1f
                    live.value = false
                }
                assertCompleteFrame(scenario, view)
                scenario.onActivity {
                    // Simulate transform/alpha residue in an independently replayed source.
                    recording.pivotOffset = Offset.Zero
                    recording.scaleY = 0.15f
                    recording.alpha = 0.1f
                    live.value = true
                }
                assertCompleteFrame(scenario, view)
            }
        }
    }

    @Test
    fun transitionInputLeavesTheExposedPageInteractiveAndBlocksHiddenControls() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val transition = PlayerSheetTransitionState(initialProgress = 1f)
        val firstDraw = CountDownLatch(1)
        var size = IntSize.Zero
        var pageTaps = 0
        var hiddenControlTaps = 0
        lateinit var view: ComposeView

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        Box(
                            Modifier.fillMaxSize().onSizeChanged {
                                if (size != IntSize.Zero) return@onSizeChanged
                                size = it
                                transition.updateFullPlayerBounds(
                                    Rect(0f, 0f, it.width.toFloat(), it.height.toFloat()),
                                )
                                transition.updateMiniPlayerBounds(
                                    Rect(6f, it.height * 0.9f, it.width - 6f, it.height * 0.98f),
                                )
                                transition.beginFullPlayerDrag()
                                transition.dragBy(it.height * 0.45f)
                            }.drawWithContent {
                                drawContent()
                                firstDraw.countDown()
                            },
                        ) {
                            Box(Modifier.fillMaxSize().pointerInput(Unit) {
                                detectTapGestures { pageTaps++ }
                            })
                            Box(
                                Modifier.fillMaxSize().zIndex(-1f).pointerInput(Unit) {
                                    detectTapGestures { hiddenControlTaps++ }
                                },
                            )
                            PlayerSheetDragInputOverlay(
                                transition = transition,
                                hasItem = true,
                                modifier = Modifier.zIndex(2f),
                            )
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(firstDraw.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()

            scenario.onActivity {
                tap(view, size.width * 0.5f, size.height * 0.1f)
                tap(view, size.width * 0.5f, size.height * 0.7f)
                assertEquals(1, pageTaps)
                assertEquals(0, hiddenControlTaps)
            }
        }
    }

    @Test
    fun backgroundAndMovingForegroundRemainSampleableDuringOffscreenHandoff() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val live = mutableStateOf(true)
        val foregroundOffset = mutableStateOf(0f)
        val firstDraw = CountDownLatch(1)
        lateinit var view: ComposeView

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        val frame = rememberGraphicsLayer()
                        val backgroundFrame = rememberGraphicsLayer()
                        val background = rememberLayerBackdrop()
                        val foreground = rememberLayerBackdrop()
                        val combined = rememberCombinedBackdrop(background, foreground)
                        val sampleCoordinates = remember { mutableStateOf<LayoutCoordinates?>(null) }
                        Box(Modifier.fillMaxSize()) {
                            Box(Modifier.fillMaxSize().recordPlayerLayer(
                                layer = frame,
                                drawInPlace = live.value,
                            )) {
                                Canvas(Modifier.fillMaxSize().recordPlayerLayer(
                                    layer = backgroundFrame,
                                    drawInPlace = live.value,
                                    backdrop = background,
                                )) { drawRect(Color.Green) }
                                Canvas(Modifier.fillMaxSize().layerBackdrop(foreground)) {
                                    drawRect(
                                        Color.Magenta,
                                        topLeft = Offset(0f, size.height * (0.5f + foregroundOffset.value)),
                                        size = Size(size.width, size.height),
                                    )
                                }
                                Canvas(Modifier.fillMaxSize().onGloballyPositioned {
                                    sampleCoordinates.value = it
                                }) {
                                    with(combined) {
                                        drawBackdrop(this@Canvas, sampleCoordinates.value)
                                    }
                                }
                            }
                            Canvas(Modifier.fillMaxSize()) {
                                if (!live.value) drawLayer(frame)
                                firstDraw.countDown()
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(firstDraw.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            assertCompleteFrame(scenario, view)
            for (inPlace in listOf(false, true, false, true)) {
                scenario.onActivity {
                    live.value = inPlace
                    foregroundOffset.value = if (inPlace) 0.08f else -0.08f
                }
                instrumentation.waitForIdleSync()
                assertCompleteFrame(scenario, view)
            }
        }
    }

    private fun assertCompleteFrame(
        scenario: ActivityScenario<MainActivity>,
        view: ComposeView,
        upperColor: Int = AndroidColor.GREEN,
    ) {
        val bitmap = copyFrame(scenario, view)
        try {
            assertEquals(upperColor, bitmap.getPixel(bitmap.width / 2, bitmap.height / 4))
            assertEquals(AndroidColor.MAGENTA, bitmap.getPixel(bitmap.width / 2, bitmap.height * 3 / 4))
        } finally {
            bitmap.recycle()
        }
    }

    private fun copyFrame(scenario: ActivityScenario<MainActivity>, view: ComposeView): Bitmap {
        val ready = CountDownLatch(1)
        lateinit var bitmap: Bitmap
        var result = -1
        scenario.onActivity { activity ->
            view.postOnAnimation {
                view.postOnAnimation {
                    val location = IntArray(2)
                    view.getLocationInWindow(location)
                    bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                    PixelCopy.request(
                        activity.window,
                        AndroidRect(location[0], location[1], location[0] + view.width, location[1] + view.height),
                        bitmap,
                        { result = it; ready.countDown() },
                        Handler(Looper.getMainLooper()),
                    )
                }
            }
        }
        assertTrue("Frame was not copied", ready.await(5, TimeUnit.SECONDS))
        assertEquals(PixelCopy.SUCCESS, result)
        return bitmap
    }

    private fun tap(view: ComposeView, x: Float, y: Float) {
        val time = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(time, time + if (action == MotionEvent.ACTION_UP) 16 else 0, action, x, y, 0)
            try {
                view.dispatchTouchEvent(event)
            } finally {
                event.recycle()
            }
        }
    }
}
