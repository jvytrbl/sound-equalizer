package com.bearinmind.equalizer314.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryChipsTest {
    private val buds = BatteryChips.Device("AA:BB:CC:DD:EE:01", "SOUNDPEATS Air6 HS", 80)
    private val watch = BatteryChips.Device("AA:BB:CC:DD:EE:02", "Pixel Watch", 14)

    @Test fun listeningDeviceComesFirst() {
        val chips = BatteryChips.build(listOf(watch, buds), "aa:bb:cc:dd:ee:01")
        assertEquals(listOf("Air6 HS", "Pixel Watch"), chips.map { it.name })
        assertTrue(chips[0].current); assertFalse(chips[1].current)
    }

    @Test fun lowAtOrBelowFifteen() {
        val chips = BatteryChips.build(listOf(watch, buds.copy(level = 15), BatteryChips.Device("X", "Other", 16)), null)
        assertEquals(mapOf("Pixel Watch" to true, "Air6 HS" to true, "Other" to false), chips.associate { it.name to it.low })
    }

    @Test fun invalidOrNamelessDevicesAreSkipped() {
        val chips = BatteryChips.build(listOf(buds.copy(level = -1), watch.copy(level = 101), BatteryChips.Device("Z", " ", 50)), null)
        assertTrue(chips.isEmpty())
    }

    @Test fun duplicatesByAddressCollapse() {
        assertEquals(1, BatteryChips.build(listOf(buds, buds.copy(address = buds.address.lowercase())), null).size)
    }

    @Test fun collapsedTitleOnlyForListeningDevice() {
        assertEquals("Trblwave · Air6 HS 80%",
            BatteryChips.collapsedTitle("Trblwave", BatteryChips.build(listOf(buds, watch), buds.address)))
        assertNull(BatteryChips.collapsedTitle("Trblwave", BatteryChips.build(listOf(watch), buds.address)))
    }

    @Test fun addressFromRouteKey() {
        assertEquals("AA:BB:CC:DD:EE:01", BatteryChips.addressFromKey("BT:AA:BB:CC:DD:EE:01"))
        assertNull(BatteryChips.addressFromKey("USB:1234"))
        assertNull(BatteryChips.addressFromKey("BT:"))
        assertNull(BatteryChips.addressFromKey(null))
    }

    @Test fun shortNameDropsAllCapsBrand() {
        assertEquals("Air6 HS", BatteryChips.shortName("SOUNDPEATS Air6 HS"))
        assertEquals("Tune 510BT", BatteryChips.shortName("JBL Tune 510BT"))
        assertEquals("Pixel Watch", BatteryChips.shortName("Pixel Watch"))
        assertEquals("WH-1000XM4", BatteryChips.shortName("WH-1000XM4"))
        assertEquals("QC35 II", BatteryChips.shortName("QC35 II"))
        assertEquals("Buds2 Pro", BatteryChips.shortName("  Galaxy Buds2 Pro ".replace("Galaxy ", "")))
    }
}
