package com.melox.player.ui.screen.home

import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.icon.MiuixIcons
import com.melox.player.R
import com.melox.player.model.LocalPlaylist
import com.melox.player.model.MusicTrack
import com.melox.player.model.ScanStatus
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.setValue
import android.graphics.Bitmap
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import com.melox.player.ui.component.Icon
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import com.melox.player.ui.component.LazyColumn
import com.melox.player.ui.component.PageCard
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerDefaults
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import com.melox.player.ui.component.PreferenceArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.expandHorizontalScrollViewport
import com.melox.player.ui.component.home.HOME_RECOMMENDATION_ARTWORK_SIZE_PX
import com.melox.player.ui.component.home.loadHomeRecommendationReflection
import com.melox.player.ui.component.home.rememberHomeRecommendationReflection
import com.melox.player.ui.component.library.PlaybackArtworkFrame
import com.melox.player.ui.component.library.PlaylistGridHorizontalPadding
import com.melox.player.ui.component.library.createArtworkCacheKey
import com.melox.player.ui.component.library.currentPlaceholderArtworkPalette
import com.melox.player.ui.component.library.extractArtworkColor
import com.melox.player.ui.component.library.getArtworkLoadResultFromMemoryCache
import com.melox.player.ui.component.library.gridViewportWidth
import com.melox.player.ui.component.library.loadArtworkBitmap
import com.melox.player.ui.component.library.loadPlaceholderArtworkBitmap
import com.melox.player.ui.component.library.playlistGridColumnCount
import com.melox.player.ui.component.library.rememberArtworkBitmapPixels
import com.melox.player.ui.component.library.rememberArtworkColor
import com.melox.player.ui.component.library.rememberPlaceholderArtworkBitmap
import com.melox.player.ui.component.overScrollVertical
import com.melox.player.ui.component.playlist.PlaylistGridItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Card
import com.melox.player.ui.component.rememberHorizontalEdgeScroll
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.InfiniteProgressIndicator
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.blur.drawBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlurEffect
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import com.melox.player.ui.screen.library.MusicLibraryPlaceholder
import com.melox.player.ui.screen.library.toMusicLibraryPlaceholder
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.random.Random

data class HomeRecommendations(
    val tracks: List<MusicTrack>,
    val artworkTrackIds: Set<Long>,
)

