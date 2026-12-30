// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

@file:OptIn(top.yukonga.miuix.kmp.material.internal.InternalGraphicsResourceApi::class)
@file:Suppress("INVISIBLE_REFERENCE", "INVISIBLE_MEMBER")

package com.melox.player.ui.glass

import top.yukonga.miuix.kmp.upstream.glass.dynamicGlassMaterial
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassMaterials
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassEdgeStrokes
import top.yukonga.miuix.kmp.material.GlassShape
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBarDefaults
import top.yukonga.miuix.kmp.basic.TopAppBarLayout
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.progressiveTextureBlurBand
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassMotion as OfficialGlassMotion
import top.yukonga.miuix.kmp.glass.internal.GlassHeaderContext as OfficialTopAppBarContext
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults as OfficialTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.internal.LocalGlassHeaderContext as LocalOfficialTopAppBarContext
import top.yukonga.miuix.kmp.material.withUnderlayBlur
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.roundToInt

/** Default values for [GlassTopAppBar] and [GlassIconButton]. */
object GlassTopAppBarDefaults {
    /** Measure the progressive band using the current collapse range. */
    fun progressiveBandHeight(
        foregroundHeight: Int, bottomContentHeight: Int, topInset: Int, overhang: Dp, density: Density,
        scrollBehavior: ScrollBehavior? = null,
    ): Int = with(density) {
        val limit = scrollBehavior?.state?.heightOffsetLimit
        val coveredHeight = if (limit != null && limit <= 0f && limit >= -foregroundHeight.toFloat()) {
            val offset = scrollBehavior.state.heightOffset
            val boundedOffset = if (offset.isNaN()) 0f else offset.coerceIn(limit, 0f)
            (foregroundHeight + limit - boundedOffset).coerceAtLeast(
                TopAppBarDefaults.CollapsedHeight.toPx() + bottomContentHeight,
            )
        } else {
            maxOf(foregroundHeight.toFloat(), topInset + TopAppBarDefaults.CollapsedHeight.toPx() + bottomContentHeight)
        }
        (coveredHeight + overhang.toPx().coerceAtLeast(0f)).roundToInt()
    }

    /** Start/end inset of the glass controls, aligned with the page's cards and tabs. */
    val HorizontalPadding: Dp = 12.dp

    /** Maximum blur radius applied to titles during collapse/expand transitions. */
    val TitleBlurRadius: Dp = 8.dp

    /** Diameter of the glass pill behind a bar button. */
    val ButtonSize: Dp = 44.dp

    /** Maximum radius of the progressive background band. */
    val ProgressiveBlurRadius: Dp = OfficialTopAppBarDefaults.ProgressiveBlurRadius

    /** Icon opacity while an action-bar button is held. */
    val PressedContentAlpha: Float = 0.6f

/** Fallback button fill when backdrop material is unavailable. */
    @Composable
    fun buttonFill(): Color = when {
        MiuixTheme.isDynamicColor -> MiuixTheme.colorScheme.surfaceContainerHigh
        isDarkTheme() -> Color(0xFF2C2C2C)
        else -> Color.White
    }

/** Default material for action-bar buttons. */
    @Composable
    fun buttonMaterial(): GlassMaterial = dynamicGlassMaterial(GlassMaterials.puredThinGlass(isDarkTheme()))

/** Material applied beneath child buttons and tabs. */
    @Composable
    internal fun actionBarUnderlayMaterial(): GlassMaterial = GlassMaterials.actionBarMask(isDarkTheme())

    /** The small bloom stroke paired with [buttonMaterial]. */
    @Composable
    fun buttonStroke(): EdgeStroke = GlassEdgeStrokes.forTheme(
        isDark = isDarkTheme(),
        light = GlassEdgeStrokes.SmallLight,
        dark = GlassEdgeStrokes.SmallDark,
    )

    /** The state overlay painted behind a held action-bar icon. */
    @Composable
    fun buttonPressedOverlay(): Color = if (isDarkTheme()) {
        Color.White.copy(alpha = 0.14f)
    } else {
        Color.Black.copy(alpha = 0.10f)
    }

/** Gradient that dims content passing beneath the bar.
     *
     * @param color Page background colour.
     */
    @Stable
    fun bandBrush(color: Color): Brush = TopAppBarBandBrush(color)

