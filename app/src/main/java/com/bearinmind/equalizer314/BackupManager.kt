package com.bearinmind.equalizer314

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Whole-app backup/restore: every prefs file in [PREF_FILES] round-trips through one JSON with per-value type tags. */
object BackupManager {
    const val BACKUP_VERSION = 1
    private val PREF_FILES = listOf(
        "eq_settings",      // app state, simple/advanced settings, theme, etc.
        "custom_presets",   // the shared custom-preset pool
        "device_bindings",  // per-output-device preset bindings
        "app_bindings",     // per-app session bindings
        "easy_mode",        // Trblwave Easy mode: presets, devices and their sound + boost
    )
    // Probed from the running device's audio engine — never carry it to another phone in a backup.
    private val DEVICE_LOCAL_KEYS = setOf("reverbExtraParamsSupported")

    fun exportAll(context: Context): String {
        val root = JSONObject()
        root.put("app", "Equalizer314")
        root.put("backupVersion", BACKUP_VERSION)
        for (file in PREF_FILES) {
            val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            val fileObj = JSONObject()
            for ((key, value) in prefs.all) {
                if (key in DEVICE_LOCAL_KEYS) continue
                val entry = JSONObject()
                when (value) {
                    is String -> { entry.put("t", "s"); entry.put("v", value) }
                    is Boolean -> { entry.put("t", "b"); entry.put("v", value) }
                    is Int -> { entry.put("t", "i"); entry.put("v", value) }
                    is Float -> { entry.put("t", "f"); entry.put("v", value.toDouble()) }
                    is Long -> { entry.put("t", "l"); entry.put("v", value) }
                    is Set<*> -> {
                        entry.put("t", "ss")
                        val arr = JSONArray()
                        value.forEach { arr.put(it.toString()) }
                        entry.put("v", arr)
                    }
                    else -> continue
                }
                fileObj.put(key, entry)
            }
            root.put(file, fileObj)
        }
        return root.toString(2)
    }

    /** Back to a fresh install's settings (issue #156): every settings file is cleared, the preset pool is kept. */
    fun resetSettings(context: Context) {
        for (file in PREF_FILES) {
            if (file == "custom_presets") continue
            val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            // One-time upgrade passes already ran; clearing their flags would make a reset look like an old install (auto gain on).
            for (key in prefs.all.keys) if (key !in MIGRATION_FLAGS) editor.remove(key)
            editor.commit()
        }
    }
    private val MIGRATION_FLAGS = setOf("autoGainDefaultMigrated", "sessionPowerMigrated", "tableFillersStripped")

    // ---- restore -------------------------------------------------------

    /** Largest backup file accepted (a real one is tens of KB). */
    const val MAX_BACKUP_BYTES = 2 * 1024 * 1024
    private const val MAX_KEYS_PER_FILE = 2000
    private const val MAX_KEY_CHARS = 200
    private const val MAX_STRING_CHARS = 512 * 1024
    private const val MAX_SET_ITEMS = 1000
    /** Safety copy of the settings taken right before a restore. */
    const val PRE_RESTORE_FILE = "pre_restore_backup.json"

    /** One validated value, ready to write. */
    internal sealed class Value {
        data class S(val v: String) : Value()
        data class B(val v: Boolean) : Value()
        data class I(val v: Int) : Value()
        data class F(val v: Float) : Value()
        data class L(val v: Long) : Value()
        data class SS(val v: Set<String>) : Value()
    }

