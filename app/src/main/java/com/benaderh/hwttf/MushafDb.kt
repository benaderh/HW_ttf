package com.benaderh.hwttf

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class GlyphRule(
    val riwaya: String,
    val baseGid: Int,
    val markGid: Int,
    val flags: Int,
    val dx: Int,
    val dy: Int,
    val scale: Float = 1.0f,
    val colorCode: Char = '\u0000'
)

/**
 * Lightweight SQLite-backed store for shape-based glyph rules (base_gid + mark_gid + context),
 * pair spacing, word overrides, review flags, and future Tafsir/Search/UserState features.
 *
 * The master DB ships in assets/mushaf_rules.sqlite so fresh installs always inherit
 * all bundled adjustments. Runtime edits are written to context.getDatabasePath("mushaf_rules.sqlite")
 * and cached in memory for 60fps Canvas drawing with zero DB queries during scroll.
 */
object MushafDb {
    private const val DB_NAME = "mushaf_rules.sqlite"
    private const val EXTERNAL_BACKUP_PATH = "/storage/emulated/0/QuranHW/mushaf_rules_backup.sqlite"
    private var db: SQLiteDatabase? = null

    // Fast in-memory cache keyed by "$riwaya:$baseGid:$markGid:$flags"
    private val glyphRulesCache = HashMap<String, GlyphRule>()

    private fun ruleKey(riwaya: String, baseGid: Int, markGid: Int, flags: Int): String =
        "$riwaya:$baseGid:$markGid:$flags"

