package com.melox.player

import android.graphics.Rect
import android.os.SystemClock
import android.view.MotionEvent
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.melox.player.model.AppSettings
import com.melox.player.model.EqualizerEditSession
import com.melox.player.model.EqualizerPreset
import com.melox.player.model.EqualizerSettings
import com.melox.player.ui.screen.playback.EqualizerScreen
import com.melox.player.ui.theme.MeloxTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EqualizerResetGestureTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()

    @Test
    fun singleTapAtBottomOfResetClearsTheCurveFromCustomOrPreset() {
        val custom = EqualizerEditSession(EqualizerSettings()).changeGain(0, 3f)
        val edit = mutableStateOf(custom)
        lateinit var resetLabel: String
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                resetLabel = activity.getString(R.string.playback_equalizer_reset)
                activity.setContentView(ComposeView(activity).apply {
                    setContent {
                        MeloxTheme(AppSettings()) {
                            EqualizerScreen(
                                settings = edit.value.settings,
                                onEdit = { change -> edit.value = change(edit.value) },
                                onBack = {},
                                bottomContentPadding = 0.dp,
                            )
                        }
                    }
                })
            }

            for (preset in listOf(EqualizerPreset.CUSTOM, EqualizerPreset.METAL)) {
                scenario.onActivity { edit.value = custom.selectPreset(preset) }
                val bounds = resetBounds(resetLabel)
                tap(bounds.centerX().toFloat(), bounds.bottom - 2f)
                scenario.onActivity { assertEquals(preset.name, EqualizerSettings(), edit.value.settings) }
            }
        }
    }

    private fun resetBounds(label: String): Rect {
        val deadline = SystemClock.uptimeMillis() + 5_000L
        do {
            val button = instrumentation.uiAutomation.rootInActiveWindow
                ?.findAccessibilityNodeInfosByText(label)
                ?.firstOrNull { it.isClickable && it.isVisibleToUser && it.text?.toString() == label }
            if (button != null) return Rect().also(button::getBoundsInScreen)
            SystemClock.sleep(25L)
        } while (SystemClock.uptimeMillis() < deadline)
        error("Reset did not become visible")
    }

    private fun tap(x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
            try {
                instrumentation.sendPointerSync(event)
            } finally {
                event.recycle()
            }
        }
        instrumentation.waitForIdleSync()
    }
}
