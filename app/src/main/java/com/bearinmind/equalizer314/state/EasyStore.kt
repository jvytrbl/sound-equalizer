package com.bearinmind.equalizer314.state

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Saves [EasyModel] in the "easy_mode" preferences (included in backups) and hands the active
 * sound to the audio engine: the 10 slider gains go to Simple mode's gains and the boost to
 * the volume-boost setting, which EqService watches and applies to every live effect.
 */
class EasyStore(context: Context) {
    private val app = context.applicationContext
    private val prefs = app.getSharedPreferences("easy_mode", Context.MODE_PRIVATE)

    fun load(): EasyModel {
        val m = EasyModel()
        runCatching {
            prefs.getString("presets", null)?.let { s ->
                val arr = JSONArray(s)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val g = o.getJSONArray("gains")
                    m.presets.add(EasyModel.Preset(o.getString("id"), o.getString("name"),
                        FloatArray(EasyModel.BANDS) { k -> if (k < g.length()) g.getDouble(k).toFloat() else 0f }))
                }
            }
        }
        runCatching {
            prefs.getString("devices", null)?.let { s ->
                val arr = JSONArray(s)
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    val key = o.getString("key")
                    m.devices.add(EasyModel.Device(key, o.optString("name", key), EasyModel.kindOf(key),
                        o.optString("preset", EasyModel.NORMAL_ID), o.optInt("boost", 0), o.optLong("seen", 0L)))
                }
            }
        }
        m.remember = prefs.getBoolean("remember", true)
        m.globalPresetId = prefs.getString("globalPreset", EasyModel.NORMAL_ID) ?: EasyModel.NORMAL_ID
        m.globalBoost = prefs.getInt("globalBoost", 0)
        m.currentKey = prefs.getString("current", null)
        return m
    }

    fun save(m: EasyModel) {
        val presets = JSONArray()
        for (p in m.customPresets) presets.put(JSONObject().apply {
            put("id", p.id); put("name", p.name)
            put("gains", JSONArray().apply { p.gains.forEach { put(it.toDouble()) } })
        })
        val devices = JSONArray()
        for (d in m.devices) devices.put(JSONObject().apply {
            put("key", d.key); put("name", d.name); put("preset", d.presetId); put("boost", d.boost); put("seen", d.lastSeen)
        })
        prefs.edit()
            .putString("presets", presets.toString())
            .putString("devices", devices.toString())
            .putBoolean("remember", m.remember)
            .putString("globalPreset", m.globalPresetId)
            .putInt("globalBoost", m.globalBoost)
            .putString("current", m.currentKey)
            .commit()
    }

    /**
     * First run of the new Easy mode: whatever the sliders held becomes "My sound" (so nothing the
     * person tuned is lost) and the old single volume boost becomes the shared starting boost.
     */
    fun migrateIfNeeded(eqPrefs: EqPreferencesManager) {
        if (prefs.getBoolean("migrated", false)) return
        val m = load()
        val gains = runCatching { eqPrefs.getSimpleEqGains() }.getOrNull()
        if (gains != null && gains.any { it != 0f } && m.customPresets.isEmpty()) {
            m.addPreset("My sound", gains, useNow = false)?.let { m.globalPresetId = it.id }
        }
        m.globalBoost = eqPrefs.getVolumeBoostPercent()
        // The preamp has no control in Easy mode; a leftover negative one would only make everything quieter.
        if (eqPrefs.getPreampGain() < 0f) eqPrefs.savePreampGain(0f)
        save(m)
        prefs.edit().putBoolean("migrated", true).commit()
    }

    /** Write the model's active sound + boost where the engine reads them. Returns true when the gains changed. */
    fun applyToEngine(m: EasyModel, eqPrefs: EqPreferencesManager): Boolean {
        val gains = m.activePreset.gains
        val old = runCatching { eqPrefs.getSimpleEqGains() }.getOrNull()
        val changed = old == null || !old.contentEquals(gains)
        if (changed) eqPrefs.saveSimpleEqGains(gains)
        if (eqPrefs.getVolumeBoostPercent() != m.activeBoost) eqPrefs.saveVolumeBoostPercent(m.activeBoost)
        return changed
    }

    companion object {
        /** Broadcast (package-only) after the service switched the sound for a newly routed device. */
        const val ACTION_EASY_CHANGED = "com.jvytrbl.trblwave.EASY_CHANGED"
    }
}
