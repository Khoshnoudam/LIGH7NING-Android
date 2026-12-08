package com.v2ray.ang.account

import com.v2ray.ang.AngApplication
import com.v2ray.ang.AppConfig
import com.v2ray.ang.BuildConfig
import com.v2ray.ang.core.LauncherManager
import com.v2ray.ang.handler.LocationCatalog
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.util.LogUtil
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** The UI and daemon read the same authenticated, boot-bound lease through MMKV. */
internal object AccountRuntime {
    val store by lazy { AccountStore(AngApplication.application) }
    val backend: AccountBackend by lazy {
        check(!BuildConfig.OPEN_ACCESS) { "Account services are unavailable in the personal edition" }
        if (BuildConfig.LIGHTNING_ENTITLEMENT_KEYS.isNotBlank()) {
            HubAccountBackend(BuildConfig.ACCOUNT_API, BuildConfig.LIGHTNING_ENTITLEMENT_KEYS, store)
        } else {
            HttpsAccountBackend(BuildConfig.ACCOUNT_API, store)
        }
    }
    private val refreshLock = Mutex()
    private val mutableState = MutableStateFlow(AccountState())
    val state = mutableState.asStateFlow()

    suspend fun readPersisted(): Entitlement = withContext(Dispatchers.IO) {
        safe("read access", fallback = Entitlement(status = AccessStatus.VALIDATION_ERROR)) {
            loadSnapshot()
        }
    }

    suspend fun refresh(scheduled: Boolean = false): Entitlement = withContext(Dispatchers.IO) {
        refreshLock.withLock {
            if (!backend.configured) {
                val unavailable = Entitlement(status = AccessStatus.VALIDATION_ERROR)
                mutableState.update { it.copy(entitlement = unavailable, networkError = true) }
                return@withLock unavailable
            }
            val cached = safe("read access", Entitlement(status = AccessStatus.VALIDATION_ERROR)) { loadSnapshot() }
            if (cached.status == AccessStatus.UNKNOWN) {
                mutableState.update { it.copy(entitlement = Entitlement(status = AccessStatus.CHECKING)) }
            }
            var networkError = false
            val result = try {
                if (!retryLogout()) {
                    val blocked = Entitlement(status = AccessStatus.NO_SUBSCRIPTION)
                    mutableState.update { it.copy(entitlement = blocked, releasePending = true, networkError = true) }
                    return@withLock blocked
                }
                val started = elapsedNow()
                val epoch = store.releaseEpoch()
                val client = backend as? HubAccountBackend
                val subscription = cached.grant.subscriptionId
                val response = if (scheduled && client != null && cached.allowed && subscription != null) {
                    client.refresh(subscription, cached.trustedNow)
                } else {
                    backend.status()
                }
                val access = accept(response, started, epoch)
                syncCatalog(access)
                access
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                networkError = true
                logFailure("refresh access", e)
                safe("retry local access", cached) { loadSnapshot() }.takeUnless { it.status == AccessStatus.UNKNOWN }
                    ?: Entitlement(status = AccessStatus.VALIDATION_ERROR)
            }
            mutableState.update { it.copy(entitlement = result, networkError = networkError) }
            result
        }
    }

    fun nextRefreshDelay(access: Entitlement): Long = if (backend is HubAccountBackend) {
        hubRefreshDelay(access)
    } else {
        60_000L
    }

    suspend fun validate(code: String, kind: RedemptionKind, plan: String?): ValidateReply = withContext(Dispatchers.IO) {
        safe("verify redemption", ValidateReply(CodeStatus.NETWORK_ERROR)) { backend.validate(code, kind, plan) }
    }

