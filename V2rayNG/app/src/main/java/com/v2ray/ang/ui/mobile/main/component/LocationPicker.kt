package com.v2ray.ang.ui.mobile.main.component

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.handler.CatalogLocation
import com.v2ray.ang.vm.LocationDashboardState

private val Glass = Brush.verticalGradient(listOf(Color(0x99546F84), Color(0xE8071117), Color(0xDB02080C)))
private val GoldGlass = Brush.verticalGradient(listOf(Color(0xD68D5B0A), Color(0xF41C1508), Color(0xFF553505)))
private val Steel = Brush.linearGradient(listOf(Color(0xFFD8E9FC), Color(0xFF405361), Color(0x8E326E8E)))
private val GoldRim = Brush.verticalGradient(listOf(Color(0xFFFFF3A5), Color(0xFFFFB300), Color(0xFF9A5907), Color(0xFFFFD75B)))
private val Muted = Color(0xFFD5E0EA)
private val SignalGreen = Color(0xFF5AF077)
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
    onDonate: () -> Unit,
) {
    val search = rememberTextFieldState()
    var filter by rememberSaveable { mutableStateOf(LocationFilter.ALL) }
    val groups = remember(state.locations) {
        state.locations.groupBy { it.code }.values.sortedBy { it.first().country }
    }
    val country = groups.firstOrNull { it.first().code == countryCode }
    val clock = stormClock()
    val cold = remember { mutableFloatStateOf(0f) }

    Box(Modifier.fillMaxSize().background(Color(0xFF02070C)), contentAlignment = Alignment.TopCenter) {
        StormWeather(clock, cold, .415f, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color(0x33000A16), .40f to Color(0xAE00070C), .78f to Color(0x9E000609), 1f to Color(0x21000000)
        )))
        Column(
            Modifier.safeDrawingPadding().widthIn(max = 485.dp).fillMaxSize().padding(horizontal = 16.dp, vertical = 7.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                LocationIconButton(R.drawable.ic_arrow_back_24dp, stringResource(R.string.acc_back), onBack)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(stringResource(R.string.locations_title), color = StormWhite, fontSize = 23.sp,
                        fontWeight = FontWeight.SemiBold, letterSpacing = (-.65).sp, lineHeight = 26.sp)
                    Text(
                        if (country == null) stringResource(R.string.locations_choose_country)
                        else stringResource(R.string.locations_choose_city, country.first().country),
                        color = Muted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2,
                    )
                }
                LocationIconButton(R.drawable.ic_refresh_24dp, stringResource(R.string.locations_refresh), onRefresh,
                    active = state.refreshing || state.loading, compact = true)
                IconButton(onClick = onDonate, modifier = Modifier.size(40.dp).clip(CircleShape)
                    .background(Glass).border(.7.dp, Steel, CircleShape)) {
                    val donateLabel = stringResource(R.string.title_donate)
                    StormIcon(IconMark.Crown, StormGold, Modifier.size(22.dp), description = donateLabel)
                }
            }

            when {
                state.locations.isEmpty() -> Text(
                    stringResource(when {
                        state.loading -> R.string.connection_test_testing
                        state.loadFailed -> R.string.locations_load_failed
                        else -> R.string.locations_empty
                    }),
                    color = StormWhite, modifier = Modifier.padding(vertical = 22.dp),
                )

                country == null -> {
                    LocationSearch(search)
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.fillMaxWidth()) {
                        LocationChip(stringResource(R.string.locations_all, groups.size), filter == LocationFilter.ALL,
                            LocationFilter.ALL, Modifier.weight(.91f)) { filter = LocationFilter.ALL }
                        LocationChip(stringResource(R.string.locations_recommended), filter == LocationFilter.RECOMMENDED,
                            LocationFilter.RECOMMENDED, Modifier.weight(1.34f)) { filter = LocationFilter.RECOMMENDED }
                        LocationChip(stringResource(R.string.locations_low_ping), filter == LocationFilter.LOW,
                            LocationFilter.LOW, Modifier.weight(.99f)) { filter = LocationFilter.LOW }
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
                            columns = GridCells.Fixed(5),
                            horizontalArrangement = Arrangement.spacedBy(3.dp),
                            verticalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            items(visible, key = { it.first().code }) { group ->
                                val item = group.first()
                                CountryTile(item, group.any { it.id == selected }) { onCountry(item.code) }
                            }
                        }
                        if (visible.isEmpty()) Text(stringResource(R.string.locations_no_results), color = Muted,
                            modifier = Modifier.align(Alignment.TopCenter).padding(18.dp))
                    }
                    if (state.fastestFailed) Text(stringResource(R.string.locations_ping_failed), color = StormGold, fontSize = 12.sp)
                    LocationAction(
                        stringResource(if (state.findingFastest) R.string.locations_finding_fastest else R.string.locations_fastest),
                        enabled = !state.findingFastest && state.testing == null,
                        working = state.findingFastest,
                        modifier = Modifier.align(Alignment.CenterHorizontally),
                        onClick = onFastest,
                    )
                }

                else -> {
                    val locations = remember(country) { country.sortedBy { it.city } }
                    val highlighted = locations.firstOrNull { it.id == selected } ?: locations.first()
                    CountryHeader(locations.first(), locations.size)
                    LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(locations, key = CatalogLocation::id) { city ->
                            LocationRow(city.city, state.gateway[city.id]?.takeIf { it > 0 },
                                state.refreshing && city.id !in state.gateway, city.id == highlighted.id) { onSelect(city.id) }
                        }
                    }
                    LocationAction(stringResource(R.string.locations_select_city, highlighted.city),
                        modifier = Modifier.align(Alignment.CenterHorizontally), onClick = { onSelect(highlighted.id) })
                }
            }
        }
    }
}

