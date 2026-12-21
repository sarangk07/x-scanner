package com.xscanner.app.data

import com.xscanner.app.model.SeenDevice
import com.xscanner.app.model.TYPE_WIFI
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max

/**
 * Remembers every device ever seen (for the History screen) and
 * raises an alert the first time a named device shows up.
 * All methods must be called on the main thread.
 */
class SeenTracker(
    private val db: SurveyDb,
    private val prefs: Prefs,
    private val scope: CoroutineScope,
) {
    private val known = HashSet<String>()
    private var loaded = false
    private val pending = HashMap<String, SeenDevice>()
    private var lastFlushMs = 0L
    private var quietUntilMs = 0L

    private val _alerts = MutableSharedFlow<String>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val alerts: SharedFlow<String> = _alerts.asSharedFlow()

    init {
        scope.launch {
            val keys = withContext(Dispatchers.IO) { db.knownKeys() }
            known.addAll(keys)
            loaded = true
        }
    }

    /** Don't alert for everything that is already around when scanning starts. */
    fun startQuietPeriod(nowElapsed: Long) {
        quietUntilMs = nowElapsed + QUIET_MS
    }

    fun saw(type: String, key: String, name: String, detail: String, rssi: Int, nowElapsed: Long) {
        val wall = System.currentTimeMillis()
        val prev = pending[key]
        pending[key] = SeenDevice(
            type = type,
            key = key,
            name = name.ifBlank { prev?.name.orEmpty() },
            detail = detail.ifBlank { prev?.detail.orEmpty() },
            firstSeen = prev?.firstSeen ?: wall,
            lastSeen = wall,
            bestRssi = max(rssi, prev?.bestRssi ?: -127),
            timesSeen = 1,
        )
        if (loaded && known.add(key)) {
            if (name.isNotBlank() && nowElapsed > quietUntilMs && prefs.alertsEnabled) {
                val what = if (type == TYPE_WIFI) "WiFi" else "Bluetooth"
                _alerts.tryEmit("New $what nearby: $name")
            }
        }
    }

    /** Writes the collected sightings to the database every 30 s (or now if [force]). */
    fun flush(nowElapsed: Long, force: Boolean = false) {
        if (pending.isEmpty()) return
        if (!force && nowElapsed - lastFlushMs < FLUSH_MS) return
        lastFlushMs = nowElapsed
        val batch = pending.values.toList()
        pending.clear()
        scope.launch(Dispatchers.IO) { db.upsertSeen(batch) }
    }

    fun clearAll() {
        known.clear()
        pending.clear()
        scope.launch(Dispatchers.IO) { db.clearHistory() }
    }

    private companion object {
        const val QUIET_MS = 15_000L
        const val FLUSH_MS = 30_000L
    }
}
