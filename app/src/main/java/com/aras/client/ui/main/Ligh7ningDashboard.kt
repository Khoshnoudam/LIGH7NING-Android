package com.aras.client.ui.main

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.aras.client.R
import com.aras.client.ui.compose.FlagIcon
import com.aras.client.ui.compose.LocalDarkTheme
import com.aras.client.ui.compose.formatDuration

private val Ink = Color(0xFF050607)
private val Panel = Color(0xFF15181B)
private val Silver = Color(0xFFEDF3F6)
private val Muted = Color(0xFFA8B1B8)
private val Cyan = Color(0xFF31D5FF)
private val Amber = Color(0xFFF4CA63)

private enum class DashboardTab { Home, Tools, Servers, Profile }

private enum class DashboardConnection { Disconnected, Connecting, Connected }

private data class DashboardServer(
    val title: String,
    val address: String? = null,
    val country: String? = null,
    val ping: Long? = null,
)

@Composable
internal fun Ligh7ningRoute(
    viewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val group = remember(ui.selectedGroupId) { viewModel.serversForGroup(ui.selectedGroupId) }
    val servers by group.collectAsStateWithLifecycle()
    val selected = servers.firstOrNull { it.guid == ui.selectedGuid }
    val server = ui.selectedGuid?.let {
        DashboardServer(
            title = selected?.profile?.remarks?.takeIf(String::isNotBlank) ?: viewModel.connectedServerTitle(),
            address = ui.egressIp.takeIf { ui.isRunning },
            country = ui.egressCountry.takeIf { ui.isRunning }
                ?: selected?.testCountryCode ?: selected?.profile?.aetherPsiphonRegion,
            ping = selected?.testDelayMillis,
        )
    }
    val connection = when {
        ui.isRunning -> DashboardConnection.Connected
        ui.isConnecting -> DashboardConnection.Connecting
        else -> DashboardConnection.Disconnected
    }
    var tab by rememberSaveable { mutableStateOf(DashboardTab.Home) }
    var showImport by rememberSaveable { mutableStateOf(false) }
    val readout = rememberSessionReadout(ui.isRunning && tab != DashboardTab.Servers)
    val view = LocalView.current
    val useLightSystemBars = tab == DashboardTab.Servers && !LocalDarkTheme.current
    SideEffect {
        val window = (view.context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = useLightSystemBars
            isAppearanceLightNavigationBars = useLightSystemBars
        }
    }

    LifecycleResumeEffect(viewModel) {
        viewModel.setMainScreenActive(true)
        onPauseOrDispose { viewModel.setMainScreenActive(false) }
    }
    BackHandler(enabled = tab != DashboardTab.Home) { tab = DashboardTab.Home }

    if (tab == DashboardTab.Servers) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            Row(
                Modifier.fillMaxWidth().background(Ink).padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                DashboardIconButton(
                    R.drawable.ic_ligh7ning_home, stringResource(R.string.ligh7ning_home),
                    Silver, { tab = DashboardTab.Home },
                )
                Text(stringResource(R.string.ligh7ning_servers), color = Silver, modifier = Modifier.weight(1f))
                DashboardIconButton(
                    R.drawable.ic_add_24dp, stringResource(R.string.menu_item_add_config),
                    Cyan, { showImport = true },
                )
            }
            Box(Modifier.weight(1f)) {
                MainScreen(viewModel, onAction, onNavigate)
            }
        }
    } else {
        Ligh7ningDashboard(
            connection = connection,
            server = server,
            elapsed = formatDuration(readout.sessionMillis).let { if (it.length == 5) "00:$it" else it },
            download = readout.downRate,
            upload = readout.upRate,
            activeTab = tab,
            onPower = {
                if (ui.selectedGuid == null && !ui.isRunning && !ui.isConnecting) showImport = true
                else onAction(MainAction.ToggleService)
            },
            onSettings = { onNavigate(MainDestination.Settings) },
            onSmartConnect = { onAction(MainAction.SmartConnect) },
            onTab = { tab = it },
        )
    }
    if (showImport) {
        DashboardSheet(stringResource(R.string.menu_item_add_config), { showImport = false }) {
            listOf(
                R.string.menu_item_import_config_clipboard to MainAction.ImportClipboard,
                R.string.menu_item_import_config_local to MainAction.ImportConfigLocal,
                R.string.menu_item_import_config_qrcode to MainAction.ImportQRcode,
                R.string.menu_item_import_config_arasc to MainAction.ImportArascFile,
            ).forEach { (label, action) ->
                SheetRow(stringResource(label)) { showImport = false; onAction(action) }
            }
        }
    }
    if (tab == DashboardTab.Tools) {
        DashboardSheet(stringResource(R.string.ligh7ning_tools), { tab = DashboardTab.Home }) {
            if (ui.isRunning) {
                Text(viewModel.formatStatus(ui.status), color = Muted, modifier = Modifier.padding(vertical = 8.dp))
            }
            SheetRow(stringResource(R.string.ligh7ning_test_current)) {
                onAction(MainAction.TestCurrentServer)
            }
            SheetRow(stringResource(R.string.ligh7ning_test_all)) {
                tab = DashboardTab.Servers
                onAction(MainAction.TestAllServers)
            }
            if (ui.isTesting) {
                SheetRow(stringResource(android.R.string.cancel)) { onAction(MainAction.CancelTesting) }
            }
        }
    }
    if (tab == DashboardTab.Profile) {
        DashboardSheet(stringResource(R.string.ligh7ning_profile), { tab = DashboardTab.Home }) {
            listOf(
                MainDestination.Subscriptions, MainDestination.Settings, MainDestination.Routing,
                MainDestination.PerAppProxy, MainDestination.BackupRestore, MainDestination.Export,
                MainDestination.UserAssets, MainDestination.Logcat, MainDestination.About,
            ).forEach { destination ->
                SheetRow(stringResource(destination.labelRes)) {
                    tab = DashboardTab.Home
                    onNavigate(destination)
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun DashboardSheet(title: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Panel, contentColor = Silver) {
        Column(
            Modifier.fillMaxWidth().navigationBarsPadding().verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 12.dp))
            content()
        }
    }
}

@Composable
private fun SheetRow(title: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 15.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, color = Silver)
        Glyph(R.drawable.ic_chevron_right_24dp, Muted)
    }
}

