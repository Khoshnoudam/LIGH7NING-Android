package com.v2ray.ang.account

internal enum class AccessStatus {
    UNKNOWN, CHECKING, NO_SUBSCRIPTION, ACTIVE_SUBSCRIPTION, ACTIVE_FREE_TRIAL,
    EXPIRED_SUBSCRIPTION, EXPIRED_FREE_TRIAL, DEVICE_LIMIT_REACHED, DEVICE_REVOKED,
    SUSPENDED, VALIDATION_ERROR,
}

internal enum class CodeStatus {
    EMPTY, INCOMPLETE, INVALID_FORMAT, VALIDATING, VALID, INVALID_CODE, EXPIRED_CODE,
    ALREADY_REDEEMED, DEVICE_LIMIT_REACHED, ACTIVE_ON_ANOTHER_DEVICE, REVOKED_CODE,
    TRIAL_ALREADY_USED, PLAN_MISMATCH, NETWORK_ERROR, RATE_LIMITED, ACTIVATING, ACTIVATED,
}

internal enum class RedemptionKind(val route: String) {
    SUBSCRIPTION("redeem"), TRIAL("trial");

    fun matches(grant: AccessGrant): Boolean = when (this) {
        SUBSCRIPTION -> grant.status == AccessStatus.ACTIVE_SUBSCRIPTION && grant.plan?.trial == false
        TRIAL -> grant.status == AccessStatus.ACTIVE_FREE_TRIAL && grant.plan?.trial == true
    }
}

internal data class SubscriptionPlan(
    val id: String,
    val name: String,
    val description: String,
    val durationSeconds: Long,
    val maxDevices: Int,
    val features: List<String> = emptyList(),
    val priceMinorUnits: Long? = null,
    val currency: String? = null,
    val isAvailable: Boolean = false,
    val displayOrder: Int = 0,
    val trial: Boolean = false,
    val purchaseUrl: String? = null,
)

internal data class RegisteredDevice(
    val id: String,
    val name: String,
    val platform: String,
    val activatedAt: Long,
    val lastActiveAt: Long,
    val current: Boolean,
    val authorized: Boolean,
)

internal data class AccessGrant(
    val status: AccessStatus,
    val plan: SubscriptionPlan? = null,
    val activatedAt: Long = 0,
    val expiresAt: Long = 0,
    val leaseUntil: Long = 0,
    val deviceAuthorized: Boolean = false,
    val devices: List<RegisteredDevice> = emptyList(),
    val subscriptionId: String? = null,
    val usedDevices: Int? = null,
) {
    val active: Boolean
        get() = status == AccessStatus.ACTIVE_SUBSCRIPTION || status == AccessStatus.ACTIVE_FREE_TRIAL
}

internal data class Entitlement(
    val grant: AccessGrant = AccessGrant(AccessStatus.UNKNOWN),
    val status: AccessStatus = grant.status,
    val trustedNow: Long = 0,
    val issuedAt: Long = 0,
) {
    val allowed: Boolean
        get() = status == AccessStatus.ACTIVE_SUBSCRIPTION || status == AccessStatus.ACTIVE_FREE_TRIAL
    val remainingMillis: Long get() = (grant.expiresAt - trustedNow).coerceAtLeast(0)
}

internal fun hubRefreshDelay(access: Entitlement): Long {
    if (!access.allowed) return 300_000L
    if (access.grant.leaseUntil == access.grant.expiresAt) return (access.remainingMillis - 60_000L).coerceAtLeast(60_000L)
    val offset = Math.floorMod(access.grant.subscriptionId.hashCode(), 300_000)
    return (access.grant.leaseUntil - access.trustedNow - 3_600_000L + offset).coerceAtLeast(60_000L)
}

internal data class VerifiedLease(
    val grant: AccessGrant,
    val serverTime: Long,
    val observedElapsed: Long,
    val bootCount: Int,
) {
    fun read(elapsed: Long, currentBoot: Int): Entitlement {
        if (currentBoot < 0 || bootCount != currentBoot || elapsed < observedElapsed || serverTime <= 0) {
            return Entitlement(status = AccessStatus.VALIDATION_ERROR)
        }
        val now = serverTime + (elapsed - observedElapsed)
        val effective = when {
            !grant.active -> grant.status
            !grant.deviceAuthorized -> AccessStatus.DEVICE_REVOKED
            grant.expiresAt <= now -> when (grant.status) {
                AccessStatus.ACTIVE_FREE_TRIAL -> AccessStatus.EXPIRED_FREE_TRIAL
                else -> AccessStatus.EXPIRED_SUBSCRIPTION
            }
            grant.leaseUntil <= now -> AccessStatus.VALIDATION_ERROR
            else -> grant.status
        }
        return Entitlement(grant, effective, now, serverTime)
    }
}

internal data class AccountProfile(
    val displayName: String,
    val username: String,
    val avatarStyle: Int = 0,
    val avatarImage: String? = null,
)

internal data class AccountState(
    val entitlement: Entitlement = Entitlement(),
    val networkError: Boolean = false,
    val releasePending: Boolean = false,
)

internal data class ValidateReply(
    val status: CodeStatus,
    val plan: SubscriptionPlan? = null,
    val remainingDeviceSlots: Int? = null,
)

internal data class ActivateReply(val status: CodeStatus, val access: TimedGrant? = null)

internal data class TimedGrant(val grant: AccessGrant, val serverTime: Long)

internal interface AccountBackend {
    val configured: Boolean
    suspend fun status(): TimedGrant
    suspend fun validate(code: String, kind: RedemptionKind, planId: String?): ValidateReply
    suspend fun activate(code: String, kind: RedemptionKind, planId: String?, requestId: String): ActivateReply
}
