package com.bbdyno.hyroxsim.core.domain.pace

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class PaceDataTest {

    @Test
    fun bundledSnapshotIsCompleteAndValid() {
        val snapshot = PaceDataLoader.loadBundled()
        assertTrue(snapshot.isComplete)
        assertEquals(PaceDataOrigin.Bundled, snapshot.origin)
        assertEquals(PaceDataLoader.bundledManifest().datasetVersion, snapshot.datasetVersion)
        assertEquals("2026.09.15", snapshot.datasetVersion)
        for (division in HyroxDivision.entries) {
            assertEquals(division, snapshot.dataset(division).division)
        }
    }

    @Test
    fun componentsAddUpToTheGoal() {
        val dataset = PaceDataLoader.loadBundled().dataset(HyroxDivision.WomenOpenSingle)
        for (goal in listOf(4200, 5000, 5431, 6789)) {
            val split = dataset.componentsForGoalSeconds(goal)
            assertEquals(split.overallSeconds, split.runRoxSeconds + split.stationTotalSeconds)
            if (dataset.coversGoalSeconds(goal)) assertEquals(goal, split.overallSeconds)
        }
    }

    @Test
    fun aBrokenTableIsRejected() {
        val good = PaceDataLoader.loadBundled().dataset(HyroxDivision.MenOpenSingle)
        // 다른 디비전이라고 주장하는 파일.
        assertThrows(PaceDatasetValidationException::class.java) {
            PaceDatasetValidator.validate(good, expecting = HyroxDivision.WomenOpenSingle)
        }
        // 매니페스트가 약속한 버전과 다른 파일.
        assertThrows(PaceDatasetValidationException::class.java) {
            PaceDatasetValidator.validate(good, datasetVersion = "2099.01.01")
        }
        // 구간 합이 완주 기록과 안 맞는 표.
        val shifted = good.copy(overallS = good.overallS.map { it + 1 })
        assertThrows(PaceDatasetValidationException::class.java) { PaceDatasetValidator.validate(shifted) }
        // 모르는 스키마.
        assertThrows(PaceDatasetValidationException::class.java) {
            PaceDatasetValidator.validate(good.copy(schemaVersion = 5))
        }
        // 한 디비전이 깨지면 묶음 전체를 거부한다.
        assertThrows(PaceDatasetValidationException::class.java) {
            PaceDataSnapshot.create("2026.09.15", PaceDataOrigin.Cached, mapOf(HyroxDivision.MenOpenSingle to shifted))
        }
    }

    @Test
    fun manifestRejectsUnsafeOrIncompleteCatalogues() {
        val manifest = PaceDataLoader.bundledManifest()
        assertEquals(9, manifest.validatedFiles().size)

        fun withFirst(file: PaceDataManifestFile) = manifest.copy(files = listOf(file) + manifest.files.drop(1))
        val first = manifest.files.first()

        assertThrows(PaceDataManifestException::class.java) {
            withFirst(first.copy(name = "../../etc/menOpenDouble.json")).validatedFiles()
        }
        assertThrows(PaceDataManifestException::class.java) {
            withFirst(first.copy(sha256 = "ABC")).validatedFiles()
        }
        assertThrows(PaceDataManifestException::class.java) {
            withFirst(first.copy(bytes = 50_000_000)).validatedFiles()
        }
        assertThrows(PaceDataManifestException::class.java) {
            manifest.copy(files = manifest.files.drop(1)).validatedFiles()
        }
        assertThrows(PaceDataManifestException::class.java) {
            manifest.copy(revoked = listOf(manifest.datasetVersion)).validatedFiles()
        }
        assertThrows(PaceDataManifestException::class.java) {
            manifest.copy(schemaVersion = 5).validatedFiles()
        }
    }

    @Test
    fun safePathCheck() {
        assertTrue(PaceDataManifest.isSafeRelativePath("v4/2026.09.15/menOpenSingle.json"))
        assertFalse(PaceDataManifest.isSafeRelativePath("/etc/passwd.json"))
        assertFalse(PaceDataManifest.isSafeRelativePath("v4/../x.json"))
        assertFalse(PaceDataManifest.isSafeRelativePath("https://evil.example/x.json"))
        assertFalse(PaceDataManifest.isSafeRelativePath("v4//x.json"))
        assertFalse(PaceDataManifest.isSafeRelativePath("v4/x.txt"))
    }

    /** 숫자로 비교해야 한다. 문자열 비교면 "2026.9.7" 이 "2026.09.15" 보다 뒤가 된다. */
    @Test
    fun versionOrderingIsNumeric() {
        assertTrue(PaceDataVersion.isNewer("2026.10.01", "2026.09.15"))
        assertFalse(PaceDataVersion.isNewer("2026.9.7", "2026.09.15"))
        assertFalse(PaceDataVersion.isNewer("2026.09.15", "2026.09.15"))
        assertTrue(PaceDataVersion.isNewer("2027.01.01", "2026.12.31"))
    }
}
