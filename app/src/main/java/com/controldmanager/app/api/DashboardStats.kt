package com.controldmanager.app.api

/** Action buckets are mutually exclusive; unknown actions must still contribute to the total. */
internal data class DashboardCounts(
    val blocked: Long, val bypassed: Long, val redirected: Long, val other: Long,
) {
    val total: Long get() = blocked + bypassed + redirected + other
    val blockedPercent: Double? get() = if (total > 0) blocked * 100.0 / total else null

    companion object {
        fun from(points: List<SeriesPoint>): DashboardCounts {
            val counts = mutableMapOf<Int, Long>()
            points.forEach { p -> p.counts.forEach { (a, n) ->
                counts[a] = (counts[a] ?: 0L) + n
            } }
            val known = setOf(Do.BLOCK, Do.BYPASS, Do.SPOOF, Do.REDIRECT)
            return DashboardCounts(
                counts[Do.BLOCK] ?: 0L, counts[Do.BYPASS] ?: 0L,
                (counts[Do.SPOOF] ?: 0L) + (counts[Do.REDIRECT] ?: 0L),
                counts.filterKeys { it !in known }.values.sum(),
            )
        }
    }
}

/** The immediately preceding, equally long window, using the current window's start as its end. */
internal fun previousDashboardRange(range: TimeRange): TimeRange =
    TimeRange(range.label, range.seconds, end = range.end - range.seconds * 1000)

internal fun dashboardChange(current: Long, previous: Long?): Double? =
    if (previous == null || previous <= 0L) null else (current.toDouble() - previous) * 100.0 / previous
