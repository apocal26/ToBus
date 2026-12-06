package com.tobus

import androidx.compose.runtime.snapshots.Snapshot
import com.tobus.data.model.AppLocale
import com.tobus.data.model.DebugLocaleMode
import com.tobus.data.model.tr
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression test for the cold-start Compose snapshot crash:
 * `IllegalStateException: Reading a state that was created after the snapshot was taken or in a snapshot that has not yet been applied`
 * which occurred when `AppLocale` held a lazily-initialized Compose `mutableStateOf` singleton.
 */
class AppLocaleSnapshotSafetyTest {

    @After
    fun tearDown() {
        AppLocale.setOverrideMode(DebugLocaleMode.AUTO)
    }

    @Test
    fun readingAppLocaleAcrossNestedAndConcurrentSnapshots_neverThrows() {
        val outerReadSnapshot = Snapshot.takeSnapshot()
        val unappliedMutableSnapshot = Snapshot.takeMutableSnapshot()
        try {
            unappliedMutableSnapshot.enter {
                AppLocale.setOverrideMode(DebugLocaleMode.ITALIAN)
                assertTrue(AppLocale.isItalian())
                assertEquals("Mappa", tr("Mappa", "Map"))
            }

            // Reading from an older read-only snapshot before unappliedMutableSnapshot is applied
            // must NEVER throw SnapshotKt.readError.
            outerReadSnapshot.enter {
                assertTrue(AppLocale.isItalian())
                assertEquals("Mappa", tr("Mappa", "Map"))
            }

            AppLocale.setOverrideMode(DebugLocaleMode.ENGLISH)
            outerReadSnapshot.enter {
                assertFalse(AppLocale.isItalian())
                assertEquals("Map", tr("Mappa", "Map"))
            }
        } finally {
            unappliedMutableSnapshot.dispose()
            outerReadSnapshot.dispose()
        }
    }

    @Test
    fun overrideModeFlowTracksChangesConsistently() {
        AppLocale.setOverrideMode(DebugLocaleMode.AUTO)
        assertEquals(DebugLocaleMode.AUTO, AppLocale.overrideModeFlow.value)
        assertEquals(null, AppLocale.getTestLocaleOverride())

        AppLocale.setOverrideMode(DebugLocaleMode.ENGLISH)
        assertEquals(DebugLocaleMode.ENGLISH, AppLocale.overrideModeFlow.value)
        assertEquals(false, AppLocale.getTestLocaleOverride())
        assertFalse(AppLocale.isItalian())

        AppLocale.setOverrideMode(DebugLocaleMode.ITALIAN)
        assertEquals(DebugLocaleMode.ITALIAN, AppLocale.overrideModeFlow.value)
        assertEquals(true, AppLocale.getTestLocaleOverride())
        assertTrue(AppLocale.isItalian())
    }
}