@Composable
fun HomeScreen(
    tracks: List<MusicTrack>,
    recommendations: HomeRecommendations?,
    playlists: List<LocalPlaylist>,
    playlistsLoaded: Boolean,
    scanStatus: ScanStatus,
    blurEnabled: Boolean,
    onOpenPlaylists: () -> Unit,
    onOpenScanSettings: () -> Unit,
    onCreatePlaylist: () -> Unit,
    onPlaylistClick: (LocalPlaylist) -> Unit,
    onRecommendationClick: (MusicTrack, List<MusicTrack>) -> Unit,
    onRecommendationGestureActiveChanged: (Boolean) -> Unit,
    scrollBehavior: ScrollBehavior,
    listState: LazyListState,
    landscape: Boolean,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(),
) {
    val artworkSize = if (landscape) 240.dp else HomeRecommendationArtworkSize
    val layoutDirection = LocalLayoutDirection.current
    val recommendationTracks = recommendations?.tracks.orEmpty()
    val currentOnRecommendationGestureActiveChanged by rememberUpdatedState(
        onRecommendationGestureActiveChanged,
    )
    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val viewportWidth = maxWidth
        val playlistGridColumns by remember(landscape, viewportWidth, contentPadding, layoutDirection) {
            derivedStateOf {
                playlistGridColumnCount(landscape, contentPadding.gridViewportWidth(viewportWidth, layoutDirection))
            }
        }
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = contentPadding.adjustPadding(
                top = { it + 12.dp },
                bottom = { it + 12.dp },
            ),
            overscrollEffect = null,
        ) {
        if (tracks.isEmpty()) {
            item(key = "home_recommendation_title") {
                HomeSectionTitle(R.string.home_recommendation_title)
            }
            item(key = "home_recommendation_empty") {
                HomeEmptyRecommendationState(
                    scanStatus = scanStatus,
                    hasScannedMusic = false,
                    onOpenScanSettings = onOpenScanSettings,
                )
            }
        } else {
            when {
                recommendations == null -> {
                    item(key = "home_recommendation_title") {
                        HomeSectionTitle(R.string.home_recommendation_title)
                    }
                    item(key = "home_recommendation_loading") {
                        HomeRecommendationLoadingState(artworkSize = artworkSize)
                    }
                }

                recommendationTracks.isNotEmpty() -> {
                    item(key = "home_recommendation_title") {
                        HomeSectionTitle(R.string.home_recommendation_title)
                    }
                    item(key = "home_recommendations") {
                        val pagerState = rememberPagerState(
                            pageCount = { recommendationTracks.size },
                        )
                        DisposableEffect(pagerState) {
                            onDispose {
                                currentOnRecommendationGestureActiveChanged(false)
                            }
                        }
                        val edgeScroll = rememberHorizontalEdgeScroll(
                            scrollState = pagerState,
                            snap = PagerDefaults.flingBehavior(
                                state = pagerState,
                            ),
                            canHandoff = false,
                        )
                        HorizontalPager(
                            state = pagerState,
                            pageSize = PageSize.Fixed(artworkSize),
                            contentPadding = contentPadding.adjustPadding(
                                start = { it + HomeRecommendationHorizontalContentPadding },
                                top = { 0.dp },
                                end = { it + HomeRecommendationHorizontalContentPadding },
                                bottom = { 0.dp },
                            ),
                            flingBehavior = edgeScroll.flingBehavior,
                            pageSpacing = HomeRecommendationPageSpacing,
                            beyondViewportPageCount = HomeRecommendationPrefetchCount,
                            modifier = Modifier
                                .expandHorizontalScrollViewport(contentPadding)
                                .fillMaxWidth()
                                .padding(bottom = HomeRecommendationSectionBottomSpacing)
                                .height(artworkSize + HomeRecommendationInfoHeight)
                                .then(edgeScroll.modifier)
                                .pointerInput(Unit) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(
                                            requireUnconsumed = false,
                                            pass = PointerEventPass.Initial,
                                        )
                                        currentOnRecommendationGestureActiveChanged(true)
                                        try {
                                            while (true) {
                                                val event = awaitPointerEvent(
                                                    pass = PointerEventPass.Initial,
                                                )
                                                val change = event.changes.firstOrNull {
                                                    it.id == down.id
                                                } ?: break
                                                if (!change.pressed) break
                                            }
                                        } finally {
                                            currentOnRecommendationGestureActiveChanged(false)
                                        }
                                    }
                                },
                            overscrollEffect = null,
                            key = { page -> "$page-${recommendationTracks[page].id}" },
                        ) { page ->
                            val track = recommendationTracks[page]
                            HomeRecommendationCard(
                                track = track,
                                hasArtwork = track.id in recommendations.artworkTrackIds,
                                artworkSize = artworkSize,
                                blurEnabled = blurEnabled,
                                onClick = {
                                    onRecommendationClick(track, recommendationTracks)
                                },
                            )
                        }
                    }
                }

                else -> {
                    item(key = "home_recommendation_title") {
                        HomeSectionTitle(R.string.home_recommendation_title)
                    }
                    item(key = "home_recommendation_empty") {
                        HomeEmptyRecommendationState(
                            scanStatus = scanStatus,
                            hasScannedMusic = true,
                            onOpenScanSettings = onOpenScanSettings,
                        )
                    }
                }
            }

        }

        item(key = "home_playlists_title") {
            HomeSectionTitle(
                stringRes = R.string.home_playlists_title,
                onClick = onOpenPlaylists,
                topPadding = HomeSectionSpacing - HomeRecommendationSectionBottomSpacing,
                endPadding = 28.dp,
            )
        }
        when {
            !playlistsLoaded -> item(key = "home_playlists_loading") {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(96.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onSurface)
                }
            }

            playlists.isEmpty() -> item(key = "home_playlists_empty") {
                HomeEmptyPlaylistCard(onCreatePlaylist = onCreatePlaylist)
            }

            else -> {
                items(
                    items = playlists.take(playlistGridColumns * 3).chunked(playlistGridColumns),
                    key = { row -> row.first().id },
                ) { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = PlaylistGridHorizontalPadding).padding(bottom = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        row.forEach { playlist ->
                            PlaylistGridItem(
                                playlist = playlist,
                                onClick = { onPlaylistClick(playlist) },
                                modifier = Modifier.weight(1f),
                                showEmptyArtworkIcon = false,
                            )
                        }
                        repeat(playlistGridColumns - row.size) {
                            Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }
}
}

