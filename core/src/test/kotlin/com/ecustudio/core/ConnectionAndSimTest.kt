package com.ecustudio.core

import com.ecustudio.core.comm.AdapterDescriptor
import com.ecustudio.core.comm.AdapterDriver
import com.ecustudio.core.comm.ConnectionManager
import com.ecustudio.core.comm.HandshakeResult
import com.ecustudio.core.comm.ProtocolAdapter
import com.ecustudio.core.comm.SessionMode
import com.ecustudio.core.comm.Transport
import com.ecustudio.core.comm.TransportKind
import com.ecustudio.core.log.LiveDataLogReader
import com.ecustudio.core.log.LiveDataLogger
import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.EcuProfile
import com.ecustudio.core.profile.VarioCatalog
import com.ecustudio.core.sim.SimLive
import com.ecustudio.core.sim.Simulation
import org.junit.Test
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// Fake khusus unit test. Tidak ada di aplikasi.
private class FakeTransport(override val descriptor: AdapterDescriptor) : Transport {
    var closed = false
    override fun write(data: ByteArray) {}
    override fun read(buffer: ByteArray, timeoutMs: Int): Int = 0
    override fun close() { closed = true }
}

private class FakeDriver(private val failOpen: Boolean = false) : AdapterDriver {
    override val id = "fake"
    override val displayName = "Driver uji"
    var last: FakeTransport? = null
    override fun supports(descriptor: AdapterDescriptor) = descriptor.kind == TransportKind.USB_HOST
    override fun open(descriptor: AdapterDescriptor): Transport {
        if (failOpen) throw IOException("gagal uji")
        return FakeTransport(descriptor).also { last = it }
    }
}

private class FakeProtocol(private val ok: Boolean) : ProtocolAdapter {
    override val id = "fake-proto"
    override val displayName = "Protokol uji"
    override fun supports(profile: EcuProfile) = profile.id == "test-synthetic-ecu"
    override fun handshake(transport: Transport, profile: EcuProfile): HandshakeResult =
        if (ok) HandshakeResult.Ok else HandshakeResult.Failed("tidak ada respons (uji)")
}

class ConnectionAndSimTest {
    private val usb = AdapterDescriptor(TransportKind.USB_HOST, "usb-1", "Adapter USB uji")
    private val bt = AdapterDescriptor(TransportKind.BLE, "ble-1", "Adapter BLE uji")

    @Test
    fun startsDisconnected() {
        assertEquals(SessionMode.NONE, ConnectionManager(emptyList()).state.mode)
    }

    @Test
    fun simulationAndRealAreMutuallyExclusive() {
        val cm = ConnectionManager(listOf(FakeDriver()))
        assertEquals(SessionMode.SIMULATION, cm.startSimulation().mode)
        val rejected = cm.connectAdapter(usb)
        assertEquals(SessionMode.SIMULATION, rejected.mode)
        assertNotNull(rejected.message)
        cm.disconnect()

        assertEquals(SessionMode.ADAPTER_LINK_ONLY, cm.connectAdapter(usb).mode)
        assertEquals(SessionMode.ADAPTER_LINK_ONLY, cm.startSimulation().mode)
    }

    @Test
    fun missingDriverAndOpenFailureLeaveStateDisconnected() {
        val cm = ConnectionManager(listOf(FakeDriver()))
        val noDriver = cm.connectAdapter(bt)
        assertEquals(SessionMode.NONE, noDriver.mode)
        assertTrue(noDriver.message!!.contains("belum tersedia"))

        val failing = ConnectionManager(listOf(FakeDriver(failOpen = true)))
        val r = failing.connectAdapter(usb)
        assertEquals(SessionMode.NONE, r.mode)
        assertTrue(r.message!!.contains("gagal uji"))
    }

    @Test
    fun adapterLinkDoesNotClaimEcuConnection() {
        val cm = ConnectionManager(listOf(FakeDriver()))
        val s = cm.connectAdapter(usb)
        assertEquals(SessionMode.ADAPTER_LINK_ONLY, s.mode)
        assertEquals(null, s.ecuName)
    }

    @Test
    fun attachEcuIsBlockedForUnverifiedProfiles() {
        val cm = ConnectionManager(listOf(FakeDriver()), listOf(FakeProtocol(true)))
        assertEquals(SessionMode.NONE, cm.attachEcu(VarioCatalog.profiles.first()).mode)

        cm.connectAdapter(usb)
        val r = cm.attachEcu(VarioCatalog.profiles.first())
        assertEquals(SessionMode.ADAPTER_LINK_ONLY, r.mode)
        assertTrue(r.message!!.contains("membutuhkan status"))

        val fileOnly = cm.attachEcu(TestData.syntheticProfile(CompatibilityStatus.FILE_VERIFIED))
        assertEquals(SessionMode.ADAPTER_LINK_ONLY, fileOnly.mode)
    }

