package com.xscanner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.xscanner.app.WifiState
import com.xscanner.app.model.WifiNetwork
import com.xscanner.app.util.Signal

@Composable
fun WifiTab(
    state: WifiState,
    now: Long,
    onOpen: (String) -> Unit,
    onOpenWifiSettings: () -> Unit,
) {
    var hideThrottleHint by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!state.wifiEnabled) {
            item {
                NoticeCard(
                    title = "WiFi is off",
                    message = "Turn WiFi on to see the networks around you.",
                    action = "Turn on",
                    onAction = onOpenWifiSettings,
                )
            }
        }
        if (state.throttled && !hideThrottleHint) {
            item {
                NoticeCard(
                    title = "Android is limiting scans",
                    message = "Android allows only 4 WiFi scans every 2 minutes, so this list can lag. " +
                        "For live updates: Settings → Developer options → turn off \"Wi-Fi scan throttling\".",
                    action = "Got it",
                    onAction = { hideThrottleHint = true },
                )
            }
        }
        if (state.networks.isEmpty()) {
            item { EmptyHint("Looking for WiFi networks…") }
        } else {
            item { WifiSummary(state.networks) }
        }
        items(state.networks, key = { it.bssid }) { n ->
            val ageSec = ((now - n.seenAtMs) / 1000).coerceAtLeast(0)
            ScanRow(
                rssi = n.rssi,
                title = n.ssid.ifEmpty { "(hidden network)" },
                titleDim = n.ssid.isEmpty(),
                subtitle = "${n.band} · ch ${n.channel} · ${n.bssid}",
                tags = listOfNotNull(
                    TagSpec(n.security, warn = n.security == "Open" || n.security == "WEP"),
                    n.standard?.let { TagSpec(it) },
                    n.channelWidthMhz?.let { TagSpec("$it MHz") },
                ),
                distance = Signal.formatDistance(n.distanceM),
                age = Signal.formatAge(ageSec),
                faded = ageSec > 60,
                onClick = { onOpen(n.bssid) },
            )
        }
    }
}

@Composable
private fun WifiSummary(networks: List<WifiNetwork>) {
    val byBand = networks.groupingBy { it.band }.eachCount()
    val busiest = networks
        .filter { it.channel > 0 }
        .groupingBy { "ch ${it.channel} (${it.band})" }
        .eachCount()
        .maxByOrNull { it.value }
    val bands = listOf("2.4 GHz", "5 GHz", "6 GHz")
        .joinToString("  ·  ") { "$it: ${byBand[it] ?: 0}" }
    val text = buildString {
        append("${networks.size} networks   $bands")
        if (busiest != null && busiest.value > 1) {
            append("\nBusiest channel: ${busiest.key}, ${busiest.value} networks")
        }
    }
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
    )
}

@Composable
fun EmptyHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 48.dp),
    )
}
