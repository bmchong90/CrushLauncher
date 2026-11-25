package com.crushlauncher.apps

import org.junit.Assert.assertEquals
import org.junit.Test

class MergeAppsTest {
    private data class Fake(val pkg: String, val label: String, val tv: Boolean)

    private fun merge(tv: List<Fake>, phone: List<Fake>) =
        mergeBy(tv, phone, { it.pkg }, { it.label })

    @Test
    fun dedupesByPackageAndTvWins() {
        val result = merge(
            tv = listOf(Fake("a", "Alpha TV", true)),
            phone = listOf(Fake("a", "Alpha Phone", false), Fake("b", "Beta", false)),
        )
        assertEquals(listOf(Fake("a", "Alpha TV", true), Fake("b", "Beta", false)), result)
    }

    @Test
    fun sortsByLabelIgnoringCase() {
        val result = merge(
            tv = listOf(Fake("z", "zebra", true), Fake("c", "Charlie", true)),
            phone = listOf(Fake("a", "alpha", false)),
        )
        assertEquals(listOf("alpha", "Charlie", "zebra"), result.map { it.label })
    }
}
