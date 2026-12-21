package com.xscanner.app.data

import android.content.Context

class Prefs(context: Context) {
    private val sp = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

    var alertsEnabled: Boolean
        get() = sp.getBoolean("alerts", true)
        set(value) {
            sp.edit().putBoolean("alerts", value).apply()
        }

    var classicEnabled: Boolean
        get() = sp.getBoolean("classic_bt", true)
        set(value) {
            sp.edit().putBoolean("classic_bt", value).apply()
        }
}
