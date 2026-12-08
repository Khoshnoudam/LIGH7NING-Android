package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.handler.CatalogLocation
import com.v2ray.ang.ui.designsystem.FlagBadge
import com.v2ray.ang.ui.designsystem.StormAsset
import com.v2ray.ang.ui.designsystem.StormColors
import com.v2ray.ang.ui.designsystem.signatureAppearance
import com.v2ray.ang.ui.designsystem.StormDimensions
import com.v2ray.ang.ui.designsystem.StormGlassButton
import com.v2ray.ang.ui.designsystem.StormGlassCard
import com.v2ray.ang.ui.designsystem.StormGlassIconButton
import com.v2ray.ang.ui.designsystem.StormGlassPill
import com.v2ray.ang.ui.designsystem.StormGlassSearchBar
import com.v2ray.ang.ui.designsystem.StormGlassServerRow
import com.v2ray.ang.ui.designsystem.StormPingIndicator
import com.v2ray.ang.ui.designsystem.rememberStormPressScale
import com.v2ray.ang.vm.LocationDashboardState

private const val LOW_PING_LIMIT = 120L
private enum class LocationFilter { ALL, RECOMMENDED, LOW }

@Composable
internal fun LocationPicker(
    state: LocationDashboardState,
    countryCode: String?,
    selected: String?,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onFastest: () -> Unit,
    onCountry: (String) -> Unit,
    onSelect: (String) -> Unit,
    onDonate: (() -> Unit)?,
) {
    val search = rememberTextFieldState()
    var filter by rememberSaveable { mutableStateOf(LocationFilter.ALL) }
    val groups = remember(state.locations) {
        state.locations.groupBy { it.code }.values.sortedBy { it.first().country }
    }
    val country = groups.firstOrNull { it.first().code == countryCode }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(signatureAppearance.gradient)), contentAlignment = Alignment.TopCenter) {
        if (signatureAppearance.isOriginal) {
            Image(painterResource(R.drawable.ligh7ning_storm), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                0f to StormColors.Background.copy(alpha = .14f), .38f to StormColors.Deep.copy(alpha = .59f),
                .77f to StormColors.Deep.copy(alpha = .5f), 1f to Color.Transparent,
            )))
        }
        Column(
            Modifier.safeDrawingPadding().widthIn(max = 552.dp).fillMaxSize().padding(horizontal = 15.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                StormGlassIconButton(R.drawable.signature_chevron_left, stringResource(R.string.acc_back), onBack)
                Column(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                    Text(stringResource(R.string.locations_title), color = signatureAppearance.text,
                        style = MaterialTheme.typography.titleLarge, lineHeight = 28.sp)
                    Text(
                        if (country == null) stringResource(R.string.locations_choose_country)
                        else stringResource(R.string.locations_choose_city, country.first().country),
                        color = signatureAppearance.muted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2,
                    )
                }
                StormGlassIconButton(R.drawable.signature_refresh, stringResource(R.string.locations_refresh), onRefresh,
                    busy = state.refreshing || state.loading)
                if (onDonate != null) {
                    StormGlassIconButton(R.drawable.signature_crown, stringResource(R.string.account_overview), onDonate, premium = true)
                }
            }

            when {
                state.locations.isEmpty() -> Text(
                    stringResource(when {
                        state.loading -> R.string.connection_test_testing
                        state.loadFailed -> R.string.locations_load_failed
                        else -> R.string.locations_empty
                    }),
                    color = signatureAppearance.text, modifier = Modifier.padding(vertical = 22.dp),
                )

                country == null -> {
                    StormGlassSearchBar(search, stringResource(R.string.locations_search))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        StormGlassPill(stringResource(R.string.locations_all, groups.size), filter == LocationFilter.ALL,
                            Modifier.weight(.9f)) { filter = LocationFilter.ALL }
                        StormGlassPill(stringResource(R.string.locations_recommended), filter == LocationFilter.RECOMMENDED,
                            Modifier.weight(1.34f), leading = {
                                StormAsset(R.drawable.signature_favorite, Modifier.size(15.dp), tint = signatureAppearance.accent)
                            }) { filter = LocationFilter.RECOMMENDED }
                        StormGlassPill(stringResource(R.string.locations_low_ping), filter == LocationFilter.LOW,
                            Modifier.weight(1f), leading = {
                                StormAsset(R.drawable.signature_ping_excellent_4, Modifier.size(15.dp))
                            }) { filter = LocationFilter.LOW }
                    }

                    val bestCountry = remember(groups, state.gateway) {
                        groups.associate { group ->
                            group.first().code to group.mapNotNull { state.gateway[it.id]?.takeIf { delay -> delay > 0 } }.minOrNull()
                        }
                    }
                    val recommended = remember(bestCountry) {
                        bestCountry.filterValues { it != null }.entries.sortedBy { it.value }.take(6).map { it.key }.toSet()
                    }
                    val visible = groups.filter { group ->
                        val item = group.first()
                        item.country.contains(search.text.trim(), ignoreCase = true) && when (filter) {
                            LocationFilter.ALL -> true
                            LocationFilter.RECOMMENDED -> item.code in recommended
                            LocationFilter.LOW -> (bestCountry[item.code] ?: Long.MAX_VALUE) <= LOW_PING_LIMIT
                        }
                    }

                    Box(Modifier.weight(1f).fillMaxWidth()) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 67.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            items(visible, key = { it.first().code }) { group ->
                                val item = group.first()
                                CountryTile(item, group.any { it.id == selected }) { onCountry(item.code) }
                            }
                        }
                        if (visible.isEmpty()) Text(stringResource(R.string.locations_no_results), color = signatureAppearance.muted,
                            modifier = Modifier.align(Alignment.TopCenter).padding(18.dp))
                    }
                    if (state.fastestFailed) Text(stringResource(R.string.locations_ping_failed), color = signatureAppearance.accent, fontSize = 12.sp)
                    StormGlassButton(
                        stringResource(if (state.findingFastest) R.string.locations_finding_fastest else R.string.locations_fastest),
                        enabled = state.testing == null,
                        busy = state.findingFastest,
                        modifier = Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(.88f),
                        onClick = onFastest,
                    )
                }

                else -> {
                    val locations = remember(country) { country.sortedBy { it.city } }
                    val highlighted = locations.firstOrNull { it.id == selected } ?: locations.first()
                    CountryHeader(locations.first(), locations.size)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(locations, key = CatalogLocation::id) { city ->
                            LocationRow(city.city, state.gateway[city.id],
                                state.refreshing && city.id !in state.gateway, city.id == highlighted.id) { onSelect(city.id) }
                        }
                    }
                    StormGlassButton(stringResource(R.string.locations_select_city, highlighted.city),
                        modifier = Modifier.align(Alignment.CenterHorizontally).fillMaxWidth(.88f),
                        onClick = { onSelect(highlighted.id) })
                }
            }
        }
    }
}

