package com.melox.player.ui.screen.settings

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.IntOffset
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import com.melox.player.ui.component.adjustPadding
import com.melox.player.ui.component.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.melox.player.BuildConfig
import com.melox.player.R
import com.melox.player.ui.component.AppNameTitle
import com.melox.player.ui.component.TopBarBackdrop
import com.melox.player.ui.component.effect.AboutEffectBackground
import com.melox.player.ui.component.rememberBlurBackdrop
import com.melox.player.ui.component.PageCard as Card
import com.melox.player.ui.component.LocalCustomPageBackground
import top.yukonga.miuix.kmp.glass.GlassDialogButtonDefaults
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.basic.CardDefaults
import com.melox.player.ui.component.Icon
import com.melox.player.ui.component.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import com.melox.player.ui.component.PageScaffold
import com.melox.player.ui.component.TopAppBar
import com.melox.player.ui.component.LocalPageSurfaceBackdrop
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurBlendMode
import top.yukonga.miuix.kmp.blur.BlurColors
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.textureBlur
import com.melox.player.ui.component.navigationBackIcon
import com.melox.player.ui.component.topBarIconSize
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import com.melox.player.ui.component.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun AboutScreen(
    bottomContentPadding: Dp,
    customBackgroundSelected: Boolean,
    onBack: () -> Unit,
    onOpenSponsor: () -> Unit,
    updateAvailable: Boolean = false,
    onOpenUpdates: () -> Unit = {},
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val scrollProgress by remember {
        derivedStateOf {
            when {
                listState.firstVisibleItemIndex > 0 -> 1f
                else -> {
                    val spacer = listState.layoutInfo.visibleItemsInfo
                        .firstOrNull { it.key == "aboutHeaderSpacer" }
                    if (spacer != null && spacer.size > 0) {
                        (listState.firstVisibleItemScrollOffset.toFloat() / spacer.size)
                            .coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                }
            }
        }
    }

    PageScaffold(
        topBar = {
            TopBarBackdrop {
                TopAppBar(
                    title = stringResource(R.string.settings_about_title),
                    expandable = false,
                    modifier = Modifier,
                    scrollBehavior = scrollBehavior,
                    titleColor = MiuixTheme.colorScheme.onSurface,
                    glassTitleAlpha = { ((scrollProgress - 0.35f) / 0.65f).coerceIn(0f, 1f) },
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
        Box(
            modifier = Modifier
                .fillMaxSize(),
        ) {
            AboutContent(
                padding = padding,
                listState = listState,
                scrollBehavior = scrollBehavior,
                scrollProgress = { scrollProgress },
                bottomContentPadding = bottomContentPadding,
                customBackgroundSelected = customBackgroundSelected,
                onOpenSponsor = onOpenSponsor,
                updateAvailable = updateAvailable,
                onOpenUpdates = onOpenUpdates,
            )
        }
    }
}

@Composable
private fun AboutContent(
    padding: PaddingValues,
    listState: androidx.compose.foundation.lazy.LazyListState,
    scrollBehavior: top.yukonga.miuix.kmp.basic.ScrollBehavior,
    scrollProgress: () -> Float,
    bottomContentPadding: Dp,
    customBackgroundSelected: Boolean,
    onOpenSponsor: () -> Unit,
    updateAvailable: Boolean,
    onOpenUpdates: () -> Unit,
) {
    val uriHandler = LocalUriHandler.current
    val versionName = BuildConfig.VERSION_NAME.ifBlank { "1.0.0" }
    var contentBackdropCaptureCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val customBackgroundVisible = LocalCustomPageBackground.current != null
    val effectBackdrop = if (customBackgroundVisible || customBackgroundSelected) null else {
        rememberBlurBackdrop(includeCustomBackground = false,
            captureCoordinates = { contentBackdropCaptureCoordinates })
    }
    val contentBackdrop = if (customBackgroundVisible) LocalPageSurfaceBackdrop.current else effectBackdrop
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val logoBlend = rememberAboutLogoBlend()
    val cardBlend = remember(isDark) {
        if (isDark) {
            listOf(
                BlendColorEntry(Color(0x4DA9A9A9), BlurBlendMode.Luminosity),
                BlendColorEntry(Color(0x1A9C9C9C), BlurBlendMode.PlusDarker),
            )
        } else {
            listOf(
                BlendColorEntry(Color(0x340034F9), BlurBlendMode.Overlay),
                BlendColorEntry(Color(0xB3FFFFFF), BlurBlendMode.HardLight),
            )
        }
    }

    AboutEffectBackground(
        modifier = Modifier.fillMaxSize(),
        useCustomBackground = customBackgroundSelected,
        backgroundModifier =
            effectBackdrop?.let { Modifier.onGloballyPositioned { coordinates -> contentBackdropCaptureCoordinates = coordinates }.layerBackdrop(it) } ?: Modifier,
        alpha = { 1f - scrollProgress() },
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(scrollBehavior = scrollBehavior)
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = padding.adjustPadding(
                top = { it + if (customBackgroundSelected || customBackgroundVisible) 12.dp else 0.dp },
                bottom = { maxOf(it, bottomContentPadding) },
            ),
            overscrollEffect = null,
        ) {
            item(key = "aboutHeaderSpacer") {
                val wallpaperInset = if (customBackgroundSelected || customBackgroundVisible) 12.dp else 0.dp
                Column(
                    Modifier.fillMaxWidth()
                        .padding(top = 92.dp - wallpaperInset)
                        .offset { IntOffset(0, listState.firstVisibleItemScrollOffset) },
                ) {
                    AboutHeader(
                        versionName = versionName,
                        scrollProgress = scrollProgress,
                        logoBlend = logoBlend,
                        backdrop = contentBackdrop,
                        onOpenUpdates = onOpenUpdates,
                    )
                    Box(
                        modifier = Modifier.fillMaxWidth().height(126.dp + wallpaperInset).padding(horizontal = 72.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (updateAvailable && scrollProgress() < 0.10f) {
                            GlassIconButton(
                                onClick = onOpenUpdates,
                                backdrop = contentBackdrop,
                                shape = GlassShape(GlassDialogButtonDefaults.CornerRadius),
                                size = GlassDialogButtonDefaults.MinHeight,
                                modifier = Modifier.widthIn(max = 320.dp).fillMaxWidth().graphicsLayer {
                                    val progress = scrollProgress()
                                    val shrink = (progress / 0.05f).coerceIn(0f, 1f)
                                    scaleX = 1f - 0.12f * shrink
                                    scaleY = scaleX
                                    alpha = 1f - ((progress - 0.025f) / 0.075f).coerceIn(0f, 1f)
                                },
                            ) {
                                Text(
                                    stringResource(R.string.update_available),
                                    style = MiuixTheme.textStyles.button,
                                    color = MiuixTheme.colorScheme.onSurface,
                                )
                            }
                        }
                    }
                }
            }
            item(key = "aboutOptions") {
                Box {
                    Spacer(Modifier.fillParentMaxHeight())
                    val cardModifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                        .padding(bottom = 12.dp)
                        .then(
                            contentBackdrop?.takeUnless { customBackgroundVisible }?.let {
                                Modifier.textureBlur(
                                    backdrop = it,
                                    shape = RoundedCornerShape(16.dp),
                                    blurRadius = 60f,
                                    noiseCoefficient = BlurDefaults.NoiseCoefficient,
                                    colors = BlurDefaults.blurColors(blendColors = cardBlend),
                                )
                            } ?: Modifier,
                        )
                    val cardColors = CardDefaults.defaultColors(
                        color = if (contentBackdrop != null && !customBackgroundVisible) {
                            Color.Transparent
                        } else {
                            MiuixTheme.colorScheme.surfaceContainer
                        },
                        contentColor = MiuixTheme.colorScheme.onSurfaceContainer,
                    )
                    Column {
                        Card(modifier = cardModifier, colors = cardColors) {
                            ArrowPreference(
                                title = stringResource(R.string.about_project_title),
                                endActions = {
                                    Text(
                                        text = stringResource(R.string.about_github_label),
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                },
                                onClick = {
                                    uriHandler.openUri(PROJECT_URL)
                                },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.about_join_group_title),
                                endActions = {
                                    Text(
                                        text = stringResource(R.string.about_telegram_label),
                                        fontSize = MiuixTheme.textStyles.body2.fontSize,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantActions,
                                    )
                                },
                                onClick = {
                                    uriHandler.openUri(TELEGRAM_URL)
                                },
                            )
                            ArrowPreference(
                                title = stringResource(R.string.about_sponsor_title),
                                onClick = onOpenSponsor,
                            )
                        }
                    }
                }
            }
        }
    }
}

private const val PROJECT_URL = "https://github.com/Inefy-03/Melox"
private const val TELEGRAM_URL = "https://t.me/MeloxPlayerUpdate"

@Composable
private fun AboutHeader(
    versionName: String,
    scrollProgress: () -> Float,
    logoBlend: List<BlendColorEntry>,
    backdrop: LayerBackdrop?,
    onOpenUpdates: () -> Unit,
) {
    val label = stringResource(R.string.update_check)
    val interactionSource = remember { MutableInteractionSource() }
    fun Modifier.updateLink(until: Float) = if (scrollProgress() < until) {
        clickable(
            interactionSource = interactionSource,
            indication = null,
            onClickLabel = label,
            role = Role.Button,
            onClick = onOpenUpdates,
        )
    } else this
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .requiredSize(112.dp)
                .updateLink(0.50f)
                .graphicsLayer {
                    val iconProgress = ((scrollProgress() - 0.35f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - iconProgress
                    scaleX = 1f - iconProgress * 0.05f
                    scaleY = 1f - iconProgress * 0.05f
                },
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_launcher_monochrome),
                contentDescription = stringResource(R.string.app_name),
                modifier = Modifier.requiredSize(200.dp)
                    .aboutHeaderBlur(
                        backdrop = backdrop,
                        cornerRadius = 24.dp,
                        blurRadius = 200f,
                        logoBlend = logoBlend,
                    ),
            )
        }

        AboutAppName(
            backdrop = backdrop,
            modifier = Modifier
                .padding(top = 12.dp, bottom = 5.dp)
                .updateLink(0.35f)
                .graphicsLayer {
                    val nameProgress = ((scrollProgress() - 0.20f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - nameProgress
                    scaleX = 1f - nameProgress * 0.05f
                    scaleY = 1f - nameProgress * 0.05f
                },
        )

        Text(
            text = stringResource(R.string.about_version, versionName),
            modifier = Modifier
                .updateLink(0.20f)
                .graphicsLayer {
                    val versionProgress = ((scrollProgress() - 0.05f) / 0.15f).coerceIn(0f, 1f)
                    alpha = 1f - versionProgress
                    scaleX = 1f - versionProgress * 0.05f
                    scaleY = 1f - versionProgress * 0.05f
                },
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            fontSize = 14.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun rememberAboutLogoBlend(): List<BlendColorEntry> {
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    return remember(isDark) {
        if (isDark) {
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
}

@Composable
internal fun AboutAppName(backdrop: LayerBackdrop?, modifier: Modifier = Modifier) {
    AppNameTitle(
        modifier = modifier.aboutHeaderBlur(
            backdrop = backdrop,
            cornerRadius = 16.dp,
            blurRadius = 150f,
            logoBlend = rememberAboutLogoBlend(),
        ),
        color = MiuixTheme.colorScheme.onSurface,
    )
}

private fun Modifier.aboutHeaderBlur(
    backdrop: LayerBackdrop?,
    cornerRadius: androidx.compose.ui.unit.Dp,
    blurRadius: Float,
    logoBlend: List<BlendColorEntry>,
): Modifier = if (backdrop == null) {
    this
} else {
    textureBlur(
        backdrop = backdrop,
        shape = RoundedCornerShape(cornerRadius),
        blurRadius = blurRadius,
        noiseCoefficient = BlurDefaults.NoiseCoefficient,
        colors = BlurColors(blendColors = logoBlend),
        contentBlendMode = BlendMode.DstIn,
    )
}
