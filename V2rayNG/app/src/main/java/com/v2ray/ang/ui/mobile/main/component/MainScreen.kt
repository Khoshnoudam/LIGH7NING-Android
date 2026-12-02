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
import androidx.lifecycle.viewmodel.compose.viewModel
import com.v2ray.ang.R
import com.v2ray.ang.account.AccessStatus
import com.v2ray.ang.account.AccountRuntime
import com.v2ray.ang.account.AccountViewModel
import com.v2ray.ang.account.CodeStatus
import com.v2ray.ang.account.Entitlement
import com.v2ray.ang.account.RedemptionKind
import com.v2ray.ang.ui.designsystem.StormColors
import com.v2ray.ang.ui.mobile.account.AccountNotice
import com.v2ray.ang.ui.mobile.account.AccountPage
import com.v2ray.ang.ui.mobile.account.AccountScreen
import com.v2ray.ang.ui.mobile.account.MidnightButton
import com.v2ray.ang.ui.mobile.account.MidnightDialog
import com.v2ray.ang.ui.mobile.main.MainAction
import com.v2ray.ang.ui.mobile.main.MainStatus
import com.v2ray.ang.vm.MainViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
fun MainScreen(
    mainViewModel: MainViewModel,
    onAction: (MainAction) -> Unit,
    onNavigate: (MainDestination) -> Unit,
) {
    val ui by mainViewModel.uiState.collectAsStateWithLifecycle()
    val traffic by mainViewModel.dashboardTraffic.collectAsStateWithLifecycle()
    val catalog by mainViewModel.locations.state.collectAsStateWithLifecycle()
    val accountModel: AccountViewModel = viewModel()
    val accessFlow = remember { AccountRuntime.state.map { it.entitlement.status }.distinctUntilChanged() }
    val accessStatus by accessFlow.collectAsStateWithLifecycle(AccountRuntime.state.value.entitlement.status)
    val permitted = accessStatus == AccessStatus.ACTIVE_SUBSCRIPTION || accessStatus == AccessStatus.ACTIVE_FREE_TRIAL
    var accountPage by rememberSaveable { mutableStateOf<AccountPage?>(null) }
    var showSubscription by rememberSaveable { mutableStateOf(false) }
    var showActivated by rememberSaveable { mutableStateOf(false) }
    var hadAccess by remember { mutableStateOf(false) }
    val profile = catalog.locations.firstOrNull { it.id == ui.selectedGuid }
    var showLocations by rememberSaveable { mutableStateOf(false) }
    var countryCode by rememberSaveable { mutableStateOf<String?>(null) }
    var showPing by rememberSaveable { mutableStateOf(false) }
    var showDonate by rememberSaveable { mutableStateOf(false) }
    var requestedConnection by remember { mutableStateOf(false) }
    var requestedDisconnect by remember { mutableStateOf(false) }
    var autoConnect by rememberSaveable { mutableStateOf<String?>(null) }
    var connectedAt by rememberSaveable { mutableLongStateOf(0L) }

    val phase = stormPhase(ui.status, ui.isRunning, requestedConnection, requestedDisconnect)
    LaunchedEffect(permitted) {
        if (permitted) {
            showSubscription = false
            mainViewModel.loadLocations()
        } else {
            if (hadAccess && accountPage == null && accessStatus != AccessStatus.CHECKING) showSubscription = true
            mainViewModel.locations.cancelProbe()
            showLocations = false
            countryCode = null
            autoConnect = null
            requestedConnection = false
        }
        hadAccess = permitted
    }
    LaunchedEffect(requestedConnection, ui.isRunning) {
        if (requestedConnection) {
            if (!ui.isRunning) delay(1400)
            requestedConnection = false
        }
    }
    LaunchedEffect(requestedDisconnect, ui.isRunning) {
        if (requestedDisconnect) {
            // Waiting for the service's stop signal must never leave a stale label if it stays running.
            if (ui.isRunning) delay(3_000)
            requestedDisconnect = false
        }
    }
    LaunchedEffect(phase, profile?.id) {
        if (phase == StormPhase.CONNECTED && connectedAt == 0L) {
            connectedAt = SystemClock.elapsedRealtime()
            if (profile != null) mainViewModel.testCurrentServerRealPing()
        }
        if (phase == StormPhase.OFF || phase == StormPhase.CONNECTING) connectedAt = 0L
    }
    LaunchedEffect(showLocations, permitted, catalog.locations.size) {
        if (showLocations && permitted && catalog.locations.isNotEmpty()) {
            while (true) {
                mainViewModel.locations.refresh()
                delay(45_000)
            }
        }
    }
    LaunchedEffect(catalog.fastest, permitted) {
        val fastest = catalog.fastest ?: return@LaunchedEffect
        mainViewModel.locations.consumeFastest()
        if (!permitted) return@LaunchedEffect
        if (ui.selectedGuid != fastest || !ui.isRunning) autoConnect = fastest
        onAction(MainAction.SelectServer(fastest))
        showLocations = false
        countryCode = null
    }
    LaunchedEffect(autoConnect, ui.selectedGuid, ui.isRunning, permitted) {
        if (permitted && autoConnect != null && autoConnect == ui.selectedGuid && !ui.isRunning) {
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

    val closeAccount = {
        if (accountModel.form.value.result.status != CodeStatus.ACTIVATING) {
            accountModel.begin(RedemptionKind.SUBSCRIPTION)
            accountPage = if (accountPage == AccountPage.OVERVIEW) null else AccountPage.OVERVIEW
        }
    }
    BackHandler(accountPage != null, onBack = closeAccount)
    accountPage?.let { page ->
        AccountScreen(accountModel, page, { accountPage = it }, closeAccount) {
            accountModel.begin(RedemptionKind.SUBSCRIPTION)
            accountPage = null
            showActivated = true
        }
        return
    }

    if (showSubscription && !permitted) AccountNotice(Entitlement(status = accessStatus), { showSubscription = false }) {
        showSubscription = false
        accountPage = AccountPage.PLANS
    }
    if (showActivated) {
        MidnightDialog(stringResource(R.string.account_redeem_done), stringResource(R.string.account_redeem_done_body),
            R.drawable.signature_success, StormColors.Emerald, { showActivated = false }) {
            MidnightButton(stringResource(android.R.string.ok), { showActivated = false }, primary = true)
        }
    }

    val delayMillis = profile?.let { catalog.tunnel[it.id] }
    val isTesting = profile != null && (catalog.testing == profile.id || ui.isTesting)
    val runPing: () -> Unit = {
        profile?.let {
            when (phase) {
                StormPhase.CONNECTED -> mainViewModel.testCurrentServerRealPing()
                StormPhase.OFF -> mainViewModel.locations.testOffline(it.id)
                StormPhase.CONNECTING, StormPhase.DISCONNECTING -> Unit
            }
        }
    }
    if (showPing) {
        AlertDialog(
            onDismissRequest = { showPing = false },
            title = { Text(stringResource(R.string.storm_insights)) },
            text = {
                Text(when {
                    profile == null -> stringResource(R.string.locations_title)
                    isTesting -> stringResource(R.string.connection_test_testing)
                    delayMillis != null && delayMillis > 0 -> stringResource(R.string.server_test_delay_value, delayMillis)
                    delayMillis != null -> stringResource(R.string.locations_ping_failed)
                    phase == StormPhase.CONNECTING -> stringResource(R.string.storm_connecting)
                    phase == StormPhase.DISCONNECTING -> stringResource(R.string.storm_disconnecting)
                    else -> stringResource(R.string.locations_tunnel_ping)
                })
            },
            confirmButton = {
                TextButton(onClick = runPing, enabled = profile != null && !isTesting && (phase == StormPhase.OFF || phase == StormPhase.CONNECTED)) {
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

    if (showLocations && permitted) {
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
            ping = delayMillis,
            traffic = traffic,
            connectedAt = connectedAt.takeIf { it > 0 },
            isRunning = ui.isRunning,
            locked = !permitted,
            onToggle = {
                if (!permitted && !ui.isRunning) showSubscription = true
                else if (profile == null && !ui.isRunning) showLocations = true
                else if (!requestedConnection || ui.isRunning) {
                    if (!ui.isRunning) {
                        mainViewModel.locations.cancelProbe()
                        requestedConnection = true
                    } else {
                        requestedConnection = false
                        requestedDisconnect = true
                    }
                    onAction(MainAction.ToggleService)
                }
            },
            onProfiles = { if (permitted) showLocations = true else showSubscription = true },
            onSettings = { onNavigate(MainDestination.Settings) },
            onDonate = { showDonate = true },
            onInsights = {
                if (permitted) { showPing = true; if (!isTesting) runPing() }
                else showSubscription = true
            },
            onAbout = { accountPage = AccountPage.OVERVIEW },
        )
    }
}

internal fun stormPhase(status: MainStatus, running: Boolean, starting: Boolean, stopping: Boolean) = when {
    stopping && running -> StormPhase.DISCONNECTING
    status is MainStatus.Connecting || starting -> StormPhase.CONNECTING
    running -> StormPhase.CONNECTED
    else -> StormPhase.OFF
}
