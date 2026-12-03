package com.v2ray.ang.account

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class AccountPolicyTest {
    @Test
    fun `paid and trial activation cannot accept a grant for the opposite kind`() {
        val plan = SubscriptionPlan("server-plan", "Plan", "", 3600, 1)
        val paid = AccessGrant(AccessStatus.ACTIVE_SUBSCRIPTION, plan = plan)
        val trial = AccessGrant(AccessStatus.ACTIVE_FREE_TRIAL, plan = plan.copy(trial = true))
        assertTrue(RedemptionKind.SUBSCRIPTION.matches(paid))
        assertTrue(RedemptionKind.TRIAL.matches(trial))
        assertFalse(RedemptionKind.SUBSCRIPTION.matches(trial))
        assertFalse(RedemptionKind.TRIAL.matches(paid))
        assertFalse(RedemptionKind.TRIAL.matches(trial.copy(plan = plan)))
    }

    @Test
    fun `paste normalizes case spaces and separators and keeps the raw cursor`() {
        val raw = "RTK757CF32ERGHY1"
        listOf("rtk757cf32erghy1", "  RTK7-57CF-32ER-GHY1  ", "rtk7\n57cf\n32er\nghy1",
            "Your LIGH7NING code:\nRTK7-57CF-32ER-GHY1\nUse it in the app."
        ).forEach { input -> assertEquals(raw, RedeemFormat.normalize(input, paste = true)?.raw) }
        assertEquals(RedeemFormat.Edit("RTK75XCF", 5), RedeemFormat.normalize("RTK7-5xCF", 6))
        assertEquals("RTK7-57CF-32ER-GHY1", RedeemFormat.display(raw))
        assertEquals(listOf(4, 8, 12), RedeemFormat.separators(16))
        assertEquals(emptyList<Int>(), RedeemFormat.separators(4))
    }

    @Test
    fun `ambiguous paste oversize and unsupported input are rejected`() {
        listOf(
            "RTK757CF32ERGHY12", "RTK7-57CF-32ER-GHY1-9999", "RTK7-57CF-32ER-GH🤍1",
            "RTK7\n57CF\n32ER\nGHY1\n9999",
            "One: RTK7-57CF-32ER-GHY1\nAnother: ABCD-0000-EFGH-1111",
        ).forEach { input -> assertNull(RedeemFormat.normalize(input, paste = true), input) }
        assertNull(RedeemFormat.normalize("RTK۷"))
        assertEquals("RTK7", RedeemFormat.normalize("RTK7-")?.raw)
    }

    @Test
    fun `lease gates device access and distinguishes network grace from actual expiration`() {
        val grant = AccessGrant(AccessStatus.ACTIVE_FREE_TRIAL, expiresAt = 2_000, leaseUntil = 1_800, deviceAuthorized = true)
        val lease = VerifiedLease(grant, serverTime = 1_000, observedElapsed = 100, bootCount = 4)
        assertTrue(lease.read(799, 4).allowed)
        assertEquals(301L, lease.read(799, 4).remainingMillis)
        assertEquals(AccessStatus.VALIDATION_ERROR, lease.read(900, 4).status)
        assertEquals(AccessStatus.EXPIRED_FREE_TRIAL, lease.read(1_100, 4).status)
        assertFalse(lease.read(0, 4).allowed)
        assertFalse(lease.read(500, 5).allowed)
        assertEquals(AccessStatus.DEVICE_REVOKED, lease.copy(grant = grant.copy(deviceAuthorized = false)).read(100, 4).status)
    }

    @Test
    fun `hub refresh waits about two hours and honors shorter leases`() {
        val grant = AccessGrant(AccessStatus.ACTIVE_SUBSCRIPTION, expiresAt = 200_000_000L,
            leaseUntil = 11_800_000L, subscriptionId = "subscription")
        val fullLease = Entitlement(grant, trustedNow = 1_000_000L)
        assertTrue(hubRefreshDelay(fullLease) in 7_200_000L..7_499_999L)
        assertEquals(60_000L, hubRefreshDelay(fullLease.copy(trustedNow = 11_790_000L)))
        val trial = grant.copy(status = AccessStatus.ACTIVE_FREE_TRIAL, expiresAt = 4_600_000L, leaseUntil = 4_600_000L)
        assertEquals(3_540_000L, hubRefreshDelay(Entitlement(trial, trustedNow = 1_000_000L)))
        assertEquals(300_000L, hubRefreshDelay(Entitlement()))
    }

    @Test
    fun `inactive and suspended states never permit starts`() {
        AccessStatus.entries.filterNot { it in setOf(AccessStatus.ACTIVE_SUBSCRIPTION, AccessStatus.ACTIVE_FREE_TRIAL) }
            .forEach { assertFalse(Entitlement(status = it).allowed, it.name) }
    }
}
