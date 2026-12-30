package com.melox.player

import android.animation.ValueAnimator
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.toIntSize
import androidx.core.content.IntentCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import com.melox.player.data.library.isLocalAudioSource
import com.melox.player.data.playback.MiniPlaybackSnapshotStore
import com.melox.player.playback.PlaybackUiVisibility
import com.melox.player.ui.LocalAdaptiveWindowSize
import com.melox.player.ui.MeloxApp
import com.melox.player.ui.WelcomeScreen
import com.melox.player.ui.locale.foregroundLanguage
import com.melox.player.ui.locale.localeContext
import com.melox.player.ui.locale.setAppLanguage
import com.melox.player.ui.theme.MeloxTheme
import com.melox.player.ui.theme.isInDarkTheme
import com.melox.player.ui.viewmodel.AppUiState
import com.melox.player.ui.viewmodel.MeloxViewModel
import com.melox.player.ui.viewmodel.UpdateViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlinx.serialization.Serializable
import top.yukonga.miuix.kmp.nav.core.LocalNavTransitionScope
import top.yukonga.miuix.kmp.nav.core.NavDisplay
import top.yukonga.miuix.kmp.nav.core.NavDisplayEffects
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.core.rememberNavBackStack
import top.yukonga.miuix.kmp.nav.core.rememberNavSystemCornerRadius
import top.yukonga.miuix.kmp.nav.transition.NavSwipeDirection
import top.yukonga.miuix.kmp.nav.transition.NavTransitions
import top.yukonga.miuix.kmp.theme.MiuixTheme

private const val SAVED_INSTALL_TIME = "com.melox.player.installTime"

internal fun canRestoreTask(installTime: Long, savedInstallTime: Long): Boolean =
    installTime > 0 && savedInstallTime == installTime

/** Hosts the single Compose hierarchy for the player. */
class MainActivity : AppCompatActivity() {
    private var viewModel by mutableStateOf<MeloxViewModel?>(null)
    private var pendingAudio: Intent? = null
    private val updates: UpdateViewModel by viewModels()
    private var updatesReady by mutableStateOf(false)
    private var started = false
    private var playbackPageVisible = false
    private var installTime = 0L
    private var restoreTaskState = false

    override fun onStart() {
        super.onStart()
        started = true
        publishPlaybackUiVisibility()
        viewModel?.backupIfDue()
        if (updatesReady) updates.check(automatic = true)
    }

    override fun onStop() {
        started = false
        publishPlaybackUiVisibility()
        super.onStop()
        foregroundLanguage?.let { setAppLanguage(this, it) }
    }

    internal fun setPlaybackPageVisible(visible: Boolean) {
        playbackPageVisible = visible
        if (started) publishPlaybackUiVisibility()
    }

