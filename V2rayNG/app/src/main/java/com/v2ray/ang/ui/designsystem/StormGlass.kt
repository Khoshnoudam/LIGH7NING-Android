package com.v2ray.ang.ui.designsystem

import androidx.compose.material3.Typography
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R

internal object StormColors {
    val Background = Color(0xFF03080D)
    val BackgroundRaised = Color(0xFF071119)
    val Deep = Color(0xFF010305)
    val Glass = Color(0xFF101D27)
    val GlassHighlight = Color(0xFF304553)
    val GlassShadow = Color(0xFF05090D)
    val Border = Color(0xFF506674)
    val Gold = Color(0xFFFFB800)
    val GoldBright = Color(0xFFFFD447)
    val GoldHighlight = Color(0xFFFFF1AC)
    val GoldShadow = Color(0xFF784000)
    val Cyan = Color(0xFF00D9FF)
    val Ice = Color(0xFF85DFFF)
    val Green = Color(0xFF36E66D)
    val Orange = Color(0xFFFFA726)
    val Error = Color(0xFFFF4545)
    val Text = Color(0xFFF5F8FC)
    val Secondary = Color(0xFFA6B4BF)
    val Muted = Color(0xFF637580)
    val DayBackground = Color(0xFFE7EEF3)
    val DaySurface = Color(0xFFF4F8FA)
    val DayContainer = Color(0xFFD8E5ED)
    val Midnight = Color(0xFF080F18)
    val MidnightGlass = Color(0xFF0B1420)
    val Champagne = Color(0xFFEBC478)
    val ElectricIce = Color(0xFF77D9EE)
    val FrostWhite = Color(0xFFEAF2F8)
    val Emerald = Color(0xFF6DDBA2)
    val SoftRed = Color(0xFFF18787)
}

internal object StormDimensions {
    val Touch = 48.dp
    val Search = 52.dp
    val Radius = 18.dp
    val CardRadius = 24.dp
    val Flag = 60.dp
    val FlagCompact = 46.dp
    val FlagHeader = 80.dp
    val HeaderIcon = 24.dp
    val Gap = 8.dp
}

internal object StormMotion {
    const val PressMillis = 100
    const val SelectionMillis = 160
    const val AtmosphereMillis = 5200
    const val ValidationMillis = 210
}

internal object StormGradients {
    val Glass = Brush.verticalGradient(listOf(
        StormColors.GlassHighlight.copy(alpha = .92f),
        StormColors.Glass.copy(alpha = .95f),
        StormColors.GlassShadow
    ))
    val DeepGlass = Brush.verticalGradient(listOf(StormColors.Glass, StormColors.Background, StormColors.Deep))
    val CoolGlass = Brush.verticalGradient(listOf(
        StormColors.Cyan.copy(alpha = .20f), StormColors.GlassShadow, StormColors.Cyan.copy(alpha = .12f)
    ))
    val WarmGlass = Brush.verticalGradient(listOf(
        StormColors.GoldShadow.copy(alpha = .68f), StormColors.GlassShadow, StormColors.GoldShadow.copy(alpha = .58f)
    ))
    val SteelRim = Brush.linearGradient(listOf(
        StormColors.Ice.copy(alpha = .87f), StormColors.Border, StormColors.Deep, StormColors.Border, StormColors.Glass
    ))
    val CyanRim = Brush.verticalGradient(listOf(StormColors.Ice, StormColors.Cyan, StormColors.Border))
    val GoldRim = Brush.verticalGradient(listOf(
        StormColors.GoldHighlight, StormColors.GoldBright, StormColors.GoldShadow, StormColors.Gold, StormColors.GoldHighlight
    ))
    val Reflection = Brush.verticalGradient(listOf(
        StormColors.Ice.copy(alpha = .19f), Color.Transparent
    ))
}

private val inter = FontFamily(
    Font(R.font.storm_inter_400, FontWeight.Normal), Font(R.font.storm_inter_500, FontWeight.Medium),
    Font(R.font.storm_inter_600, FontWeight.SemiBold), Font(R.font.storm_inter_700, FontWeight.Bold)
)
private val vazirmatn = FontFamily(
    Font(R.font.storm_vazirmatn_400, FontWeight.Normal), Font(R.font.storm_vazirmatn_500, FontWeight.Medium),
    Font(R.font.storm_vazirmatn_600, FontWeight.SemiBold), Font(R.font.storm_vazirmatn_700, FontWeight.Bold)
)
internal val StormNumerals = FontFamily(Font(R.font.storm_rajdhani, FontWeight.SemiBold))

@Composable
internal fun stormTypography(): Typography {
    val language = LocalConfiguration.current.locales[0].language
    val font = if (language in setOf("fa", "ar", "bqi")) vazirmatn else inter
    return remember(font) {
        val defaults = Typography()
        fun TextStyle.withFont() = copy(fontFamily = font)
        Typography(
            displayLarge = defaults.displayLarge.withFont(), displayMedium = defaults.displayMedium.withFont(),
            displaySmall = defaults.displaySmall.withFont(), headlineLarge = defaults.headlineLarge.withFont(),
            headlineMedium = defaults.headlineMedium.withFont(), headlineSmall = defaults.headlineSmall.withFont(),
            titleLarge = defaults.titleLarge.withFont().copy(fontWeight = FontWeight.SemiBold, fontSize = 24.sp),
            titleMedium = defaults.titleMedium.withFont(), titleSmall = defaults.titleSmall.withFont(),
            bodyLarge = defaults.bodyLarge.withFont(), bodyMedium = defaults.bodyMedium.withFont(),
            bodySmall = defaults.bodySmall.withFont(), labelLarge = defaults.labelLarge.withFont(),
            labelMedium = defaults.labelMedium.withFont(), labelSmall = defaults.labelSmall.withFont(),
        )
    }
}
