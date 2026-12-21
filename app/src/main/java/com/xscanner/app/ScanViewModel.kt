package com.xscanner.app

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.xscanner.app.data.Prefs
import com.xscanner.app.data.SeenTracker
import com.xscanner.app.data.SurveyDb
import com.xscanner.app.location.LocationTracker
import com.xscanner.app.model.BleDevice
import com.xscanner.app.model.MAX_HISTORY
import com.xscanner.app.model.Sample
import com.xscanner.app.model.SeenDevice
import com.xscanner.app.model.TYPE_BLE
import com.xscanner.app.model.TYPE_WIFI
import com.xscanner.app.model.WifiNetwork
import com.xscanner.app.scan.BleScanner
import com.xscanner.app.scan.ClassicEvent
import com.xscanner.app.scan.ClassicScanner
import com.xscanner.app.scan.WifiScanner
import com.xscanner.app.survey.SurveyRecorder
import com.xscanner.app.survey.SurveyState
import com.xscanner.app.util.Signal
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

data class WifiState(
    val networks: List<WifiNetwork> = emptyList(),
    val wifiEnabled: Boolean = true,
    val throttled: Boolean = false,
)

data class BleState(
    val devices: List<BleDevice> = emptyList(),
    val supported: Boolean = true,
    val btEnabled: Boolean = true,
    val scanning: Boolean = false,
    val classicSearching: Boolean = false,
    val error: String? = null,
)

class ScanViewModel(app: Application) : AndroidViewModel(app) {

    private val wifiScanner = WifiScanner(app)
    private val bleScanner = BleScanner(app)
    private val classicScanner = ClassicScanner(app)
    private val db = SurveyDb(app)
    private val prefs = Prefs(app)
    private val recorder = SurveyRecorder(db, LocationTracker(app), viewModelScope)
    private val seen = SeenTracker(db, prefs, viewModelScope)

    private val _wifi = MutableStateFlow(WifiState())
    val wifi: StateFlow<WifiState> = _wifi.asStateFlow()

    private val _ble = MutableStateFlow(BleState(supported = bleScanner.isSupported))
    val ble: StateFlow<BleState> = _ble.asStateFlow()

    val survey: StateFlow<SurveyState> = recorder.state
    val alerts: SharedFlow<String> = seen.alerts

    private val _alertsEnabled = MutableStateFlow(prefs.alertsEnabled)
    val alertsEnabled: StateFlow<Boolean> = _alertsEnabled.asStateFlow()

    private val _classicEnabled = MutableStateFlow(prefs.classicEnabled)
    val classicEnabled: StateFlow<Boolean> = _classicEnabled.asStateFlow()

    private var loopJob: Job? = null
    private var bleJob: Job? = null
    private var classicJob: Job? = null
    private var lastClassicStartMs = 0L
    private var lastWifiScanMs = 0L
    private var lastBleStartMs = 0L
    private var fastUpdates = false

    // Only touched on the main thread.
    private val wifiHistory = mutableMapOf<String, List<Int>>()
    private val wifiLastSeen = mutableMapOf<String, Long>()
    private val bleDevices = mutableMapOf<String, BleDevice>()

    // ---------- scanning ----------

    /** Call when the screen is visible and permissions are granted. */
    fun start() {
        if (loopJob?.isActive == true) return
        seen.startQuietPeriod(SystemClock.elapsedRealtime())
        recorder.setForeground(true)
        loopJob = viewModelScope.launch {
            launch { wifiScanner.resultsReady().collect { refreshWifi() } }
            while (isActive) {
                tick()
                delay(if (fastUpdates) FAST_TICK_MS else TICK_MS)
            }
        }
    }

    /** Call when the screen goes away, to save battery. */
    fun stop() {
        loopJob?.cancel()
        loopJob = null
        stopBle()
        stopClassic()
        recorder.tick()
        recorder.setForeground(false)
        seen.flush(SystemClock.elapsedRealtime(), force = true)
    }

