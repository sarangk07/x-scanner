package com.xscanner.app.scan

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.wifi.ScanResult
import android.net.wifi.WifiManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.xscanner.app.model.WifiNetwork
import com.xscanner.app.util.Signal
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

class WifiScanner(context: Context) {
    private val appContext = context.applicationContext
    private val wifi = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager

    val isWifiEnabled: Boolean
        get() = wifi.isWifiEnabled

    /**
     * Ask Android for a fresh scan. Returns false when Android refuses,
     * usually because of its limit of 4 scans every 2 minutes.
     */
    @Suppress("DEPRECATION")
    fun requestScan(): Boolean = try {
        wifi.startScan()
    } catch (e: SecurityException) {
        false
    }

    /** Fires every time new results are ready, from our scans or anyone else's. */
    fun resultsReady(): Flow<Unit> = callbackFlow {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                trySend(Unit)
            }
        }
        ContextCompat.registerReceiver(
            appContext,
            receiver,
            IntentFilter(WifiManager.SCAN_RESULTS_AVAILABLE_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        trySend(Unit) // show cached results right away
        awaitClose { appContext.unregisterReceiver(receiver) }
    }

    /** The latest results Android has, strongest first, one entry per BSSID. */
    @SuppressLint("MissingPermission")
    fun latestResults(): List<WifiNetwork> {
        val raw: List<ScanResult> = try {
            wifi.scanResults ?: emptyList()
        } catch (e: SecurityException) {
            emptyList()
        }
        return raw.map { it.toWifiNetwork() }
            .sortedByDescending { it.rssi }
            .distinctBy { it.bssid }
    }
}

@Suppress("DEPRECATION")
private fun ScanResult.toWifiNetwork(): WifiNetwork {
    val name = SSID.orEmpty().let { if (it == "<unknown ssid>") "" else it }
    val freq = frequency
    val std = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        WifiInfoParser.standard(wifiStandard)?.let {
            if (it == "WiFi 6" && freq >= 5925) "WiFi 6E" else it
        }
    } else {
        null
    }
    return WifiNetwork(
        bssid = BSSID.orEmpty(),
        ssid = name,
        rssi = level,
        frequencyMhz = freq,
        band = WifiInfoParser.band(freq),
        channel = WifiInfoParser.channel(freq),
        channelWidthMhz = WifiInfoParser.channelWidth(channelWidth),
        security = WifiInfoParser.security(capabilities.orEmpty()),
        standard = std,
        capabilities = capabilities.orEmpty(),
        seenAtMs = timestamp / 1000, // microseconds since boot -> milliseconds
        distanceM = Signal.wifiDistance(level, freq),
    )
}

internal object WifiInfoParser {

    fun band(freq: Int): String = when {
        freq < 3000 -> "2.4 GHz"
        freq < 5925 -> "5 GHz"
        else -> "6 GHz"
    }

    fun channel(freq: Int): Int = when (freq) {
        2484 -> 14
        in 2412..2472 -> (freq - 2407) / 5
        in 5000..5924 -> (freq - 5000) / 5
        5935 -> 2
        in 5950..7125 -> (freq - 5950) / 5
        else -> 0
    }

    /** Android reports the width as a code; turn it into MHz. */
    fun channelWidth(code: Int): Int? = when (code) {
        0 -> 20
        1 -> 40
        2 -> 80
        3, 4 -> 160 // 4 = 80+80 MHz
        5 -> 320
        else -> null
    }

    fun security(caps: String): String {
        val c = caps.uppercase()
        val base = when {
            "SAE" in c && "PSK" in c -> "WPA2/WPA3"
            "SAE" in c -> "WPA3"
            "OWE" in c -> "Enhanced Open"
            "RSN" in c || "WPA2" in c -> "WPA2"
            "WPA" in c -> "WPA"
            "WEP" in c -> "WEP"
            else -> "Open"
        }
        return if ("EAP" in c) "$base Enterprise" else base
    }

    /** Values of ScanResult.WIFI_STANDARD_* */
    fun standard(code: Int): String? = when (code) {
        1 -> "Legacy" // 802.11a/b/g
        4 -> "WiFi 4" // 802.11n
        5 -> "WiFi 5" // 802.11ac
        6 -> "WiFi 6" // 802.11ax
        7 -> "WiGig"  // 802.11ad
        8 -> "WiFi 7" // 802.11be
        else -> null
    }
}