    private fun publishPlaybackUiVisibility() {
        (application as MeloxApplication).playbackUiVisibility.value = when {
            !started -> PlaybackUiVisibility.BACKGROUND
            playbackPageVisible -> PlaybackUiVisibility.PLAYER
            else -> PlaybackUiVisibility.APP
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // A replacement APK can reuse the version code with a different R8 mapping.
        // Only the installation that saved the task can safely deserialize its UI state.
        installTime = packageManager.getPackageInfo(packageName, 0).lastUpdateTime
        restoreTaskState = savedInstanceState != null && runCatching {
            canRestoreTask(installTime, savedInstanceState.getLong(SAVED_INSTALL_TIME))
        }.getOrDefault(false)
        super.onCreate(savedInstanceState.takeIf { restoreTaskState })
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val welcomePreferences = getSharedPreferences("welcome", MODE_PRIVATE)
        setContent {
            val appViewModel = viewModel ?: return@setContent
            LaunchedEffect(appViewModel) {
                // Resume after frame traversal before opening update preferences or starting a check.
                withFrameNanos { }
                yield()
                updatesReady = true
                if (started) updates.check(automatic = true)
            }
            var showWelcome by remember { mutableStateOf(!welcomePreferences.getBoolean("completed", false)) }
            val startupFrame = if (showWelcome) rememberGraphicsLayer() else null
            val appState = appViewModel.uiState.collectAsStateWithLifecycle()
            val settingsReady by remember(appState) {
                derivedStateOf(structuralEqualityPolicy()) { appState.value.settingsLoaded }
            }
            val scalePercent by remember(appState) {
                derivedStateOf { appState.value.settings.interfaceScalePercent }
            }
            val platformDensity = LocalDensity.current
            val interfaceDensity = remember(platformDensity, scalePercent) {
                Density(platformDensity.density * (scalePercent / 100f), platformDensity.fontScale)
            }
            val configuration = LocalConfiguration.current
            val language = foregroundLanguage
            val localized = remember(configuration, language) { localeContext(this, language) }
            val uiConfiguration = if (language == null) configuration else localized.resources.configuration
            val direction = if (uiConfiguration.layoutDirection == android.view.View.LAYOUT_DIRECTION_RTL) {
                LayoutDirection.Rtl
            } else {
                LayoutDirection.Ltr
            }
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val size = IntSize(constraints.maxWidth, constraints.maxHeight)
                CompositionLocalProvider(
                    LocalContext provides localized,
                    LocalConfiguration provides uiConfiguration,
                    LocalLayoutDirection provides direction,
                    LocalAdaptiveWindowSize provides size,
                    LocalDensity provides interfaceDensity,
                ) {
                    // Capture the configured starting tab in its final activity-root coordinates.
                    var frameRecorded by remember(startupFrame, size) { mutableStateOf(false) }
                    var preparedFrame by remember(startupFrame, size) { mutableStateOf<Result<ImageBitmap>?>(null) }
                    if (startupFrame != null) {
                        LaunchedEffect(startupFrame, size) {
                            snapshotFlow { frameRecorded }.first { it }
                            preparedFrame = runCatching { startupFrame.toImageBitmap() }
                        }
                    }
                    val homeModifier = if (startupFrame != null) {
                        Modifier.clearAndSetSemantics { hideFromAccessibility() }
                            .drawWithContent {
                                if (settingsReady && preparedFrame == null) {
                                    startupFrame.record { this@drawWithContent.drawContent() }
                                    if (this.size.toIntSize() == size &&
                                        size.width > 0 && size.height > 0
                                    ) {
                                        frameRecorded = true
                                    }
                                }
                            }
                    } else {
                        Modifier
                    }
                    Box(Modifier.fillMaxSize().then(homeModifier)) {
                        // PagerState takes its initial tab from the first settings value it sees.
                        if (settingsReady) {
                            MeloxApp(
                                viewModel = appViewModel,
                                appState = appState,
                                updates = if (updatesReady) updates else null,
                            )
                        }
                    }
                    if (startupFrame != null) {
                        WelcomeNavigation(appState, startupFrame, preparedFrame) {
                            welcomePreferences.edit().putBoolean("completed", true).apply()
                            showWelcome = false
                        }
                    }
                }
            }
        }
        if (savedInstanceState == null) pendingAudio = intent
        lifecycleScope.launch {
            // Seed the first pager and playback state without blocking the main looper.
            val app = application as MeloxApplication
            val factory = withContext(Dispatchers.IO) {
                val settings = app.settingsRepository.loadSettings()
                val snapshot = MiniPlaybackSnapshotStore(app).loadCommitted()
                val hasSavedPlaylists = app.playlistRepository.hasSavedPlaylists()
                viewModelFactory {
                    initializer { MeloxViewModel(app, settings, snapshot, hasSavedPlaylists) }
                }
            }
            val model = ViewModelProvider(this@MainActivity, factory)[MeloxViewModel::class.java]
            viewModel = model
            model.applyStartupPlayback(allowAutoPlay = intent.externalAudioUri() == null)
            pendingAudio?.let { playAudioFrom(it) }
            pendingAudio = null
            if (started) model.backupIfDue()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putLong(SAVED_INSTALL_TIME, installTime)
    }

    override fun onRestoreInstanceState(savedInstanceState: Bundle) {
        super.onRestoreInstanceState(if (restoreTaskState) savedInstanceState else Bundle())
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (viewModel == null) pendingAudio = intent else playAudioFrom(intent)
    }

    private fun playAudioFrom(intent: Intent) {
        intent.externalAudioUri()?.let { uri ->
            if (
                intent.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION != 0 &&
                intent.flags and Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION != 0
            ) {
                runCatching {
                    contentResolver.takePersistableUriPermission(
                        uri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION,
                    )
                }
            }
            viewModel?.playExternalAudio(uri)
        }
    }
}

private fun Intent.externalAudioUri(): Uri? = when (action) {
    Intent.ACTION_VIEW -> data
    Intent.ACTION_SEND -> IntentCompat.getParcelableExtra(
        this,
        Intent.EXTRA_STREAM,
        Uri::class.java,
    ) ?: clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri

    else -> null
}?.takeIf { it.isLocalAudioSource() }


@Serializable
private sealed interface LaunchRoute : NavKey {
    @Serializable
    data object Welcome : LaunchRoute