    /**
     * Parse and check a backup without touching any settings. Returns the
     * values to write per prefs file, or null when the document is not a
     * valid backup. Pure (no Android calls), so it is unit-tested.
     */
    internal fun parseBackup(json: String): Map<String, Map<String, Value>>? {
        if (json.length > MAX_BACKUP_BYTES) return null
        val root = try { JSONObject(json) } catch (_: Exception) { return null }
        // A real backup always carries the settings or the preset pool — rejects arbitrary JSON.
        if (!root.has("eq_settings") && !root.has("custom_presets")) return null
        val version = root.optInt("backupVersion", BACKUP_VERSION)
        if (version < 1 || version > BACKUP_VERSION) return null

        val out = LinkedHashMap<String, Map<String, Value>>()
        for (file in PREF_FILES) {
            if (!root.has(file)) continue
            val fileObj = root.optJSONObject(file) ?: return null
            if (fileObj.length() > MAX_KEYS_PER_FILE) return null
            val values = LinkedHashMap<String, Value>()
            val keys = fileObj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (key.isEmpty() || key.length > MAX_KEY_CHARS) return null
                if (key in DEVICE_LOCAL_KEYS) continue
                val entry = fileObj.optJSONObject(key) ?: return null
                val raw = entry.opt("v") ?: return null
                val value: Value = when (entry.optString("t")) {
                    "s" -> (raw as? String)?.takeIf { it.length <= MAX_STRING_CHARS }?.let { Value.S(it) }
                    "b" -> (raw as? Boolean)?.let { Value.B(it) }
                    "i" -> (raw as? Number)?.toLong()
                        ?.takeIf { it in Int.MIN_VALUE..Int.MAX_VALUE }?.let { Value.I(it.toInt()) }
                    "f" -> (raw as? Number)?.toDouble()
                        ?.takeIf { !it.isNaN() && !it.isInfinite() && Math.abs(it) <= Float.MAX_VALUE }
                        ?.let { Value.F(it.toFloat()) }
                    "l" -> (raw as? Number)?.toLong()?.let { Value.L(it) }
                    "ss" -> (raw as? JSONArray)?.takeIf { it.length() <= MAX_SET_ITEMS }?.let { arr ->
                        val set = HashSet<String>()
                        for (k in 0 until arr.length()) {
                            val item = arr.opt(k) as? String ?: return null
                            if (item.length > MAX_STRING_CHARS) return null
                            set.add(item)
                        }
                        Value.SS(set)
                    }
                    else -> null
                } ?: return null
                values[key] = value
            }
            out[file] = values
        }
        return out
    }

    /** True when the document was a valid backup and got applied; the caller reloads UI/state afterwards. */
    fun importAll(context: Context, json: String): Boolean {
        // 1) Validate everything first: a bad file changes nothing.
        val parsed = parseBackup(json) ?: return false

        // 2) Keep a safety copy of the current settings (restorable by hand).
        try {
            context.openFileOutput(PRE_RESTORE_FILE, Context.MODE_PRIVATE).use {
                it.write(exportAll(context).toByteArray())
            }
        } catch (_: Exception) { /* best effort */ }

        // 3) Write. A key whose type differs from what this build stores is
        //    skipped, so a crafted file can't make a later read crash.
        for ((file, values) in parsed) {
            val prefs = context.getSharedPreferences(file, Context.MODE_PRIVATE)
            val current = prefs.all
            val editor = prefs.edit()
            editor.clear()
            for ((key, value) in values) {
                val existing = current[key]
                if (existing != null && !sameType(existing, value)) continue
                when (value) {
                    is Value.S -> editor.putString(key, value.v)
                    is Value.B -> editor.putBoolean(key, value.v)
                    is Value.I -> editor.putInt(key, value.v)
                    is Value.F -> editor.putFloat(key, value.v)
                    is Value.L -> editor.putLong(key, value.v)
                    is Value.SS -> editor.putStringSet(key, value.v)
                }
            }
            // Keep this phone's probed values even though the backup omitted them.
            for (k in DEVICE_LOCAL_KEYS) when (val v = current[k]) {
                is Boolean -> editor.putBoolean(k, v)
                is String -> editor.putString(k, v)
                is Int -> editor.putInt(k, v)
                else -> {}
            }
            editor.commit()
        }
        // Old backups carry values the current build never writes itself — clamp them to the slider ranges.
        com.bearinmind.equalizer314.state.EqPreferencesManager(context).sanitizeDspSettings()
        return true
    }

    private fun sameType(existing: Any, v: Value): Boolean = when (v) {
        is Value.S -> existing is String
        is Value.B -> existing is Boolean
        is Value.I -> existing is Int
        is Value.F -> existing is Float
        is Value.L -> existing is Long
        is Value.SS -> existing is Set<*>
    }

    /** Read a picked file, refusing anything over [MAX_BACKUP_BYTES]. */
    fun readLimited(input: java.io.InputStream): String? {
        val buf = java.io.ByteArrayOutputStream()
        val chunk = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(chunk)
            if (n < 0) break
            total += n
            if (total > MAX_BACKUP_BYTES) return null
            buf.write(chunk, 0, n)
        }
        return buf.toString("UTF-8")
    }
}