    suspend fun activate(code: String, kind: RedemptionKind, plan: String?, requestId: String): CodeStatus =
        withContext(Dispatchers.IO) {
            refreshLock.withLock {
                safe("activate redemption", CodeStatus.NETWORK_ERROR) {
                    if (!retryLogout()) return@safe CodeStatus.NETWORK_ERROR
                    val started = elapsedNow()
                    val epoch = store.releaseEpoch()
                    val reply = backend.activate(code, kind, plan, requestId)
                    if (reply.status != CodeStatus.ACTIVATED) return@safe reply.status
                    val access = reply.access ?: return@safe CodeStatus.NETWORK_ERROR
                    if (!kind.matches(access.grant)) return@safe CodeStatus.PLAN_MISMATCH
                    val next = accept(access, started, epoch)
                    syncCatalog(next)
                    mutableState.update { it.copy(entitlement = next, networkError = false) }
                    if (next.allowed) CodeStatus.ACTIVATED else CodeStatus.NETWORK_ERROR
                }
            }
        }

    suspend fun logout(): Boolean = withContext(Dispatchers.IO) {
        refreshLock.withLock {
            if (backend !is HubAccountBackend) return@withLock false
            val subscription = store.pendingLogout() ?: store.snapshot()?.grant?.subscriptionId ?: return@withLock false
            store.beginLogout(subscription)
            LauncherManager.stopService(AngApplication.application)
            val finished = retryLogout()
            mutableState.value = AccountState(Entitlement(status = AccessStatus.NO_SUBSCRIPTION),
                networkError = !finished, releasePending = !finished)
            finished
        }
    }

    suspend fun syncAlias(alias: String) = withContext(Dispatchers.IO) {
        val client = backend as? HubAccountBackend ?: return@withContext
        safe("update installation alias", Unit) { client.updateAlias(alias) }
    }

    private suspend fun retryLogout(): Boolean {
        val subscription = store.pendingLogout() ?: return true
        val client = backend as? HubAccountBackend ?: return false
        val released = safe("release device", false) { client.logout(subscription) }
        if (released) {
            store.acknowledgeLogout()
            mutableState.update { it.copy(releasePending = false) }
        }
        return released
    }

    private suspend fun syncCatalog(access: Entitlement) {
        val client = backend as? HubAccountBackend ?: return
        if (!access.allowed) {
            store.clearCatalog()
            return
        }
        if (store.catalog() != null) return
        safe("load authorized catalog", Unit) {
            val catalog = client.catalog() ?: return@safe
            val ids = LocationCatalog.parse(catalog).map { it.location.id }
            store.cacheCatalog(catalog, ids)
            MmkvManager.purgeLegacyCatalog(ids)
        }
    }

    /** Reads a cross-process update without sending a request. */
    suspend fun syncFromDisk() {
        val latest = readPersisted()
        mutableState.update { existing ->
            val overtaken = latest.issuedAt in 1 until existing.entitlement.issuedAt
            if (latest.status == AccessStatus.UNKNOWN || overtaken) existing else existing.copy(entitlement = latest)
        }
    }

    private fun loadSnapshot(): Entitlement {
        if (!backend.configured) return Entitlement(status = AccessStatus.VALIDATION_ERROR)
        if (store.pendingLogout() != null) return Entitlement(status = AccessStatus.NO_SUBSCRIPTION)
        val lease = store.snapshot() ?: return Entitlement()
        val access = lease.read(elapsedNow(), store.boot)
        if (!access.allowed && backend is HubAccountBackend) store.clearCatalog()
        return access
    }

    private fun accept(access: TimedGrant, started: Long, releaseEpoch: String?): Entitlement {
        require(access.serverTime in 1..253_402_300_799_000L)
        val lease = store.save(access, started, releaseEpoch) ?: error("Trusted boot ID unavailable")
        return lease.read(elapsedNow(), store.boot)
    }

    private inline fun <T> safe(operation: String, fallback: T, action: () -> T): T = try {
        action()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logFailure(operation, e)
        fallback
    }

    private fun logFailure(operation: String, exception: Exception) {
        LogUtil.w(AppConfig.TAG, "Account: $operation failed (${exception.javaClass.simpleName})")
    }
}
