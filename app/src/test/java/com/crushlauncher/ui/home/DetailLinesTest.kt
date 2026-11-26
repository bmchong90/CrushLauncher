package com.crushlauncher.ui.home

import org.junit.Assert.assertEquals
import org.junit.Test

class DetailLinesTest {
    private val bare = Details("t", null, null)

    @Test fun titlesOnly() = assertEquals(DetailShape(false, 0), detailLines(listOf(bare, bare)))
    @Test fun empty() = assertEquals(DetailShape(false, 0), detailLines(emptyList()))
    @Test fun metaOnly() = assertEquals(DetailShape(true, 0), detailLines(listOf(bare, Details("t", "m", ""))))
    @Test fun bodyOnly() = assertEquals(DetailShape(false, 1), detailLines(listOf(bare, Details("t", null, "long text"))))
    @Test fun mixed() = assertEquals(DetailShape(true, 1), detailLines(listOf(Details("t", "m", null), Details("t", null, "b"))))
}
