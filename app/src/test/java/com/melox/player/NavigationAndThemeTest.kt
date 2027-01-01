package com.melox.player

import android.Manifest
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.melox.player.ui.LocalTaskScrollPositions
import com.melox.player.ui.TaskScrollPositions
import com.melox.player.ui.component.playback.rememberPlayerSheetTransitionState
import com.melox.player.ui.rememberTaskListState
import com.melox.player.ui.rememberTaskGridState
import com.melox.player.ui.rememberTaskPagerState
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.PathNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.dp
import com.melox.player.model.AppSettings
import com.melox.player.ui.screen.settings.bottomBarDragTarget
import com.melox.player.ui.screen.settings.bottomBarPreviewOrder
import com.melox.player.model.BottomBarStyle
import com.melox.player.model.BottomBarTab
import com.melox.player.model.defaultHomePageChoices
import com.melox.player.model.resolveSettingsEntryPage
import com.melox.player.model.settingsEntryCandidates
import com.melox.player.model.resolveDefaultHomePage
import com.melox.player.model.parseBottomBarOrder
import com.melox.player.model.DynamicColorSource
import com.melox.player.model.LyricsOrder
import com.melox.player.model.NavigationTransitionStyle
import com.melox.player.model.NavigationStyleOptions
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.ThemeMode
import com.melox.player.ui.AppRoute
import com.melox.player.ui.TaskNavigation
import com.melox.player.ui.ScrollPosition
import com.melox.player.ui.component.library.shouldClearSearchFocusAfterImeDismissed
import com.melox.player.ui.component.filledMusic1
import com.melox.player.ui.floatingBottomBarAvailableWidth
import com.melox.player.ui.floatingNavigationBarBottomPadding
import com.melox.player.ui.dockedNavigationBarCornerGap
import com.melox.player.ui.isMiuixWideLayout
import com.melox.player.ui.isPhoneLandscape
import com.melox.player.ui.navigation.navigationTransitionCornerRadius
import com.melox.player.ui.navigation.ordinaryBackHandlerEnabled
import com.melox.player.ui.navigation.predictiveBackHandlerEnabled
import com.melox.player.ui.requiredAudioPermission
import com.melox.player.ui.resolveBottomBarStyle
import com.melox.player.ui.rootPagerUserScrollEnabled
import com.melox.player.ui.screen.settings.navigationStylePreviewColumnCount
import com.melox.player.ui.screen.settings.expandedNavigationStyleBottomSpace
import com.melox.player.ui.screen.settings.portraitNavigationStylePreviewHeight
import com.melox.player.ui.secondaryBottomBarTabs
import com.melox.player.ui.shouldShowNavigation
import com.melox.player.ui.shouldTriggerTabSwitchHaptic
import com.melox.player.ui.shouldUseNavigationRail
import com.melox.player.ui.theme.resolveDynamicColorSeed
import com.melox.player.ui.theme.desktopCmfSupported
import com.melox.player.ui.theme.toColorSchemeMode
import com.melox.player.ui.usesNormalMiniPlayerChrome
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Music
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode

class NavigationAndThemeTest {
    private class TestActivity : ViewModelStoreOwner {
        override val viewModelStore = ViewModelStore()
        val owner = ViewModelProvider(this, viewModelFactory { initializer { MainSessionOwner() } })[
            MainSessionOwner::class.java
        ]
    }

    private class TestConnection : ViewModel() {
        var releases = 0
        override fun onCleared() { releases++ }
    }

    @Test
    fun replacementKeepsTheOriginalConnectionUntilTheLastActivityIsGone() {
        for (destroyFirst in listOf(true, false)) {
            val first = TestActivity()
            assertTrue(first.owner.attach(null))
            val session = first.owner.session
            fun connection(owner: MainSessionOwner) = ViewModelProvider(
                owner.session, viewModelFactory { initializer { TestConnection() } },
            )[TestConnection::class.java]
            val original = connection(first.owner)
            session.retain()
            if (destroyFirst) first.viewModelStore.clear()
            val next = TestActivity()
            assertTrue(next.owner.attach(session))
            if (!destroyFirst) first.viewModelStore.clear()
            assertFalse(next.owner.attach(null))
            assertTrue(original === connection(next.owner))
            assertEquals(0, original.releases)
            next.viewModelStore.clear()
            assertEquals(1, original.releases)
        }
    }

    @Test
    fun onlyFreshUpdateLauncherTaskReplacementCanTakeOverTheVisiblePage() {
        fun matches(
            first: Long = 10, installed: Long = 100, created: Long = 1_100,
            elapsed: Long = 2_000, launcher: Boolean = true, flags: Int = 0x10008000,
        ) = isUpdateReplacement(first, installed, created, elapsed, launcher, flags)
        assertTrue(matches())
        assertTrue(matches(elapsed = 3_500))
        assertFalse(matches(first = 100))
        assertFalse(matches(created = 99))
        assertFalse(matches(created = 90_100))
        assertFalse(matches(elapsed = 15_000))
        assertFalse(matches(elapsed = -1))
        assertFalse(matches(launcher = false))
        assertFalse(matches(flags = 0x10200000)) // Ordinary launcher with RESET_TASK_IF_NEEDED.
        assertFalse(matches(flags = 0x10000000))
        assertFalse(matches(flags = 0x00008000))
    }

