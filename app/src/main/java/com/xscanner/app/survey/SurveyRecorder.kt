package com.xscanner.app.survey

import android.location.Location
import android.os.SystemClock
import com.xscanner.app.data.SurveyDb
import com.xscanner.app.location.LocationTracker
import com.xscanner.app.model.BleDevice
import com.xscanner.app.model.LatLon
import com.xscanner.app.model.MODE_GPS
import com.xscanner.app.model.MODE_ROOM
import com.xscanner.app.model.ROOM_BLE_FRESH_MS
import com.xscanner.app.model.ROOM_WIFI_FRESH_MS
import com.xscanner.app.model.Sample
import com.xscanner.app.model.SessionInfo
import com.xscanner.app.model.ShownSession
import com.xscanner.app.model.TYPE_BLE
import com.xscanner.app.model.TYPE_WIFI
import com.xscanner.app.model.WifiNetwork
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class SurveyState(
    val recording: Boolean = false,
    val waitingForGps: Boolean = false,
    val location: LatLon? = null,
    val accuracyM: Float? = null,
    val gps: ShownSession? = null,   // walk shown on the outdoor map
    val room: ShownSession? = null,  // room shown on the indoor grid
    val sessions: List<SessionInfo> = emptyList(),
)

/**
 * Records walks (signal + GPS position) and room maps (signal + a spot you tap).
 * All methods must be called on the main thread.
 */
