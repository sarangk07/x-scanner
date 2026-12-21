package com.xscanner.app.export

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.xscanner.app.model.MODE_ROOM
import com.xscanner.app.model.Sample
import com.xscanner.app.model.SeenDevice
import com.xscanner.app.model.SessionInfo
import com.xscanner.app.model.TYPE_WIFI
import com.xscanner.app.survey.Estimator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Builds CSV / KML files and opens Android's share menu for them. */
object Exporter {

    private fun stamp(ms: Long) = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(ms))

    fun fileName(s: SessionInfo, ext: String): String {
        val kind = if (s.mode == MODE_ROOM) "room" else "walk"
        val date = SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date(s.startedAt))
        return "x-scanner-$kind-$date.$ext"
    }

    fun sessionCsv(samples: List<Sample>): String = buildString {
        appendLine("time,type,mac,name,detail,rssi_dbm,frequency_mhz,latitude,longitude,accuracy_m,room_x,room_y")
        for (s in samples) {
            val cells = listOf(
                stamp(s.time), s.type, s.key, s.name, s.detail, s.rssi.toString(), s.freq.toString(),
                s.lat?.toString().orEmpty(), s.lon?.toString().orEmpty(), s.accuracy?.toString().orEmpty(),
                s.x?.toString().orEmpty(), s.y?.toString().orEmpty(),
            )
            appendLine(cells.joinToString(",") { csv(it) })
        }
    }

    fun historyCsv(list: List<SeenDevice>): String = buildString {
        appendLine("type,mac,name,detail,first_seen,last_seen,best_rssi_dbm,times_seen")
        for (d in list) {
            val cells = listOf(
                d.type, d.key, d.name, d.detail, stamp(d.firstSeen), stamp(d.lastSeen),
                d.bestRssi.toString(), d.timesSeen.toString(),
            )
            appendLine(cells.joinToString(",") { csv(it) })
        }
    }

    /** KML opens in Google Earth / Google My Maps: the walked path plus a pin per device. */
    fun sessionKml(title: String, samples: List<Sample>): String = buildString {
        val path = Estimator.path(samples)
        val devices = Estimator.summarize(samples).filter { it.estimate != null }
        appendLine("""<?xml version="1.0" encoding="UTF-8"?>""")
        appendLine("""<kml xmlns="http://www.opengis.net/kml/2.2"><Document>""")
        appendLine("<name>${xml(title)}</name>")
        // KML colours are aabbggrr
        appendLine("""<Style id="wifi"><IconStyle><color>ffa0e500</color></IconStyle></Style>""")
        appendLine("""<Style id="ble"><IconStyle><color>fff7c34f</color></IconStyle></Style>""")
        appendLine("""<Style id="path"><LineStyle><color>ffffffff</color><width>3</width></LineStyle></Style>""")
        if (path.size >= 2) {
            appendLine("<Placemark><name>Walk</name><styleUrl>#path</styleUrl><LineString><tessellate>1</tessellate><coordinates>")
            path.forEach { appendLine("${it.lon},${it.lat},0") }
            appendLine("</coordinates></LineString></Placemark>")
        }
        appendLine("<Folder><name>Estimated device positions</name>")
        for (d in devices) {
            val spot = d.estimate ?: continue
            val kind = if (d.type == TYPE_WIFI) "WiFi" else "Bluetooth"
            val name = d.name.ifBlank { d.key }
            appendLine("<Placemark>")
            appendLine("<name>${xml(name)}</name>")
            appendLine("<description>${xml("$kind ${d.key} · ${d.samples} readings · best ${d.bestRssi} dBm")}</description>")
            appendLine("<styleUrl>#${if (d.type == TYPE_WIFI) "wifi" else "ble"}</styleUrl>")
            appendLine("<Point><coordinates>${spot.lon},${spot.lat},0</coordinates></Point>")
            appendLine("</Placemark>")
        }
        appendLine("</Folder></Document></kml>")
    }

    /** Writes [content] to a file and opens the share menu (Drive, WhatsApp, Gmail, Files…). */
    suspend fun share(context: Context, fileName: String, mime: String, content: String) {
        val file = withContext(Dispatchers.IO) {
            val dir = File(context.cacheDir, "exports").apply { mkdirs() }
            File(dir, fileName).apply { writeText(content) }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(fileName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(Intent.createChooser(send, "Share $fileName"))
        } catch (e: Exception) {
            // No app can receive files: nothing to do.
        }
    }

    private fun csv(value: String): String =
        if (value.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else {
            value
        }

    private fun xml(value: String): String = value
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")
        .replace("'", "&apos;")
}
