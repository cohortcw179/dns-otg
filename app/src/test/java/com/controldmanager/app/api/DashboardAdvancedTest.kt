package com.controldmanager.app.api

import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.*
import org.junit.Test

class DashboardAdvancedTest {
    private val day = LocalDate.of(2026, 12, 12)
    private fun point(hour: Long, minute: Long = 0) = SeriesPoint(
        day.atStartOfDay(ZoneOffset.UTC).plusHours(hour).plusMinutes(minute).toInstant().toString(),
        mapOf(Do.BLOCK to 2L, Do.BYPASS to 8L, Do.REDIRECT to 1L, Do.SPOOF to 3L),
    )

    @Test fun completeDaysExcludeCurrentUtcDay() {
        val end = day.atTime(17, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
        val days = dashboardHeatmapDays(end)
        assertEquals(7, days.size)
        assertEquals(day.minusDays(7), days.first())
        assertEquals(day.minusDays(1), days.last())
    }

    @Test fun hourlyMissingIsNotZeroAndSpoofIsRedirected() {
        val cells = dashboardHourlyCounts(day, listOf(point(0), point(1), point(4)), Do.REDIRECT)
        assertEquals(24, cells.size)
        assertEquals(4L, cells[0])
        assertEquals(4L, cells[1])
        assertNull(cells[2])
        assertEquals(4L, cells[4])
        assertEquals(14L, dashboardHourlyCounts(day, listOf(point(0), point(1)), null)[0])
    }

    @Test fun coarseDuplicateOrUnalignedDataIsNotShownAsHourly() {
        assertTrue(dashboardHourlyCounts(day, listOf(point(0), point(2)), null).all { it == null })
        assertTrue(dashboardHourlyCounts(day, listOf(point(0), point(1), point(1)), null).all { it == null })
        assertTrue(dashboardHourlyCounts(day, listOf(point(0, 5), point(1, 5)), null).all { it == null })
    }
}
