package com.xscanner.app.scan

import android.os.ParcelUuid
import java.util.Locale
import java.util.UUID

/** Turns the IDs inside Bluetooth broadcasts into human words. */
internal object Companies {

    // Bluetooth SIG company identifiers (a small, common subset).
    private val names = mapOf(
        0x0001 to "Nokia",
        0x0002 to "Intel",
        0x0006 to "Microsoft",
        0x000D to "Texas Instruments",
        0x000F to "Broadcom",
        0x004C to "Apple",
        0x0059 to "Nordic Semiconductor",
        0x0075 to "Samsung",
        0x0087 to "Garmin",
        0x009E to "Bose",
        0x00C4 to "LG",
        0x00E0 to "Google",
        0x012D to "Sony",
        0x0157 to "Huami (Amazfit)",
        0x0171 to "Amazon",
        0x027D to "Huawei",
        0x02E5 to "Espressif",
        0x038F to "Xiaomi",
        0x0499 to "Ruuvi",
    )

    fun name(id: Int): String =
        names[id] ?: String.format(Locale.US, "Maker ID 0x%04X", id)

    fun guessKind(companyId: Int?, data: ByteArray?, services: List<ParcelUuid>): String? {
        if (companyId == 0x004C && data != null && data.isNotEmpty()) {
            appleType(data[0].toInt() and 0xFF)?.let { return it }
        }
        val ids = services.mapNotNull { shortUuid(it) }.toSet()
        return when {
            0xFE2C in ids -> "Google Fast Pair"
            0xFEAA in ids -> "Eddystone beacon"
            0xFEED in ids || 0xFEEC in ids -> "Tile tracker"
            0x180D in ids -> "Heart-rate sensor"
            0x1812 in ids -> "Keyboard / mouse"
            else -> null
        }
    }

    /** First byte of Apple's manufacturer data says what the broadcast is. */
    private fun appleType(type: Int): String? = when (type) {
        0x02 -> "iBeacon"
        0x05 -> "AirDrop"
        0x07 -> "AirPods / Beats"
        0x09 -> "AirPlay"
        0x0C -> "Handoff"
        0x0F -> "Nearby Action"
        0x10 -> "iPhone / iPad / Mac"
        0x12 -> "Find My (AirTag etc.)"
        else -> null
    }

    private val baseUuidLsb =
        UUID.fromString("00000000-0000-1000-8000-00805f9b34fb").leastSignificantBits

    /** 16/32-bit form of a standard Bluetooth UUID, or null for custom UUIDs. */
    private fun shortUuid(p: ParcelUuid): Int? {
        val u = p.uuid
        if (u.leastSignificantBits != baseUuidLsb) return null
        if ((u.mostSignificantBits and 0xFFFFFFFFL) != 0x1000L) return null
        return (u.mostSignificantBits ushr 32).toInt()
    }
}
