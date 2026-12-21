package com.xscanner.app.survey

import com.xscanner.app.model.LatLon
import com.xscanner.app.model.Sample
import kotlin.math.min
import kotlin.math.pow

/** What we know about one device in a walk or room map. */
data class DeviceSummary(
    val type: String,
    val key: String,
    val name: String,
    val samples: Int,
    val bestRssi: Int,
    val estimate: LatLon?,   // probable spot on the map (outdoor)
    val estimateX: Float?,   // probable spot on the grid (indoor), 0..1
    val estimateY: Float?,
)

/**
 * Guesses where a device is: the weighted middle of all the places it was heard,
 * where strong readings count far more than weak ones. Simple, but it works
 * surprisingly well when you walk all around the device.
 */
object Estimator {

    private fun weight(rssi: Int): Double = 10.0.pow((rssi + 100) / 15.0)

    fun estimateLatLon(samples: List<Sample>): LatLon? {
        var sw = 0.0
        var sLat = 0.0
        var sLon = 0.0
        for (s in samples) {
            val lat = s.lat ?: continue
            val lon = s.lon ?: continue
            val w = weight(s.rssi)
            sw += w
            sLat += w * lat
            sLon += w * lon
        }
        return if (sw > 0.0) LatLon(sLat / sw, sLon / sw) else null
    }

    fun estimateXY(samples: List<Sample>): Pair<Float, Float>? {
        var sw = 0.0
        var sx = 0.0
        var sy = 0.0
        for (s in samples) {
            val x = s.x ?: continue
            val y = s.y ?: continue
            val w = weight(s.rssi)
            sw += w
            sx += w * x
            sy += w * y
        }
        return if (sw > 0.0) Pair((sx / sw).toFloat(), (sy / sw).toFloat()) else null
    }

    fun summarize(samples: List<Sample>): List<DeviceSummary> =
        samples.groupBy { it.key }
            .map { (key, list) ->
                val xy = estimateXY(list)
                DeviceSummary(
                    type = list.first().type,
                    key = key,
                    name = list.lastOrNull { it.name.isNotBlank() }?.name.orEmpty(),
                    samples = list.size,
                    bestRssi = list.maxOf { it.rssi },
                    estimate = estimateLatLon(list),
                    estimateX = xy?.first,
                    estimateY = xy?.second,
                )
            }
            .sortedWith(compareByDescending<DeviceSummary> { it.samples }.thenByDescending { it.bestRssi })

    /** The walked route, from the positions stored with the samples. */
    fun path(samples: List<Sample>): List<LatLon> {
        val out = ArrayList<LatLon>()
        for (s in samples) {
            val lat = s.lat ?: continue
            val lon = s.lon ?: continue
            val last = out.lastOrNull()
            if (last == null || last.lat != lat || last.lon != lon) out.add(LatLon(lat, lon))
        }
        return out
    }

    /**
     * Fills a [cols] x [rows] grid with interpolated signal strength (inverse distance
     * weighting). Cells far from every reading stay NaN (unknown).
     */
    fun idwGrid(points: List<Sample>, cols: Int, rows: Int, maxDist: Float = 0.3f): FloatArray {
        val out = FloatArray(cols * rows) { Float.NaN }
        val pts = points.filter { it.x != null && it.y != null }
        if (pts.isEmpty()) return out
        for (j in 0 until rows) {
            for (i in 0 until cols) {
                val cx = (i + 0.5f) / cols
                val cy = (j + 0.5f) / rows
                var sw = 0f
                var sv = 0f
                var nearest = Float.MAX_VALUE
                for (p in pts) {
                    val dx = p.x!! - cx
                    val dy = p.y!! - cy
                    val d2 = dx * dx + dy * dy
                    nearest = min(nearest, d2)
                    val w = 1f / (d2 + 0.0004f)
                    sw += w
                    sv += w * p.rssi
                }
                if (nearest <= maxDist * maxDist) out[j * cols + i] = sv / sw
            }
        }
        return out
    }
}
