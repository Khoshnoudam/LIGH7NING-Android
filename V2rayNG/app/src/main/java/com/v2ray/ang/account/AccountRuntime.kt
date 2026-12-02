package com.v2ray.ang.account

import com.v2ray.ang.AngApplication
import com.v2ray.ang.AppConfig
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
    val backend by lazy { createAccountBackend(store) }
    private val refreshLock = Mutex()
    private val planLock = Mutex()
    private val mutableState = MutableStateFlow(AccountState())
    val state = mutableState.asStateFlow()

    suspend fun readPersisted(): Entitlement = withContext(Dispatchers.IO) {
        safe("read access", fallback = Entitlement(status = AccessStatus.VALIDATION_ERROR)) {
            loadSnapshot()
        }
    }

    suspend fun refresh(): Entitlement = withContext(Dispatchers.IO) {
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
                val started = elapsedNow()
                accept(backend.status(), started)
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

    suspend fun refreshPlans() = withContext(Dispatchers.IO) {
        planLock.withLock {
            if (!backend.configured) {
                mutableState.update { it.copy(plans = emptyList(), plansLoading = false, networkError = true) }
                return@withLock
            }
            mutableState.update { it.copy(plansLoading = true) }
            try {
                val plans = backend.plans().filter { it.isAvailable }.sortedBy { it.displayOrder }
                mutableState.update { it.copy(plans = plans, plansLoading = false) }
            } catch (e: CancellationException) {
                mutableState.update { it.copy(plansLoading = false) }
                throw e
            } catch (e: Exception) {
                logFailure("load plans", e)
                mutableState.update { it.copy(plansLoading = false, networkError = true) }
            }
        }
    }

    suspend fun validate(code: String, kind: RedemptionKind, plan: String?): ValidateReply = withContext(Dispatchers.IO) {
        safe("verify redemption", ValidateReply(CodeStatus.NETWORK_ERROR)) { backend.validate(code, kind, plan) }
    }

    suspend fun activate(code: String, kind: RedemptionKind, plan: String?, requestId: String): CodeStatus =
        withContext(Dispatchers.IO) {
            refreshLock.withLock {
                safe("activate redemption", CodeStatus.NETWORK_ERROR) {
                    val started = elapsedNow()
                    val reply = backend.activate(code, kind, plan, requestId)
                    if (reply.status != CodeStatus.ACTIVATED) return@safe reply.status
                    val access = reply.access ?: return@safe CodeStatus.NETWORK_ERROR
                    val next = accept(access, started)
                    mutableState.update { it.copy(entitlement = next, networkError = false) }
                    if (next.allowed) CodeStatus.ACTIVATED else CodeStatus.NETWORK_ERROR
                }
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
        val lease = store.snapshot()
        return lease?.read(elapsedNow(), store.boot) ?: Entitlement()
    }

    private fun accept(access: TimedGrant, started: Long): Entitlement {
        require(access.serverTime in 1..253_402_300_799_000L)
        val lease = store.save(access, started) ?: error("Trusted boot ID unavailable")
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