@Composable
private fun HomeEmptyPlaylistCard(
    onCreatePlaylist: () -> Unit,
    modifier: Modifier = Modifier,
) {
    PageCard(
        modifier = modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
        cornerRadius = 20.dp,
    ) {
        HomeEmptyCardContent(
            imageVector = MiuixIcons.Symbol.Item.toImageVector(),
            title = stringResource(R.string.home_playlist_empty_title),
            description = stringResource(R.string.home_playlist_empty_description),
        )
        HomeEmptyActionRow(
            label = stringResource(R.string.playlist_create_title),
            onClick = onCreatePlaylist,
        )
    }
}

@Composable
private fun HomeRecommendationLoadingState(
    modifier: Modifier = Modifier,
    artworkSize: Dp = HomeRecommendationArtworkSize,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = HomeRecommendationSectionBottomSpacing)
            .height(artworkSize + HomeRecommendationInfoHeight),
        contentAlignment = Alignment.Center,
    ) {
        InfiniteProgressIndicator(color = MiuixTheme.colorScheme.onSurface)
    }
}

@Composable
private fun HomeEmptyRecommendationState(
    scanStatus: ScanStatus,
    hasScannedMusic: Boolean,
    onOpenScanSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (scanStatus.toMusicLibraryPlaceholder()) {
        MusicLibraryPlaceholder.Loading -> HomeRecommendationLoadingState(modifier)

        MusicLibraryPlaceholder.Error,
        MusicLibraryPlaceholder.Empty,
        -> PageCard(
            modifier = modifier
                .fillMaxWidth()
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    bottom = HomeRecommendationSectionBottomSpacing,
                ),
            cornerRadius = 20.dp,
        ) {
            HomeEmptyCardContent(
                imageVector = MiuixIcons.Symbol.Wallpaper.toImageVector(),
                title = if (scanStatus is ScanStatus.Error) {
                    stringResource(R.string.music_scan_failed)
                } else if (hasScannedMusic) {
                    stringResource(R.string.home_recommendation_unavailable_title)
                } else {
                    stringResource(R.string.home_recommendation_empty_title)
                },
                description = stringResource(
                    if (hasScannedMusic) R.string.home_recommendation_unavailable_description
                    else R.string.home_recommendation_empty_description,
                ),
            )
            HomeEmptyActionRow(
                label = stringResource(R.string.scan_music_page_title),
                onClick = onOpenScanSettings,
            )
        }
    }
}

@Composable
internal fun HomeEmptyActionRow(
    label: String,
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        HorizontalDivider(modifier = Modifier.padding(horizontal = 20.dp))
        BasicComponent(
            insideMargin = PaddingValues(horizontal = 20.dp),
            onClick = onClick,
        ) {
            Text(
                text = label,
                style = MiuixTheme.textStyles.button,
                color = MiuixTheme.colorScheme.primary,
            )
        }
    }
}

