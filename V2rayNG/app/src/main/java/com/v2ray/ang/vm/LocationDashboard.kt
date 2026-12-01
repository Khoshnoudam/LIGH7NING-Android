package com.v2ray.ang.vm

import android.content.Context
import com.v2ray.ang.AppConfig
import com.v2ray.ang.core.AetherDelayTester
import com.v2ray.ang.dto.TestServiceMessage
import com.v2ray.ang.handler.CatalogLocation
import com.v2ray.ang.handler.LocationCatalog
import com.v2ray.ang.ui.mobile.main.MainServiceEvent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.UUID

internal data class LocationDashboardState(
    val locations: List<CatalogLocation> = emptyList(),
    val gateway: Map<String, Long> = emptyMap(),
    val tunnel: Map<String, Long> = emptyMap(),
    val loading: Boolean = true,
    val loadFailed: Boolean = false,
    val refreshing: Boolean = false,
    val testing: String? = null,
    val findingFastest: Boolean = false,
    val fastest: String? = null,
    val fastestFailed: Boolean = false,
)

internal fun quickestGateways(ids: List<String>, delays: Map<String, Long>): List<String> =
    ids.filter { (delays[it] ?: -1) > 0 }.sortedBy { delays.getValue(it) }

internal fun quickestTunnel(ids: List<String>, delays: Map<String, Long>): String? =
    quickestGateways(ids, delays).firstOrNull()

internal class LocationDashboard(
    private val scope: CoroutineScope,
    private val sendTest: (TestServiceMessage, String) -> Unit,
) {
    private data class Test(val id: String, val profiles: List<String>, val fastest: Boolean)
    private var test: Test? = null
    private var loading: Job? = null
    private var refresh: Job? = null
    private var selection: Job? = null
    private var testDeadline: Job? = null
    private val _state = MutableStateFlow(LocationDashboardState())
    val state = _state.asStateFlow()

    fun load(context: Context) {
        if (loading?.isActive == true || state.value.locations.isNotEmpty()) return
        _state.update { it.copy(loading = true, loadFailed = false) }
        loading = scope.launch {
            try {
                val locations = withContext(Dispatchers.IO) { LocationCatalog.load(context) }
                _state.update { it.copy(locations = locations, loading = false) }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // A malformed catalog can contain private server addresses. Only show a generic failure.
                _state.update { it.copy(loadFailed = true, loading = false) }
            }
        }
    }

    fun refresh() {
        if (refresh?.isActive == true || state.value.refreshing || state.value.locations.isEmpty()) return
        refresh = scope.launch { measureGateways() }
    }

    private suspend fun measureGateways() {
        val ids = state.value.locations.map(CatalogLocation::id)
        if (ids.isEmpty()) return
        _state.update { it.copy(refreshing = true, gateway = emptyMap()) }
        try {
            val slots = Semaphore(6)
            coroutineScope {
                for (id in ids) launch {
                    val delay = slots.withPermit { withContext(Dispatchers.IO) { LocationCatalog.gatewayDelay(id) } }
                    _state.update { it.copy(gateway = it.gateway + (id to delay)) }
                }
            }
        } finally {
            _state.update { it.copy(refreshing = false) }
        }
    }

    fun findFastest(connected: Boolean) {
        if (state.value.locations.isEmpty() || test != null || selection?.isActive == true) return
        _state.update { it.copy(findingFastest = true, fastestFailed = false) }
        selection = scope.launch {
            if (refresh?.isActive == true) refresh?.join() else measureGateways()
            val current = state.value
            val candidates = quickestGateways(current.locations.map(CatalogLocation::id), current.gateway).take(3)
            when {
                candidates.isEmpty() -> endSelection(null)
                // The live session owns the probe port. Cached tunnel measurements can still refine the TCP ranking.
                connected -> endSelection(quickestTunnel(candidates, current.tunnel) ?: candidates.first())
                else -> startTest(candidates, fastest = true)
            }
        }
    }

    fun testOffline(id: String) {
        if (test != null || state.value.findingFastest || !contains(id)) return
        _state.update { it.copy(testing = id, tunnel = it.tunnel - id) }
        startTest(listOf(id), fastest = false)
    }

    fun liveResult(id: String?, delay: Long) {
        if (id != null && contains(id)) _state.update { it.copy(tunnel = it.tunnel + (id to delay)) }
    }

    fun contains(id: String?) = state.value.locations.any { it.id == id }

    fun consumeFastest() {
        _state.update { it.copy(fastest = null, fastestFailed = false) }
    }

    fun cancelProbe() {
        selection?.cancel()
        selection = null
        val previous = test
        clearTest()
        _state.update { it.copy(findingFastest = false, fastest = null, fastestFailed = false, testing = null) }
        if (previous != null) {
            sendTest(TestServiceMessage(AppConfig.MSG_MEASURE_CONFIG_CANCEL), previous.id)
        }
    }

    private fun startTest(profiles: List<String>, fastest: Boolean) {
        val next = Test(UUID.randomUUID().toString(), profiles, fastest)
        test = next
        if (fastest) _state.update { it.copy(tunnel = it.tunnel - profiles.toSet()) }
        val timeoutMillis = (AetherDelayTester.TEST_BUDGET_MS + 6_000) * profiles.size
        testDeadline = scope.launch {
            delay(timeoutMillis)
            if (test == next) {
                finishTest(next)
                sendTest(TestServiceMessage(AppConfig.MSG_MEASURE_CONFIG_CANCEL), next.id)
            }
        }
        sendTest(TestServiceMessage(AppConfig.MSG_MEASURE_CONFIG_START, serverGuids = profiles), next.id)
    }

    fun handle(event: MainServiceEvent): Boolean {
        val request = test ?: return false
        when (event) {
            is MainServiceEvent.MeasureConfigSuccess -> {
                if (event.requestId != request.id) return false
                liveResult(event.result.guid, event.result.delayMillis)
            }
            is MainServiceEvent.MeasureConfigFinish -> {
                if (event.requestId != request.id) return false
                finishTest(request)
            }
            is MainServiceEvent.MeasureConfigCancelled -> {
                if (event.requestId != request.id) return false
                finishTest(request, cancelled = true)
            }
            else -> return false
        }
        return true
    }

    private fun clearTest() {
        test = null
        testDeadline?.cancel()
        testDeadline = null
    }

    private fun finishTest(request: Test, cancelled: Boolean = false) {
        clearTest()
        if (request.fastest) {
            // A slow tunnel launch can outlast the probe. In that case, use the best measured gateway.
            val best = if (cancelled) null else {
                quickestTunnel(request.profiles, state.value.tunnel) ?: request.profiles.first()
            }
            endSelection(best)
        } else {
            val id = request.profiles.single()
            _state.update { it.copy(testing = null, tunnel = it.tunnel + (id to (it.tunnel[id] ?: -1))) }
        }
    }

    private fun endSelection(id: String?) {
        _state.update { it.copy(findingFastest = false, fastest = id, fastestFailed = id == null) }
    }
}
