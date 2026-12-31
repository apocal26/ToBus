package com.tobus.ui

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import com.tobus.core.AppLocale
import com.tobus.data.model.transit.StopArrival
import com.tobus.data.model.transit.TransitStop
import com.tobus.ui.stopcard.SelectedStopArrivalsCard
import com.tobus.ui.theme.ToBusTheme
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Both platforms of a metro station on one card: the header must not name only the terminus of the next train. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MetroStopCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val now = 1_798_183_256_000L

    @Before
    fun italian() = AppLocale.setTestLocaleOverride(true)

    @After
    fun systemLanguage() = AppLocale.setTestLocaleOverride(null)

    private fun train(towards: String, minutes: Int) = StopArrival(
        lineCode = "METRO", headsign = towards, arrivalEpochSeconds = now / 1000 + minutes * 60L, isRealtime = false,
    )

    private fun show(vararg trains: StopArrival) = composeRule.setContent {
        ToBusTheme {
            SelectedStopArrivalsCard(
                stop = TransitStop("8213", "8213", "METRO MASSAUA", 45.0737, 7.6156, directionId = 0),
                terminusName = "METRO BENGASI", selectedLine = "9", arrivals = trains.toList(), isLoading = false,
                isFavorite = false, isLightBasemap = false, nowMillis = now, colorByDirection = false,
                onToggleFavorite = {}, onRefresh = {}, onArrivalTap = { _, _ -> }, onClose = {},
            )
        }
    }

    @Test
    fun `with trains both ways the header says so and each row names its terminus once`() {
        show(train("METRO BENGASI", 1), train("METRO FERMI", 3), train("METRO BENGASI", 8), train("METRO FERMI", 10))
        composeRule.onAllNodesWithText("2 direzioni").assertCountEquals(1)
        composeRule.onAllNodesWithText("→ Bengasi").assertCountEquals(1)
        composeRule.onAllNodesWithText("→ Fermi").assertCountEquals(1)
    }

    @Test
    fun `at a terminus the only destination stays in the header`() {
        show(train("METRO BENGASI", 1), train("METRO BENGASI", 8))
        composeRule.onAllNodesWithText("2 direzioni").assertCountEquals(0)
    }
}
