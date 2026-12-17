package com.ecustudio.core.files

import com.ecustudio.core.checksum.Hashing
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.Properties

enum class FileOrigin { USER_IMPORT, SIMULATION }

data class EcuFileRecord(
    val sha256: String,
    val displayName: String,
    val sizeBytes: Long,
    val origin: FileOrigin,
    val importedAtMs: Long,
    val profileId: String?
)

sealed interface ImportResult {
    data class Imported(val record: EcuFileRecord) : ImportResult
    data class Duplicate(val record: EcuFileRecord) : ImportResult
    data class Rejected(val reason: String) : ImportResult
}

data class OpResult(val ok: Boolean, val message: String)

data class IntegrityReport(
    val originalPresent: Boolean,
    val originalHashMatches: Boolean,
    val workingPresent: Boolean,
    val workingDiffersFromOriginal: Boolean
) {
    val originalHealthy: Boolean get() = originalPresent && originalHashMatches
}

/**
 * Manajer file ECU. Aturan keselamatan:
 *  - Setiap file yang diimpor LANGSUNG disimpan sebagai backup ORIGINAL (nama = SHA-256 isinya), tidak pernah ditimpa.
 *  - Semua pengeditan hanya terjadi pada SALINAN KERJA; salinan kerja hanya dibuat/disimpan bila original masih utuh.
 *  - Salinan kerja harus berukuran sama dengan original (mencegah file terpotong).
 *  - Aplikasi tidak menyediakan fungsi menghapus original.
 */
class EcuFileManager(root: File, private val clock: () -> Long = { System.currentTimeMillis() }) {
    private val originalsDir = File(root, "originals")
    private val workingDir = File(root, "working")
    private val metaDir = File(root, "meta")

    init {
        for (d in listOf(originalsDir, workingDir, metaDir)) {
            d.mkdirs()
            require(d.isDirectory) { "Tidak bisa membuat folder ${d.path}" }
        }
    }

    private fun checkSha(sha: String) = require(Hashing.isSha256Hex(sha)) { "SHA-256 tidak valid." }
    private fun originalFile(sha: String): File { checkSha(sha); return File(originalsDir, "$sha.bin") }
    private fun workingFile(sha: String): File { checkSha(sha); return File(workingDir, "$sha.bin") }
    private fun metaFile(sha: String): File { checkSha(sha); return File(metaDir, "$sha.properties") }

    fun import(
        displayName: String,
        bytes: ByteArray,
        origin: FileOrigin = FileOrigin.USER_IMPORT,
        profileId: String? = null
    ): ImportResult {
        if (bytes.isEmpty()) return ImportResult.Rejected("File kosong.")
        if (bytes.size > MAX_FILE_BYTES) return ImportResult.Rejected("File terlalu besar untuk image ECU (maks ${MAX_FILE_BYTES / 1024 / 1024} MiB).")
        val sha = Hashing.sha256Hex(bytes)
        get(sha)?.let { return ImportResult.Duplicate(it) }

        val target = originalFile(sha)
        val tmp = File(originalsDir, "$sha.tmp")
        try {
            tmp.writeBytes(bytes)
            if (Hashing.sha256Hex(tmp) != sha) {
                tmp.delete()
                return ImportResult.Rejected("Verifikasi hash setelah menulis gagal; penyimpanan dibatalkan.")
            }
            if (target.exists()) {
                tmp.delete()
            } else if (!tmp.renameTo(target)) {
                tmp.delete()
                return ImportResult.Rejected("Gagal menyimpan backup original.")
            }
            target.setReadOnly()
        } catch (e: IOException) {
            tmp.delete()
            return ImportResult.Rejected("Gagal menyimpan file: ${e.message}")
        }
        val record = EcuFileRecord(sha, sanitize(displayName), bytes.size.toLong(), origin, clock(), profileId)
        writeMeta(record)
        return ImportResult.Imported(record)
    }

    fun get(sha: String): EcuFileRecord? {
        if (!Hashing.isSha256Hex(sha)) return null
        if (!originalFile(sha).exists()) return null
        return readMeta(metaFile(sha))
    }

    fun list(): List<EcuFileRecord> =
        (metaDir.listFiles { f -> f.name.endsWith(".properties") } ?: emptyArray())
            .mapNotNull { readMeta(it) }
            .filter { originalFile(it.sha256).exists() }
            .sortedByDescending { it.importedAtMs }

