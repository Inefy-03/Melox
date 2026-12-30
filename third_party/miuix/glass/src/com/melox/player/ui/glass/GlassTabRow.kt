// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.melox.player.ui.glass

import top.yukonga.miuix.kmp.upstream.glass.dynamicGlassMaterial
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.withUnderlayBlur
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.glass.glassOnActionBar
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.glass.glassShadow
import top.yukonga.miuix.kmp.material.GlassShape
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.gestures.stopScroll
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.squircle.rememberSquircleShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

private val GlassTabMaterialTransitionSpec = tween<Float>(450, easing = LinearEasing)

/** Default values for [GlassSegmentedTabRow]. */
object GlassSegmentedTabRowDefaults {

    /** Height of the track: a 34dp tab with [TrackPadding] above and below it. */
    val Height: Dp = 40.dp

    /** Inset between the track rim and its tabs. */
    val TrackPadding: Dp = 3.dp

    /** Gap between tabs. */
    val TabGap: Dp = 8.dp

    /** Horizontal padding inside a tab. */
    val TabPaddingHorizontal: Dp = 16.dp

    /** The track is a pill, and so is the indicator inside it. */
    @Composable
    fun shape(height: Dp = Height): GlassShape = rememberSquircleShape(remember(height) { GlassShape(height / 2) })

    /** `filter-sort-view-glass`: 20dp mask blur with pured-thin-glass colour layers. */
    @Composable
    fun material(): GlassMaterial = dynamicGlassMaterial(
        GlassMaterials.puredThinGlass(
            isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f,
        ),
    )

    /** Bloom stroke for the track. */
    @Composable
    fun stroke(): EdgeStroke = GlassEdgeStrokes.forTheme(
        isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f,
    )

    /**
     * Fill the track wears before the material comes up. Opaque, so nothing shows through the
     * control at rest.
     */
    @Composable
    fun restingTrackColor(): Color {
        val isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f
        return when {
            isDark -> {
                val tint = if (MiuixTheme.isDynamicColor) MiuixTheme.colorScheme.onSurface else Color.White
                tint.copy(alpha = IndicatorAlpha).compositeOver(MiuixTheme.colorScheme.surface)
            }

            MiuixTheme.isDynamicColor -> MiuixTheme.colorScheme.surfaceContainer

            else -> Color.White
        }
    }

    /** Fill of the indicator behind the current tab. */
    @Composable
    fun indicatorColor(): Color = indicatorTint().copy(
        alpha = if (MiuixTheme.colorScheme.background.luminance() < 0.5f) IndicatorAlpha else 0.06f,
    )

    /** Pressed indicator fill, using a higher opacity for touch feedback. */
    @Composable
    fun indicatorPressedColor(): Color = indicatorTint().copy(
        alpha = if (MiuixTheme.colorScheme.background.luminance() < 0.5f) PressedIndicatorAlpha else 0.14f,
    )

    @Composable
    private fun indicatorTint(): Color = when {
        MiuixTheme.isDynamicColor -> MiuixTheme.colorScheme.primary
        MiuixTheme.colorScheme.background.luminance() < 0.5f -> Color.White
        else -> Color.Black
    }

    /**
     * How much of the opposite tone one layer of the track carries, on a dark page: a byte alpha of
     * `0x22`, against `0x0F` on the light side.
     */
    private val IndicatorAlpha: Float = 0.133f
    private val PressedIndicatorAlpha: Float = 0.26f
    internal const val PRESSED_CONTENT_ALPHA: Float = 0.6f
}

/**
 * A row of tabs joined into one track, with an indicator that slides inside it.
 *
 * @param tabs The tab labels, in order. Every tab takes an equal share of the track.
 * @param selectedIndex The index of the current tab.
 * @param onSelect Called with the index of a tapped tab.
 * @param backdrop The [Backdrop] supplying the material. Inside [GlassTopAppBar] the bar's own
 *   backdrop and effective blur take precedence.
 * @param modifier The modifier applied to the track.
 * @param style Blur style used only when [material] is null.
 * @param alpha Opacity multiplier for the material colour layers, bloom stroke and shadow.
 * @param surfaceAlpha Material strength from 0 to 1. At 0 the track restores [trackColor]; at 1 the
 *   material is fully visible. The indicator and labels remain visible throughout.
 * @param stroke Optional bloom stroke along the track's rim. The default is Middle.
 * @param shadow The shadow the track casts. `null` removes it.
 * @param material The track's own body. `null` leaves it at the blur selected by [style].
 * @param height Height of the track.
 * @param trackColor Fill the track wears before the material comes up.
 * @param indicatorColor Fill of the indicator behind the current tab.
 * @param selectedContentColor Colour of the current tab's label.
 * @param contentColor Colour of the others.
 */
