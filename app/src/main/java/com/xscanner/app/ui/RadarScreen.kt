@file:OptIn(ExperimentalMaterial3Api::class)

package com.xscanner.app.ui

import android.graphics.Paint
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xscanner.app.BleState
import com.xscanner.app.WifiState
import com.xscanner.app.model.TYPE_BLE
import com.xscanner.app.model.TYPE_WIFI
import com.xscanner.app.util.Signal
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.min
import kotlin.math.sin

private const val MIN_D = 0.5
private const val MAX_D = 100.0

/** Where on the radar (0 = centre, 1 = edge) a distance goes. Log scale so close things spread out. */
private fun radarFraction(d: Double): Float =
    (ln(d.coerceIn(MIN_D, MAX_D) / MIN_D) / ln(MAX_D / MIN_D)).toFloat().coerceIn(0.04f, 1f)

private class RadarDot(
    val type: String,
    val key: String,
    val label: String,
    val rssi: Int,
    distanceM: Double,
) {
    /** Made-up but stable angle: Android cannot tell the real direction. */
    val angleDeg: Float = ((key.hashCode().toLong() and 0xffffffffL) % 360L).toFloat()
    private val frac = radarFraction(distanceM)

    fun position(center: Offset, radius: Float): Offset {
        val a = angleDeg * PI / 180.0
        return Offset(
            center.x + (cos(a) * frac * radius).toFloat(),
            center.y + (sin(a) * frac * radius).toFloat(),
        )
    }
}

