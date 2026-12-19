package com.ecustudio.core

import com.ecustudio.core.log.AnalysisReport
import com.ecustudio.core.log.ChannelStats
import com.ecustudio.core.log.LiveDataLogReader
import com.ecustudio.core.log.LiveDataLogger
import com.ecustudio.core.log.LogAnalysis
import com.ecustudio.core.log.LogData
import com.ecustudio.core.log.LogPlayer
import com.ecustudio.core.log.channels
import com.ecustudio.core.log.series
import com.ecustudio.core.sim.SensorCheck
import com.ecustudio.core.sim.SensorStatus
import com.ecustudio.core.sim.SimLive
import org.junit.Test
import java.io.File
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Kanal live SIMULASI, kewajaran sensor, statistik, pembanding, dan pemutar ulang log (Fase 5). */
class LogAnalysisTest {
    private fun log(mode: String = "SIMULASI", vararg rows: List<Double?>) =
        LogData(mode, listOf("time_ms", "rpm[rpm]", "afr[:1]"), rows.toList())

    // ----- kanal & sensor -----

    @Test
    fun simChannelsCoverRequiredLiveParameters() {
        val ids = SimLive.channels.map { it.id }.toSet()
        for (needed in listOf("rpm", "tps", "map", "iat", "ect", "afr", "batt", "inj_pw", "inj_duty", "ign", "load")) {
            assertTrue(needed in ids, "kanal $needed hilang")
        }
        assertEquals(SimLive.channels.size, ids.size)
    }

    @Test
    fun injectorDutyFollowsFourStrokeFormulaAndSensorStatusIsOk() {
        for (t in 0L..60_000L step 997L) {
            val s = SimLive.sample(t)
            val pw = s.values.getValue("inj_pw")
            val rpm = s.values.getValue("rpm")
            assertEquals(pw * rpm / 1200.0, s.values.getValue("inj_duty"), 1e-9)
            assertTrue(SimLive.sensorStatus(s).values.all { it == SensorStatus.OK })
        }
    }

    @Test
    fun sensorCheckFlagsImplausibleMissingAndUnknown() {
        assertEquals(SensorStatus.OK, SensorCheck.status("batt", 13.8))
        assertEquals(SensorStatus.OUT_OF_RANGE, SensorCheck.status("batt", 25.0))
        assertEquals(SensorStatus.OUT_OF_RANGE, SensorCheck.status("tps", -1.0))
        assertEquals(SensorStatus.OUT_OF_RANGE, SensorCheck.status("ect", 400.0))
        assertEquals(SensorStatus.NO_DATA, SensorCheck.status("rpm", null))
        assertEquals(SensorStatus.NO_DATA, SensorCheck.status("rpm", Double.NaN))
        assertEquals(SensorStatus.NO_DATA, SensorCheck.status("kanal-asing", 1.0))
        assertNull(SensorCheck.rangeOf("kanal-asing"))
    }

    // ----- parsing kanal -----

    @Test
    fun channelsAndSeriesAreParsedFromHeader() {
        val l = log("SIMULASI", listOf(0.0, 1000.0, 14.7), listOf(100.0, null, 13.0))
        assertEquals(listOf("rpm", "afr"), l.channels().map { it.id })
        assertEquals(listOf("rpm", ":1"), l.channels().map { it.unit })
        assertEquals(listOf(1000.0, null), l.series("rpm"))
        assertEquals(emptyList(), l.series("tidak-ada"))
    }

    // ----- statistik & perbandingan -----

    @Test
    fun statsIgnoreEmptyCellsAndSkipEmptyChannels() {
        val l = LogData(
            "SIMULASI", listOf("time_ms", "rpm[rpm]", "kosong[x]"),
            listOf(listOf(0.0, 1000.0, null), listOf(100.0, null, null), listOf(200.0, 3000.0, null))
        )
        val st = LogAnalysis.stats(l)
        assertEquals(1, st.size)
        assertEquals(ChannelStats("rpm", "rpm", 2, 1000.0, 3000.0, 2000.0), st.single())
    }

