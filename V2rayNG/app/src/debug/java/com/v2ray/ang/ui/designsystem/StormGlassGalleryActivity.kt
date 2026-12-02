package com.v2ray.ang.ui.designsystem

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.v2ray.ang.R
import com.v2ray.ang.handler.CatalogLocation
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
        setContent { GalleryTheme { StormGallery() } }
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
                    StormAsset(R.drawable.storm_brand_7_gold, Modifier.size(36.dp))
                    StormAsset(R.drawable.storm_brand_7_white, Modifier.size(36.dp))
                    StormAsset(R.drawable.storm_brand_7_black, Modifier.size(36.dp))
                    StormGlassIconButton(R.drawable.storm_crown_gold, stringResource(R.string.title_donate),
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
        items(galleryResources, key = { it }) { id ->
            StormGlassCard(Modifier.fillMaxWidth()) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StormAsset(id, Modifier.size(38.dp))
                    Text(context.resources.getResourceEntryName(id).removePrefix("storm_"), color = StormColors.Text)
                }
            }
        }
    }
}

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

private val galleryResources = listOf(
    R.drawable.storm_brand_7_black,
    R.drawable.storm_brand_7_gold,
    R.drawable.storm_brand_7_white,
    R.drawable.storm_crown_gold,
    R.drawable.storm_ic_account,
    R.drawable.storm_ic_back,
    R.drawable.storm_ic_bolt,
    R.drawable.storm_ic_check,
    R.drawable.storm_ic_close,
    R.drawable.storm_ic_connect,
    R.drawable.storm_ic_copy,
    R.drawable.storm_ic_download,
    R.drawable.storm_ic_eye,
    R.drawable.storm_ic_eye_off,
    R.drawable.storm_ic_filter,
    R.drawable.storm_ic_forward,
    R.drawable.storm_ic_gauge,
    R.drawable.storm_ic_globe,
    R.drawable.storm_ic_home,
    R.drawable.storm_ic_info,
    R.drawable.storm_ic_location,
    R.drawable.storm_ic_lock,
    R.drawable.storm_ic_menu,
    R.drawable.storm_ic_radio_off,
    R.drawable.storm_ic_radio_on,
    R.drawable.storm_ic_refresh,
    R.drawable.storm_ic_search,
    R.drawable.storm_ic_server,
    R.drawable.storm_ic_settings,
    R.drawable.storm_ic_shield_check,
    R.drawable.storm_ic_shield_x,
    R.drawable.storm_ic_star,
    R.drawable.storm_ic_timer,
    R.drawable.storm_ic_upload,
    R.drawable.storm_ic_warning,
    R.drawable.storm_ic_wifi,
    R.drawable.storm_ping_cyan_0,
    R.drawable.storm_ping_cyan_1,
    R.drawable.storm_ping_cyan_2,
    R.drawable.storm_ping_cyan_3,
    R.drawable.storm_ping_cyan_4,
    R.drawable.storm_ping_cyan_5,
    R.drawable.storm_ping_gold_0,
    R.drawable.storm_ping_gold_1,
    R.drawable.storm_ping_gold_2,
    R.drawable.storm_ping_gold_3,
    R.drawable.storm_ping_gold_4,
    R.drawable.storm_ping_gold_5,
    R.drawable.storm_ping_green_0,
    R.drawable.storm_ping_green_1,
    R.drawable.storm_ping_green_2,
    R.drawable.storm_ping_green_3,
    R.drawable.storm_ping_green_4,
    R.drawable.storm_ping_green_5,
    R.drawable.storm_ping_red_0,
    R.drawable.storm_ping_red_1,
    R.drawable.storm_ping_red_2,
    R.drawable.storm_ping_red_3,
    R.drawable.storm_ping_red_4,
    R.drawable.storm_ping_red_5,
    R.drawable.storm_premium_circle_active,
    R.drawable.storm_premium_circle_default,
    R.drawable.storm_premium_rounded_active,
    R.drawable.storm_premium_rounded_default,
)
