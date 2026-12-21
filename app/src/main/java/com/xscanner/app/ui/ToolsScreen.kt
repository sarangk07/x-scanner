@file:OptIn(ExperimentalMaterial3Api::class)

package com.xscanner.app.ui

import android.content.Context
import android.graphics.Paint
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xscanner.app.ScanViewModel
import com.xscanner.app.WifiState
import com.xscanner.app.export.Exporter
import com.xscanner.app.model.MODE_GPS
import com.xscanner.app.model.MODE_ROOM
import com.xscanner.app.model.SeenDevice
import com.xscanner.app.model.SessionInfo
import com.xscanner.app.model.TYPE_BLE
import com.xscanner.app.model.TYPE_WIFI
import com.xscanner.app.model.WifiNetwork
import com.xscanner.app.survey.SurveyState
import com.xscanner.app.util.TimeText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.pow

@Composable
fun ToolsScreen(
    vm: ScanViewModel,
    wifi: WifiState,
    survey: SurveyState,
    alertsEnabled: Boolean,
    onShowSession: (SessionInfo) -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val tabs = listOf("Channels", "History", "Saved", "Settings")
    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = tab) {
            tabs.forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t, maxLines = 1) })
            }
        }
        when (tab) {
            0 -> ChannelsPanel(wifi.networks)
            1 -> HistoryPanel(vm)
            2 -> SavedPanel(vm, survey, onShowSession)
            else -> SettingsPanel(vm, alertsEnabled)
        }
    }
}

// ============================== Channels ==============================

private val palette = listOf(
    Color(0xFF00E5A0), Color(0xFF4FC3F7), Color(0xFFFFC107), Color(0xFFFF7043), Color(0xFFBA68C8),
    Color(0xFF9BE15D), Color(0xFFF06292), Color(0xFF4DD0E1), Color(0xFFFFD54F), Color(0xFF7986CB),
)

private fun networkColor(key: String): Color = palette[(key.hashCode() and 0x7fffffff) % palette.size]

/** Least busy of the non-overlapping 2.4 GHz channels. Close, strong networks count the most. */
private fun bestChannel24(list: List<WifiNetwork>): Int = listOf(1, 6, 11).minBy { ch ->
    list.sumOf { n ->
        val d = abs(n.channel - ch)
        if (d >= 5) 0.0 else 10.0.pow((n.rssi + 100) / 10.0) * (1 - d / 5.0)
    }
}

@Composable
private fun ChannelsPanel(networks: List<WifiNetwork>) {
    val n24 = networks.filter { it.band == "2.4 GHz" && it.channel in 1..14 }
    val n5 = networks.filter { it.band == "5 GHz" }
    val n6 = networks.filter { it.band == "6 GHz" }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Text("2.4 GHz (${n24.size} networks)", style = MaterialTheme.typography.titleMedium)
        Text(
            "Each hill is one network: wider = more channels used, taller = stronger. Hills that overlap slow each other down.",
            style = MaterialTheme.typography.bodySmall,
            color = muted,
        )
        Spacer(Modifier.height(8.dp))
        ChannelChart24(n24, Modifier.fillMaxWidth().height(230.dp))
        if (n24.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(14.dp)) {
                    Text(
                        "Best 2.4 GHz channel for your router: ${bestChannel24(n24)}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = Accent,
                    )
                    Text(
                        "Only channels 1, 6 and 11 don't overlap, so pick one of those. Change it in your router's settings page.",
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                }
            }
        }
        Spacer(Modifier.height(20.dp))
        Text("5 GHz (${n5.size} networks)", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(6.dp))
        ChannelTable(n5)
        if (n6.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Text("6 GHz (${n6.size} networks)", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            ChannelTable(n6)
        }
    }
}

