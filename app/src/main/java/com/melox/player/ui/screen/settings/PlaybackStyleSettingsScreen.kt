package com.melox.player.ui.screen.settings

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.model.AppSettings
import com.melox.player.model.CoverShape
import com.melox.player.model.PlaybackColorStyle
import com.melox.player.model.PlaybackBackgroundStyle
import com.melox.player.model.PlaybackQueueItem
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import com.melox.player.ui.component.LazyColumn
import com.melox.player.ui.component.OverlayDropdownPreference
import com.melox.player.ui.component.PageCard
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.library.PlaybackArtworkFrame
import com.melox.player.ui.component.library.PlaylistGridHorizontalPadding
import com.melox.player.ui.component.library.playlistGridColumnCount
import com.melox.player.ui.component.library.rememberArtworkBitmap
import com.melox.player.ui.component.library.rememberPlaceholderArtworkBitmap
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.overScrollVertical
import com.melox.player.ui.component.playback.PLAYER_FULL_ARTWORK_CORNER_RADIUS
import com.melox.player.ui.component.topBarIconSize
import com.melox.player.ui.screen.playback.ImmersiveFeather
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@get:StringRes
internal val CoverShape.playbackStyleLabelRes: Int
    get() = when (this) {
        CoverShape.DEFAULT, CoverShape.ROUNDED_RECT -> R.string.settings_playback_style_default
        CoverShape.CIRCLE -> R.string.settings_cover_shape_circle
        CoverShape.IMMERSIVE -> R.string.settings_cover_shape_immersive
    }

