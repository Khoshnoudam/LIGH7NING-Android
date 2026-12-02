package com.v2ray.ang.ui.mobile.main.component

import com.v2ray.ang.ui.mobile.main.MainStatus
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StormPhaseTest {
    @Test
    fun `startup is connecting until the service reports a running tunnel`() {
        assertEquals(StormPhase.CONNECTING, stormPhase(MainStatus.Disconnected, false, true, false))
        assertEquals(StormPhase.CONNECTING, stormPhase(MainStatus.Connecting("Preparing"), true, false, false))
        assertEquals(StormPhase.CONNECTED, stormPhase(MainStatus.Connected, true, false, false))
    }

    @Test
    fun `disconnect request does not report the service stopped before acknowledgment`() {
        assertEquals(StormPhase.DISCONNECTING, stormPhase(MainStatus.Connected, true, false, true))
        assertEquals(StormPhase.OFF, stormPhase(MainStatus.Disconnected, false, false, true))
    }
}
