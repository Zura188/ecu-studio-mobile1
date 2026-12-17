package com.ecustudio.core

import com.ecustudio.core.profile.CompatibilityStatus
import com.ecustudio.core.profile.EcuProfile
import com.ecustudio.core.profile.Feature
import com.ecustudio.core.profile.FeatureGate
import com.ecustudio.core.profile.ProfileRegistry
import com.ecustudio.core.profile.VarioCatalog
import com.ecustudio.core.profile.VerificationRecord
import org.junit.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProfileTest {

    @Test
    fun varioCatalogHasAllTargetsAndAllAreUnsupported() {
        val ids = VarioCatalog.profiles.map { it.id }
        assertEquals(9, ids.size)
        assertEquals(ids.size, ids.toSet().size)
        listOf(
            "honda-vario-110-fi", "honda-vario-125-fi", "honda-vario-150",
            "honda-vario-125-led-old-non-iss", "honda-vario-125-led-old-iss", "honda-vario-150-led-old",
            "honda-vario-125-led-next", "honda-vario-150-led-next", "honda-vario-160"
        ).forEach { assertTrue(it in ids, "kurang: $it") }
        // tiga target prioritas berada di urutan teratas
        assertEquals(
            listOf("honda-vario-125-led-old-non-iss", "honda-vario-125-led-old-iss", "honda-vario-150-led-old"),
            ids.take(3)
        )
    }

    @Test
    fun varioCatalogInventsNoTechnicalData() {
        for (p in VarioCatalog.profiles) {
            assertEquals(CompatibilityStatus.UNSUPPORTED, p.status, p.id)
            assertNull(p.years, p.id)
            assertNull(p.ecuType, p.id)
            assertNull(p.partNumber, p.id)
            assertNull(p.protocol, p.id)
            assertNull(p.fileFormat, p.id)
            assertNull(p.checksum, p.id)
            assertNull(p.expectedFileSize, p.id)
            assertTrue(p.readableParams.isEmpty() && p.writableParams.isEmpty(), p.id)
            assertTrue(p.verifications.isEmpty(), p.id)
        }
    }

    @Test
    fun levelsCannotBeSkipped() {
        val fresh = TestData.syntheticProfile(CompatibilityStatus.UNSUPPORTED)
        assertFailsWith<IllegalArgumentException> {
            fresh.withVerification(TestData.record(CompatibilityStatus.FILE_VERIFIED))
        }
    }

    @Test
    fun statusClimbsOneLevelAtATimeWithEvidence() {
        var p = TestData.syntheticProfile(CompatibilityStatus.UNSUPPORTED)
        for (level in CompatibilityStatus.entries.drop(1)) {
            p = p.withVerification(TestData.record(level))
            assertEquals(level, p.status)
        }
        assertFailsWith<IllegalArgumentException> {
            p.withVerification(TestData.record(CompatibilityStatus.HW_WRITE_VERIFIED))
        }
    }

    @Test
    fun statusIsDerivedAndGapsDoNotCount() {
        val gap = EcuProfile(
            id = "x", manufacturer = "T", model = "M",
            verifications = listOf(TestData.record(CompatibilityStatus.FILE_VERIFIED))
        )
        assertEquals(CompatibilityStatus.UNSUPPORTED, gap.status)
    }

    @Test
    fun verificationRecordNeedsEvidenceFromFileLevelUp() {
        assertFailsWith<IllegalArgumentException> {
            VerificationRecord(CompatibilityStatus.FILE_VERIFIED, null, "n", "v", "2026-01-01")
        }
        assertFailsWith<IllegalArgumentException> {
            VerificationRecord(CompatibilityStatus.HW_READ_VERIFIED, "bukan-hash", "n", "v", "2026-01-01")
        }
        assertFailsWith<IllegalArgumentException> {
            VerificationRecord(CompatibilityStatus.UNSUPPORTED, null, "n", "v", "2026-01-01")
        }
    }

    @Test
    fun prerequisitesAreEnforcedPerLevel() {
        val noIds = EcuProfile(id = "a", manufacturer = "T", model = "M")
        assertFailsWith<IllegalArgumentException> { noIds.withVerification(TestData.record(CompatibilityStatus.IDENTIFIED)) }

        val noFormat = EcuProfile(id = "b", manufacturer = "T", model = "M", ecuType = "X")
            .withVerification(TestData.record(CompatibilityStatus.IDENTIFIED))
        assertFailsWith<IllegalArgumentException> { noFormat.withVerification(TestData.record(CompatibilityStatus.FILE_VERIFIED)) }

        val noProtocol = EcuProfile(id = "c", manufacturer = "T", model = "M", ecuType = "X", fileFormat = "F", expectedFileSize = 8)
            .withVerification(TestData.record(CompatibilityStatus.IDENTIFIED))
            .withVerification(TestData.record(CompatibilityStatus.FILE_VERIFIED))
        assertFailsWith<IllegalArgumentException> { noProtocol.withVerification(TestData.record(CompatibilityStatus.HW_READ_VERIFIED)) }
    }

    @Test
    fun gateDeniesEverythingForUnverifiedVario() {
        val vario = VarioCatalog.profiles.first()
        for (f in Feature.entries) {
            assertFalse(FeatureGate.check(vario, f).allowed, f.name)
        }
        assertFalse(FeatureGate.check(null, Feature.FILE_MAP_EDIT).allowed)
    }

    @Test
    fun gateOpensFeaturesByLevel() {
        val fileOk = TestData.syntheticProfile(CompatibilityStatus.FILE_VERIFIED)
        assertTrue(FeatureGate.check(fileOk, Feature.FILE_MAP_EDIT).allowed)
        assertFalse(FeatureGate.check(fileOk, Feature.HW_READ).allowed)

        val readOk = TestData.syntheticProfile(CompatibilityStatus.HW_READ_VERIFIED)
        assertTrue(FeatureGate.check(readOk, Feature.HW_READ).allowed)
        assertTrue(FeatureGate.check(readOk, Feature.LIVE_DATA_REAL).allowed)
        assertFalse(FeatureGate.check(readOk, Feature.FLASH).allowed)
    }

    @Test
    fun flashingIsDeniedEvenForFullyVerifiedProfileBecauseNotImplemented() {
        val full = TestData.syntheticProfile(CompatibilityStatus.HW_WRITE_VERIFIED)
        val r = FeatureGate.check(full, Feature.FLASH)
        assertFalse(r.allowed)
        assertTrue(r.reason.contains("belum diimplementasikan"))
    }

    @Test
    fun registryRejectsDuplicatesAndSearches() {
        val reg = ProfileRegistry(VarioCatalog.profiles)
        assertFailsWith<IllegalArgumentException> { reg.register(VarioCatalog.profiles.first()) }
        assertEquals(1, reg.search("160").size)
        assertEquals(9, reg.search("").size)
        assertTrue(reg.supported().isEmpty())

        reg.register(EcuProfile(id = "yamaha-test-entry", manufacturer = "Yamaha", model = "Entri uji"))
        assertEquals(10, reg.all().size)
        assertEquals(CompatibilityStatus.UNSUPPORTED, reg.get("yamaha-test-entry")?.status)
    }

    @Test
    fun invalidProfileIdsAreRejected() {
        assertFailsWith<IllegalArgumentException> { EcuProfile(id = "../x", manufacturer = "A", model = "B") }
        assertFailsWith<IllegalArgumentException> { EcuProfile(id = "Has Space", manufacturer = "A", model = "B") }
        assertEquals("yamaha-nmax-155", EcuProfile.slug("Yamaha NMAX 155"))
    }
}
