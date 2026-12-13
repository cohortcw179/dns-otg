package com.controldmanager.app.api

import org.junit.Assert.*
import org.junit.Test

class DashboardCountsTest {
    @Test fun aggregatesKnownAndUnknownActions() {
        val c = DashboardCounts.from(listOf(
            SeriesPoint("2026-12-13T00:00:00Z", mapOf(0 to 3L, 1 to 10L, 2 to 2L, -1 to 1L)),
            SeriesPoint("2026-12-13T01:00:00Z", mapOf(0 to 2L, 3 to 2L, 99 to 1L)),
        ))
        assertEquals(DashboardCounts(5, 10, 4, 2), c)
        assertEquals(21L, c.total)
        assertEquals(500.0 / 21, c.blockedPercent!!, 0.00001)
    }

    @Test fun emptyAndZeroBaselineDoNotInventPercentages() {
        assertNull(DashboardCounts.from(emptyList()).blockedPercent)
        assertNull(dashboardChange(10, null))
        assertNull(dashboardChange(10, 0))
        assertEquals(50.0, dashboardChange(15, 10)!!, 0.001)
        assertEquals(-100.0, dashboardChange(0, 10)!!, 0.001)
    }

    @Test fun previousWindowIsAdjacentAndEqualLength() {
        val current = TimeRange("24h", 86400, end = 1800000000000L)
        val prior = previousDashboardRange(current)
        assertEquals(current.seconds, prior.seconds)
        assertEquals(current.startIso, prior.endIso)
    }
}
