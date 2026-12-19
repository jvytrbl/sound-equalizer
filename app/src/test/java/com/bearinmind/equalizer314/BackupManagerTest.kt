package com.bearinmind.equalizer314

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class BackupManagerTest {

    private fun doc(settings: String, version: Int = 1) =
        """{"app":"Equalizer314","backupVersion":$version,"eq_settings":{$settings}}"""

    @Test fun validBackupParses() {
        val out = BackupManager.parseBackup(doc(
            """"powerOn":{"t":"b","v":true},"volumeBoostPercent":{"t":"i","v":40},
               "preampGain":{"t":"f","v":-1.5},"name":{"t":"s","v":"x"},"tags":{"t":"ss","v":["a","b"]}"""))
        assertNotNull(out)
        val s = out!!["eq_settings"]!!
        assertEquals(BackupManager.Value.B(true), s["powerOn"])
        assertEquals(BackupManager.Value.I(40), s["volumeBoostPercent"])
        assertEquals(BackupManager.Value.SS(setOf("a", "b")), s["tags"])
    }

    @Test fun rejectsNonBackups() {
        assertNull(BackupManager.parseBackup("not json"))
        assertNull(BackupManager.parseBackup("""{"hello":1}"""))
        assertNull(BackupManager.parseBackup(doc("", version = 99)))
    }

    @Test fun oneBadValueRejectsWholeFile() {
        assertNull(BackupManager.parseBackup(doc(""""a":{"t":"i","v":"text"}""")))
        assertNull(BackupManager.parseBackup(doc(""""a":{"t":"zz","v":1}""")))
        assertNull(BackupManager.parseBackup(doc(""""a":{"t":"i","v":99999999999}""")))
        assertNull(BackupManager.parseBackup(doc(""""a":{"t":"ss","v":[1,2]}""")))
        assertNull(BackupManager.parseBackup(doc(""""a":5""")))
    }

    @Test fun rejectsOversizedDocument() {
        val big = "x".repeat(BackupManager.MAX_BACKUP_BYTES)
        assertNull(BackupManager.parseBackup(doc(""""a":{"t":"s","v":"$big"}""")))
    }

    @Test fun dropsDeviceLocalKeys() {
        val out = BackupManager.parseBackup(doc(""""reverbExtraParamsSupported":{"t":"b","v":true}"""))!!
        assertNull(out["eq_settings"]!!["reverbExtraParamsSupported"])
    }
}