    /** Faster updates while hunting for one device. */
    fun setFastUpdates(on: Boolean) {
        fastUpdates = on
    }

    fun scanWifiNow() {
        lastWifiScanMs = SystemClock.elapsedRealtime()
        val accepted = wifiScanner.requestScan()
        val refusedWhileOn = !accepted && wifiScanner.isWifiEnabled
        _wifi.update { it.copy(throttled = it.throttled || refusedWhileOn) }
        refreshWifi()
    }

    private fun tick() {
        val now = SystemClock.elapsedRealtime()

        val wifiEvery = if (fastUpdates) FAST_WIFI_SCAN_INTERVAL_MS else WIFI_SCAN_INTERVAL_MS
        if (now - lastWifiScanMs >= wifiEvery) scanWifiNow()
        _wifi.update { it.copy(wifiEnabled = wifiScanner.isWifiEnabled) }

        // Android allows ~5 BLE scan starts per 30 s, so never restart faster than BLE_RETRY_MS.
        val btOn = bleScanner.isEnabled
        val bleRunning = bleJob?.isActive == true
        val sinceStart = now - lastBleStartMs
        when {
            !btOn && bleRunning -> stopBle()
            btOn && !bleRunning && sinceStart > BLE_RETRY_MS -> startBle()
            // Android quietly weakens scans that run longer than 30 min, so refresh it.
            btOn && bleRunning && sinceStart > BLE_RESTART_MS -> startBle()
        }
        val classicWanted = btOn && _classicEnabled.value
        val classicRunning = classicJob?.isActive == true
        when {
            !classicWanted && classicRunning -> stopClassic()
            classicWanted && !classicRunning && now - lastClassicStartMs > CLASSIC_RETRY_MS -> startClassic()
        }
        publishBle(now, btOn)

        recorder.tick()
        seen.flush(now)
    }

    private fun refreshWifi() {
        val now = SystemClock.elapsedRealtime()
        val fresh = ArrayList<WifiNetwork>()
        val merged = wifiScanner.latestResults().map { n ->
            var hist = wifiHistory[n.bssid].orEmpty()
            if (wifiLastSeen[n.bssid] != n.seenAtMs) {
                wifiLastSeen[n.bssid] = n.seenAtMs
                hist = (hist + n.rssi).takeLast(MAX_HISTORY)
                wifiHistory[n.bssid] = hist
                fresh.add(n)
            }
            n.copy(history = hist)
        }
        _wifi.update { it.copy(networks = merged) }
        if (fresh.isEmpty()) return
        // Only readings taken just now belong at the current GPS position.
        recorder.onWifiReadings(fresh.filter { now - it.seenAtMs < 15_000 })
        fresh.forEach { seen.saw(TYPE_WIFI, it.bssid, it.ssid, it.security, it.rssi, now) }
    }

    private fun startBle() {
        bleJob?.cancel()
        lastBleStartMs = SystemClock.elapsedRealtime()
        _ble.update { it.copy(error = null) }
        bleJob = viewModelScope.launch {
            bleScanner.scan()
                .catch { e ->
                    _ble.update { it.copy(error = e.message ?: "Bluetooth scan failed") }
                }
                .collect { onBleSighting(it) }
        }
    }

    private fun stopBle() {
        bleJob?.cancel()
        bleJob = null
        _ble.update { it.copy(scanning = false) }
    }

    private fun startClassic() {
        classicJob?.cancel()
        lastClassicStartMs = SystemClock.elapsedRealtime()
        classicJob = viewModelScope.launch {
            // Back-to-back rounds while hunting, otherwise a pause to save battery.
            classicScanner.scan { if (fastUpdates) 0L else CLASSIC_PAUSE_MS }
                .catch { _ble.update { it.copy(classicSearching = false) } }
                .collect { e ->
                    when (e) {
                        is ClassicEvent.Found -> onBleSighting(e.device)
                        is ClassicEvent.Searching -> _ble.update { it.copy(classicSearching = e.active) }
                    }
                }
        }
    }

