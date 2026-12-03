package com.v2ray.ang.ui.designsystem

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.dto.DashboardTraffic
import com.v2ray.ang.handler.CatalogLocation
import com.v2ray.ang.ui.mobile.compose.AppTheme
import com.v2ray.ang.ui.mobile.main.component.StormDashboard
import com.v2ray.ang.ui.mobile.main.component.StormPhase
import com.v2ray.ang.ui.mobile.main.component.LocationPicker
import com.v2ray.ang.ui.mobile.main.component.LocationRow
import com.v2ray.ang.ui.mobile.main.component.StormNavigation
import com.v2ray.ang.vm.LocationDashboardState
import java.util.Locale

class StormGlassGalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val systemBars = SystemBarStyle.dark(StormColors.Background.toArgb())
        enableEdgeToEdge(statusBarStyle = systemBars, navigationBarStyle = systemBars)
        val previewPhase = StormPhase.entries.firstOrNull { it.name == intent.getStringExtra("design-preview-phase") }
        val previewTheme = SignatureAppearance.entries.firstOrNull {
            it.name == intent.getStringExtra("design-preview-theme")
        } ?: SignatureAppearance.ORIGINAL
        setContent {
            if (previewPhase == null) GalleryTheme { StormGallery() }
            else AppTheme(darkTheme = !previewTheme.isLight) {
                CompositionLocalProvider(LocalSignatureAppearance provides previewTheme) {
                    ConnectionDesignPreview(previewPhase)
                }
            }
        }
    }
}

@Composable
private fun ConnectionDesignPreview(phase: StormPhase) {
    Box(Modifier.fillMaxSize()) {
        StormDashboard(
            phase = phase, profile = null, ping = null, traffic = DashboardTraffic(),
            connectedAt = null, isRunning = false, onToggle = {}, onProfiles = {}, onSettings = {},
            onSubscription = {}, onInsights = {}, onAbout = {},
        )
        Text(stringResource(R.string.signature_design_preview), color = signatureAppearance.text,
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.BottomCenter).safeDrawingPadding().padding(bottom = 2.dp)
                .background(signatureAppearance.surface).padding(horizontal = 5.dp))
    }
}

private enum class GalleryPage(val title: Int) {
    Components(R.string.storm_gallery_components), Flags(R.string.storm_gallery_flags),
    Icons(R.string.storm_gallery_icons), Countries(R.string.locations_title), Cities(R.string.storm_gallery_cities),
}

@Composable
private fun GalleryTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = darkColorScheme(primary = StormColors.Gold, surface = StormColors.Glass, onSurface = StormColors.Text),
        typography = stormTypography(), content = content,
    )
}

@Composable
private fun StormGallery() {
    var page by rememberSaveable { mutableStateOf(GalleryPage.Components) }
    Column(
        Modifier.fillMaxSize().background(StormColors.Background).safeDrawingPadding().padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.storm_gallery_title), color = StormColors.Text, style = MaterialTheme.typography.titleLarge)
        Text(stringResource(R.string.storm_gallery_samples), color = StormColors.Secondary)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            GalleryPage.entries.forEach { tab ->
                StormGlassPill(stringResource(tab.title), selected = page == tab, modifier = Modifier.widthIn(min = 112.dp)) {
                    page = tab
                }
            }
        }
        when (page) {
            GalleryPage.Components -> GalleryComponents()
            GalleryPage.Flags -> GalleryFlags()
            GalleryPage.Icons -> GalleryIcons()
            GalleryPage.Countries, GalleryPage.Cities -> GalleryLocation(page == GalleryPage.Cities)
        }
    }
}

@Composable
private fun GalleryComponents() {
    var selected by rememberSaveable { mutableStateOf(false) }
    val search = rememberTextFieldState()
    val disabledSearch = rememberTextFieldState()
    val query = stringResource(R.string.locations_search)
    LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { StormGlassSearchBar(search, query) }
        item { StormGlassSearchBar(disabledSearch, query, enabled = false) }
        item {
            StormGlassCard(Modifier.fillMaxWidth().height(64.dp),
                if (selected) StormGlassState.Selected else StormGlassState.Default) {
                Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StormAsset(R.drawable.signature_mark_gold, Modifier.size(36.dp))
                    StormAsset(R.drawable.signature_mark_white, Modifier.size(36.dp))
                    StormAsset(R.drawable.signature_mark_cyan, Modifier.size(36.dp))
                    StormAsset(R.drawable.signature_mark_black,
                        Modifier.size(36.dp).background(StormColors.FrostWhite, CircleShape))
                    StormGlassIconButton(R.drawable.signature_crown, stringResource(R.string.title_donate),
                        onClick = { selected = !selected }, premium = true)
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    listOf(null, -1L, 24L).forEach { StormPingIndicator(it) }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceAround) {
                    listOf(100L, 180L, 320L).forEach { StormPingIndicator(it) }
                }
            }
        }
        item {
            LocationRow(stringResource(R.string.storm_gallery_example_city), 24, pending = false, selected = selected) {
                selected = !selected
            }
        }
        item {
            StormGlassButton(stringResource(R.string.storm_gallery_switch_state), Modifier.fillMaxWidth(),
                onClick = { selected = !selected })
        }
        item { StormGlassButton(stringResource(R.string.storm_gallery_disabled), Modifier.fillMaxWidth(), enabled = false) {} }
        item { StormNavigation({}, {}, {}, Modifier.fillMaxWidth()) }
    }
}