@Composable
fun GlassSegmentedTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    style: GlassStyle = GlassDefaults.Style,
    alpha: Float = 1f,
    surfaceAlpha: Float = 1f,
    stroke: EdgeStroke? = GlassSegmentedTabRowDefaults.stroke(),
    shadow: GlassShadow? = GlassShadows.Float,
    material: GlassMaterial? = GlassSegmentedTabRowDefaults.material(),
    height: Dp = GlassSegmentedTabRowDefaults.Height,
    trackColor: Color = GlassSegmentedTabRowDefaults.restingTrackColor(),
    indicatorColor: Color = GlassSegmentedTabRowDefaults.indicatorColor(),
    selectedContentColor: Color = if (MiuixTheme.isDynamicColor) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurface,
    contentColor: Color = MiuixTheme.colorScheme.onSurface,
    tabWidth: Dp? = null,
) {
    if (tabs.isEmpty()) return
    val index = selectedIndex.coerceIn(0, tabs.lastIndex)
    val topBarContext = LocalGlassTopAppBarContext.current
    val resolvedBackdrop = (topBarContext?.backdrop ?: backdrop)?.takeIf { isRuntimeShaderSupported() }
    val underlayMaterial = topBarContext?.underlayMaterial
    val resolvedMaterial = material?.withUnderlayBlur(underlayMaterial)
    val targetRamp = if (resolvedBackdrop != null) surfaceAlpha.coerceIn(0f, 1f) else 0f
    val rampState = animateFloatAsState(
        targetValue = targetRamp,
        animationSpec = GlassTabMaterialTransitionSpec,
        label = "glassSegmentedTabRamp",
    )
    val showGlass by remember(resolvedBackdrop) {
        derivedStateOf { resolvedBackdrop != null && rampState.value > 0.001f }
    }
    val trackShape = GlassSegmentedTabRowDefaults.shape(height)
    val innerHeight = height - GlassSegmentedTabRowDefaults.TrackPadding * 2
    val indicatorShape = GlassSegmentedTabRowDefaults.shape(innerHeight)

    var trackWidth by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val gap = with(density) { GlassSegmentedTabRowDefaults.TabGap.toPx() }
    val scrollState = rememberScrollState()
    var initialScrollPositioned by remember { mutableStateOf(false) }
    val slot = tabWidth?.let { with(density) { it.toPx() } }
        ?: if (trackWidth <= 0) 0f else ((trackWidth - gap * (tabs.size - 1)) / tabs.size).coerceAtLeast(0f)
    val contentWidth = slot * tabs.size + gap * (tabs.size - 1)
    val contentWidthDp = with(density) { contentWidth.toDp() }
    val targetLeft = index * (slot + gap)
    val scope = rememberCoroutineScope()
    val indicatorLeft = remember { Animatable(0f) }
    val indicatorRight = remember { Animatable(0f) }
    var pressedIndex by remember { mutableIntStateOf(-1) }
    val dragging = remember { mutableStateOf(false) }
    var settleGeneration by remember { mutableIntStateOf(0) }
    val onSelectState by rememberUpdatedState(onSelect)

    fun animateIndicator(
        newLeft: Float,
        newRight: Float,
        leftSpring: SpringSpec<Float> = GlassMotion.edgeSpring(newLeft <= indicatorLeft.value),
        rightSpring: SpringSpec<Float> = GlassMotion.edgeSpring(newLeft > indicatorLeft.value),
    ) {
        if (indicatorLeft.targetValue == newLeft && indicatorRight.targetValue == newRight) return
        scope.launch { indicatorLeft.animateTo(newLeft, leftSpring) }
        scope.launch { indicatorRight.animateTo(newRight, rightSpring) }
    }

    LaunchedEffect(index, settleGeneration, targetLeft, slot) {
        if (dragging.value || slot <= 0f) return@LaunchedEffect
        if (indicatorRight.value <= indicatorLeft.value) {
            indicatorLeft.snapTo(targetLeft)
            indicatorRight.snapTo(targetLeft + slot)
        } else {
            animateIndicator(targetLeft, targetLeft + slot)
        }
    }

    LaunchedEffect(index, trackWidth, slot, scrollState.maxValue, settleGeneration) {
        if (tabWidth == null || dragging.value || trackWidth <= 0 || scrollState.maxValue == Int.MAX_VALUE) return@LaunchedEffect
        val target = (targetLeft + slot / 2 - trackWidth / 2).roundToInt()
            .coerceIn(0, scrollState.maxValue)
        if (!initialScrollPositioned) {
            indicatorLeft.snapTo(targetLeft)
            indicatorRight.snapTo(targetLeft + slot)
            scrollState.scrollTo(target)
            initialScrollPositioned = true
        } else {
            scrollState.animateScrollTo(target)
        }
    }

    val indicatorPressed = pressedIndex >= 0
    val defaultIndicatorColor = GlassSegmentedTabRowDefaults.indicatorColor()
    val targetIndicatorFill = if (indicatorPressed) {
        if (indicatorColor == defaultIndicatorColor) {
            GlassSegmentedTabRowDefaults.indicatorPressedColor()
        } else {
            indicatorColor.copy(alpha = (indicatorColor.alpha * 1.8f).coerceAtMost(0.45f))
        }
    } else {
        indicatorColor
    }
    val animatedIndicatorColor = animateColorAsState(
        targetValue = targetIndicatorFill,
        animationSpec = if (indicatorPressed) GlassMotion.navPressEnter() else GlassMotion.navPressExit(),
        label = "glassSegmentedTabIndicatorFill",
    )
    val indicatorScale by animateFloatAsState(
        targetValue = if (indicatorPressed) {
            glassPressScale(with(density) { innerHeight.toPx() }, density.density)
        } else {
            1f
        },
        animationSpec = if (indicatorPressed) GlassMotion.pressDown() else GlassMotion.pressUp(),
        label = "glassSegmentedTabIndicatorPress",
    )
    Box(
        modifier = modifier
            .height(height)
            .glassShadow(trackShape, shadow) { alpha * if (resolvedBackdrop != null) rampState.value else 1f }
            .clip(trackShape)
            .drawBehind { drawRect(trackColor) },
    ) {
        if (showGlass && resolvedBackdrop != null) {
            val materialSurface = if (underlayMaterial != null) {
                Modifier.glassOnActionBar(
                    backdrop = resolvedBackdrop,
                    shape = trackShape,
                    style = style,
                    alpha = alpha,
                    material = resolvedMaterial,
                    underlayMaterial = underlayMaterial,
                    stroke = stroke,
                )
            } else {
                Modifier.glass(
                    backdrop = resolvedBackdrop,
                    shape = trackShape,
                    style = style,
                    alpha = alpha,
                    material = resolvedMaterial,
                    stroke = stroke,
                    shading = false,
                )
            }
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer { this.alpha = rampState.value }
                    .then(materialSurface),
            )
        }
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .graphicsLayer { this.alpha = if (tabWidth == null || initialScrollPositioned) 1f else 0f }
                .padding(GlassSegmentedTabRowDefaults.TrackPadding)
                .onSizeChanged { trackWidth = it.width }
                .pointerInput(tabs.size, gap, layoutDirection, tabWidth, slot) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val viewportWidth = size.width.toFloat()
                        if (viewportWidth <= 0f || slot <= 0f) return@awaitEachGesture
                        fun logicalX(x: Float) = if (layoutDirection == LayoutDirection.Rtl) viewportWidth - x else x
                        fun indexAt(x: Float) = (x / (slot + gap)).toInt().coerceIn(0, tabs.lastIndex)
                        var pointerX = logicalX(down.position.x)
                        val downX = pointerX
                        val downContentX = downX + scrollState.value
                        val fromIndicator = tabWidth == null ||
                            downContentX in indicatorLeft.value..indicatorRight.value
                        var current = indexAt(downContentX)
                        var grabOffset = downContentX - current * (slot + gap)
                        var moved = false
                        var panningList = false
                        pressedIndex = current
                        dragging.value = fromIndicator
                        if (tabWidth == null) {
                            val pressedLeft = current * (slot + gap)
                            animateIndicator(pressedLeft, pressedLeft + slot)
                        }
                        scope.launch { scrollState.stopScroll() }

                        fun followPointer(delta: Float) {
                            val contentX = pointerX + scrollState.value
                            val next = indexAt(contentX)
                            val chipLeft = (contentX - grabOffset).coerceIn(0f, (contentWidth - slot).coerceAtLeast(0f))
                            val target = navigationDragTarget(chipLeft, slot, 0f, contentWidth, delta, next != current)
                            animateIndicator(target.left, target.right, target.leftSpring, target.rightSpring)
                            current = next
                            pressedIndex = next
                        }
                        val autoScroll = scope.launch {
                            var previousTime = withFrameNanos { it }
                            while (true) {
                                val time = withFrameNanos { it }
                                val seconds = ((time - previousTime) / 1_000_000_000f).coerceAtMost(0.05f)
                                previousTime = time
                                if (!moved || !fromIndicator || tabWidth == null) continue
                                val chipLeft = pointerX - grabOffset
                                val edge = minOf(32.dp.toPx(), viewportWidth / 3)
                                val velocity = when {
                                    chipLeft < edge -> -((edge - chipLeft) / edge).coerceIn(0f, 1f)
                                    chipLeft + slot > viewportWidth - edge ->
                                        ((chipLeft + slot - viewportWidth + edge) / edge).coerceIn(0f, 1f)
                                    else -> 0f
                                } * 480.dp.toPx()
                                if (velocity == 0f) continue
                                val consumed = scrollState.scrollBy(velocity * seconds)
                                if (consumed != 0f) followPointer(consumed)
                            }
                        }
                        try {
                            while (true) {
                                // Own thumb drags before the inner scrollable handles the event.
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.isConsumed) break
                                val nextX = logicalX(change.position.x)
                                val delta = nextX - pointerX
                                pointerX = nextX
                                if (!change.pressed) {
                                    if (change.changedToUp()) {
                                        onSelectState(indexAt(pointerX + scrollState.value))
                                        change.consume()
                                    }
                                    break
                                }
                                if (!moved) {
                                    val dx = abs(pointerX - downX)
                                    val dy = abs(change.position.y - down.position.y)
                                    if (dy > viewConfiguration.touchSlop && dy > dx) break
                                    if (dx < viewConfiguration.touchSlop) continue
                                    if (!fromIndicator) {
                                        panningList = true
                                        break
                                    }
                                    moved = true
                                }
                                followPointer(delta)
                                change.consume()
                            }
                        } finally {
                            autoScroll.cancel()
                            pressedIndex = -1
                            dragging.value = false
                            if (!panningList) settleGeneration++
                        }
                    }
                },
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .layout { measurable, constraints ->
                        val bounds = navigationIndicatorBounds(
                            indicatorLeft.value,
                            indicatorRight.value,
                            if (tabWidth != null) contentWidth else constraints.maxWidth.toFloat(),
                            0f,
                        )
                        val start = (bounds.x - scrollState.value).roundToInt()
                        val width = (bounds.y - bounds.x).roundToInt().coerceAtLeast(0)
                        val placeable = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                        layout(constraints.maxWidth, placeable.height) {
                            placeable.placeRelative(IntOffset(start, 0))
                        }
                    }
                    .graphicsLayer {
                        val insetPx = (1f - indicatorScale) * size.height
                        scaleX = if (size.width > 0f) ((size.width - insetPx) / size.width).coerceIn(0f, 1f) else 1f
                        scaleY = indicatorScale
                    }
                    .clip(indicatorShape)
                    .drawBehind { drawRect(animatedIndicatorColor.value) },
            )
            Row(
                modifier = Modifier.fillMaxHeight()
                    .then(if (tabWidth != null) Modifier.horizontalScroll(scrollState, enabled = !dragging.value)
                        .width(contentWidthDp) else Modifier)
                    .selectableGroup(),
                horizontalArrangement = Arrangement.spacedBy(GlassSegmentedTabRowDefaults.TabGap),
            ) {
                tabs.forEachIndexed { position, label ->
                    key(label) {
                        val selected = position == index
                        val content by animateColorAsState(
                            targetValue = if (selected) selectedContentColor else contentColor,
                            animationSpec = GlassMotion.navContent(),
                            label = "glassSegmentedTabContent",
                        )
                        val pressAlpha = animateFloatAsState(
                            targetValue = if (position == pressedIndex) {
                                GlassSegmentedTabRowDefaults.PRESSED_CONTENT_ALPHA
                            } else {
                                1f
                            },
                            animationSpec = GlassMotion.navContentFloat(),
                            label = "glassSegmentedTabPressAlpha",
                        )
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .clip(indicatorShape)
                                .semantics(mergeDescendants = true) {
                                    this.role = Role.Tab
                                    this.selected = selected
                                    onClick {
                                        onSelectState(position)
                                        true
                                    }
                                }
                                .onKeyEvent { event ->
                                    val activationKey = event.key == Key.Enter ||
                                        event.key == Key.NumPadEnter ||
                                        event.key == Key.Spacebar
                                    if (activationKey) {
                                        if (event.type == KeyEventType.KeyUp) onSelectState(position)
                                        true
                                    } else {
                                        false
                                    }
                                }
                                .focusable()
                                .graphicsLayer { this.alpha = pressAlpha.value }
                                .padding(horizontal = GlassSegmentedTabRowDefaults.TabPaddingHorizontal),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = label,
                                style = if (selected) {
                                    MiuixTheme.textStyles.subtitle
                                } else {
                                    MiuixTheme.textStyles.body2
                                },
                                color = content,
                                textAlign = TextAlign.Center,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
