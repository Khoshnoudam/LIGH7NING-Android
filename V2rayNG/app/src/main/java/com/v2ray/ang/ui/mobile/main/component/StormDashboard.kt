package com.v2ray.ang.ui.mobile.main.component

import android.os.SystemClock
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.v2ray.ang.R
import com.v2ray.ang.handler.CatalogLocation
import com.v2ray.ang.extension.toSpeedString
import com.v2ray.ang.dto.DashboardTraffic
import com.v2ray.ang.ui.designsystem.FlagBadge
import com.v2ray.ang.ui.designsystem.StormAsset
import com.v2ray.ang.ui.designsystem.StormDimensions
import com.v2ray.ang.ui.designsystem.StormGlassIconButton
import com.v2ray.ang.ui.designsystem.StormGlassState
import com.v2ray.ang.ui.designsystem.StormNumerals
import com.v2ray.ang.ui.designsystem.StormPingIndicator
import com.v2ray.ang.ui.designsystem.rememberStormPressScale
import com.v2ray.ang.ui.designsystem.stormGlass
import com.v2ray.ang.ui.designsystem.signatureAppearance
import com.v2ray.ang.ui.mobile.account.midnightGlass
import kotlinx.coroutines.delay


@Composable
internal fun StormDashboard(
    phase: StormPhase,
    profile: CatalogLocation?,
    ping: Long?,
    traffic: DashboardTraffic,
    connectedAt: Long?,
    isRunning: Boolean,
    onToggle: () -> Unit,
    onProfiles: () -> Unit,
    onSettings: () -> Unit,
    onSubscription: (() -> Unit)?,
    onInsights: () -> Unit,
    onAbout: (() -> Unit)?,
    locked: Boolean = false,
    insightsSelected: Boolean = false,
) {
    val texture = rememberStormTexture(phase)
    val clock = rememberStormClock(signatureAppearance.isOriginal || phase == StormPhase.CONNECTING)
    val connected = phase == StormPhase.CONNECTED
    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val safeTop = with(density) { WindowInsets.safeDrawing.getTop(this).toDp() }
    val scroll = rememberScrollState()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val fullHeight = maxHeight
        val pageFloor = 570.dp * configuration.fontScale.coerceIn(1f, 1.45f)
        val safeBottom = with(density) { WindowInsets.safeDrawing.getBottom(this).toDp() }
        val pageHeight = (fullHeight - safeTop - safeBottom).coerceAtLeast(pageFloor)
        val rimDiameter = (maxWidth * REFERENCE_RIM_RATIO).coerceAtMost((pageHeight * .42f).coerceAtMost(244.dp))
        val heroCenter = (pageHeight + safeTop + safeBottom) * .5f - safeTop
        StormWeather(phase, clock, safeTop + heroCenter, rimDiameter, scroll, Modifier.fillMaxSize())
        BoxWithConstraints(Modifier.fillMaxSize().safeDrawingPadding(), contentAlignment = Alignment.TopCenter) {
            val inset = if (maxWidth < 350.dp) 14.dp else 21.dp
            val trafficTop = pageHeight * .172f
            val serverTop = pageHeight * .746f
            Box(Modifier.fillMaxSize().verticalScroll(scroll), contentAlignment = Alignment.TopCenter) {
                Box(Modifier.widthIn(max = 440.dp).fillMaxWidth().height(pageHeight).padding(horizontal = inset)) {
                    StormHeader(
                        phase, onSettings, onSubscription, Modifier
                            .fillMaxWidth().offset(y = 9.dp)
                    )
                    StormTimer(phase, connectedAt, Modifier.align(Alignment.TopCenter).offset(y = pageHeight * .086f))
                    TrafficCards(
                        if (connected) traffic else DashboardTraffic(),
                        Modifier.align(Alignment.TopCenter).widthIn(max = 349.dp).fillMaxWidth(.93f)
                            .offset(y = trafficTop)
                    )

                    StormConnectionHero(
                        phase, isRunning, texture, clock, rimDiameter, onToggle,
                        Modifier.align(Alignment.TopCenter).offset(y = heroCenter - rimDiameter / 2),
                    )

                    StormServerCard(
                        profile = profile,
                        ping = ping,
                        locked = locked,
                        onClick = onProfiles,
                        modifier = Modifier.align(Alignment.TopCenter).widthIn(max = 360.dp).fillMaxWidth()
                            .offset(y = serverTop)
                    )
                    StormNavigation(
                        onInsights, onProfiles, onAbout,
                        Modifier.align(Alignment.BottomCenter).widthIn(max = 332.dp).fillMaxWidth(.94f)
                            .padding(bottom = 9.dp),
                        locked = locked, insightsSelected = insightsSelected,
                    )
                }
            }
        }
    }
}

