package com.ecustudio.mobile.data

import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.EcuProfile
import com.ecustudio.core.profile.ProfileRegistry
import com.ecustudio.core.profile.VarioCatalog
import com.ecustudio.core.profile.VerificationRecord

class ProfileRepository(private val db: EcuDatabase) {

    /** Memasukkan entri katalog Vario yang belum ada. Tidak menimpa profil yang sudah ada. */
    suspend fun seedCatalog() {
        val items = VarioCatalog.profiles.map { it.toEntity(builtIn = true) }
        db.profiles().insertIgnore(items)
    }

    suspend fun loadRegistry(): ProfileRegistry {
        val verifications = db.profiles().allVerifications().groupBy { it.profileId }
        val profiles = db.profiles().all().mapNotNull { e ->
            runCatching { e.toProfile(verifications[e.id].orEmpty()) }.getOrNull()
        }
        return ProfileRegistry(profiles)
    }

    /** Menambah profil baru (merek lain). Selalu mulai dari UNSUPPORTED tanpa data teknis. */
    suspend fun addUserProfile(manufacturer: String, model: String, variant: String?): Result<EcuProfile> {
        val m = manufacturer.trim()
        val mo = model.trim()
        val v = variant?.trim()?.ifBlank { null }
        if (m.isEmpty() || mo.isEmpty()) {
            return Result.failure(IllegalArgumentException("Pabrikan dan model wajib diisi."))
        }
        val id = EcuProfile.slug(listOfNotNull(m, mo, v).joinToString(" "))
        if (id.isEmpty()) return Result.failure(IllegalArgumentException("Nama tidak valid."))
        if (db.profiles().countById(id) > 0) {
            return Result.failure(IllegalArgumentException("Profil \"$id\" sudah ada."))
        }
        return runCatching {
            val profile = EcuProfile(
                id = id,
                manufacturer = m,
                model = mo,
                variant = v,
                notes = "Profil buatan pengguna. Belum ada data teknis terverifikasi."
            )
            db.profiles().insert(profile.toEntity(builtIn = false))
            profile
        }
    }
}

private fun EcuProfile.toEntity(builtIn: Boolean) = ProfileEntity(
    id = id,
    manufacturer = manufacturer,
    model = model,
    variant = variant,
    years = years,
    ecuType = ecuType,
    partNumber = partNumber,
    protocol = protocol,
    fileFormat = fileFormat,
    expectedFileSize = expectedFileSize,
    notes = notes,
    builtIn = builtIn
)

private fun ProfileEntity.toProfile(rows: List<VerificationEntity>): EcuProfile {
    val records = rows.mapNotNull { r ->
        runCatching {
            VerificationRecord(
                level = CompatibilityStatus.valueOf(r.level),
                evidenceSha256 = r.evidenceSha256,
                note = r.note,
                verifiedBy = r.verifiedBy,
                dateIso = r.dateIso
            )
        }.getOrNull()
    }
    return EcuProfile(
        id = id,
        manufacturer = manufacturer,
        model = model,
        variant = variant,
        years = years,
        ecuType = ecuType,
        partNumber = partNumber,
        protocol = protocol,
        fileFormat = fileFormat,
        expectedFileSize = expectedFileSize,
        verifications = records,
        notes = notes
    )
}