    @Serializable
    data object Home : LaunchRoute
}

@Composable
private fun WelcomeNavigation(
    appState: State<AppUiState>,
    startupFrame: GraphicsLayer,
    preparedFrame: Result<ImageBitmap>?,
    onComplete: () -> Unit,
) {
    val backStack = rememberNavBackStack<LaunchRoute>(LaunchRoute.Welcome)
    val launchBackOwner = remember {
        object : NavigationEventDispatcherOwner {
            override val navigationEventDispatcher = NavigationEventDispatcher().also { it.isEnabled = false }
        }
    }
    DisposableEffect(launchBackOwner) {
        onDispose { launchBackOwner.navigationEventDispatcher.dispose() }
    }
    val settings by remember(appState) {
        derivedStateOf(structuralEqualityPolicy()) { appState.value.settings }
    }

    MeloxTheme(settings = settings) {
        // The temporary host owns only the forward expansion, not the app back stack.
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides launchBackOwner) {
            NavDisplay(
                backStack = backStack,
                modifier = Modifier.fillMaxSize(),
                onBack = {},
                effects = NavDisplayEffects(
                    cornerClipRadius = rememberNavSystemCornerRadius(),
                    backdropColor = MiuixTheme.colorScheme.surface,
                ),
            ) {
                entry<LaunchRoute.Welcome> {
                    val leaving = backStack.lastOrNull() != LaunchRoute.Welcome
                    WelcomeScreen(
                        dark = isInDarkTheme(settings.themeMode),
                        homeRoute = LaunchRoute.Home,
                        leaving = leaving,
                        canEnter = preparedFrame != null,
                        onEnter = {
                            if (backStack.lastOrNull() == LaunchRoute.Welcome) {
                                if (ValueAnimator.areAnimatorsEnabled()) {
                                    backStack.add(LaunchRoute.Home)
                                } else {
                                    onComplete()
                                }
                            }
                        },
                    )
                }
                entry<LaunchRoute.Home>(
                    transition = NavTransitions.Expansion,
                    swipeDismiss = NavSwipeDirection.None,
                ) {
                    val transition = LocalNavTransitionScope.current
                    LaunchedEffect(transition) {
                        snapshotFlow { !transition.isRunning && transition.relativeDepth == 0f }.first { it }
                        onComplete()
                    }
                    Spacer(
                        Modifier.fillMaxSize().drawBehind {
                            val image = preparedFrame?.getOrNull()
                            if (image != null) {
                                drawImage(image, dstSize = size.toIntSize())
                            } else if (startupFrame.size.width > 0 && startupFrame.size.height > 0) {
                                drawLayer(startupFrame)
                            }
                        },
                    )
                }
            }
        }
    }
}