@Composable
private fun StormConnectionHero(
    phase: StormPhase,
    isRunning: Boolean,
    texture: ImageBitmap?,
    clock: State<Float>,
    rimDiameter: Dp,
    onToggle: () -> Unit,
    modifier: Modifier,
) {
    val buttonLabel = stringResource(when (phase) {
        StormPhase.OFF -> R.string.storm_connect
        StormPhase.CONNECTING -> R.string.storm_connecting
        StormPhase.CONNECTED -> R.string.storm_disconnect
        StormPhase.DISCONNECTING -> R.string.storm_disconnecting
    })
    val buttonDescription = stringResource(if (isRunning) R.string.acc_stop else R.string.acc_start)
    val actionState = stringResource(stormStatus(phase))
    val appearance = signatureAppearance
    Box(modifier.size(rimDiameter), contentAlignment = Alignment.Center) {
        if (appearance.isOriginal && texture != null) {
            Image(texture, contentDescription = null, modifier = Modifier.requiredSize(rimDiameter * TEXTURE_OVERSCAN),
                contentScale = ContentScale.Fit)
        } else {
            val edge = if (phase == StormPhase.CONNECTED) appearance.text else appearance.border
            Box(Modifier.fillMaxSize().background(appearance.surface, CircleShape)
                .border(1.dp, edge, CircleShape))
            StormAsset(if (appearance.isLight) R.drawable.bolt_flat_light else R.drawable.bolt_flat_dark,
                Modifier.size(rimDiameter * .60f))
        }
        if (phase == StormPhase.CONNECTING) StormConnectingArc(clock, Modifier.fillMaxSize())
        Box(
            modifier = Modifier.fillMaxSize().clip(CircleShape)
                .clickable(role = Role.Button, onClick = onToggle)
                .semantics {
                    contentDescription = buttonDescription
                    stateDescription = actionState
                },
        )
        Text(
            buttonLabel,
            modifier = Modifier.align(Alignment.TopCenter)
                .offset(y = rimDiameter + 10.dp),
            color = signatureAppearance.text,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = LocalTextStyle.current.copy(shadow = if (signatureAppearance.isOriginal) Shadow(Color(0xF0000000), Offset(0f, 1f), 4f) else null),
        )
    }
}

@StringRes
private fun stormStatus(phase: StormPhase) = when (phase) {
    StormPhase.OFF -> R.string.storm_off
    StormPhase.CONNECTING -> R.string.storm_connecting
    StormPhase.CONNECTED -> R.string.storm_connected
    StormPhase.DISCONNECTING -> R.string.storm_disconnecting
}

@Composable
private fun StormHeader(
    phase: StormPhase,
    onSettings: () -> Unit,
    onSubscription: (() -> Unit)?,
    modifier: Modifier,
) {
    val status = stringResource(stormStatus(phase))
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).stormGlass(CircleShape),
            contentAlignment = Alignment.Center) {
            StormIcon(IconMark.Shield, if (phase == StormPhase.CONNECTED) signatureAppearance.secondary else signatureAppearance.text, Modifier.size(21.dp),
                checked = phase == StormPhase.CONNECTED)
        }
        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
            Text(stringResource(R.string.storm_status), color = signatureAppearance.muted, fontSize = 11.sp, maxLines = 1)
            Text(status, color = signatureAppearance.text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            if (onSubscription != null) {
                StormGlassIconButton(R.drawable.signature_crown, stringResource(R.string.account_overview), onSubscription, premium = true)
            }
            StormGlassIconButton(R.drawable.signature_settings, stringResource(R.string.title_settings), onSettings)
        }
    }
}

