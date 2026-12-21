package com.xscanner.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.xscanner.app.model.Sample
import com.xscanner.app.model.SeenDevice
import com.xscanner.app.model.SessionInfo

/**
 * Everything the app saves, in one small SQLite file on the phone.
 * Call these methods from a background thread (Dispatchers.IO).
 */
class SurveyDb(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "xscanner.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE sessions (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "started_at INTEGER NOT NULL, " +
                "mode TEXT NOT NULL)",
        )
        db.execSQL(
            "CREATE TABLE samples (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "session_id INTEGER NOT NULL, " +
                "ts INTEGER NOT NULL, " +
                "type TEXT NOT NULL, " +
                "dev_key TEXT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "detail TEXT NOT NULL, " +
                "rssi INTEGER NOT NULL, " +
                "freq INTEGER NOT NULL, " +
                "lat REAL, lon REAL, accuracy REAL, x REAL, y REAL)",
        )
        db.execSQL("CREATE INDEX idx_samples_session ON samples(session_id)")
        db.execSQL(
            "CREATE TABLE seen (" +
                "dev_key TEXT PRIMARY KEY, " +
                "type TEXT NOT NULL, " +
                "name TEXT NOT NULL, " +
                "detail TEXT NOT NULL, " +
                "first_seen INTEGER NOT NULL, " +
                "last_seen INTEGER NOT NULL, " +
                "best_rssi INTEGER NOT NULL, " +
                "times_seen INTEGER NOT NULL)",
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    // ---------- sessions & samples ----------

    fun newSession(mode: String, startedAt: Long): Long {
        val v = ContentValues().apply {
            put("started_at", startedAt)
            put("mode", mode)
        }
        return writableDatabase.insertOrThrow("sessions", null, v)
    }

    fun insertSamples(sessionId: Long, samples: List<Sample>) {
        if (samples.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (s in samples) {
                val v = ContentValues().apply {
                    put("session_id", sessionId)
                    put("ts", s.time)
                    put("type", s.type)
                    put("dev_key", s.key)
                    put("name", s.name)
                    put("detail", s.detail)
                    put("rssi", s.rssi)
                    put("freq", s.freq)
                    s.lat?.let { put("lat", it) }
                    s.lon?.let { put("lon", it) }
                    s.accuracy?.let { put("accuracy", it) }
                    s.x?.let { put("x", it) }
                    s.y?.let { put("y", it) }
                }
                db.insert("samples", null, v)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun sessions(): List<SessionInfo> {
        val sql = "SELECT s.id, s.started_at, s.mode, COUNT(p.id), COUNT(DISTINCT p.dev_key) " +
            "FROM sessions s LEFT JOIN samples p ON p.session_id = s.id " +
            "GROUP BY s.id ORDER BY s.started_at DESC"
        return readableDatabase.rawQuery(sql, null).use { c ->
            val out = ArrayList<SessionInfo>()
            while (c.moveToNext()) {
                out.add(SessionInfo(c.getLong(0), c.getLong(1), c.getString(2), c.getInt(3), c.getInt(4)))
            }
            out
        }
    }

    fun sessionInfo(id: Long): SessionInfo? = sessions().firstOrNull { it.id == id }

    fun samples(sessionId: Long): List<Sample> {
        val sql = "SELECT ts, type, dev_key, name, detail, rssi, freq, lat, lon, accuracy, x, y " +
            "FROM samples WHERE session_id = ? ORDER BY ts, id"
        return readableDatabase.rawQuery(sql, arrayOf(sessionId.toString())).use { c ->
            val out = ArrayList<Sample>()
            while (c.moveToNext()) {
                out.add(
                    Sample(
                        time = c.getLong(0),
                        type = c.getString(1),
                        key = c.getString(2),
                        name = c.getString(3),
                        detail = c.getString(4),
                        rssi = c.getInt(5),
                        freq = c.getInt(6),
                        lat = c.doubleOrNull(7),
                        lon = c.doubleOrNull(8),
                        accuracy = c.floatOrNull(9),
                        x = c.floatOrNull(10),
                        y = c.floatOrNull(11),
                    ),
                )
            }
            out
        }
    }

    fun deleteSamplesAt(sessionId: Long, time: Long) {
        writableDatabase.delete("samples", "session_id = ? AND ts = ?", arrayOf(sessionId.toString(), time.toString()))
    }

    fun deleteSession(id: Long) {
        val db = writableDatabase
        db.delete("samples", "session_id = ?", arrayOf(id.toString()))
        db.delete("sessions", "id = ?", arrayOf(id.toString()))
    }

    // ---------- history of everything ever seen ----------

    fun knownKeys(): Set<String> =
        readableDatabase.rawQuery("SELECT dev_key FROM seen", null).use { c ->
            val out = HashSet<String>()
            while (c.moveToNext()) out.add(c.getString(0))
            out
        }

    fun upsertSeen(list: List<SeenDevice>) {
        if (list.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val update = db.compileStatement(
                "UPDATE seen SET name = COALESCE(NULLIF(?, ''), name), " +
                    "detail = COALESCE(NULLIF(?, ''), detail), last_seen = ?, " +
                    "best_rssi = MAX(best_rssi, ?), times_seen = times_seen + 1 WHERE dev_key = ?",
            )
            for (d in list) {
                update.clearBindings()
                update.bindString(1, d.name)
                update.bindString(2, d.detail)
                update.bindLong(3, d.lastSeen)
                update.bindLong(4, d.bestRssi.toLong())
                update.bindString(5, d.key)
                if (update.executeUpdateDelete() == 0) {
                    val v = ContentValues().apply {
                        put("dev_key", d.key)
                        put("type", d.type)
                        put("name", d.name)
                        put("detail", d.detail)
                        put("first_seen", d.firstSeen)
                        put("last_seen", d.lastSeen)
                        put("best_rssi", d.bestRssi)
                        put("times_seen", 1)
                    }
                    db.insert("seen", null, v)
                }
            }
            update.close()
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun history(type: String?, query: String, namedOnly: Boolean, limit: Int = 500): List<SeenDevice> {
        val where = ArrayList<String>()
        val args = ArrayList<String>()
        if (type != null) {
            where.add("type = ?")
            args.add(type)
        }
        if (query.isNotBlank()) {
            where.add("(name LIKE ? OR dev_key LIKE ? OR detail LIKE ?)")
            repeat(3) { args.add("%${query.trim()}%") }
        }
        if (namedOnly) where.add("name != ''")
        val sql = "SELECT type, dev_key, name, detail, first_seen, last_seen, best_rssi, times_seen FROM seen" +
            (if (where.isEmpty()) "" else " WHERE " + where.joinToString(" AND ")) +
            " ORDER BY last_seen DESC LIMIT $limit"
        return readableDatabase.rawQuery(sql, args.toTypedArray()).use { c ->
            val out = ArrayList<SeenDevice>()
            while (c.moveToNext()) {
                out.add(
                    SeenDevice(
                        type = c.getString(0),
                        key = c.getString(1),
                        name = c.getString(2),
                        detail = c.getString(3),
                        firstSeen = c.getLong(4),
                        lastSeen = c.getLong(5),
                        bestRssi = c.getInt(6),
                        timesSeen = c.getInt(7),
                    ),
                )
            }
            out
        }
    }

    fun clearHistory() {
        writableDatabase.delete("seen", null, null)
    }
}

private fun Cursor.doubleOrNull(i: Int): Double? = if (isNull(i)) null else getDouble(i)
private fun Cursor.floatOrNull(i: Int): Float? = if (isNull(i)) null else getFloat(i)
