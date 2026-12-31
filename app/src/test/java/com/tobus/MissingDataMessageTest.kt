package com.tobus

import com.tobus.core.AppLocale
import com.tobus.data.model.settings.DataSourceMode
import com.tobus.data.model.transit.DataSourceStatus
import com.tobus.ui.state.ToBusUiState
import com.tobus.ui.state.liveDataErrorMessage
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MissingDataMessageTest {
    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun restore() = AppLocale.setTestLocaleOverride(null)

    private fun state(isGttOnline: Boolean, isBusOneOnline: Boolean, mode: DataSourceMode = DataSourceMode.AUTO, error: String? = null) =
        ToBusUiState(isLoadingFeed = false, errorMessage = error).let {
            it.copy(
                settings = it.settings.copy(selectedLine = "9", dataSourceMode = mode),
                sourceStatuses = listOf(
                    DataSourceStatus("gtt_official", "GTT", isGttOnline, 100L, 0, ""),
                    DataSourceStatus("busone_proxy", "BusOne", isBusOneOnline, 100L, 0, ""),
                    DataSourceStatus("mato_live", "MaTO", true, 100L, 0, ""),
                ),
            )
        }

    @Test
    fun `connection is blamed only when the phone is offline`() {
        assertFalse(liveDataErrorMessage(isDeviceOnline = true).contains("connessione"))
        assertTrue(liveDataErrorMessage(isDeviceOnline = false).contains("Controlla la connessione"))
    }

    @Test
    fun `a line without vehicles says why when only MaTO answers`() {
        assertNotNull(state(isGttOnline = false, isBusOneOnline = false).mapErrorMessage)
        assertNull("one official source is enough", state(isGttOnline = false, isBusOneOnline = true).mapErrorMessage)
        assertNull("MaTO chosen by hand", state(false, false, DataSourceMode.MATO_LIVE).mapErrorMessage)
        assertNull("still loading", state(false, false).copy(isLoadingFeed = true).mapErrorMessage)
    }

    @Test
    fun `a real error comes first`() {
        assertEquals("rete", state(false, false, error = "rete").mapErrorMessage)
    }
}
