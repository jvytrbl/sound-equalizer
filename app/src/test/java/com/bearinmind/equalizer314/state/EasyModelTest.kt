package com.bearinmind.equalizer314.state

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EasyModelTest {

    private fun model(): EasyModel = EasyModel().apply {
        val mine = addPreset("My Bass", floatArrayOf(6f, 6f, 5f, 3f, 1f, 0f, 0f, 1f, 2f, 2f), useNow = false)!!
        routeTo("BT:AA", "Soundpeats Air6 HS", 1L)
        selectPreset(mine.id)
        setBoost(60)
    }

    @Test
    fun newDeviceStartsWithWhatWasPlayingThenKeepsItsOwnSound() {
        val m = model()
        val buds = m.activePreset
        m.routeTo("SPEAKER:", "Phone speaker", 2L)
        assertEquals(buds.id, m.activePreset.id)
        assertEquals(60, m.activeBoost)
        m.selectPreset("b3"); m.setBoost(0)
        m.routeTo("BT:AA", "Soundpeats Air6 HS", 3L)
        assertEquals(buds.id, m.activePreset.id)
        assertEquals(60, m.activeBoost)
    }

    @Test
    fun tryingABuiltInNeverChangesYourPreset() {
        val m = model()
        val mine = m.activePreset
        val before = mine.gains.copyOf()
        m.selectPreset("b1")
        m.selectPreset(mine.id)
        assertArrayEquals(before, m.preset(mine.id).gains, 0f)
    }

    @Test
    fun editingABuiltInMakesYourOwnCopy() {
        val m = model()
        m.selectPreset("b1")
        val edited = m.editActive { it[0] = 2f }
        assertFalse(edited.builtIn)
        assertEquals("Bass boost (mine)", edited.name)
        assertEquals(edited.id, m.activePreset.id)
        assertEquals(6f, m.preset("b1").gains[0], 0f)
        assertEquals(2f, edited.gains[0], 0f)
        // A second edit changes the copy, not yet another copy.
        val again = m.editActive { it[1] = 1f }
        assertEquals(edited.id, again.id)
    }

    @Test
    fun gainsStayInRange() {
        val m = model()
        val p = m.editActive { it[0] = 40f; it[1] = -40f }
        assertEquals(12f, p.gains[0], 0f)
        assertEquals(-12f, p.gains[1], 0f)
    }

    @Test
    fun onePresetCanServeManyDevicesAndUntickedOnesGoBackToNormal() {
        val m = model()
        val mine = m.activePreset.id
        m.routeTo("USB:DAC", "USB-C DAC", 2L)
        m.routeTo("SPEAKER:", "Phone speaker", 3L)
        m.assignDevices(mine, setOf("BT:AA", "USB:DAC"))
        assertEquals(setOf("BT:AA", "USB:DAC"), m.devicesUsing(mine).map { it.key }.toSet())
        assertEquals(EasyModel.NORMAL_ID, m.device("SPEAKER:")!!.presetId)
        m.assignDevices(mine, setOf("BT:AA"))
        assertEquals(EasyModel.NORMAL_ID, m.device("USB:DAC")!!.presetId)
    }

    @Test
    fun namesMustBeFilledAndUniqueIgnoringCase() {
        val m = model()
        assertEquals(EasyModel.NameProblem.EMPTY, m.nameProblem("  "))
        assertEquals(EasyModel.NameProblem.TAKEN, m.nameProblem("my bass"))
        assertNull(m.nameProblem("Night"))
        assertNull(m.addPreset("MY BASS", FloatArray(10), useNow = false))
        assertTrue(m.renamePreset(m.activePreset.id, "My Bass"))   // its own name is fine
        assertEquals("My sound 2", m.suggestName("My sound"))
    }

    @Test
    fun deletingAPresetSendsItsDevicesToNormal() {
        val m = model()
        val mine = m.activePreset.id
        assertTrue(m.deletePreset(mine))
        assertEquals(EasyModel.NORMAL_ID, m.activePreset.id)
        assertFalse(m.deletePreset("b1"))
    }

    @Test
    fun sharedModeUsesOneSoundForEveryDevice() {
        val m = model()
        m.remember = false
        m.selectPreset("b2"); m.setBoost(30)
        m.routeTo("USB:DAC", "USB-C DAC", 2L)
        assertEquals("b2", m.activePreset.id)
        assertEquals(30, m.activeBoost)
    }

    @Test
    fun undoSnapshotRestoresPresetsAndAssignments() {
        val m = model()
        val snap = m.snapshot()
        m.editActive { it.fill(0f) }
        m.setBoost(0)
        m.restore(snap)
        assertEquals(6f, m.activePreset.gains[0], 0f)
        assertEquals(60, m.activeBoost)
    }
}
