package com.xscanner.app.ui

import android.graphics.Paint
import android.graphics.Point
import android.view.MotionEvent
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.xscanner.app.BleState
import com.xscanner.app.ScanViewModel
import com.xscanner.app.WifiState
import com.xscanner.app.model.LatLon
import com.xscanner.app.model.MODE_GPS
import com.xscanner.app.model.MODE_ROOM
import com.xscanner.app.model.ROOM_BLE_FRESH_MS
import com.xscanner.app.model.ROOM_WIFI_FRESH_MS
import com.xscanner.app.model.Sample
import com.xscanner.app.model.SessionInfo
import com.xscanner.app.model.ShownSession
import com.xscanner.app.model.TYPE_WIFI
import com.xscanner.app.survey.DeviceSummary
import com.xscanner.app.survey.Estimator
import com.xscanner.app.survey.SurveyState
import com.xscanner.app.util.TimeText
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Overlay
import org.osmdroid.views.overlay.TilesOverlay
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.roundToInt

private const val GRID = 24

@Composable
fun MapScreen(
    vm: ScanViewModel,
    survey: SurveyState,
    wifi: WifiState,
    ble: BleState,
    now: Long,
    indoor: Boolean,
    onIndoorChange: (Boolean) -> Unit,
) {
    LaunchedEffect(Unit) { vm.refreshLastKnownLocation() }
    var selectedKey by rememberSaveable { mutableStateOf<String?>(null) }
    val shown = if (indoor) survey.room else survey.gps
    val summaries = remember(shown?.samples) { Estimator.summarize(shown?.samples.orEmpty()) }

    Column(Modifier.fillMaxSize()) {
        TabRow(selectedTabIndex = if (indoor) 1 else 0) {
            Tab(selected = !indoor, onClick = { onIndoorChange(false) }, text = { Text("Outdoor walk") })
            Tab(selected = indoor, onClick = { onIndoorChange(true) }, text = { Text("Indoor room") })
        }
        if (shown != null && summaries.isNotEmpty()) {
            DevicePicker(
                summaries = summaries,
                selectedKey = selectedKey,
                onSelect = { selectedKey = it },
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            )
        }
        if (indoor) {
            RoomPanel(vm, survey, shown, summaries, selectedKey, wifi, ble, now)
        } else {
            WalkPanel(vm, survey, shown, summaries, selectedKey, onSelect = { selectedKey = it })
        }
    }
}

private fun deviceLabel(s: DeviceSummary) = s.name.ifBlank { s.key }

@Composable
private fun DevicePicker(
    summaries: List<DeviceSummary>,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    var open by remember { mutableStateOf(false) }
    val selected = summaries.firstOrNull { it.key == selectedKey }
    Box(modifier.fillMaxWidth()) {
        OutlinedButton(onClick = { open = true }, modifier = Modifier.fillMaxWidth()) {
            Text(
                text = if (selected == null) {
                    "Showing: all ${summaries.size} devices  ▾"
                } else {
                    "Showing: ${deviceLabel(selected)}  ▾"
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text("All devices") }, onClick = {
                onSelect(null)
                open = false
            })
            summaries.take(100).forEach { s ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text = "${if (s.type == TYPE_WIFI) "📶" else "🔵"} ${deviceLabel(s)} · " +
                                "${s.samples} readings · best ${s.bestRssi} dBm",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    onClick = {
                        onSelect(s.key)
                        open = false
                    },
                )
            }
        }
    }
}

@Composable
private fun PastSessionsButton(sessions: List<SessionInfo>, label: String, onOpen: (Long) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick = { open = true }, enabled = sessions.isNotEmpty()) {
            Text("$label (${sessions.size})")
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            sessions.forEach { s ->
                DropdownMenuItem(
                    text = { Text("${TimeText.dateTime(s.startedAt)} · ${s.samples} readings") },
                    onClick = {
                        onOpen(s.id)
                        open = false
                    },
                )
            }
        }
    }
}

// ============================== Outdoor ==============================