@Composable
internal fun CountryTile(item: CatalogLocation, selected: Boolean, onClick: () -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberStormPressScale(interaction)
    Column(
        Modifier.fillMaxWidth().heightIn(min = 75.dp).clip(RoundedCornerShape(10.dp))
            .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
            .padding(bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        FlagBadge(item.code, selected, Modifier.size(StormDimensions.Flag).graphicsLayer { scaleX = scale; scaleY = scale })
        Text(item.country, color = signatureAppearance.text, fontSize = 11.sp, lineHeight = 12.sp, maxLines = 2,
            letterSpacing = (-.2).sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CountryHeader(country: CatalogLocation, count: Int) {
    StormGlassCard(Modifier.fillMaxWidth().heightIn(min = 116.dp)) {
        if (signatureAppearance.isOriginal) {
            Image(
                painterResource(if (country.code == "DE") R.drawable.location_germany_storm else R.drawable.ligh7ning_storm),
                contentDescription = null, modifier = Modifier.matchParentSize(), contentScale = ContentScale.Crop,
            )
            Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                0f to StormColors.Background.copy(alpha = .90f), .48f to StormColors.BackgroundRaised.copy(alpha = .70f),
                1f to Color.Transparent
            )))
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 116.dp).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            FlagBadge(country.code, true, Modifier.size(StormDimensions.FlagHeader))
            Column(Modifier.weight(1f)) {
                Text(country.country, color = signatureAppearance.text, style = MaterialTheme.typography.titleLarge)
                Text(pluralStringResource(R.plurals.locations_count, count, count), color = signatureAppearance.muted, fontSize = 13.sp)
            }
        }
    }
}

@Composable
internal fun LocationRow(name: String, ping: Long?, pending: Boolean, selected: Boolean, onClick: () -> Unit) {
    StormGlassServerRow(selected, onClick) {
        StormAsset(R.drawable.signature_server, Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = signatureAppearance.text, fontSize = 16.sp, lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(pluralStringResource(R.plurals.locations_server_count, 1, 1), color = signatureAppearance.muted, fontSize = 12.sp)
        }
        StormPingIndicator(ping, pending = pending)
        Box(Modifier.size(24.dp).border(1.dp, if (selected) signatureAppearance.accent else signatureAppearance.muted, CircleShape),
            contentAlignment = Alignment.Center) {
            if (selected) StormAsset(R.drawable.signature_check_active, Modifier.size(18.dp))
        }
    }
}