    /** Membaca original HANYA bila hash isinya masih cocok. */
    fun readOriginalVerified(sha: String): ByteArray? {
        val f = originalFile(sha)
        if (!f.exists()) return null
        val bytes = f.readBytes()
        return if (Hashing.sha256Hex(bytes) == sha) bytes else null
    }

    fun verify(sha: String): IntegrityReport {
        val orig = originalFile(sha)
        val work = workingFile(sha)
        val present = orig.exists()
        val matches = present && Hashing.sha256Hex(orig) == sha
        val workPresent = work.exists()
        val differs = workPresent && (!present || Hashing.sha256Hex(work) != Hashing.sha256Hex(orig))
        return IntegrityReport(present, matches, workPresent, differs)
    }

    fun hasWorkingCopy(sha: String): Boolean = workingFile(sha).exists()

    fun createWorkingCopy(sha: String): OpResult {
        val original = readOriginalVerified(sha) ?: return OpResult(false, "Original tidak ada atau rusak; salinan kerja tidak dibuat.")
        if (workingFile(sha).exists()) return OpResult(true, "Salinan kerja sudah ada.")
        return writeWorking(sha, original, "Salinan kerja dibuat dari original.")
    }

    fun readWorkingCopy(sha: String): ByteArray? = workingFile(sha).takeIf { it.exists() }?.readBytes()

    fun saveWorkingCopy(sha: String, bytes: ByteArray): OpResult {
        val original = readOriginalVerified(sha) ?: return OpResult(false, "Original tidak ada atau rusak; penyimpanan ditolak.")
        if (bytes.size != original.size) {
            return OpResult(false, "Ukuran ${bytes.size} byte tidak sama dengan original (${original.size} byte); penyimpanan ditolak.")
        }
        return writeWorking(sha, bytes, "Salinan kerja disimpan.")
    }

    fun restoreWorkingCopy(sha: String): OpResult {
        val original = readOriginalVerified(sha) ?: return OpResult(false, "Original tidak ada atau rusak; pemulihan dibatalkan.")
        return writeWorking(sha, original, "Salinan kerja dipulihkan dari original.")
    }

    private fun writeWorking(sha: String, bytes: ByteArray, okMessage: String): OpResult {
        val target = workingFile(sha)
        val tmp = File(workingDir, "$sha.tmp")
        return try {
            tmp.writeBytes(bytes)
            if (target.exists() && !target.delete()) {
                tmp.delete()
                OpResult(false, "Tidak bisa menimpa salinan kerja lama.")
            } else if (!tmp.renameTo(target)) {
                tmp.delete()
                OpResult(false, "Gagal menyimpan salinan kerja.")
            } else {
                OpResult(true, okMessage)
            }
        } catch (e: IOException) {
            tmp.delete()
            OpResult(false, "Gagal menulis salinan kerja: ${e.message}")
        }
    }

    private fun writeMeta(r: EcuFileRecord) {
        val p = Properties()
        p.setProperty("sha256", r.sha256)
        p.setProperty("name", r.displayName)
        p.setProperty("size", r.sizeBytes.toString())
        p.setProperty("origin", r.origin.name)
        p.setProperty("importedAt", r.importedAtMs.toString())
        r.profileId?.let { p.setProperty("profileId", it) }
        metaFile(r.sha256).outputStream().use { out ->
            OutputStreamWriter(out, Charsets.UTF_8).use { w -> p.store(w, null) }
        }
    }

    private fun readMeta(f: File): EcuFileRecord? {
        if (!f.exists()) return null
        return try {
            val p = Properties()
            f.inputStream().use { input -> InputStreamReader(input, Charsets.UTF_8).use { r -> p.load(r) } }
            val sha = p.getProperty("sha256") ?: return null
            if (!Hashing.isSha256Hex(sha)) return null
            EcuFileRecord(
                sha256 = sha,
                displayName = p.getProperty("name") ?: "tanpa-nama.bin",
                sizeBytes = p.getProperty("size")?.toLongOrNull() ?: return null,
                origin = FileOrigin.valueOf(p.getProperty("origin") ?: return null),
                importedAtMs = p.getProperty("importedAt")?.toLongOrNull() ?: return null,
                profileId = p.getProperty("profileId")
            )
        } catch (e: IOException) {
            null
        } catch (e: IllegalArgumentException) {
            null
        }
    }

    private fun sanitize(name: String): String {
        val cleaned = name.filter { it >= ' ' && it != '/' && it != '\\' }.trim().take(120)
        return cleaned.ifBlank { "tanpa-nama.bin" }
    }

    companion object {
        const val MAX_FILE_BYTES: Int = 64 * 1024 * 1024
    }
}