    /** How far the band reaches past the bottom of the bar. */
    val BandOverhang: Dp = OfficialTopAppBarDefaults.BandOverhang

    internal fun fadeBandBrush(brush: Brush, overhang: Dp, density: Density): Brush? =
        with(density) {
            val fadeHeight = overhang.roundToPx().coerceAtLeast(0) + 36.dp.toPx()
            (brush as? TopAppBarBandBrush)?.let { TopAppBarFadeBrush(it, fadeHeight) }
        }

    @Composable
    private fun isDarkTheme(): Boolean = MiuixTheme.colorScheme.background.luminance() < 0.5f
}

/** Starts fading inside the collapsed bar so the title area stays legible while avoiding an opaque shelf. */
private data class TopAppBarBandBrush(val color: Color) : ShaderBrush() {
    private val colors = opacities.map { color.copy(alpha = color.alpha * it) }

    override fun createShader(size: Size): Shader = createBandShader(size, 0f, size.height)

    fun createBandShader(size: Size, fadeStart: Float, fadeHeight: Float): Shader {
        val height = size.height.coerceAtLeast(1f)
        val start = fadeStart.coerceIn(0f, height)
        val actualFadeHeight = fadeHeight.coerceAtLeast(1f)
        val fadeStops = stops.drop(1).map { stop ->
            (start + actualFadeHeight * stop).coerceAtMost(height) / height
        }
        val topColor = colors.first()
        val colorStops = if (start > 0f) listOf(0f, start / height) + fadeStops else listOf(0f) + fadeStops
        val gradientColors = if (start > 0f) listOf(topColor, topColor) + colors.drop(1) else colors
        return LinearGradientShader(
            from = Offset.Zero,
            to = Offset(0f, height),
            colors = gradientColors,
            colorStops = colorStops,
        )
    }

    private companion object {
        const val MAX_ALPHA = 0.90f
        val stops = List(17) { it / 16f }
        val opacities = stops.map { t ->
            val fade = t * t * t * (t * (t * 6f - 15f) + 10f)
            MAX_ALPHA * (1f - fade)
        }
    }
}

private data class TopAppBarFadeBrush(
    val band: TopAppBarBandBrush,
    val fadeHeight: Float,
) : ShaderBrush() {
    override fun createShader(size: Size): Shader {
        val fadeStart = (size.height - fadeHeight).coerceAtLeast(0f)
        return band.createBandShader(size, fadeStart, fadeHeight)
    }
}

internal data class GlassTopAppBarContext(
    val backdrop: Backdrop?,
    val buttonBackdrop: Backdrop?,
    val material: GlassMaterial,
    val underlayMaterial: GlassMaterial?,
    val buttonUnderlayMaterial: GlassMaterial?,
    val floating: Boolean,
    val alpha: Float,
    val materialProgress: State<Float>,
    val keepMaterial: Boolean,
    val style: GlassStyle,
    val size: Dp,
    val shape: GlassShape,
    val fill: Color,
    val stroke: EdgeStroke?,
    val shadow: GlassShadow?,
    val onButtonBackdropConsumerChange: ((Int) -> Unit)? = null,
)

internal val LocalGlassTopAppBarContext = staticCompositionLocalOf<GlassTopAppBarContext?> { null }

