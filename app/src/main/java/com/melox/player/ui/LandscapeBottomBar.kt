package com.melox.player.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.computedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melox.player.R
import com.melox.player.ui.component.BottomSearchAction
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationItem
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassPressScale
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.*
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.MiuixTheme

/**
 * 手机横屏底栏：左下角导航胶囊，右下角 mini 播放器 + 搜索钮。
 *
 * 移植自 MGAide 的 `MgLandscapeBottomBar`，材质 / 描边 / 投影 / 动画规格一律取自 miuix 0.9.5-rc06：
 *
 * ## 对齐策略
 *
 * 让每个控件在源头声明自己的视觉底边，外层只做两件事：
 *
 * 1. **统一纵向基准**：三块贴外层 `Row` 的同一条底边（`verticalAlignment = Alignment.Bottom`），
 *    底边位置只由 `padding(bottom = navBarInset + LandscapeSeat)` 决定；
 *    左胶囊 `weight(1f, fill = false)`，空间不足时收窄省略文字而不是与右组重叠。
 *    水平方向不消费 `safeDrawing` / `displayCutout` 等 insets，两侧统一用
 *    [LandscapeBottomBarHorizontalPadding]，避免挖孔 / 刘海只挤占一侧导致左右边距不对称。
 * 2. **控件自报告内容底边**：
 *    · 左侧胶囊 [LandscapeGlassBar] 高度恒等于 `GlassNavigationBarDefaults.Height`，
 *      胶囊底边 = 布局底边；
 *    · mini 播放器传 `MiniPlayerChrome.cardBottomAligned = true` —— 卡片贴容器底边，
 *      不再留 `FLOATING_MINI_PLAYER_BOTTOM_PADDING` 的悬浮空隙；
 *    · 搜索钮本身 54dp 无内部留白，无需处理。
 * 3. **缩放不改布局**：用 [ScaledByDensity]（改 `LocalDensity`）而不是 `graphicsLayer`，
 *    布局尺寸 == 视觉尺寸，miuix `LayerBackdrop` 的采样坐标才不会错位。
 *
 * 改这个文件时禁止引入任何形如 `offset(y = 具体 dp)` 的对齐补偿；
 * 需要调整整体离屏间距就调 [LandscapeSeat]（设计值，不是补偿值）。
 */
