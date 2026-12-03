package com.v2ray.ang.ui.mobile

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.AppConfig
import com.v2ray.ang.R
import com.v2ray.ang.enums.Language
import com.v2ray.ang.handler.AppLocaleManager
import com.v2ray.ang.ui.designsystem.SignatureAppearance
import com.v2ray.ang.ui.designsystem.SignatureAppearanceSettings
import com.v2ray.ang.ui.designsystem.StormAsset
import com.v2ray.ang.ui.designsystem.StormDimensions
import com.v2ray.ang.ui.designsystem.StormGlassIconButton
import com.v2ray.ang.ui.designsystem.signatureAppearance
import com.v2ray.ang.ui.mobile.account.MidnightButton
import com.v2ray.ang.ui.mobile.account.midnightGlass
import com.v2ray.ang.util.LogUtil

private enum class SignatureSettingsPage(@StringRes val title: Int) {
    MAIN(R.string.title_settings), APPEARANCE(R.string.signature_appearance),
    MINIMAL(R.string.signature_minimal), LANGUAGE(R.string.signature_language),
    BATTERY(R.string.signature_battery),
}

private val languages = listOf(
    Language.PERSIAN to R.string.signature_name_fa, Language.ENGLISH to R.string.signature_name_en,
    Language.CHINA to R.string.signature_name_zh, Language.RUSSIAN to R.string.signature_name_ru,
    Language.SPANISH to R.string.signature_name_es,
)

@Composable
internal fun SignatureSettings(onClose: () -> Unit) {
    var page by rememberSaveable { mutableStateOf(SignatureSettingsPage.MAIN) }
    val back = {
        when (page) {
            SignatureSettingsPage.MAIN -> onClose()
            SignatureSettingsPage.MINIMAL -> page = SignatureSettingsPage.APPEARANCE
            else -> page = SignatureSettingsPage.MAIN
        }
    }
    BackHandler(onBack = back)
    val theme = signatureAppearance
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(theme.gradient)), Alignment.TopCenter) {
        Column(Modifier.safeDrawingPadding().widthIn(max = 560.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StormGlassIconButton(R.drawable.signature_chevron_left, stringResource(R.string.acc_back), back)
                Text(stringResource(page.title), color = theme.text, style = MaterialTheme.typography.titleLarge)
            }
            when (page) {
                SignatureSettingsPage.MAIN -> {
                    SettingsRow(stringResource(R.string.signature_appearance), stringResource(themeLabel(theme)),
                        R.drawable.signature_settings, onClick = { page = SignatureSettingsPage.APPEARANCE })
                    val selectedLanguage = AppLocaleManager.currentLanguage()
                    val language = languages.firstOrNull { it.first == selectedLanguage }?.second?.let { stringResource(it) }
                    SettingsRow(stringResource(R.string.signature_language), language,
                        R.drawable.signature_locations, onClick = { page = SignatureSettingsPage.LANGUAGE })
                    SettingsRow(stringResource(R.string.signature_battery), stringResource(R.string.signature_battery_brief),
                        R.drawable.signature_power, onClick = { page = SignatureSettingsPage.BATTERY })
                }
                SignatureSettingsPage.APPEARANCE -> {
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        ThemeRow(SignatureAppearance.ORIGINAL, theme.isOriginal)
                    }
                    SettingsRow(stringResource(R.string.signature_minimal),
                        if (theme.isOriginal) stringResource(R.string.signature_minimal_subtitle) else stringResource(themeLabel(theme)),
                        R.drawable.signature_home, onClick = { page = SignatureSettingsPage.MINIMAL })
                }
                SignatureSettingsPage.MINIMAL -> Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    ThemeRow(SignatureAppearance.MINIMAL_DARK, theme == SignatureAppearance.MINIMAL_DARK)
                    ThemeRow(SignatureAppearance.MINIMAL_LIGHT, theme == SignatureAppearance.MINIMAL_LIGHT)
                }
                SignatureSettingsPage.LANGUAGE -> {
                    val current = AppLocaleManager.currentLanguage()
                    Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        languages.forEach { (language, name) ->
                            SettingsRow(stringResource(name), null, R.drawable.signature_locations, selected = current == language) {
                                AppLocaleManager.setApplicationLanguage(language.code)
                            }
                        }
                    }
                }
                SignatureSettingsPage.BATTERY -> BatteryPanel()
            }
        }
    }
}