@Composable
private fun Ligh7ningDashboard(
    connection: DashboardConnection,
    server: DashboardServer?,
    elapsed: String,
    download: Float,
    upload: Float,
    activeTab: DashboardTab,
    onPower: () -> Unit,
    onSettings: () -> Unit,
    onSmartConnect: () -> Unit,
    onTab: (DashboardTab) -> Unit,
) {
    val isConnected = connection == DashboardConnection.Connected
    Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxSize()
                .statusBarsPadding().navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier.size(40.dp).border(1.dp, if (isConnected) Cyan.copy(alpha = .5f) else Panel, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Glyph(R.drawable.ic_ligh7ning_shield, if (isConnected) Cyan else Silver)
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.ligh7ning_status), color = Muted, fontSize = 11.sp)
                    val statusLabel = when (connection) {
                        DashboardConnection.Connected -> R.string.ligh7ning_connected
                        DashboardConnection.Connecting -> R.string.connection_connecting
                        DashboardConnection.Disconnected -> R.string.connection_not_connected
                    }
                    Text(stringResource(statusLabel), color = Silver, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                }
                DashboardIconButton(R.drawable.ic_ligh7ning_hex, stringResource(R.string.title_settings), Silver, onSettings)
                DashboardIconButton(R.drawable.ic_ligh7ning_crown, stringResource(R.string.ligh7ning_smart), Amber, onSmartConnect)
            }
            Spacer(Modifier.height(15.dp))
            if (isConnected) {
                Text(elapsed, color = Cyan, fontWeight = FontWeight.SemiBold, fontSize = 30.sp)
                Spacer(Modifier.height(10.dp))
            }
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                SpeedPanel(Modifier.weight(1f), true, download)
                SpeedPanel(Modifier.weight(1f), false, upload)
            }
            BoxWithConstraints(
                Modifier.fillMaxWidth().weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                val diameter = minOf(maxWidth, maxHeight)
                ConnectControl(connection, onPower, Modifier.size(diameter))
            }
            ServerTile(server) { onTab(DashboardTab.Servers) }
            Spacer(Modifier.height(36.dp))
            Row(
                Modifier.widthIn(max = 340.dp).fillMaxWidth().height(56.dp)
                    .border(1.dp, Color(0xFF303A40), CircleShape)
                    .background(Color(0xFF080D10), CircleShape)
                    .padding(3.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                listOf(
                    Triple(DashboardTab.Home, R.drawable.ic_ligh7ning_home, R.string.ligh7ning_home),
                    Triple(DashboardTab.Tools, R.drawable.ic_speedtest_24dp, R.string.ligh7ning_tools),
                    Triple(DashboardTab.Servers, R.drawable.ic_ligh7ning_globe, R.string.ligh7ning_servers),
                    Triple(DashboardTab.Profile, R.drawable.ic_ligh7ning_person, R.string.ligh7ning_profile),
                ).forEach { (tab, icon, label) ->
                    val active = tab == activeTab
                    Box(
                        Modifier.weight(if (active) 1.25f else 1f).fillMaxSize()
                            .clip(CircleShape)
                            .background(if (active) Color(0xFF122A35) else Ink)
                            .border(1.dp, if (active) Color(0xFF254A5A) else Panel, CircleShape)
                            .clickable(role = Role.Tab) { onTab(tab) },
                        contentAlignment = Alignment.Center,
                    ) {
                        Glyph(icon, if (active) Cyan else Silver, stringResource(label))
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedPanel(modifier: Modifier, isDown: Boolean, bytesPerSecond: Float) {
    val tint = if (isDown) Cyan else Amber
    val shape = if (isDown) RoundedCornerShape(10.dp, 12.dp, 12.dp, 38.dp)
    else RoundedCornerShape(12.dp, 10.dp, 38.dp, 12.dp)
    Column(
        modifier.height(65.dp).clip(shape)
            .background(Brush.verticalGradient(listOf(Color(0xFF242628), Panel)))
            .border(1.dp, tint.copy(alpha = .34f), shape).padding(5.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(stringResource(if (isDown) R.string.ligh7ning_download else R.string.ligh7ning_upload), color = Silver, fontSize = 12.sp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Glyph(if (isDown) R.drawable.ic_arrow_down_24dp else R.drawable.ic_arrow_up_24dp, tint)
            val value = if (bytesPerSecond < 5_000) "0" else String.format(java.util.Locale.ROOT, "%.2f", bytesPerSecond / 1_000_000f)
            Text(value, color = Silver, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Text(" MB/s", color = Muted, fontSize = 10.sp)
        }
    }
}

@Composable
private fun ConnectControl(connection: DashboardConnection, onPower: () -> Unit, modifier: Modifier) {
    val active = connection == DashboardConnection.Connected
    val pending = connection == DashboardConnection.Connecting
    val glow = if (active) Cyan else Silver
    val cancelLabel = if (pending) stringResource(R.string.ligh7ning_cancel) else null
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val buttonSize = (maxWidth * .54f).coerceAtMost(190.dp)
        Box(
            Modifier.fillMaxSize().background(
                Brush.radialGradient(
                    0f to Ink, .46f to Ink, .55f to glow.copy(alpha = if (active) .75f else .6f),
                    .64f to glow.copy(alpha = .25f), .91f to Ink, 1f to Ink,
                )
            ),
        )
        Image(
            painterResource(R.drawable.ligh7ning_grain), null, Modifier.fillMaxSize(),
            contentScale = ContentScale.FillBounds,
            colorFilter = ColorFilter.tint(glow, androidx.compose.ui.graphics.BlendMode.SrcIn),
        )
        Box(
            Modifier.size(buttonSize).clip(CircleShape)
                .background(Color(0xFF030506))
                .border(2.dp, glow.copy(alpha = .68f), CircleShape)
                .clickable(role = Role.Button, onClickLabel = cancelLabel, onClick = onPower)
                .padding(10.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (pending) {
                val transition = rememberInfiniteTransition(label = "Connecting")
                val angle by transition.animateFloat(
                    0f, 360f, infiniteRepeatable(tween(1200, easing = LinearEasing), RepeatMode.Restart),
                    label = "Connection ring",
                )
                Canvas(Modifier.fillMaxSize()) {
                    drawArc(Cyan, angle, 105f, useCenter = false, style = Stroke(2.dp.toPx()))
                }
            }
            Column(
                Modifier.fillMaxSize().clip(CircleShape).background(
                    Brush.verticalGradient(
                        if (active) listOf(Color(0xFF2BDCFF), Color(0xFF167F9A), Color(0xFF0A394D))
                        else listOf(Color.Black, Color(0xFF101416), Color(0xFF2F3335))
                    )
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(painterResource(R.drawable.ic_ligh7ning_power), null, tint = Color.White,
                    modifier = Modifier.size(38.dp))
                Spacer(Modifier.height(9.dp))
                val label = when (connection) {
                    DashboardConnection.Connected -> R.string.ligh7ning_disconnect
                    DashboardConnection.Connecting -> R.string.connection_connecting
                    DashboardConnection.Disconnected -> R.string.ligh7ning_connect
                }
                Text(stringResource(label), color = if (pending) Cyan else Silver, fontSize = 12.sp, maxLines = 1)
            }
        }
    }
}

@Composable
private fun ServerTile(server: DashboardServer?, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(59.dp).clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(Color(0xFF07151A), Ink, Color(0xFF101417))))
            .border(1.dp, Color(0xFF34515D), CircleShape).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(38.dp).clip(CircleShape).background(Color(0xFF18323D)),
            contentAlignment = Alignment.Center,
        ) {
            if (server?.country.isNullOrBlank()) Glyph(R.drawable.ic_ligh7ning_globe, Cyan)
            else FlagIcon(server.country, width = 46.dp, height = 38.dp)
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(server?.title ?: stringResource(R.string.ligh7ning_choose_server), color = Silver,
                fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("IP: " + (server?.address ?: "—"), color = Muted, fontSize = 11.sp, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
        }
        Canvas(Modifier.size(30.dp, 24.dp)) {
            repeat(6) { index ->
                val height = size.height * (index + 2) / 8
                drawRect(if (server?.ping?.let { it > 0 } == true && index < 4) Cyan else Color(0xFF334149),
                    Offset(index * size.width / 6, size.height - height), Size(2.dp.toPx(), height))
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(server?.ping?.takeIf { it > 0 }?.let { "${it}ms" } ?: "—", color = Muted, fontSize = 11.sp)
        Spacer(Modifier.width(8.dp))
        Glyph(R.drawable.ic_chevron_right_24dp, Silver)
    }
}

@Composable
private fun DashboardIconButton(@DrawableRes icon: Int, label: String, tint: Color, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp).clip(CircleShape).border(1.dp, Panel, CircleShape)
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Glyph(icon, tint, label)
    }
}

@Composable
private fun Glyph(@DrawableRes icon: Int, color: Color, description: String? = null) {
    Icon(painterResource(icon), description, tint = color, modifier = Modifier.size(19.dp))
}

@Composable
private fun DashboardPreview(connection: DashboardConnection) {
    val active = connection == DashboardConnection.Connected
    Ligh7ningDashboard(
        connection, DashboardServer("United States", "192.0.2.42".takeIf { active }, "us", 86),
        "00:53:50", if (active) 9_550_000f else 0f, if (active) 7_550_000f else 0f,
        DashboardTab.Home, {}, {}, {}, {},
    )
}

@Preview(name = "Disconnected", widthDp = 390, heightDp = 800, showBackground = true)
@Composable
private fun DashboardDisconnectedPreview() = DashboardPreview(DashboardConnection.Disconnected)

@Preview(name = "Connecting", widthDp = 390, heightDp = 800, showBackground = true)
@Composable
private fun DashboardConnectingPreview() = DashboardPreview(DashboardConnection.Connecting)

@Preview(name = "Connected", widthDp = 390, heightDp = 800, showBackground = true)
@Composable
private fun DashboardConnectedPreview() = DashboardPreview(DashboardConnection.Connected)