@Composable
private fun ChannelChart24(list: List<WifiNetwork>, modifier: Modifier = Modifier) {
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    val axisPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(200, 154, 166, 191)
            textAlign = Paint.Align.CENTER
        }
    }
    val namePaint = remember {
        Paint().apply {
            isAntiAlias = true
            textAlign = Paint.Align.CENTER
        }
    }
    Canvas(modifier) {
        val left = 30.dp.toPx()
        val right = size.width - 8.dp.toPx()
        val top = 14.dp.toPx()
        val bottom = size.height - 20.dp.toPx()
        fun x(ch: Float) = left + (ch + 1f) / 16f * (right - left) // channels -1..15
        fun y(rssi: Int) = bottom - ((rssi.coerceIn(-100, -20) + 100) / 80f) * (bottom - top)
        axisPaint.textSize = 10.sp.toPx()
        namePaint.textSize = 10.sp.toPx()

        for (db in listOf(-90, -70, -50, -30)) {
            drawLine(gridColor, Offset(left, y(db)), Offset(right, y(db)), 1f)
            drawContext.canvas.nativeCanvas.drawText("$db", left / 2, y(db) + 4.dp.toPx(), axisPaint)
        }
        for (ch in 1..14) {
            drawContext.canvas.nativeCanvas.drawText("$ch", x(ch.toFloat()), size.height - 4.dp.toPx(), axisPaint)
        }

        list.sortedBy { it.rssi }.forEach { n ->
            val half = ((n.channelWidthMhz ?: 20) / 10f).coerceIn(2f, 4f) // 20 MHz ≈ ±2 channels
            val l = x(n.channel - half)
            val r = x(n.channel + half)
            val peak = y(n.rssi)
            val ctrl = bottom - (bottom - peak) * 4f / 3f // makes the curve top out exactly at the peak
            val hill = Path().apply {
                moveTo(l, bottom)
                cubicTo(l + (r - l) * 0.15f, ctrl, r - (r - l) * 0.15f, ctrl, r, bottom)
            }
            val color = networkColor(n.bssid)
            drawPath(hill, color.copy(alpha = 0.15f))
            drawPath(hill, color, style = Stroke(2.dp.toPx()))
        }
        list.sortedByDescending { it.rssi }.take(10).forEach { n ->
            namePaint.color = networkColor(n.bssid).toArgb()
            drawContext.canvas.nativeCanvas.drawText(
                n.ssid.ifEmpty { "(hidden)" }.take(14),
                x(n.channel.toFloat()),
                y(n.rssi) - 4.dp.toPx(),
                namePaint,
            )
        }
    }
}

@Composable
private fun ChannelTable(list: List<WifiNetwork>) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    if (list.isEmpty()) {
        Text("No networks on this band right now.", style = MaterialTheme.typography.bodySmall, color = muted)
        return
    }
    val rows = list.groupBy { it.channel }.toSortedMap()
    val maxCount = rows.values.maxOf { it.size }
    rows.forEach { (ch, nets) ->
        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("ch $ch", Modifier.width(64.dp), fontFamily = FontFamily.Monospace)
            Box(
                Modifier
                    .weight(1f)
                    .height(10.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxHeight()
                        .fillMaxWidth((nets.size / maxCount.toFloat()).coerceIn(0.05f, 1f))
                        .background(Accent.copy(alpha = 0.6f), RoundedCornerShape(5.dp)),
                )
            }
            Text(
                "${nets.size} · best ${nets.maxOf { it.rssi }} dBm",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
    }
    val quietest = rows.minBy { it.value.size }.key
    Text(
        "Least busy channel here: $quietest",
        style = MaterialTheme.typography.bodySmall,
        color = Accent,
        modifier = Modifier.padding(top = 4.dp),
    )
}

// ============================== History ==============================

@Composable
private fun HistoryPanel(vm: ScanViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var typeFilter by rememberSaveable { mutableIntStateOf(0) } // 0 all, 1 wifi, 2 bluetooth
    var query by rememberSaveable { mutableStateOf("") }
    var namedOnly by rememberSaveable { mutableStateOf(true) }
    var reload by remember { mutableIntStateOf(0) }
    var confirmClear by remember { mutableStateOf(false) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    LaunchedEffect(Unit) {
        while (true) {
            delay(15_000)
            reload++
        }
    }
    val list by produceState(emptyList<SeenDevice>(), typeFilter, query, namedOnly, reload) {
        delay(250) // wait until typing stops
        val type = when (typeFilter) {
            1 -> TYPE_WIFI
            2 -> TYPE_BLE
            else -> null
        }
        value = vm.history(type, query, namedOnly)
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("All", "WiFi", "Bluetooth").forEachIndexed { i, label ->
                    FilterChip(selected = typeFilter == i, onClick = { typeFilter = i }, label = { Text(label) })
                }
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search name or MAC") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = namedOnly, onCheckedChange = { namedOnly = it })
                Text("Only devices with a name", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                TextButton(onClick = {
                    scope.launch {
                        Exporter.share(context, "x-scanner-history.csv", "text/csv", Exporter.historyCsv(vm.allHistory()))
                    }
                }) { Text("Export") }
                TextButton(onClick = { confirmClear = true }) { Text("Clear") }
            }
        }
        LazyColumn(
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            if (list.isEmpty()) {
                item { EmptyHint("Nothing here yet. Everything the app sees is remembered here.") }
            }
            items(list, key = { it.key }) { d ->
                Card(shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = (if (d.type == TYPE_WIFI) "📶 " else "🔵 ") + d.name.ifBlank { "(no name)" },
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = listOf(d.key, d.detail).filter { it.isNotBlank() }.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = muted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "First seen ${TimeText.dateTime(d.firstSeen)} · last ${TimeText.ago(d.lastSeen)}",
                                style = MaterialTheme.typography.labelSmall,
                                color = muted,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${d.bestRssi} dBm", color = signalColor(d.bestRssi), fontWeight = FontWeight.Bold)
                            Text("${d.timesSeen}×", style = MaterialTheme.typography.labelSmall, color = muted)
                        }
                    }
                }
            }
        }
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            title = { Text("Clear history?") },
            text = { Text("This forgets every device the app has seen. Saved walks and room maps are kept.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.clearHistory()
                    confirmClear = false
                    reload++
                }) { Text("Clear") }
            },
            dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("Cancel") } },
        )
    }
}

