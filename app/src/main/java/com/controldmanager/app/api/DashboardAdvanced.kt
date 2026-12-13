package com.controldmanager.app.api

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

internal const val DASHBOARD_HOUR_MS = 3_600_000L

/** Seven complete UTC days before the selected window's end. No partial day or DST ambiguity. */
internal fun dashboardHeatmapDays(endMs: Long): List<LocalDate> {
    val endDay = Instant.ofEpochMilli(endMs).atZone(ZoneOffset.UTC).toLocalDate()
    return (7L downTo 1L).map { endDay.minusDays(it) }
}

/** A missing cell is not zero. Reject unexpected bucket spacing instead of assigning coarse counts to hours. */
internal fun dashboardHourlyCounts(day: LocalDate, points: List<SeriesPoint>, action: Int?): List<Long?> {
    val start = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    val end = start + 24 * DASHBOARD_HOUR_MS
    val parsed = points.map { p ->
        val time = runCatching { Instant.parse(p.time).toEpochMilli() }.getOrNull() ?: return List(24) { null }
        time to p
    }.filter { (time, _) -> time in start until end }
    if (parsed.any { (time, _) -> (time - start) % DASHBOARD_HOUR_MS != 0L }) return List(24) { null }
    if (parsed.map { it.first }.distinct().size != parsed.size) return List(24) { null }
    val sorted = parsed.sortedBy { it.first }
    // The API can choose its own resolution. Without evidence of consecutive hourly buckets,
    // we cannot establish that a sparse response is truly hourly.
    if (sorted.zipWithNext().none { (a, b) -> b.first - a.first == DASHBOARD_HOUR_MS }) return List(24) { null }
    val byHour = sorted.associate { (time, point) ->
        val n = when (action) {
            null -> point.counts.values.sum()
            Do.REDIRECT -> (point.counts[Do.REDIRECT] ?: 0L) + (point.counts[Do.SPOOF] ?: 0L)
            else -> point.counts[action] ?: 0L
        }
        ((time - start) / DASHBOARD_HOUR_MS).toInt() to n
    }
    return List(24) { byHour[it] }
}
