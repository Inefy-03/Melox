package com.melox.player

import android.content.Context
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import com.melox.player.ui.screen.playback.PlaybackSpeedSelector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEvent
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import com.melox.player.ui.FloatingBottomBarVisibility
import com.melox.player.ui.GlassPortraitPlayerScaffold
import com.melox.player.ui.LocalAdaptiveWindowSize
import com.melox.player.ui.PlayerPage
import com.melox.player.ui.glass.GlassSegmentedTabRow
import com.melox.player.ui.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationBar as OfficialGlassNavigationBar
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationBarLayout
import top.yukonga.miuix.kmp.upstream.glass.GlassNavigationItem as OfficialGlassNavigationItem
import com.melox.player.ui.glass.GlassNavigationItem
import com.melox.player.data.repository.SettingsRepository
import com.melox.player.model.AppSettings
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.BottomBarTab
import com.melox.player.model.NavigationTransitionStyle
import com.melox.player.ui.component.GlassMenuEntry
import com.melox.player.ui.component.GlassMenuHost
import com.melox.player.ui.component.GlassMenuLayer
import com.melox.player.ui.component.LocalGlassMenus
import com.melox.player.ui.component.library.LibraryViewButton
import com.melox.player.ui.component.library.SelectionActionsAnimatedContent
import com.melox.player.ui.component.playback.FLOATING_MINI_PLAYER_BOTTOM_PADDING
import com.melox.player.ui.component.playback.PlayerSheetTransitionState
import com.melox.player.ui.component.playback.rememberPlayerSheetVerticalDragModifier
import com.melox.player.ui.navigation.PredictiveNavDisplay
import com.melox.player.ui.screen.settings.BottomBarOrder
import com.melox.player.ui.screen.settings.NavigationStyleSettingsScreen
import top.yukonga.miuix.kmp.basic.DropdownEntry
import top.yukonga.miuix.kmp.basic.DropdownItem
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.glass.GlassPopupAnchor
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.HomeFill
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.navBackStackOf
import kotlinx.coroutines.runBlocking

@RunWith(AndroidJUnit4::class)
class NavigationBarInteractionTest {
    private data class MenuRoute(val detail: Boolean) : NavKey