@Composable
internal fun HomeEmptyCardContent(
    imageVector: ImageVector,
    title: String,
    description: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .height(HomeEmptyCardContentHeight)
            .padding(horizontal = 20.dp),
    ) {
        Spacer(modifier = Modifier.weight(2f))
        Icon(
            imageVector = imageVector,
            contentDescription = null,
            modifier = Modifier.size(32.dp),
            tint = MiuixTheme.colorScheme.disabledOnSecondaryVariant,
        )
        Spacer(modifier = Modifier.weight(1f))
        Column {
            Text(
                text = title,
                style = MiuixTheme.textStyles.title4,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = description,
                modifier = Modifier.padding(top = 4.dp),
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            )
        }
        Spacer(modifier = Modifier.weight(4f))
    }
}

internal fun homeInitialRecommendationCount(viewportWidth: Dp, landscape: Boolean = false): Int {
    val artworkSize = if (landscape) 240.dp else HomeRecommendationArtworkSize
    val pageViewportWidth = (viewportWidth - HomeRecommendationHorizontalContentPadding * 2)
        .coerceAtLeast(0.dp)
    val pageExtent = artworkSize + HomeRecommendationPageSpacing
    return ceil(
        ((pageViewportWidth + HomeRecommendationPageSpacing) / pageExtent).toDouble(),
    ).toInt()
        .coerceAtLeast(HomePriorityRecommendationCount)
        .plus(HomeRecommendationPrefetchCount)
}

@Composable
internal fun rememberHomeRecommendations(
    tracks: List<MusicTrack>,
    active: Boolean,
    initialRecommendationCount: Int,
    blurEnabled: Boolean,
): HomeRecommendations? {
    val context = LocalContext.current.applicationContext
    val placeholderPalette = currentPlaceholderArtworkPalette()
    val placeholderSizePx = with(LocalDensity.current) { HomeRecommendationArtworkSize.roundToPx() }
    val needsCachedReflection = blurEnabled && !isRuntimeShaderSupported()
    return rememberHomeRecommendationSelection(
        tracks = tracks,
        active = active,
        initialRecommendationCount = initialRecommendationCount,
        preparationKey = Triple(needsCachedReflection, placeholderPalette, placeholderSizePx),
        probeArtwork = { track ->
            val bitmap = loadArtworkBitmap(
                context = context,
                contentUri = track.contentUri,
                dateModifiedEpochSeconds = track.dateModifiedEpochSeconds,
                fileSizeBytes = track.fileSizeBytes,
                targetSizePx = HOME_RECOMMENDATION_ARTWORK_SIZE_PX,
                prefetch = !active,
            )
            if (bitmap != null) true else getArtworkLoadResultFromMemoryCache(
                createArtworkCacheKey(
                    contentUri = track.contentUri,
                    dateModifiedEpochSeconds = track.dateModifiedEpochSeconds,
                    fileSizeBytes = track.fileSizeBytes,
                    targetSizePx = HOME_RECOMMENDATION_ARTWORK_SIZE_PX,
                ),
            )?.let { it.value != null }
        },
        prepareTrack = { track, hasArtwork ->
            val bitmap = if (hasArtwork) {
                loadArtworkBitmap(
                    context = context,
                    contentUri = track.contentUri,
                    dateModifiedEpochSeconds = track.dateModifiedEpochSeconds,
                    fileSizeBytes = track.fileSizeBytes,
                    targetSizePx = HOME_RECOMMENDATION_ARTWORK_SIZE_PX,
                    prefetch = !active,
                )
            } else {
                loadPlaceholderArtworkBitmap(
                    context = context,
                    palette = placeholderPalette,
                    targetSizePx = placeholderSizePx,
                )
            }
            if (needsCachedReflection && bitmap != null) {
                loadHomeRecommendationReflection(
                    context = context,
                    contentUri = if (hasArtwork) {
                        track.contentUri
                    } else {
                        placeholderPalette.cacheKey
                    },
                    dateModifiedEpochSeconds = if (hasArtwork) track.dateModifiedEpochSeconds else 0L,
                    fileSizeBytes = if (hasArtwork) track.fileSizeBytes else 0L,
                    sourceBitmap = bitmap,
                )
            }
        },
    )
}

