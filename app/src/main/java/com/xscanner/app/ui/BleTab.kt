package com.xscanner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.xscanner.app.BleState
import com.xscanner.app.util.Signal

@Composable
fun BleTab(
    state: BleState,
    now: Long,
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

        if (state.devices.isEmpty()) {
            if (state.btEnabled && state.supported) item { EmptyHint("Looking for Bluetooth devices…") }
        } else {
            item {
                val named = state.devices.count { it.name != null }
                Text(
                    text = "${state.devices.size} devices  ·  $named with a name  ·  " +
                        "phones hide their real MAC, so one phone can show up more than once",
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
                    if (d.connectable) TagSpec("connectable") else null,
                ),
                distance = Signal.formatDistance(d.distanceM),
                age = Signal.formatAge(ageSec),
                faded = ageSec > 10,
                onClick = { onOpen(d.address) },
            )
        }
    }
}
