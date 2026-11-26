package com.crushlauncher.ui.widgets

import org.junit.Assert.assertEquals
import org.junit.Test

class TickersFitTest {
    private val cards = listOf(100, 100, 100, 100, 100, 100)

    @Test fun capsAtFourWhenThereIsRoom() = assertEquals(4, tickersThatFit(cards, 10, 10_000))

    @Test fun countsTheGaps() {
        assertEquals(4, tickersThatFit(cards, 10, 430))
        assertEquals(3, tickersThatFit(cards, 10, 429))
    }

    @Test fun nothingFitsGivesZero() = assertEquals(0, tickersThatFit(cards, 10, 99))

    @Test fun keepsOrderAndStopsAtTheFirstThatDoesNotFit() = assertEquals(1, tickersThatFit(listOf(100, 500, 50), 10, 300))

    @Test fun fewerCardsThanTheCap() = assertEquals(2, tickersThatFit(listOf(100, 100), 10, 10_000))
}