    @Test
    fun bottomBarReordersImmediatelyFromHandleAndOnlyAfterLongPressFromBody() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val original = listOf(BottomBarTab.HOME, BottomBarTab.SONGS)
        val order = mutableStateOf(original)
        val commits = java.util.concurrent.LinkedBlockingQueue<List<BottomBarTab>>()
        val ready = CountDownLatch(1)
        lateinit var view: ComposeView
        var bounds = Rect.Zero
        var handleInset = 0f
        fun drag(x: Float, hold: Boolean) {
            val down = SystemClock.uptimeMillis()
            fun send(action: Int, fraction: Float) = instrumentation.runOnMainSync {
                val y = bounds.top + bounds.height * fraction
                val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
                try { view.dispatchTouchEvent(event) } finally { event.recycle() }
            }
            send(MotionEvent.ACTION_DOWN, 0.25f)
            if (hold) SystemClock.sleep(android.view.ViewConfiguration.getLongPressTimeout() + 100L)
            send(MotionEvent.ACTION_MOVE, 0.45f)
            send(MotionEvent.ACTION_MOVE, 0.8f)
            instrumentation.waitForIdleSync()
            assertTrue(commits.isEmpty())
            send(MotionEvent.ACTION_UP, 0.8f)
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        MiuixTheme {
                            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                                handleInset = with(LocalDensity.current) { 28.dp.toPx() }
                                Box(Modifier.fillMaxWidth().wrapContentHeight().onGloballyPositioned {
                                    bounds = it.boundsInRoot()
                                    ready.countDown()
                                }) {
                                    BottomBarOrder(order.value, 1) {
                                        order.value = it
                                        commits.add(it)
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            drag(bounds.center.x, hold = false)
            assertEquals(null, commits.poll(500, TimeUnit.MILLISECONDS))
            drag(bounds.right - handleInset, hold = false)
            assertEquals(original.reversed(), commits.poll(5, TimeUnit.SECONDS))
            instrumentation.waitForIdleSync()
            drag(bounds.center.x, hold = true)
            assertEquals(original, commits.poll(5, TimeUnit.SECONDS))
        }
    }

    @Test
    fun navigationStylePreviewsRenderAcrossOrientationsAndBlurSettings() {
        val effectsSupported = isRuntimeShaderSupported()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (size in listOf(IntSize(360, 800), IntSize(800, 360))) {
                for (blurEnabled in listOf(false, true)) {
                    val laidOut = CountDownLatch(1)
                    scenario.onActivity { activity ->
                        activity.setContentView(ComposeView(activity).apply {
                            setContent {
                                MiuixTheme {
                                    CompositionLocalProvider(LocalAdaptiveWindowSize provides size) {
                                        NavigationStyleSettingsScreen(
                                            settings = AppSettings(blurEnabled = blurEnabled),
                                            bottomContentPadding = 0.dp,
                                            listState = rememberLazyListState(),
                                            scrollBehavior = MiuixScrollBehavior(),
                                            liquidGlassSupported = effectsSupported,
                                            isDark = false,
                                            onBack = {},
                                            onNavigationStyleChange = {},
                                            onSmallPlayerBarChange = { _, _ -> },
                                            onHideBottomBarOnSecondaryChange = { _, _ -> },
                                            modifier = Modifier.onGloballyPositioned { laidOut.countDown() },
                                        )
                                    }
                                }
                            }
                        })
                    }
                    assertTrue(
                        "Navigation style settings did not lay out at $size with blur=$blurEnabled",
                        laidOut.await(5, TimeUnit.SECONDS),
                    )
                    instrumentation.waitForIdleSync()
                }
            }
        }
    }

    @Test
    fun removingTheSelectedFifthTabReturnsToTheDefaultTab() = runBlocking {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val repository = SettingsRepository(context)
        val original = repository.loadSettings()
        val welcome = context.getSharedPreferences("welcome", Context.MODE_PRIVATE)
        val welcomeCompleted = welcome.getBoolean("completed", false).takeIf { welcome.contains("completed") }

        fun hasSelectedTab(node: AccessibilityNodeInfo?, label: String): Boolean {
            if (node == null) return false
            if (node.isSelected && (node.text?.toString() == label || node.contentDescription?.toString() == label)) {
                return true
            }
            return (0 until node.childCount).any { hasSelectedTab(node.getChild(it), label) }
        }

        fun awaitSelectedTab(label: String) {
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            while (!hasSelectedTab(instrumentation.uiAutomation.rootInActiveWindow, label)) {
                check(SystemClock.elapsedRealtime() < deadline) { "Tab was never selected: $label" }
                SystemClock.sleep(16)
            }
        }

        try {
            welcome.edit().putBoolean("completed", true).apply()
            repository.setBottomBarStyle(BottomBarStyle.NORMAL)
            repository.setBottomBarItemCount(5)
            repository.setBottomBarOrder(BottomBarTab.entries)
            repository.setDefaultHomePage(BottomBarTab.PLAYLISTS)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                lateinit var playlistsTitle: String
                lateinit var homeTitle: String
                scenario.onActivity {
                    playlistsTitle = it.getString(R.string.home_playlists_title)
                    homeTitle = it.getString(R.string.navigation_home)
                }
                awaitSelectedTab(playlistsTitle)
                repository.setBottomBarItemCount(4)
                awaitSelectedTab(homeTitle)
            }
        } finally {
            repository.setBottomBarItemCount(original.bottomBarItemCount)
            repository.setBottomBarOrder(original.bottomBarOrder)
            repository.setDefaultHomePage(original.defaultHomePage)
            repository.setBottomBarStyle(original.bottomBarStyle)
            welcome.edit().apply {
                if (welcomeCompleted == null) remove("completed")
                else putBoolean("completed", welcomeCompleted)
            }.apply()
        }
    }

