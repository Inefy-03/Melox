package com.melox.player

import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.core.view.drawToBitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.LazyColumn
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.melox.player.ui.component.SmallTopAppBar
import com.melox.player.ui.component.TopAppBar
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.rememberTopAppBarState
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.lightColorScheme

@RunWith(AndroidJUnit4::class)
class TopAppBarStatusBarSpaceTest {
    @Test
    fun largeBarRetainsItsBackgroundAndBoundsWhenStatusBarHides() = checkBar(small = false)

    @Test
    fun smallBarRetainsItsBackgroundAndBoundsWhenStatusBarHides() = checkBar(small = true)

    @Test
    fun largeBarDoubleTapScrollsOnlyFromTheTitleArea() = checkTitleDoubleTap(small = false)

    @Test
    fun smallBarDoubleTapScrollsOnlyFromTheTitleArea() = checkTitleDoubleTap(small = true)

    private fun checkTitleDoubleTap(small: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val list = LazyListState(firstVisibleItemIndex = 20)
        val ready = CountDownLatch(1)
        val barBounds = AtomicReference(Rect.Zero)
        val lowerBounds = AtomicReference(Rect.Zero)
        val navigationBounds = AtomicReference(Rect.Zero)
        val actionBounds = AtomicReference(Rect.Zero)
        val navigationClicks = AtomicInteger()
        val actionClicks = AtomicInteger()
        lateinit var view: ComposeView
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        MiuixTheme(colors = lightColorScheme()) {
                            val behavior = MiuixScrollBehavior()
                            PageScaffold(
                                hasAlphabetIndex = true,
                                topBar = {
                                    val modifier = Modifier.onGloballyPositioned {
                                        barBounds.set(it.boundsInRoot())
                                    }
                                    val bottom: @Composable () -> Unit = {
                                        Box(Modifier.fillMaxWidth().height(32.dp).onGloballyPositioned {
                                            lowerBounds.set(it.boundsInRoot())
                                        })
                                    }
                                    val navigation: @Composable () -> Unit = {
                                        IconButton(
                                            onClick = { navigationClicks.incrementAndGet() },
                                            modifier = Modifier.onGloballyPositioned {
                                                navigationBounds.set(it.boundsInRoot())
                                            },
                                        ) { Box(Modifier.size(24.dp)) }
                                    }
                                    val action: @Composable () -> Unit = {
                                        IconButton(
                                            onClick = { actionClicks.incrementAndGet() },
                                            modifier = Modifier.onGloballyPositioned {
                                                actionBounds.set(it.boundsInRoot())
                                            },
                                        ) { Box(Modifier.size(24.dp)) }
                                    }
                                    if (small) {
                                        SmallTopAppBar(
                                            "Songs", modifier, navigationIcon = navigation, actions = { action() },
                                            scrollBehavior = behavior, bottomContent = bottom,
                                        )
                                    } else {
                                        TopAppBar(
                                            "Songs", modifier, navigationIcon = navigation, actions = { action() },
                                            scrollBehavior = behavior, bottomContent = bottom,
                                        )
                                    }
                                },
                            ) { padding ->
                                LazyColumn(
                                    modifier = Modifier.fillMaxSize(),
                                    state = list,
                                    contentPadding = padding,
                                ) {
                                    items(100) { Box(Modifier.height(48.dp).fillMaxWidth()) }
                                }
                                SideEffect { ready.countDown() }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue("Indexed page did not compose", ready.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            val bar = barBounds.get()
            val lower = lowerBounds.get()
            val statusBar = ViewCompat.getRootWindowInsets(view)
                ?.getInsetsIgnoringVisibility(WindowInsetsCompat.Type.statusBars())?.top ?: 0
            assertTrue("Title area did not measure", lower.top > bar.top + statusBar)
            val titleY = (bar.top + statusBar + lower.top) / 2

            fun tap(x: Float, y: Float) {
                instrumentation.runOnMainSync {
                    val time = SystemClock.uptimeMillis()
                    listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP).forEach { action ->
                        val event = MotionEvent.obtain(time, time, action, x, y, 0)
                        event.source = InputDevice.SOURCE_TOUCHSCREEN
                        try {
                            view.dispatchTouchEvent(event)
                        } finally {
                            event.recycle()
                        }
                    }
                }
            }

            for ((bounds, clicks) in listOf(navigationBounds to navigationClicks, actionBounds to actionClicks)) {
                val button = bounds.get()
                assertTrue("Top bar button did not measure", button.width > 0f && button.height > 0f)
                tap(button.center.x, button.center.y)
                SystemClock.sleep(80)
                tap(button.center.x, button.center.y)
                instrumentation.waitForIdleSync()
                assertEquals("Both taps should activate the button", 2, clicks.get())
                assertEquals("A button double tap must leave the list in place", 20, list.firstVisibleItemIndex)
            }

            tap(lower.center.x, lower.center.y)
            SystemClock.sleep(80)
            tap(lower.center.x, lower.center.y)
            instrumentation.waitForIdleSync()
            assertEquals(20, list.firstVisibleItemIndex)
            SystemClock.sleep(android.view.ViewConfiguration.getDoubleTapTimeout().toLong())

            tap(bar.center.x, titleY)
            assertEquals(20, list.firstVisibleItemIndex)
            SystemClock.sleep(80)
            tap(bar.center.x, titleY)
            val deadline = SystemClock.uptimeMillis() + 3_000L
            while (list.firstVisibleItemIndex != 0 && SystemClock.uptimeMillis() < deadline) {
                instrumentation.waitForIdleSync()
                SystemClock.sleep(16)
            }
            assertEquals(0, list.firstVisibleItemIndex)
            assertEquals(0, list.firstVisibleItemScrollOffset)
        }
    }

    @Test
    fun progressiveGlassBarMeasuresWithStaleCollapseOffset() {
        assumeTrue(isRuntimeShaderSupported())
        val measured = CountDownLatch(1)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        MiuixTheme(colors = lightColorScheme()) {
                            GlassTopAppBar(
                                title = "Top app bar",
                                modifier = Modifier
                                    .requiredWidth(with(LocalDensity.current) { 1220.toDp() })
                                    .onSizeChanged { if (it.width == 1220 && it.height > 0) measured.countDown() },
                                backdrop = rememberLayerBackdrop(),
                                progressiveBlur = true,
                                scrollBehavior = MiuixScrollBehavior(
                                    state = rememberTopAppBarState(
                                        initialHeightOffsetLimit = -1f,
                                        initialHeightOffset = -Float.MAX_VALUE,
                                    ),
                                ),
                            )
                        }
                    }
                })
            }
            assertTrue("The progressive Glass bar did not measure", measured.await(5, TimeUnit.SECONDS))
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
    }

    private fun checkBar(small: Boolean) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val ready = CountDownLatch(1)
        val barBounds = AtomicReference(Rect.Zero)
        val bodyBounds = AtomicReference(Rect.Zero)
        val barColor = Color(0xFF1457AD)
        val statusBars = WindowInsetsCompat.Type.statusBars()
        lateinit var view: ComposeView
        lateinit var controller: WindowInsetsControllerCompat
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                WindowCompat.setDecorFitsSystemWindows(activity.window, false)
                controller = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
                view = ComposeView(activity).apply {
                    setContent {
                        MiuixTheme(colors = lightColorScheme(surface = barColor)) {
                            PageScaffold(
                                topBar = {
                                    TopBarBackdrop(backdrop = null) {
                                        val modifier = Modifier
                                            .onGloballyPositioned { barBounds.set(it.boundsInRoot()) }
                                        if (small) {
                                            SmallTopAppBar(
                                                title = "Status bar space",
                                                modifier = modifier,
                                                color = barColor,
                                            )
                                        } else {
                                            TopAppBar(
                                                title = "Status bar space",
                                                modifier = modifier,
                                                color = barColor,
                                            )
                                        }
                                    }
                                },
                            ) { padding ->
                                Box(Modifier.fillMaxSize().padding(padding)) {
                                    Box(Modifier.fillMaxSize().onGloballyPositioned {
                                        bodyBounds.set(it.boundsInRoot())
                                        ready.countDown()
                                    })
                                }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue("Top bar did not measure", ready.await(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            val originalVisible = ViewCompat.getRootWindowInsets(view)?.isVisible(statusBars) ?: true
            fun setVisible(visible: Boolean) {
                instrumentation.runOnMainSync {
                    if (visible) controller.show(statusBars) else controller.hide(statusBars)
                }
                val deadline = SystemClock.uptimeMillis() + 5_000
                while (ViewCompat.getRootWindowInsets(view)?.isVisible(statusBars) != visible &&
                    SystemClock.uptimeMillis() < deadline
                ) {
                    SystemClock.sleep(20)
                }
                assertEquals(visible, ViewCompat.getRootWindowInsets(view)?.isVisible(statusBars))
                SystemClock.sleep(250)
                instrumentation.waitForIdleSync()
            }
            fun assertTopRegionColor() {
                val topInset = ViewCompat.getRootWindowInsets(view)
                    ?.getInsetsIgnoringVisibility(statusBars)?.top ?: 0
                assumeTrue("A top status-bar region is required", topInset > 0)
                instrumentation.runOnMainSync {
                    val bitmap = view.drawToBitmap()
                    try {
                        assertEquals(barColor.toArgb(), bitmap.getPixel(bitmap.width / 2, topInset / 2))
                    } finally {
                        bitmap.recycle()
                    }
                }
            }
            try {
                setVisible(true)
                val visibleBounds = barBounds.get() to bodyBounds.get()
                assertTrue(visibleBounds.first.height > 0)
                assertTopRegionColor()
                setVisible(false)
                assertEquals(visibleBounds, barBounds.get() to bodyBounds.get())
                assertTopRegionColor()
                setVisible(true)
                assertEquals(visibleBounds, barBounds.get() to bodyBounds.get())
                assertTopRegionColor()
            } finally {
                instrumentation.runOnMainSync {
                    if (originalVisible) controller.show(statusBars) else controller.hide(statusBars)
                }
            }
        }
    }
}