@Composable
private fun WalkPanel(
    vm: ScanViewModel,
    survey: SurveyState,
    shown: ShownSession?,
    summaries: List<DeviceSummary>,
    selectedKey: String?,
    onSelect: (String?) -> Unit,
) {
    val samples = shown?.samples.orEmpty()
    var centerRequest by remember { mutableIntStateOf(0) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            OsmMap(
                sessionId = shown?.id,
                samples = samples,
                summaries = summaries,
                selectedKey = selectedKey,
                me = survey.location,
                accuracyM = survey.accuracyM,
                centerRequest = centerRequest,
                onSelect = onSelect,
                modifier = Modifier.fillMaxSize(),
            )
            SmallFloatingActionButton(
                onClick = { centerRequest++ },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(12.dp),
            ) {
                Icon(Icons.Default.LocationOn, contentDescription = "Center on me")
            }
            Text(
                text = "© OpenStreetMap contributors",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(6.dp)
                    .background(Color(0x99000000))
                    .padding(horizontal = 4.dp, vertical = 1.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            if (survey.recording) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("● REC", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "${samples.size} readings · ${summaries.size} devices" +
                            (survey.accuracyM?.let { " · GPS ±${it.roundToInt()} m" } ?: ""),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f),
                    )
                    Button(onClick = { vm.stopWalk() }) { Text("Stop") }
                }
                Text(
                    text = if (survey.waitingForGps) {
                        "Waiting for a good GPS fix… go outside or stand near a window."
                    } else {
                        "Walk around with the app open. The screen stays on while recording."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (survey.waitingForGps) Warn else muted,
                )
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = { vm.startWalk() }) { Text("Start walk") }
                    Spacer(Modifier.width(8.dp))
                    PastSessionsButton(
                        sessions = survey.sessions.filter { it.mode == MODE_GPS },
                        label = "Past walks",
                        onOpen = { vm.openSession(it) },
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (samples.isEmpty()) {
                        "Tap Start walk and walk around your street or building. The app saves every " +
                            "signal together with your GPS position."
                    } else {
                        "Big dots are where each device probably is (where its signal was strongest). " +
                            "Pick one device above to see its signal along your path."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = muted,
                )
            }
        }
    }
}

