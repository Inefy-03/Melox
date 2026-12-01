package com.melox.player.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.melox.player.R
import com.melox.player.ui.component.AppNameTitle
import com.melox.player.ui.component.effect.AboutEffectBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.blur.*
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.NextForward
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.PI

private val WelcomeMarkSize = 120.dp
private val WelcomeButtonSize = 70.dp

@Composable
internal fun WelcomeScreen(
    dark: Boolean,
    modifier: Modifier = Modifier,
    homeRoute: NavKey,
    leaving: Boolean,
    canEnter: Boolean,
    onEnter: () -> Unit,
) {
    val animate = remember { ValueAnimator.areAnimatorsEnabled() }
    val mark = remember { Animatable(if (animate) 0f else 1f) }
    val title = remember { Animatable(if (animate) 0f else 1f) }
    val action = remember { Animatable(if (animate) 0f else 1f) }
    val light = remember { Animatable(if (animate) 0f else 1f) }
    var pageOrigin by remember { mutableStateOf(Offset.Zero) }
    var markCenter by remember { mutableStateOf(Offset.Unspecified) }
    LaunchedEffect(animate) {
        if (!animate) return@LaunchedEffect
        launch { light.animateTo(1f, tween(900)) }
        launch {
            delay(350)
            mark.animateTo(1f, welcomeSpring(1.5f))
        }
        launch {
            delay(1150)
            title.animateTo(1f, welcomeSpring(1.5f))
        }
        launch {
            delay(2150)
            action.animateTo(1f, welcomeSpring(1.2f))
        }
    }
    val scheme = MiuixTheme.colorScheme
    val capture = if (remember { isRuntimeShaderSupported() }) rememberLayerBackdrop() else null
    val titleBlend = remember(dark) {
        if (dark) {
            listOf(
                BlendColorEntry(Color(0xE6A1A1A1), BlurBlendMode.ColorDodge),
                BlendColorEntry(Color(0x4DE6E6E6), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xFF1AF500), BlurBlendMode.Lab),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0xCC4A4A4A), BlurBlendMode.ColorBurn),
                BlendColorEntry(Color(0xFF4F4F4F), BlurBlendMode.LinearLight),
                BlendColorEntry(Color(0xFF1AF200), BlurBlendMode.Lab),
            )
        }
    }
    val continueLabel = stringResource(R.string.welcome_continue)
    Box(
        modifier.fillMaxSize()
            .onGloballyPositioned { pageOrigin = it.positionInRoot() }
            .background(scheme.background),
    ) {
        AboutEffectBackground(
            modifier = Modifier.matchParentSize(),
            backgroundModifier = capture?.let { Modifier.layerBackdrop(it) } ?: Modifier,
            alpha = { light.value },
        ) { }
        WelcomeGlow(
            dark = dark,
            animate = animate,
            centerY = { if (markCenter.isSpecified) markCenter.y - pageOrigin.y else null },
            alpha = { light.value },
        )

        Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
            Spacer(Modifier.weight(30f))
            Box(
                modifier = Modifier.size(WelcomeMarkSize)
                    .onGloballyPositioned {
                        markCenter = it.positionInRoot() + Offset(it.size.width / 2f, it.size.height / 2f)
                    }
                    .blur(12.dp * (1f - mark.value), BlurredEdgeTreatment.Unbounded),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher_monochrome),
                    contentDescription = null,
                    modifier = Modifier.requiredSize(200.dp).then(
                        capture?.let {
                            Modifier.textureBlur(
                                backdrop = it,
                                shape = RoundedCornerShape(24.dp),
                                blurRadius = 200f,
                                noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                colors = BlurColors(blendColors = titleBlend),
                                contentBlendMode = BlendMode.DstIn,
                            )
                        } ?: Modifier,
                    ),
                )
            }
            Box(Modifier.weight(40f).fillMaxWidth()) {
                AppNameTitle(
                    modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp)
                        .welcomeEntrance({ title.value }, 8.dp, 16.dp, fadeRate = 1.15f)
                        .then(
                            capture?.let {
                                Modifier.textureBlur(
                                    backdrop = it,
                                    shape = RoundedCornerShape(16.dp),
                                    blurRadius = 150f,
                                    noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                    colors = BlurColors(blendColors = titleBlend),
                                    contentBlendMode = BlendMode.DstIn,
                                )
                            } ?: Modifier,
                        ),
                    color = scheme.onBackground,
                )
                val disc = if (dark) Color(0xFF494167) else Color(0xFF9B86EA)
                Card(
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .welcomeEntrance({ action.value }, 18.dp, 4.dp)
                        .padding(4.5.dp)
                        .size(WelcomeButtonSize)
                        .navTransitionSource(
                            route = homeRoute,
                            cornerRadius = 0.dp,
                            containerColor = disc,
                            shape = CircleShape,
                            sourceKey = "welcome-continue",
                        )
                        .clip(CircleShape)
                        .semantics {
                            contentDescription = continueLabel
                            role = Role.Button
                        },
                    cornerRadius = 0.dp,
                    colors = CardDefaults.defaultColors(
                        color = if (!dark && capture != null) Color.Transparent else disc,
                    ),
                    onClick = onEnter.takeIf { action.value >= 0.95f && canEnter && !leaving },
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (!dark && capture != null) {
                            Box(
                                Modifier.matchParentSize()
                                    .textureBlur(
                                        backdrop = capture,
                                        shape = CircleShape,
                                        blurRadius = 50f,
                                        noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                        colors = BlurColors(
                                            blendColors = listOf(
                                                BlendColorEntry(Color(0xFF2E2E2E), BlurBlendMode.LinearLight),
                                                BlendColorEntry(Color(0xFF1AF200), BlurBlendMode.Lab),
                                            ),
                                        ),
                                        contentBlendMode = BlendMode.DstIn,
                                    )
                                    .background(Color.White),
                            )
                        }
                        Icon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.NextForward),
                            contentDescription = null,
                            modifier = Modifier.size(36.dp),
                            tint = Color.White,
                        )
                    }
                }
            }
            Spacer(Modifier.weight(20f))
        }
    }
}

private fun welcomeSpring(response: Float) = spring<Float>(
    dampingRatio = 1f,
    stiffness = (2f * PI.toFloat() / response).let { it * it },
)

private fun Modifier.welcomeEntrance(
    progress: () -> Float,
    rise: Dp,
    blur: Dp,
    fadeRate: Float = 1f,
) = graphicsLayer {
    val fraction = progress()
    alpha = (fraction * fadeRate).coerceIn(0f, 1f)
    translationY = rise.toPx() * (1f - fraction)

    // The fade composites into a layer; reserve room for the blur outside the content bounds.
    if (fraction < 1f) {
        val margin = blur * 3f
        outsets = LayerOutsets(left = margin, top = margin, right = margin, bottom = margin)
        val radius = blur.toPx() * (1f - fraction)
        renderEffect = BlurEffect(radius, radius, TileMode.Decal)
    } else {
        outsets = LayerOutsets.Zero
        renderEffect = null
    }
}