// ============================== Saved walks & rooms ==============================

@Composable
private fun SavedPanel(vm: ScanViewModel, survey: SurveyState, onShowSession: (SessionInfo) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf<SessionInfo?>(null) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val recordingId = if (survey.recording) survey.gps?.id else null

    LazyColumn(
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item {
            Text(
                "Your saved walks and room maps. Share them as CSV (opens in Excel / Google Sheets) " +
                    "or KML (opens in Google Earth).",
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
        }
        if (survey.sessions.isEmpty()) {
            item { EmptyHint("Nothing saved yet. Record a walk or a room map in the Map tab.") }
        }
        items(survey.sessions, key = { it.id }) { s ->
            val isRecording = s.id == recordingId
            // While recording, opening another walk would hide the live one.
            val canShow = !(survey.recording && s.mode == MODE_GPS && !isRecording)
            Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 4.dp)) {
                    Text(
                        text = (if (s.mode == MODE_ROOM) "🏠 Room map" else "🚶 Walk") + " · " + TimeText.dateTime(s.startedAt),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${s.samples} readings · ${s.devices} devices" + (if (isRecording) " · recording now" else ""),
                        style = MaterialTheme.typography.bodySmall,
                        color = muted,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                        TextButton(onClick = { onShowSession(s) }, enabled = canShow) { Text("Show") }
                        TextButton(onClick = {
                            scope.launch {
                                val samples = vm.sessionSamples(s.id)
                                Exporter.share(context, Exporter.fileName(s, "csv"), "text/csv", Exporter.sessionCsv(samples))
                            }
                        }) { Text("CSV") }
                        if (s.mode == MODE_GPS) {
                            TextButton(onClick = {
                                scope.launch {
                                    val samples = vm.sessionSamples(s.id)
                                    val title = "X-Scanner walk ${TimeText.dateTime(s.startedAt)}"
                                    Exporter.share(
                                        context,
                                        Exporter.fileName(s, "kml"),
                                        "application/vnd.google-earth.kml+xml",
                                        Exporter.sessionKml(title, samples),
                                    )
                                }
                            }) { Text("KML") }
                        }
                        TextButton(onClick = { confirmDelete = s }, enabled = !isRecording) { Text("Delete") }
                    }
                }
            }
        }
    }

    confirmDelete?.let { s ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text("Delete this ${if (s.mode == MODE_ROOM) "room map" else "walk"}?") },
            text = { Text("${s.samples} readings will be deleted. This can't be undone.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.deleteSession(s.id)
                    confirmDelete = null
                }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("Cancel") } },
        )
    }
}

// ============================== Settings ==============================

@Composable
private fun SettingsPanel(vm: ScanViewModel, alertsEnabled: Boolean) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val version = remember { appVersion(context) }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("New device alerts", style = MaterialTheme.typography.titleSmall)
                Text(
                    "Show a message when a WiFi network or a named Bluetooth device appears that the app has never seen before.",
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
            Spacer(Modifier.width(12.dp))
            Switch(checked = alertsEnabled, onCheckedChange = { vm.setAlertsEnabled(it) })
        }
        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Text("Tips", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "• Live WiFi updates: Settings → About phone → tap \"Build number\" 7 times → Developer options → " +
                "turn off \"Wi-Fi scan throttling\".\n\n" +
                "• Location must be ON, or Android hides WiFi networks from apps.\n\n" +
                "• Distances are guesses from signal strength. Walls, people and phone cases all change them.\n\n" +
                "• Phones change their Bluetooth MAC address often for privacy, so the same phone can appear as " +
                "several devices.\n\n" +
                "• Walks and room maps only record while the app is open on screen.",
            style = MaterialTheme.typography.bodySmall,
            color = muted,
        )
        HorizontalDivider(Modifier.padding(vertical = 16.dp))
        Text("About", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        Text(
            "X-Scanner $version. It only listens to signals that devices broadcast publicly; it never connects " +
                "to them. Everything stays on this phone until you export it. Map data © OpenStreetMap contributors.",
            style = MaterialTheme.typography.bodySmall,
            color = muted,
        )
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = { vm.clearHistory() }) { Text("Clear device history") }
    }
}

@Suppress("DEPRECATION")
private fun appVersion(context: Context): String = try {
    context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "?"
} catch (e: Exception) {
    "?"
}