@Composable
private fun LocationSearch(search: TextFieldState) {
    BasicTextField(
        state = search, lineLimits = TextFieldLineLimits.SingleLine,
        modifier = Modifier.fillMaxWidth().height(43.dp),
        textStyle = TextStyle(color = StormWhite, fontSize = 14.sp),
        cursorBrush = SolidColor(StormCyan),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        decorator = { input ->
            Row(
                Modifier.fillMaxSize().clip(CircleShape).background(Glass).border(.8.dp, Steel, CircleShape)
                    .padding(horizontal = 15.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(11.dp),
            ) {
                Icon(painterResource(R.drawable.ic_search_24dp), null, tint = StormWhite, modifier = Modifier.size(21.dp))
                Box(Modifier.weight(1f)) {
                    if (search.text.isEmpty()) Text(stringResource(R.string.locations_search), color = StormWhite, fontSize = 14.sp)
                    input()
                }
            }
        },
    )
}

@Composable
private fun LocationIconButton(icon: Int, label: String, onClick: () -> Unit, active: Boolean = false, compact: Boolean = false) {
    val size = if (compact) 35.dp else 41.dp
    IconButton(onClick = onClick, enabled = !active,
        modifier = Modifier.size(size).clip(CircleShape).background(Glass).border(.7.dp, Steel, CircleShape)) {
        if (active) CircularProgressIndicator(Modifier.size(15.dp), color = StormCyan, strokeWidth = 2.dp)
        else Icon(painterResource(icon), label, tint = StormWhite, modifier = Modifier.size(if (compact) 17.dp else 22.dp))
    }
}

@Composable
private fun LocationChip(label: String, selected: Boolean, kind: LocationFilter, modifier: Modifier, onClick: () -> Unit) {
    Row(
        modifier.height(34.dp).clip(CircleShape).background(if (selected) GoldGlass else Glass)
            .border(.85.dp, if (selected) GoldRim else Steel, CircleShape)
            .selectable(selected, role = Role.Tab, onClick = onClick).padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
    ) {
        when (kind) {
            LocationFilter.RECOMMENDED -> Text("★", color = StormGold, fontSize = 15.sp)
            LocationFilter.LOW -> SignalBars(20, Modifier.size(15.dp), litColor = SignalGreen)
            LocationFilter.ALL -> Unit
        }
        Text(label, color = StormWhite, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CountryTile(item: CatalogLocation, selected: Boolean, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().height(77.dp).clip(RoundedCornerShape(10.dp))
            .clickable(role = Role.Button, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        FlagBadge(item.code, selected, Modifier.size(55.dp))
        Text(item.country, color = StormWhite, fontSize = 10.5.sp, lineHeight = 11.sp, maxLines = 2,
            letterSpacing = (-.18).sp, fontWeight = FontWeight.Medium, textAlign = TextAlign.Center,
            overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun CountryHeader(country: CatalogLocation, count: Int) {
    val shape = RoundedCornerShape(20.dp)
    Box(Modifier.fillMaxWidth().height(112.dp).clip(shape).background(Glass).border(.8.dp, Steel, shape)) {
        Image(
            painterResource(if (country.code == "DE") R.drawable.location_germany_storm else R.drawable.ligh7ning_storm),
            contentDescription = null, modifier = Modifier.fillMaxSize(), contentScale = ContentScale.Crop,
        )
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(
            0f to Color(0xE703080E), .48f to Color(0xAD040C16), 1f to Color.Transparent
        )))
        Row(Modifier.fillMaxSize().padding(horizontal = 13.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FlagBadge(country.code, true, Modifier.size(76.dp))
            Column(Modifier.weight(1f)) {
                Text(country.country, color = StormWhite, fontSize = 22.sp, lineHeight = 26.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = (-.4).sp)
                Text(pluralStringResource(R.plurals.locations_count, count, count), color = StormWhite, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun LocationRow(name: String, ping: Long?, pending: Boolean, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(17.dp)
    Row(
        Modifier.fillMaxWidth().height(51.dp).clip(shape).background(if (selected) GoldGlass else Glass)
            .border(1.dp, if (selected) GoldRim else Steel, shape)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ServerIcon(Modifier.size(21.dp))
        Column(Modifier.weight(1f)) {
            Text(name, color = StormWhite, fontSize = 15.sp, lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(pluralStringResource(R.plurals.locations_server_count, 1, 1), color = Muted, fontSize = 11.sp)
        }
        SignalBars(ping, Modifier.width(22.dp).height(15.dp), litColor = SignalGreen)
        Text(if (ping != null) stringResource(R.string.server_test_delay_value, ping) else if (pending) "…" else "–",
            color = StormWhite, fontSize = 12.sp, maxLines = 1)
        Box(Modifier.size(21.dp).border(1.4.dp, if (selected) GoldRim else Steel, CircleShape),
            contentAlignment = Alignment.Center) {
            if (selected) Box(Modifier.size(10.dp).clip(CircleShape).background(StormGold))
        }
    }
}

@Composable
private fun ServerIcon(modifier: Modifier) {
    Canvas(modifier) {
        val width = size.width
        val height = size.height
        val stroke = Stroke(width * .085f)
        drawOval(StormWhite, Offset(width * .07f, height * .06f), Size(width * .86f, height * .26f), style = stroke)
        drawLine(StormWhite, Offset(width * .07f, height * .19f), Offset(width * .07f, height * .81f), stroke.width)
        drawLine(StormWhite, Offset(width * .93f, height * .19f), Offset(width * .93f, height * .81f), stroke.width)
        for (top in listOf(.35f, .67f)) {
            drawArc(StormWhite, 0f, 180f, false, Offset(width * .07f, height * top),
                Size(width * .86f, height * .26f), style = stroke)
        }
    }
}

@Composable
private fun LocationAction(
    label: String,
    modifier: Modifier,
    enabled: Boolean = true,
    working: Boolean = false,
    onClick: () -> Unit,
) {
    Box(modifier.fillMaxWidth(.88f).height(51.dp)
        .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0x6CFF9B05), Color.Transparent)), CircleShape)
        .padding(3.dp).clip(CircleShape).background(GoldGlass).border(1.4.dp, GoldRim, CircleShape)
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (working) CircularProgressIndicator(Modifier.size(17.dp), color = StormGold, strokeWidth = 2.dp)
            else StormInsignia(Modifier.size(22.dp))
            Text(label, color = StormWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
