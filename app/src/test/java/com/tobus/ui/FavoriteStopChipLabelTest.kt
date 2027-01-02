package com.tobus.ui

import com.tobus.data.model.transit.FavoriteStop
import com.tobus.ui.map.favoriteStopChipLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class FavoriteStopChipLabelTest {
    private fun stop(code: String, name: String) = FavoriteStop(code, code, name, 45.04, 7.64, "", 0)

    @Test
    fun `the number is there only to tell apart two stops with the same name`() {
        val one = stop("317", "Santa Rita")
        val other = stop("318", "Santa Rita")
        val third = stop("400", "Politecnico")
        assertEquals("Santa Rita", favoriteStopChipLabel(one, listOf(one, third)))
        assertEquals("Santa Rita 317", favoriteStopChipLabel(one, listOf(one, other, third)))
        assertEquals("Politecnico", favoriteStopChipLabel(third, listOf(one, other, third)))
    }
}
