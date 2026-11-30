package com.v2ray.ang.ui.mobile.main.component

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.dto.entities.ProfileItem
import com.v2ray.ang.dto.entities.ServersCache
import com.v2ray.ang.enums.EConfigType
import com.v2ray.ang.extension.toSpeedString
import com.v2ray.ang.dto.DashboardTraffic
import kotlinx.coroutines.delay
import java.util.Locale

private val Frost = Color(0xFFAFBEC9)
private val GlassRim = Color(0xFF49606D)
private val Night = Color(0xFF050B11)
private val Glass = Brush.verticalGradient(listOf(Color(0xEE37505F), Color(0xEC14222A), Color(0xF7081016)))
private val DarkGlass = Brush.verticalGradient(listOf(Color(0xF1202D35), Color(0xF0060D13), Color(0xFC03090D)))

@Composable
internal fun StormDashboard(
    phase: StormPhase,
    statusDetail: String?,
    profile: ServersCache?,
    traffic: DashboardTraffic,
    connectedAt: Long?,
    isRunning: Boolean,
    onToggle: () -> Unit,
    onProfiles: () -> Unit,
    onSettings: () -> Unit,
    onDonate: () -> Unit,
    onInsights: () -> Unit,
    onAbout: () -> Unit,
) {
    val clock = stormClock()
    val connected = phase == StormPhase.CONNECTED
    val warmth = animateFloatAsState(if (connected) 1f else 0f, tween(570), label = "Ring temperature")
    Box(Modifier.fillMaxSize().background(Night)) {
        StormWeather(clock, warmth, .515f, Modifier.fillMaxSize())
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            val pageHeight = maxHeight.coerceAtLeast(565.dp)
            val inset = if (maxWidth < 350.dp) 14.dp else 21.dp
            val dialSize = (maxWidth * .705f).coerceIn(184.dp, 269.dp)
            val scroll = rememberScrollState()
            Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 440.dp).fillMaxWidth().height(pageHeight).padding(horizontal = inset)) {
                    StormHeader(
                        phase, statusDetail, onSettings, onDonate, Modifier
                            .fillMaxWidth().offset(y = 9.dp)
                    )
                    if (connected) {
                        StormTimer(connectedAt, Modifier.align(Alignment.TopCenter).offset(y = pageHeight * .092f))
                    }
                    TrafficCards(
                        if (connected) traffic else DashboardTraffic(),
                        Modifier.align(Alignment.TopCenter).widthIn(max = 349.dp).fillMaxWidth(.93f)
                            .offset(y = pageHeight * (if (connected) .17f else .111f))
                    )

                    val buttonLabel = stringResource(when (phase) {
                        StormPhase.OFF -> R.string.storm_connect
                        StormPhase.CONNECTING -> R.string.storm_connecting
                        StormPhase.CONNECTED -> R.string.storm_disconnect
                    })
                    val buttonDescription = stringResource(if (isRunning) R.string.acc_stop else R.string.acc_start)
                    Box(Modifier.align(Alignment.TopCenter).offset(y = pageHeight * .515f - dialSize / 2)
                        .size(dialSize), contentAlignment = Alignment.Center) {
                        StormDialArt(clock, warmth, phase, Modifier.fillMaxSize())
                        Column(
                            modifier = Modifier.size(dialSize * .83f).clip(CircleShape)
                                .clickable(role = Role.Button, onClick = onToggle)
                                .semantics { contentDescription = buttonDescription },
                            verticalArrangement = Arrangement.Center,
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            StormInsignia(Modifier.size(dialSize * .36f))
                            Spacer(Modifier.height(8.dp))
                            Text(buttonLabel, color = StormWhite, fontSize = 14.sp, fontWeight = FontWeight.Medium,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    StormServerCard(
                        profile = profile,
                        onClick = onProfiles,
                        modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 360.dp).fillMaxWidth()
                            .offset(y = pageHeight * .751f)
                    )
                    StormNavigation(
                        onInsights, onProfiles, onAbout,
                        Modifier.align(Alignment.BottomCenter).widthIn(max = 332.dp).fillMaxWidth(.94f)
                            .padding(bottom = 9.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun StormHeader(
    phase: StormPhase,
    statusDetail: String?,
    onSettings: () -> Unit,
    onDonate: () -> Unit,
    modifier: Modifier,
) {
    val status = stringResource(when (phase) {
        StormPhase.OFF -> R.string.storm_off
        StormPhase.CONNECTING -> R.string.storm_connecting
        StormPhase.CONNECTED -> R.string.storm_connected
    })
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(DarkGlass).border(.8.dp, GlassRim, CircleShape),
            contentAlignment = Alignment.Center) {
            StormIcon(IconMark.Shield, if (phase == StormPhase.CONNECTED) StormCyan else StormWhite, Modifier.size(21.dp),
                checked = phase == StormPhase.CONNECTED)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(stringResource(R.string.storm_status), color = Frost, fontSize = 11.sp, maxLines = 1)
            Text(status, color = StormWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (statusDetail != null && phase == StormPhase.CONNECTING && statusDetail != status) {
                Text(statusDetail, color = Frost, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Row(Modifier.clip(CircleShape).background(DarkGlass).border(.8.dp, GlassRim, CircleShape)) {
            HeaderIcon(IconMark.Settings, stringResource(R.string.title_settings), StormWhite, onSettings)
            HeaderIcon(IconMark.Crown, stringResource(R.string.title_donate), StormGold, onDonate)
        }
    }
}

@Composable
private fun HeaderIcon(mark: IconMark, description: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) { StormIcon(mark, tint, Modifier.size(20.dp)) }
}

@Composable
private fun StormTimer(connectedAt: Long?, modifier: Modifier) {
    val seconds by produceState(0L, connectedAt) {
        if (connectedAt != null) {
            while (true) {
                value = ((SystemClock.elapsedRealtime() - connectedAt) / 1000).coerceAtLeast(0)
                delay(500)
            }
        }
    }
    val time = String.format(Locale.ROOT, "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    Text(time, color = StormCyan, fontSize = 28.sp, letterSpacing = 1.sp, fontWeight = FontWeight.Bold,
        modifier = modifier)
}

@Composable
private fun TrafficCards(traffic: DashboardTraffic, modifier: Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        TrafficCard(stringResource(R.string.storm_download), traffic.download, true, Modifier.weight(1f))
        TrafficCard(stringResource(R.string.storm_upload), traffic.upload, false, Modifier.weight(1f))
    }
}

@Composable
private fun TrafficCard(label: String, value: Long, down: Boolean, modifier: Modifier) {
    // Rounded outside lower corners give the two panels the outline of the reference.
    val shape = if (down) RoundedCornerShape(12.dp, 12.dp, 12.dp, 43.dp)
        else RoundedCornerShape(12.dp, 12.dp, 43.dp, 12.dp)
    val tint = if (down) StormCyan else StormGold
    val border = Brush.linearGradient(listOf(GlassRim, tint.copy(alpha = .8f), GlassRim.copy(alpha = .5f)))
    Column(modifier.height(65.dp).clip(shape).background(Glass).border(.8.dp, border, shape),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = StormWhite, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StormIcon(if (down) IconMark.Download else IconMark.Upload, tint, Modifier.size(18.dp))
            Text(value.toSpeedString(), color = StormWhite, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StormServerCard(profile: ServersCache?, onClick: () -> Unit, modifier: Modifier) {
    val code = profile?.profile?.aetherPsiphonRegion?.trim()?.uppercase(Locale.ROOT)
        ?.takeIf { it.length == 2 && it.all { letter -> letter in 'A'..'Z' } }
    val flag = code?.let { country ->
        country.map { String(Character.toChars(0x1F1E6 + (it - 'A'))) }.joinToString("")
    }
    val heading = profile?.profile?.remarks?.takeIf { it.isNotBlank() } ?: stringResource(R.string.storm_choose_profile)
    val country = code?.let { Locale.Builder().setRegion(it).build().getDisplayCountry(Locale.getDefault()) }
    val host = profile?.profile?.server?.takeIf { it.isNotBlank() }
    val ping = profile?.testDelayMillis?.takeIf { it > 0 }
    val profilesDescription = stringResource(R.string.storm_profiles)
    Row(
        modifier.height(61.dp).clip(CircleShape).background(DarkGlass)
            .border(1.dp, Brush.linearGradient(listOf(StormCyan.copy(alpha = .61f), GlassRim, GlassRim)), CircleShape)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = profilesDescription }
            .padding(start = 9.dp, end = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(41.dp).clip(CircleShape).background(Color(0xFF142934)).border(.65.dp, GlassRim, CircleShape),
            contentAlignment = Alignment.Center) {
            if (flag != null) {
                Text(flag, fontSize = 30.sp)
            } else {
                StormIcon(IconMark.Globe, StormCyan, Modifier.size(21.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp)) {
            Text(heading, color = StormWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (host != null || country != null) {
                Text(host ?: country.orEmpty(), color = Frost, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
        if (profile != null) {
            SignalBars(ping, Modifier.width(28.dp).height(21.dp))
            Spacer(Modifier.width(6.dp))
            Text(ping?.let { stringResource(R.string.server_test_delay_value, it) } ?: "–",
                fontSize = 11.sp, color = StormWhite, maxLines = 1)
            Spacer(Modifier.width(10.dp))
        }
        StormIcon(IconMark.Chevron, StormWhite, Modifier.size(15.dp))
    }
}

@Composable
private fun SignalBars(ping: Long?, modifier: Modifier) {
    val lit = when {
        ping == null -> 0
        ping < 90 -> 5
        ping < 160 -> 4
        ping < 260 -> 3
        else -> 2
    }
    Canvas(modifier) {
        val gap = size.width / 6f
        repeat(5) { index ->
            val barHeight = size.height * (.23f + index * .18f)
            drawRoundRect(if (index < lit) StormCyan else GlassRim,
                Offset(gap * .4f + index * gap, size.height - barHeight), Size(gap * .56f, barHeight),
                androidx.compose.ui.geometry.CornerRadius(gap * .16f))
        }
    }
}

@Composable
private fun StormNavigation(onInsights: () -> Unit, onProfiles: () -> Unit, onAbout: () -> Unit, modifier: Modifier) {
    Row(modifier.height(57.dp).clip(CircleShape).background(DarkGlass).border(.9.dp, GlassRim, CircleShape)
        .padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        // The home pill is a selected destination, so no duplicate navigation action is needed.
        NavigationMark(IconMark.Home, stringResource(R.string.storm_home), null, Modifier.weight(1.45f))
        NavigationMark(IconMark.Gauge, stringResource(R.string.storm_insights), onInsights, Modifier.weight(1f))
        NavigationMark(IconMark.Globe, stringResource(R.string.storm_profiles), onProfiles, Modifier.weight(1f))
        NavigationMark(IconMark.Person, stringResource(R.string.title_about), onAbout, Modifier.weight(1f))
    }
}

@Composable
private fun NavigationMark(mark: IconMark, description: String, onClick: (() -> Unit)?, modifier: Modifier) {
    val selected = onClick == null
    val surface = if (selected) Brush.verticalGradient(listOf(Color(0xFF103749), Color(0xFF021521), Color(0xFF07516B)))
        else DarkGlass
    val target = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Box(
        modifier.fillMaxSize().clip(CircleShape).background(surface)
            .border(.7.dp, if (selected) StormCyan.copy(alpha = .63f) else GlassRim.copy(alpha = .7f), CircleShape)
            .then(target).semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        StormIcon(mark, StormWhite, Modifier.size(if (selected) 21.dp else 20.dp))
    }
}

private enum class IconMark { Home, Gauge, Globe, Person, Settings, Crown, Shield, Upload, Download, Chevron }

@Composable
private fun StormIcon(mark: IconMark, color: Color, modifier: Modifier, checked: Boolean = false) {
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        fun p(x: Float, y: Float) = Offset(x * unit, y * unit)
        val stroke = Stroke(1.65f * unit, cap = StrokeCap.Round)
        fun line(x: Float, y: Float, toX: Float, toY: Float) {
            drawLine(color, p(x, y), p(toX, toY), stroke.width, StrokeCap.Round)
        }
        fun outline(vararg v: Float, fill: Boolean = false) {
            val path = Path().apply {
                moveTo(v[0] * unit, v[1] * unit)
                for (i in 2 until v.size step 2) lineTo(v[i] * unit, v[i + 1] * unit)
                close()
            }
            if (fill) drawPath(path, color) else drawPath(path, color, style = stroke)
        }
        when (mark) {
            IconMark.Home -> {
                outline(12f, 3f, 22f, 11f, 20f, 21f, 4f, 21f, 2f, 11f)
                line(12f, 20f, 12f, 16f)
            }
            IconMark.Gauge -> {
                drawArc(color, 155f, 230f, false, p(3f, 4f), Size(18f * unit, 18f * unit), style = stroke)
                line(12f, 14f, 16f, 9f)
                drawCircle(color, 1.5f * unit, p(12f, 14f))
            }
            IconMark.Globe -> {
                drawCircle(color, 9.25f * unit, center, style = stroke)
                drawOval(color, p(7.5f, 2.75f), Size(9f * unit, 18.5f * unit), style = stroke)
                line(3f, 12f, 21f, 12f)
                line(5f, 8f, 19f, 8f)
                line(5f, 16f, 19f, 16f)
            }
            IconMark.Person -> {
                drawCircle(color, 10f * unit, center, style = stroke)
                drawCircle(color, 3f * unit, p(12f, 9f), style = stroke)
                drawArc(color, 197f, 146f, false, p(6.5f, 13.3f), Size(11f * unit, 10f * unit), style = stroke)
            }
            IconMark.Settings -> {
                outline(12f, 2f, 21f, 7f, 21f, 17f, 12f, 22f, 3f, 17f, 3f, 7f)
                drawCircle(color, 3.5f * unit, center, style = stroke)
            }
            IconMark.Crown -> outline(1.5f, 6f, 7f, 10f, 12f, 4f, 17f, 10f, 22.5f, 6f,
                20f, 19f, 4f, 19f, fill = true)
            IconMark.Shield -> {
                outline(12f, 2f, 21f, 6f, 20f, 15f, 17f, 20f, 12f, 23f, 7f, 20f, 4f, 15f, 3f, 6f, fill = checked)
                if (checked) {
                    drawLine(Night, p(7f, 12f), p(10f, 15f), stroke.width, StrokeCap.Round)
                    drawLine(Night, p(10f, 15f), p(17f, 8f), stroke.width, StrokeCap.Round)
                } else {
                    line(9f, 9f, 15f, 15f)
                    line(9f, 15f, 15f, 9f)
                }
            }
            IconMark.Upload, IconMark.Download -> {
                val down = mark == IconMark.Download
                val arrow = if (down) 16f else 4f
                val wing = if (down) 11f else 9f
                line(12f, if (down) 4f else 16f, 12f, arrow)
                line(7f, wing, 12f, arrow)
                line(17f, wing, 12f, arrow)
                drawArc(color, if (down) 12f else 192f, 155f, false, p(2.5f, if (down) 5f else 2.5f),
                    Size(19f * unit, 16f * unit), style = stroke)
            }
            IconMark.Chevron -> {
                line(8f, 3f, 17f, 12f)
                line(17f, 12f, 8f, 21f)
            }
        }
    }
}


@Preview(name = "Storm · Disconnected", widthDp = 393, heightDp = 852)
@Composable
private fun StormDisconnectedPreview() = StormDashboardPreview(StormPhase.OFF)

@Preview(name = "Storm · Connecting", widthDp = 393, heightDp = 852)
@Composable
private fun StormConnectingPreview() = StormDashboardPreview(StormPhase.CONNECTING)

@Preview(name = "Storm · Connected", widthDp = 393, heightDp = 852)
@Composable
private fun StormConnectedPreview() = StormDashboardPreview(StormPhase.CONNECTED)

@Composable
private fun StormDashboardPreview(phase: StormPhase) {
    val profile = ProfileItem.create(EConfigType.AETHER).apply {
        remarks = "United States"
        server = "192.0.2.42"
        aetherPsiphonRegion = "US"
    }
    StormDashboard(
        phase = phase,
        statusDetail = null,
        profile = ServersCache("preview", profile, 86),
        traffic = DashboardTraffic(upload = 7_550_000, download = 9_550_000),
        connectedAt = SystemClock.elapsedRealtime() - 3_230_000,
        isRunning = phase != StormPhase.OFF,
        onToggle = {},
        onProfiles = {},
        onSettings = {},
        onDonate = {},
        onInsights = {},
        onAbout = {},
    )
}
