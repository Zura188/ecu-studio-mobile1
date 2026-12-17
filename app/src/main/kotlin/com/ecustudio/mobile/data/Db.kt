package com.ecustudio.mobile.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase

@Entity(tableName = "profiles")
data class ProfileEntity(
    @PrimaryKey val id: String,
    val manufacturer: String,
    val model: String,
    val variant: String?,
    val years: String?,
    val ecuType: String?,
    val partNumber: String?,
    val protocol: String?,
    val fileFormat: String?,
    val expectedFileSize: Int?,
    val notes: String?,
    val builtIn: Boolean
)

/** Bukti verifikasi per level. Satu baris per (profil, level). */
@Entity(tableName = "verifications", primaryKeys = ["profileId", "level"])
data class VerificationEntity(
    val profileId: String,
    val level: String,
    val evidenceSha256: String?,
    val note: String,
    val verifiedBy: String,
    val dateIso: String
)

/**
 * Tabel mapping tersimpan. [baseContent] = versi ORIGINAL (pembanding before/after), [content] = versi aktif.
 * Keduanya teks MapCodec (format aplikasi, bersuma-periksa SHA-256). Riwayat undo tidak disimpan.
 */
@Entity(tableName = "saved_maps")
data class SavedMapEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val origin: String,
    val profileId: String?,
    val baseContent: String,
    val content: String,
    val updatedAtMs: Long
)

@Dao
interface ProfileDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(items: List<ProfileEntity>)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(item: ProfileEntity)

    @Query("SELECT * FROM profiles ORDER BY builtIn DESC, manufacturer, model, variant")
    suspend fun all(): List<ProfileEntity>

    @Query("SELECT * FROM verifications")
    suspend fun allVerifications(): List<VerificationEntity>

    @Query("SELECT COUNT(*) FROM profiles WHERE id = :id")
    suspend fun countById(id: String): Int
}

@Dao
interface SavedMapDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(item: SavedMapEntity): Long

    @Query("SELECT * FROM saved_maps ORDER BY updatedAtMs DESC")
    suspend fun all(): List<SavedMapEntity>

    @Query("DELETE FROM saved_maps WHERE id = :id")
    suspend fun delete(id: Long)
}

@Database(
    entities = [ProfileEntity::class, VerificationEntity::class, SavedMapEntity::class],
    version = 1,
    exportSchema = false
)
abstract class EcuDatabase : RoomDatabase() {
    abstract fun profiles(): ProfileDao
    abstract fun savedMaps(): SavedMapDao
}