@Composable
private fun OsmMap(
    sessionId: Long?,
    samples: List<Sample>,
    summaries: List<DeviceSummary>,
    selectedKey: String?,
    me: LatLon?,
    accuracyM: Float?,
    centerRequest: Int,
    onSelect: (String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val overlay = remember { SurveyOverlay(density) }
    val mapView = remember {
        Configuration.getInstance().apply {
            setUserAgentValue(context.packageName)
            setOsmdroidBasePath(File(context.cacheDir, "osmdroid"))
            setOsmdroidTileCache(File(context.cacheDir, "osmdroid/tiles"))
        }
        MapView(context).apply {
            setTileSource(TileSourceFactory.MAPNIK)
            setMultiTouchControls(true)
            setTilesScaledToDpi(true)
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            overlayManager.tilesOverlay.setColorFilter(TilesOverlay.INVERT_COLORS) // dark map
            controller.setZoom(17.0)
            overlays.add(overlay)
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            mapView.onDetach()
        }
    }

    val latestOnSelect by rememberUpdatedState(onSelect)
    overlay.onTap = { key -> latestOnSelect(key) }

    // Center once on the session (or on me) when it opens.
    var centeredFor by remember { mutableStateOf<Long?>(-1L) }
    LaunchedEffect(sessionId, me != null, summaries.isNotEmpty()) {
        if (centeredFor == sessionId) return@LaunchedEffect
        val target = summaries.firstNotNullOfOrNull { it.estimate } ?: me
        if (target != null) {
            mapView.controller.setCenter(GeoPoint(target.lat, target.lon))
            centeredFor = sessionId
        }
    }
    LaunchedEffect(centerRequest) {
        if (centerRequest > 0) me?.let { mapView.controller.animateTo(GeoPoint(it.lat, it.lon)) }
    }
    LaunchedEffect(selectedKey) {
        summaries.firstOrNull { it.key == selectedKey }?.estimate?.let {
            mapView.controller.animateTo(GeoPoint(it.lat, it.lon))
        }
    }

    AndroidView(
        factory = { mapView },
        modifier = modifier,
        update = { map ->
            overlay.setData(samples, summaries, selectedKey, me, accuracyM)
            map.invalidate()
        },
    )
}

/** Draws the walked path, signal dots, device pins and "you are here" on the map. */
private class SurveyOverlay(private val density: Float) : Overlay() {
    var onTap: (String?) -> Unit = {}

    private class Pin(val key: String, val geo: GeoPoint, val label: String, val color: Int, val big: Boolean)
    private class Drawn(val key: String, val x: Float, val y: Float)

    private var path: List<GeoPoint> = emptyList()
    private var heat: List<Pair<GeoPoint, Int>> = emptyList()
    private var pins: List<Pin> = emptyList()
    private var me: GeoPoint? = null
    private var meAccuracy: Float? = null
    private val drawn = ArrayList<Drawn>()

    private val pathPaint = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 4f * density
        color = 0xCCFFFFFF.toInt()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.FILL
    }
    private val ring = Paint().apply {
        isAntiAlias = true
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
        color = android.graphics.Color.WHITE
    }
    private val text = Paint().apply {
        isAntiAlias = true
        color = android.graphics.Color.WHITE
        textSize = 12f * density
        setShadowLayer(3f * density, 0f, 0f, android.graphics.Color.BLACK)
    }
    private val pt = Point()
    private val edge = Point()

    fun setData(
        samples: List<Sample>,
        summaries: List<DeviceSummary>,
        selectedKey: String?,
        me: LatLon?,
        accuracy: Float?,
    ) {
        path = Estimator.path(samples).map { GeoPoint(it.lat, it.lon) }
        if (selectedKey == null) {
            heat = emptyList()
            val withSpot = summaries.filter { it.estimate != null }.take(200)
            val labelled = withSpot.sortedByDescending { it.bestRssi }.take(12).map { it.key }.toSet()
            pins = withSpot.mapNotNull { s ->
                val spot = s.estimate ?: return@mapNotNull null
                Pin(
                    key = s.key,
                    geo = GeoPoint(spot.lat, spot.lon),
                    label = if (s.key in labelled) deviceLabel(s) else "",
                    color = (if (s.type == TYPE_WIFI) Accent else Color(0xFF4FC3F7)).toArgb(),
                    big = false,
                )
            }
        } else {
            heat = samples.mapNotNull { s ->
                val lat = s.lat
                val lon = s.lon
                if (s.key != selectedKey || lat == null || lon == null) {
                    null
                } else {
                    GeoPoint(lat, lon) to signalColor(s.rssi).copy(alpha = 0.8f).toArgb()
                }
            }
            pins = summaries.filter { it.key == selectedKey }.mapNotNull { s ->
                val spot = s.estimate ?: return@mapNotNull null
                Pin(s.key, GeoPoint(spot.lat, spot.lon), "${deviceLabel(s)} (probably here)", Accent.toArgb(), true)
            }
        }
        this.me = me?.let { GeoPoint(it.lat, it.lon) }
        meAccuracy = accuracy
    }

    override fun draw(canvas: android.graphics.Canvas, mapView: MapView, shadow: Boolean) {
        if (shadow) return
        val proj = mapView.projection

        if (path.size >= 2) {
            val p = android.graphics.Path()
            path.forEachIndexed { i, g ->
                proj.toPixels(g, pt)
                if (i == 0) p.moveTo(pt.x.toFloat(), pt.y.toFloat()) else p.lineTo(pt.x.toFloat(), pt.y.toFloat())
            }
            canvas.drawPath(p, pathPaint)
        }

        for ((g, color) in heat) {
            proj.toPixels(g, pt)
            fill.color = color
            canvas.drawCircle(pt.x.toFloat(), pt.y.toFloat(), 7f * density, fill)
        }

        drawn.clear()
        for (m in pins) {
            proj.toPixels(m.geo, pt)
            val x = pt.x.toFloat()
            val y = pt.y.toFloat()
            drawn.add(Drawn(m.key, x, y))
            val r = (if (m.big) 11f else 6f) * density
            fill.color = m.color
            canvas.drawCircle(x, y, r, fill)
            canvas.drawCircle(x, y, r, ring)
            if (m.label.isNotEmpty()) canvas.drawText(m.label, x + r + 4f * density, y - r, text)
        }

        me?.let { g ->
            proj.toPixels(g, pt)
            val x = pt.x.toFloat()
            val y = pt.y.toFloat()
            meAccuracy?.let { acc ->
                proj.toPixels(GeoPoint(g.latitude + acc / 111_320.0, g.longitude), edge)
                fill.color = 0x334FC3F7
                canvas.drawCircle(x, y, abs(edge.y - pt.y).toFloat(), fill)
            }
            fill.color = 0xFF4FC3F7.toInt()
            canvas.drawCircle(x, y, 7f * density, fill)
            canvas.drawCircle(x, y, 7f * density, ring)
        }
    }

    override fun onSingleTapConfirmed(e: MotionEvent, mapView: MapView): Boolean {
        val hit = drawn.minByOrNull { hypot(it.x - e.x, it.y - e.y) } ?: return false
        if (hypot(hit.x - e.x, hit.y - e.y) > 28f * density) return false
        onTap(hit.key)
        return true
    }
}

// ============================== Indoor ==============================

