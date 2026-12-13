package com.controldmanager.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.controldmanager.app.api.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun advancedNumber(n: Long) = NumberFormat.getIntegerInstance().format(n)
private fun advancedPercent(n: Double) = String.format(Locale.getDefault(), "%.1f%%", n)
private val advancedBlocked get() = Palette.Red
private val advancedBypassed get() = Palette.Teal
private val advancedRedirected get() = Palette.Orange

private data class HeatDay(val day: LocalDate, val points: List<SeriesPoint>?, val error: Boolean = false)
private data class LatencySample(val time: Long, val ms: Int?)

@Composable
internal fun AdvancedDashboard(region: String, range: TimeRange, scope: StatScope) {
    val api = LocalSession.current.api
    var panel by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("Activity", "Rules & filters", "Traffic", "Latency").forEachIndexed { i, label ->
                CdChip(panel == i, { panel = i }, { Text(label) })
            }
        }
        key(panel) {
            when (panel) {
                0 -> ActivityPanel(api, region, range, scope)
                1 -> RulesPanel(api, region, range, scope)
                2 -> TrafficPanel(api, region, range, scope)
                else -> LatencyPanel()
            }
        }
    }
}

@Composable
private fun AdvancedList(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp + LocalBottomBarSpace.current),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun ActivityPanel(api: ControlDApi, region: String, range: TimeRange, scope: StatScope) {
    val days = remember(range.end) { dashboardHeatmapDays(range.end) }
    var action by rememberSaveable { mutableStateOf<Int?>(null) }
    val heat = rememberLoader(api, region, days, scope, range.tick) {
        // Seven bounded requests (one per day), not 168 individual count requests.
        days.map { day ->
            val end = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            try {
                HeatDay(day, api.statSeries(region, TimeRange("Day", 86400, end), scope, buckets = 24))
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { HeatDay(day, null, true) }
        }
    }
    val data = heat.data
    val grid = remember(data, action) { data?.map { row -> dashboardHourlyCounts(row.day, row.points.orEmpty(), action) } }
    var selected by remember(data, action) { mutableStateOf<Pair<Int, Int>?>(null) }
    val current = rememberLoader(api, region, range, scope) { api.statSeries(region, range, scope) }
    val previous = rememberLoader(api, region, range, scope) { api.statSeries(region, previousDashboardRange(range), scope) }
    AdvancedList {
        CdCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Hourly activity heatmap", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    TextButton(onClick = { heat.reload() }, enabled = !heat.loading) { Text("Refresh") }
                }
                Text("Seven complete UTC days before the selected end date. Unreported or unverified hourly buckets appear grey, not zero.", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(null to "All", Do.BLOCK to "Blocked", Do.BYPASS to "Bypassed", Do.REDIRECT to "Redirected").forEach { (id, label) ->
                        CdChip(action == id, { action = id }, { Text(label) })
                    }
                }
                when {
                    data == null && heat.error != null -> {
                        Text("Could not load hourly activity.", color = Palette.Muted)
                        TextButton(onClick = { heat.reload() }) { Text("Retry") }
                    }
                    data == null || grid == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    else -> {
                        val maximum = grid.flatten().filterNotNull().maxOrNull()?.coerceAtLeast(1L) ?: 1L
                        val accent = when (action) {
                            Do.BLOCK -> advancedBlocked
                            Do.REDIRECT -> advancedRedirected
                            else -> advancedBypassed
                        }
                        Column(Modifier.horizontalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text("UTC", Modifier.width(60.dp), style = MaterialTheme.typography.labelSmall)
                                (0..23).forEach { hour ->
                                    Box(Modifier.width(19.dp), contentAlignment = Alignment.Center) {
                                        if (hour % 3 == 0) Text("%02d".format(hour), style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                            data.forEachIndexed { rowIndex, day ->
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                    Text(day.day.format(DateTimeFormatter.ofPattern("d MMM")), Modifier.width(60.dp), style = MaterialTheme.typography.labelSmall)
                                    grid[rowIndex].forEachIndexed { hour, count ->
                                        val fill = if (count == null) Palette.Outline else accent.copy(alpha = if (count == 0L) 0.07f else (0.18 + 0.82 * kotlin.math.sqrt(count.toDouble() / maximum)).toFloat())
                                        val shape = RoundedCornerShape(3.dp)
                                        val active = selected == (rowIndex to hour)
                                        Box(Modifier.size(19.dp).clip(shape).background(fill)
                                            .border(if (active) 2.dp else 0.dp, if (active) Palette.Text else Color.Transparent, shape)
                                            .semantics { contentDescription = "${day.day}, ${hour}:00 UTC: ${count?.let(::advancedNumber) ?: "unavailable"}" }
                                            .clickable { selected = rowIndex to hour })
                                    }
                                }
                            }
                        }
                        val detail = selected
                        Text(if (detail == null) "Tap a cell for its count. Darker colour means more queries." else {
                            val (row, hour) = detail
                            "${data[row].day} · %02d:00 UTC · ".format(hour) + (grid[row][hour]?.let { "${advancedNumber(it)} queries" } ?: "No verified hourly data")
                        }, style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                        if (grid.flatten().all { it == null }) Text("The analytics service did not return verifiable hourly buckets for this scope. Try a different endpoint or period.", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                        if (data.any { it.error }) Text("Some days could not be fetched.", color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
        }
        CdCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Period comparison", fontWeight = FontWeight.SemiBold)
                Text("Selected date range vs the preceding equal-length range. Counts are grouped by action.", style = MaterialTheme.typography.bodySmall, color = Palette.Muted)
                val c = current.data
                val p = previous.data
                when {
                    current.error != null || previous.error != null -> {
                        Text("Comparison unavailable.", color = Palette.Muted)
                        TextButton(onClick = { current.reload(); previous.reload() }) { Text("Retry") }
                    }
                    c == null || p == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                    c.isEmpty() || p.isEmpty() -> Text("At least one period has no reported buckets.", color = Palette.Muted)
                    else -> {
                        val now = DashboardCounts.from(c)
                        val old = DashboardCounts.from(p)
                        Text("Current / Previous", color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
                        ComparisonRow("Total", now.total, old.total, Palette.Text)
                        ComparisonRow("Blocked", now.blocked, old.blocked, advancedBlocked)
                        ComparisonRow("Bypassed", now.bypassed, old.bypassed, advancedBypassed)
                        ComparisonRow("Redirected", now.redirected, old.redirected, advancedRedirected)
                        if (now.other > 0 || old.other > 0) ComparisonRow("Other", now.other, old.other, Palette.Muted)
                    }
                }
            }
        }
    }
}

@Composable
private fun ComparisonRow(label: String, current: Long, previous: Long, color: Color) {
    val max = maxOf(current, previous, 1L)
    val delta = dashboardChange(current, previous)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), fontWeight = FontWeight.Medium)
        Text(delta?.let { (if (it > 0) "+" else "") + advancedPercent(it) } ?: if (current > 0) "New activity" else "—", color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f).height(7.dp).background(Palette.Outline, RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth((current.toDouble()/max).toFloat()).fillMaxHeight().background(color, RoundedCornerShape(4.dp)))
        }
        Text(advancedNumber(current), style = MaterialTheme.typography.labelSmall)
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.weight(1f).height(7.dp).background(Palette.Outline, RoundedCornerShape(4.dp))) {
            Box(Modifier.fillMaxWidth((previous.toDouble()/max).toFloat()).fillMaxHeight().background(Palette.Muted, RoundedCornerShape(4.dp)))
        }
        Text(advancedNumber(previous), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
private fun RulesPanel(api: ControlDApi, region: String, range: TimeRange, scope: StatScope) {
    var action by rememberSaveable { mutableStateOf(Do.BLOCK) }
    val selectedScope = scope.copy(actions = if (action == Do.REDIRECT) listOf(Do.REDIRECT, Do.SPOOF) else listOf(action))
    val rules = rememberLoader(api, region, range, selectedScope) {
        api.statBy(region, range, selectedScope, "triggerValue", listOf("trigger" to "custom"), limit = 10)
    }
    val session = LocalSession.current
    val filters = rememberLoader(api, region, range, selectedScope) {
        val names = session.filterNames()
        api.statBy(region, range, selectedScope, "triggerValue", listOf("trigger" to "filter"), limit = 10)
            .map { CountItem(names[it.value] ?: it.value, it.count) }
    }
    val services = rememberLoader(api, region, range, selectedScope) {
        api.statBy(region, range, selectedScope, "triggerValue", listOf("trigger" to "service"), limit = 10)
    }
    val totals = rememberLoader(api, region, range, selectedScope) {
        coroutineScope {
            listOf("custom", "filter", "service").map { trigger ->
                async { CountItem(trigger, api.statCount(region, range, selectedScope, listOf("trigger" to trigger))) }
            }.awaitAll()
        }
    }
    val color = when (action) { Do.BLOCK -> advancedBlocked; Do.REDIRECT -> advancedRedirected; else -> advancedBypassed }
    AdvancedList {
        Text("Observed rule activity", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("Shows matches recorded by Control D within the selected range and scope. No matches do not prove a rule is unused or safe to delete.", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Do.BLOCK to "Blocked", Do.BYPASS to "Bypassed", Do.REDIRECT to "Redirected").forEach { (id, label) ->
                CdChip(action == id, { action = id }, { Text(label) })
            }
        }
        HomeRank("Matches by trigger type", totals, color, "No recorded matches")
        HomeRank("Top custom rule triggers", rules, color, "No recorded custom-rule matches", "Top 10 reported trigger values, not a complete rule inventory.")
        HomeRank("Top filter triggers", filters, color, "No recorded filter matches")
        HomeRank("Top service triggers", services, color, "No recorded service matches")
    }
}

@Composable
private fun TrafficPanel(api: ControlDApi, region: String, range: TimeRange, scope: StatScope) {
    val protocols = rememberLoader(api, region, range, scope) {
        coroutineScope {
            listOf("doh" to "DoH", "doh3" to "DoH3", "dot" to "DoT", "doq" to "DoQ", "legacy" to "Legacy DNS").map { (id, label) ->
                async { CountItem(label, api.statCount(region, range, scope.copy(protocol = id))) }
            }.awaitAll().sortedByDescending { it.count }
        }
    }
    var refinement by rememberSaveable { mutableStateOf<String?>(null) }
    val taxonomy = rememberLoader(api) { api.trafficTaxonomy() }
    val catScope = scope.copy(categories = refinement?.let { taxonomy.data?.idsFor(it) })
    val categories = rememberLoader(api, region, range, catScope) { loadCategoryStats(api, region, range, catScope) }
    val countries = rememberLoader(api, region, range, scope) { api.statBy(region, range, scope, "srcCountry", limit = 10) }
    AdvancedList {
        HomeRank("DNS protocol distribution", protocols, Palette.Teal, "No protocol counts", "Counts per reported protocol. Unrecognised protocols may not be included.")
        TrafficCategoriesCard(categories, refinement) { refinement = it }
        HomeRank("Top source countries", countries, Palette.Teal, "No country information", "Country codes are reported by Control D.")
    }
}

@Composable
private fun LatencyPanel() {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var running by remember { mutableStateOf(false) }
    var samples by remember { mutableStateOf<List<LatencySample>>(emptyList()) }
    LaunchedEffect(running, lifecycle) {
        if (running) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val value = try { measureDashboardLatency() }
                catch (e: CancellationException) { throw e }
                catch (_: Exception) { null }
                samples = (samples + LatencySample(System.currentTimeMillis(), value)).takeLast(60)
                delay(10_000L)
            }
        }
    }
    val valid = samples.mapNotNull { it.ms }
    val accent = Palette.Teal
    AdvancedList {
        CdCard(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Live latency monitor", fontWeight = FontWeight.SemiBold)
                Text("Measures the current phone's approximate Control D RTT, not historical DNS query latency or the selected remote endpoint. Samples only while this screen is visible and the app is resumed.", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { running = !running }) { Text(if (running) "Stop" else "Start monitoring") }
                    OutlinedButton(onClick = { samples = emptyList() }, enabled = samples.isNotEmpty()) { Text("Clear") }
                }
                Text(if (running) "Monitoring · about every 10 seconds" else "Stopped", color = Palette.Muted, style = MaterialTheme.typography.labelMedium)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Column { Text("Average", color = Palette.Muted); Text(if (valid.isEmpty()) "—" else "${valid.average().toInt()} ms", fontWeight = FontWeight.Bold) }
                    Column { Text("Minimum", color = Palette.Muted); Text(valid.minOrNull()?.let { "${it} ms" } ?: "—", fontWeight = FontWeight.Bold) }
                    Column { Text("Maximum", color = Palette.Muted); Text(valid.maxOrNull()?.let { "${it} ms" } ?: "—", fontWeight = FontWeight.Bold) }
                }
                if (samples.isEmpty()) Text("Start monitoring to collect samples.", color = Palette.Muted)
                else {
                    val peak = maxOf(1, valid.maxOrNull() ?: 1)
                    val first = samples.first().time
                    val span = (samples.last().time - first).coerceAtLeast(1L)
                    val outline = Palette.Outline
                    Canvas(Modifier.fillMaxWidth().height(150.dp)) {
                        val inset = 6.dp.toPx()
                        val w = (size.width - 2 * inset).coerceAtLeast(1f)
                        val h = (size.height - 2 * inset).coerceAtLeast(1f)
                        repeat(4) { i ->
                            val y = inset + h * i / 3
                            drawLine(outline, Offset(inset, y), Offset(inset + w, y))
                        }
                        fun point(s: LatencySample) = Offset(inset + ((s.time - first).toDouble() / span).toFloat() * w, inset + (1f - s.ms!!.toFloat() / peak) * h)
                        samples.zipWithNext().forEach { (a, b) ->
                            if (a.ms != null && b.ms != null && b.time - a.time < 30_000L) drawLine(accent, point(a), point(b), strokeWidth = 2.dp.toPx())
                        }
                        samples.filter { it.ms != null }.forEach { drawCircle(accent, 3.dp.toPx(), point(it)) }
                    }
                    val fmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(fmt.format(Date(samples.first().time)), style = MaterialTheme.typography.labelSmall, color = Palette.Muted)
                        Text(fmt.format(Date(samples.last().time)), style = MaterialTheme.typography.labelSmall, color = Palette.Muted)
                    }
                    Text("${valid.size} valid / ${samples.size} samples", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                    if (samples.last().ms == null) Text("Latest measurement unavailable.", color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
                    samples.takeLast(5).asReversed().forEach { s ->
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(fmt.format(Date(s.time)), style = MaterialTheme.typography.labelSmall)
                            Text(s.ms?.let { "${it} ms" } ?: "Unavailable", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Text("Up to 60 samples in memory. Leaving this panel clears the session; nothing is written to disk.", color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
            }
        }
    }
}