    @Test
    fun attachEcuNeedsProtocolAdapterAndSuccessfulHandshake() {
        val verified = TestData.syntheticProfile(CompatibilityStatus.HW_READ_VERIFIED)

        val none = ConnectionManager(listOf(FakeDriver()), emptyList())
        none.connectAdapter(usb)
        assertEquals(SessionMode.ADAPTER_LINK_ONLY, none.attachEcu(verified).mode)

        val bad = ConnectionManager(listOf(FakeDriver()), listOf(FakeProtocol(false)))
        bad.connectAdapter(usb)
        val failed = bad.attachEcu(verified)
        assertEquals(SessionMode.ADAPTER_LINK_ONLY, failed.mode)
        assertTrue(failed.message!!.contains("Handshake"))

        val good = ConnectionManager(listOf(FakeDriver()), listOf(FakeProtocol(true)))
        good.connectAdapter(usb)
        val ok = good.attachEcu(verified)
        assertEquals(SessionMode.ECU_REAL, ok.mode)
        assertEquals(verified.displayName, ok.ecuName)
    }

    @Test
    fun disconnectClosesTransport() {
        val driver = FakeDriver()
        val cm = ConnectionManager(listOf(driver))
        cm.connectAdapter(usb)
        val t = driver.last
        assertNotNull(t)
        cm.disconnect()
        assertTrue(t.closed)
        assertEquals(SessionMode.NONE, cm.state.mode)
    }

    @Test
    fun activeTransportExistsOnlyDuringAdapterSession() {
        val cm = ConnectionManager(listOf(FakeDriver()))
        assertEquals(null, cm.activeTransport)
        cm.connectAdapter(usb)
        assertNotNull(cm.activeTransport)
        cm.disconnect()
        assertEquals(null, cm.activeTransport)
    }

    @Test
    fun listenerReceivesEveryStateChange() {
        val seen = mutableListOf<SessionMode>()
        val cm = ConnectionManager(listOf(FakeDriver())) { seen.add(it.mode) }
        cm.startSimulation()
        cm.disconnect()
        assertEquals(listOf(SessionMode.SIMULATION, SessionMode.NONE), seen)
    }

    // ----- Simulasi & log -----

    @Test
    fun simulationIsClearlyLabelled() {
        assertEquals("SIMULASI", Simulation.LABEL)
        assertTrue(Simulation.DISCLAIMER.contains("BUKAN data ECU asli"))
        val bytes = Simulation.dummyFileBytes()
        assertEquals(4096, bytes.size)
        assertTrue(String(bytes, 0, 8, Charsets.US_ASCII) == "SIMULASI")
    }

    @Test
    fun liveSimulationIsDeterministicAndPlausible() {
        for (t in 0L..120_000L step 1500L) {
            val s = SimLive.sample(t)
            assertEquals(SimLive.sample(t), s)
            assertEquals(SimLive.channels.map { it.id }.toSet(), s.values.keys)
            assertTrue(s.values.getValue("rpm") in 1500.0..6000.0)
            assertTrue(s.values.getValue("tps") in 0.0..100.0)
            assertTrue(s.values.getValue("afr") in 12.0..14.8)
            for (ch in SimLive.channels) {
                assertEquals(com.ecustudio.core.sim.SensorStatus.OK, com.ecustudio.core.sim.SensorCheck.status(ch.id, s.values[ch.id]), "${ch.id} pada $t ms")
            }
        }
    }

    @Test
    fun loggerWritesModeHeaderAndReadsBack() = TestData.withTempDir { dir ->
        val f = File(dir, "log.csv")
        LiveDataLogger(f, LiveDataLogger.MODE_SIM, SimLive.channels).use { lg ->
            for (t in listOf(0L, 100L, 200L)) lg.append(SimLive.sample(t))
            assertEquals(3, lg.rowsWritten)
        }
        val data = LiveDataLogReader.read(f)
        assertEquals("SIMULASI", data.mode)
        assertEquals("time_ms", data.columns.first())
        assertEquals(3, data.rows.size)
        assertEquals(100.0, data.rows[1][0])
    }

    @Test
    fun loggerRejectsUnknownModeAndReaderRejectsForeignFile() = TestData.withTempDir { dir ->
        assertFailsWith<IllegalArgumentException> { LiveDataLogger(File(dir, "x.csv"), "REAL", SimLive.channels) }
        val foreign = File(dir, "foreign.csv").also { it.writeText("a,b\n1,2\n") }
        assertFailsWith<IllegalArgumentException> { LiveDataLogReader.read(foreign) }
        assertFalse(File(dir, "x.csv").exists())
    }
}
