@file:OptIn(ExperimentalMaterial3Api::class)

package com.xscanner.app.ui

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.xscanner.app.model.MAX_HISTORY
import com.xscanner.app.util.Signal
import kotlinx.coroutines.delay

/** A clock that ticks every second, for "seen 5s ago" labels. */
@Composable
fun rememberElapsedNow(): Long {
    val now by produceState(SystemClock.elapsedRealtime()) {
        while (true) {
            delay(1_000)
            value = SystemClock.elapsedRealtime()
        }
    }
    return now
}

@Composable
fun SignalBars(rssi: Int, modifier: Modifier = Modifier) {
    val level = Signal.bars(rssi)
    val on = signalColor(rssi)
    val off = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.15f)
    Canvas(modifier.size(22.dp, 18.dp)) {
        val gap = size.width * 0.1f
        val barW = (size.width - gap * 3) / 4
        for (i in 0 until 4) {
            val h = size.height * (i + 1) / 4f
            drawRoundRect(
                color = if (i < level) on else off,
                topLeft = Offset(i * (barW + gap), size.height - h),
                size = Size(barW, h),
                cornerRadius = CornerRadius(barW / 3),
            )
        }
    }
}

data class TagSpec(val text: String, val warn: Boolean = false)

@Composable
fun Tag(spec: TagSpec) {
    val color = if (spec.warn) Warn else MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        text = spec.text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .border(1.dp, color.copy(alpha = 0.5f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** One line in the WiFi or Bluetooth list. */
@Composable
fun ScanRow(
    rssi: Int,
    title: String,
    titleDim: Boolean,
    subtitle: String,
    tags: List<TagSpec>,
    distance: String,
    age: String,
    faded: Boolean,
    onClick: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (faded) 0.45f else 1f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SignalBars(rssi)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (titleDim) muted else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (tags.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        tags.forEach { Tag(it) }
                    }
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "$rssi dBm",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = signalColor(rssi),
                )
                Text(distance, style = MaterialTheme.typography.bodySmall, color = muted)
                Text(age, style = MaterialTheme.typography.labelSmall, color = muted)
            }
        }
    }
}

/** Yellow info box with an optional button. */
@Composable
fun NoticeCard(
    title: String,
    message: String,
    action: String? = null,
    onAction: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF2A2412)),
    ) {
        Column(Modifier.padding(start = 14.dp, end = 6.dp, top = 12.dp, bottom = 4.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold, color = Warn)
            Spacer(Modifier.height(4.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(end = 8.dp))
            if (action != null) {
                TextButton(onClick = onAction, modifier = Modifier.align(Alignment.End)) { Text(action) }
            } else {
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

/** Live line chart of signal strength: up = stronger. */
@Composable
fun RssiGraph(samples: List<Int>, color: Color, modifier: Modifier = Modifier) {
    val grid = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val labelStyle = MaterialTheme.typography.labelSmall
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    Row(modifier) {
        Column(
            modifier = Modifier.fillMaxHeight().padding(end = 6.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text("-30", style = labelStyle, color = labelColor)
            Text("-65", style = labelStyle, color = labelColor)
            Text("-100", style = labelStyle, color = labelColor)
        }
        Canvas(Modifier.weight(1f).fillMaxHeight()) {
            val top = -30f
            val bottom = -100f
            fun yOf(v: Int): Float = size.height * (top - v.coerceIn(-100, -30)) / (top - bottom)

            listOf(-30, -65, -100).forEach { g ->
                drawLine(grid, Offset(0f, yOf(g)), Offset(size.width, yOf(g)), strokeWidth = 1.dp.toPx())
            }
            if (samples.isEmpty()) return@Canvas

            val step = size.width / (MAX_HISTORY - 1)
            val startX = size.width - step * (samples.size - 1)
            val path = Path()
            samples.forEachIndexed { i, v ->
                val x = startX + step * i
                if (i == 0) path.moveTo(x, yOf(v)) else path.lineTo(x, yOf(v))
            }
            drawPath(
                path = path,
                color = color,
                style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
            drawCircle(color, radius = 4.dp.toPx(), center = Offset(size.width, yOf(samples.last())))
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(120.dp),
        )
        Text(text = value, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
    }
}

/** Bottom sheet with a live graph and every detail we know. */
@Composable
fun DetailSheet(
    title: String,
    rssi: Int,
    history: List<Int>,
    rows: List<Pair<String, String>>,
    onDismiss: () -> Unit,
    actionLabel: String? = null,
    onAction: () -> Unit = {},
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = sheetState) {
        Column(
            Modifier
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 32.dp),
        ) {
            Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SignalBars(rssi)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "$rssi dBm",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = signalColor(rssi),
                    modifier = Modifier.weight(1f),
                )
                if (actionLabel != null) {
                    Button(onClick = onAction) { Text(actionLabel) }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                text = "Signal over time",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            RssiGraph(history, signalColor(rssi), Modifier.fillMaxWidth().height(150.dp))
            Spacer(Modifier.height(16.dp))
            rows.forEach { (k, v) -> InfoRow(k, v) }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "Tip: walk around. The closer you get, the nearer the number gets to 0 " +
                    "(for example -40 is very close, -90 is far).",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