@Composable
internal fun SignatureFirstLanguage(select: (Language) -> Unit) {
    val appearance = signatureAppearance
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(appearance.gradient)), Alignment.Center) {
        Column(Modifier.safeDrawingPadding().widthIn(max = 420.dp).fillMaxWidth()
            .verticalScroll(rememberScrollState()).padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(15.dp)) {
            StormAsset(R.drawable.bolt_language_intro, Modifier.size(70.dp))
            Text(stringResource(R.string.app_name), color = appearance.text, style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold)
            Text(stringResource(R.string.signature_first_language), color = appearance.muted, style = MaterialTheme.typography.bodyLarge)
            languages.take(2).forEach { (language, native) ->
                MidnightButton(stringResource(native), { select(language) }, primary = true)
            }
        }
    }
}

@StringRes
private fun themeLabel(theme: SignatureAppearance): Int = when (theme) {
    SignatureAppearance.ORIGINAL -> R.string.signature_original
    SignatureAppearance.MINIMAL_DARK -> R.string.signature_minimal_dark
    SignatureAppearance.MINIMAL_LIGHT -> R.string.signature_minimal_light
}

@Composable
private fun ThemeRow(theme: SignatureAppearance, selected: Boolean) {
    val appearance = signatureAppearance
    Row(
        Modifier.fillMaxWidth().heightIn(min = 76.dp).midnightGlass()
            .selectable(selected, role = Role.RadioButton) { SignatureAppearanceSettings.select(theme) }
            .padding(12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(48.dp).background(Brush.verticalGradient(theme.gradient), CircleShape), Alignment.Center) {
            if (theme.isOriginal) Image(painterResource(R.drawable.storm_preview), null,
                Modifier.size(34.dp), contentScale = ContentScale.Crop)
            else Box(Modifier.size(19.dp).background(theme.text.copy(alpha = .16f), CircleShape))
        }
        Text(stringResource(themeLabel(theme)), color = appearance.text, modifier = Modifier.weight(1f),
            style = MaterialTheme.typography.titleMedium)
        RadioButton(selected = selected, onClick = null)
    }
}

@Composable
private fun SettingsRow(
    title: String,
    subtitle: String?,
    icon: Int,
    selected: Boolean? = null,
    onClick: () -> Unit,
) {
    val theme = signatureAppearance
    val action = if (selected == null) Modifier.clickable(role = Role.Button, onClick = onClick)
        else Modifier.selectable(selected, role = Role.RadioButton, onClick = onClick)
    Row(
        Modifier.fillMaxWidth().heightIn(min = StormDimensions.Touch).midnightGlass()
            .then(action).padding(horizontal = 14.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically,
    ) {
        StormAsset(icon, Modifier.size(23.dp), tint = theme.text)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, color = theme.text, style = MaterialTheme.typography.titleMedium)
            if (subtitle != null) Text(subtitle, color = theme.muted, style = MaterialTheme.typography.bodyMedium)
        }
        if (selected == null) StormAsset(R.drawable.signature_chevron_right, Modifier.size(18.dp), tint = theme.muted)
        else RadioButton(selected = selected, onClick = null)
    }
}

@Composable
private fun BatteryPanel() {
    val theme = signatureAppearance
    val context = LocalContext.current
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
    val ignored = if (lifecycle == Lifecycle.State.RESUMED) context.getSystemService(PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(context.packageName) else null
    var unable by rememberSaveable { mutableStateOf(false) }
    Text(stringResource(R.string.signature_battery_details), color = theme.text)
    if (ignored != null) Text(stringResource(if (ignored) R.string.signature_battery_unrestricted
        else R.string.signature_battery_optimized), color = theme.muted)
    MidnightButton(stringResource(R.string.signature_battery_open), { unable = !openBatterySettings(context) }, primary = true)
    if (unable) Text(stringResource(R.string.signature_battery_fallback), color = theme.muted)
}

private fun openBatterySettings(context: Context): Boolean {
    // Every action used here is available at the app's API 29 minimum. OEM Settings may omit a screen.
    val routes = listOf(
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
        Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )
    for (intent in routes) {
        if (intent.resolveActivity(context.packageManager) == null) continue
        try {
            context.startActivity(intent)
            return true
        } catch (e: ActivityNotFoundException) {
            LogUtil.w(AppConfig.TAG, "Battery settings activity disappeared: ${intent.action}", e)
        } catch (e: SecurityException) {
            LogUtil.w(AppConfig.TAG, "Battery settings action not available: ${intent.action}", e)
        }
    }
    return false
}
