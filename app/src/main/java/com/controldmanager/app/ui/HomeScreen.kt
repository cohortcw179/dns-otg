@file:OptIn(ExperimentalMaterial3Api::class)

package com.controldmanager.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigation.NavHostController
import com.controldmanager.app.api.*
import java.text.NumberFormat
import java.util.Locale

private val homeBlocked get() = Color(0xFFE93349)
private val homeBypassed get() = Palette.mix(Color(0xFF1BE3AD), Color(0xFF0FA678))
private val homeRedirected get() = Palette.mix(Color(0xFFE69201), Color(0xFFD08400))

private fun homeNumber(n: Long) = NumberFormat.getIntegerInstance().format(n)
private fun homePercent(n: Double) = String.format(Locale.getDefault(), "%.1f%%", n)
private fun homeDelta(current: Long, previous: Long?): String {
    val change = dashboardChange(current, previous)
    return when {
        previous == null -> "Comparison unavailable"
        previous == 0L && current > 0 -> "New activity vs previous"
        previous == 0L -> "No activity in either period"
        change != null -> (if (change > 0) "+" else "") + homePercent(change) + " vs previous"
        else -> "Comparison unavailable"
    }
}

@Composable
fun HomeScreen(nav: NavHostController) {
    val session = LocalSession.current
    val region = rememberLoader(session) { session.analyticsRegion(null) }
    var period by rememberSaveable { mutableIntStateOf(1) }
    var endpointId by rememberSaveable { mutableStateOf<String?>(null) }
    var profileId by rememberSaveable { mutableStateOf<String?>(null) }
    var range by rememberSaveable(stateSaver = TimeRangeSaver) { mutableStateOf(TimeRange.presets[period]) }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var pickDates by remember { mutableStateOf(false) }
    var picker by remember { mutableStateOf<String?>(null) }
    val devices = rememberLoader(session) { session.api.devices() }
    val profiles = rememberLoader(session) { session.api.profiles() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Home", fontWeight = FontWeight.SemiBold) },
                actions = {
                    IconButton(onClick = { nav.navigate("domain-test") }) { Icon(Solar.ShieldCheck, "Domain test") }
                    IconButton(onClick = {
                        range = range.refreshed()
                        if (region.data == null) region.reload()
                        devices.reload()
                        profiles.reload()
                    }) { Icon(Solar.Refresh, "Refresh dashboard") }
                },
                colors = cdTopBarColors(),
            )
        },
        contentWindowInsets = WindowInsets(0),
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TimeRange.presets.forEachIndexed { index, preset ->
                    CdChip(period == index, { period = index; range = preset.refreshed() }, { Text(preset.label) })
                }
                CdChip(period == -1, { pickDates = true }, { Text(if (period == -1) range.label else "Custom") })
            }
            Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CdChip(profileId != null, { picker = "profile" }, {
                    Text(profiles.data?.firstOrNull { it.pk == profileId }?.name ?: if (profileId == null) "All Profiles" else "Selected profile")
                }, enabled = profiles.data != null)
                CdChip(endpointId != null, { picker = "endpoint" }, {
                    Text(devices.data?.firstOrNull { it.pk == endpointId }?.name ?: if (endpointId == null) "All Endpoints" else "Selected endpoint")
                }, enabled = devices.data != null)
            }
            if (profiles.error != null || devices.error != null) {
                Text("Some filters could not load. Use refresh to retry.", Modifier.padding(horizontal = 16.dp), color = Palette.Muted, style = MaterialTheme.typography.labelMedium)
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CdChip(!advanced, { advanced = false }, { Text("Overview") })
                CdChip(advanced, { advanced = true }, { Text("Advanced") })
            }
            val r = region.data
            when {
                r != null && advanced -> AdvancedDashboard(r, range, StatScope(endpointId, profileId))
                r != null -> DashboardContent(nav, r, range, StatScope(endpointId, profileId)) { range = range.refreshed() }
                region.error != null -> ErrorState(region.error!!) { region.reload() }
                else -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }
        }
    }
    if (pickDates) CustomRangeDialog(onDismiss = { pickDates = false }) { picked ->
        range = picked; period = -1
    }
    when (picker) {
        "profile" -> PickerDialog(
            "Profile", listOf<Profile?>(null) + profiles.data.orEmpty(),
            { it?.name ?: "All Profiles" }, { it?.pk == profileId }, { picker = null },
        ) { profileId = it?.pk; picker = null }
        "endpoint" -> PickerDialog(
            "Endpoint", listOf<Device?>(null) + devices.data.orEmpty(),
            { it?.name ?: "All Endpoints" }, { it?.pk == endpointId }, { picker = null },
        ) { endpointId = it?.pk; picker = null }
    }
}

