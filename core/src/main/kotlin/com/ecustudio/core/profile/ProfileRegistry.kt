package com.ecustudio.core.profile

/** Registry profil ECU di memori. Profil baru (merek lain) didaftarkan lewat [register]. */
class ProfileRegistry(initial: Collection<EcuProfile> = emptyList()) {
    private val map = LinkedHashMap<String, EcuProfile>()

    init {
        initial.forEach { register(it) }
    }

    fun register(profile: EcuProfile) {
        require(profile.id !in map) { "Profil dengan id ${profile.id} sudah ada." }
        map[profile.id] = profile
    }

    fun replace(profile: EcuProfile) {
        require(profile.id in map) { "Profil ${profile.id} belum terdaftar." }
        map[profile.id] = profile
    }

    fun get(id: String): EcuProfile? = map[id]

    fun all(): List<EcuProfile> = map.values.toList()

    fun search(query: String): List<EcuProfile> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return all()
        return all().filter { p ->
            p.displayName.lowercase().contains(q) ||
                (p.ecuType?.lowercase()?.contains(q) == true) ||
                (p.partNumber?.lowercase()?.contains(q) == true)
        }
    }

    /** Profil yang sudah minimal FILE_VERIFIED. */
    fun supported(): List<EcuProfile> =
        all().filter { it.status.level >= CompatibilityStatus.FILE_VERIFIED.level }
}
