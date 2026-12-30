package com.driveunion.application.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlacementTest {
    private val gb = 1024L * 1024 * 1024
    private val mb = 1024L * 1024

    @Test fun primaryWithRoomGetsTheFile() {
        val a = listOf(Quota("a", 15 * gb, 2 * gb), Quota("b", 15 * gb, 0))
        assertEquals("a", Placement.pick(a, 100 * mb)?.email)
    }

    @Test fun nearlyFullPrimarySpillsToSecond() {
        val a = listOf(Quota("a", 15 * gb, 15 * gb - 500 * mb), Quota("b", 15 * gb, gb))
        assertEquals("b", Placement.pick(a, 600 * mb)?.email)
        assertEquals("a", Placement.pick(a, 100 * mb)?.email)
    }

    @Test fun reserveIsKeptFree() {
        val a = listOf(Quota("a", 15 * gb, 15 * gb - 110 * mb), Quota("b", 15 * gb, 0))
        assertEquals("b", Placement.pick(a, 100 * mb)?.email)
    }

    @Test fun fileTooBigForEveryAccount() {
        val a = listOf(Quota("a", 15 * gb, 10 * gb), Quota("b", 15 * gb, 9 * gb))
        assertNull(Placement.pick(a, 8 * gb))
    }

    @Test fun overQuotaAccountHasNoFreeSpace() {
        assertEquals(0, Quota("a", 15 * gb, 16 * gb).free)
    }

    @Test fun unlimitedAccountAlwaysFits() {
        val a = listOf(Quota("a", 15 * gb, 15 * gb), Quota("b", null, 900 * gb))
        assertEquals("b", Placement.pick(a, 50 * gb)?.email)
    }

    @Test fun threeAccountsShow45Gb() {
        val a = listOf(Quota("a", 15 * gb, gb), Quota("b", 15 * gb, 2 * gb), Quota("c", 15 * gb, 0))
        assertEquals(45 * gb to 3 * gb, Placement.total(a))
    }

    @Test fun formats() {
        assertEquals("512 B", formatBytes(512))
        assertEquals("1.5 KB", formatBytes(1536))
        assertEquals("15.0 GB", formatBytes(15 * gb))
        assertEquals("120 MB", formatBytes(120 * mb))
    }
}
