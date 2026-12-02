package com.v2ray.ang.account

import java.util.concurrent.Callable
import java.util.concurrent.Executors
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class DemoLedgerTest {
    private val paid = RedemptionKind.SUBSCRIPTION
    private val trial = RedemptionKind.TRIAL
    private val code = "DEMOPLAN00000001"
    private val start = 1_000_000L

    @Test
    fun `validation does not register and concurrent activations respect five slots`() {
        val ledger = DemoLedger()
        repeat(6) { assertEquals(CodeStatus.VALID, ledger.validate(code, paid, null, "device$it", start).status) }
        assertEquals(AccessStatus.NO_SUBSCRIPTION, ledger.status("device0", start).grant.status)
        val pool = Executors.newFixedThreadPool(6)
        val replies = try {
            pool.invokeAll((0..5).map { device ->
                Callable { device to ledger.activate(code, paid, null, "device$device", start + device).status }
            }).map { it.get() }
        } finally {
            pool.shutdownNow()
        }
        assertEquals(5, replies.count { it.second == CodeStatus.ACTIVATED })
        assertEquals(1, replies.count { it.second == CodeStatus.DEVICE_LIMIT_REACHED })
        val authorized = replies.filter { it.second == CodeStatus.ACTIVATED }.map { "device${it.first}" }
        val current = ledger.status(authorized.first(), start + 10).grant
        assertEquals(5, current.devices.size)
        assertEquals(1, authorized.map { ledger.status(it, start + 10).grant.expiresAt }.distinct().size)
        val idempotent = ledger.activate(code, paid, null, authorized.first(), start + 20).access?.grant
        assertNotNull(idempotent)
        assertEquals(current.expiresAt, idempotent?.expiresAt)
        assertEquals(current.devices.size, idempotent?.devices?.size)
    }

    @Test
    fun `single device trial expiry and renewal policies are distinct`() {
        val ledger = DemoLedger()
        val single = "DEMOSOLO00000001"
        assertEquals(CodeStatus.ACTIVATED, ledger.activate(single, paid, null, "a", start).status)
        assertEquals(CodeStatus.ACTIVE_ON_ANOTHER_DEVICE, ledger.validate(single, paid, null, "b", start).status)
        assertEquals(CodeStatus.PLAN_MISMATCH, ledger.validate(code, trial, null, "b", start).status)
        assertEquals(CodeStatus.PLAN_MISMATCH, ledger.validate(code, paid, "demo-single", "b", start).status)
        val access = ledger.activate("DEMOTRIA00000002", trial, null, "b", start).access
        assertEquals(AccessStatus.ACTIVE_FREE_TRIAL, access?.grant?.status)
        val expiry = requireNotNull(access).grant.expiresAt
        assertEquals(AccessStatus.EXPIRED_FREE_TRIAL, ledger.status("b", expiry).grant.status)
        assertEquals(CodeStatus.TRIAL_ALREADY_USED, ledger.validate("DEMOTRIA00000001", trial, null, "b", expiry).status)
        val previous = ledger.status("a", start).grant.expiresAt
        val renewed = ledger.activate("DEMOPLAN00000002", paid, null, "a", start + 2).access?.grant
        assertTrue(requireNotNull(renewed).expiresAt > previous)
    }

    @Test
    fun `demo clock advances monotonically after a system clock rollback`() {
        val ledger = DemoLedger()
        assertEquals(start, ledger.now(8, 50, start))
        assertEquals(start + 100, ledger.now(8, 150, 1))
        assertEquals(start + 200, ledger.now(8, 250, 5))
    }
}