    @Test
    fun glassBottomSearchStaysCenteredInItsSlotWhileNavigationResizes() {
        for (direction in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            val showSearch = mutableStateOf(false)
            val barReady = CountDownLatch(1)
            val barGroupWidth = AtomicInteger()
            val searchPositions = ConcurrentLinkedQueue<Float>()
            val capsuleWidths = ConcurrentLinkedQueue<Int>()
            val capsuleCoordinates = AtomicReference<LayoutCoordinates>()
            val searchClearances = ConcurrentLinkedQueue<Float>()
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    activity.setContentView(ComposeView(activity).apply {
                        setContent {
                            MiuixTheme {
                                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                    Box(Modifier.fillMaxSize()) {
                                        GlassNavigationBarLayout(
                                            modifier = Modifier.width(260.dp).onSizeChanged {
                                                barGroupWidth.set(it.width)
                                            },
                                            trailingAction = if (showSearch.value) {
                                                {
                                                    Box(Modifier.size(54.dp).onGloballyPositioned { coordinates ->
                                                        val localCenter = Offset(coordinates.size.width / 2f, coordinates.size.height / 2f)
                                                        searchPositions.add(coordinates.localToRoot(localCenter).x)
                                                        val capsule = capsuleCoordinates.get()?.takeIf { it.isAttached }
                                                            ?: return@onGloballyPositioned
                                                        val clearance = if (direction == LayoutDirection.Ltr) {
                                                            coordinates.localToRoot(Offset.Zero).x -
                                                                capsule.localToRoot(Offset(capsule.size.width.toFloat(), 0f)).x
                                                        } else {
                                                            capsule.localToRoot(Offset.Zero).x -
                                                                coordinates.localToRoot(Offset(coordinates.size.width.toFloat(), 0f)).x
                                                        }
                                                        searchClearances.add(clearance)
                                                    })
                                                }
                                            } else null,
                                        ) {
                                            Box(Modifier.width(260.dp).height(54.dp)
                                                .onGloballyPositioned { capsuleCoordinates.set(it) }
                                                .onSizeChanged {
                                                    capsuleWidths.add(it.width)
                                                    barReady.countDown()
                                                })
                                        }
                                    }
                                }
                            }
                        }
                    })
                }
                assertTrue(barReady.await(5, TimeUnit.SECONDS))
                scenario.onActivity { showSearch.value = true }
                SystemClock.sleep(600)
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                assertEquals(barGroupWidth.get(), capsuleWidths.first())
                assertTrue("The navigation capsule should reserve space for search", capsuleWidths.first() > capsuleWidths.last())
                assertTrue(searchPositions.isNotEmpty())
                assertTrue("Search moved away from its final slot in $direction",
                    searchPositions.all { kotlin.math.abs(it - searchPositions.last()) <= 1f })
                scenario.onActivity { showSearch.value = false }
                SystemClock.sleep(600)
                InstrumentationRegistry.getInstrumentation().waitForIdleSync()
                assertEquals(barGroupWidth.get(), capsuleWidths.last())
                assertTrue("Search should never overlap the capsule in $direction",
                    searchClearances.isNotEmpty() && searchClearances.all { it >= -1f })
            }
        }
    }

    @Test
    fun glassTopActionsReleaseOutgoingWidthDuringTheFade() {
        val selection = mutableStateOf(false)
        val regularReady = CountDownLatch(1)
        val exitDrawn = CountDownLatch(1)
        val groupWidth = AtomicInteger()
        val outgoingFrameWidth = AtomicInteger()
        val selectedWidth = AtomicInteger()

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        MiuixTheme {
                            SelectionActionsAnimatedContent(
                                selectionMode = selection.value,
                                modifier = Modifier.onSizeChanged { groupWidth.set(it.width) },
                                selectionActions = {
                                    Box(Modifier.size(44.dp)
                                        .onSizeChanged { selectedWidth.set(it.width) })
                                },
                                defaultActions = {
                                    Box(Modifier.width(96.dp).height(44.dp)
                                        .drawWithContent {
                                            drawContent()
                                            if (selection.value && selectedWidth.get() > 0) {
                                                outgoingFrameWidth.set(groupWidth.get())
                                                exitDrawn.countDown()
                                            } else if (!selection.value) {
                                                regularReady.countDown()
                                            }
                                        })
                                },
                            )
                        }
                    }
                })
            }
            assertTrue(regularReady.await(5, TimeUnit.SECONDS))
            val regularWidth = groupWidth.get()
            scenario.onActivity { selection.value = true }
            assertTrue("Outgoing actions should draw while the new actions are laid out", exitDrawn.await(5, TimeUnit.SECONDS))
            assertTrue(regularWidth > selectedWidth.get())
            assertEquals(selectedWidth.get(), outgoingFrameWidth.get())
        }
    }

    @Test
    fun floatingBottomBarReservesSpaceAgainAfterReturningWithoutRecreatingItsContent() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val visible = mutableStateOf(true)
        val reservedHeight = AtomicInteger(-1)
        val mounts = AtomicInteger()
        val fullHeight = AtomicInteger()

        fun awaitHeight(expected: () -> Int) {
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            do {
                if (fullHeight.get() > 0 && reservedHeight.get() == expected()) return
                SystemClock.sleep(16)
            } while (SystemClock.elapsedRealtime() < deadline)
            assertEquals(expected(), reservedHeight.get())
            assertTrue(fullHeight.get() > 0)
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        MiuixTheme {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                                FloatingBottomBarVisibility(
                                    visible = visible.value,
                                    modifier = Modifier.onSizeChanged { reservedHeight.set(it.height) },
                                    playerNavigationOffset = { 0f },
                                ) {
                                    DisposableEffect(Unit) {
                                        mounts.incrementAndGet()
                                        onDispose { }
                                    }
                                    Box(Modifier.width(240.dp).height(64.dp).onSizeChanged { fullHeight.set(it.height) })
                                }
                            }
                        }
                    }
                })
            }
            awaitHeight(fullHeight::get)
            repeat(2) {
                instrumentation.runOnMainSync { visible.value = false }
                awaitHeight { 0 }
                instrumentation.runOnMainSync { visible.value = true }
                awaitHeight(fullHeight::get)
            }
            assertEquals(1, mounts.get())
        }
    }

    @Test
    fun glassMiniPlayerOpensFromTapAndDragAfterNavigationHides() {
        val showNavigation = mutableStateOf(true)
        val miniBounds = AtomicReference(Rect.Zero)
        val transition = PlayerSheetTransitionState()
        val miniReady = CountDownLatch(1)
        val navigationSelections = AtomicInteger()
        lateinit var view: ComposeView

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                view = ComposeView(activity).apply {
                    setContent {
                        MiuixTheme {
                            GlassPortraitPlayerScaffold(
                                selectedTab = 0,
                                onTabSelected = { navigationSelections.incrementAndGet() },
                                navigationItems = listOf(NavigationItem("Home", MiuixIcons.Symbol.HomeFill.toImageVector())),
                                blurEnabled = false,
                                effectsSupported = false,
                                isDark = false,
                                showNavigation = showNavigation.value,
                                playerNavigationOffset = { 0f },
                                miniPlayer = { chrome, _ ->
                                    val drag = rememberPlayerSheetVerticalDragModifier(
                                        enabled = true,
                                        hasItem = true,
                                        onDragStart = { transition.beginMiniPlayerDrag() },
                                        onDrag = transition::dragBy,
                                        onDragEnd = transition::endDrag,
                                        onDragCancel = transition::cancelDrag,
                                    )
                                    Box(Modifier.fillMaxWidth()
                                        .padding(bottom = FLOATING_MINI_PLAYER_BOTTOM_PADDING)
                                        .height(chrome.height)
                                        .onGloballyPositioned {
                                            val bounds = it.boundsInRoot()
                                            miniBounds.set(bounds)
                                            transition.updateMiniPlayerBounds(bounds)
                                            miniReady.countDown()
                                        }
                                        .then(drag)
                                        .clickable { transition.open() })
                                },
                                bottomSearchAction = null,
                                showBottomSearch = true,
                            ) {
                                Box(Modifier.fillMaxSize().onGloballyPositioned {
                                    transition.updateFullPlayerBounds(it.boundsInRoot())
                                })
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(miniReady.await(5, TimeUnit.SECONDS))
            val shownBottom = miniBounds.get().bottom
            scenario.onActivity { showNavigation.value = false }
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            while (miniBounds.get().bottom <= shownBottom && SystemClock.elapsedRealtime() < deadline) {
                SystemClock.sleep(16)
            }
            assertTrue(miniBounds.get().bottom > shownBottom)
            SystemClock.sleep(500)

            scenario.onActivity { activity ->
                val bounds = miniBounds.get()
                val startY = bounds.bottom - 4 * activity.resources.displayMetrics.density
                fun dispatch(action: Int, y: Float, downTime: Long, elapsed: Long) {
                    val event = MotionEvent.obtain(downTime, downTime + elapsed, action, bounds.center.x, y, 0)
                    try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                }

                val tapTime = SystemClock.uptimeMillis() - 300
                dispatch(MotionEvent.ACTION_DOWN, startY, tapTime, 0)
                dispatch(MotionEvent.ACTION_UP, startY, tapTime, 40)
                assertTrue("Tapping the mini player should open the player", transition.targetOpen)

                transition.close()
                val dragTime = tapTime + 60
                dispatch(MotionEvent.ACTION_DOWN, startY, dragTime, 0)
                dispatch(MotionEvent.ACTION_MOVE, startY * 0.7f, dragTime, 80)
                dispatch(MotionEvent.ACTION_MOVE, startY * 0.2f, dragTime, 160)
                assertTrue("Dragging the mini player should expand the player", transition.progress > 0.5f)
                dispatch(MotionEvent.ACTION_UP, startY * 0.2f, dragTime, 200)
                assertTrue(transition.targetOpen)
                assertEquals(0, navigationSelections.get())
            }
        }
    }

    @Test
    fun iconDropdownReleasesPredictiveBackWhenDismissed() {
        val input = DirectNavigationEventInput()
        val stack = navBackStackOf(MenuRoute(false), MenuRoute(true))
        val anchorBounds = AtomicReference(Rect.Zero)
        var ownsBack: () -> Boolean = { false }
        var expanded = false
        var depth = 0f
        lateinit var view: ComposeView
        val instrumentation = InstrumentationRegistry.getInstrumentation()

        fun await(message: String, condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            while (true) {
                var reached = false
                instrumentation.runOnMainSync { reached = condition() }
                if (reached) return
                check(SystemClock.elapsedRealtime() < deadline) { message }
                SystemClock.sleep(16)
            }
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val owner = object : NavigationEventDispatcherOwner {
                    override val navigationEventDispatcher = NavigationEventDispatcher().also { it.addInput(input) }
                }
                view = ComposeView(activity).apply {
                    setContent {
                        val menus = remember { mutableStateMapOf<Any, GlassMenuEntry>() }
                        SideEffect { ownsBack = { menus.values.any { it.ownsBack() } } }
                        CompositionLocalProvider(
                            LocalNavigationEventDispatcherOwner provides owner,
                            LocalGlassMenus provides menus,
                        ) {
                            MiuixTheme {
                                Scaffold(popupHost = { GlassMenuLayer(menus) }) {
                                    PredictiveNavDisplay(
                                        backStack = stack,
                                        predictiveBackEnabled = true,
                                        transitionStyle = NavigationTransitionStyle.MIUIX,
                                        isDark = false,
                                        menuOwnsBack = { menus.values.any { it.ownsBack() } },
                                        onBack = { stack.removeLast() },
                                    ) {
                                        entry<MenuRoute> { route ->
                                            if (route.detail) {
                                                val transition = LocalNavTransitionScope.current
                                                val relativeDepth = transition.relativeDepth
                                                SideEffect { depth = relativeDepth }
                                                GlassMenuHost(
                                                    entries = listOf(DropdownEntry(listOf(DropdownItem(text = "Sort")))),
                                                    modifier = Modifier.onGloballyPositioned { anchorBounds.set(it.boundsInRoot()) },
                                                    enabled = true,
                                                    collapseOnSelection = true,
                                                    onExpandedChange = { expanded = it },
                                                    content = { Text("Menu") },
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            await("The detail toolbar did not lay out") { !anchorBounds.get().isEmpty }
            scenario.onActivity {
                val center = anchorBounds.get().center
                val downTime = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, center.x, center.y, 0)
                    try { view.dispatchTouchEvent(event) } finally { event.recycle() }
                }
            }
            await("The dropdown did not open") { expanded && ownsBack() }
            val popupFrame = CountDownLatch(1)
            scenario.onActivity { view.postOnAnimation { view.postOnAnimation { popupFrame.countDown() } } }
            assertTrue(popupFrame.await(5, TimeUnit.SECONDS))
            scenario.onActivity {
                input.backStarted(NavigationEvent(progress = 0f))
                input.backProgressed(NavigationEvent(progress = 0.5f))
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity {
                assertEquals(0f, depth, 0.001f)
                input.backCancelled()
                assertTrue(expanded)
                assertEquals(2, stack.size)
                input.backStarted(NavigationEvent(progress = 0f))
                input.backProgressed(NavigationEvent(progress = 0.5f))
                input.backCompleted()
                assertFalse(expanded)
                assertFalse(ownsBack())
                assertEquals(2, stack.size)
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { input.backCompleted() }
            await("Back did not return to the page stack") { stack.size == 1 }
        }
    }

    @Test
    @Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")
    fun libraryViewMenuKeepsItsAnchorWhileThePageRebuilds() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        val split = mutableStateOf(false)
        data class PageMount(val split: Boolean, val menuClosing: Boolean, val anchorAttached: Boolean)
        val pages = ConcurrentLinkedQueue<PageMount>()
        val menus = mutableStateMapOf<Any, GlassMenuEntry>()

        fun <T : Any> await(message: String, sample: () -> T?): T {
            val deadline = SystemClock.elapsedRealtime() + 5_000L
            while (true) {
                sample()?.let { return it }
                check(SystemClock.elapsedRealtime() < deadline) { message }
                SystemClock.sleep(16)
            }
        }

        fun click(label: String) {
            val clicked = await("Control never became clickable: $label") {
                val root = instrumentation.uiAutomation.rootInActiveWindow ?: return@await null
                fun find(node: AccessibilityNodeInfo): AccessibilityNodeInfo? {
                    if (node.text?.toString() == label || node.contentDescription?.toString() == label) {
                        var target: AccessibilityNodeInfo? = node
                        while (target != null && !target.isClickable) target = target.parent
                        if (target?.isVisibleToUser == true) return target
                    }
                    for (index in 0 until node.childCount) {
                        node.getChild(index)?.let { child -> find(child)?.let { return it } }
                    }
                    return null
                }
                find(root)?.performAction(AccessibilityNodeInfo.ACTION_CLICK)?.takeIf { it }
            }
            assertTrue(clicked)
        }

        fun currentMenu(): Pair<Any, Boolean>? {
            var result: Pair<Any, Boolean>? = null
            instrumentation.runOnMainSync {
                result = menus.entries.singleOrNull()?.let { it.key to it.value.needsBackdrop() }
            }
            return result
        }

        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        MiuixTheme {
                            CompositionLocalProvider(LocalGlassMenus provides menus) {
                                Scaffold(popupHost = { GlassMenuLayer(menus) }) {
                                    val splitView = split.value
                                    PlayerPage(
                                        title = "Library",
                                        outerPadding = PaddingValues(),
                                        scrollBehavior = MiuixScrollBehavior(),
                                        useSmallTopAppBar = false,
                                        layoutKey = splitView,
                                        actions = { if (splitView) Text("Sort") },
                                        trailingAction = {
                                            LibraryViewButton(splitView, onSplitViewChange = { split.value = it })
                                        },
                                    ) { _, _ ->
                                        DisposableEffect(Unit) {
                                            val menu = menus.entries.singleOrNull()
                                            pages.add(
                                                PageMount(
                                                    split = splitView,
                                                    menuClosing = menu?.value?.needsBackdrop?.invoke() == true,
                                                    anchorAttached = (menu?.key as? GlassPopupAnchor)
                                                        ?.containerCoordinates?.isAttached == true,
                                                ),
                                            )
                                            onDispose { }
                                        }
                                    }
                                }
                            }
                        }
                    }
                })
            }
            val anchor = await("The view menu did not register") { currentMenu() }.first
            await("The initial page did not mount") { pages.poll() }
            for ((enabled, option) in listOf(true to R.string.library_view_split, false to R.string.library_view_preview)) {
                click(context.getString(R.string.library_view_action))
                click(context.getString(option))
                assertEquals(
                    "The new page must mount while the original anchor is attached and the menu is closing",
                    PageMount(split = enabled, menuClosing = true, anchorAttached = true),
                    await("The page did not rebuild") { pages.poll() },
                )
                val settled = await("The original menu did not settle") {
                    currentMenu()?.takeIf { !it.second }
                }
                assertTrue("The menu must keep the original anchor", settled.first === anchor)
            }
        }
    }

    @Test
    fun framedSpeedThumbScrollsAtEdgeAndCommitsOnlyOnRelease() {
        val ready = CountDownLatch(1)
        val bounds = AtomicReference(Rect.Zero)
        val selections = mutableListOf<Int>()
        val selected = mutableIntStateOf(0)
        lateinit var view: ComposeView
        var density = 1f
        fun onMain(block: () -> Unit) = InstrumentationRegistry.getInstrumentation().runOnMainSync(block)
        fun event(action: Int, x: Float, downTime: Long) = onMain {
            val rect = bounds.get()
            val motion = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, rect.center.y, 0)
            try { view.dispatchTouchEvent(motion) } finally { motion.recycle() }
        }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                density = activity.resources.displayMetrics.density
                view = ComposeView(activity).apply {
                    setContent {
                        MiuixTheme {
                            Box(Modifier.fillMaxSize()) {
                                GlassSegmentedTabRow(
                                    tabs = List(14) { it.toString() },
                                    selectedIndex = selected.intValue,
                                    onSelect = { selections += it; selected.intValue = it },
                                    backdrop = null,
                                    tabWidth = 64.dp,
                                    modifier = Modifier.width(240.dp).onGloballyPositioned {
                                        bounds.set(it.boundsInRoot())
                                        ready.countDown()
                                    },
                                )
                            }
                        }
                    }
                }
                activity.setContentView(view)
            }
            assertTrue(ready.await(5, TimeUnit.SECONDS))
            val initialBounds = bounds.get()
            val downTime = SystemClock.uptimeMillis()
            event(MotionEvent.ACTION_DOWN, initialBounds.left + 35 * density, downTime)
            event(MotionEvent.ACTION_MOVE, initialBounds.right - 8 * density, downTime)
            SystemClock.sleep(1400)
            onMain { assertTrue(selections.isEmpty()) }
            event(MotionEvent.ACTION_UP, initialBounds.right - 8 * density, downTime)
            onMain {
                assertEquals(1, selections.size)
                assertTrue("The held thumb must advance beyond the initially visible tabs", selections.single() > 3)
                assertEquals(initialBounds, bounds.get())
                selected.intValue = 0
            }
            SystemClock.sleep(500)
            val cancelTime = SystemClock.uptimeMillis()
            event(MotionEvent.ACTION_DOWN, initialBounds.left + 35 * density, cancelTime)
            event(MotionEvent.ACTION_MOVE, initialBounds.right - 8 * density, cancelTime)
            SystemClock.sleep(200)
            event(MotionEvent.ACTION_CANCEL, initialBounds.right - 8 * density, cancelTime)
            onMain { assertEquals(1, selections.size) }
        }
    }

    @Test
    fun framedPlaybackSpeedMeasuresAtNarrowAndWideWidthsWithLargeText() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            for (width in listOf(240.dp, 640.dp)) {
                for (fontScale in listOf(1f, 1.6f)) {
                    val ready = CountDownLatch(1)
                    scenario.onActivity { activity ->
                        activity.setContentView(ComposeView(activity).apply {
                            setContent {
                                MiuixTheme {
                                    val density = LocalDensity.current
                                    CompositionLocalProvider(
                                        LocalDensity provides Density(density.density, fontScale),
                                    ) {
                                        Box(
                                            Modifier.requiredWidth(width).onGloballyPositioned {
                                                assertTrue(it.size.width > 0 && it.size.height > 0)
                                                ready.countDown()
                                            },
                                        ) {
                                            PlaybackSpeedSelector(
                                                playbackSpeed = 1f,
                                                onPlaybackSpeedChange = {},
                                            )
                                        }
                                    }
                                }
                            }
                        })
                    }
                    assertTrue("Speed selector did not measure at $width / $fontScale",
                        ready.await(5, TimeUnit.SECONDS))
                }
            }
        }
    }

    @Test
    fun bottomTapAndDragCommitOnlyOnceOnRelease() = withBar { bar ->
        val tap = bar.down(1)
        assertTrue(bar.selections.isEmpty())
        bar.event(MotionEvent.ACTION_UP, tap, 1)
        assertEquals(listOf(1), bar.selections)

        val drag = bar.down(0)
        bar.event(MotionEvent.ACTION_MOVE, drag, 1)
        bar.event(MotionEvent.ACTION_MOVE, drag, 2)
        assertEquals(listOf(1), bar.selections)
        bar.event(MotionEvent.ACTION_UP, drag, 2)
        assertEquals(listOf(1, 2), bar.selections)
    }

    @Test
    fun cancelledBottomDragDoesNotNavigate() = withBar { bar ->
        val drag = bar.down(0)
        bar.event(MotionEvent.ACTION_MOVE, drag, 2)
        bar.event(MotionEvent.ACTION_CANCEL, drag, 2)
        assertTrue(bar.selections.isEmpty())
        assertEquals(0, bar.selected.intValue)
        val tap = bar.down(1)
        bar.event(MotionEvent.ACTION_UP, tap, 1)
        assertEquals(listOf(1), bar.selections)
    }

    @Test
    fun disablingGlassNavigationCancelsAnInFlightSelection() = withBar { bar ->
        val tap = bar.down(1)
        bar.onMain { bar.enabled.value = false }
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        bar.event(MotionEvent.ACTION_UP, tap, 1)
        assertTrue(bar.selections.isEmpty())
    }

    @Test
    fun resizedBottomBarKeepsOriginalHitRegionsInBothDirections() {
        for (direction in LayoutDirection.entries) {
            withBar(direction = direction) { bar ->
                val original = bar.bounds.get()
                val drag = bar.down(0)
                val resized = CountDownLatch(1)
                bar.resized.set(resized)
                bar.onMain { bar.width.value = 320.dp }
                assertTrue("Navigation bar did not resize", resized.await(5, TimeUnit.SECONDS))
                bar.event(MotionEvent.ACTION_MOVE, drag, 1, original)
                assertTrue(bar.selections.isEmpty())
                bar.event(MotionEvent.ACTION_UP, drag, 1, original)
                assertEquals(listOf(1), bar.selections)
            }
        }
    }

    @Test
    fun landscapeNavigationRetainsPressAndDragSelection() = withBar(selectOnRelease = false) { bar ->
        val drag = bar.down(1)
        assertEquals(listOf(1), bar.selections)
        bar.event(MotionEvent.ACTION_MOVE, drag, 2)
        assertEquals(listOf(1, 2), bar.selections)
        bar.event(MotionEvent.ACTION_UP, drag, 2)
        assertEquals(listOf(1, 2), bar.selections)
    }

    private class BarFixture(val direction: LayoutDirection) {
        lateinit var view: ComposeView
        val bounds = AtomicReference(Rect.Zero)
        val width = mutableStateOf(240.dp)
        val selected = mutableIntStateOf(0)
        val enabled = mutableStateOf(true)
        val selections = mutableListOf<Int>()
        val resized = AtomicReference<CountDownLatch?>()

        fun down(index: Int): Long = SystemClock.uptimeMillis().also {
            event(MotionEvent.ACTION_DOWN, it, index)
        }

        fun onMain(action: () -> Unit) =
            InstrumentationRegistry.getInstrumentation().runOnMainSync(action)

        fun event(action: Int, downTime: Long, index: Int, rect: Rect = bounds.get()) {
            val inset = 8f * view.resources.displayMetrics.density
            val logicalX = inset + (index + 0.5f) * (rect.width - inset * 2f) / 3f
            val x = rect.left + if (direction == LayoutDirection.Rtl) rect.width - logicalX else logicalX
            onMain {
                MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, rect.center.y, 0).also {
                    it.source = InputDevice.SOURCE_TOUCHSCREEN
                    view.dispatchTouchEvent(it)
                    it.recycle()
                }
            }
            InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        }
    }

    private fun withBar(
        selectOnRelease: Boolean = true,
        direction: LayoutDirection = LayoutDirection.Ltr,
        check: (BarFixture) -> Unit,
    ) {
        val ready = CountDownLatch(1)
        val fixture = BarFixture(direction)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                fixture.view = ComposeView(activity).apply {
                    setContent {
                        MiuixTheme {
                            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                                Box(Modifier.fillMaxSize()) {
                                    val barModifier = Modifier.width(fixture.width.value)
                                        .onGloballyPositioned {
                                            val bounds = it.boundsInRoot()
                                            val previous = fixture.bounds.getAndSet(bounds)
                                            if (previous.width != bounds.width) fixture.resized.get()?.countDown()
                                        }
                                        .drawWithContent {
                                            drawContent()
                                            ready.countDown()
                                        }
                                    if (selectOnRelease) {
                                        OfficialGlassNavigationBar(
                                            items = List(3) { OfficialGlassNavigationItem(MiuixIcons.Symbol.HomeFill.toImageVector(), "Tab $it") },
                                            selectedIndex = fixture.selected.intValue,
                                            onSelect = {
                                                fixture.selections += it
                                                fixture.selected.intValue = it
                                            },
                                            backdrop = null,
                                            defaultWindowInsetsPadding = false,
                                            enabled = fixture.enabled.value,
                                            stroke = null,
                                            shadow = null,
                                            modifier = barModifier,
                                        )
                                    } else {
                                        GlassNavigationBar(
                                            items = List(3) { GlassNavigationItem(MiuixIcons.Symbol.HomeFill.toImageVector(), "Tab $it") },
                                            selectedIndex = fixture.selected.intValue,
                                            onSelect = {
                                                fixture.selections += it
                                                fixture.selected.intValue = it
                                            },
                                            backdrop = null,
                                            defaultWindowInsetsPadding = false,
                                            selectOnRelease = selectOnRelease,
                                            labelsOnly = !selectOnRelease,
                                            stroke = null,
                                            shadow = null,
                                            modifier = barModifier,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                activity.setContentView(fixture.view)
            }
            assertTrue("Navigation bar did not draw", ready.await(5, TimeUnit.SECONDS))
            check(fixture)
        }
    }
}
