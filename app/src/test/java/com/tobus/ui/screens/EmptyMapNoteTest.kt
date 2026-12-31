package com.tobus.ui.screens

import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.settings.UserWidgetSettings
import com.tobus.ui.map.emptyMapNeedsNote
import com.tobus.ui.state.ToBusUiState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmptyMapNoteTest {
    private fun note(line: String, mode: DataSourceMode = DataSourceMode.AUTO) = emptyMapNeedsNote(
        ToBusUiState(settings = UserWidgetSettings(selectedLine = line, dataSourceMode = mode), isLoadingFeed = false),
        focusedDirectionFilter = null,
    )

    /** Line 68+ late in the evening: the pill said "Nessun mezzo", and a second pill above it said the same. */
    @Test
    fun aLineWithoutVehiclesIsSaidOnce() = assertFalse(note("68+"))

    @Test
    fun theNoteStaysWhereItAddsSomething() {
        assertTrue("never tracked live", note("METRO"))
        assertTrue("source chosen by hand, with the button to leave it", note("68+", DataSourceMode.MATO_LIVE))
    }
}
