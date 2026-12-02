package com.v2ray.ang.account

import com.v2ray.ang.BuildConfig
import com.v2ray.ang.handler.MmkvManager
import com.v2ray.ang.util.JsonUtil

internal fun createAccountBackend(store: AccountStore): AccountBackend =
    if (BuildConfig.ACCOUNT_API.isBlank()) DemoAccountBackend(store) else HttpsAccountBackend(BuildConfig.ACCOUNT_API, store)

internal fun accountDemoCode(kind: RedemptionKind, plan: String?): String? = when {
    kind == RedemptionKind.TRIAL -> "DEMOTRIA00000001"
    plan == "demo-single" -> "DEMOSOLO00000001"
    plan == DemoLedger.dual.id -> DemoLedger.DUAL_CODE
    plan == null || plan == "demo-five" -> "DEMOPLAN00000001"
    else -> null
}

private class DemoAccountBackend(private val store: AccountStore) : AccountBackend {
    override val demo = true
    override val configured = true

    override suspend fun status(): TimedGrant = transaction { ledger, now, device ->
        ledger.status(device, now)
    }

    override suspend fun plans(): List<SubscriptionPlan> = DemoLedger.plans

    override suspend fun validate(code: String, kind: RedemptionKind, planId: String?): ValidateReply =
        transaction { ledger, now, device -> ledger.validate(code, kind, planId, device, now) }

    override suspend fun activate(code: String, kind: RedemptionKind, planId: String?, requestId: String): ActivateReply =
        transaction { ledger, now, device -> ledger.activate(code, kind, planId, device, now) }

    private fun <T> transaction(action: (DemoLedger, Long, String) -> T): T {
        val install = store.installationId()
        val boot = store.boot
        val elapsed = elapsedNow()
        return MmkvManager.withAccountStorage { db ->
            val saved = db.decodeString("demo-account-v1")?.let { JsonUtil.fromJson(it, DemoLedger::class.java) }
            val ledger = saved ?: DemoLedger()
            val now = ledger.now(boot, elapsed, System.currentTimeMillis())
            val result = action(ledger, now, install)
            check(db.encode("demo-account-v1", JsonUtil.toJson(ledger)))
            result
        }
    }
}