@Composable
private fun DashboardContent(nav: NavHostController, region: String, range: TimeRange, scope: StatScope, refresh: () -> Unit) {
    val api = LocalSession.current.api
    val series = rememberLoader(api, region, range, scope) { api.statSeries(region, range, scope) }
    val prior = rememberLoader(api, region, range, scope) {
        api.statSeries(region, previousDashboardRange(range), scope).takeIf { it.isNotEmpty() }?.let { DashboardCounts.from(it) }
    }
    val domains = rememberLoader(api, region, range, scope) {
        api.statBy(region, range, scope, "question", listOf("action[]" to Do.BLOCK.toString()), limit = 5)
    }
    val categories = rememberLoader(api, region, range, scope) {
        val counts = api.statCategories(region, range, scope)
        val taxonomy = api.trafficTaxonomy()
        counts.entries.sortedByDescending { it.value }.take(5).map { CountItem(taxonomy.label(it.key), it.value) }
    }
    var bars by rememberSaveable { mutableStateOf(false) }
    var action by rememberSaveable { mutableStateOf<Int?>(null) }
    var segment by rememberSaveable { mutableIntStateOf(0) }
    var statusExpanded by rememberSaveable { mutableStateOf(false) }
    val list = rememberLazyListState()
    LoaderBox(series, onRefresh = refresh, isScrolled = { list.isScrolledDown() }) { points ->
        val counts = remember(points) { DashboardCounts.from(points) }
        val previous = prior.data
        LazyColumn(
            state = list,
            contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 24.dp + LocalBottomBarSpace.current),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text("DNS overview", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("Selected period compared with the immediately preceding period of equal length.", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HomeMetric("Total queries", counts.total, previous?.total, Palette.Text, Modifier.weight(1f), prior.loading)
                    HomeMetric("Blocked", counts.blocked, previous?.blocked, homeBlocked, Modifier.weight(1f), prior.loading)
                }
            }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    HomeMetric("Bypassed", counts.bypassed, previous?.bypassed, homeBypassed, Modifier.weight(1f), prior.loading)
                    HomeMetric("Redirected", counts.redirected, previous?.redirected, homeRedirected, Modifier.weight(1f), prior.loading)
                }
            }
            if (points.isEmpty()) item { Text("No query buckets returned for this period. Check analytics settings or choose another range.", color = Palette.Muted) }
            item {
                CdCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Query breakdown", fontWeight = FontWeight.SemiBold)
                        val parts = listOf(
                            Triple("Blocked", counts.blocked, homeBlocked),
                            Triple("Bypassed", counts.bypassed, homeBypassed),
                            Triple("Redirected", counts.redirected, homeRedirected),
                            Triple("Other", counts.other, Palette.Muted),
                        )
                        val selected = parts[segment.coerceIn(parts.indices)]
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Box(Modifier.size(116.dp), contentAlignment = Alignment.Center) {
                                Canvas(Modifier.fillMaxSize().padding(9.dp)) {
                                    val stroke = Stroke(width = 13.dp.toPx())
                                    drawArc(Palette.Outline, -90f, 360f, false, style = stroke)
                                    if (counts.total > 0L) {
                                        var start = -90f
                                        parts.forEachIndexed { i, part ->
                                            val sweep = (part.second.toDouble() / counts.total * 360).toFloat()
                                            if (sweep > 0f) drawArc(part.third.copy(alpha = if (i == segment) 1f else 0.65f), start, sweep, false, style = stroke)
                                            start += sweep
                                        }
                                    }
                                }
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text(if (counts.total > 0) homePercent(selected.second * 100.0 / counts.total) else "—", fontWeight = FontWeight.Bold)
                                    Text(selected.first, color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            Column(Modifier.weight(1f)) {
                                parts.forEachIndexed { i, part ->
                                    if (part.second > 0L || i != 3) {
                                        TextButton(onClick = { segment = i }, contentPadding = PaddingValues(horizontal = 2.dp, vertical = 0.dp)) {
                                            Box(Modifier.size(9.dp).clip(CircleShape).background(part.third))
                                            Spacer(Modifier.width(6.dp))
                                            Text(part.first, color = Palette.Text, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(homeNumber(part.second), color = Palette.Text, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            item {
                CdCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Query activity", fontWeight = FontWeight.SemiBold)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CdChip(!bars, { bars = false }, { Text("Line") })
                            CdChip(bars, { bars = true }, { Text("Bars") })
                        }
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(null to "All", Do.BLOCK to "Blocked", Do.BYPASS to "Bypassed", Do.REDIRECT to "Redirected").forEach { (id, label) ->
                                CdChip(action == id, { action = id }, { Text(label) })
                            }
                        }
                        if (points.isNotEmpty()) QueriesChart(points, range, bars, action)
                        else Text("No data for this period", color = Palette.Muted)
                        if (counts.other > 0) Text("Other actions are included in the breakdown, not the activity chart.", color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            item { HomeRank("Top blocked domains", domains, homeBlocked, "No blocked domains in this period") }
            item {
                HomeRank("Top traffic categories", categories, Palette.Teal, "No category data in this period", "A query can belong to multiple categories.")
            }
            item {
                CdCard(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("Current device DNS", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                            TextButton(onClick = { statusExpanded = !statusExpanded }) { Text(if (statusExpanded) "Hide" else "Show") }
                        }
                        if (statusExpanded) StatusSection()
                        else Text("View connection, protocol and approximate latency for this phone.", color = Palette.Muted, style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            item {
                OutlinedButton(onClick = { nav.navigate("analytics") { launchSingleTop = true } }, modifier = Modifier.fillMaxWidth()) { Text("Open detailed analytics") }
            }
        }
    }
}

@Composable
private fun HomeMetric(label: String, count: Long, previous: Long?, color: Color, modifier: Modifier, loading: Boolean) {
    CdCard(modifier) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(label, color = Palette.Muted, style = MaterialTheme.typography.labelMedium)
            Text(homeNumber(count), color = color, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(if (loading) "Loading comparison…" else homeDelta(count, previous), color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
        }
    }
}

@Composable
internal fun HomeRank(title: String, loader: Loader<List<CountItem>>, color: Color, empty: String, note: String? = null) {
    CdCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            val data = loader.data
            when {
                loader.loading && data == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                loader.error != null && data == null -> {
                    Text("Could not load this section.", color = Palette.Muted)
                    TextButton(onClick = { loader.reload() }) { Text("Retry") }
                }
                data.isNullOrEmpty() -> Text(empty, color = Palette.Muted)
                else -> {
                    val max = data.maxOf { it.count }.coerceAtLeast(1L)
                    data.forEach { item ->
                        Row {
                            Text(item.value, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(homeNumber(item.count), color = Palette.Muted)
                        }
                        Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(Palette.Outline)) {
                            Box(Modifier.fillMaxWidth((item.count.toDouble() / max).toFloat().coerceIn(0f, 1f)).fillMaxHeight().background(color))
                        }
                    }
                    if (note != null) Text(note, color = Palette.Muted, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}