class SurveyRecorder(
    private val db: SurveyDb,
    private val tracker: LocationTracker,
    private val scope: CoroutineScope,
) {
    private val _state = MutableStateFlow(SurveyState())
    val state: StateFlow<SurveyState> = _state.asStateFlow()

    private var recordingId: Long? = null
    private var starting = false
    private var creatingRoom = false
    private var foreground = false
    private var locationJob: Job? = null
    private var lastFix: Location? = null
    private var lastFixAt = 0L
    private val buffer = ArrayList<Sample>()
    private val lastBleSampleAt = HashMap<String, Long>()

    init {
        refreshSessions()
    }

    // ---------- location ----------

    /** Location runs only while a walk is recording and the app is on screen. */
    fun setForeground(active: Boolean) {
        foreground = active
        updateLocation()
    }

    fun refreshLastKnown() {
        if (_state.value.location != null) return
        tracker.lastKnown()?.let { loc ->
            _state.update { it.copy(location = LatLon(loc.latitude, loc.longitude)) }
        }
    }

    private fun updateLocation() {
        val want = foreground && recordingId != null
        if (want && locationJob?.isActive != true) {
            locationJob = scope.launch {
                tracker.updates()
                    .catch { /* permission was taken away: just stop */ }
                    .collect { onFix(it) }
            }
        } else if (!want) {
            locationJob?.cancel()
            locationJob = null
        }
    }

    private fun onFix(loc: Location) {
        val prev = lastFix
        val now = SystemClock.elapsedRealtime()
        // Ignore a much worse fix (e.g. from cell towers) right after a good GPS one.
        if (prev != null && now - lastFixAt < 5_000 && loc.accuracy > prev.accuracy * 2) return
        lastFix = loc
        lastFixAt = now
        _state.update {
            it.copy(
                location = LatLon(loc.latitude, loc.longitude),
                accuracyM = if (loc.hasAccuracy()) loc.accuracy else null,
            )
        }
    }

    private fun usableFix(): Location? {
        val f = lastFix ?: return null
        if (SystemClock.elapsedRealtime() - lastFixAt > 15_000) return null
        if (f.hasAccuracy() && f.accuracy > 50f) return null
        return f
    }

    // ---------- outdoor walk ----------

    fun startWalk() {
        if (recordingId != null || starting) return
        starting = true
        scope.launch {
            val started = System.currentTimeMillis()
            val id = io { db.newSession(MODE_GPS, started) }
            recordingId = id
            starting = false
            buffer.clear()
            lastBleSampleAt.clear()
            lastFix = null
            _state.update {
                it.copy(
                    recording = true,
                    waitingForGps = true,
                    gps = ShownSession(id, MODE_GPS, started, emptyList()),
                )
            }
            updateLocation()
            refreshSessionsNow()
        }
    }

    fun stopWalk() {
        val id = recordingId ?: return
        val batch = takeBuffer(id)
        recordingId = null
        _state.update { it.copy(recording = false, waitingForGps = false) }
        updateLocation()
        scope.launch {
            if (batch.isNotEmpty()) io { db.insertSamples(id, batch) }
            refreshSessionsNow()
        }
    }

    fun onWifiReadings(fresh: List<WifiNetwork>) {
        if (recordingId == null || fresh.isEmpty()) return
        val fix = usableFix() ?: return
        val t = System.currentTimeMillis()
        for (n in fresh) {
            buffer.add(
                Sample(
                    time = t, type = TYPE_WIFI, key = n.bssid, name = n.ssid, detail = n.capabilities,
                    rssi = n.rssi, freq = n.frequencyMhz,
                    lat = fix.latitude, lon = fix.longitude, accuracy = fix.accuracy,
                ),
            )
        }
    }

    fun onBleReading(d: BleDevice, rawRssi: Int, nowElapsed: Long) {
        if (recordingId == null) return
        val last = lastBleSampleAt[d.address]
        if (last != null && nowElapsed - last < BLE_SAMPLE_EVERY_MS) return
        val fix = usableFix() ?: return
        lastBleSampleAt[d.address] = nowElapsed
        buffer.add(
            Sample(
                time = System.currentTimeMillis(), type = TYPE_BLE, key = d.address,
                name = d.name.orEmpty(), detail = d.maker ?: d.kind.orEmpty(), rssi = rawRssi,
                lat = fix.latitude, lon = fix.longitude, accuracy = fix.accuracy,
            ),
        )
    }

    /** Called about once a second by the scan loop. */
    fun tick() {
        val waiting = recordingId != null && usableFix() == null
        if (_state.value.waitingForGps != waiting) _state.update { it.copy(waitingForGps = waiting) }
        val id = recordingId ?: return
        val batch = takeBuffer(id)
        if (batch.isNotEmpty()) scope.launch { io { db.insertSamples(id, batch) } }
    }

    /** Moves buffered samples into the live map and returns them for saving. */
    private fun takeBuffer(id: Long): List<Sample> {
        if (buffer.isEmpty()) return emptyList()
        val batch = ArrayList(buffer)
        buffer.clear()
        _state.update { s ->
            s.copy(gps = s.gps?.let { g -> if (g.id == id) g.copy(samples = g.samples + batch) else g })
        }
        return batch
    }

    // ---------- indoor room ----------

    fun newRoom() {
        if (creatingRoom) return
        creatingRoom = true
        scope.launch {
            val started = System.currentTimeMillis()
            val id = io { db.newSession(MODE_ROOM, started) }
            _state.update { it.copy(room = ShownSession(id, MODE_ROOM, started, emptyList())) }
            creatingRoom = false
            refreshSessionsNow()
        }
    }

    /** Saves every fresh signal at spot ([x], [y]) of the room grid. Returns how many were saved. */
    fun recordRoomPoint(x: Float, y: Float, wifi: List<WifiNetwork>, ble: List<BleDevice>, nowElapsed: Long): Int {
        val room = _state.value.room ?: return 0
        val t = System.currentTimeMillis()
        val batch = ArrayList<Sample>()
        wifi.filter { nowElapsed - it.seenAtMs < ROOM_WIFI_FRESH_MS }.forEach { n ->
            batch.add(
                Sample(
                    time = t, type = TYPE_WIFI, key = n.bssid, name = n.ssid, detail = n.capabilities,
                    rssi = n.rssi, freq = n.frequencyMhz, x = x, y = y,
                ),
            )
        }
        ble.filter { nowElapsed - it.seenAtMs < ROOM_BLE_FRESH_MS }.forEach { d ->
            batch.add(
                Sample(
                    time = t, type = TYPE_BLE, key = d.address, name = d.name.orEmpty(),
                    detail = d.maker ?: d.kind.orEmpty(), rssi = d.rssi, x = x, y = y,
                ),
            )
        }
        if (batch.isEmpty()) return 0
        _state.update { s ->
            s.copy(room = s.room?.let { r -> if (r.id == room.id) r.copy(samples = r.samples + batch) else r })
        }
        scope.launch {
            io { db.insertSamples(room.id, batch) }
            refreshSessionsNow()
        }
        return batch.size
    }

    fun undoRoomPoint() {
        val room = _state.value.room ?: return
        val lastTime = room.samples.maxOfOrNull { it.time } ?: return
        _state.update { s ->
            s.copy(room = s.room?.let { r -> if (r.id == room.id) r.copy(samples = r.samples.filter { it.time != lastTime }) else r })
        }
        scope.launch {
            io { db.deleteSamplesAt(room.id, lastTime) }
            refreshSessionsNow()
        }
    }

    // ---------- saved sessions ----------

    fun openSession(id: Long) {
        if (id == recordingId) return
        scope.launch {
            val info = io { db.sessionInfo(id) } ?: return@launch
            val samples = io { db.samples(id) }
            val shown = ShownSession(id, info.mode, info.startedAt, samples)
            _state.update { if (info.mode == MODE_ROOM) it.copy(room = shown) else it.copy(gps = shown) }
        }
    }

    fun deleteSession(id: Long) {
        if (id == recordingId) return
        scope.launch {
            io { db.deleteSession(id) }
            _state.update { s ->
                s.copy(gps = s.gps?.takeIf { it.id != id }, room = s.room?.takeIf { it.id != id })
            }
            refreshSessionsNow()
        }
    }

    private fun refreshSessions() {
        scope.launch { refreshSessionsNow() }
    }

    private suspend fun refreshSessionsNow() {
        val list = io { db.sessions() }
        _state.update { it.copy(sessions = list) }
    }

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) { block() }

    private companion object {
        const val BLE_SAMPLE_EVERY_MS = 3_000L
    }
}