@Composable
internal fun PlaybackStyleSettingsScreen(
    settings: AppSettings,
    currentItem: PlaybackQueueItem?,
    bottomContentPadding: Dp,
    listState: LazyListState,
    scrollBehavior: ScrollBehavior,
    onBack: () -> Unit,
    onPlaybackBackgroundStyleChange: (PlaybackBackgroundStyle) -> Unit,
    onDynamicFlowStyleChange: (PlaybackColorStyle) -> Unit,
    onAllowRectangularImmersiveArtworkChange: (Boolean) -> Unit,
    onImmersiveBackgroundStyleChange: (PlaybackColorStyle) -> Unit,
    onCoverShapeChange: (CoverShape) -> Unit,
    onArtworkFlipAnimationChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    var coverShape by remember(settings.coverShape) { mutableStateOf(settings.coverShape) }
    var playbackBackgroundStyle by remember(settings.playbackBackgroundStyle) {
        mutableStateOf(settings.playbackBackgroundStyle)
    }
    var dynamicFlowStyle by remember(settings.dynamicFlowStyle) {
        mutableStateOf(settings.dynamicFlowStyle)
    }
    var allowRectangularImmersiveArtwork by remember(settings.allowRectangularImmersiveArtwork) {
        mutableStateOf(settings.allowRectangularImmersiveArtwork)
    }
    var immersiveBackgroundStyle by remember(settings.immersiveBackgroundStyle) {
        mutableStateOf(settings.immersiveBackgroundStyle)
    }
    var artworkFlipAnimationChecked by remember(settings.artworkFlipAnimation) {
        mutableStateOf(settings.artworkFlipAnimation)
    }
    val playbackBackgroundStyles = listOf(
        PlaybackBackgroundStyle.BLURRED_ARTWORK to
            stringResource(R.string.settings_playback_background_blurred_artwork),
        PlaybackBackgroundStyle.DYNAMIC_FLOW to
            stringResource(R.string.settings_playback_background_dynamic_flow),
    )
    val dynamicFlowStyles = listOf(
        PlaybackColorStyle.SYSTEM to stringResource(R.string.theme_mode_system),
        PlaybackColorStyle.LIGHT to
            stringResource(R.string.settings_dynamic_flow_light),
        PlaybackColorStyle.DARK to
            stringResource(R.string.settings_dynamic_flow_dark),
        PlaybackColorStyle.ADAPTIVE to
            stringResource(R.string.settings_dynamic_flow_adaptive),
    )
    val rectangular = coverShape == CoverShape.DEFAULT || coverShape == CoverShape.ROUNDED_RECT

    PageScaffold(
        modifier = modifier,
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.settings_playback_style_title),
                    scrollBehavior = scrollBehavior,
                    navigationIcon = {
                        IconButton(onClick = onBack) {
                            Icon(
                                imageVector = navigationBackIcon(),
                                contentDescription = stringResource(R.string.back),
                                modifier = Modifier.topBarIconSize(),
                            )
                        }
                    },
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            state = listState,
            contentPadding = padding.adjustPadding(
                top = { it + 12.dp },
                bottom = { maxOf(it, bottomContentPadding) + 12.dp },
            ),
            overscrollEffect = null,
        ) {
            item(key = "playback_style_previews") {
                PlaybackStylePreviews(
                    currentItem = currentItem,
                    coverShape = coverShape,
                    allowRectangularImmersiveArtwork = allowRectangularImmersiveArtwork,
                    onCoverShapeChange = { shape ->
                        coverShape = shape
                        onCoverShapeChange(shape)
                    },
                )
            }
            if (coverShape != CoverShape.IMMERSIVE) {
                item(key = "playback_style_options") {
                    PageCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(top = 12.dp),
                    ) {
                        if (rectangular) {
                            SwitchPreference(
                                title = stringResource(R.string.settings_allow_rectangular_artwork),
                                checked = coverShape == CoverShape.DEFAULT,
                                onCheckedChange = { checked ->
                                    val nextShape = if (checked) CoverShape.DEFAULT else CoverShape.ROUNDED_RECT
                                    coverShape = nextShape
                                    onCoverShapeChange(nextShape)
                                },
                            )
                        }
                        OverlayDropdownPreference(
                            items = playbackBackgroundStyles.map { it.second },
                            selectedIndex = playbackBackgroundStyles.indexOfFirst {
                                it.first == playbackBackgroundStyle
                            }.coerceAtLeast(0),
                            title = stringResource(R.string.settings_playback_background_title),
                            onSelectedIndexChange = { index ->
                                playbackBackgroundStyles.getOrNull(index)?.first?.let { style ->
                                    if (style != playbackBackgroundStyle) {
                                        playbackBackgroundStyle = style
                                        onPlaybackBackgroundStyleChange(style)
                                    }
                                }
                            },
                        )
                        if (playbackBackgroundStyle == PlaybackBackgroundStyle.DYNAMIC_FLOW) {
                            OverlayDropdownPreference(
                                items = dynamicFlowStyles.map { it.second },
                                selectedIndex = dynamicFlowStyles.indexOfFirst {
                                    it.first == dynamicFlowStyle
                                }.coerceAtLeast(0),
                                title = stringResource(R.string.settings_dynamic_flow_style_title),
                                onSelectedIndexChange = { index ->
                                    dynamicFlowStyles.getOrNull(index)?.first?.let { style ->
                                        if (style != dynamicFlowStyle) {
                                            dynamicFlowStyle = style
                                            onDynamicFlowStyleChange(style)
                                        }
                                    }
                                },
                            )
                        }
                        SwitchPreference(
                            title = stringResource(R.string.settings_artwork_flip_animation_title),
                            checked = artworkFlipAnimationChecked,
                            onCheckedChange = { checked ->
                                artworkFlipAnimationChecked = checked
                                onArtworkFlipAnimationChange(checked)
                            },
                        )
                    }
                }
            } else {
                item(key = "immersive_background_options") {
                    PageCard(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(top = 12.dp),
                    ) {
                        SwitchPreference(
                            title = stringResource(R.string.settings_allow_rectangular_artwork),
                            checked = allowRectangularImmersiveArtwork,
                            onCheckedChange = { allowed ->
                                allowRectangularImmersiveArtwork = allowed
                                onAllowRectangularImmersiveArtworkChange(allowed)
                            },
                        )
                        val styles = PlaybackColorStyle.entries
                        OverlayDropdownPreference(
                            items = listOf(
                                stringResource(R.string.theme_mode_system),
                                stringResource(R.string.settings_playback_color_light),
                                stringResource(R.string.settings_playback_color_dark),
                                stringResource(R.string.settings_dynamic_flow_adaptive),
                            ),
                            selectedIndex = styles.indexOf(immersiveBackgroundStyle),
                            title = stringResource(R.string.settings_immersive_background_style),
                            onSelectedIndexChange = { index ->
                                val style = styles[index]
                                if (style != immersiveBackgroundStyle) {
                                    immersiveBackgroundStyle = style
                                    onImmersiveBackgroundStyleChange(style)
                                }
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlaybackStylePreviews(
    currentItem: PlaybackQueueItem?,
    coverShape: CoverShape,
    allowRectangularImmersiveArtwork: Boolean,
    onCoverShapeChange: (CoverShape) -> Unit,
    modifier: Modifier = Modifier,
) {
    val defaultShape = if (coverShape == CoverShape.ROUNDED_RECT) coverShape else CoverShape.DEFAULT
    val previews = listOf(defaultShape, CoverShape.CIRCLE, CoverShape.IMMERSIVE)
    BoxWithConstraints(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.TopCenter,
    ) {
        val spacing = AppearancePreviewSpacing
        val columns = playlistGridColumnCount(landscape = false, availableWidth = maxWidth)
        val gaps = spacing * (columns - 1)
        val contentWidth = maxWidth - PlaylistGridHorizontalPadding * 2
        val cardWidth = ((contentWidth - gaps) / columns).coerceIn(0.dp, 240.dp)
        val artwork = currentItem?.let {
            rememberArtworkBitmap(
                contentUri = it.contentUri,
                dateModifiedEpochSeconds = it.dateModifiedEpochSeconds,
                fileSizeBytes = it.fileSizeBytes,
                size = 240.dp,
                foreground = true,
            )
        } ?: rememberPlaceholderArtworkBitmap(240.dp)
        Column(
            modifier = Modifier.width(cardWidth * columns + gaps).selectableGroup(),
            verticalArrangement = Arrangement.spacedBy(spacing),
        ) {
            for (row in previews.chunked(columns)) {
                Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    for (shape in row) {
                        AppearancePreviewCard(
                            label = stringResource(shape.playbackStyleLabelRes),
                            isSelected = shape == coverShape,
                            onClick = { if (shape != coverShape) onCoverShapeChange(shape) },
                            modifier = Modifier.width(cardWidth),
                        ) {
                            PlaybackStyleArtworkPreview(artwork, shape, allowRectangularImmersiveArtwork)
                        }
                    }
                }
            }
        }
    }
}

private val ImmersivePreviewFeather = ImmersiveFeather(left = 0f, right = 0f, top = 0.14f, bottom = 0.14f)

@Composable
private fun PlaybackStyleArtworkPreview(
    artwork: Bitmap?,
    shape: CoverShape,
    allowRectangularImmersiveArtwork: Boolean,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        cornerRadius = 20.dp,
        insideMargin = PaddingValues(0.dp),
    ) {
        BoxWithConstraints(
            modifier = Modifier.fillMaxWidth().aspectRatio(0.9f),
            contentAlignment = Alignment.Center,
        ) {
            val immersive = shape == CoverShape.IMMERSIVE
            val fit = shape == CoverShape.DEFAULT || immersive && allowRectangularImmersiveArtwork
            val feather = if (immersive && allowRectangularImmersiveArtwork &&
                artwork != null && artwork.width < artwork.height
            ) ImmersivePreviewFeather.copy(left = 0.14f, right = 0.14f) else ImmersivePreviewFeather
            PlaybackArtworkFrame(
                bitmap = artwork,
                size = if (immersive) maxWidth else maxWidth * 0.74f,
                cornerRadius = if (immersive) 0.dp else PLAYER_FULL_ARTWORK_CORNER_RADIUS,
                artworkEffect = if (immersive) feather.previewMask(1f) else Modifier,
                contentScale = if (fit) ContentScale.Fit else ContentScale.Crop,
                circular = shape == CoverShape.CIRCLE,
            )
        }
    }
}