/**
 * Top app bar whose material visibility follows [ScrollBehavior].
 * Use the overload with [isContentScrolled] when the page can report its exact overlap state.
 *
 * @param title Compact title, centered when the bar collapses.
 * @param backdrop Background sampled by the buttons. `null` uses [fill].
 * @param modifier Modifier applied to the bar.
 * @param largeTitle Large title shown before content scrolls. Defaults to [title].
 * @param expandable Whether the large title can expand. False keeps the compact title visible.
 * @param subtitle Optional subtitle below the title.
 * @param titleBlurRadius Maximum blur radius applied to titles during collapse/expand transitions.
 * @param scrollBehavior Behavior driving collapse and material visibility from actual content scroll.
 *   Overrides band/shadow progress; pair with [isContentScrolled] for programmatic scrolling.
 * @param style Glass style forwarded to the renderer.
 * @param alpha Opacity multiplier for button pills.
 * @param buttonShape Button-pill silhouette.
 * @param buttonSize Button-pill diameter.
 * @param buttonShadow Shadow beneath button pills; `null` disables it.
 * @param fill Fallback button fill when glass rendering support is unavailable.
 * @param stroke Optional bloom stroke on button pills.
 * @param defaultWindowInsetsPadding Whether to apply horizontal display-cutout and navigation-bar insets.
 * @param contentModifier Modifier for the foreground bar; the background band remains stationary.
 * @param progressiveBlur Draw a progressive background and let buttons sample that rendered scene.
 *   Requires a supported, non-null [backdrop]. The background excludes buttons and other bar content.
 * @param material Button material, applied over the rendered progressive band when enabled.
 * @param backgroundAlpha Draw-phase opacity multiplier for the background band.
 * @param titleAlpha Draw-phase opacity for title containers.
 * @param compact Use the pinned small-title layout without an expandable title region.
 * @param navigationIcon Leading control slot. Use [GlassIconButton] for a glass button.
 * @param actions Trailing control slot. Use [GlassIconButton] for glass buttons.
 * @param bottomContent Content pinned below the title inside the bar.
 * @param expandedContent Optional custom title region that collapses above [bottomContent] in compact layout.
 * @param showTitleWhileExpanded Keep the compact title visible during contextual actions.
 */
@Composable
fun GlassTopAppBar(
    title: String,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    progressiveBlur: Boolean = false,
    backdrop: Backdrop? = null,
    largeTitle: String = title,
    expandable: Boolean = true,
    subtitle: String = "",
    subtitleColor: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    scrollBehavior: ScrollBehavior? = null,
    bandBrush: Brush = GlassTopAppBarDefaults.bandBrush(MiuixTheme.colorScheme.surface),
    bandOverhang: Dp = GlassTopAppBarDefaults.BandOverhang,
    titleBlurRadius: Dp = GlassTopAppBarDefaults.TitleBlurRadius,
    style: GlassStyle = GlassDefaults.Style,
    material: GlassMaterial = GlassTopAppBarDefaults.buttonMaterial(),
    alpha: Float = 1f,
    buttonSize: Dp = GlassTopAppBarDefaults.ButtonSize,
    buttonShape: GlassShape = GlassShape(buttonSize / 2),
    fill: Color = GlassTopAppBarDefaults.buttonFill(),
    stroke: EdgeStroke? = GlassTopAppBarDefaults.buttonStroke(),
    buttonShadow: GlassShadow? = GlassShadows.Regular,
    defaultWindowInsetsPadding: Boolean = true,
    titleAlpha: () -> Float = { 1f },
    backgroundAlpha: () -> Float = { 1f },
    centerObstructionStart: Dp = Dp.Unspecified,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    compact: Boolean = false,
    expandedContent: (@Composable () -> Unit)? = null,
    showTitleWhileExpanded: Boolean = false,
) {
    val isContentScrolled by remember(scrollBehavior) {
        derivedStateOf {
            scrollBehavior?.state?.let { it.contentOffset < -1f || it.overscrollOffset < -1f } ?: true
        }
    }
    GlassTopAppBar(
        title = title,
        isContentScrolled = isContentScrolled,
        compact = compact,
        expandedContent = expandedContent,
        showTitleWhileExpanded = showTitleWhileExpanded,
        modifier = modifier,
        progressiveBlur = progressiveBlur,
        backdrop = backdrop,
        largeTitle = largeTitle,
        expandable = expandable,
        subtitle = subtitle,
        subtitleColor = subtitleColor,
        scrollBehavior = scrollBehavior,
        bandBrush = bandBrush,
        bandOverhang = bandOverhang,
        titleBlurRadius = titleBlurRadius,
        style = style,
        material = material,
        alpha = alpha,
        buttonSize = buttonSize,
        buttonShape = buttonShape,
        fill = fill,
        stroke = stroke,
        buttonShadow = buttonShadow,
        defaultWindowInsetsPadding = defaultWindowInsetsPadding,
        contentModifier = contentModifier,
        titleAlpha = titleAlpha,
        backgroundAlpha = backgroundAlpha,
        centerObstructionStart = centerObstructionStart,
        navigationIcon = navigationIcon,
        actions = actions,
        bottomContent = bottomContent,
    )
}

