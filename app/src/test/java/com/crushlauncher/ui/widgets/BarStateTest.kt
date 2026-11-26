package com.crushlauncher.ui.widgets

import com.crushlauncher.ui.widgets.BarHome.Compact
import com.crushlauncher.ui.widgets.BarHome.Expanded
import com.crushlauncher.ui.widgets.BarScroll.DockThenHide
import com.crushlauncher.ui.widgets.BarScroll.Hide
import com.crushlauncher.ui.widgets.BarScroll.Pinned
import com.crushlauncher.ui.widgets.BarScroll.StayDocked
import org.junit.Assert.assertEquals
import org.junit.Test

class BarStateTest {
    private fun at(i: Int, inBar: Boolean, home: BarHome, scroll: BarScroll) = barState(i, inBar, home, scroll)

    @Test fun expandedHomeIsExpandedWhereverFocusIsOnTop() {
        for (scroll in BarScroll.values()) for (inBar in listOf(false, true)) assertEquals(BarState.Expanded, at(0, inBar, Expanded, scroll))
    }

    @Test fun compactHomeExpandsOnlyWhileFocusIsInTheBar() {
        for (scroll in BarScroll.values()) {
            assertEquals(BarState.Compact, at(0, false, Compact, scroll))
            assertEquals(BarState.Expanded, at(0, true, Compact, scroll))
        }
    }

    @Test fun pinnedStaysCompactOnEveryRow() {
        for (home in BarHome.values()) for (i in listOf(1, 2, 9)) assertEquals(BarState.Compact, at(i, false, home, Pinned))
    }

    @Test fun secondRowDocksUnlessHideIsChosen() {
        for (home in BarHome.values()) {

            assertEquals(BarState.Docked, at(1, false, home, DockThenHide))
            assertEquals(BarState.Docked, at(1, false, home, StayDocked))
            assertEquals(BarState.Hidden, at(1, false, home, Hide))
        }
    }

    @Test fun belowTheSecondRowOnlyStayDockedKeepsTheBar() {
        for (home in BarHome.values()) for (i in listOf(2, 3, 9)) {
            assertEquals(BarState.Hidden, at(i, false, home, DockThenHide))
            assertEquals(BarState.Docked, at(i, false, home, StayDocked))
            assertEquals(BarState.Hidden, at(i, false, home, Hide))
        }
    }

    @Test fun focusInTheBarIsIgnoredBelowTheFirstRow() {
        assertEquals(at(1, false, Compact, DockThenHide), at(1, true, Compact, DockThenHide))
        assertEquals(at(4, false, Expanded, StayDocked), at(4, true, Expanded, StayDocked))
    }

    @Test fun prefsParseToDefaults() {
        assertEquals(BarHome.Expanded, parseBarHome(null))
        assertEquals(BarHome.Expanded, parseBarHome("junk"))
        assertEquals(Compact, parseBarHome("compact"))
        assertEquals(Pinned, parseBarScroll(""))
        assertEquals(Pinned, parseBarScroll(null))
        assertEquals(Pinned, parseBarScroll("pinned"))
        assertEquals(DockThenHide, parseBarScroll("dock"))
        assertEquals(StayDocked, parseBarScroll("stay"))
        assertEquals(Hide, parseBarScroll("hide"))
    }
}