    @Test
    fun updateRestoresByTabIdentityAndPreservesDefaultForNormalLaunch() {
        val tabs = listOf(BottomBarTab.LIBRARY, BottomBarTab.SETTINGS, BottomBarTab.SONGS)
        val saved = TaskNavigation(tab = "SETTINGS", route = AppRoute.LYRICS_INTERFACE,
            libraryPage = 2, playerOpen = true, artworkPage = false,
            positions = mapOf("songs" to ScrollPosition(17, 23)))
        val restored = TaskNavigation.decode(saved.encode())!!
        assertEquals(saved, restored)
        assertEquals(BottomBarTab.SETTINGS, restored.initialTab(tabs, BottomBarTab.SONGS))
        assertEquals(BottomBarTab.SONGS, restored.initialTab(tabs.filterNot { it == BottomBarTab.SETTINGS }, BottomBarTab.SONGS))
        assertEquals(BottomBarTab.SONGS, TaskNavigation().initialTab(tabs, BottomBarTab.SONGS))
        assertEquals(null, TaskNavigation.decode("invalid"))
        assertEquals(AppRoute.ROOT, TaskNavigation.decode("""{"route":"OBSOLETE"}""")!!.route)
    }

    @Test
    fun updateReopensLyricsAndPositionsOnTheFirstCompositionOnly() = runBlocking {
        val saved = mapOf(
            "songs" to ScrollPosition(17, 23),
            "albums" to ScrollPosition(8, 11),
            "artist.page" to ScrollPosition(1, 0),
        )
        val positions = TaskScrollPositions(saved)
        repeat(2) { pass ->
            withArtworkComposition(content = {
                CompositionLocalProvider(LocalTaskScrollPositions provides positions, LocalDensity provides Density(2f)) {
                    rememberTaskListState("songs")
                    rememberTaskGridState("albums")
                    rememberTaskPagerState("artist.page", 2)
                    val player = rememberPlayerSheetTransitionState(initiallyOpen = true, artworkPage = false)
                    assertTrue(player.targetOpen)
                    assertFalse(player.fullPlayerArtworkPageSelected)
                }
            }) {
                frame(0)
                assertEquals(if (pass == 0) saved else saved.mapValues { ScrollPosition(0, 0) }, positions.snapshot())
            }
        }
    }

    @Test
    fun updateKeepsDetailParentsButDiscardsIncompleteDestinations() {
        val detail = TaskNavigation(tab = "LIBRARY", route = AppRoute.ALBUM_DETAIL,
            album = "album", artist = "artist", albumParent = AppRoute.ARTIST_DETAIL,
            parentArtist = "artist", libraryParent = AppRoute.PLAYLIST_DETAIL, playlist = "playlist")
        assertEquals(detail, TaskNavigation.decode(detail.encode()))
        assertEquals(AppRoute.ROOT, TaskNavigation.decode(detail.copy(album = null).encode())!!.route)
        assertEquals(AppRoute.ROOT, TaskNavigation.decode(detail.copy(playlist = null).encode())!!.libraryParent)
        assertEquals(AppRoute.ROOT, TaskNavigation.decode(TaskNavigation(route = AppRoute.PLAYLIST_DETAIL).encode())!!.route)
    }

    @Test
    fun onlyTasksSavedByTheCurrentInstallationRestoreNavigation() {
        assertFalse(canRestoreTask(200L, 0L))
        assertFalse(canRestoreTask(200L, 100L))
        assertFalse(canRestoreTask(0L, 0L))
        assertTrue(canRestoreTask(200L, 200L))
    }

    @Test
    fun navigationStylePageReservesExpandedChromeForTheRenderedStyleAndPlayerSize() {
        assertEquals(138.dp, expandedNavigationStyleBottomSpace(BottomBarStyle.GLASS, false, 54.dp, 24.dp))
        assertEquals(153.dp, expandedNavigationStyleBottomSpace(BottomBarStyle.NORMAL, false, 79.dp, 0.dp))
        assertEquals(139.dp, expandedNavigationStyleBottomSpace(BottomBarStyle.NORMAL, true, 79.dp, 0.dp))
        assertEquals(170.dp, expandedNavigationStyleBottomSpace(BottomBarStyle.LIQUID_GLASS, false, 64.dp, 24.dp))
        assertEquals(154.dp, expandedNavigationStyleBottomSpace(BottomBarStyle.LIQUID_GLASS, true, 64.dp, 24.dp))
    }

    @Test
    fun portraitNavigationStylePreviewsReserveTheLargestPlayerAndEqualEdgeClearance() {
        val cardRadius = 20.dp
        val floatingPadding = floatingNavigationBarBottomPadding(0.dp, cardRadius)
        val dockedPadding = dockedNavigationBarCornerGap(cardRadius)
        assertEquals(12.dp, floatingPadding)
        assertEquals(5.dp, dockedPadding)
        assertEquals(
            160.dp,
            portraitNavigationStylePreviewHeight(floatingPadding, dockedPadding, dividerHeight = 1.dp),
        )
        assertEquals(
            178.dp,
            portraitNavigationStylePreviewHeight(
                floatingBottomPadding = 21.dp,
                dockedBottomPadding = 14.dp,
                dividerHeight = 1.dp,
            ),
        )
        assertEquals(
            192.dp,
            portraitNavigationStylePreviewHeight(
                floatingBottomPadding = 28.dp,
                dockedBottomPadding = 28.dp,
                dividerHeight = 1.dp,
            ),
        )
    }

    @Test
    fun navigationStylePreviewsFitUpToThreeColumnsOnlyInLandscape() {
        assertEquals(1, navigationStylePreviewColumnCount(landscape = false, availableWidth = 1200.dp))
        assertEquals(1, navigationStylePreviewColumnCount(landscape = true, availableWidth = 607.dp))
        assertEquals(2, navigationStylePreviewColumnCount(landscape = true, availableWidth = 608.dp))
        assertEquals(2, navigationStylePreviewColumnCount(landscape = true, availableWidth = 905.dp))
        assertEquals(3, navigationStylePreviewColumnCount(landscape = true, availableWidth = 906.dp))
        assertEquals(3, navigationStylePreviewColumnCount(landscape = true, availableWidth = 1200.dp))
    }