    @Test
    fun compareComputesDeltasAndReportsMissingChannels() {
        val a = LogData("SIMULASI", listOf("time_ms", "rpm[rpm]", "afr[:1]"), listOf(listOf(0.0, 1000.0, 14.0), listOf(1.0, 3000.0, 13.0)))
        val b = LogData("SIMULASI", listOf("time_ms", "rpm[rpm]", "tps[%]"), listOf(listOf(0.0, 1500.0, 5.0), listOf(1.0, 3500.0, 50.0)))
        val c = LogAnalysis.compare(a, b)
        assertEquals(1, c.common.size)
        assertEquals("rpm", c.common[0].id)
        assertEquals(500.0, c.common[0].meanDelta, 1e-9)
        assertEquals(500.0, c.common[0].minDelta, 1e-9)
        assertEquals(500.0, c.common[0].maxDelta, 1e-9)
        assertEquals(listOf("afr"), c.onlyInA)
        assertEquals(listOf("tps"), c.onlyInB)
        assertTrue(c.warnings.isEmpty())
    }

    @Test
    fun compareWarnsAboutMixedModesAndSkipsUnitMismatch() {
        val a = LogData("SIMULASI", listOf("time_ms", "ect[°C]"), listOf(listOf(0.0, 80.0)))
        val b = LogData("ECU", listOf("time_ms", "ect[°F]"), listOf(listOf(0.0, 180.0)))
        val c = LogAnalysis.compare(a, b)
        assertTrue(c.common.isEmpty())
        assertEquals(listOf("ect"), c.unitMismatch)
        assertEquals(1, c.warnings.size)
        assertTrue(c.warnings[0].contains("SIMULASI") && c.warnings[0].contains("ECU"))
    }

    // ----- pemutar ulang -----

    private fun player() = LogPlayer(
        log("SIMULASI", listOf(1000.0, 1.0, 14.0), listOf(1100.0, 2.0, 13.5), listOf(1300.0, 3.0, 13.0), listOf(2000.0, 4.0, 12.5))
    )

    @Test
    fun playerAdvancesByTimeAndStopsAtEnd() {
        val p = player()
        assertEquals(1000L, p.durationMs)
        p.play()
        p.advance(150)
        assertEquals(1, p.index)
        assertEquals(100L, p.positionMs)
        p.advance(200)
        assertEquals(2, p.index)
        p.advance(5000)
        assertEquals(3, p.index)
        assertFalse(p.playing)
        assertEquals(4.0, p.current().values.getValue("rpm"))
    }

    @Test
    fun playerSeekFractionAndBoundsAreChecked() {
        val p = player()
        assertTrue(p.seekFraction(0.5))
        assertEquals(2, p.index)
        assertTrue(p.seekFraction(1.0))
        assertEquals(3, p.index)
        assertTrue(p.seekFraction(0.0))
        assertEquals(0, p.index)
        assertFalse(p.seekFraction(1.1))
        assertFalse(p.seekFraction(Double.NaN))
        assertFalse(p.seek(4))
        assertFalse(p.seek(-1))
        assertEquals(0, p.index)
        assertTrue(p.seek(2))
        assertEquals(2, p.index)
    }

    @Test
    fun pausedPlayerDoesNotMoveAndPlayAtEndRestarts() {
        val p = player()
        p.advance(500)
        assertEquals(0, p.index)
        p.seek(3)
        p.play()
        assertEquals(0, p.index)
        assertTrue(p.playing)
        p.pause()
        p.advance(500)
        assertEquals(0, p.index)
    }

    @Test
    fun playerSpeedScalesTimeAndRejectsBadSpeed() {
        val p = player()
        p.play()
        p.advance(100, speed = 2.0)
        assertEquals(1, p.index)
        p.advance(100, speed = 0.0)
        p.advance(100, speed = Double.NaN)
        assertEquals(1, p.index)
    }

    @Test
    fun playerRejectsMalformedLogs() {
        assertFailsWith<IllegalArgumentException> { LogPlayer(LogData("SIMULASI", listOf("rpm[rpm]"), listOf(listOf(1.0)))) }
        assertFailsWith<IllegalArgumentException> { LogPlayer(LogData("SIMULASI", listOf("time_ms", "rpm[rpm]"), emptyList())) }
        assertFailsWith<IllegalArgumentException> {
            LogPlayer(LogData("SIMULASI", listOf("time_ms", "rpm[rpm]"), listOf(listOf(100.0, 1.0), listOf(50.0, 2.0))))
        }
        assertFailsWith<IllegalArgumentException> {
            LogPlayer(LogData("SIMULASI", listOf("time_ms", "rpm[rpm]"), listOf(listOf(null, 1.0))))
        }
    }

