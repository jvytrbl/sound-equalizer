package com.bearinmind.equalizer314.audio

/**
 * Decides what the notification shows for Bluetooth battery levels: one chip
 * per connected device that reports a level, the device you're listening on
 * first, and a short title for the collapsed notification.
 *
 * Pure logic (no Android calls), so it is unit-tested.
 */
object BatteryChips {
    /** At or below this the chip turns red. */
    const val LOW_PERCENT = 15

    data class Device(val address: String, val name: String, val level: Int)
    data class Chip(val name: String, val level: Int, val current: Boolean, val low: Boolean)

    /** Chips for devices with a valid level (0..100): current first, then by name. */
    fun build(devices: Collection<Device>, currentAddress: String?): List<Chip> =
        devices.filter { it.level in 0..100 && it.name.isNotBlank() }
            .distinctBy { it.address.uppercase() }
            .sortedWith(compareByDescending<Device> { it.address.equals(currentAddress, ignoreCase = true) }
                .thenBy { it.name.lowercase() })
            .map { Chip(shortName(it.name), it.level, it.address.equals(currentAddress, ignoreCase = true), it.level <= LOW_PERCENT) }

    /**
     * Drops a leading all-caps brand when more words follow, so the model fits a chip:
     * "SOUNDPEATS Air6 HS" -> "Air6 HS", "JBL Tune 510BT" -> "Tune 510BT"; "Pixel Watch" stays.
     */
    fun shortName(name: String): String {
        val words = name.trim().split(Regex("\\s+"))
        if (words.size < 2) return name.trim()
        val first = words[0]
        val isBrand = first.length >= 2 && first.any { it.isLetter() } &&
            first.all { it.isUpperCase() || !it.isLetter() } && first.none { it.isDigit() }
        return if (isBrand) words.drop(1).joinToString(" ") else name.trim()
    }

    /** "Trblwave · Air6 HS 80%" when the device you're listening on reports battery, else null. */
    fun collapsedTitle(appName: String, chips: List<Chip>): String? =
        chips.firstOrNull { it.current }?.let { "$appName · ${it.name} ${it.level}%" }

    /** Bluetooth address from a route key like "BT:AA:BB:CC:DD:EE:FF", else null. */
    fun addressFromKey(key: String?): String? =
        key?.takeIf { it.startsWith("BT:") }?.removePrefix("BT:")?.takeIf { it.isNotBlank() }
}