/**
 * A glass top bar with an explicit page-overlap state.
 *
 * @param title Compact title.
 * @param isContentScrolled Whether page content has left its resting position. For a lazy list,
 *   pass `listState.canScrollBackward`.
 */
@Composable
fun GlassTopAppBar(
    title: String,
    isContentScrolled: Boolean,
    modifier: Modifier = Modifier,
    contentModifier: Modifier = Modifier,
    backgroundModifier: Modifier = Modifier,
    progressiveBlur: Boolean = false,
    backdrop: Backdrop? = null,
    largeTitle: String = title,
    expandable: Boolean = true,
    subtitle: String = "",
    subtitleColor: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    scrollBehavior: ScrollBehavior? = null,
    bandBrush: Brush = GlassTopAppBarDefaults.bandBrush(MiuixTheme.colorScheme.surface),
    bandOverhang: Dp = GlassTopAppBarDefaults.BandOverhang,
    titleBlurRadius: Dp = GlassTopAppBarDefaults.TitleBlurRadius,
    style: GlassStyle = GlassDefaults.Style,
    material: GlassMaterial = GlassTopAppBarDefaults.buttonMaterial(),
    alpha: Float = 1f,
    buttonSize: Dp = GlassTopAppBarDefaults.ButtonSize,
    buttonShape: GlassShape = GlassShape(buttonSize / 2),
    fill: Color = GlassTopAppBarDefaults.buttonFill(),
    stroke: EdgeStroke? = GlassTopAppBarDefaults.buttonStroke(),
    buttonShadow: GlassShadow? = GlassShadows.Regular,
    defaultWindowInsetsPadding: Boolean = true,
    titleAlpha: () -> Float = { 1f },
    backgroundAlpha: () -> Float = { 1f },
    centerObstructionStart: Dp = Dp.Unspecified,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    bottomContent: @Composable () -> Unit = {},
    compact: Boolean = false,
    expandedContent: (@Composable () -> Unit)? = null,
    showTitleWhileExpanded: Boolean = false,
    compactTitleStartProgress: () -> Float = { 0f },
    compactTitleObstructionStart: (() -> Dp)? = null,
) {
    val floating by remember(isContentScrolled, scrollBehavior) {
        derivedStateOf { isContentScrolled || (scrollBehavior?.state?.overscrollOffset ?: 0f) < -1f }
    }
    val transition = updateTransition(floating, label = "glassTopBarFloat")
    val maskProgress = transition.animateFloat(
        transitionSpec = { OfficialGlassMotion.headerBandFade() },
        label = "glassTopBarMask",
    ) { if (it) 1f else 0f }
    val useCollapseProgress = expandable && scrollBehavior != null
    val bandProgress: () -> Float = remember(useCollapseProgress, scrollBehavior, maskProgress) {
        if (useCollapseProgress) {
            { scrollBehavior.state.collapsedFraction.coerceIn(0f, 1f) }
        } else {
            { maskProgress.value }
        }
    }
    val materialProgress = transition.animateFloat(
        transitionSpec = { OfficialGlassMotion.topBarButtonFloat() },
        label = "glassTopBarMaterial",
    ) { if (it) 1f else 0f }
    val keepMaterial by remember(floating, materialProgress) {
        derivedStateOf { floating || materialProgress.value > 0f }
    }
    val rawBackdrop = backdrop?.takeIf { isRuntimeShaderSupported() }
    val underlayMaterial = GlassTopAppBarDefaults.actionBarUnderlayMaterial().takeIf { rawBackdrop != null }
    var backgroundCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var buttonBackdropConsumers by remember { mutableIntStateOf(0) }
    val hasButtonBackdropConsumers = buttonBackdropConsumers > 0
    val onButtonBackdropConsumerChange: (Int) -> Unit = remember {
        { delta -> buttonBackdropConsumers = (buttonBackdropConsumers + delta).coerceAtLeast(0) }
    }
    val progressiveBackdrop = if (progressiveBlur && rawBackdrop != null) {
        rememberLayerBackdrop(onDrawUnderlay = {
            val coordinates = backgroundCoordinates?.takeIf { it.isAttached }
            with(rawBackdrop) { drawBackdrop(this@rememberLayerBackdrop, coordinates) }
        })
    } else {
        null
    }
    val buttonUnderlay = underlayMaterial.takeIf { progressiveBackdrop == null }
    val resolvedMaterial = remember(material, buttonUnderlay) { material.withUnderlayBlur(buttonUnderlay) }

    val measurements = remember { GlassTopAppBarMeasurements() }
    val measuredBottomContent: @Composable () -> Unit = {
        Box(Modifier.layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            measurements.bottomContentHeight = placeable.height
            layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        }) { bottomContent() }
    }
    GlassTopAppBarLayout(
        useCollapseProgress = useCollapseProgress,
        scrollBehavior = scrollBehavior,
        modifier = modifier,
        progressiveBlur = progressiveBackdrop != null && rawBackdrop != null,
        measurements = measurements,
        gradientOverhang = when {
            progressiveBackdrop != null -> maxOf(bandOverhang, OfficialTopAppBarDefaults.ProgressiveBlurOverhang)
            bandBrush is TopAppBarBandBrush -> bandOverhang
            else -> 0.dp
        },
    ) {
        if (progressiveBackdrop != null && rawBackdrop != null) {
            val surfaceColor = MiuixTheme.colorScheme.surface
            val startFraction = measurements.progressiveStartFraction
            val gradient = remember(startFraction) {
                if (startFraction == 0f) ProgressiveBlur.Top else ProgressiveBlur.Top.copy(startFraction = startFraction)
            }
            val scrimBrush = remember(surfaceColor) {
                Brush.verticalGradient(
                    0f to surfaceColor.copy(alpha = 0.56f),
                    0.25f to surfaceColor.copy(alpha = 0.48f),
                    0.5f to surfaceColor.copy(alpha = 0.34f),
                    0.75f to surfaceColor.copy(alpha = 0.16f),
                    0.9f to surfaceColor.copy(alpha = 0.05f),
                    1f to Color.Transparent,
                )
            }
            val currentBgAlpha by rememberUpdatedState(backgroundAlpha)
            val bandActive by remember(bandProgress) {
                derivedStateOf { bandProgress() * currentBgAlpha().coerceIn(0f, 1f) > 0.001f }
            }
            val backdropCaptureModifier = if (hasButtonBackdropConsumers && (keepMaterial || bandActive)) {
                Modifier
                    .onGloballyPositioned { backgroundCoordinates = it }
                    .layerBackdrop(progressiveBackdrop)
            } else {
                Modifier
            }
            Box(
                modifier = backdropCaptureModifier
                    .then(backgroundModifier)
                    .graphicsLayer {
                        this.alpha = bandProgress() * backgroundAlpha().coerceIn(0f, 1f)
                    }
                    .progressiveTextureBlurBand(
                        backdrop = rawBackdrop,
                        shape = RectangleShape,
                        gradient = gradient,
                        blurRadius = GlassTopAppBarDefaults.ProgressiveBlurRadius.value,
                        enabled = bandActive,
                    )
                    .drawWithContent {
                        drawContent()
                        if (bandActive) {
                            drawRect(brush = scrimBrush)
                        }
                    },
            )
        } else {
            val overhangPx = with(LocalDensity.current) { bandOverhang.roundToPx().coerceAtLeast(0).toFloat() }
            val density = LocalDensity.current
            val fadeBrush = remember(bandBrush, bandOverhang, density) {
                GlassTopAppBarDefaults.fadeBandBrush(bandBrush, bandOverhang, density)
            }
            Box(
                modifier = backgroundModifier
                    .graphicsLayer {
                        this.alpha = bandProgress() * backgroundAlpha().coerceIn(0f, 1f)
                        transformOrigin = TransformOrigin(0.5f, 0f)
                        scaleY = if (bandBrush !is TopAppBarBandBrush && size.height > 0f) (size.height + overhangPx) / size.height else 1f
                    }
                    .then(
                        if (fadeBrush != null) {
                            Modifier.drawBehind {
                                drawRect(fadeBrush, size = size)
                            }
                        } else {
                            Modifier.background(bandBrush)
                        },
                    ),
            )
        }
        // The app-owned header keeps its layout while sharing the official button context.
        // Give its controls the same shared surface state the official top bar provides.
        val officialUnderlay = OfficialTopAppBarDefaults.actionBarUnderlayMaterial().takeIf { rawBackdrop != null }
        val officialButtonUnderlay = officialUnderlay.takeIf { progressiveBackdrop == null }
        val officialMaterial = OfficialTopAppBarDefaults.buttonMaterial()
        val officialStroke = OfficialTopAppBarDefaults.buttonStroke().takeIf { stroke != null }
        val consumerChangeCallback = onButtonBackdropConsumerChange.takeIf { progressiveBackdrop != null }
        val officialContext = remember(
            rawBackdrop, progressiveBackdrop, officialMaterial, officialUnderlay, officialButtonUnderlay,
            floating, alpha, materialProgress, keepMaterial, buttonSize, buttonShape, fill, officialStroke, buttonShadow,
            consumerChangeCallback,
        ) {
            OfficialTopAppBarContext(
                backdrop = rawBackdrop,
                buttonBackdrop = progressiveBackdrop ?: rawBackdrop,
                material = officialMaterial.withUnderlayBlur(officialButtonUnderlay),
                underlayMaterial = officialUnderlay,
                buttonUnderlayMaterial = officialButtonUnderlay,
                floating = floating,
                alpha = alpha,
                materialProgress = materialProgress,
                keepMaterial = keepMaterial,
                style = GlassDefaults.Style,
                size = buttonSize,
                shape = buttonShape,
                fill = fill,
                stroke = officialStroke,
                shadow = buttonShadow,
                onButtonBackdropConsumerChange = consumerChangeCallback,
            )
        }
        CompositionLocalProvider(
            LocalOfficialTopAppBarContext provides officialContext,
            LocalGlassTopAppBarContext provides GlassTopAppBarContext(
                backdrop = rawBackdrop,
                buttonBackdrop = progressiveBackdrop ?: rawBackdrop,
                material = resolvedMaterial,
                underlayMaterial = underlayMaterial,
                buttonUnderlayMaterial = buttonUnderlay,
                floating = floating,
                alpha = alpha,
                materialProgress = materialProgress,
                keepMaterial = keepMaterial,
                style = style,
                size = buttonSize,
                shape = buttonShape,
                fill = fill,
                stroke = stroke,
                shadow = buttonShadow,
                onButtonBackdropConsumerChange = consumerChangeCallback,
            ),
        ) {
            if (compact && expandedContent != null) {
                GlassCompactTopAppBar(
                    title = title, modifier = contentModifier,
                    titleColor = MiuixTheme.colorScheme.onSurface,
                    titleAlpha = titleAlpha,
                    subtitle = subtitle, scrollBehavior = scrollBehavior,
                    subtitleColor = subtitleColor,
                    defaultWindowInsetsPadding = defaultWindowInsetsPadding,
                    navigationIcon = navigationIcon, actions = actions, bottomContent = measuredBottomContent,
                    expandedContent = expandedContent,
                    showTitleWhileExpanded = showTitleWhileExpanded,
                    titleBlurRadius = titleBlurRadius,
                    titleObstructionStart = compactTitleObstructionStart ?: { centerObstructionStart },
                    titleStartProgress = compactTitleStartProgress,
                )
            } else BlurTopAppBar(
                title = title,
                modifier = contentModifier,
                titleAlpha = titleAlpha,
                largeTitle = largeTitle,
                expandable = expandable && !compact,
                titleBlurRadius = titleBlurRadius,
                subtitle = subtitle,
                subtitleColor = subtitleColor,
                color = Color.Transparent,
                scrollBehavior = scrollBehavior,
                defaultWindowInsetsPadding = defaultWindowInsetsPadding,
                navigationIconPadding = GlassTopAppBarDefaults.HorizontalPadding,
                actionIconPadding = GlassTopAppBarDefaults.HorizontalPadding,
                centerObstructionStart = centerObstructionStart,
                navigationIcon = navigationIcon,
                actions = actions,
                bottomContent = measuredBottomContent,
            )
        }
    }
}

