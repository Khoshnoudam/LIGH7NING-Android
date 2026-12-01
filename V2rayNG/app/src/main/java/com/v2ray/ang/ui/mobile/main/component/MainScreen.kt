package com.v2ray.ang.ui.mobile.main.component

import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.v2ray.ang.R
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.vm.MainViewModel
import kotlinx.coroutines.delay

@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    val ui by mainViewModel.uiState.collectAsStateWithLifecycle()
    val traffic by mainViewModel.dashboardTraffic.collectAsStateWithLifecycle()
    val catalog by mainViewModel.locations.state.collectAsStateWithLifecycle()
    val profile = catalog.locations.firstOrNull { it.id == ui.selectedGuid }
    var showLocations by rememberSaveable { mutableStateOf(false) }
    var countryCode by rememberSaveable { mutableStateOf<String?>(null) }
    var showPing by rememberSaveable { mutableStateOf(false) }
    var showDonate by rememberSaveable { mutableStateOf(false) }
    var requestedConnection by remember { mutableStateOf(false) }
    var autoConnect by rememberSaveable { mutableStateOf<String?>(null) }
    var connectedAt by rememberSaveable { mutableLongStateOf(0L) }

    val phase = when {
        ui.status is MainStatus.Connecting || requestedConnection -> StormPhase.CONNECTING
        ui.isRunning -> StormPhase.CONNECTED
        else -> StormPhase.OFF
    }
    LaunchedEffect(mainViewModel) { mainViewModel.loadLocations() }
    LaunchedEffect(requestedConnection, ui.isRunning) {
        if (requestedConnection) {
            if (!ui.isRunning) delay(1400)
            requestedConnection = false
        }
    }
    LaunchedEffect(phase, profile?.id) {
        if (phase == StormPhase.CONNECTED && connectedAt == 0L) {
            connectedAt = SystemClock.elapsedRealtime()
            if (profile != null) mainViewModel.testCurrentServerRealPing()
        }
        if (phase != StormPhase.CONNECTED) connectedAt = 0L
    }
    LaunchedEffect(showLocations, catalog.locations.size) {
        if (showLocations && catalog.locations.isNotEmpty()) {
            while (true) {
                mainViewModel.locations.refresh()
                delay(45_000)
            }
        }
    }
    LaunchedEffect(catalog.fastest) {
        val fastest = catalog.fastest ?: return@LaunchedEffect
        mainViewModel.locations.consumeFastest()
        if (ui.selectedGuid != fastest || !ui.isRunning) autoConnect = fastest
        onAction(MainAction.SelectServer(fastest))
        showLocations = false
        countryCode = null
    }
    LaunchedEffect(autoConnect, ui.selectedGuid, ui.isRunning) {
        if (autoConnect != null && autoConnect == ui.selectedGuid && !ui.isRunning) {
            autoConnect = null
            requestedConnection = true
            onAction(MainAction.ToggleService)
        }
    }

    val view = LocalView.current
    val window = (view.context as? Activity)?.window
    val controller = remember(window, view) { window?.let { WindowCompat.getInsetsController(it, view) } }
    DisposableEffect(controller) {
        val previousStatus = controller?.isAppearanceLightStatusBars
        val previousNavigation = controller?.isAppearanceLightNavigationBars
        onDispose {
            if (previousStatus != null) controller?.isAppearanceLightStatusBars = previousStatus
            if (previousNavigation != null) controller?.isAppearanceLightNavigationBars = previousNavigation
        }
    }
    SideEffect {
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
    }

    val back = {
        if (countryCode != null) countryCode = null else {
            if (catalog.findingFastest) mainViewModel.locations.cancelProbe()
            showLocations = false
        }
    }
    BackHandler(showLocations, onBack = back)

    val delayMillis = profile?.let { catalog.tunnel[it.id] }
    val isTesting = profile != null && (catalog.testing == profile.id || ui.isTesting)
    val runPing: () -> Unit = {
        profile?.let {
            when (phase) {
                StormPhase.CONNECTED -> mainViewModel.testCurrentServerRealPing()
                StormPhase.OFF -> mainViewModel.locations.testOffline(it.id)
                StormPhase.CONNECTING -> Unit
            }
        }
    }
    if (showPing) {
        AlertDialog(
            onDismissRequest = { showPing = false },
            title = { Text(stringResource(R.string.storm_insights)) },
            text = {
                Text(when {
                    profile == null -> stringResource(R.string.storm_choose_profile)
                    isTesting -> stringResource(R.string.connection_test_testing)
                    delayMillis != null && delayMillis > 0 -> stringResource(R.string.server_test_delay_value, delayMillis)
                    delayMillis != null -> stringResource(R.string.locations_ping_failed)
                    phase == StormPhase.CONNECTING -> stringResource(R.string.storm_connecting)
                    else -> stringResource(R.string.locations_tunnel_ping)
                })
            },
            confirmButton = {
                TextButton(onClick = runPing, enabled = profile != null && !isTesting && phase != StormPhase.CONNECTING) {
                    Text(stringResource(R.string.connection_test_pending))
                }
            },
            dismissButton = {
                TextButton(onClick = { showPing = false }) { Text(stringResource(android.R.string.cancel)) }
            },
        )
    }
    if (showDonate) {
        DonateDialog(
            onCopy = { onAction(MainAction.CopyDonationAddress(it)) },
            onOpenAuthor = { onAction(MainAction.OpenAuthorTelegram) },
            onDismiss = { showDonate = false }
        )
    }

    if (showLocations) {
        LocationPicker(
            state = catalog,
            countryCode = countryCode,
            selected = profile?.id,
            onBack = back,
            onRefresh = {
                if (catalog.locations.isEmpty()) mainViewModel.loadLocations() else mainViewModel.locations.refresh()
            },
            onFastest = { mainViewModel.locations.findFastest(ui.isRunning) },
            onCountry = { countryCode = it },
            onSelect = { id ->
                mainViewModel.locations.cancelProbe()
                onAction(MainAction.SelectServer(id))
                showLocations = false
                countryCode = null
            },
            onDonate = { showDonate = true },
        )
    } else {
        StormDashboard(
            phase = phase,
            statusDetail = (ui.status as? MainStatus.Connecting)?.message,
            profile = profile,
            ping = delayMillis?.takeIf { it > 0 },
            traffic = traffic,
            connectedAt = connectedAt.takeIf { it > 0 },
            isRunning = ui.isRunning,
            onToggle = {
                if (profile == null && !ui.isRunning) showLocations = true
                else if (!requestedConnection || ui.isRunning) {
                    if (!ui.isRunning) {
                        mainViewModel.locations.cancelProbe()
                        requestedConnection = true
                    }
                    onAction(MainAction.ToggleService)
                }
            },
            onProfiles = { showLocations = true },
            onSettings = { onNavigate(MainDestination.Settings) },
            onDonate = { showDonate = true },
            onInsights = { showPing = true; if (!isTesting) runPing() },
            onAbout = { onNavigate(MainDestination.About) },
        )
    }
}
