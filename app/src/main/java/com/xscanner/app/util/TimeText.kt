package com.xscanner.app.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TimeText {

    fun ago(wallMs: Long, nowWall: Long = System.currentTimeMillis()): String {
        val s = (nowWall - wallMs) / 1000
        return when {
            s < 60 -> "just now"
            s < 3_600 -> "${s / 60} min ago"
            s < 86_400 -> "${s / 3_600} h ago"
            else -> "${s / 86_400} d ago"
        }
    }

    fun dateTime(wallMs: Long): String =
        SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(wallMs))
}
