package com.v2ray.ang.ui.mobile.compose

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.v2ray.ang.AppConfig
import com.v2ray.ang.ui.designsystem.LocalSignatureAppearance
import com.v2ray.ang.ui.designsystem.SignatureAppearance
import com.v2ray.ang.ui.designsystem.SignatureAppearanceSettings
import com.v2ray.ang.ui.designsystem.StormColors
import com.v2ray.ang.ui.designsystem.stormTypography
import com.v2ray.ang.handler.AppNotificationManager
import com.v2ray.ang.handler.MmkvManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private val LightColor = lightColorScheme(
    primary = StormColors.GoldShadow,
    onPrimary = StormColors.Text,
    primaryContainer = StormColors.GoldHighlight,
    onPrimaryContainer = StormColors.Background,
    secondary = StormColors.Border,
    onSecondary = StormColors.Text,
    background = StormColors.DayBackground,
    onBackground = StormColors.Background,
    surface = StormColors.DaySurface,
    onSurface = StormColors.Background,
    surfaceVariant = StormColors.DayBackground,
    onSurfaceVariant = StormColors.Border,
    surfaceContainer = StormColors.DayContainer,
    surfaceContainerHighest = StormColors.DayContainer,
    outline = StormColors.Border,
)

private val DarkColor = darkColorScheme(
    primary = StormColors.Gold,
    onPrimary = StormColors.Background,
    primaryContainer = StormColors.GoldShadow,
    onPrimaryContainer = StormColors.GoldHighlight,
    secondary = StormColors.Ice,
    onSecondary = StormColors.Background,
    secondaryContainer = StormColors.GlassHighlight,
    onSecondaryContainer = StormColors.Text,
    background = StormColors.Background,
    onBackground = StormColors.Text,
    surface = StormColors.BackgroundRaised,
    onSurface = StormColors.Text,
    surfaceVariant = StormColors.Glass,
    onSurfaceVariant = StormColors.Secondary,
    surfaceContainer = StormColors.Glass,
    surfaceContainerLow = StormColors.BackgroundRaised,
    surfaceContainerHigh = StormColors.Glass,
    surfaceContainerHighest = StormColors.GlassHighlight,
    outline = StormColors.Border,
    outlineVariant = StormColors.Border,
    error = StormColors.Error,
    onError = StormColors.Deep,
    surfaceTint = StormColors.Gold,
)

// Semantic Colors
val colorPing = Color(0xFF009966) // Green
val colorPingRed = Color(0xFFFF0099) // Pink Red
val colorConfigType = Color(0xFFf97910) // Orange
val colorFabActive = Color(0xFFf97910) // Orange
val colorFabInactiveLight = Color(0xFF9C9C9C) // Gray
val colorFabInactiveDark = Color(0xFF646464) // Dark Gray
val dividerColorLight = Color(0xFFE0E0E0) // Light Gray
val dividerColorDark = Color(0xFF424242) // Dark Gray

object ThemeManager {
    private val _themeMode = MutableStateFlow(
        MmkvManager.decodeSettingsString(AppConfig.PREF_UI_MODE_NIGHT, "0") ?: "0"
    )
    val themeMode: StateFlow<String> = _themeMode.asStateFlow()

    private val _dynamicColorEnabled = MutableStateFlow(
        MmkvManager.decodeSettingsBool(AppConfig.PREF_DYNAMIC_COLOR, true)
    )
    val dynamicColorEnabled: StateFlow<Boolean> = _dynamicColorEnabled.asStateFlow()

    fun setThemeMode(mode: String) {
        MmkvManager.encodeSettings(AppConfig.PREF_UI_MODE_NIGHT, mode)
        _themeMode.value = mode
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        MmkvManager.encodeSettings(AppConfig.PREF_DYNAMIC_COLOR, enabled)
        _dynamicColorEnabled.value = enabled
    }

    fun refresh() {
        _themeMode.value =
            MmkvManager.decodeSettingsString(AppConfig.PREF_UI_MODE_NIGHT, "0") ?: "0"
        _dynamicColorEnabled.value =
            MmkvManager.decodeSettingsBool(AppConfig.PREF_DYNAMIC_COLOR, true)
    }
}

@Composable
fun resolveDarkTheme(): Boolean {
    val mode by ThemeManager.themeMode.collectAsState()
    return when (mode) {
        "1" -> false
        "2" -> true
        else -> isSystemInDarkTheme()
    }
}

val LocalDarkTheme = compositionLocalOf { false }

@Composable
fun AppTheme(
    darkTheme: Boolean? = null,
    content: @Composable () -> Unit
) {
    val appearance by SignatureAppearanceSettings.state.collectAsState()
    val dark = darkTheme ?: !appearance.isLight
    val base = if (dark) DarkColor else LightColor
    val colorScheme = if (appearance == SignatureAppearance.ORIGINAL) base else base.copy(
        primary = appearance.accent, onPrimary = appearance.surface,
        primaryContainer = appearance.gradient[1], onPrimaryContainer = appearance.text,
        secondary = appearance.secondary, onSecondary = appearance.surface,
        secondaryContainer = appearance.gradient[1], onSecondaryContainer = appearance.text,
        background = appearance.gradient.first(), onBackground = appearance.text,
        surface = appearance.surface, onSurface = appearance.text,
        surfaceVariant = appearance.gradient[1], onSurfaceVariant = appearance.muted,
        surfaceContainerLow = appearance.surface, surfaceContainer = appearance.surface,
        surfaceContainerHigh = appearance.surface, surfaceContainerHighest = appearance.surface,
        outline = appearance.border, outlineVariant = appearance.border, surfaceTint = appearance.accent,
        error = appearance.error,
    )
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val activity = view.context as? Activity ?: return@SideEffect
            val window = activity.window
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
    }

    CompositionLocalProvider(
        LocalDarkTheme provides dark,
        LocalSignatureAppearance provides appearance,
        LocalAppNotification provides AppNotificationManager
    ) {
        MaterialTheme(
            colorScheme = colorScheme, typography = stormTypography()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AppNotificationBridge()
                content()
            }
        }
    }
}