    @Test
    fun bottomBarDragSwapsVisibleTabsOnCrossingAndRestoresThemOnReturn() {
        val tabs = BottomBarTab.entries.take(5)
        val heights = intArrayOf(56, 56, 80, 60, 56)
        fun visible(from: Int, distance: Float) = bottomBarPreviewOrder(
            tabs, from, bottomBarDragTarget(heights, from, distance),
        ).take(3).toSet()

        val original = tabs.take(3).toSet()
        assertEquals(original, visible(1, 109f))
        assertEquals(setOf(tabs[0], tabs[2], tabs[3]), visible(1, 111f))
        assertEquals(original, visible(1, 0f))
        assertEquals(original, visible(4, -99f))
        assertEquals(setOf(tabs[0], tabs[1], tabs[4]), visible(4, -101f))
        assertEquals(original, visible(4, -40f))
        assertEquals(BottomBarTab.entries.take(5), tabs)
    }

    @Test
    fun bottomBarOrderLoadsExistingDefaultsAndRestoresReorderedPageIdentities() {
        assertEquals(BottomBarTab.entries, parseBottomBarOrder(null))

        val reordered = parseBottomBarOrder("PLAYLISTS,ALBUMS,ARTISTS,HOME,SETTINGS,FOLDERS,LIBRARY,SONGS")
        assertEquals(listOf(BottomBarTab.PLAYLISTS, BottomBarTab.ALBUMS, BottomBarTab.ARTISTS, BottomBarTab.HOME),
            reordered.take(4))
        assertEquals(reordered, parseBottomBarOrder(reordered.joinToString(",") { it.name }))

        val hiddenHomeAndSettings = listOf(BottomBarTab.PLAYLISTS, BottomBarTab.ALBUMS, BottomBarTab.ARTISTS, BottomBarTab.FOLDERS)
        assertEquals(hiddenHomeAndSettings, parseBottomBarOrder("PLAYLISTS,ALBUMS,ARTISTS,FOLDERS").take(4))
        val settingsOnly = parseBottomBarOrder("SETTINGS,PLAYLISTS,ARTISTS,FOLDERS")
        assertEquals(listOf(BottomBarTab.PLAYLISTS, BottomBarTab.ARTISTS, BottomBarTab.FOLDERS), settingsOnly.defaultHomePageChoices())
        assertEquals(BottomBarTab.ARTISTS, resolveDefaultHomePage("ARTISTS", settingsOnly))
        assertEquals(BottomBarTab.PLAYLISTS, resolveDefaultHomePage("HOME", settingsOnly))
        assertEquals(BottomBarTab.PLAYLISTS, resolveDefaultHomePage("SETTINGS", settingsOnly))
        val repaired = parseBottomBarOrder("RETIRED,SONGS,SONGS")
        assertEquals(listOf(BottomBarTab.SONGS, BottomBarTab.HOME, BottomBarTab.LIBRARY, BottomBarTab.SETTINGS), repaired.take(4))
        assertEquals(BottomBarTab.entries.size, repaired.size)
    }

    @Test
    fun settingsEntryCanUseAnyVisibleLibraryCategoryTab() {
        val categoryTabs = listOf(BottomBarTab.ALBUMS, BottomBarTab.ARTISTS, BottomBarTab.FOLDERS)
        val libraryTabs = listOf(BottomBarTab.LIBRARY) + categoryTabs

        assertEquals(libraryTabs, settingsEntryCandidates(libraryTabs))
        for (tab in categoryTabs) {
            assertEquals(tab, resolveSettingsEntryPage(tab, libraryTabs))
        }
        assertEquals(BottomBarTab.ARTISTS, resolveSettingsEntryPage(BottomBarTab.ALBUMS, categoryTabs.drop(1)))
    }

    @Test
    fun landscapeSecondaryPagesFollowVisiblePageOrderAndRemoveDuplicates() {
        assertEquals(
            listOf(BottomBarTab.PLAYLISTS, BottomBarTab.ALBUMS, BottomBarTab.ARTISTS, BottomBarTab.FOLDERS),
            secondaryBottomBarTabs(listOf(BottomBarTab.HOME, BottomBarTab.LIBRARY, BottomBarTab.SETTINGS, BottomBarTab.SONGS)),
        )
        assertEquals(
            listOf(BottomBarTab.ALBUMS, BottomBarTab.ARTISTS, BottomBarTab.FOLDERS),
            secondaryBottomBarTabs(listOf(BottomBarTab.HOME, BottomBarTab.PLAYLISTS, BottomBarTab.LIBRARY, BottomBarTab.SETTINGS)),
        )
        assertEquals(
            listOf(BottomBarTab.PLAYLISTS, BottomBarTab.ARTISTS, BottomBarTab.FOLDERS),
            secondaryBottomBarTabs(listOf(BottomBarTab.HOME, BottomBarTab.SONGS, BottomBarTab.SETTINGS, BottomBarTab.LIBRARY, BottomBarTab.ALBUMS)),
        )
    }

    @Test
    fun filledMusicIconPreservesTheSymbolOuterContourAndFillsBothNotes() {
        val original = MiuixIcons.Symbol.Music.toImageVector().root[0] as VectorPath
        val filled = filledMusic1.root[0] as VectorPath
        assertEquals(3, original.pathData.count { it == PathNode.Close })
        assertEquals(1, filled.pathData.count { it == PathNode.Close })
        assertEquals(original.pathData.takeWhile { it != PathNode.Close } + PathNode.Close, filled.pathData)
    }

