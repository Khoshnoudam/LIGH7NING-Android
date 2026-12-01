package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.handler.CatalogLocation
import com.v2ray.ang.vm.LocationDashboardState

private val Panel = Brush.verticalGradient(listOf(Color(0xF32B3B47), Color(0xF010212B), Color(0xF1030B13)))
private val GoldPanel = Brush.verticalGradient(listOf(Color(0xFF504016), Color(0xF01A1910), Color(0xE83B2A0B)))
private val Frame = Color(0xFF536877)
private val Muted = Color(0xFFAABDCB)
private const val LOW_PING_LIMIT = 120L

private enum class LocationFilter { ALL, RECOMMENDED, LOW }

internal fun countryFlag(code: String): String = code.map {
    String(Character.toChars(0x1F1E6 + (it - 'A')))
}.joinToString("")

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
    onDonate: () -> Unit,
) {
    var search by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf(LocationFilter.ALL) }
    val groups = remember(state.locations) {
        state.locations.groupBy { it.code }.values.sortedBy { it.first().country }
    }
    val country = groups.firstOrNull { it.first().code == countryCode }
    val bestCountry = remember(groups, state.gateway) {
        groups.associate { group ->
            group.first().code to group.mapNotNull { state.gateway[it.id]?.takeIf { delay -> delay > 0 } }.minOrNull()
        }
    }
    val recommended = bestCountry.filterValues { it != null }.entries.sortedBy { it.value }.take(6).map { it.key }.toSet()
    val clock = stormClock()
    val cold = remember { mutableFloatStateOf(0f) }

    Box(Modifier.fillMaxSize().background(Color(0xFF03090D)), contentAlignment = Alignment.TopCenter) {
        StormWeather(clock, cold, .59f, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color(0x69010910)))
        Column(
            Modifier.safeDrawingPadding().widthIn(max = 510.dp).fillMaxWidth().padding(horizontal = 17.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                HeaderButton(R.drawable.ic_arrow_back_24dp, stringResource(R.string.acc_back), onBack)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(stringResource(R.string.locations_title), color = StormWhite, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    Text(
                        if (country == null) stringResource(R.string.locations_choose_country)
                        else stringResource(R.string.locations_choose_city, country.first().country),
                        color = Muted, fontSize = 12.sp, maxLines = 2,
                    )
                }
                HeaderButton(R.drawable.ic_restore_24dp, stringResource(R.string.locations_refresh), onRefresh,
                    active = state.refreshing || state.loading)
                HeaderButton(R.drawable.ic_donate_24dp, stringResource(R.string.title_donate), onDonate,
                    tint = StormGold)
            }
            if (state.locations.isEmpty()) {
                Text(
                    stringResource(when {
                        state.loading -> R.string.connection_test_testing
                        state.loadFailed -> R.string.locations_load_failed
                        else -> R.string.locations_empty
                    }),
                    color = StormWhite, modifier = Modifier.padding(vertical = 22.dp)
                )
                return@Column
            }
            if (country == null) {
                OutlinedTextField(
                    value = search,
                    onValueChange = { search = it },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = CircleShape,
                    placeholder = { Text(stringResource(R.string.locations_search), color = Muted) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_search_24dp), null, tint = StormWhite) },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = StormWhite, unfocusedTextColor = StormWhite, cursorColor = StormCyan,
                        focusedBorderColor = StormCyan, unfocusedBorderColor = Frame,
                        focusedContainerColor = Color(0xED0B1820), unfocusedContainerColor = Color(0xCE06131B),
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                    LocationChip(stringResource(R.string.locations_all, groups.size), filter == LocationFilter.ALL, Modifier.weight(1f)) { filter = LocationFilter.ALL }
                    LocationChip(stringResource(R.string.locations_recommended), filter == LocationFilter.RECOMMENDED, Modifier.weight(1.37f)) { filter = LocationFilter.RECOMMENDED }
                    LocationChip(stringResource(R.string.locations_low_ping), filter == LocationFilter.LOW, Modifier.weight(1.12f)) { filter = LocationFilter.LOW }
                }
                Box(
                    Modifier.fillMaxWidth().height(51.dp).clip(CircleShape)
                        .background(GoldPanel).border(1.dp, StormGold, CircleShape)
                        .clickable(enabled = !state.findingFastest && state.testing == null, role = Role.Button, onClick = onFastest),
                    contentAlignment = Alignment.Center,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (state.findingFastest) {
                            CircularProgressIndicator(Modifier.size(19.dp), color = StormGold, strokeWidth = 2.dp)
                        } else {
                            StormInsignia(Modifier.size(23.dp))
                        }
                        Text(stringResource(if (state.findingFastest) R.string.locations_finding_fastest else R.string.locations_fastest),
                            color = StormWhite, fontWeight = FontWeight.SemiBold)
                    }
                }
                if (state.fastestFailed) Text(stringResource(R.string.locations_ping_failed), color = StormGold, fontSize = 12.sp)
                Text(stringResource(R.string.locations_gateway_ping), color = Muted, fontSize = 11.sp)
                val visible = groups.filter { group ->
                    val item = group.first()
                    item.country.contains(search.trim(), ignoreCase = true) && when (filter) {
                        LocationFilter.ALL -> true
                        LocationFilter.RECOMMENDED -> item.code in recommended
                        LocationFilter.LOW -> (bestCountry[item.code] ?: Long.MAX_VALUE) <= LOW_PING_LIMIT
                    }
                }
                LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(visible, key = { it.first().code }) { group ->
                        val first = group.first()
                        LocationRow(
                            first.country, pluralStringResource(R.plurals.locations_count, group.size, group.size), first.code,
                            bestCountry[first.code], state.refreshing, group.any { it.id == selected }, true,
                            onClick = { onCountry(first.code) }
                        )
                    }
                    if (visible.isEmpty()) item {
                        Text(stringResource(R.string.locations_no_results), color = Muted, modifier = Modifier.padding(vertical = 18.dp))
                    }
                }
            } else {
                val first = country.first()
                Row(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Panel)
                        .border(1.dp, Frame, RoundedCornerShape(24.dp)).padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(13.dp),
                ) {
                    FlagBadge(first.code, true, Modifier.size(65.dp))
                    Column {
                        Text(first.country, color = StormWhite, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(pluralStringResource(R.plurals.locations_count, country.size, country.size), color = Muted, fontSize = 13.sp)
                    }
                }
                Text(stringResource(R.string.locations_gateway_ping), color = Muted, fontSize = 11.sp)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    items(country.sortedBy { it.city }, key = CatalogLocation::id) { city ->
                        LocationRow(
                            city.city, null, null, state.gateway[city.id]?.takeIf { it > 0 },
                            state.refreshing && city.id !in state.gateway, city.id == selected, false,
                            onClick = { onSelect(city.id) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HeaderButton(icon: Int, label: String, onClick: () -> Unit, active: Boolean = false, tint: Color = StormWhite) {
    IconButton(onClick = onClick, enabled = !active,
        modifier = Modifier.size(43.dp).border(.7.dp, Frame, CircleShape).clip(CircleShape).background(Panel)) {
        if (active) CircularProgressIndicator(Modifier.size(19.dp), color = StormCyan, strokeWidth = 2.dp)
        else Icon(painterResource(icon), label, tint = tint, modifier = Modifier.size(21.dp))
    }
}

@Composable
private fun FlagBadge(code: String, selected: Boolean, modifier: Modifier) {
    Box(modifier.clip(CircleShape).background(Panel)
        .border(1.2.dp, if (selected) StormGold else StormCyan.copy(alpha = .68f), CircleShape),
        contentAlignment = Alignment.Center) {
        Text(countryFlag(code), fontSize = 28.sp)
    }
}

@Composable
private fun LocationChip(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(modifier.height(41.dp).clip(CircleShape).background(if (selected) GoldPanel else Panel)
        .border(.8.dp, if (selected) StormGold else Frame, CircleShape)
        .clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        Text(label, color = StormWhite, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun LocationRow(
    name: String, subtitle: String?, code: String?, ping: Long?, pending: Boolean,
    selected: Boolean, expand: Boolean, onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth().height(59.dp).clip(shape).background(if (selected) GoldPanel else Panel)
            .border(1.dp, if (selected) StormGold else Frame, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        if (code != null) FlagBadge(code, selected, Modifier.size(39.dp))
        else Icon(painterResource(R.drawable.ic_file_24dp), null, tint = StormWhite, modifier = Modifier.size(25.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = StormWhite, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            if (subtitle != null) Text(subtitle, color = Muted, fontSize = 11.sp)
        }
        SignalBars(ping, Modifier.width(24.dp).height(17.dp))
        Text(
            if (ping != null) stringResource(R.string.server_test_delay_value, ping) else if (pending) "…" else "–",
            color = if (ping != null) StormWhite else Muted, fontSize = 12.sp, maxLines = 1,
        )
        if (expand) {
            Text("›", color = StormWhite, fontSize = 23.sp)
        } else {
            Box(Modifier.size(18.dp).border(1.4.dp, if (selected) StormGold else Muted, CircleShape),
                contentAlignment = Alignment.Center) {
                if (selected) Box(Modifier.size(9.dp).clip(CircleShape).background(StormGold))
            }
        }
    }
}
