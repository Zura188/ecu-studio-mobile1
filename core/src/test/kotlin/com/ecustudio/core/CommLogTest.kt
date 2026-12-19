package com.ecustudio.core

import com.ecustudio.core.comm.CommLevel
import com.ecustudio.core.comm.CommLog
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class CommLogTest {
    @Test
    fun keepsOnlyNewestEventsWithinCapacity() {
        val log = CommLog(3)
        for (i in 1..5) log.add(i.toLong(), CommLevel.INFO, "e$i")
        assertEquals(listOf("e3", "e4", "e5"), log.events.map { it.message })
        assertEquals(3, log.size)
    }

    @Test
    fun messagesAreSingleLineTrimmedBoundedAndBlankIgnored() {
        val log = CommLog()
        log.add(1, CommLevel.ERROR, "  baris satu\nbaris dua\r\n")
        log.add(2, CommLevel.WARN, "   ")
        log.add(3, CommLevel.INFO, "x".repeat(1000))
        assertEquals(2, log.size)
        assertEquals("baris satu baris dua", log.events[0].message)
        assertEquals(300, log.events[1].message.length)
    }

    @Test
    fun exportHasHeaderLevelsAndOneLinePerEvent() {
        val log = CommLog()
        log.add(10, CommLevel.INFO, "terhubung")
        log.add(20, CommLevel.ERROR, "gagal baca")
        val text = log.exportText { "T$it" }
        val lines = text.trimEnd().lines()
        assertEquals("# ECUSTUDIO COMM-LOG 1", lines[0])
        assertTrue(lines[1].startsWith("# Hanya kejadian jalur adapter"))
        assertEquals("T10 INFO terhubung", lines[2])
        assertEquals("T20 ERROR gagal baca", lines[3])
        assertEquals(4, lines.size)
    }

    @Test
    fun clearEmptiesAndInvalidCapacityIsRejected() {
        val log = CommLog()
        log.add(1, CommLevel.INFO, "a")
        log.clear()
        assertEquals(0, log.size)
        assertFailsWith<IllegalArgumentException> { CommLog(0) }
    }
}