@Composable
fun RadarScreen(
    wifi: WifiState,
    ble: BleState,
    onOpenWifi: (String) -> Unit,
    onOpenBle: (String) -> Unit,
) {
    var showWifi by rememberSaveable { mutableStateOf(true) }
    var showBle by rememberSaveable { mutableStateOf(true) }

    val dots = remember(wifi.networks, ble.devices, showWifi, showBle) {
        buildList {
            if (showWifi) {
                wifi.networks.forEach {
                    add(RadarDot(TYPE_WIFI, it.bssid, it.ssid.ifEmpty { "(hidden)" }, it.rssi, it.distanceM))
                }
            }
            if (showBle) {
                ble.devices.forEach {
                    add(RadarDot(TYPE_BLE, it.address, it.name ?: it.kind.orEmpty(), it.rssi, it.distanceM))
                }
            }
        }
    }
    val latestDots by rememberUpdatedState(dots)
    val openWifi by rememberUpdatedState(onOpenWifi)
    val openBle by rememberUpdatedState(onOpenBle)

    val sweep = rememberInfiniteTransition(label = "radar").animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(durationMillis = 4000, easing = LinearEasing)),
        label = "sweep",
    )
    val ringColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
    val textPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
        }
    }
    val ringPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.argb(140, 154, 166, 191)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = showWifi,
                onClick = { showWifi = !showWifi },
                label = { Text("● WiFi (${wifi.networks.size})") },
            )
            FilterChip(
                selected = showBle,
                onClick = { showBle = !showBle },
                label = { Text("◆ Bluetooth (${ble.devices.size})") },
            )
        }
        Spacer(Modifier.height(12.dp))

        Canvas(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .pointerInput(Unit) {
                    detectTapGestures { tap ->
                        val c = Offset(size.width / 2f, size.height / 2f)
                        val r = min(size.width, size.height) / 2f * 0.95f
                        val hit = latestDots.minByOrNull { (it.position(c, r) - tap).getDistance() }
                        if (hit != null && (hit.position(c, r) - tap).getDistance() < 28.dp.toPx()) {
                            if (hit.type == TYPE_WIFI) openWifi(hit.key) else openBle(hit.key)
                        }
                    }
                },
        ) {
            val c = center
            val r = size.minDimension / 2f * 0.95f
            textPaint.textSize = 11.sp.toPx()
            ringPaint.textSize = 10.sp.toPx()

            drawCircle(Color(0xFF0E1A2E), radius = r, center = c)
            listOf(1.0, 5.0, 20.0, 100.0).forEach { d ->
                val rr = radarFraction(d) * r
                drawCircle(ringColor, radius = rr, center = c, style = Stroke(1.dp.toPx()))
                drawContext.canvas.nativeCanvas.drawText(
                    "${d.toInt()} m", c.x + 4.dp.toPx(), c.y - rr + 12.dp.toPx(), ringPaint,
                )
            }
            drawLine(ringColor, Offset(c.x - r, c.y), Offset(c.x + r, c.y), 1.dp.toPx())
            drawLine(ringColor, Offset(c.x, c.y - r), Offset(c.x, c.y + r), 1.dp.toPx())

            // rotating sweep with a fading tail
            val a = sweep.value
            rotate(degrees = a, pivot = c) {
                drawCircle(
                    brush = Brush.sweepGradient(
                        0f to Color.Transparent,
                        0.80f to Color.Transparent,
                        1f to Accent.copy(alpha = 0.35f),
                        center = c,
                    ),
                    radius = r,
                    center = c,
                )
                drawLine(Accent.copy(alpha = 0.8f), c, Offset(c.x + r, c.y), 2.dp.toPx())
            }

            dots.forEach { d ->
                val p = d.position(c, r)
                val since = ((a - d.angleDeg) % 360f + 360f) % 360f // degrees since the sweep passed
                val glow = (1f - since / 90f).coerceIn(0f, 1f)
                val col = signalColor(d.rssi)
                if (glow > 0f) {
                    drawCircle(col.copy(alpha = 0.35f * glow), radius = (6f + 10f * glow).dp.toPx(), center = p)
                }
                if (d.type == TYPE_WIFI) {
                    drawCircle(col, radius = 5.dp.toPx(), center = p)
                } else {
                    val s = 5.5.dp.toPx()
                    val diamond = Path().apply {
                        moveTo(p.x, p.y - s)
                        lineTo(p.x + s, p.y)
                        lineTo(p.x, p.y + s)
                        lineTo(p.x - s, p.y)
                        close()
                    }
                    drawPath(diamond, col)
                }
            }

            // labels for the strongest few
            dots.sortedByDescending { it.rssi }.take(6).forEach { d ->
                if (d.label.isNotBlank()) {
                    val p = d.position(c, r)
                    drawContext.canvas.nativeCanvas.drawText(
                        d.label.take(18), p.x + 8.dp.toPx(), p.y - 6.dp.toPx(), textPaint,
                    )
                }
            }
            drawCircle(Color.White, radius = 4.dp.toPx(), center = c)
        }

        Spacer(Modifier.height(10.dp))
        Text(
            text = "You are in the middle. Rings show 1, 5, 20 and 100 m. Distance comes from signal " +
                "strength, so it's a rough guess. The direction of each dot is made up, because a phone " +
                "can't tell which way a signal comes from. For a real direction hint, open a device and use " +
                "Find it → Spin scan. Tap a dot for details.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(12.dp))
        Text("Closest right now", style = MaterialTheme.typography.titleSmall)
        Spacer(Modifier.height(6.dp))
        dots.sortedByDescending { it.rssi }.take(5).forEach { d ->
            Text(
                text = "${if (d.type == TYPE_WIFI) "●" else "◆"}  ${d.label.ifBlank { d.key }}   " +
                    "${d.rssi} dBm   ${Signal.formatDistance(distanceFor(d, wifi, ble))}",
                style = MaterialTheme.typography.bodyMedium,
                color = signalColor(d.rssi),
                modifier = Modifier.padding(vertical = 3.dp),
            )
        }
    }
}

private fun distanceFor(d: RadarDot, wifi: WifiState, ble: BleState): Double =
    if (d.type == TYPE_WIFI) {
        wifi.networks.firstOrNull { it.bssid == d.key }?.distanceM ?: 0.0
    } else {
        ble.devices.firstOrNull { it.address == d.key }?.distanceM ?: 0.0
    }