@Composable
internal fun rememberHomeRecommendationSelection(
    tracks: List<MusicTrack>,
    active: Boolean,
    initialRecommendationCount: Int,
    preparationKey: Any,
    probeArtwork: suspend (MusicTrack) -> Boolean?,
    prepareTrack: suspend (MusicTrack, Boolean) -> Unit,
): HomeRecommendations? {
    val recommendationSeed = rememberSaveable { Random.nextInt() }
    val loader = remember(recommendationSeed) { HomeRecommendationLoader(recommendationSeed) }
    val currentProbeArtwork by rememberUpdatedState(probeArtwork)
    val currentPrepareTrack by rememberUpdatedState(prepareTrack)
    val sources = remember(tracks) { homeRecommendationSources(tracks) }
    var selectionComplete by rememberSaveable { mutableStateOf(false) }
    var selectedTrackIds by rememberSaveable { mutableStateOf(LongArray(0)) }
    var artworkTrackIds by rememberSaveable { mutableStateOf(LongArray(0)) }
    val selectedTracks = remember(tracks, selectedTrackIds) {
        if (selectedTrackIds.isEmpty()) return@remember emptyList()
        val selectedIds = selectedTrackIds.toHashSet()
        val tracksById = HashMap<Long, MusicTrack>(selectedIds.size)
        for (track in tracks) {
            if (track.id in selectedIds) tracksById[track.id] = track
        }
        buildList { for (id in selectedTrackIds) tracksById[id]?.let(::add) }
    }
    val artworkIds = remember(artworkTrackIds) { artworkTrackIds.toSet() }

    val preparationCount = if (active) initialRecommendationCount else {
        (initialRecommendationCount - HomeRecommendationPrefetchCount)
            .coerceAtLeast(HomePriorityRecommendationCount)
    }
    LaunchedEffect(sources, preparationKey, preparationCount) {
        if (tracks.isEmpty()) return@LaunchedEffect
        val probe = currentProbeArtwork
        val prepare = currentPrepareTrack
        val selected = withContext(Dispatchers.Default) {
            val selection = if (selectionComplete) {
                HomeRecommendationSelection(selectedTracks, artworkIds)
            } else {
                loader.select(
                    tracks = tracks,
                    count = HomeRecommendationLimit,
                    probeBatchSize = HomeRecommendationProbeBatchSize,
                    currentSources = sources,
                    probeArtwork = probe,
                )
            }
            coroutineScope {
                // Warm the visible cards; the rest prepare as they enter the carousel.
                selection.tracks.take(preparationCount).map { track ->
                    async { prepare(track, track.id in selection.artworkTrackIds) }
                }.awaitAll()
            }
            selection
        }
        currentCoroutineContext().ensureActive()
        val newTrackIds = LongArray(selected.tracks.size) { selected.tracks[it].id }
        if (!selectedTrackIds.contentEquals(newTrackIds)) selectedTrackIds = newTrackIds
        if (artworkIds != selected.artworkTrackIds) artworkTrackIds = selected.artworkTrackIds.toLongArray()
        selectionComplete = true
    }

    return when {
        tracks.isEmpty() -> HomeRecommendations(emptyList(), emptySet())
        !selectionComplete -> null
        else -> remember(selectedTracks, artworkIds) { HomeRecommendations(selectedTracks, artworkIds) }
    }
}

@Composable
internal fun HomeSectionTitle(
    stringRes: Int,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    topPadding: Dp = 2.dp,
    endPadding: Dp = 16.dp,
) {
    val interactionSource = remember { MutableInteractionSource() }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(start = 28.dp, top = topPadding, end = endPadding, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(stringRes),
            modifier = Modifier.weight(1f),
            style = MiuixTheme.textStyles.title4,
            fontWeight = FontWeight.Medium,
        )
        if (onClick != null) {
            PreferenceArrow(
                contentDescription = stringResource(stringRes),
                tint = MiuixTheme.colorScheme.onSurfaceVariantActions,
            )
        }
    }
}

