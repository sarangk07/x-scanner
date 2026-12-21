package com.xscanner.app.util

import java.util.Locale
import kotlin.math.abs
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

object Signal {

    /** 0..4 signal bars. */
    fun bars(rssi: Int): Int = when {
        rssi >= -55 -> 4
        rssi >= -67 -> 3
        rssi >= -75 -> 2
        rssi >= -85 -> 1
        else -> 0
    }

    /**
     * Free-space distance estimate for WiFi. Walls and people weaken the
     * signal, so this is only a rough hint, not a measurement.
     */
    fun wifiDistance(rssi: Int, frequencyMhz: Int): Double {
        val exponent = (27.55 - 20 * log10(frequencyMhz.toDouble()) + abs(rssi)) / 20.0
        return 10.0.pow(exponent)
    }

    /**
     * Log-distance model for Bluetooth LE.
     * [rssiAt1m] is the typical signal at 1 metre, [n] is about 2 in open space.
     */
    fun bleDistance(rssi: Int, rssiAt1m: Int = -59, n: Double = 2.0): Double =
        10.0.pow((rssiAt1m - rssi) / (10 * n))

    fun formatDistance(m: Double): String = when {
        m < 1 -> "< 1 m"
        m < 10 -> String.format(Locale.US, "≈ %.1f m", m)
        m < 100 -> "≈ ${m.roundToInt()} m"
        else -> "> 100 m"
    }

    fun formatAge(seconds: Long): String = when {
        seconds < 2 -> "just now"
        seconds < 60 -> "${seconds}s ago"
        else -> "${seconds / 60}m ago"
    }
}
