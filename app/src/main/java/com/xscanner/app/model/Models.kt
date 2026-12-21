package com.xscanner.app.model

/** How many signal readings we keep per network/device for the live graph. */
const val MAX_HISTORY = 120

const val TYPE_WIFI = "wifi"
const val TYPE_BLE = "ble"

const val MODE_GPS = "gps"   // outdoor walk
const val MODE_ROOM = "room" // indoor grid

/** A reading counts as "fresh" for an indoor spot only if it is this new. */
const val ROOM_WIFI_FRESH_MS = 30_000L
const val ROOM_BLE_FRESH_MS = 8_000L

/** One WiFi access point (one BSSID = one router radio). */
data class WifiNetwork(
    val bssid: String,
    val ssid: String,              // empty = hidden network
    val rssi: Int,                 // dBm: -40 is very close, -90 is far
    val frequencyMhz: Int,
    val band: String,              // "2.4 GHz" / "5 GHz" / "6 GHz"
    val channel: Int,
    val channelWidthMhz: Int?,
    val security: String,          // "WPA2", "WPA3", "Open", ...
    val standard: String?,         // "WiFi 6" etc. (Android 11+ only)
    val capabilities: String,      // raw flags from Android
    val seenAtMs: Long,            // SystemClock.elapsedRealtime() when last heard
    val distanceM: Double,         // rough guess from signal strength
    val history: List<Int> = emptyList(),
)

/** One Bluetooth LE device (one MAC address). */
data class BleDevice(
    val address: String,
    val name: String?,
    val rssi: Int,
    val maker: String?,            // from the manufacturer ID in the broadcast
    val kind: String?,             // "AirPods / Beats", "Tile tracker", ...
    val txPower: Int?,
    val connectable: Boolean,
    val seenAtMs: Long,
    val distanceM: Double,
    val classic: Boolean = false,  // found by Classic Bluetooth search (not only LE)
    val history: List<Int> = emptyList(),
)

data class LatLon(val lat: Double, val lon: Double)

/** One signal reading saved during a walk (lat/lon) or a room survey (x/y from 0 to 1). */
data class Sample(
    val time: Long,                // wall clock, ms
    val type: String,              // TYPE_WIFI / TYPE_BLE
    val key: String,               // BSSID or Bluetooth MAC
    val name: String,
    val detail: String,            // WiFi flags or Bluetooth maker
    val rssi: Int,
    val freq: Int = 0,
    val lat: Double? = null,
    val lon: Double? = null,
    val accuracy: Float? = null,
    val x: Float? = null,
    val y: Float? = null,
)

data class SessionInfo(
    val id: Long,
    val startedAt: Long,
    val mode: String,
    val samples: Int,
    val devices: Int,
)

/** A saved walk or room map that is open on the Map screen. */
data class ShownSession(
    val id: Long,
    val mode: String,
    val startedAt: Long,
    val samples: List<Sample>,
)

/** One row of the "every device ever seen" history. */
data class SeenDevice(
    val type: String,
    val key: String,
    val name: String,
    val detail: String,
    val firstSeen: Long,
    val lastSeen: Long,
    val bestRssi: Int,
    val timesSeen: Int,
)