@Composable
private fun HomeRecommendationCard(
    track: MusicTrack,
    hasArtwork: Boolean,
    artworkSize: Dp,
    blurEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val artwork = if (hasArtwork) rememberArtworkBitmapPixels(
        contentUri = track.contentUri,
        dateModifiedEpochSeconds = track.dateModifiedEpochSeconds,
        fileSizeBytes = track.fileSizeBytes,
        targetSizePx = HOME_RECOMMENDATION_ARTWORK_SIZE_PX,
    ) else rememberPlaceholderArtworkBitmap(artworkSize)
    val placeholderPalette = currentPlaceholderArtworkPalette()
    val useProgressiveBlur = blurEnabled && isRuntimeShaderSupported()
    val blurredArtwork = rememberHomeRecommendationReflection(
        contentUri = if (hasArtwork) track.contentUri else placeholderPalette.cacheKey,
        dateModifiedEpochSeconds = if (hasArtwork) track.dateModifiedEpochSeconds else 0L,
        fileSizeBytes = if (hasArtwork) track.fileSizeBytes else 0L,
        sourceBitmap = artwork,
        enabled = blurEnabled && !useProgressiveBlur,
    )
    val artworkColor = if (!blurEnabled && hasArtwork) {
        key(track.contentUri, track.dateModifiedEpochSeconds, track.fileSizeBytes) {
            rememberArtworkColor(
                contentUri = track.contentUri,
                dateModifiedEpochSeconds = track.dateModifiedEpochSeconds,
                fileSizeBytes = track.fileSizeBytes,
            )
        }
    } else null
    val informationColor = artworkColor ?: remember(artwork) {
        artwork
            ?.extractArtworkColor()
            ?.let { color -> lerp(color, Color.Black, 0.48f) }
            ?: Color.Black
    }
    val informationTextColor = artworkColor?.let(::homeRecommendationArtworkTextColor) ?: Color.White
    val artworkAvailable = artwork != null
    val reflectionAvailable = useProgressiveBlur || blurredArtwork != null
    if (
        !homeRecommendationCardReady(
            blurEnabled = blurEnabled,
            artworkAvailable = artworkAvailable,
            reflectionAvailable = reflectionAvailable,
        )
    ) {
        Box(
            modifier = modifier
                .width(artworkSize)
                .height(artworkSize + HomeRecommendationInfoHeight),
        )
        return
    }
    Card(
        modifier = modifier
            .width(artworkSize)
            .height(artworkSize + HomeRecommendationInfoHeight),
        cornerRadius = HomeRecommendationCardCornerRadius,
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(
            color = informationColor,
            contentColor = informationTextColor,
        ),
        pressFeedbackType = PressFeedbackType.Tilt,
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clipToBounds(),
        ) {
            if (
                homeRecommendationUsesReflection(
                    blurEnabled = blurEnabled,
                    artworkAvailable = artworkAvailable,
                    reflectionAvailable = reflectionAvailable,
                )
            ) {
                HomeRecommendationExtendedArtwork(
                    clearArtwork = checkNotNull(artwork),
                    blurredArtwork = blurredArtwork,
                    clearArtworkHeight = artworkSize,
                    backgroundColor = informationColor,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                PlaybackArtworkFrame(
                    bitmap = artwork,
                    size = artworkSize,
                    cornerRadius = 0.dp,
                    modifier = Modifier.align(Alignment.TopStart).drawWithCache {
                        val fadeHeight = HomeRecommendationColorFadeHeight.toPx().coerceAtMost(size.height)
                        val fadeTop = size.height - fadeHeight
                        val fade = Brush.verticalGradient(
                            colors = listOf(informationColor.copy(alpha = 0f), informationColor),
                            startY = fadeTop,
                            endY = size.height,
                        )
                        onDrawWithContent {
                            drawContent()
                            drawRect(fade, topLeft = Offset(0f, fadeTop), size = Size(size.width, fadeHeight))
                        }
                    },
                )
            }
            HomeRecommendationMetadata(
                track = track,
                titleColor = informationTextColor,
                subtitleColor = if (artworkColor == null) Color.White.copy(alpha = 0.68f) else informationTextColor,
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }
    }
}

@Composable
private fun HomeRecommendationMetadata(
    track: MusicTrack,
    titleColor: Color,
    subtitleColor: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = HomeRecommendationMetadataHorizontalPadding,
                end = HomeRecommendationMetadataHorizontalPadding,
                bottom = HomeRecommendationMetadataBottomPadding,
            ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = track.title ?: stringResource(R.string.music_unknown_title),
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.Bold,
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = track.artist ?: stringResource(R.string.music_unknown_artist),
            style = MiuixTheme.textStyles.footnote1,
            color = subtitleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal fun homeRecommendationArtworkTextColor(background: Color): Color =
    // Black offers the greater contrast above the crossover in relative luminance.
    if (background.luminance() >= 0.179f) Color.Black else Color.White

@Composable
private fun HomeRecommendationExtendedArtwork(
    clearArtwork: Bitmap,
    blurredArtwork: Bitmap?,
    clearArtworkHeight: Dp,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
) {
    val backdrop = if (blurredArtwork == null) rememberLayerBackdrop(backgroundColor = backgroundColor) else null
    val artwork = Modifier.drawWithCache {
        val clearHeight = clearArtworkHeight.toPx()
        val clearRect = homeRecommendationCropPlacement(
            sourceWidth = clearArtwork.width,
            sourceHeight = clearArtwork.height,
            destinationWidth = size.width,
            destinationHeight = clearHeight,
        ).toRectF()
        val extensionArtwork = blurredArtwork ?: clearArtwork
        val extensionCrop = if (blurredArtwork == null) clearRect else {
            homeRecommendationCropPlacement(
                sourceWidth = extensionArtwork.width,
                sourceHeight = extensionArtwork.height,
                destinationWidth = size.width,
                destinationHeight = clearHeight,
            ).toRectF()
        }
        val seam = clearHeight.toInt().toFloat()
        val bottomRow = homeRecommendationBottomEdgeRow(
            sourceHeight = extensionArtwork.height,
            cropTop = extensionCrop.top,
            cropHeight = extensionCrop.height(),
            visibleBottom = seam,
        )
        val extensionSource = Rect(0, bottomRow, extensionArtwork.width, bottomRow + 1)
        val extensionDestination = RectF(extensionCrop.left, seam, extensionCrop.right, size.height)
        val bitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val extensionShade = if (backdrop != null && size.height > seam) Paint().apply {
            shader = LinearGradient(0f, seam, 0f, size.height, 0x00000000, 0x7A000000, Shader.TileMode.CLAMP)
        } else null
        onDrawBehind {
            drawIntoCanvas { composeCanvas ->
                val canvas = composeCanvas.nativeCanvas
                val coverSave = canvas.save()
                canvas.clipRect(0f, 0f, size.width, seam)
                canvas.drawBitmap(clearArtwork, null, clearRect, bitmapPaint)
                canvas.restoreToCount(coverSave)
                canvas.drawBitmap(extensionArtwork, extensionSource, extensionDestination, bitmapPaint)
                if (extensionShade != null) {
                    canvas.drawRect(0f, seam, size.width, size.height, extensionShade)
                }
            }
        }
    }
    if (backdrop == null) {
        Spacer(modifier.then(artwork))
    } else {
        val cardHeight = clearArtworkHeight + HomeRecommendationInfoHeight
        val gradient = remember(cardHeight) {
            val progressiveHeight = HomeRecommendationInfoHeight + 16.dp
            val endFraction = 1f - progressiveHeight / cardHeight
            ProgressiveBlur.Top.copy(
                startFraction = 1f,
                endFraction = (endFraction * 100f).roundToInt() / 100f,
            )
        }
        val clearEdgeMask = remember(cardHeight, gradient) {
            val start = gradient.endFraction
            val span = 16.dp / cardHeight
            Brush.verticalGradient(
                start to Color.Transparent,
                (start + span * 0.25f) to Color.Black.copy(alpha = 0.15625f),
                (start + span * 0.5f) to Color.Black.copy(alpha = 0.5f),
                (start + span * 0.75f) to Color.Black.copy(alpha = 0.84375f),
                (start + span) to Color.Black,
            )
        }
        Box(modifier) {
            Spacer(Modifier.matchParentSize().layerBackdrop(backdrop).then(artwork))
            Spacer(
                Modifier.matchParentSize().drawBackdrop(
                    backdrop = backdrop,
                    shape = { RectangleShape },
                    effects = { progressiveTextureBlurEffect(blurRadiusX = 50f, gradient = gradient) },
                    progressiveGradient = gradient,
                    // Let the original artwork show through near the clear end of the blur.
                    onDrawFront = { drawRect(clearEdgeMask, blendMode = BlendMode.DstIn) },
                ),
            )
        }
    }
}

internal fun homeRecommendationBottomEdgeRow(
    sourceHeight: Int,
    cropTop: Float,
    cropHeight: Float,
    visibleBottom: Float,
): Int = (ceil((visibleBottom - cropTop) / cropHeight.coerceAtLeast(1f) * sourceHeight).toInt() - 1)
    .coerceIn(0, sourceHeight - 1)

internal data class HomeRecommendationCropPlacement(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
) {
    fun toRectF(): RectF = RectF(
        left.toInt().toFloat(),
        top.toInt().toFloat(),
        (left + width).toInt().toFloat(),
        (top + height).toInt().toFloat(),
    )
}

internal fun homeRecommendationCropPlacement(
    sourceWidth: Int,
    sourceHeight: Int,
    destinationWidth: Float,
    destinationHeight: Float,
): HomeRecommendationCropPlacement {
    val scale = max(
        destinationWidth / sourceWidth.coerceAtLeast(1),
        destinationHeight / sourceHeight.coerceAtLeast(1),
    )
    val scaledWidth = sourceWidth * scale
    val scaledHeight = sourceHeight * scale
    return HomeRecommendationCropPlacement(
        left = (destinationWidth - scaledWidth) / 2f,
        top = (destinationHeight - scaledHeight) / 2f,
        width = scaledWidth,
        height = scaledHeight,
    )
}

internal fun homeRecommendationUsesReflection(
    blurEnabled: Boolean,
    artworkAvailable: Boolean,
    reflectionAvailable: Boolean,
): Boolean = blurEnabled && artworkAvailable && reflectionAvailable

internal fun homeRecommendationCardReady(
    blurEnabled: Boolean,
    artworkAvailable: Boolean,
    reflectionAvailable: Boolean,
): Boolean = artworkAvailable && (!blurEnabled || reflectionAvailable)

private const val HomePriorityRecommendationCount = 2
private const val HomeRecommendationLimit = 30
private const val HomeRecommendationProbeBatchSize = 8
private const val HomeRecommendationPrefetchCount = 2
private val HomeRecommendationArtworkSize = 220.dp
private val HomeRecommendationCardCornerRadius = 20.dp
private val HomeRecommendationPageSpacing = 12.dp
private val HomeRecommendationHorizontalContentPadding = 16.dp
private val HomeRecommendationInfoHeight = 70.dp
private val HomeRecommendationColorFadeHeight = 16.dp
private val HomeRecommendationMetadataHorizontalPadding = 18.dp
private val HomeRecommendationMetadataBottomPadding = 14.dp
internal val HomeSectionSpacing = 32.dp
private val HomeRecommendationSectionBottomSpacing = 14.dp
private val HomeEmptyCardContentHeight = 160.dp