private class GlassTopAppBarMeasurements {
    var bottomContentHeight: Int = 0
    var progressiveStartFraction by mutableFloatStateOf(0f)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GlassTopAppBarLayout(
    useCollapseProgress: Boolean,
    scrollBehavior: ScrollBehavior?,
    progressiveBlur: Boolean,
    measurements: GlassTopAppBarMeasurements,
    gradientOverhang: Dp,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val topInsets = WindowInsets.systemBars
    Layout(content = content, modifier = modifier) { measurables, constraints ->
        // Measure the foreground first: its bottom slot and the band share this measure pass.
        val foreground = measurables[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val width = constraints.constrainWidth(foreground.width)
        val height = constraints.constrainHeight(foreground.height)
        val bandHeight = if (progressiveBlur) {
            GlassTopAppBarDefaults.progressiveBandHeight(
                foregroundHeight = height,
                bottomContentHeight = measurements.bottomContentHeight,
                topInset = topInsets.getTop(this),
                overhang = gradientOverhang,
                scrollBehavior = scrollBehavior.takeIf { useCollapseProgress },
                density = this,
            )
        } else {
            height + gradientOverhang.roundToPx().coerceAtLeast(0)
        }
        measurements.progressiveStartFraction = if (progressiveBlur && bandHeight > 0) {
            (measurements.bottomContentHeight.toFloat() / bandHeight).coerceIn(0f, 0.95f)
        } else 0f
        val background = measurables[0].measure(Constraints.fixed(width, bandHeight))
        layout(width, height) {
            background.placeRelative(0, 0)
            foreground.placeRelative(0, 0)
        }
    }
}

@Composable
internal fun BlurTopAppBar(
    title: String,
    titleBlurRadius: Dp,
    modifier: Modifier = Modifier,
    expandable: Boolean = true,
    color: Color = MiuixTheme.colorScheme.surface,
    titleColor: Color = MiuixTheme.colorScheme.onSurface,
    largeTitle: String = title,
    largeTitleColor: Color = MiuixTheme.colorScheme.onSurface,
    subtitle: String = "",
    subtitleColor: Color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    scrollBehavior: ScrollBehavior? = null,
    defaultWindowInsetsPadding: Boolean = true,
    titlePadding: Dp = TopAppBarDefaults.TitlePadding,
    navigationIconPadding: Dp = TopAppBarDefaults.NavigationIconPadding,
    actionIconPadding: Dp = TopAppBarDefaults.ActionIconPadding,
    titleAlpha: () -> Float = { 1f },
    centerObstructionStart: Dp = Dp.Unspecified,
    bottomContent: @Composable () -> Unit = {},
) {
    val actionsRow =
        @Composable {
            Row(
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
                content = actions,
            )
        }

    TopAppBarLayout(
        title = title,
        titleAlpha = titleAlpha,
        expandable = expandable,
        color = color,
        titleColor = titleColor,
        largeTitle = largeTitle,
        largeTitleColor = largeTitleColor,
        titleBlurRadius = titleBlurRadius,
        subtitle = subtitle,
        subtitleColor = subtitleColor,
        navigationIcon = navigationIcon,
        actions = actionsRow,
        titlePadding = titlePadding,
        navigationIconPadding = navigationIconPadding,
        actionIconPadding = actionIconPadding,
        scrollBehavior = scrollBehavior,
        modifier = modifier,
        defaultWindowInsetsPadding = defaultWindowInsetsPadding,
        centerObstructionStart = centerObstructionStart,
        bottomContent = bottomContent,
    )
}