@Composable
private fun GalleryFlags() {
    var selected by rememberSaveable { mutableStateOf("DE") }
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        items(StormCountryCodes.sorted(), key = { it }) { code ->
            StormGlassServerRow(selected == code, onClick = { selected = code }) {
                Text(code, Modifier.weight(1f), color = StormColors.Text)
                FlagBadge(code, false, Modifier.size(52.dp))
                FlagBadge(code, true, Modifier.size(52.dp))
                FlagBadge(code, false, Modifier.size(52.dp), enabled = false)
            }
        }
    }
}

@Composable
private fun GalleryIcons() {
    val context = LocalContext.current
    LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        item { SignaturePreviews() }
        items(galleryIconPairs, key = { it.first }) { (default, active) ->
            StormGlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StormAsset(default, Modifier.size(16.dp))
                    StormAsset(default, Modifier.size(24.dp))
                    StormAsset(active, Modifier.size(24.dp))
                    Text(context.resources.getResourceEntryName(default).removePrefix("signature_"), color = StormColors.Text)
                }
            }
        }
    }
}

@Composable
private fun SignaturePreviews() {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.signature_gallery_title), color = StormColors.Text, style = MaterialTheme.typography.titleMedium)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            LauncherMask(CircleShape)
            LauncherMask(RoundedCornerShape(20.dp))
            LauncherMask(CutCornerShape(15.dp))
            LauncherMask(CircleShape, themed = true)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            Box(Modifier.size(56.dp, 32.dp).background(StormColors.Midnight), contentAlignment = Alignment.Center) {
                StormAsset(R.drawable.ic_stat_ligh7ning, Modifier.size(16.dp), tint = Color.White)
            }
            Box(Modifier.size(56.dp, 32.dp).background(StormColors.DayBackground), contentAlignment = Alignment.Center) {
                StormAsset(R.drawable.ic_stat_ligh7ning, Modifier.size(16.dp), tint = StormColors.Midnight)
            }
            StormAsset(R.drawable.signature_success, Modifier.size(24.dp))
            StormAsset(R.drawable.signature_error, Modifier.size(24.dp))
        }
    }
}

@Composable
private fun LauncherMask(shape: Shape, themed: Boolean = false) {
    Box(Modifier.size(64.dp).clip(shape).background(if (themed) StormColors.ElectricIce else StormColors.MidnightGlass)) {
        if (!themed) StormAsset(R.drawable.ic_ligh7ning_adaptive_background, Modifier.fillMaxSize())
        // The launcher exposes the central 72dp of the supplied 108dp adaptive layers.
        StormAsset(
            if (themed) R.drawable.ic_ligh7ning_monochrome else R.drawable.ic_ligh7ning_adaptive_foreground,
            Modifier.fillMaxSize().graphicsLayer { scaleX = 1.5f; scaleY = 1.5f },
            tint = StormColors.Midnight.takeIf { themed },
        )
    }
}

@Preview(name = "Signature V3 icons and masks", widthDp = 390, heightDp = 640)
@Composable
private fun SignatureIconsPreview() = GalleryTheme { GalleryIcons() }

@Composable
private fun GalleryLocation(showCity: Boolean) {
    val locations = remember {
        StormCountryCodes.map { code ->
            val country = Locale.Builder().setRegion(code).build().getDisplayCountry(Locale.ENGLISH)
            CatalogLocation(code, code, country, if (code == "DE") "Hesse" else country)
        }
    }
    val state = remember(locations) {
        LocationDashboardState(locations = locations, gateway = mapOf("DE" to 24L, "US" to 64L), loading = false)
    }
    var country by remember(showCity) { mutableStateOf(if (showCity) "DE" else null) }
    var selected by rememberSaveable { mutableStateOf<String?>("DE") }
    LocationPicker(state, country, selected, { country = null }, {}, {},
        { country = it }, { selected = it; country = null }, {})
}

