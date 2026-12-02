package com.v2ray.ang.ui.mobile.main.component

import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.handler.CatalogLocation
import com.v2ray.ang.extension.toSpeedString
import com.v2ray.ang.dto.DashboardTraffic
import com.v2ray.ang.ui.designsystem.FlagBadge
import com.v2ray.ang.ui.designsystem.StormAsset
import com.v2ray.ang.ui.designsystem.StormColors
import com.v2ray.ang.ui.designsystem.StormDimensions
import com.v2ray.ang.ui.designsystem.StormGlassIconButton
import com.v2ray.ang.ui.designsystem.StormGlassState
import com.v2ray.ang.ui.designsystem.StormNumerals
import com.v2ray.ang.ui.designsystem.StormPingIndicator
import com.v2ray.ang.ui.designsystem.rememberStormPressScale
import com.v2ray.ang.ui.designsystem.stormGlass
import com.v2ray.ang.ui.mobile.account.midnightGlass
import kotlinx.coroutines.delay
import java.util.Locale

private val Frost = StormColors.Secondary
private val Night = StormColors.Background

@Composable
internal fun StormDashboard(
    phase: StormPhase,
    statusDetail: String?,
    profile: CatalogLocation?,
    ping: Long?,
    traffic: DashboardTraffic,
    connectedAt: Long?,
    isRunning: Boolean,
    onToggle: () -> Unit,
    onProfiles: () -> Unit,
    onSettings: () -> Unit,
    onDonate: () -> Unit,
    onInsights: () -> Unit,
    onAbout: () -> Unit,
    locked: Boolean = false,
) {
    val clock = stormClock(phase != StormPhase.OFF)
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
                        ping = ping,
                        locked = locked,
                        onClick = onProfiles,
                        modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 360.dp).fillMaxWidth()
                            .offset(y = pageHeight * .751f)
                    )
                    StormNavigation(
                        onInsights, onProfiles, onAbout,
                        Modifier.align(Alignment.BottomCenter).widthIn(max = 332.dp).fillMaxWidth(.94f)
                            .padding(bottom = 9.dp),
                        locked = locked,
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
        Box(Modifier.size(44.dp).stormGlass(CircleShape),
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
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            StormGlassIconButton(R.drawable.signature_settings, stringResource(R.string.title_settings), onSettings)
            StormGlassIconButton(R.drawable.signature_crown, stringResource(R.string.title_donate), onDonate, premium = true)
        }
    }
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
    Text(time, color = StormCyan, fontSize = 32.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold, fontFamily = StormNumerals,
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
    Column(modifier.height(65.dp).stormGlass(shape, if (down) StormGlassState.Focused else StormGlassState.Selected),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = StormWhite, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StormIcon(if (down) IconMark.Download else IconMark.Upload, tint, Modifier.size(18.dp))
            Text(value.toSpeedString(), color = StormWhite, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = StormNumerals,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun StormServerCard(profile: CatalogLocation?, ping: Long?, locked: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val visible = profile.takeUnless { locked }
    val heading = visible?.country ?: stringResource(R.string.locations_title)
    val profilesDescription = stringResource(R.string.locations_title)
    val interaction = remember { MutableInteractionSource() }
    val scale by rememberStormPressScale(interaction)
    val surface = if (locked) Modifier.midnightGlass(CircleShape) else Modifier.stormGlass(CircleShape, StormGlassState.Focused)
    Row(
        modifier.height(61.dp).graphicsLayer { scaleX = scale; scaleY = scale }.then(surface)
            .clickable(interaction, indication = null, role = Role.Button, onClick = onClick)
            .semantics { contentDescription = profilesDescription }
            .padding(start = 9.dp, end = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (visible != null) {
            FlagBadge(visible.code, false, Modifier.size(StormDimensions.FlagCompact))
        } else {
            Box(Modifier.size(StormDimensions.FlagCompact).stormGlass(CircleShape),
                contentAlignment = Alignment.Center) {
                StormIcon(if (locked) IconMark.Lock else IconMark.Globe,
                    if (locked) StormColors.Champagne else StormCyan, Modifier.size(21.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp)) {
            Text(heading, color = StormWhite, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (locked || visible != null) {
                Text(if (locked) stringResource(R.string.account_required) else requireNotNull(visible).city,
                    color = if (locked) StormColors.Champagne else Frost, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
        if (visible != null) {
            StormPingIndicator(ping, Modifier.padding(end = 8.dp))
        }
        StormIcon(IconMark.Chevron, StormWhite, Modifier.size(15.dp))
    }
}

@Composable
internal fun StormNavigation(onInsights: () -> Unit, onProfiles: () -> Unit, onAbout: () -> Unit, modifier: Modifier,
    locked: Boolean = false) {
    Row(modifier.height(57.dp).stormGlass(CircleShape)
        .padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        // The home pill is a selected destination, so no duplicate navigation action is needed.
        NavigationMark(IconMark.Home, stringResource(R.string.storm_home), null, Modifier.weight(1.45f))
        NavigationMark(IconMark.Gauge, stringResource(R.string.storm_insights), onInsights, Modifier.weight(1f))
        NavigationMark(if (locked) IconMark.Lock else IconMark.Globe, stringResource(R.string.locations_title),
            onProfiles, Modifier.weight(1f))
        NavigationMark(IconMark.Person, stringResource(R.string.account_title), onAbout, Modifier.weight(1f))
    }
}

@Composable
private fun NavigationMark(mark: IconMark, description: String, onClick: (() -> Unit)?, modifier: Modifier) {
    val selected = onClick == null
    val target = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Box(
        modifier.fillMaxSize().stormGlass(CircleShape, if (selected) StormGlassState.Focused else StormGlassState.Default)
            .then(target).semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        StormAsset(if (selected) R.drawable.signature_home_active else mark.resource,
            Modifier.size(if (selected) 21.dp else 20.dp))
    }
}

private enum class IconMark(val resource: Int) {
    Home(R.drawable.signature_home), Gauge(R.drawable.signature_speed), Globe(R.drawable.signature_locations),
    Person(R.drawable.signature_account), Shield(R.drawable.signature_shield_off), Lock(R.drawable.signature_lock),
    Upload(R.drawable.signature_upload), Download(R.drawable.signature_download), Chevron(R.drawable.signature_chevron_right),
}

@Composable
private fun StormIcon(mark: IconMark, color: Color, modifier: Modifier, checked: Boolean = false) {
    StormAsset(if (checked && mark == IconMark.Shield) R.drawable.signature_shield_check else mark.resource,
        modifier, tint = color)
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
    StormDashboard(
        phase = phase,
        statusDetail = null,
        profile = CatalogLocation("preview", "US", "United States", "New Jersey"),
        ping = 86,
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
