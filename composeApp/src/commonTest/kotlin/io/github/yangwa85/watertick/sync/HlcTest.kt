package io.github.yangwa85.watertick.sync

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HlcTest {
    @Test
    fun ordersByPhysicalThenCounterThenDevice() {
        val a = Hlc(1000, 0, "a")
        val b = Hlc(1000, 1, "a")
        val c = Hlc(1000, 1, "b")
        val d = Hlc(2000, 0, "a")
        assertTrue(a < b)
        assertTrue(b < c)
        assertTrue(c < d)
    }

    @Test
    fun parsesAndEncodesRoundTrip() {
        val hlc = Hlc(1730000000000L, 7L, "device-1")
        assertEquals(hlc, Hlc.parse(hlc.encode()))
    }

    @Test
    fun effectiveFallsBackToUpdatedAtForLegacyRows() {
        assertEquals(Hlc(1234L, 0L, ""), Hlc.effective("", 1234L))
        assertEquals(Hlc(1234L, 2L, "x"), Hlc.effective("1234:2:x", 9999L))
    }
}