@Composable
private fun StormTimer(phase: StormPhase, connectedAt: Long?, modifier: Modifier) {
    val since = when (phase) {
        StormPhase.CONNECTING -> remember { SystemClock.elapsedRealtime() }
        StormPhase.CONNECTED -> connectedAt
        StormPhase.OFF, StormPhase.DISCONNECTING -> null
    }
    val seconds by produceState(0L, since) {
        value = 0L
        if (since != null) {
            while (true) {
                val elapsed = (SystemClock.elapsedRealtime() - since).coerceAtLeast(0)
                value = elapsed / 1000
                delay(1000 - elapsed % 1000)
            }
        }
    }
    val time = String.format(LocalConfiguration.current.locales[0], "%02d:%02d:%02d", seconds / 3600, seconds / 60 % 60, seconds % 60)
    val tint = if (since == null && phase != StormPhase.CONNECTED) signatureAppearance.text else signatureAppearance.secondary
    Text(time, color = tint, fontSize = 32.sp, letterSpacing = 1.sp, fontWeight = FontWeight.SemiBold, fontFamily = StormNumerals,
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
    val tint = if (down) signatureAppearance.secondary else signatureAppearance.accent
    Column(modifier.height(65.dp).stormGlass(shape, if (down) StormGlassState.Focused else StormGlassState.Selected),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = signatureAppearance.text, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            StormIcon(if (down) IconMark.Download else IconMark.Upload, tint, Modifier.size(18.dp))
            Text(value.toSpeedString(), color = signatureAppearance.text, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, fontFamily = StormNumerals,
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
                    if (locked) signatureAppearance.accent else signatureAppearance.secondary, Modifier.size(21.dp))
            }
        }
        Column(Modifier.weight(1f).padding(start = 10.dp, end = 4.dp)) {
            Text(heading, color = signatureAppearance.text, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (locked || visible != null) {
                Text(if (locked) stringResource(R.string.account_required) else requireNotNull(visible).city,
                    color = if (locked) signatureAppearance.accent else signatureAppearance.muted, fontSize = 11.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis)
            }
        }
        if (visible != null) {
            StormPingIndicator(ping, Modifier.padding(end = 8.dp))
        }
        StormIcon(IconMark.Chevron, signatureAppearance.text, Modifier.size(15.dp))
    }
}

@Composable
internal fun StormNavigation(onInsights: () -> Unit, onProfiles: () -> Unit, onAbout: (() -> Unit)?, modifier: Modifier,
    locked: Boolean = false, insightsSelected: Boolean = false) {
    Row(modifier.height(57.dp).stormGlass(CircleShape)
        .padding(3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        // The home pill is a selected destination, so no duplicate navigation action is needed.
        NavigationMark(IconMark.Home, stringResource(R.string.storm_home), null, Modifier.weight(1.45f), selected = !insightsSelected)
        NavigationMark(IconMark.Gauge, stringResource(R.string.storm_insights), onInsights, Modifier.weight(1f), insightsSelected)
        NavigationMark(if (locked) IconMark.Lock else IconMark.Globe, stringResource(R.string.locations_title),
            onProfiles, Modifier.weight(1f))
        if (onAbout != null) NavigationMark(IconMark.Person, stringResource(R.string.account_title), onAbout, Modifier.weight(1f))
    }
}

@Composable
private fun NavigationMark(mark: IconMark, description: String, onClick: (() -> Unit)?, modifier: Modifier,
    selected: Boolean = onClick == null,
) {
    val target = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Box(
        modifier.fillMaxSize().stormGlass(CircleShape, if (selected) StormGlassState.Focused else StormGlassState.Default)
            .then(target).semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        val resource = when {
            mark == IconMark.Home && selected -> R.drawable.signature_home_active
            mark == IconMark.Gauge && signatureAppearance.isOriginal ->
                if (selected) R.drawable.ic_ping_test_active else R.drawable.ic_ping_test_silver
            else -> mark.resource
        }
        StormAsset(resource, Modifier.size(24.dp))
    }
}

private enum class IconMark(val resource: Int) {
    Home(R.drawable.signature_home), Gauge(R.drawable.ic_ping_test), Globe(R.drawable.signature_locations),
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
        profile = CatalogLocation("preview", "US", "United States", "New Jersey"),
        ping = 86,
        traffic = DashboardTraffic(upload = 7_550_000, download = 9_550_000),
        connectedAt = SystemClock.elapsedRealtime() - 3_230_000,
        isRunning = phase != StormPhase.OFF,
        onToggle = {},
        onProfiles = {},
        onSettings = {},
        onSubscription = {},
        onInsights = {},
        onAbout = {},
    )
}