    @Test
    fun topBarTitleVisibilityTracksCollapseLimitChanges() {
        val state = top.yukonga.miuix.kmp.basic.TopAppBarState(-1000f, -100f, 0f)
        val visible = androidx.compose.runtime.derivedStateOf { state.collapsedFraction * 3f >= 1f }
        assertFalse(visible.value)
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            state.heightOffsetLimit = -100f
        }
        assertTrue(visible.value)
    }

    @Test
    fun navigationStyleMigratesLegacyChoicesAndRetainsExplicitOverrides() {
        assertEquals(BottomBarStyle.GLASS, com.melox.player.model.resolveStoredNavigationStyle(null, null, null))
        assertEquals(BottomBarStyle.LIQUID_GLASS, com.melox.player.model.resolveStoredNavigationStyle(null, "FLOATING", null))
        assertEquals(BottomBarStyle.NORMAL, com.melox.player.model.resolveStoredNavigationStyle(null, "LIQUID_GLASS", false))
        assertEquals(BottomBarStyle.NORMAL, com.melox.player.model.resolveStoredNavigationStyle(null, "NORMAL", null))
        assertEquals(BottomBarStyle.NORMAL, com.melox.player.model.resolveStoredNavigationStyle(null, null, false))
        for (style in listOf(BottomBarStyle.NORMAL, BottomBarStyle.LIQUID_GLASS, BottomBarStyle.GLASS)) {
            assertEquals(style, com.melox.player.model.resolveStoredNavigationStyle(style.name, "NORMAL", false))
        }
        assertEquals(BottomBarStyle.LIQUID_GLASS, com.melox.player.model.resolveStoredNavigationStyle("unknown", null, true))
        assertEquals(BottomBarStyle.GLASS, resolveBottomBarStyle(BottomBarStyle.GLASS, liquidGlassSupported = false))
        assertEquals(BottomBarStyle.NORMAL, com.melox.player.model.resolveStoredNavigationStyle("OS3_FLOATING", null, true))

    }

    @Test
    fun previewHistoryRecordsInertialImpactsAndKeepsBothEdgesAfterRestoration() {
        val handoff = com.melox.player.ui.component.HorizontalEdgeHandoff()
        assertFalse(handoff.shouldHandleDrag(12f, canHandoff = true))
        assertFalse(handoff.shouldBounceInertia(0f, canHandoff = true))
        assertEquals(0, handoff.reachedEdges)
        assertTrue(handoff.shouldBounceInertia(320f, canHandoff = true))
        assertEquals(0, handoff.reachedEdges)
        handoff.recordInertialImpact(320f)
        assertFalse(handoff.shouldHandleDrag(12f, canHandoff = true))
        assertFalse(handoff.shouldBounceInertia(320f, canHandoff = true))
        assertTrue(handoff.shouldBounceInertia(-320f, canHandoff = true))
        handoff.recordInertialImpact(-320f)

        val restored = com.melox.player.ui.component.HorizontalEdgeHandoff(handoff.reachedEdges)
        assertFalse(restored.shouldHandleDrag(12f, canHandoff = true))
        assertFalse(restored.shouldHandleDrag(-12f, canHandoff = true))
        repeat(3) {
            assertTrue(restored.shouldHandleDrag(12f, canHandoff = false))
            assertTrue(restored.shouldHandleDrag(-12f, canHandoff = false))
            assertTrue(restored.shouldBounceInertia(320f, canHandoff = false))
            assertTrue(restored.shouldBounceInertia(-320f, canHandoff = false))
        }
    }

    @Test
    fun inertialFlingFeedsBoundaryVelocityToReboundAndOnlySnapsAfterNaturalRest() = runBlocking {
        val handoff = com.melox.player.ui.component.HorizontalEdgeHandoff()
        var decayRemaining = 320f
        var boundaryRemainder = -3f
        var reboundVisible = true
        val reboundVelocities = mutableListOf<Float>()
        val snapVelocities = mutableListOf<Float>()
        val decay = object : androidx.compose.foundation.gestures.FlingBehavior {
            override suspend fun androidx.compose.foundation.gestures.ScrollScope.performFling(initialVelocity: Float): Float {
                assertEquals(10f + boundaryRemainder, scrollBy(10f), 0f)
                return decayRemaining
            }
        }
        val snap = object : androidx.compose.foundation.gestures.TargetedFlingBehavior {
            override suspend fun androidx.compose.foundation.gestures.ScrollScope.performFling(
                initialVelocity: Float,
                onRemainingDistanceUpdated: (Float) -> Unit,
            ): Float {
                snapVelocities += initialVelocity
                onRemainingDistanceUpdated(0f)
                return 0f
            }
        }
        val effect = object : androidx.compose.foundation.OverscrollEffect {
            override val isInProgress: Boolean
                get() = reboundVisible && reboundVelocities.lastOrNull()?.let { it != 0f } == true
            override val node = object : androidx.compose.ui.Modifier.Node() { }
            override fun applyToScroll(
                delta: Offset,
                source: androidx.compose.ui.input.nestedscroll.NestedScrollSource,
                performScroll: (Offset) -> Offset,
            ): Offset = performScroll(delta)

            override suspend fun applyToFling(
                velocity: androidx.compose.ui.unit.Velocity,
                performFling: suspend (androidx.compose.ui.unit.Velocity) -> androidx.compose.ui.unit.Velocity,
            ) {
                reboundVelocities += (velocity - performFling(velocity)).x
            }
        }
        val scrollState = androidx.compose.foundation.gestures.ScrollableState { pixels ->
            pixels + boundaryRemainder
        }
        val scope = object : androidx.compose.foundation.gestures.ScrollScope {
            override fun scrollBy(pixels: Float): Float = error("Fling must stay inside its owning scroll state")
        }
        val behavior = com.melox.player.ui.component.HorizontalEdgeFlingBehavior(
            scrollState, decay, snap, effect, handoff, physicalDirection = -1f, canHandoff = true,
        )
        assertEquals(0f, with(behavior) { scope.performFling(1000f) }, 0f)
        assertEquals(listOf(-320f), reboundVelocities)
        assertTrue(snapVelocities.isEmpty())
        assertEquals(320f, with(behavior) { scope.performFling(1000f) }, 0f)
        assertEquals(listOf(-320f, 0f), reboundVelocities)
        decayRemaining = 0.8f
        boundaryRemainder = 0f
        assertEquals(0f, with(behavior) { scope.performFling(1000f) }, 0f)
        assertEquals(listOf(0f), snapVelocities)

        val freshHistory = com.melox.player.ui.component.HorizontalEdgeHandoff()
        val naturalStop = com.melox.player.ui.component.HorizontalEdgeFlingBehavior(
            scrollState, decay, snap, effect, freshHistory, physicalDirection = -1f, canHandoff = true,
        )
        assertEquals(0f, with(naturalStop) { scope.performFling(1000f) }, 0f)
        assertEquals(0, freshHistory.reachedEdges)
        assertEquals(listOf(0f, 0f), snapVelocities)
        assertFalse(freshHistory.shouldHandleDrag(12f, canHandoff = true))
        assertFalse(freshHistory.shouldHandleDrag(-12f, canHandoff = true))

        handoff.parentDragActive = true
        val reboundsBeforeHandoff = reboundVelocities.size
        assertEquals(1000f, with(behavior) { scope.performFling(1000f) }, 0f)
        assertEquals(reboundsBeforeHandoff, reboundVelocities.size)
        handoff.parentDragActive = false

        reboundVisible = false
        boundaryRemainder = -3f
        val clock = androidx.compose.runtime.BroadcastFrameClock()
        val invisibleImpact = async(clock) {
            with(naturalStop) { scope.performFling(1000f) }
        }
        repeat(5) { frame ->
            kotlinx.coroutines.yield()
            clock.sendFrame(frame * 16_000_000L)
            kotlinx.coroutines.yield()
        }
        kotlinx.coroutines.withTimeout(5000) { invisibleImpact.await() }
        assertEquals(0, freshHistory.reachedEdges)

    }

    @Test
    fun topBarUsesVisibleListScrollabilityAfterPagerSwitch() {
        val page = com.melox.player.ui.component.TopBarScrollContent()
        page.bounds = androidx.compose.ui.geometry.Rect(0f, 0f, 600f, 800f)
        val scrolled = com.melox.player.ui.component.ScrollContentPosition(
            androidx.compose.runtime.mutableStateOf({ 180f }),
            androidx.compose.runtime.mutableStateOf({ true }),
        )
        val atTop = com.melox.player.ui.component.ScrollContentPosition(
            androidx.compose.runtime.mutableStateOf({ 0f }),
            androidx.compose.runtime.mutableStateOf({ false }),
        )
        scrolled.bounds = page.bounds
        atTop.bounds = androidx.compose.ui.geometry.Rect(600f, 0f, 1200f, 800f)
        page.lists[scrolled] = scrolled
        page.lists[atTop] = atTop
        assertEquals(180f, page.distance)
        assertEquals(true, page.canScrollBackward)
        scrolled.bounds = androidx.compose.ui.geometry.Rect(-600f, 0f, 0f, 800f)
        atTop.bounds = page.bounds
        assertEquals(0f, page.distance)
        assertEquals(false, page.canScrollBackward)
    }

    @Test
    fun topBarReturnsOnlyTheVisibleListToTheTop() = kotlinx.coroutines.runBlocking {
        val page = com.melox.player.ui.component.TopBarScrollContent()
        page.bounds = androidx.compose.ui.geometry.Rect(0f, 0f, 600f, 800f)
        val scrolledPages = mutableListOf<String>()
        fun list(name: String, bounds: androidx.compose.ui.geometry.Rect) =
            com.melox.player.ui.component.ScrollContentPosition(
                androidx.compose.runtime.mutableStateOf({ 180f }),
                androidx.compose.runtime.mutableStateOf({ true }),
                scrollToTop = { scrolledPages.add(name) },
            ).also { it.bounds = bounds }
        val first = list("first", page.bounds)
        val second = list("second", androidx.compose.ui.geometry.Rect(600f, 0f, 1200f, 800f))
        page.lists[first] = first
        page.lists[second] = second

        assertEquals(true, page.scrollToTop())
        first.bounds = androidx.compose.ui.geometry.Rect(-600f, 0f, 0f, 800f)
        assertEquals(false, page.scrollToTop())
        second.bounds = page.bounds
        assertEquals(true, page.scrollToTop())
        assertEquals(listOf("first", "second"), scrolledPages)
    }

    @Test
    fun clearingSearchRestoresTheOriginalViewportAfterQueryRefinement() {
        val position = com.melox.player.ui.component.library.SearchScrollPosition()
        assertEquals(null, position.update("", 42, 17))
        assertEquals(null, position.update("a", 42, 17))
        assertEquals(null, position.update("ab", 3, 9))
        assertEquals(42 to 17, position.update("", 0, 0))
        assertEquals(null, position.update("", 42, 17))
        assertEquals(null, position.update("new", 8, 24))
        assertEquals(8 to 24, position.update("  ", 0, 0))
    }

    @Test
    fun rootPagerYieldsAllActiveRecommendationGestures() {
        assertFalse(rootPagerUserScrollEnabled(selectedTab = BottomBarTab.HOME, homeRecommendationGestureActive = true))
        assertTrue(rootPagerUserScrollEnabled(selectedTab = BottomBarTab.HOME, homeRecommendationGestureActive = false))
        assertTrue(rootPagerUserScrollEnabled(selectedTab = BottomBarTab.SONGS, homeRecommendationGestureActive = true))
        assertTrue(rootPagerUserScrollEnabled(selectedTab = BottomBarTab.SONGS, homeRecommendationGestureActive = false))
    }

    @Test
    fun bottomBarHapticsDefaultOff() {
        assertFalse(AppSettings().hapticFeedbackEnabled)
    }

    @Test
    fun tabSwitchHapticOnlyFiresWhenEnabledAndTheTabChanges() {
        assertTrue(
            shouldTriggerTabSwitchHaptic(
                enabled = true,
                selectedPage = 0,
                targetPage = 1,
            ),
        )
        assertFalse(
            shouldTriggerTabSwitchHaptic(
                enabled = true,
                selectedPage = 1,
                targetPage = 1,
            ),
        )
        assertFalse(
            shouldTriggerTabSwitchHaptic(
                enabled = false,
                selectedPage = 0,
                targetPage = 1,
            ),
        )
    }

    @Test
    fun startupAppearanceDefaultsCanRenderNavigationImmediately() {
        val settings = AppSettings()

        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
        assertEquals(BottomBarStyle.GLASS, settings.bottomBarStyle)
        assertFalse(settings.dynamicColorEnabled)
        assertTrue(settings.showSongListArtwork)
        assertTrue(settings.allowRectangularSongListArtwork)
        assertTrue(settings.showSongListDuration)
        assertFalse(settings.circularArtwork)
        assertFalse(settings.showSongListFileName)
        assertEquals(DynamicColorSource.PLAYBACK_ARTWORK, settings.dynamicColorSource)
        assertEquals(
            PlaybackBackgroundStyle.DYNAMIC_FLOW,
            settings.playbackBackgroundStyle,
        )
        assertEquals(400, settings.lyricFontWeight)
        assertFalse(settings.centerLyrics)
        assertFalse(settings.leftAlignPlayerTitle)
        assertTrue(settings.showLyricsTranslation)
        assertTrue(settings.showLyricsRomanization)
        assertEquals(com.melox.player.model.LyricsTranslationLanguage.AUTO, settings.lyricsTranslationLanguage)
        assertTrue(settings.showMiniPlayerLyrics)
        assertFalse(settings.showArtworkLyrics)
        assertEquals(LyricsOrder(), settings.lyricsOrder)
        assertEquals(true, settings.blurEnabled)
        assertEquals(true, settings.predictiveBackEnabled)
        assertEquals(NavigationTransitionStyle.MIUIX, settings.navigationTransitionStyle)
        assertTrue(settings.songListPullToRefresh)
        assertFalse(settings.refreshLibraryOnStart)
        assertFalse(settings.skipShortAudio)
    }

    @Test
    fun predictiveBackHandlerRequiresBothSettingAndBackEntry() {
        assertEquals(true, predictiveBackHandlerEnabled(true, true))
        assertFalse(predictiveBackHandlerEnabled(true, false))
        assertFalse(predictiveBackHandlerEnabled(false, true))
        assertEquals(true, ordinaryBackHandlerEnabled(false, true))
        assertFalse(ordinaryBackHandlerEnabled(true, true))
        assertFalse(ordinaryBackHandlerEnabled(false, false))
    }

    @Test
    fun mountedPlayerDisablesBothNavigationBackPaths() {
        for (predictiveEnabled in listOf(false, true)) {
            for (hasPreviousEntries in listOf(false, true)) {
                assertFalse(
                    predictiveBackHandlerEnabled(predictiveEnabled, hasPreviousEntries, false),
                )
                assertFalse(
                    ordinaryBackHandlerEnabled(predictiveEnabled, hasPreviousEntries, false),
                )
                assertEquals(
                    hasPreviousEntries,
                    predictiveBackHandlerEnabled(predictiveEnabled, hasPreviousEntries, true) ||
                        ordinaryBackHandlerEnabled(predictiveEnabled, hasPreviousEntries, true),
                )
            }
        }
    }

    @Test
    fun themeSettingsMapToExpectedMiuixModes() {
        val expected = mapOf(
            AppSettings(ThemeMode.SYSTEM, false) to ColorSchemeMode.System,
            AppSettings(ThemeMode.LIGHT, false) to ColorSchemeMode.Light,
            AppSettings(ThemeMode.DARK, false) to ColorSchemeMode.Dark,
            AppSettings(ThemeMode.SYSTEM, true) to ColorSchemeMode.MonetSystem,
            AppSettings(ThemeMode.LIGHT, true) to ColorSchemeMode.MonetLight,
            AppSettings(ThemeMode.DARK, true) to ColorSchemeMode.MonetDark,
        )

        expected.forEach { (settings, mode) ->
            assertEquals(mode, settings.toColorSchemeMode())
        }
    }

    @Test
    fun unsupportedDynamicColorFallsBackToStaticTheme() {
        assertEquals(
            ColorSchemeMode.System,
            AppSettings(dynamicColorEnabled = true)
                .toColorSchemeMode(dynamicColorSupported = false),
        )
        assertEquals(
            ColorSchemeMode.Dark,
            AppSettings(
                themeMode = ThemeMode.DARK,
                dynamicColorEnabled = true,
            ).toColorSchemeMode(dynamicColorSupported = false),
        )
    }

    @Test
    fun dynamicColorSourceSelectsPlatformOrArtworkSeed() {
        val artworkColor = Color(0xFFB3261E)

        assertEquals(
            null,
            resolveDynamicColorSeed(
                dynamicColorEnabled = true,
                source = DynamicColorSource.DESKTOP,
                playbackArtworkColor = artworkColor,
            ),
        )
        assertEquals(
            artworkColor,
            resolveDynamicColorSeed(
                dynamicColorEnabled = true,
                source = DynamicColorSource.PLAYBACK_ARTWORK,
                playbackArtworkColor = artworkColor,
            ),
        )
        assertEquals(
            null,
            resolveDynamicColorSeed(
                dynamicColorEnabled = true,
                source = DynamicColorSource.PLAYBACK_ARTWORK,
                playbackArtworkColor = null,
            ),
        )
        assertEquals(
            null,
            resolveDynamicColorSeed(
                dynamicColorEnabled = false,
                source = DynamicColorSource.PLAYBACK_ARTWORK,
                playbackArtworkColor = artworkColor,
            ),
        )
    }

    @Test
    fun desktopCmfStartsAtAndroid17AndSuppliesTheMissingArtworkSeed() {
        assertFalse(desktopCmfSupported(36))
        assertTrue(desktopCmfSupported(37))
        val wallpaper = Color.Green
        val cover = Color.Blue
        assertEquals(wallpaper, resolveDynamicColorSeed(true, DynamicColorSource.DESKTOP, cover, wallpaper))
        assertEquals(wallpaper, resolveDynamicColorSeed(true, DynamicColorSource.PLAYBACK_ARTWORK, null, wallpaper))
        assertEquals(cover, resolveDynamicColorSeed(true, DynamicColorSource.PLAYBACK_ARTWORK, cover, wallpaper))
        assertEquals(null, resolveDynamicColorSeed(false, DynamicColorSource.DESKTOP, cover, wallpaper))
    }

    @Test
    fun audioPermissionChangesAtAndroid13() {
        assertEquals(
            Manifest.permission.READ_EXTERNAL_STORAGE,
            requiredAudioPermission(sdkInt = 32),
        )
        assertEquals(
            Manifest.permission.READ_MEDIA_AUDIO,
            requiredAudioPermission(sdkInt = 33),
        )
    }

    @Test
    fun unsupportedLiquidGlassFallsBackToFloating() {
        assertEquals(
            BottomBarStyle.NORMAL,
            resolveBottomBarStyle(BottomBarStyle.LIQUID_GLASS, liquidGlassSupported = false),
        )
        assertEquals(
            BottomBarStyle.LIQUID_GLASS,
            resolveBottomBarStyle(BottomBarStyle.LIQUID_GLASS, liquidGlassSupported = true),
        )
        assertEquals(
            BottomBarStyle.NORMAL,
            resolveBottomBarStyle(BottomBarStyle.NORMAL, liquidGlassSupported = false),
        )
    }

    @Test
    fun floatingStyleOverridesTheWideScreenNavigationRail() {
        assertFalse(
            shouldUseNavigationRail(
                windowWidth = 800.dp,
                windowHeight = 1200.dp,
                effectiveStyle = BottomBarStyle.FLOATING,
            ),
        )
        assertFalse(
            usesNormalMiniPlayerChrome(
                renderedBottomBarStyle = BottomBarStyle.FLOATING,
                liquidGlassSupported = true,
            ),
        )
        assertFalse(
            shouldUseNavigationRail(
                windowWidth = 840.dp,
                windowHeight = 1200.dp,
                effectiveStyle = BottomBarStyle.FLOATING,
            ),
        )
        assertFalse(
            usesNormalMiniPlayerChrome(
                renderedBottomBarStyle = BottomBarStyle.FLOATING,
                liquidGlassSupported = true,
            ),
        )
        assertFalse(
            usesNormalMiniPlayerChrome(
                renderedBottomBarStyle = BottomBarStyle.FLOATING,
                liquidGlassSupported = true,
            ),
        )
        assertTrue(
            shouldShowNavigation(
                currentRouteIsRoot = true,
                landscape = false,
                requestedBottomBarStyle = BottomBarStyle.FLOATING,
            ),
        )
        assertTrue(
            shouldShowNavigation(
                currentRouteIsRoot = true,
                landscape = true,
                requestedBottomBarStyle = BottomBarStyle.FLOATING,
            ),
        )
        assertFalse(
            shouldShowNavigation(
                currentRouteIsRoot = true,
                landscape = true,
                requestedBottomBarStyle = BottomBarStyle.FLOATING,
                renderedBottomBarStyle = BottomBarStyle.NORMAL,
            ),
        )
    }

    @Test
    fun navigationStyleOptionsHaveIndependentDefaultsAndOverrides() {
        val defaults = AppSettings()
        assertEquals(NavigationStyleOptions(false, false), defaults.navigationOptionsFor(BottomBarStyle.GLASS))
        assertEquals(NavigationStyleOptions(false, true), defaults.navigationOptionsFor(BottomBarStyle.NORMAL))
        assertEquals(NavigationStyleOptions(true, true), defaults.navigationOptionsFor(BottomBarStyle.LIQUID_GLASS))

        val updated = defaults.copy(
            navigationStyleOptions = mapOf(BottomBarStyle.NORMAL to NavigationStyleOptions(true, false)),
        )
        assertEquals(defaults.navigationOptionsFor(BottomBarStyle.GLASS), updated.navigationOptionsFor(BottomBarStyle.GLASS))
        assertEquals(defaults.navigationOptionsFor(BottomBarStyle.LIQUID_GLASS), updated.navigationOptionsFor(BottomBarStyle.LIQUID_GLASS))
        assertEquals(NavigationStyleOptions(true, false), updated.navigationOptionsFor(BottomBarStyle.NORMAL))
    }

    @Test
    fun secondaryBottomBarVisibilityCanBeChangedForEveryStyle() {
        for (style in BottomBarStyle.entries) {
            for (landscape in listOf(false, true)) {
                assertTrue(shouldShowNavigation(
                    currentRouteIsRoot = true, landscape = landscape,
                    requestedBottomBarStyle = style, hideBottomBarOnSecondary = true,
                ))
                assertFalse(shouldShowNavigation(
                    currentRouteIsRoot = false, landscape = landscape,
                    requestedBottomBarStyle = style, hideBottomBarOnSecondary = true,
                ))
                assertTrue(shouldShowNavigation(
                    currentRouteIsRoot = false, landscape = landscape,
                    requestedBottomBarStyle = style, hideBottomBarOnSecondary = false,
                ))
            }
        }
    }

    @Test
    fun adaptiveLayoutMatchesTheOfficialMiuixBreakpoints() {
        assertFalse(isMiuixWideLayout(windowWidth = 599.dp, windowHeight = 400.dp))
        assertTrue(isMiuixWideLayout(windowWidth = 600.dp, windowHeight = 500.dp))
        assertFalse(isMiuixWideLayout(windowWidth = 600.dp, windowHeight = 720.dp))
        assertTrue(isMiuixWideLayout(windowWidth = 840.dp, windowHeight = 1200.dp))
    }

    @Test
    fun phoneLandscapeRequiresLandscapeOrientationAndShortEdgeUnderSixHundredDp() {
        assertTrue(isPhoneLandscape(windowWidth = 844.dp, windowHeight = 390.dp))
        assertTrue(isPhoneLandscape(windowWidth = 640.dp, windowHeight = 360.dp))
        assertTrue(isPhoneLandscape(windowWidth = 599.dp, windowHeight = 400.dp))
        assertTrue(isPhoneLandscape(windowWidth = 600.dp, windowHeight = 500.dp))
        assertFalse(isPhoneLandscape(windowWidth = 390.dp, windowHeight = 844.dp))
        assertFalse(isPhoneLandscape(windowWidth = 700.dp, windowHeight = 600.dp))
        assertFalse(isPhoneLandscape(windowWidth = 1200.dp, windowHeight = 800.dp))
        assertFalse(isPhoneLandscape(windowWidth = 800.dp, windowHeight = 0.dp))
        assertFalse(isPhoneLandscape(windowWidth = 0.dp, windowHeight = 0.dp))
    }

    @Test
    fun miuixLandscapeSecondaryTransitionHasNoCornerClip() {
        assertEquals(
            0.dp,
            navigationTransitionCornerRadius(
                windowWidth = 1200.dp,
                windowHeight = 800.dp,
                transitionStyle = NavigationTransitionStyle.MIUIX,
                systemCornerRadius = 24.dp,
            ),
        )
        assertEquals(
            24.dp,
            navigationTransitionCornerRadius(
                windowWidth = 800.dp,
                windowHeight = 1200.dp,
                transitionStyle = NavigationTransitionStyle.MIUIX,
                systemCornerRadius = 24.dp,
            ),
        )
    }

    @Test
    fun aospCornerFallbackRemainsUnchanged() {
        assertEquals(
            32.dp,
            navigationTransitionCornerRadius(
                windowWidth = 1200.dp,
                windowHeight = 800.dp,
                transitionStyle = NavigationTransitionStyle.AOSP,
                systemCornerRadius = 0.dp,
            ),
        )
    }

    @Test
    fun floatingStyleUsesTheFloatingPathOnAllScreenOrientations() {
        assertFalse(
            shouldUseNavigationRail(
                windowWidth = 1200.dp,
                windowHeight = 800.dp,
                effectiveStyle = BottomBarStyle.FLOATING,
            ),
        )
        assertTrue(
            shouldUseNavigationRail(
                windowWidth = 1200.dp,
                windowHeight = 800.dp,
                effectiveStyle = BottomBarStyle.NORMAL,
            ),
        )
        assertFalse(
            usesNormalMiniPlayerChrome(
                renderedBottomBarStyle = BottomBarStyle.FLOATING,
                liquidGlassSupported = true,
            ),
        )
    }

    @Test
    fun landscapeFloatingBarUsesTheFullHorizontalContentWidth() {
        assertEquals(
            1152.dp,
            floatingBottomBarAvailableWidth(
                windowWidth = 1200.dp,
                windowHeight = 800.dp,
                contentMaxWidth = 1152.dp,
                portraitReferenceWidth = 800.dp,
            ),
        )
        assertEquals(
            768.dp,
            floatingBottomBarAvailableWidth(
                windowWidth = 800.dp,
                windowHeight = 1200.dp,
                contentMaxWidth = 788.dp,
                portraitReferenceWidth = 800.dp,
            ),
        )
        assertEquals(
            551.dp,
            floatingBottomBarAvailableWidth(
                windowWidth = 599.dp,
                windowHeight = 400.dp,
                contentMaxWidth = 551.dp,
                portraitReferenceWidth = 400.dp,
            ),
        )
    }

    @Test
    fun searchFocusClearsWhenTheVisibleKeyboardIsDismissed() {
        assertTrue(
            shouldClearSearchFocusAfterImeDismissed(
                searchFocused = true,
                imeVisible = false,
                imeWasVisible = true,
            ),
        )
        assertFalse(
            shouldClearSearchFocusAfterImeDismissed(
                searchFocused = true,
                imeVisible = true,
                imeWasVisible = false,
            ),
        )
        assertFalse(
            shouldClearSearchFocusAfterImeDismissed(
                searchFocused = false,
                imeVisible = false,
                imeWasVisible = true,
            ),
        )
    }

    @Test
    fun glassThemeRetainsAllThreeIndependentNavigationStyles() {
        assertEquals(BottomBarStyle.GLASS, AppSettings().bottomBarStyle)
        for (style in listOf(BottomBarStyle.NORMAL, BottomBarStyle.LIQUID_GLASS, BottomBarStyle.GLASS)) {
            assertEquals(style, AppSettings(selectedBottomBarStyle = style).bottomBarStyle)
        }
        assertEquals(
            BottomBarStyle.GLASS,
            com.melox.player.model.resolveStoredNavigationStyle("OS4", null, null),
        )
        assertEquals(
            BottomBarStyle.NORMAL,
            com.melox.player.model.resolveStoredNavigationStyle("OS3_FLOATING", null, null),
        )
        assertEquals(
            BottomBarStyle.NORMAL,
            resolveBottomBarStyle(BottomBarStyle.LIQUID_GLASS, liquidGlassSupported = false),
        )
    }
}
