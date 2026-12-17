package com.ecustudio.core.comm

import com.ecustudio.core.profile.EcuProfile
import com.ecustudio.core.profile.Feature
import com.ecustudio.core.profile.FeatureGate
import java.io.IOException

enum class SessionMode(val label: String) {
    NONE("Tidak terhubung"),
    SIMULATION("SIMULASI"),
    ADAPTER_LINK_ONLY("Adapter terhubung (belum ada komunikasi ECU)"),
    ECU_REAL("ECU asli")
}

data class ConnectionState(
    val mode: SessionMode = SessionMode.NONE,
    val adapterName: String? = null,
    val ecuName: String? = null,
    val message: String? = null
)

/**
 * Mesin status koneksi. Simulasi dan koneksi asli saling EKSKLUSIF: tidak bisa aktif bersamaan,
 * dan mode ECU_REAL hanya tercapai bila profil lolos gerbang fitur DAN protocol adapter
 * terverifikasi berhasil melakukan handshake.
 */
class ConnectionManager(
    private val drivers: List<AdapterDriver>,
    private val protocols: List<ProtocolAdapter> = emptyList(),
    private val listener: (ConnectionState) -> Unit = {}
) {
    var state: ConnectionState = ConnectionState()
        private set

    private var transport: Transport? = null

    /**
     * Jalur baca ke adapter, hanya saat sesi adapter aktif. Aplikasi ini sengaja TIDAK punya jalur
     * kirim data bebas ke adapter: yang dipakai UI hanya [Transport.read] (pantau byte masuk).
     */
    val activeTransport: Transport? get() = transport

    private fun update(s: ConnectionState): ConnectionState {
        state = s
        listener(s)
        return s
    }

    private fun reject(message: String): ConnectionState = update(state.copy(message = message))

    fun startSimulation(): ConnectionState {
        if (state.mode != SessionMode.NONE) return reject("Putuskan sesi yang aktif terlebih dahulu.")
        return update(ConnectionState(SessionMode.SIMULATION, message = "Mode SIMULASI: semua data buatan, tidak ada ECU yang terhubung."))
    }

    fun connectAdapter(descriptor: AdapterDescriptor): ConnectionState {
        if (state.mode != SessionMode.NONE) return reject("Putuskan sesi yang aktif (simulasi atau adapter) terlebih dahulu.")
        val driver = drivers.firstOrNull { it.supports(descriptor) }
            ?: return reject("Driver untuk adapter \"${descriptor.displayName}\" belum tersedia.")
        return try {
            transport = driver.open(descriptor)
            update(
                ConnectionState(
                    SessionMode.ADAPTER_LINK_ONLY,
                    adapterName = descriptor.displayName,
                    message = "Jalur ke adapter terbuka. Komunikasi ke ECU belum tersedia: tidak ada protokol ECU terverifikasi."
                )
            )
        } catch (e: IOException) {
            reject("Gagal membuka adapter: ${e.message}")
        } catch (e: SecurityException) {
            reject("Izin untuk adapter ditolak: ${e.message}")
        }
    }

    fun attachEcu(profile: EcuProfile): ConnectionState {
        val t = transport
        if (state.mode != SessionMode.ADAPTER_LINK_ONLY || t == null) return reject("Hubungkan adapter terlebih dahulu.")
        val gate = FeatureGate.check(profile, Feature.HW_READ)
        if (!gate.allowed) return reject(gate.reason)
        val protocol = protocols.firstOrNull { it.supports(profile) }
            ?: return reject("Tidak ada protocol adapter terverifikasi untuk ${profile.displayName}.")
        return when (val r = protocol.handshake(t, profile)) {
            is HandshakeResult.Ok -> update(
                ConnectionState(SessionMode.ECU_REAL, state.adapterName, profile.displayName, "ECU terhubung.")
            )
            is HandshakeResult.Failed -> reject("Handshake ECU gagal: ${r.reason}")
        }
    }

    fun disconnect(): ConnectionState {
        try {
            transport?.close()
        } catch (_: IOException) {
        }
        transport = null
        return update(ConnectionState())
    }
}
