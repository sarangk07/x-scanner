package com.xscanner.app.ui

import android.content.Context
import android.graphics.Paint
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xscanner.app.BleState
import com.xscanner.app.WifiState
import com.xscanner.app.model.TYPE_WIFI
import com.xscanner.app.util.Signal
import kotlinx.coroutines.delay
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private const val SECTORS = 24 // 15° each

/** "Find it" mode: hot/cold beeper, live graph and a compass spin scan for one device. */
@Composable
fun HunterScreen(
    type: String,
    key: String,
    wifi: WifiState,
    ble: BleState,
    now: Long,
    onClose: () -> Unit,
) {
    BackHandler(onBack = onClose)

    val net = if (type == TYPE_WIFI) wifi.networks.firstOrNull { it.bssid == key } else null
    val dev = if (type != TYPE_WIFI) ble.devices.firstOrNull { it.address == key } else null
    val name = net?.ssid?.ifEmpty { "(hidden network)" }
        ?: dev?.let { it.name ?: it.kind ?: "Unknown device" }
        ?: "Signal lost"
    val seenAt = net?.seenAtMs ?: dev?.seenAtMs
    val staleAfter = when {
        type == TYPE_WIFI -> 60_000L
        dev?.classic == true -> 45_000L // classic devices answer only once per search round
        else -> 8_000L
    }
    val stale = seenAt == null || now - seenAt > staleAfter
    val rssi: Int? = if (stale) null else (net?.rssi ?: dev?.rssi)
    val history = net?.history ?: dev?.history ?: emptyList()
    val distance = net?.distanceM ?: dev?.distanceM

    var sound by rememberSaveable { mutableStateOf(true) }
    var vibrate by rememberSaveable { mutableStateOf(false) }
    GeigerEffect(sound, vibrate, rssi)

    val heading by rememberHeading()

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(name, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Text(
            text = "${if (type == TYPE_WIFI) "WiFi" else "Bluetooth"} · $key",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = rssi?.toString() ?: "--",
            fontSize = 88.sp,
            fontWeight = FontWeight.Black,
            color = rssi?.let { signalColor(it) } ?: MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text("dBm", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Text(trendText(history, stale), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(12.dp))
        ProximityBar(rssi)
        if (distance != null && !stale) {
            Text(
                text = "${Signal.formatDistance(distance)} (rough guess)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(16.dp))
        RssiGraph(history, rssi?.let { signalColor(it) } ?: Color.Gray, Modifier.fillMaxWidth().height(120.dp))
        Spacer(Modifier.height(12.dp))

        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Beep (faster = closer)", Modifier.weight(1f))
            Switch(checked = sound, onCheckedChange = { sound = it })
        }
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text("Vibrate", Modifier.weight(1f))
            Switch(checked = vibrate, onCheckedChange = { vibrate = it })
        }
        if (dev?.classic == true && dev?.kind == "Phone") {
            Text(
                text = "Classic Bluetooth updates about every 12 seconds, so walk slowly. Keep the other " +
                    "phone's Bluetooth settings screen open, or it stops answering.",
                style = MaterialTheme.typography.bodySmall,
                color = Warn,
                modifier = Modifier.padding(top = 8.dp),
            )
        } else if (dev?.classic == true) {
            Text(
                text = "Classic Bluetooth updates about every 12 seconds, so walk slowly.",
                style = MaterialTheme.typography.bodySmall,
                color = Warn,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        if (type == TYPE_WIFI) {
            Text(
                text = "WiFi updates are slow because Android limits scans. For a smooth hunt turn off " +
                    "\"Wi-Fi scan throttling\" in Developer options.",
                style = MaterialTheme.typography.bodySmall,
                color = Warn,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
        Spacer(Modifier.height(16.dp))
        SpinScanCard(rssi, heading)
        Spacer(Modifier.height(24.dp))
    }
}

private fun trendText(history: List<Int>, stale: Boolean): String {
    if (stale) return "Out of range… walk around"
    if (history.size < 6) return "Listening…"
    val recent = history.takeLast(3).average()
    val before = history.dropLast(3).takeLast(6).average()
    return when {
        recent - before > 3 -> "🔥 Getting warmer"
        before - recent > 3 -> "🧊 Getting colder"
        else -> "↔ About the same"
    }
}

@Composable
private fun ProximityBar(rssi: Int?) {
    val frac = rssi?.let { ((it + 100) / 70f).coerceIn(0f, 1f) } ?: 0f
    val color = rssi?.let { signalColor(it) } ?: Color.Gray
    val track = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f)
    Canvas(
        Modifier
            .fillMaxWidth()
            .height(14.dp),
    ) {
        val radius = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(track, cornerRadius = radius)
        drawRoundRect(color, size = Size(size.width * frac, size.height), cornerRadius = radius)
    }
    Row(Modifier.fillMaxWidth()) {
        Text("far", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        Text("close", style = MaterialTheme.typography.labelSmall)
    }
}

/** Geiger-counter style beeps: the stronger the signal, the faster. */
@Composable
private fun GeigerEffect(sound: Boolean, vibrate: Boolean, rssi: Int?) {
    val context = LocalContext.current
    val latest by rememberUpdatedState(rssi)
    val tone = remember {
        try {
            ToneGenerator(AudioManager.STREAM_MUSIC, 70)
        } catch (e: Exception) {
            null
        }
    }
    DisposableEffect(Unit) { onDispose { tone?.release() } }
    val vibrator = remember { context.getSystemService(Vibrator::class.java) }

    LaunchedEffect(sound, vibrate) {
        if (!sound && !vibrate) return@LaunchedEffect
        while (true) {
            val r = latest
            if (r == null) {
                delay(500)
                continue
            }
            val strength = ((r + 100) / 70f).coerceIn(0f, 1f)
            if (sound) tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 40)
            if (vibrate) {
                try {
                    vibrator?.vibrate(VibrationEffect.createOneShot(25, VibrationEffect.DEFAULT_AMPLITUDE))
                } catch (e: Exception) {
                    // no vibrator
                }
            }
            delay((1400 - 1250 * strength).toLong())
        }
    }
}

/** Compass heading in degrees (0 = north), or null if the phone has no compass. */
@Composable
private fun rememberHeading(): State<Float?> {
    val context = LocalContext.current
    val heading = remember { mutableStateOf<Float?>(null) }
    DisposableEffect(Unit) {
        val sm = context.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val sensor = sm?.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        val listener = object : SensorEventListener {
            val rot = FloatArray(9)
            val orientation = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                SensorManager.getRotationMatrixFromVector(rot, event.values)
                SensorManager.getOrientation(rot, orientation)
                val deg = Math.toDegrees(orientation[0].toDouble()).toFloat()
                heading.value = (deg + 360f) % 360f
            }

            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sm != null && sensor != null) {
            sm.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        }
        onDispose { sm?.unregisterListener(listener) }
    }
    return heading
}

private fun compassName(deg: Float): String {
    val names = listOf("N", "NE", "E", "SE", "S", "SW", "W", "NW")
    return names[(((deg + 22.5f) % 360f) / 45f).toInt().coerceIn(0, 7)]
}

/**
 * Spin scan: hold the phone against your chest and turn around slowly.
 * Your body blocks the signal behind you, so the strongest direction points at the device.
 */
@Composable
private fun SpinScanCard(rssi: Int?, heading: Float?) {
    var running by remember { mutableStateOf(false) }
    var sectors by remember { mutableStateOf(List<Int?>(SECTORS) { null }) }
    val latestRssi by rememberUpdatedState(rssi)
    val latestHeading by rememberUpdatedState(heading)
    val step = 360f / SECTORS

    LaunchedEffect(running) {
        if (!running) return@LaunchedEffect
        sectors = List(SECTORS) { null }
        while (true) {
            delay(200)
            val h = latestHeading ?: continue
            val r = latestRssi ?: continue
            val i = (h / step).toInt().coerceIn(0, SECTORS - 1)
            val old = sectors[i]
            if (old == null || r > old) sectors = sectors.toMutableList().also { it[i] = r }
            if (sectors.all { it != null }) {
                running = false
                break
            }
        }
    }

    val best = sectors.withIndex().filter { it.value != null }.maxByOrNull { it.value ?: -200 }
    val bestDeg = best?.let { it.index * step + step / 2 }
    val covered = sectors.count { it != null }
    val ring = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
        }
    }

    Card(shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("Spin scan (direction finder)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Hold the phone flat against your chest and turn around slowly (about 30 seconds " +
                    "for a full circle). Your body blocks signals coming from behind you, so the strongest " +
                    "direction points toward the device. Works best with Bluetooth.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            if (heading == null) {
                Text("This phone has no compass, so spin scan can't work.", color = Warn)
                return@Column
            }
            Canvas(
                Modifier
                    .fillMaxWidth(0.8f)
                    .aspectRatio(1f),
            ) {
                val c = center
                val r = size.minDimension / 2f * 0.85f
                labelPaint.textSize = 12.sp.toPx()
                drawCircle(ring, radius = r, center = c, style = Stroke(1.dp.toPx()))
                drawCircle(ring, radius = r * 0.5f, center = c, style = Stroke(1.dp.toPx()))
                sectors.forEachIndexed { i, v ->
                    if (v == null) return@forEachIndexed
                    val f = ((v + 100) / 70f).coerceIn(0.08f, 1f)
                    val color = if (i == best?.index) Accent else signalColor(v).copy(alpha = 0.55f)
                    drawArc(
                        color = color,
                        startAngle = i * step - 90f, // compass 0° (north) is up
                        sweepAngle = step - 1.5f,
                        useCenter = true,
                        topLeft = Offset(c.x - r * f, c.y - r * f),
                        size = Size(2 * r * f, 2 * r * f),
                    )
                }
                drawContext.canvas.nativeCanvas.drawText("N", c.x, c.y - r - 4.dp.toPx(), labelPaint)
                // where the phone points now
                val a = Math.toRadians((heading - 90f).toDouble())
                drawLine(
                    Color.White,
                    c,
                    Offset(c.x + (cos(a) * r).toFloat(), c.y + (sin(a) * r).toFloat()),
                    strokeWidth = 2.dp.toPx(),
                )
                drawCircle(Color.White, radius = 3.dp.toPx(), center = c)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                text = when {
                    running -> "Turn slowly… $covered / $SECTORS directions done"
                    bestDeg != null -> "Strongest toward ${compassName(bestDeg)} (${bestDeg.roundToInt()}°)"
                    else -> "Press Start, then turn around once."
                },
                style = MaterialTheme.typography.bodyMedium,
            )
            if (bestDeg != null && !running) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    DirectionArrow(relativeDeg = bestDeg - heading)
                    Spacer(Modifier.width(10.dp))
                    Text("Walk this way", style = MaterialTheme.typography.titleMedium, color = Accent)
                }
            }
            Spacer(Modifier.height(10.dp))
            if (running) {
                OutlinedButton(onClick = { running = false }) { Text("Stop") }
            } else {
                Button(onClick = { running = true }) { Text(if (covered > 0) "Spin again" else "Start spin scan") }
            }
        }
    }
}

/** Arrow that points [relativeDeg] degrees clockwise from the top of the phone. */
@Composable
private fun DirectionArrow(relativeDeg: Float) {
    Canvas(Modifier.size(44.dp)) {
        rotate(relativeDeg) {
            val w = size.width
            val h = size.height
            val arrow = Path().apply {
                moveTo(w / 2, 0f)
                lineTo(w, h * 0.55f)
                lineTo(w * 0.62f, h * 0.55f)
                lineTo(w * 0.62f, h)
                lineTo(w * 0.38f, h)
                lineTo(w * 0.38f, h * 0.55f)
                lineTo(0f, h * 0.55f)
                close()
            }
            drawPath(arrow, Accent)
        }
    }
}