@Composable
private fun RoomPanel(
    vm: ScanViewModel,
    survey: SurveyState,
    shown: ShownSession?,
    summaries: List<DeviceSummary>,
    selectedKey: String?,
    wifi: WifiState,
    ble: BleState,
    now: Long,
) {
    val context = LocalContext.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val rooms = survey.sessions.filter { it.mode == MODE_ROOM }

    if (shown == null) {
        Column(
            Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("🏠", fontSize = 48.sp)
            Spacer(Modifier.height(10.dp))
            Text("Map the signal inside your home", style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
            Spacer(Modifier.height(10.dp))
            Text(
                text = "GPS doesn't work well indoors, so here you tell the app where you are:\n\n" +
                    "1. Picture your room or floor as the grid.\n" +
                    "2. Stand somewhere, wait a few seconds, then tap that spot on the grid.\n" +
                    "3. Move and repeat in 6–10 places.\n" +
                    "4. Pick a network to see where it is strong, and where the router probably is.",
                style = MaterialTheme.typography.bodyMedium,
                color = muted,
            )
            Spacer(Modifier.height(20.dp))
            Button(onClick = { vm.newRoom() }) { Text("Start a room map") }
            Spacer(Modifier.height(8.dp))
            PastSessionsButton(rooms, "Past rooms") { vm.openSession(it) }
        }
        return
    }

    val samples = shown.samples
    val spots = remember(samples) {
        samples.filter { it.x != null && it.y != null }.groupBy { Pair(it.x ?: 0f, it.y ?: 0f) }
    }
    val heat = remember(samples, selectedKey) {
        if (selectedKey == null) null else Estimator.idwGrid(samples.filter { it.key == selectedKey }, GRID, GRID)
    }
    val selected = summaries.firstOrNull { it.key == selectedKey }
    val wifiFresh = wifi.networks.count { now - it.seenAtMs < ROOM_WIFI_FRESH_MS }
    val bleFresh = ble.devices.count { now - it.seenAtMs < ROOM_BLE_FRESH_MS }
    val gridColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)
    val labelPaint = remember {
        Paint().apply {
            isAntiAlias = true
            color = android.graphics.Color.WHITE
            textAlign = Paint.Align.CENTER
        }
    }

    Column(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Canvas(
                Modifier
                    .fillMaxSize()
                    .pointerInput(shown.id) {
                        detectTapGestures { o ->
                            val n = vm.recordRoomPoint(o.x / size.width, o.y / size.height)
                            val msg = if (n == 0) {
                                "No fresh signals yet. Wait a few seconds and tap again."
                            } else {
                                "Saved $n signals at this spot"
                            }
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                        }
                    },
            ) {
                labelPaint.textSize = 10.sp.toPx()
                drawRect(Color(0xFF111A2E))

                heat?.let { h ->
                    val cw = size.width / GRID
                    val ch = size.height / GRID
                    for (j in 0 until GRID) {
                        for (i in 0 until GRID) {
                            val v = h[j * GRID + i]
                            if (!v.isNaN()) {
                                drawRect(
                                    color = signalColor(v.roundToInt()).copy(alpha = 0.45f),
                                    topLeft = Offset(i * cw, j * ch),
                                    size = Size(cw + 1f, ch + 1f),
                                )
                            }
                        }
                    }
                }

                for (k in 0..10) {
                    val x = size.width * k / 10f
                    val y = size.height * k / 10f
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), 1f)
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), 1f)
                }

                spots.forEach { (xy, list) ->
                    val p = Offset(xy.first * size.width, xy.second * size.height)
                    if (selectedKey == null) {
                        drawCircle(Color.White.copy(alpha = 0.85f), radius = 6.dp.toPx(), center = p)
                        drawContext.canvas.nativeCanvas.drawText("${list.size}", p.x, p.y - 9.dp.toPx(), labelPaint)
                    } else {
                        val reading = list.firstOrNull { it.key == selectedKey }
                        if (reading != null) {
                            drawCircle(signalColor(reading.rssi), radius = 9.dp.toPx(), center = p)
                            drawContext.canvas.nativeCanvas.drawText("${reading.rssi}", p.x, p.y - 12.dp.toPx(), labelPaint)
                        } else {
                            drawCircle(Color.Gray, radius = 4.dp.toPx(), center = p) // not heard here
                        }
                    }
                }

                val ex = selected?.estimateX
                val ey = selected?.estimateY
                if (ex != null && ey != null) {
                    val p = Offset(ex * size.width, ey * size.height)
                    drawCircle(Accent, radius = 16.dp.toPx(), center = p, style = Stroke(3.dp.toPx()))
                    drawCircle(Accent, radius = 4.dp.toPx(), center = p)
                }
            }
        }
        Column(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            Text(
                text = "Fresh signals right now: WiFi $wifiFresh · Bluetooth $bleFresh   " +
                    "(${spots.size} spots saved)",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                text = if (selected != null) {
                    "Ring = where ${deviceLabel(selected)} probably is. Gray dots = not heard there."
                } else {
                    "Tap where you're standing to save the signals there. White number = signals saved."
                },
                style = MaterialTheme.typography.bodySmall,
                color = muted,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { vm.undoRoomPoint() }, enabled = spots.isNotEmpty()) { Text("Undo spot") }
                TextButton(onClick = { vm.newRoom() }) { Text("New room") }
                PastSessionsButton(rooms, "Past") { vm.openSession(it) }
            }
        }
    }
}