    fun init(context: Context) {
        if (db != null) return
        val dbFile = context.getDatabasePath(DB_NAME)
        dbFile.parentFile?.mkdirs()
        if (!dbFile.exists()) {
            // Auto-restore from external QuranHW backup if the user previously uninstalled & reinstalled
            val extBackup = File(EXTERNAL_BACKUP_PATH)
            val restored = try {
                if (extBackup.exists() && extBackup.length() > 1024) {
                    extBackup.inputStream().use { input ->
                        dbFile.outputStream().use { output -> input.copyTo(output) }
                    }
                    true
                } else {
                    false
                }
            } catch (_: Exception) {
                false
            }
            if (!restored) {
                try {
                    context.assets.open(DB_NAME).use { input ->
                        dbFile.outputStream().use { output -> input.copyTo(output) }
                    }
                } catch (_: Exception) {
                    return
                }
            }
        }
        try {
            db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE)
            ensureWordOverrideJsonTable()
            // If local DB is still empty (e.g. app was opened before copying the backup file),
            // auto-restore from /storage/emulated/0/QuranHW/mushaf_rules_backup.sqlite!
            if (getWordOverrideCount() == 0 && getGlyphRuleCount() == 0) {
                val extBackup = File(EXTERNAL_BACKUP_PATH)
                if (extBackup.exists() && extBackup.length() > 1024) {
                    restoreFromExternal(context)
                    return
                }
            }
            reloadGlyphRules()
        } catch (_: Exception) {
        }
    }

    /** Restore /storage/emulated/0/QuranHW/mushaf_rules_backup.sqlite into the app's active DB.
     *  Returns the count of word overrides restored, or -1 if missing/failed. */
    fun restoreFromExternal(context: Context): Int {
        val extBackup = File(EXTERNAL_BACKUP_PATH)
        if (!extBackup.exists() || extBackup.length() <= 1024) return -1
        return synchronized(backupLock) {
            try {
                db?.close()
                db = null
                val dbFile = context.getDatabasePath(DB_NAME)
                dbFile.parentFile?.mkdirs()
                extBackup.inputStream().use { input ->
                    dbFile.outputStream().use { output -> input.copyTo(output) }
                }
                db = SQLiteDatabase.openDatabase(dbFile.path, null, SQLiteDatabase.OPEN_READWRITE)
                ensureWordOverrideJsonTable()
                reloadGlyphRules()
                getWordOverrideCount()
            } catch (_: Exception) {
                -1
            }
        }
    }

    private fun ensureWordOverrideJsonTable() {
        val database = db ?: return
        database.execSQL(
            "CREATE TABLE IF NOT EXISTS word_override_json (" +
                "k TEXT PRIMARY KEY, " +
                "v TEXT NOT NULL" +
                ")"
        )
    }

    private val backupLock = Any()
    private val backupExecutor = java.util.concurrent.Executors.newSingleThreadExecutor()

    fun saveWordOverrideJson(context: Context, key: String, json: String, backup: Boolean = true) {
        val database = db ?: return
        val cv = ContentValues().apply {
            put("k", key)
            put("v", json)
        }
        database.insertWithOnConflict("word_override_json", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        if (backup) scheduleBackgroundBackup(context)
    }

    /** Fast atomic batch save inside a single SQLite transaction (1000 rows in ~8ms instead of 20s). */
    fun saveWordOverridesBatch(context: Context, entries: Map<String, String>) {
        val database = db ?: return
        if (entries.isEmpty()) return
        synchronized(backupLock) {
            database.beginTransaction()
            try {
                val stmt = database.compileStatement(
                    "INSERT OR REPLACE INTO word_override_json (k, v) VALUES (?, ?)"
                )
                try {
                    for ((k, v) in entries) {
                        stmt.clearBindings()
                        stmt.bindString(1, k)
                        stmt.bindString(2, v)
                        stmt.executeInsert()
                    }
                } finally {
                    stmt.close()
                }
                database.setTransactionSuccessful()
            } finally {
                database.endTransaction()
            }
        }
        scheduleBackgroundBackup(context)
    }

    fun deleteWordOverrideJson(context: Context, key: String) {
        val database = db ?: return
        synchronized(backupLock) {
            database.delete("word_override_json", "k=?", arrayOf(key))
        }
        scheduleBackgroundBackup(context)
    }

    fun scheduleBackgroundBackup(context: Context) {
        val appCtx = context.applicationContext
        backupExecutor.execute {
            exportDatabaseToExternal(appCtx)
        }
    }

    fun loadAllWordOverridesJson(): HashMap<String, String> {
        val out = HashMap<String, String>()
        val database = db ?: return out
        try {
            database.rawQuery("SELECT k, v FROM word_override_json", null).use { c ->
                while (c.moveToNext()) {
                    out[c.getString(0)] = c.getString(1)
                }
            }
        } catch (_: Exception) {
        }
        return out
    }

    fun getWordOverrideCount(): Int {
        val database = db ?: return 0
        return try {
            database.rawQuery("SELECT COUNT(*) FROM word_override_json", null).use { c ->
                if (c.moveToFirst()) c.getInt(0) else 0
            }
        } catch (_: Exception) {
            0
        }
    }

    private fun reloadGlyphRules() {
        glyphRulesCache.clear()
        val database = db ?: return
        database.rawQuery(
            "SELECT riwaya, base_gid, mark_gid, flags, dx, dy, scale, color_code FROM glyph_rules",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val riwaya = c.getString(0)
                val baseGid = c.getInt(1)
                val markGid = c.getInt(2)
                val flags = c.getInt(3)
                val dx = c.getInt(4)
                val dy = c.getInt(5)
                val scale = c.getFloat(6)
                val ccStr = c.getString(7) ?: ""
                val cc = if (ccStr.isNotEmpty()) ccStr[0] else '\u0000'
                glyphRulesCache[ruleKey(riwaya, baseGid, markGid, flags)] = GlyphRule(
                    riwaya, baseGid, markGid, flags, dx, dy, scale, cc
                )
            }
        }
    }

    /** Compute context bitmask for a mark on a base glyph:
     *  bit 0 (1): cluster carries a shadda (287/288)
     *  bit 1 (2): cluster carries a sukun (251)
     *  bit 2 (4): mark is followed by trailing alif (ا)
     */
    fun computeFlags(shaped: ShapedWord, word: String, baseCluster: Int, markCluster: Int): Int {
        var flags = 0
        for (g in shaped.glyphs) {
            if (g.layer == 1 && g.cluster >= baseCluster && g.cluster <= baseCluster + 4) {
                if (g.gid == 287 || g.gid == 288) flags = flags or 1
                if (g.gid == 251) flags = flags or 2
            }
        }
        if (markCluster + 1 < word.length && word[markCluster + 1] == 'ا') {
            flags = flags or 4
        }
        return flags
    }

    /** Zero-allocation-friendly lookup in the hot Canvas draw loop. */
    fun getGlyphRule(riwaya: String, baseGid: Int, markGid: Int, flags: Int): GlyphRule? {
        if (glyphRulesCache.isEmpty()) return null
        return glyphRulesCache[ruleKey(riwaya, baseGid, markGid, flags)]
            ?: glyphRulesCache[ruleKey(riwaya, baseGid, markGid, 0)]
    }

    fun getGlyphRuleCount(): Int = glyphRulesCache.size

    fun upsertGlyphRule(
        riwaya: String,
        baseGid: Int,
        markGid: Int,
        flags: Int,
        dx: Int,
        dy: Int,
        scale: Float = 1.0f,
        colorCode: String = "",
        note: String = ""
    ) {
        val database = db ?: return
        val cv = ContentValues().apply {
            put("riwaya", riwaya)
            put("base_gid", baseGid)
            put("mark_gid", markGid)
            put("flags", flags)
            put("dx", dx)
            put("dy", dy)
            put("scale", scale)
            put("color_code", colorCode)
            put("note", note)
        }
        database.insertWithOnConflict("glyph_rules", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
        val cc = if (colorCode.isNotEmpty()) colorCode[0] else '\u0000'
        glyphRulesCache[ruleKey(riwaya, baseGid, markGid, flags)] = GlyphRule(
            riwaya, baseGid, markGid, flags, dx, dy, scale, cc
        )
    }

    fun exportGlyphRulesJson(): String {
        val arr = JSONArray()
        for (r in glyphRulesCache.values) {
            arr.put(
                JSONObject()
                    .put("r", r.riwaya)
                    .put("b", r.baseGid)
                    .put("m", r.markGid)
                    .put("f", r.flags)
                    .put("dx", r.dx)
                    .put("dy", r.dy)
                    .put("s", r.scale.toDouble())
                    .put("c", if (r.colorCode != '\u0000') r.colorCode.toString() else "")
            )
        }
        return arr.toString()
    }

    /** Copy the writable SQLite DB to /storage/emulated/0/QuranHW/mushaf_rules_backup.sqlite for PC sync. */
    fun exportDatabaseToExternal(context: Context): String? {
        db ?: return null
        return synchronized(backupLock) {
            try {
                val src = context.getDatabasePath(DB_NAME)
                if (!src.exists()) return@synchronized null
                val dstDir = File("/storage/emulated/0/QuranHW")
                dstDir.mkdirs()
                val tmp = File(dstDir, "mushaf_rules_backup.sqlite.tmp")
                val dst = File(dstDir, "mushaf_rules_backup.sqlite")
                src.inputStream().use { inp -> tmp.outputStream().use { out -> inp.copyTo(out) } }
                if (!tmp.renameTo(dst)) {
                    tmp.copyTo(dst, overwrite = true)
                    tmp.delete()
                }
                dst.absolutePath
            } catch (_: Exception) {
                null
            }
        }
    }
}