@Composable
internal fun LandscapeBottomBar(
    items: List<NavigationItem>,
    selectedIndex: Int,
    onItemSelect: (Int) -> Unit,
    miniPlayer: @Composable (Modifier) -> Unit,
    searchAction: BottomSearchAction?,
    showSearch: Boolean,
    backdrop: LayerBackdrop?,
    modifier: Modifier = Modifier,
    /** 三块共用的缩放比（只影响绘制）。 */
    contentScale: Float = LandscapeContentScale,
    /** 左下角导航胶囊的宽度上限（缩放前的设计值），实际宽度由文案决定。 */
    barMaxWidth: Dp = LandscapeBarMaxWidth,
    /** 右下角 mini 播放器的宽度（缩放前）。 */
    miniWidth: Dp = 300.dp,
    /**
     * 播放页展开时导航胶囊与搜索钮的下移量（px）。
     *
     * 只作用于胶囊与搜索钮：mini 播放器由共享元素过渡自行驱动（它的布局边界会回报给
     * `PlayerSheetTransition`，不能被额外位移污染）。用 layout offset 而不是 graphicsLayer，
     * 保证 miuix `LayerBackdrop` 的采样坐标始终与视觉位置一致。
     */
    navigationOffset: () -> Float = { 0f },
    /**
     * 退场驱动：左右两块各自以自身底边中心为锚点缩小 + 模糊 + 淡出。
     * 常态下 dockFadeBlur 直接 drawContent，玻璃材质照常实时采样；
     * 只有动画期间才录离屏图层。
     */
    dockProgress: () -> Float = { 0f },
    dockBlurPx: () -> Float = { 0f },
    dockScale: () -> Float = { 1f },
) {
    if (items.isEmpty()) return
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val searchDescription = searchAction?.label?.value.orEmpty().ifEmpty { stringResource(R.string.search_hint) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            // 横屏底栏不避让异形屏（刘海/挖孔）与系统栏：左右统一用真实屏幕边距，
            // 避免 cutout inset 只加在一侧导致两侧距离屏幕边缘不一致。
            .padding(
                start = LandscapeBottomBarHorizontalPadding,
                end = LandscapeBottomBarHorizontalPadding,
                bottom = navBarInset + LandscapeSeat,
            ),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Bottom,
    ) {
        // ── 左下角：导航胶囊 ──
        Box(
            modifier = Modifier
                .weight(1f, fill = false)
                .dockFadeBlur(dockProgress, dockBlurPx, dockScale, originY = 1f),
        ) {
            ScaledByDensity(scale = contentScale) {
                LandscapeGlassBar(
                    items = items,
                    selectedIndex = selectedIndex,
                    onItemSelect = onItemSelect,
                    backdrop = backdrop,
                    maxWidth = barMaxWidth,
                    modifier = Modifier.offset { IntOffset(0, navigationOffset().roundToInt()) },
                )
            }
        }

        // ── 右下角：mini + 搜索，整组贴右下角 ──
        Box(
            modifier = Modifier
                .dockFadeBlur(dockProgress, dockBlurPx, dockScale, originY = 1f),
        ) {
            ScaledByDensity(scale = contentScale) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(LandscapeClusterSpacing),
                ) {
                    miniPlayer(Modifier.width(miniWidth))
                    if (showSearch) {
                        Box(modifier = Modifier.offset { IntOffset(0, navigationOffset().roundToInt()) }) {
                            SearchRoundButton(
                                backdrop = backdrop,
                                onClick = {
                                    searchAction?.let { action ->
                                        if (action.enabled.value) action.onClick.value()
                                    }
                                },
                                contentDescription = searchDescription,
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * 横屏导航胶囊：图标在左、文字在右，整条宽度跟随内容。
 *
 * 逐条对齐 `GlassNavigationBar` 的源码（miuix 0.9.5-rc06），只在两处不同：
 *  ① 每格内容 `Column` → `Row`（图标在左、文字在右）；
 *  ② 每格 `weight(1f)`（等宽）→ `wrapContentWidth`（宽度跟随文案）。
 * 材质 / 描边 / 投影 / 指示块取色 / 全部动画规格一律取自 miuix：
 *  · 双 edge 弹簧（`edgeSpring`）—— 移动时胶囊会被拉长再回缩；
 *  · 按下即预览、松手才提交 onSelect、拖动跟随；
 *  · 按下时指示块填色淡入 + 按压缩放（`glassPressScale`）；
 *  · 图标/文字颜色走 `navContent()` 曲线淡变，按下整格 alpha 降到 `PressedAlpha`。
 *
 * 每格宽度不等宽，所以「哪一格在哪个 x 区间」必须实测（itemBounds），
 * 用 `localBoundingBoxOf` 换算到胶囊自身坐标系（中间隔 padding 节点也不受影响）。
 */
@Composable
private fun LandscapeGlassBar(
    items: List<NavigationItem>,
    selectedIndex: Int,
    onItemSelect: (Int) -> Unit,
    backdrop: LayerBackdrop?,
    maxWidth: Dp,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val height = GlassNavigationBarDefaults.Height
    val corner = height / 2
    val selectedIndex = selectedIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    // 低版本 / 关闭模糊时走同一条实色路径。
    val useGlass = backdrop != null && isRuntimeShaderSupported()

    // 指示块比每格边界两侧各外扩这么多，原因见归位 effect 处。
    val overhang = with(density) { GlassNavigationBarDefaults.IndicatorOverhang.toPx() }

    // ── 每格实测边界（胶囊自身坐标系，px） ──
    val itemBounds = remember { mutableStateMapOf<Int, Rect>() }
    var barCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val itemCoords = remember { mutableStateMapOf<Int, LayoutCoordinates>() }
    var boundsGeneration by remember { mutableIntStateOf(0) }
    val barWidthPx = remember { mutableIntStateOf(0) }

    // 任一侧坐标变化 → 重新换算全部格子边界。
    LaunchedEffect(barCoords, itemCoords.size, boundsGeneration) {
        val bar = barCoords ?: return@LaunchedEffect
        itemCoords.forEach { (index, coords) ->
            itemBounds[index] = bar.localBoundingBoxOf(coords, clipBounds = false)
        }
    }

    // ── 双 edge 指示器（对齐原生 left/right 两个 Animatable） ──
    val left = remember { Animatable(0f) }
    val right = remember { Animatable(0f) }

    // 按下/拖动时预览的那一格；-1 表示没有手指在上面。
    val pressedIndexState = remember { mutableIntStateOf(-1) }
    val dragging = remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    // 松手后 selection 由调用方提交，用代数触发一次归位（对齐原生 settleGeneration）。
    var settleGeneration by remember { mutableIntStateOf(0) }

    fun animateIndicator(
        newLeft: Float,
        newRight: Float,
        leftSpring: SpringSpec<Float> = GlassMotion.edgeSpring(newLeft <= left.value),
        rightSpring: SpringSpec<Float> = GlassMotion.edgeSpring(newLeft > left.value),
    ) {
        if (left.targetValue == newLeft && right.targetValue == newRight) return
        // 共用同一个 Animatable，target 变化时保留速度 —— 连点不会顿一下。
        scope.launch { left.animateTo(newLeft, leftSpring) }
        scope.launch { right.animateTo(newRight, rightSpring) }
    }

    // 归位：选中项变化、或每格实测宽度变化（转屏/换语言/字体缩放）时重算目标。
    LaunchedEffect(selectedIndex, settleGeneration, itemBounds.size, barWidthPx.intValue) {
        if (dragging.value) return@LaunchedEffect
        val rect = itemBounds[selectedIndex] ?: return@LaunchedEffect
        // 原生公式：首格左缘 = ContentPaddingHorizontal - IndicatorOverhang，与上下留白一致。
        val targetLeft = rect.left - overhang
        val targetRight = rect.right + overhang
        if (right.value <= left.value) {
            // 首帧：直接就位，不要从 0 滑过来。
            left.snapTo(targetLeft)
            right.snapTo(targetRight)
        } else {
            animateIndicator(targetLeft, targetRight)
        }
    }

    val chipPressed by remember { computedStateOf { pressedIndexState.intValue >= 0 } }
    // 指示块左右位置已含 overhang（见归位 effect），取色与竖屏底栏同源。
    val indicatorColor = GlassNavigationBarDefaults.indicatorColor()
    val indicatorPressedColor = GlassNavigationBarDefaults.indicatorPressedColor()
    val selectedColor = if (MiuixTheme.isDynamicColor) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onBackground
    }
    val unselectedColor = MiuixTheme.colorScheme.onBackground
    // 关闭高级材质 / 无运行时着色器时的实色：全 App 统一口径（surfaceContainer）。
    val surfaceFallback = MiuixTheme.colorScheme.surfaceContainer

    // 文字尺寸对齐原生：字体缩放 ≥1.6 时换 LargeLabelSize。
    val fontScale = density.fontScale
    val labelSize = if (fontScale >= 1.6f) {
        with(density) { GlassNavigationBarDefaults.LargeLabelSize.toSp() }
    } else {
        LandscapeBarLabelSize
    }

    Box(
        modifier = modifier
            .wrapContentWidth()
            .widthIn(max = maxWidth)
            .height(height)
            .onSizeChanged { barWidthPx.intValue = it.width }
            // 采集胶囊自身的坐标系 —— 每格边界要换算到这里。
            .onGloballyPositioned { barCoords = it }
            .then(
                if (useGlass) {
                    Modifier.glassPanel(
                        backdrop = backdrop!!,
                        shape = GlassShape(corner),
                        style = GlassDefaults.style(
                            isDark = MiuixTheme.colorScheme.background.luminance() < 0.5f,
                        ),
                        material = GlassNavigationBarDefaults.material(),
                        stroke = GlassNavigationBarDefaults.stroke(),
                        // 与竖屏底栏 / mini 播放器同档投影
                        shadow = GlassShadows.Float,
                        shading = false,
                        fallback = Modifier.squircleClip(corner).background(surfaceFallback),
                    )
                } else {
                    // 低版本 / 关闭模糊降级：实色胶囊。
                    Modifier.squircleClip(corner).background(surfaceFallback)
                },
            )
            // 拖动跟手：整条胶囊一个 pointerInput，按下即预览、松手才提交（对齐原生）。
            .pointerInput(items.size, itemBounds.size) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val bounds = items.indices.mapNotNull { itemBounds[it] }
                    if (bounds.size != items.size) return@awaitEachGesture

                    fun indexAt(x: Float): Int =
                        bounds.indexOfFirst { x >= it.left && x <= it.right }
                            .let { if (it >= 0) it else if (x < bounds.first().left) 0 else bounds.lastIndex }

                    val downX = down.position.x
                    var current = indexAt(downX)
                    pressedIndexState.intValue = current
                    dragging.value = true
                    // 按下立刻把指示块挪到该格（预览），但不调 onSelect。
                    animateIndicator(
                        bounds[current].left - overhang,
                        bounds[current].right + overhang,
                        GlassMotion.navDragFollow(),
                        GlassMotion.navDragFollow(),
                    )
                    var grabOffset = Float.NaN
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed) break
                            if (!change.pressed) {
                                if (change.changedToUp()) {
                                    // 松手才提交最终目的地 —— 取消手势不触发回调（原生行为）
                                    onItemSelect(current)
                                    change.consume()
                                }
                                break
                            }
                            val x = change.position.x
                            if (grabOffset.isNaN()) {
                                if (abs(x - downX) < viewConfiguration.touchSlop) continue
                                grabOffset = downX - (bounds[current].left - overhang)
                            }
                            // 指示块跟着手指走，边缘夹在整条胶囊内（越界时被挤压而不是溢出）
                            val travelStart = bounds.first().left - overhang
                            val travelEnd = bounds.last().right + overhang
                            val chipWidth = bounds[current].right - bounds[current].left + overhang * 2
                            val chipLeft = (x - grabOffset).coerceIn(
                                travelStart,
                                (travelEnd - chipWidth).coerceAtLeast(travelStart),
                            )
                            animateIndicator(chipLeft, chipLeft + chipWidth)
                            val next = indexAt(x)
                            if (next != current) {
                                current = next
                                pressedIndexState.intValue = next
                            }
                            change.consume()
                        }
                    } finally {
                        pressedIndexState.intValue = -1
                        dragging.value = false
                        settleGeneration++
                    }
                }
            },
    ) {
        // 指示块：位置/宽度由两条 Animatable 决定，铺满整条胶囊高度减去上下留白。
        val pressScale by animateFloatAsState(
            targetValue = if (chipPressed) {
                glassPressScale(
                    with(density) {
                        (height - GlassNavigationBarDefaults.IndicatorPaddingVertical * 2).toPx()
                    },
                    density.density,
                )
            } else {
                1f
            },
            animationSpec = if (chipPressed) GlassMotion.pressDown() else GlassMotion.pressUp(),
            label = "landscapeNavIndicatorPress",
        )
        val fill by animateColorAsState(
            targetValue = if (chipPressed) indicatorPressedColor else indicatorColor,
            animationSpec = if (chipPressed) GlassMotion.navPressEnter() else GlassMotion.navPressExit(),
            label = "landscapeNavIndicatorFill",
        )
        if (right.value > left.value) {
            Box(
                modifier = Modifier
                    .offset { IntOffset(left.value.roundToInt(), 0) }
                    .width(with(density) { (right.value - left.value).toDp() })
                    .fillMaxHeight()
                    .padding(vertical = GlassNavigationBarDefaults.IndicatorPaddingVertical)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                    }
                    .clip(CircleShape)
                    .background(fill),
            )
        }

        Row(
            modifier = Modifier
                .wrapContentWidth()
                .fillMaxHeight()
                .padding(horizontal = GlassNavigationBarDefaults.ContentPaddingHorizontal),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            items.forEachIndexed { index, item ->
                LandscapeBarItem(
                    item = item,
                    selected = index == selectedIndex,
                    pressed = pressedIndexState.intValue == index,
                    selectedColor = selectedColor,
                    unselectedColor = unselectedColor,
                    labelSize = labelSize,
                    onSelect = { onItemSelect(index) },
                    onBounds = { coords ->
                        itemCoords[index] = coords
                        boundsGeneration++
                    },
                )
            }
        }
    }
}

