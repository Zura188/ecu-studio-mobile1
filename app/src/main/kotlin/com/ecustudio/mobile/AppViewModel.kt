package com.ecustudio.mobile

import android.Manifest
import android.app.Application
import android.app.PendingIntent
import android.bluetooth.BluetoothManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.room.Room
import com.ecustudio.core.codec.MapCodec
import com.ecustudio.core.codec.MapOrigin
import com.ecustudio.core.comm.AdapterDescriptor
import com.ecustudio.core.comm.CommLevel
import com.ecustudio.core.comm.CommLog
import com.ecustudio.core.comm.AdapterDriver
import com.ecustudio.core.comm.ConnectionManager
import com.ecustudio.core.comm.ConnectionState
import com.ecustudio.core.comm.SessionMode
import com.ecustudio.core.comm.TransportKind
import com.ecustudio.core.files.EcuFileEditor
import com.ecustudio.core.files.EcuFileManager
import com.ecustudio.core.files.EcuFileRecord
import com.ecustudio.core.files.EditResult
import com.ecustudio.core.files.FileCheck
import com.ecustudio.core.files.FileCompatibility
import com.ecustudio.core.files.FileOrigin
import com.ecustudio.core.files.HexDump
import com.ecustudio.core.files.ImportResult
import com.ecustudio.core.files.IntegrityReport
import com.ecustudio.core.files.OpResult
import com.ecustudio.core.log.AnalysisReport
import com.ecustudio.core.log.LiveDataLogReader
import com.ecustudio.core.log.LiveDataLogger
import com.ecustudio.core.log.LogData
import com.ecustudio.core.profile.EcuProfile
import com.ecustudio.core.profile.ProfileRegistry
import com.ecustudio.core.session.CurveEditorSession
import com.ecustudio.core.rpm.RpmTester
import com.ecustudio.core.session.LiveBuffer
import com.ecustudio.core.session.MapEditorSession
import com.ecustudio.core.sim.SimLive
import com.ecustudio.core.sim.Simulation
import com.ecustudio.core.table.MapKind
import com.ecustudio.mobile.comm.AdapterEntry
import com.ecustudio.mobile.comm.AdapterScanner
import com.ecustudio.mobile.comm.BluetoothSppDriver
import com.ecustudio.mobile.comm.UsbCdcAcmDriver
import com.ecustudio.mobile.data.EcuDatabase
import com.ecustudio.mobile.data.ProfileRepository
import com.ecustudio.mobile.data.SavedMapEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class Route(val title: String) {
    DASHBOARD("Dasbor"),
    MAPPING("Mapping"),
    IDLE("Idle"),
    FILES("File"),
    CONNECTION("Koneksi"),
    RPM("RPM Tester"),
    ANALYSIS("Analisis Log"),
    ECU("Database ECU"),
    LIVE("Live & Log"),
    FEATURES("Status Fitur")
}

enum class HexSource { ORIGINAL, WORKING }

/** Permintaan ekspor yang menunggu pemilihan lokasi simpan oleh pengguna (Storage Access Framework). */
class PendingExport(val name: String, val producer: () -> ByteArray?)

/** Log yang dimuat untuk analisis. */
class LoadedLog(val file: File, val data: LogData)

