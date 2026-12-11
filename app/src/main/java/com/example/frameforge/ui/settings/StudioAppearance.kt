// FrameForge (AGPL-3.0-only).
// Immersive system-bar handling, display-cutout safeArea insets, and LocalDensity/Configuration
// UI scaling adapted from Klipp (GPL-3.0-only, https://github.com/Flabbjaxaren/klipp —
// Appearance.kt, Settings.kt, Theme.kt).

package com.example.frameforge.ui.settings

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.view.WindowManager
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.abs

/**
 * Shared appearance and window state for FrameForge:
 * - [uiScale] scales dp/sp consistently across the studio.
 * - [immersiveFullscreen] hides status/battery and navigation bars edge-to-edge;
 *   swiping from a screen edge reveals transient bars briefly.
 * - [keepScreenOn] holds `FLAG_KEEP_SCREEN_ON` while editing or previewing.
 */
object StudioAppearance {
    private const val PREFS_NAME = "frameforge_appearance"
    private const val KEY_UI_SCALE = "ui_scale"
    private const val KEY_IMMERSIVE = "immersive_fullscreen"
    private const val KEY_KEEP_SCREEN_ON = "keep_screen_on"

    val SCALES: List<Float> = listOf(1.0f, 0.9f, 0.8f)

    var uiScale by mutableFloatStateOf(1.0f)
        internal set

    var immersiveFullscreen by mutableStateOf(false)
        internal set

    var keepScreenOn by mutableStateOf(false)
        internal set

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun nearestScale(value: Float): Float = SCALES.minBy { abs(it - value) }

    fun load(context: Context) {
        val sp = prefs(context)
        uiScale = nearestScale(sp.getFloat(KEY_UI_SCALE, 1.0f))
        immersiveFullscreen = sp.getBoolean(KEY_IMMERSIVE, false)
        keepScreenOn = sp.getBoolean(KEY_KEEP_SCREEN_ON, false)
    }

    fun setUiScale(context: Context, scale: Float) {
        val snapped = nearestScale(scale)
        prefs(context).edit().putFloat(KEY_UI_SCALE, snapped).apply()
        uiScale = snapped
    }

    fun setImmersiveFullscreen(context: Context, enabled: Boolean, activity: Activity?) {
        prefs(context).edit().putBoolean(KEY_IMMERSIVE, enabled).apply()
        immersiveFullscreen = enabled
        applyWindowFlags(activity)
    }

    fun setKeepScreenOn(context: Context, enabled: Boolean, activity: Activity?) {
        prefs(context).edit().putBoolean(KEY_KEEP_SCREEN_ON, enabled).apply()
        keepScreenOn = enabled
        applyWindowFlags(activity)
    }

    fun applyWindowFlags(activity: Activity?) {
        val window = activity?.window ?: return
        val insetsController = WindowCompat.getInsetsController(window, window.decorView)
        if (immersiveFullscreen) {
            insetsController.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            insetsController.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            insetsController.show(WindowInsetsCompat.Type.systemBars())
        }

        if (keepScreenOn) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    internal fun resetForTests() {
        uiScale = 1.0f
        immersiveFullscreen = false
        keepScreenOn = false
    }
}

tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/**
 * Cutout-aware edge-to-edge safe padding.
 * When [StudioAppearance.immersiveFullscreen] is off, respects full [WindowInsets.safeDrawing].
 * When immersive fullscreen is on, clears only the physical camera hole (displayCutout) instead of
 * reserving the entire status/battery bar height.
 */
@Composable
fun Modifier.studioSafeArea(): Modifier {
    val safe = WindowInsets.safeDrawing
    if (!StudioAppearance.immersiveFullscreen) {
        return this.windowInsetsPadding(safe)
    }
    val topCutout = immersiveTopCutoutPadding()
    return this
        .windowInsetsPadding(safe.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
        .padding(top = topCutout)
}

@Composable
fun Modifier.studioStatusBarPadding(): Modifier {
    if (!StudioAppearance.immersiveFullscreen) {
        return this.statusBarsPadding()
    }
    return this.padding(top = immersiveTopCutoutPadding())
}

@Composable
fun Modifier.studioNavigationBarPadding(): Modifier {
    if (!StudioAppearance.immersiveFullscreen) {
        return this.navigationBarsPadding()
    }
    return this.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Bottom))
}

@Composable
private fun immersiveTopCutoutPadding(): androidx.compose.ui.unit.Dp {
    val density = LocalDensity.current
    val view = LocalView.current
    val config = LocalConfiguration.current
    val cutTop = WindowInsets.displayCutout.getTop(density)
    val holeBottomPx = remember(cutTop, config.orientation, view) {
        if (cutTop == 0) {
            0
        } else {
            view.rootWindowInsets?.displayCutout?.boundingRects
                ?.filter { it.top < cutTop }
                ?.maxOfOrNull { it.bottom }
                ?: cutTop
        }
    }
    return if (holeBottomPx > 0) with(density) { holeBottomPx.toDp() } + 4.dp else 0.dp
}

/**
 * Provides scaled [LocalDensity] and [LocalConfiguration] matching [StudioAppearance.uiScale].
 */
@Composable
fun StudioScaledRoot(content: @Composable () -> Unit) {
    val scale = StudioAppearance.uiScale
    if (abs(scale - 1.0f) < 0.001f) {
        content()
        return
    }
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val scaledConfig = remember(config, scale) {
        Configuration(config).apply {
            screenWidthDp = (config.screenWidthDp / scale).toInt().coerceAtLeast(320)
            screenHeightDp = (config.screenHeightDp / scale).toInt().coerceAtLeast(320)
            smallestScreenWidthDp = (config.smallestScreenWidthDp / scale).toInt().coerceAtLeast(320)
        }
    }
    CompositionLocalProvider(
        LocalDensity provides Density(density.density * scale, density.fontScale),
        LocalConfiguration provides scaledConfig,
        content = content
    )
}
