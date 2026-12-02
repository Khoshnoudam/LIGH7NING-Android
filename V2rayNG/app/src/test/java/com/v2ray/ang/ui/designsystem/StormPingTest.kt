package com.v2ray.ang.ui.designsystem

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StormPingTest {
    @Test
    fun `missing and failed readings have distinct states`() {
        assertEquals(StormPingGrade.Unknown, stormPingGrade(null))
        assertEquals(StormPingGrade.Failed, stormPingGrade(-1))
        assertEquals(StormPingGrade.Failed, stormPingGrade(0))
    }

    @Test
    fun `classifies measured values at the preset thresholds`() {
        assertEquals(StormPingGrade.Excellent, stormPingGrade(80))
        assertEquals(StormPingGrade.Good, stormPingGrade(81))
        assertEquals(StormPingGrade.Good, stormPingGrade(150))
        assertEquals(StormPingGrade.Moderate, stormPingGrade(151))
        assertEquals(StormPingGrade.Moderate, stormPingGrade(250))
        assertEquals(StormPingGrade.High, stormPingGrade(251))
        assertEquals(StormPingGrade.Excellent, stormPingGrade(95, StormLatencyScale(excellent = 100)))
    }
}