/**
 * 一格：图标在左、文字在右。
 *
 * 对齐原生 `GlassNavigationBarItemContent` 的动画与语义：
 *  · 颜色：`animateColorAsState` + `GlassMotion.navContent()` 淡变；
 *  · 按下：整格 alpha 降到 `GlassNavigationBarDefaults.PressedAlpha`；
 *  · 语义：`Role.Tab` + `selected` + `contentDescription`，只给 semantics + focusable，
 *    不挂 clickable（指针事件由外层拖动手势统一处理）。
 */
@Composable
private fun LandscapeBarItem(
    item: NavigationItem,
    selected: Boolean,
    pressed: Boolean,
    selectedColor: Color,
    unselectedColor: Color,
    labelSize: TextUnit,
    onSelect: () -> Unit,
    onBounds: (LayoutCoordinates) -> Unit,
) {
    val tint by animateColorAsState(
        targetValue = if (selected) selectedColor else unselectedColor,
        animationSpec = GlassMotion.navContent(),
        label = "landscapeNavTint",
    )
    val pressAlpha by animateFloatAsState(
        targetValue = if (pressed) GlassNavigationBarDefaults.PressedAlpha else 1f,
        animationSpec = GlassMotion.navContentFloat(),
        label = "landscapeNavPress",
    )

    Row(
        modifier = Modifier
            .onGloballyPositioned(onBounds)
            .fillMaxHeight()
            .graphicsLayer { alpha = pressAlpha }
            .then(
                Modifier
                    .semantics(mergeDescendants = true) {
                        role = Role.Tab
                        this.selected = selected
                        contentDescription = item.label
                        onClick {
                            onSelect()
                            true
                        }
                    }
                    .focusable(),
            )
            .padding(vertical = GlassNavigationBarDefaults.ContentPaddingVertical)
            // 每格左右内边距只决定格宽与内容留白；overhang 只作用在指示块那一侧。
            .padding(horizontal = LandscapeBarItemHorizontalPadding),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = item.icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(LandscapeBarIconSize),
        )
        Spacer(modifier = Modifier.width(LandscapeBarIconGap))
        Text(
            text = item.label,
            color = tint,
            fontSize = labelSize,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 单个 tab 的左右内边距：决定图标离胶囊边缘多远，也决定整条宽度。 */
private val LandscapeBarItemHorizontalPadding = 17.dp

/** 图标与文字之间的间距。 */
private val LandscapeBarIconGap = 6.dp

/** 横屏 tab 图标尺寸（设计值，缩放后视觉等于 miuix 标准 25dp）。 */
private val LandscapeBarIconSize = 32.dp

/** 横屏 tab 文字尺寸（缩放前的 sp，外层 [ScaledByDensity] 会一起收）。 */
private val LandscapeBarLabelSize = 13.sp

/** 横屏胶囊宽度上限（缩放前的设计值）。 */
private val LandscapeBarMaxWidth = 500.dp

/**
 * 按比例缩放一块内容，布局尺寸就是最终视觉尺寸（不用 graphicsLayer 缩回）。
 *
 * miuix 的 `LayerBackdrop.drawBackdrop()` 用 `LayoutCoordinates.localPositionOf()` 与
 * `positionInWindow()` 计算采样偏移 —— 全是布局坐标，不含 graphicsLayer 变换。
 * 在缩放容器内提供一个缩小后的 [Density]，子项内部所有 dp 都会按 density 自动换算成小像素，
 * 布局尺寸 == 最终视觉尺寸，采样坐标与视觉位置天然一致。
 */
@Composable
private fun ScaledByDensity(
    scale: Float,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val base = LocalDensity.current
    val scaled = remember(base, scale) {
        Density(
            density = base.density * scale,
            fontScale = base.fontScale,
        )
    }
    CompositionLocalProvider(LocalDensity provides scaled) {
        Box(modifier = modifier) { content() }
    }
}

@Composable
private fun SearchRoundButton(
    backdrop: LayerBackdrop?,
    onClick: () -> Unit,
    contentDescription: String,
) {
    // 关闭模糊 / 低版本（无运行时着色器）：不给采样源，GlassIconButton 内部退化为不透明填充色。
    val glassAvailable = backdrop != null && isRuntimeShaderSupported()
    GlassIconButton(
        onClick = onClick,
        backdrop = backdrop.takeIf { glassAvailable },
        size = GlassNavigationBarDefaults.Height,
        fill = if (glassAvailable) {
            GlassTopAppBarDefaults.buttonFill()
        } else {
            MiuixTheme.colorScheme.surfaceContainer
        },
        shadow = GlassShadows.Float,
    ) {
        Icon(
            imageVector = MiuixIcons.Symbol.Search.toImageVector(),
            contentDescription = contentDescription,
            tint = MiuixTheme.colorScheme.onSurface,
            modifier = Modifier.size(22.dp),
        )
    }
}

/** 右下角两块之间的布局间距（会被缩放同比例收）。 */
private val LandscapeClusterSpacing = 10.dp

/** 横屏三块共用的缩放比（单一来源）。 */
internal const val LandscapeContentScale = 0.78f

/** 整体离屏幕底缘的设计间距（导航栏 inset 之外的部分）。 */
private val LandscapeSeat = 6.dp

/** 横屏底栏左右边距（屏幕真实 dp，不随内部缩放变化；两侧恒等，不避让异形屏 / 系统栏）。 */
private val LandscapeBottomBarHorizontalPadding = 18.dp

/** 退场模糊的扩图层留边：要大于最大模糊半径，模糊才有扩散空间不被裁。 */
private val DOCK_BLUR_HALO = 56.dp

/**
 * 退场模糊（底栏 / mini 播放器共用）：模糊 + 缩放 + 淡出，全部在一个节点内完成。
 *
 * 只能有一层会建离屏层的修饰符：alpha / scale / 模糊全部交给 drawWithCache 里的
 * 同一个 GraphicsLayer（带 halo 扩画布），本节点不能再挂 graphicsLayer，
 * 否则 halo 会被 RenderNode 按节点边界裁掉。
 */
internal fun Modifier.dockFadeBlur(
    progress: () -> Float,
    blurPx: () -> Float,
    scale: () -> Float,
    originY: Float = 1f,
    originX: (nodeWidth: Int) -> Float = { 0.5f },
): Modifier = this.drawWithCache {
    val halo = DOCK_BLUR_HALO.toPx().toInt().coerceAtLeast(0)
    val nodeW = size.width.toInt()
    val nodeH = size.height.toInt()
    val layerSize = IntSize(nodeW + halo * 2, nodeH + halo * 2)
    val layer = obtainGraphicsLayer()
    onDrawWithContent {
        val p = progress()
        val blur = blurPx()
        val sc = scale()
        if (p <= 0.001f && blur <= 0.5f && sc >= 0.999f) {
            drawContent()
        } else {
            layer.record(density = this@drawWithCache, size = layerSize) {
                translate(halo.toFloat(), halo.toFloat()) { this@record.drawContent() }
            }
            layer.alpha = (1f - p).coerceIn(0f, 1f)
            if (blur > 0.5f) layer.renderEffect = BlurEffect(blur, blur, TileMode.Decal)
            layer.pivotOffset = Offset(
                halo + nodeW * originX(nodeW).coerceIn(0f, 1f),
                halo + nodeH * originY,
            )
            layer.scaleX = sc
            layer.scaleY = sc
            translate(-halo.toFloat(), -halo.toFloat()) { drawLayer(layer) }
        }
    }
}

/**
 * 搜索浮层开合的双曲线退场缓动（与 MGAide 的 `SearchModeEasing` 同一条解析解）：
 * 把 1 秒弹簧压进 400ms 的近临界阻尼曲线，起步快、末尾极轻收敛。
 */
internal val LandscapeDockEasing: Easing = run {
    val omega = 2.0 * PI / 0.75f
    val stiffness = (omega * omega).toFloat()
    val damping = (0.98f * 2.0 * omega).toFloat()
    val decay = -damping / 2f
    val frequency = sqrt(-(damping.toDouble() * damping - stiffness.toDouble() * 4)).toFloat() / 2f
    val sineCoefficient = decay / frequency
    Easing { fraction ->
        (1.0 + exp((decay * fraction).toDouble()) * (
            -cos((frequency * fraction).toDouble()) +
                sineCoefficient * sin((frequency * fraction).toDouble())
            )).toFloat()
    }
}
