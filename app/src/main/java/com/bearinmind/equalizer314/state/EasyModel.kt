package com.bearinmind.equalizer314.state

/**
 * Easy mode's sound library: presets (built-in + yours) and the output devices you've used.
 *
 * Pure Kotlin (no Android types) so the rules are unit-tested:
 *  - each device remembers its preset and its volume boost; with [remember] off every device shares one;
 *  - choosing a preset only switches to it — nothing is ever overwritten by trying another sound;
 *  - editing a built-in preset first makes your own copy ("Bass boost (mine)"), the original stays;
 *  - one preset can be used by any number of devices.
 * [EasyStore] saves and loads it.
 */
class EasyModel(
    val presets: MutableList<Preset> = BUILT_INS.map { it.copy(gains = it.gains.copyOf()) }.toMutableList(),
    val devices: MutableList<Device> = mutableListOf(),
    var remember: Boolean = true,
    /** Preset and boost used when [remember] is off, or before any device is known. */
    var globalPresetId: String = NORMAL_ID,
    var globalBoost: Int = 0,
    var currentKey: String? = null,
) {
    class Preset(val id: String, var name: String, var gains: FloatArray, val builtIn: Boolean = false) {
        fun copy(gains: FloatArray = this.gains) = Preset(id, name, gains, builtIn)
    }

    class Device(
        val key: String, var name: String, val kind: Kind,
        var presetId: String, var boost: Int, var lastSeen: Long,
    )

    enum class Kind { BLUETOOTH, USB, WIRED, SPEAKER, OTHER }

    companion object {
        const val BANDS = 10
        const val NORMAL_ID = "b0"
        val BUILT_INS = listOf(
            Preset(NORMAL_ID, "Normal", FloatArray(BANDS), builtIn = true),
            Preset("b1", "Bass boost", floatArrayOf(6f, 6f, 5f, 3f, 1f, 0f, 0f, 0f, 0f, 0f), builtIn = true),
            Preset("b2", "Clear vocals", floatArrayOf(-2f, -2f, -1f, 0f, 1f, 3f, 4f, 3f, 1f, 0f), builtIn = true),
            Preset("b3", "Bright", floatArrayOf(0f, 0f, 0f, 0f, 0f, 1f, 2f, 4f, 5f, 6f), builtIn = true),
            Preset("b4", "Podcast / Voice", floatArrayOf(-6f, -4f, -2f, 0f, 2f, 4f, 4f, 2f, 0f, -2f), builtIn = true),
        )

        /** Device kind from the routing key's prefix (see DeviceIdentity.keyOf). */
        fun kindOf(key: String): Kind = when {
            key.startsWith("BT") -> Kind.BLUETOOTH
            key.startsWith("USB") -> Kind.USB
            key.startsWith("WIRED") -> Kind.WIRED
            key.startsWith("SPEAKER") -> Kind.SPEAKER
            else -> Kind.OTHER
        }

        fun clampGain(g: Float) = g.coerceIn(-12f, 12f)
    }

    private var idSeq = 0L
    private fun newId(): String = "u" + System.currentTimeMillis().toString(36) + (idSeq++).toString(36)

    fun preset(id: String?): Preset = presets.firstOrNull { it.id == id } ?: presets.first { it.id == NORMAL_ID }
    fun device(key: String?): Device? = devices.firstOrNull { it.key == key }
    val currentDevice: Device? get() = device(currentKey)
    val customPresets: List<Preset> get() = presets.filter { !it.builtIn }
    val builtInPresets: List<Preset> get() = presets.filter { it.builtIn }

    /** The device whose own sound is in use right now, or null when sounds are shared. */
    private val target: Device? get() = if (remember) currentDevice else null

    val activePreset: Preset get() = preset(target?.presetId ?: globalPresetId)
    val activeBoost: Int get() = target?.boost ?: globalBoost

    /** Devices using [presetId] (by their own choice). */
    fun devicesUsing(presetId: String): List<Device> = devices.filter { it.presetId == presetId }

    /** A device became the output. New ones start with what was playing, then go their own way. */
    fun routeTo(key: String, name: String, now: Long): Device {
        val startPreset = activePreset.id
        val startBoost = activeBoost
        val d = device(key)?.also { if (name.isNotBlank()) it.name = name; it.lastSeen = now }
            ?: Device(key, name.ifBlank { key }, kindOf(key), startPreset, startBoost, now).also { devices.add(it) }
        currentKey = key
        return d
    }

    /** Switch the active device (or the shared sound) to [presetId]. Never changes any preset. */
    fun selectPreset(presetId: String) {
        val id = preset(presetId).id
        val t = target
        if (t != null) t.presetId = id else globalPresetId = id
    }

    fun setBoost(percent: Int) {
        val p = percent.coerceIn(0, 100)
        val t = target
        if (t != null) t.boost = p else globalBoost = p
    }

    fun setDeviceBoost(key: String, percent: Int) { device(key)?.boost = percent.coerceIn(0, 100) }
    fun setDevicePreset(key: String, presetId: String) { device(key)?.presetId = preset(presetId).id }

    /**
     * Edit the active sound. A built-in preset is copied to "<name> (mine)" first and the
     * active device switches to the copy, so the built-in stays as it was. Returns the edited preset.
     */
    fun editActive(edit: (FloatArray) -> Unit): Preset {
        var p = activePreset
        if (p.builtIn) {
            p = Preset(newId(), uniqueName("${p.name} (mine)"), p.gains.copyOf())
            presets.add(p)
            selectPreset(p.id)
        }
        val g = p.gains.copyOf()
        edit(g)
        for (i in g.indices) g[i] = clampGain(g[i])
        p.gains = g
        return p
    }

    /** Why [name] can't be used for a preset (null when it can). [exceptId]: the preset being renamed. */
    fun nameProblem(name: String, exceptId: String? = null): NameProblem? {
        val n = name.trim()
        if (n.isEmpty()) return NameProblem.EMPTY
        if (presets.any { it.id != exceptId && it.name.equals(n, ignoreCase = true) }) return NameProblem.TAKEN
        return null
    }

    enum class NameProblem { EMPTY, TAKEN }

    fun uniqueName(base: String): String {
        if (nameProblem(base) == null) return base.trim()
        var i = 2
        while (nameProblem("$base $i") != null) i++
        return "$base $i"
    }

    /** "My sound 3" — the next free default name. */
    fun suggestName(prefix: String): String = uniqueName("$prefix ${customPresets.size + 1}")

    /** Save [gains] as a new preset named [name]; with [useNow] the active device switches to it. */
    fun addPreset(name: String, gains: FloatArray, useNow: Boolean): Preset? {
        if (nameProblem(name) != null) return null
        val p = Preset(newId(), name.trim(), FloatArray(BANDS) { clampGain(gains.getOrElse(it) { 0f }) })
        presets.add(p)
        if (useNow) selectPreset(p.id)
        return p
    }

    fun renamePreset(id: String, name: String): Boolean {
        val p = presets.firstOrNull { it.id == id && !it.builtIn } ?: return false
        if (nameProblem(name, exceptId = id) != null) return false
        p.name = name.trim()
        return true
    }

    /** Delete one of your presets; anything using it goes back to Normal. */
    fun deletePreset(id: String): Boolean {
        val p = presets.firstOrNull { it.id == id && !it.builtIn } ?: return false
        presets.remove(p)
        devices.filter { it.presetId == id }.forEach { it.presetId = NORMAL_ID }
        if (globalPresetId == id) globalPresetId = NORMAL_ID
        return true
    }

    /** Exactly the devices in [keys] use [presetId]; ones taken off it go back to Normal. */
    fun assignDevices(presetId: String, keys: Set<String>) {
        val id = preset(presetId).id
        for (d in devices) {
            if (d.key in keys) d.presetId = id
            else if (d.presetId == id) d.presetId = NORMAL_ID
        }
    }

    /** Deep copy for one-step Undo. */
    fun snapshot(): EasyModel = EasyModel(
        presets.map { Preset(it.id, it.name, it.gains.copyOf(), it.builtIn) }.toMutableList(),
        devices.map { Device(it.key, it.name, it.kind, it.presetId, it.boost, it.lastSeen) }.toMutableList(),
        remember, globalPresetId, globalBoost, currentKey,
    )

    /** Put back a [snapshot] (the current device stays whatever is playing now). */
    fun restore(from: EasyModel) {
        val playing = currentKey
        presets.clear(); presets.addAll(from.snapshot().presets)
        devices.clear(); devices.addAll(from.snapshot().devices)
        remember = from.remember; globalPresetId = from.globalPresetId; globalBoost = from.globalBoost
        currentKey = playing ?: from.currentKey
    }

    fun forgetDevice(key: String) {
        devices.removeAll { it.key == key }
        if (currentKey == key) currentKey = null
    }
}
