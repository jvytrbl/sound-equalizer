package com.bearinmind.equalizer314.state

/**
 * Easy mode's sound library: presets (built-in + yours) and the output devices you've used.
 *
 * Pure Kotlin (no Android types) so the rules are unit-tested:
 *  - each device remembers its preset and its volume boost; with [remember] off every device shares one;
 *  - choosing a preset only switches to it — nothing is ever overwritten by trying another sound;
 *  - moving a slider makes a draft: it plays at once but no preset changes until you save it
 *    (update the preset, or save a new one); a built-in can only be saved as a new preset;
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

    /** Unsaved slider changes on top of [baseId]. */
    class Draft(val baseId: String, var gains: FloatArray)

    /** Drafts by device key ([SHARED_KEY] when sounds are shared): each device keeps its own until saved or discarded. */
    val drafts: MutableMap<String, Draft> = mutableMapOf()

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
            // Strong low end that keeps voices clear: a little less Warmth, mids at Normal, a lift at Edge/Clarity.
            Preset("b5", "Clear bass", floatArrayOf(5f, 5f, 4f, -1f, 0f, 0f, 1f, 2f, 2f, 1f), builtIn = true),
        )

        /** Draft key used when sounds are shared (Remember per device off) or no device is known. */
        const val SHARED_KEY = "*"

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

    private val targetKey: String get() = target?.key ?: SHARED_KEY
    /** The draft being edited for the device playing now (only while it still sits on the same preset). */
    val activeDraft: Draft? get() = drafts[targetKey]?.takeIf { it.baseId == activePreset.id }
    val hasDraft: Boolean get() = activeDraft != null
    fun hasDraftFor(key: String): Boolean = drafts[key]?.let { d -> device(key)?.presetId == d.baseId } == true
    /** What plays: the draft when there is one, else the saved preset. */
    val activeGains: FloatArray get() = activeDraft?.gains ?: activePreset.gains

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
        drafts.remove(targetKey)
        val t = target
        if (t != null) t.presetId = id else globalPresetId = id
    }

    fun setBoost(percent: Int) {
        val p = percent.coerceIn(0, 100)
        val t = target
        if (t != null) t.boost = p else globalBoost = p
    }

    fun setDeviceBoost(key: String, percent: Int) { device(key)?.boost = percent.coerceIn(0, 100) }
    fun setDevicePreset(key: String, presetId: String) {
        val d = device(key) ?: return
        d.presetId = preset(presetId).id
        drafts.remove(key)
    }

    /**
     * Change the sound being edited. Nothing is saved: the change goes into a draft on top of
     * the active preset (dropped again if it ends up equal to the preset). Returns the draft gains.
     */
    fun editDraft(edit: (FloatArray) -> Unit): FloatArray {
        val base = activePreset
        val g = (activeDraft?.gains ?: base.gains).copyOf()
        edit(g)
        for (i in g.indices) g[i] = clampGain(g[i])
        if (g.contentEquals(base.gains)) drafts.remove(targetKey) else drafts[targetKey] = Draft(base.id, g)
        return g
    }

    /** Save the draft into its preset ("Update"). Built-ins can't be updated. */
    fun saveDraftToPreset(): Boolean {
        val d = activeDraft ?: return false
        val p = activePreset
        if (p.builtIn) return false
        p.gains = d.gains.copyOf()
        // Other devices' drafts on this preset no longer differ in the same way; keep them as they are.
        drafts.remove(targetKey)
        return true
    }

    fun discardDraft() { drafts.remove(targetKey) }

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
        if (useNow) selectPreset(p.id)   // also clears the draft it came from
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
        drafts.values.removeAll { it.baseId == id }
        return true
    }

    /** Exactly the devices in [keys] use [presetId]; ones taken off it go back to Normal. */
    fun assignDevices(presetId: String, keys: Set<String>) {
        val id = preset(presetId).id
        for (d in devices) {
            val before = d.presetId
            if (d.key in keys) d.presetId = id
            else if (d.presetId == id) d.presetId = NORMAL_ID
            if (d.presetId != before) drafts.remove(d.key)
        }
    }

    /** Deep copy for one-step Undo. */
    fun snapshot(): EasyModel = EasyModel(
        presets.map { Preset(it.id, it.name, it.gains.copyOf(), it.builtIn) }.toMutableList(),
        devices.map { Device(it.key, it.name, it.kind, it.presetId, it.boost, it.lastSeen) }.toMutableList(),
        remember, globalPresetId, globalBoost, currentKey,
    ).also { c -> drafts.forEach { (k, d) -> c.drafts[k] = Draft(d.baseId, d.gains.copyOf()) } }

    /** Put back a [snapshot] (the current device stays whatever is playing now). */
    fun restore(from: EasyModel) {
        val playing = currentKey
        presets.clear(); presets.addAll(from.snapshot().presets)
        devices.clear(); devices.addAll(from.snapshot().devices)
        drafts.clear(); drafts.putAll(from.snapshot().drafts)
        remember = from.remember; globalPresetId = from.globalPresetId; globalBoost = from.globalBoost
        currentKey = playing ?: from.currentKey
    }

    fun forgetDevice(key: String) {
        devices.removeAll { it.key == key }
        if (currentKey == key) currentKey = null
    }
}