    private fun stopClassic() {
        classicJob?.cancel()
        classicJob = null
        _ble.update { it.copy(classicSearching = false) }
    }

    fun setClassicEnabled(on: Boolean) {
        prefs.classicEnabled = on
        _classicEnabled.value = on
        if (!on) stopClassic()
    }

    private fun onBleSighting(d: BleDevice) {
        val prev = bleDevices[d.address]
        val hist = (prev?.history.orEmpty() + d.rssi).takeLast(MAX_HISTORY)
        // Average the last few LE readings so the number doesn't jump around.
        // Classic readings come only every ~30 s, so those are used as they are.
        val smooth = if (d.classic) d.rssi else hist.takeLast(SMOOTHING).average().roundToInt()
        val merged = d.copy(
            name = d.name ?: prev?.name,
            maker = d.maker ?: prev?.maker,
            kind = d.kind ?: prev?.kind,
            txPower = d.txPower ?: prev?.txPower,
            classic = d.classic || prev?.classic == true,
            rssi = smooth,
            distanceM = Signal.bleDistance(smooth),
            history = hist,
        )
        bleDevices[d.address] = merged
        val now = SystemClock.elapsedRealtime()
        recorder.onBleReading(merged, d.rssi, now)
        seen.saw(TYPE_BLE, d.address, merged.name.orEmpty(), merged.maker ?: merged.kind.orEmpty(), d.rssi, now)
    }

    private fun publishBle(now: Long, btOn: Boolean) {
        bleDevices.values.removeAll { now - it.seenAtMs > BLE_FORGET_MS }
        _ble.update {
            it.copy(
                devices = bleDevices.values.sortedByDescending { d -> d.rssi },
                btEnabled = btOn,
                scanning = bleJob?.isActive == true,
            )
        }
    }

    // ---------- walks, rooms, history ----------

    fun startWalk() = recorder.startWalk()
    fun stopWalk() = recorder.stopWalk()
    fun newRoom() = recorder.newRoom()
    fun undoRoomPoint() = recorder.undoRoomPoint()
    fun openSession(id: Long) = recorder.openSession(id)
    fun deleteSession(id: Long) = recorder.deleteSession(id)
    fun refreshLastKnownLocation() = recorder.refreshLastKnown()

    fun recordRoomPoint(x: Float, y: Float): Int = recorder.recordRoomPoint(
        x, y, _wifi.value.networks, _ble.value.devices, SystemClock.elapsedRealtime(),
    )

    fun setAlertsEnabled(on: Boolean) {
        prefs.alertsEnabled = on
        _alertsEnabled.value = on
    }

    fun clearHistory() = seen.clearAll()

    suspend fun history(type: String?, query: String, namedOnly: Boolean): List<SeenDevice> =
        withContext(Dispatchers.IO) { db.history(type, query, namedOnly) }

    suspend fun allHistory(): List<SeenDevice> =
        withContext(Dispatchers.IO) { db.history(null, "", false, limit = 1_000_000) }

    suspend fun sessionSamples(id: Long): List<Sample> =
        withContext(Dispatchers.IO) { db.samples(id) }

    companion object {
        private const val TICK_MS = 1_000L
        private const val FAST_TICK_MS = 250L
        private const val WIFI_SCAN_INTERVAL_MS = 10_000L
        private const val FAST_WIFI_SCAN_INTERVAL_MS = 3_000L
        private const val BLE_RETRY_MS = 6_000L
        private const val BLE_RESTART_MS = 25 * 60_000L
        private const val BLE_FORGET_MS = 60_000L
        private const val SMOOTHING = 5
        private const val CLASSIC_RETRY_MS = 10_000L
        private const val CLASSIC_PAUSE_MS = 18_000L
    }
}