@Preview(name = "Storm Glass components", widthDp = 390, heightDp = 844)
@Composable
private fun ComponentsPreview() = GalleryTheme { GalleryComponents() }

@Preview(name = "Storm Glass flags", widthDp = 390, heightDp = 844)
@Composable
private fun FlagsPreview() = GalleryTheme { GalleryFlags() }

@Preview(name = "Storm Glass country grid", widthDp = 390, heightDp = 844)
@Composable
private fun CountriesPreview() = GalleryTheme { GalleryLocation(false) }

@Preview(name = "Storm Glass city detail", widthDp = 390, heightDp = 844)
@Composable
private fun CitiesPreview() = GalleryTheme { GalleryLocation(true) }

private val galleryIconPairs = listOf(
    R.drawable.signature_home to R.drawable.signature_home_active,
    R.drawable.signature_locations to R.drawable.signature_locations_active,
    R.drawable.signature_speed to R.drawable.signature_speed_active,
    R.drawable.signature_account to R.drawable.signature_account_active,
    R.drawable.signature_search to R.drawable.signature_search_active,
    R.drawable.signature_settings to R.drawable.signature_settings_active,
    R.drawable.signature_lock to R.drawable.signature_lock_active,
    R.drawable.signature_unlock to R.drawable.signature_unlock_active,
    R.drawable.signature_shield_check to R.drawable.signature_shield_check_active,
    R.drawable.signature_shield_off to R.drawable.signature_shield_off_active,
    R.drawable.signature_power to R.drawable.signature_power_active,
    R.drawable.signature_download to R.drawable.signature_download_active,
    R.drawable.signature_upload to R.drawable.signature_upload_active,
    R.drawable.signature_location_pin to R.drawable.signature_location_pin_active,
    R.drawable.signature_server to R.drawable.signature_server_active,
    R.drawable.signature_crown to R.drawable.signature_crown_active,
    R.drawable.signature_plan to R.drawable.signature_plan_active,
    R.drawable.signature_redeem to R.drawable.signature_redeem_active,
    R.drawable.signature_gift to R.drawable.signature_gift_active,
    R.drawable.signature_clock to R.drawable.signature_clock_active,
    R.drawable.signature_calendar to R.drawable.signature_calendar_active,
    R.drawable.signature_devices to R.drawable.signature_devices_active,
    R.drawable.signature_phone to R.drawable.signature_phone_active,
    R.drawable.signature_camera to R.drawable.signature_camera_active,
    R.drawable.signature_edit to R.drawable.signature_edit_active,
    R.drawable.signature_check to R.drawable.signature_check_active,
    R.drawable.signature_close to R.drawable.signature_close_active,
    R.drawable.signature_chevron_left to R.drawable.signature_chevron_left_active,
    R.drawable.signature_chevron_right to R.drawable.signature_chevron_right_active,
    R.drawable.signature_chevron_down to R.drawable.signature_chevron_down_active,
    R.drawable.signature_plus to R.drawable.signature_plus_active,
    R.drawable.signature_minus to R.drawable.signature_minus_active,
    R.drawable.signature_refresh to R.drawable.signature_refresh_active,
    R.drawable.signature_copy to R.drawable.signature_copy_active,
    R.drawable.signature_paste to R.drawable.signature_paste_active,
    R.drawable.signature_info to R.drawable.signature_info_active,
    R.drawable.signature_warning to R.drawable.signature_warning_active,
    R.drawable.signature_support to R.drawable.signature_support_active,
    R.drawable.signature_chat to R.drawable.signature_chat_active,
    R.drawable.signature_eye to R.drawable.signature_eye_active,
    R.drawable.signature_eye_off to R.drawable.signature_eye_off_active,
    R.drawable.signature_logout to R.drawable.signature_logout_active,
    R.drawable.signature_filter to R.drawable.signature_filter_active,
    R.drawable.signature_favorite to R.drawable.signature_favorite_active,
    R.drawable.signature_wifi to R.drawable.signature_wifi_active,
    R.drawable.signature_network to R.drawable.signature_network_active,
    R.drawable.signature_notification to R.drawable.signature_notification_active,
    R.drawable.signature_privacy to R.drawable.signature_privacy_active,
    R.drawable.signature_qr to R.drawable.signature_qr_active,
    R.drawable.signature_more to R.drawable.signature_more_active,
    R.drawable.signature_connect to R.drawable.signature_connect_active,
)