    @Test
    fun playerCurrentSkipsEmptyCells() {
        val p = LogPlayer(LogData("SIMULASI", listOf("time_ms", "rpm[rpm]", "afr[:1]"), listOf(listOf(0.0, null, 14.0))))
        assertEquals(setOf("afr"), p.current().values.keys)
    }

    // ----- log nyata dari logger -----

    @Test
    fun recordedSimLogRoundTripsThroughAnalysisAndPlayback() = TestData.withTempDir { dir ->
        val f = File(dir, "sim.csv")
        LiveDataLogger(f, LiveDataLogger.MODE_SIM, SimLive.channels).use { lg ->
            for (t in 0L..2000L step 100L) lg.append(SimLive.sample(t))
        }
        val data = LiveDataLogReader.read(f)
        assertEquals(SimLive.channels.map { it.id }, data.channels().map { it.id })
        assertEquals(21, data.rows.size)
        val stats = LogAnalysis.stats(data)
        assertEquals(SimLive.channels.size, stats.size)
        val rpm = stats.first { it.id == "rpm" }
        assertEquals(21, rpm.count)
        assertTrue(rpm.min >= 1500.0 && rpm.max <= 6000.0)
        val p = LogPlayer(data)
        assertEquals(2000L, p.durationMs)
        p.seek(10)
        assertEquals(SimLive.sample(1000L).values.getValue("tps"), p.current().values.getValue("tps"), 1e-9)
        assertContentEquals(data.series("rpm").map { it }, data.rows.map { it[1] })
        assertEquals(LogAnalysis.compare(data, data).common.size, SimLive.channels.size)
    }

    // ----- nilai terhadap RPM & laporan -----

    @Test
    fun byRpmGroupsIntoSortedBucketsAndSkipsMissingValues() {
        val l = LogData(
            "SIMULASI", listOf("time_ms", "rpm[rpm]", "afr[:1]"),
            listOf(
                listOf(0.0, 1100.0, 14.0), listOf(1.0, 1400.0, 13.0), listOf(2.0, 2600.0, 12.0),
                listOf(3.0, null, 9.0), listOf(4.0, 2700.0, null), listOf(5.0, 600.0, 15.0)
            )
        )
        val r = LogAnalysis.byRpm(l, "afr", 1000.0)
        assertEquals(listOf(0.0, 1000.0, 2000.0), r.map { it.first })
        assertEquals(15.0, r[0].second, 1e-9)
        assertEquals(13.5, r[1].second, 1e-9)
        assertEquals(12.0, r[2].second, 1e-9)
    }

    @Test
    fun byRpmWithoutRpmOrChannelIsEmptyAndRejectsTinyBucket() {
        val noRpm = LogData("SIMULASI", listOf("time_ms", "afr[:1]"), listOf(listOf(0.0, 14.0)))
        assertEquals(emptyList(), LogAnalysis.byRpm(noRpm, "afr"))
        assertEquals(emptyList(), LogAnalysis.byRpm(log("SIMULASI", listOf(0.0, 1000.0, 14.0)), "tidak-ada"))
        assertFailsWith<IllegalArgumentException> { LogAnalysis.byRpm(log("SIMULASI", listOf(0.0, 1000.0, 14.0)), "afr", 1.0) }
    }

    @Test
    fun reportStatesModeNoPowerClaimAndIncludesNoteAndComparison() {
        val a = log("SIMULASI", listOf(0.0, 1000.0, 14.0), listOf(1.0, 2000.0, 13.0))
        val b = log("ECU", listOf(0.0, 1500.0, 14.5))
        val text = AnalysisReport.build("a.csv", a, "uji pagi", "b.csv" to b)
        assertTrue(text.contains("Mode data : SIMULASI"))
        assertTrue(text.contains("BUKAN data ECU asli"))
        assertTrue(text.contains("tidak ada klaim daya"))
        assertTrue(text.contains("uji pagi"))
        assertTrue(text.contains("Mode log berbeda"))
        assertTrue(text.contains("rpm [rpm]"))
        assertFalse(AnalysisReport.build("b.csv", b, "").contains("BUKAN data ECU asli"))
        assertTrue(AnalysisReport.build("b.csv", b, "   ").contains("(kosong)"))
    }
}