/** Ringkasan satu file ECU terpilih untuk layar File. Dihitung di thread IO. */
data class FileDetail(
    val record: EcuFileRecord,
    val integrity: IntegrityReport,
    val check: FileCheck?,
    val checkedSource: String,
    val hexText: String,
    val offset: Int,
    val totalSize: Int,
    val source: HexSource
)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val ctx: Context = app.applicationContext
    private val prefs = ctx.getSharedPreferences("ecu_studio", Context.MODE_PRIVATE)

    private val db = Room.databaseBuilder(ctx, EcuDatabase::class.java, "ecu_studio.db").build()
    private val repo = ProfileRepository(db)
    val files = EcuFileManager(File(ctx.filesDir, "ecu"))
    private val logsDir = File(ctx.filesDir, "logs")

    val snackbar = SnackbarHostState()

    var busy by mutableStateOf(false)
        private set

    var route by mutableStateOf(Route.DASHBOARD)

    var disclaimerAccepted by mutableStateOf(prefs.getBoolean(KEY_DISCLAIMER, false))
        private set

    // ------------------------------------------------------------------ profil ECU

    var registry by mutableStateOf(ProfileRegistry())
        private set

    var selectedProfileId by mutableStateOf<String?>(prefs.getString(KEY_PROFILE, null))
        private set

    val selectedProfile: EcuProfile? get() = selectedProfileId?.let { registry.get(it) }

    // ------------------------------------------------------------------ file ECU

    var fileList by mutableStateOf<List<EcuFileRecord>>(emptyList())
        private set
    var selectedSha by mutableStateOf<String?>(null)
        private set
    var hexSource by mutableStateOf(HexSource.ORIGINAL)
        private set
    var hexOffset by mutableIntStateOf(0)
        private set
    var detail by mutableStateOf<FileDetail?>(null)
        private set
    private var detailJob: Job? = null

    // ------------------------------------------------------------------ mapping & idle

    var mapSession by mutableStateOf<MapEditorSession?>(null)
        private set
    var mapRev by mutableIntStateOf(0)
        private set
    var savedMaps by mutableStateOf<List<SavedMapEntity>>(emptyList())
        private set

    var idleSession by mutableStateOf(loadIdleSession())
        private set
    var idleRev by mutableIntStateOf(0)
        private set

    // ------------------------------------------------------------------ koneksi

    private val usbManager = ctx.getSystemService(Context.USB_SERVICE) as? UsbManager
    private val btAdapter = (ctx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager)?.adapter
    private val usbDriver: UsbCdcAcmDriver? = usbManager?.let { UsbCdcAcmDriver(it) }
    private val btDriver = BluetoothSppDriver { btAdapter }
    private val scanner = AdapterScanner(usbManager, btAdapter)

    // Daftar protocol adapter sengaja KOSONG: belum ada protokol ECU yang terverifikasi dengan hardware asli.
    private val connection = ConnectionManager(listOfNotNull<AdapterDriver>(usbDriver, btDriver), emptyList())

    val hasUsbHost: Boolean = ctx.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
    val hasBluetooth: Boolean = btAdapter != null

    var connState by mutableStateOf(ConnectionState())
        private set
    var usbEntries by mutableStateOf<List<Pair<UsbDevice, AdapterEntry>>>(emptyList())
        private set
    var btEntries by mutableStateOf<List<AdapterEntry>>(emptyList())
        private set
    var btPermission by mutableStateOf(false)
        private set
    var btError by mutableStateOf<String?>(null)
        private set
    var baudText by mutableStateOf("115200")
    var rxText by mutableStateOf("")
        private set
    private var rxJob: Job? = null

    /** Catatan kejadian jalur adapter (izin, koneksi, putus, error baca). */
    val commLog = CommLog(200)
    var commRev by mutableIntStateOf(0)
        private set
    private var lastAdapter: AdapterDescriptor? = null
    val canReconnect: Boolean get() = lastAdapter != null && connState.mode == SessionMode.NONE

    // ------------------------------------------------------------------ live data & log

    val liveBuffer = LiveBuffer(300)
    var liveRev by mutableIntStateOf(0)
        private set
    var loggingFileName by mutableStateOf<String?>(null)
        private set
    var logFiles by mutableStateOf<List<File>>(emptyList())
        private set
    private var liveJob: Job? = null
    private var logger: LiveDataLogger? = null

    val loggedRows: Int get() = logger?.rowsWritten ?: 0

    // ------------------------------------------------------------------ analisis log

    var analysisA by mutableStateOf<LoadedLog?>(null)
        private set
    var analysisB by mutableStateOf<LoadedLog?>(null)
        private set
    var analysisNote by mutableStateOf("")
        private set

    // ------------------------------------------------------------------ RPM tester (SIMULASI)

    /** Penguji RPM buatan pengguna. Tidak pernah membaca ECU; RPM ECU ditangani terpisah oleh ActualRpm. */
    val rpmTester = RpmTester()
    var rpmRev by mutableIntStateOf(0)
        private set
    private var rpmJob: Job? = null

    // ------------------------------------------------------------------ ekspor

    private var pendingExport: PendingExport? = null

    /** Nama tujuan yang diusulkan; UI membaca nilainya lewat [consumePendingExportName] lalu membuka pemilih lokasi. */
    var pendingExportName by mutableStateOf<String?>(null)
        private set

    private val usbReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == USB_PERMISSION_ACTION) {
                val granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)
                refreshAdapters()
                say(if (granted) "Izin USB diberikan." else "Izin USB ditolak.")
                logComm(if (granted) CommLevel.INFO else CommLevel.WARN, if (granted) "Izin USB diberikan." else "Izin USB ditolak.")
            }
        }
    }

    init {
        logsDir.mkdirs()
        ContextCompat.registerReceiver(
            ctx, usbReceiver, IntentFilter(USB_PERMISSION_ACTION), ContextCompat.RECEIVER_NOT_EXPORTED
        )
        viewModelScope.launch {
            repo.seedCatalog()
            registry = repo.loadRegistry()
            val id = selectedProfileId
            if (id != null && registry.get(id) == null) selectedProfileId = null
            refreshDetail()
        }
        refreshFiles()
        refreshSavedMaps()
        refreshLogs()
        refreshAdapters()
    }

    // ================================================================== umum

    private fun io(block: suspend CoroutineScope.() -> Unit): Job =
        viewModelScope.launch(Dispatchers.IO, block = block)

    private fun busyIo(block: suspend CoroutineScope.() -> Unit): Job = viewModelScope.launch {
        busy = true
        try {
            withContext(Dispatchers.IO, block)
        } finally {
            busy = false
        }
    }

    /** Mencatat kejadian komunikasi dengan cap waktu; aman dipanggil dari thread mana pun. */
    fun logComm(level: CommLevel, message: String) {
        val now = System.currentTimeMillis()
        viewModelScope.launch {
            commLog.add(now, level, message)
            commRev++
        }
    }

    fun clearCommLog() {
        commLog.clear()
        commRev++
    }

    fun exportCommLog() {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT)
        val text = commLog.exportText { fmt.format(Date(it)) }
        pendingExportFor("ecu-studio-komunikasi-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()) + ".txt") {
            text.toByteArray(Charsets.UTF_8)
        }
    }

    fun say(message: String?) {
        if (message.isNullOrBlank()) return
        viewModelScope.launch {
            snackbar.currentSnackbarData?.dismiss()
            snackbar.showSnackbar(message)
        }
    }

    fun acceptDisclaimer() {
        disclaimerAccepted = true
        prefs.edit().putBoolean(KEY_DISCLAIMER, true).apply()
    }

    private fun displayName(uri: Uri): String? =
        try {
            ctx.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        } catch (e: Exception) {
            null
        }

    /** Membaca stream sampai [limit] byte; null bila isinya lebih besar dari batas. */
    private fun readLimited(input: InputStream, limit: Int): ByteArray? {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > limit) return null
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun readUri(uri: Uri, limit: Int): ByteArray? =
        try {
            ctx.contentResolver.openInputStream(uri)?.use { readLimited(it, limit) }
        } catch (e: IOException) {
            null
        } catch (e: SecurityException) {
            null
        }

    // ================================================================== ekspor

    fun completeExport(uri: Uri?) {
        val p = pendingExport
        pendingExport = null
        if (uri == null || p == null) return
        io {
            val bytes = p.producer()
            if (bytes == null) {
                say("Data untuk diekspor tidak tersedia.")
                return@io
            }
            try {
                val out = ctx.contentResolver.openOutputStream(uri, "w")
                if (out == null) {
                    say("Tidak bisa membuka lokasi tujuan.")
                } else {
                    out.use { it.write(bytes) }
                    say("Tersimpan: ${p.name} (${bytes.size} byte).")
                }
            } catch (e: IOException) {
                say("Gagal menulis file: ${e.message}")
            } catch (e: SecurityException) {
                say("Izin menulis ditolak: ${e.message}")
            }
        }
    }

    // ================================================================== profil

    fun selectProfile(id: String?) {
        selectedProfileId = id
        val e = prefs.edit()
        if (id == null) e.remove(KEY_PROFILE) else e.putString(KEY_PROFILE, id)
        e.apply()
        refreshDetail()
    }

    fun addProfile(manufacturer: String, model: String, variant: String) {
        viewModelScope.launch {
            val result = repo.addUserProfile(manufacturer, model, variant)
            val profile = result.getOrNull()
            if (profile != null) {
                registry = repo.loadRegistry()
                say("Profil ditambahkan: ${profile.displayName} (status: Belum didukung).")
            } else {
                say(result.exceptionOrNull()?.message ?: "Gagal menambah profil.")
            }
        }
    }

    // ================================================================== file ECU

    fun refreshFiles() {
        io {
            val list = files.list()
            withContext(Dispatchers.Main) { fileList = list }
        }
    }

    fun importFile(uri: Uri) {
        io {
            val name = displayName(uri) ?: "tanpa-nama.bin"
            val bytes = readUri(uri, EcuFileManager.MAX_FILE_BYTES)
            if (bytes == null) {
                say("File tidak bisa dibaca atau lebih besar dari ${EcuFileManager.MAX_FILE_BYTES / 1024 / 1024} MiB.")
                return@io
            }
            when (val r = files.import(name, bytes, FileOrigin.USER_IMPORT, selectedProfileId)) {
                is ImportResult.Imported -> {
                    say("Tersimpan sebagai backup original (hanya-baca).")
                    withContext(Dispatchers.Main) { selectFile(r.record.sha256) }
                }
                is ImportResult.Duplicate -> {
                    say("File identik sudah ada; tidak disimpan ulang.")
                    withContext(Dispatchers.Main) { selectFile(r.record.sha256) }
                }
                is ImportResult.Rejected -> say(r.reason)
            }
            refreshFiles()
        }
    }

    fun createSimulatedFile() {
        io {
            when (val r = files.import("SIMULASI-dummy.bin", Simulation.dummyFileBytes(), FileOrigin.SIMULATION)) {
                is ImportResult.Imported -> {
                    say("File SIMULASI dibuat. Isinya buatan, bukan data ECU.")
                    withContext(Dispatchers.Main) { selectFile(r.record.sha256) }
                }
                is ImportResult.Duplicate -> withContext(Dispatchers.Main) { selectFile(r.record.sha256) }
                is ImportResult.Rejected -> say(r.reason)
            }
            refreshFiles()
        }
    }

    fun selectFile(sha: String?) {
        selectedSha = sha
        hexOffset = 0
        hexSource = HexSource.ORIGINAL
        refreshDetail()
    }

    fun updateHexSource(source: HexSource) {
        hexSource = source
        hexOffset = 0
        refreshDetail()
    }

    fun hexMove(delta: Int) {
        hexOffset = (hexOffset + delta).coerceAtLeast(0)
        refreshDetail()
    }

    fun hexGoto(text: String) {
        val off = HexDump.parseOffset(text)
        if (off == null) {
            say("Offset tidak valid. Contoh: 0x1F0 atau 496.")
            return
        }
        hexOffset = off
        refreshDetail()
    }

    fun refreshDetail() {
        val sha = selectedSha
        detailJob?.cancel()
        if (sha == null) {
            detail = null
            return
        }
        val profile = selectedProfile
        val source = hexSource
        val wanted = hexOffset
        detailJob = viewModelScope.launch(Dispatchers.IO) {
            val record = files.get(sha)
            if (record == null) {
                withContext(Dispatchers.Main) { detail = null }
                return@launch
            }
            val integrity = files.verify(sha)
            val original = files.readOriginalVerified(sha)
            val working = if (integrity.workingPresent) files.readWorkingCopy(sha) else null
            val checked = working ?: original
            val checkedName = if (working != null) "salinan kerja" else "original"
            val check = checked?.let { FileCompatibility.check(it, profile) }
            val view = if (source == HexSource.WORKING && working != null) working else (original ?: working)

            val hex: String
            val off: Int
            val size: Int
            if (view == null) {
                hex = "Original rusak atau hilang: hash tidak cocok. Isi tidak ditampilkan."
                off = 0
                size = record.sizeBytes.toInt()
            } else {
                size = view.size
                off = (wanted.coerceIn(0, size - 1) / 16) * 16
                hex = HexDump.format(view, off, 256)
            }
            withContext(Dispatchers.Main) {
                hexOffset = off
                detail = FileDetail(record, integrity, check, checkedName, hex, off, size, source)
            }
        }
    }

    fun createWorkingCopy() {
        val sha = selectedSha ?: return
        io {
            val r = files.createWorkingCopy(sha)
            say(r.message)
            refreshDetail()
        }
    }

    fun restoreWorkingCopy() {
        val sha = selectedSha ?: return
        io {
            val r = files.restoreWorkingCopy(sha)
            say(r.message)
            refreshDetail()
        }
    }

    fun exportOriginal() {
        val sha = selectedSha ?: return
        val rec = fileList.firstOrNull { it.sha256 == sha } ?: return
        pendingExportFor("backup-" + rec.displayName) { files.readOriginalVerified(sha) }
    }

    fun exportWorking() {
        val sha = selectedSha ?: return
        val rec = fileList.firstOrNull { it.sha256 == sha } ?: return
        pendingExportFor("kerja-" + rec.displayName) { files.readWorkingCopy(sha) }
    }

    private fun pendingExportFor(name: String, producer: () -> ByteArray?) {
        pendingExport = PendingExport(name, producer)
        pendingExportName = name
    }

    fun consumePendingExportName(): String? {
        val n = pendingExportName
        pendingExportName = null
        return n
    }

    fun patchWorking(offsetText: String, hexText: String) {
        val sha = selectedSha ?: return
        val offset = HexDump.parseOffset(offsetText)
        val patch = HexDump.parse(hexText)
        if (offset == null) {
            say("Offset tidak valid.")
            return
        }
        if (patch == null) {
            say("Byte tidak valid. Contoh: 55 AA 10")
            return
        }
        val profile = selectedProfile
        io {
            val working = files.readWorkingCopy(sha)
            if (working == null) {
                say("Buat salinan kerja terlebih dahulu.")
                return@io
            }
            when (val r = EcuFileEditor.patch(working, profile, offset, patch)) {
                is EditResult.Rejected -> say(r.reason)
                is EditResult.Ok -> {
                    val saved: OpResult = files.saveWorkingCopy(sha, r.bytes)
                    say(if (saved.ok) "Byte ditulis ke salinan kerja; checksum dihitung ulang." else saved.message)
                }
            }
            refreshDetail()
        }
    }

    // ================================================================== mapping

    fun mapAct(block: MapEditorSession.() -> OpResult) {
        val s = mapSession ?: return
        val r = s.block()
        mapRev++
        if (!r.ok) say(r.message)
    }

    fun openSimMap(kind: MapKind) {
        val table = when (kind) {
            MapKind.FUEL -> Simulation.fuelCorrection()
            MapKind.IGNITION -> Simulation.ignitionAdvance()
            MapKind.AFR_TARGET -> Simulation.afrTarget()
            MapKind.OTHER -> return
        }
        mapSession = MapEditorSession(table, MapOrigin.SIMULASI)
        mapRev++
    }

    fun closeMap() {
        mapSession = null
        mapRev++
    }

    fun importMap(uri: Uri) {
        io {
            val bytes = readUri(uri, 4 * 1024 * 1024)
            if (bytes == null) {
                say("File mapping tidak bisa dibaca atau terlalu besar.")
                return@io
            }
            try {
                val s = MapEditorSession.fromText(String(bytes, Charsets.UTF_8))
                withContext(Dispatchers.Main) {
                    mapSession = s
                    mapRev++
                }
                say("Mapping diimpor (asal: ${s.origin.name}).")
            } catch (e: Exception) {
                say(e.message ?: "File mapping tidak valid.")
            }
        }
    }

    fun exportCurrentMap() {
        val s = mapSession ?: return
        val text = s.exportText()
        val safe = s.table.name.replace(Regex("[^A-Za-z0-9._-]+"), "_")
        pendingExportFor("$safe.ecumap") { text.toByteArray(Charsets.UTF_8) }
    }

    fun saveCurrentMap() {
        val s = mapSession ?: return
        val entity = SavedMapEntity(
            id = s.savedId ?: 0L,
            name = s.table.name,
            origin = s.origin.name,
            profileId = selectedProfileId,
            baseContent = MapCodec.encode(s.original, s.origin),
            content = s.exportText(),
            updatedAtMs = System.currentTimeMillis()
        )
        viewModelScope.launch {
            val id = db.savedMaps().upsert(entity)
            s.savedId = id
            refreshSavedMaps()
            say("Mapping tersimpan di perangkat (riwayat undo tidak ikut tersimpan).")
        }
    }

    fun refreshSavedMaps() {
        viewModelScope.launch { savedMaps = db.savedMaps().all() }
    }

    fun openSavedMap(entity: SavedMapEntity) {
        try {
            val s = MapEditorSession.fromTexts(entity.baseContent, entity.content)
            s.savedId = entity.id
            mapSession = s
            mapRev++
        } catch (e: Exception) {
            say("Data tersimpan tidak valid: ${e.message}")
        }
    }

    fun deleteSavedMap(entity: SavedMapEntity) {
        viewModelScope.launch {
            db.savedMaps().delete(entity.id)
            if (mapSession?.savedId == entity.id) mapSession?.savedId = null
            refreshSavedMaps()
        }
    }

    // ================================================================== idle

    private fun loadIdleSession(): CurveEditorSession {
        val base = Simulation.idleTargetRpm()
        val session = CurveEditorSession(base)
        val saved = prefs.getString(KEY_IDLE, null)?.split(',')?.mapNotNull { it.trim().toDoubleOrNull() }
        if (saved != null && saved.size == base.size) {
            try {
                var c = base
                for ((i, v) in saved.withIndex()) c = c.withValue(i, v)
                session.restore(c)
            } catch (e: IllegalArgumentException) {
                // data tersimpan tidak valid: pakai kurva bawaan
            }
        }
        return session
    }

    fun idleAct(block: CurveEditorSession.() -> OpResult) {
        val s = idleSession
        val r = s.block()
        idleRev++
        if (!r.ok) say(r.message)
        prefs.edit().putString(KEY_IDLE, s.curve.values().joinToString(",")).apply()
    }

    // ================================================================== koneksi

    fun hasBluetoothPermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    fun refreshAdapters() {
        usbEntries = scanner.usbDevices()
        btPermission = hasBluetoothPermission()
        if (btPermission) {
            val r = scanner.bondedBluetooth()
            btEntries = r.getOrDefault(emptyList())
            btError = r.exceptionOrNull()?.message
            btError?.let { logComm(CommLevel.ERROR, "Daftar Bluetooth gagal dimuat: $it") }
        } else {
            btEntries = emptyList()
            btError = null
        }
    }

    fun requestUsbPermission(device: UsbDevice) {
        val manager = usbManager ?: return
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
        val pi = PendingIntent.getBroadcast(ctx, 0, Intent(USB_PERMISSION_ACTION).setPackage(ctx.packageName), flags)
        manager.requestPermission(device, pi)
    }

    fun connectAdapter(descriptor: AdapterDescriptor) {
        val baud = baudText.trim().toIntOrNull()
        if (descriptor.kind == TransportKind.USB_HOST && (baud == null || baud !in 300..4_000_000)) {
            say("Baud rate tidak valid (300 sampai 4000000).")
            return
        }
        lastAdapter = descriptor
        logComm(CommLevel.INFO, "Menghubungkan adapter: ${descriptor.displayName}")
        busyIo {
            rxJob?.cancel()
            if (baud != null) usbDriver?.baudRate = baud
            val s = connection.connectAdapter(descriptor)
            withContext(Dispatchers.Main) {
                connState = s
                if (s.mode == SessionMode.ADAPTER_LINK_ONLY) startRx()
                say(s.message)
                logComm(if (s.mode == SessionMode.ADAPTER_LINK_ONLY) CommLevel.INFO else CommLevel.ERROR, s.message ?: "Status koneksi: ${s.mode}")
            }
        }
    }

    /** Menghubungkan ulang adapter yang terakhir dipakai (setelah terputus atau kabel dicabut-pasang). */
    fun reconnectLast() {
        val d = lastAdapter
        if (d == null) {
            say("Belum ada adapter yang pernah dihubungkan pada sesi ini.")
            return
        }
        connectAdapter(d)
    }

    fun attachEcu() {
        val profile = selectedProfile
        if (profile == null) {
            say("Pilih profil ECU terlebih dahulu.")
            return
        }
        busyIo {
            val s = connection.attachEcu(profile)
            withContext(Dispatchers.Main) {
                connState = s
                say(s.message)
                logComm(if (s.mode == SessionMode.ECU_REAL) CommLevel.INFO else CommLevel.WARN, s.message ?: "Status koneksi: ${s.mode}")
            }
        }
    }

    fun startSimulation() {
        val s = connection.startSimulation()
        connState = s
        if (s.mode == SessionMode.SIMULATION) startLive() else say(s.message)
    }

    fun disconnect() {
        stopLive()
        stopLogging()
        rxJob?.cancel()
        busyIo {
            val s = connection.disconnect()
            withContext(Dispatchers.Main) {
                connState = s
                rxText = ""
                say("Terputus.")
                logComm(CommLevel.INFO, "Sesi diputuskan oleh pengguna.")
            }
        }
    }

    private fun startRx() {
        val transport = connection.activeTransport ?: return
        rxText = ""
        rxJob?.cancel()
        rxJob = viewModelScope.launch(Dispatchers.IO) {
            val buf = ByteArray(256)
            while (isActive) {
                var failure: String? = null
                val n = try {
                    transport.read(buf, 200)
                } catch (e: IOException) {
                    failure = e.message ?: "kesalahan I/O"
                    -1
                }
                if (n < 0) {
                    // Jalur berhenti (kabel dicabut, adapter mati, atau soket tertutup): catat dan beri tahu pengguna.
                    // Bila pembacaan dibatalkan oleh pengguna (isActive false) itu bukan kegagalan; jangan dilaporkan.
                    if (isActive) {
                        logComm(CommLevel.ERROR, "Pembacaan adapter berhenti: ${failure ?: "jalur ditutup"}")
                        say("Pembacaan adapter berhenti. Periksa kabel/koneksi, lalu hubungkan ulang.")
                    }
                    break
                }
                if (n > 0) {
                    val line = buildString {
                        for (i in 0 until n) append(String.format(Locale.ROOT, "%02X ", buf[i].toInt() and 0xFF))
                    }
                    withContext(Dispatchers.Main) { rxText = (rxText + line).takeLast(4000) }
                }
            }
        }
    }

    fun clearRx() {
        rxText = ""
    }

    // ================================================================== live data & log

    private fun startLive() {
        liveBuffer.clear()
        val t0 = SystemClock.elapsedRealtime()
        liveJob?.cancel()
        liveJob = viewModelScope.launch {
            while (isActive) {
                val sample = SimLive.sample(SystemClock.elapsedRealtime() - t0)
                liveBuffer.append(sample)
                try {
                    logger?.append(sample)
                } catch (e: IOException) {
                    stopLogging()
                    say("Logging dihentikan: ${e.message}")
                }
                liveRev++
                delay(100)
            }
        }
    }

    private fun stopLive() {
        liveJob?.cancel()
        liveJob = null
    }

    fun startLogging() {
        if (connState.mode != SessionMode.SIMULATION) {
            say("Logging saat ini hanya untuk mode SIMULASI.")
            return
        }
        if (logger != null) return
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date())
        val name = "sim-$stamp.csv"
        try {
            logger = LiveDataLogger(File(logsDir, name), LiveDataLogger.MODE_SIM, SimLive.channels)
            loggingFileName = name
        } catch (e: IOException) {
            say("Gagal membuat file log: ${e.message}")
        }
    }

    fun stopLogging() {
        val l = logger ?: return
        logger = null
        loggingFileName = null
        try {
            l.close()
        } catch (e: IOException) {
            say("Gagal menutup log: ${e.message}")
        }
        refreshLogs()
    }

    fun refreshLogs() {
        io {
            val list = (logsDir.listFiles { f -> f.isFile && f.name.endsWith(".csv") } ?: emptyArray())
                .sortedByDescending { it.lastModified() }
            withContext(Dispatchers.Main) { logFiles = list }
        }
    }

    fun exportLog(file: File) {
        pendingExportFor(file.name) { if (file.exists()) file.readBytes() else null }
    }

    fun deleteLog(file: File) {
        if (file.name == loggingFileName) {
            say("Hentikan logging terlebih dahulu sebelum menghapus file ini.")
            return
        }
        io {
            file.delete()
            noteFile(file).delete()
            withContext(Dispatchers.Main) {
                if (analysisA?.file == file) {
                    analysisA = null
                    analysisNote = ""
                }
                if (analysisB?.file == file) analysisB = null
            }
            refreshLogs()
        }
    }

    // ================================================================== analisis log

    private fun noteFile(log: File) = File(log.parentFile, log.name + ".note.txt")

    /** Memuat log untuk dianalisis; [asComparison] menaruhnya sebagai log pembanding (B). Log rusak ditolak dengan pesan. */
    fun loadAnalysis(file: File, asComparison: Boolean) {
        busyIo {
            try {
                val data = LiveDataLogReader.read(file)
                val note = if (asComparison) "" else noteFile(file).takeIf { it.exists() }?.readText(Charsets.UTF_8) ?: ""
                withContext(Dispatchers.Main) {
                    if (asComparison) {
                        analysisB = LoadedLog(file, data)
                    } else {
                        analysisA = LoadedLog(file, data)
                        analysisNote = note
                    }
                }
            } catch (e: IllegalArgumentException) {
                say("Log tidak bisa dibaca: ${e.message}")
            } catch (e: IOException) {
                say("Gagal membaca log: ${e.message}")
            }
        }
    }

    fun clearAnalysisComparison() {
        analysisB = null
    }

    fun saveAnalysisNote(text: String) {
        val a = analysisA ?: return
        io {
            try {
                noteFile(a.file).writeText(text, Charsets.UTF_8)
                withContext(Dispatchers.Main) { analysisNote = text }
                say("Catatan disimpan.")
            } catch (e: IOException) {
                say("Gagal menyimpan catatan: ${e.message}")
            }
        }
    }

    fun exportAnalysisReport(note: String) {
        val a = analysisA ?: return
        val b = analysisB
        val report = AnalysisReport.build(a.file.name, a.data, note, b?.let { it.file.name to it.data })
        pendingExportFor(a.file.name.removeSuffix(".csv") + "-analisis.txt") { report.toByteArray(Charsets.UTF_8) }
    }

    // ================================================================== RPM tester

    /** Menjalankan satu perubahan pada penguji RPM; pesan penolakan ditampilkan, tidak ditelan. */
    fun rpmAct(block: RpmTester.() -> RpmTester.Result) {
        val r = rpmTester.block()
        rpmRev++
        if (!r.ok) say(r.message)
        if (rpmTester.running) ensureRpmLoop()
    }

    fun rpmStop() {
        rpmTester.stop()
        rpmJob?.cancel()
        rpmJob = null
        rpmRev++
    }

    fun rpmReset() {
        rpmTester.reset()
        rpmJob?.cancel()
        rpmJob = null
        rpmRev++
    }

    private fun ensureRpmLoop() {
        if (rpmJob?.isActive == true) return
        rpmJob = viewModelScope.launch {
            var last = SystemClock.elapsedRealtime()
            while (isActive && rpmTester.running) {
                delay(50)
                val now = SystemClock.elapsedRealtime()
                // Batasi lompatan waktu (misalnya setelah aplikasi dijeda) agar jarum tidak melonjak.
                rpmTester.step((now - last).coerceIn(1L, 250L))
                last = now
                rpmRev++
            }
        }
    }

    override fun onCleared() {
        rpmJob?.cancel()
        stopLive()
        try {
            logger?.close()
        } catch (_: IOException) {
        }
        logger = null
        rxJob?.cancel()
        try {
            connection.disconnect()
        } catch (_: Exception) {
        }
        try {
            ctx.unregisterReceiver(usbReceiver)
        } catch (_: IllegalArgumentException) {
        }
        db.close()
    }

    companion object {
        private const val USB_PERMISSION_ACTION = "com.ecustudio.mobile.USB_PERMISSION"
        private const val KEY_DISCLAIMER = "disclaimer_ok"
        private const val KEY_PROFILE = "selected_profile"
        private const val KEY_IDLE = "idle_values"
    }
}
