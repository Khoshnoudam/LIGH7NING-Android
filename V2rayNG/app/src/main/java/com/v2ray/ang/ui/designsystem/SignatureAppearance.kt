package com.v2ray.ang.ui.designsystem

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.v2ray.ang.handler.MmkvManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

internal enum class SignatureAppearance(
    val gradient: List<Color>,
    val surface: Color,
    val text: Color,
    val muted: Color,
    val border: Color,
    val accent: Color,
    val secondary: Color,
    val error: Color,
    val success: Color,
) {
    ORIGINAL(
        listOf(StormColors.Background, StormColors.MidnightGlass, StormColors.Deep),
        StormColors.MidnightGlass, StormColors.FrostWhite, StormColors.Secondary, StormColors.Border,
        StormColors.Champagne, StormColors.ElectricIce, StormColors.SoftRed, StormColors.Emerald,
    ),
    MINIMAL_DARK(
        listOf(Color(0xFF101216), Color(0xFF191D23), Color(0xFF080A0D)),
        Color(0xFF191D22), Color(0xFFF2F4F6), Color(0xFFA9ADB4), Color(0xFF454950),
        Color(0xFFF2F4F6), Color(0xFFA9ADB4), Color(0xFFFF8995), Color(0xFF64DBA3),
    ),
    MINIMAL_LIGHT(
        listOf(Color(0xFFFFFFFF), Color(0xFFF4F5F7), Color(0xFFE6E8EB)),
        Color(0xFFFFFFFF), Color(0xFF17191C), Color(0xFF555B63), Color(0xFFC5C9CF),
        Color(0xFF17191C), Color(0xFF555B63), Color(0xFFA62437), Color(0xFF006340),
    );

    val isOriginal: Boolean get() = this == ORIGINAL
    val isLight: Boolean get() = this == MINIMAL_LIGHT
}

internal val LocalSignatureAppearance = staticCompositionLocalOf { SignatureAppearance.ORIGINAL }

internal val signatureAppearance: SignatureAppearance
    @Composable @ReadOnlyComposable get() = LocalSignatureAppearance.current

internal object SignatureAppearanceSettings {
    private const val preference = "ligh7ning_signature_appearance"
    private val current = MutableStateFlow(
        SignatureAppearance.entries.firstOrNull { it.name == MmkvManager.decodeSettingsString(preference) }
            ?: SignatureAppearance.ORIGINAL
    )
    val state = current.asStateFlow()

    fun select(appearance: SignatureAppearance) {
        MmkvManager.encodeSettings(preference, appearance.name)
        current.value = appearance
    }
}
