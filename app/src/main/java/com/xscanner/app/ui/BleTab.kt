package com.xscanner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.xscanner.app.BleState
import com.xscanner.app.util.Signal

@Composable
fun BleTab(
    state: BleState,
    now: Long,
    classicEnabled: Boolean,
    onClassicChange: (Boolean) -> Unit,
    onOpen: (String) -> Unit,
    onEnableBluetooth: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        when {
            !state.supported -> item {
                NoticeCard(
                    title = "No Bluetooth LE",
                    message = "This phone doesn't support Bluetooth Low Energy scanning.",
                )
            }
            !state.btEnabled -> item {
                NoticeCard(
                    title = "Bluetooth is off",
                    message = "Turn Bluetooth on to find devices around you.",
                    action = "Turn on",
                    onAction = onEnableBluetooth,
                )
            }
            state.error != null -> item {
                NoticeCard(title = "Scan problem", message = "${state.error}. Retrying automatically…")
            }
        }

        if (state.supported && state.btEnabled) {
            item {
                ClassicToggle(
                    enabled = classicEnabled,
                    searching = state.classicSearching,
                    onChange = onClassicChange,
                )
            }
        }

        if (state.devices.isEmpty()) {
            if (state.btEnabled && state.supported) item { EmptyHint("Looking for Bluetooth devices…") }
        } else {
            item {
                val named = state.devices.count { it.name != null }
                val classic = state.devices.count { it.classic }
                Text(
                    text = "${state.devices.size} devices · $named with a name · $classic classic. " +
                        "Phones hide their real MAC, so one phone can show up more than once.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }

        items(state.devices, key = { it.address }) { d ->
            val ageSec = ((now - d.seenAtMs) / 1000).coerceAtLeast(0)
            ScanRow(
                rssi = d.rssi,
                title = d.name ?: d.kind ?: "Unknown device",
                titleDim = d.name == null,
                subtitle = listOfNotNull(d.maker, d.address).joinToString(" · "),
                tags = listOfNotNull(
                    d.kind?.takeIf { d.name != null }?.let { TagSpec(it) },
                    if (d.classic) TagSpec("Classic") else null,
                    if (d.connectable && !d.classic) TagSpec("connectable") else null,
                ),
                distance = Signal.formatDistance(d.distanceM),
                age = Signal.formatAge(ageSec),
                // Classic devices are only heard once per search round (~30 s).
                faded = ageSec > (if (d.classic) 45 else 10),
                onClick = { onOpen(d.address) },
            )
        }
    }
}

@Composable
private fun ClassicToggle(enabled: Boolean, searching: Boolean, onChange: (Boolean) -> Unit) {
    Card(shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 10.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "Classic Bluetooth" + (if (enabled && searching) "  · searching…" else ""),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled && searching) Accent else MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "Also finds Android phones while their Bluetooth settings screen is open, and " +
                        "headphones, speakers or cars in pairing mode. Uses a bit more battery.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.width(10.dp))
            Switch(checked = enabled, onCheckedChange = onChange)
        }
    }
}
