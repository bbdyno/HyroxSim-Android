package com.bbdyno.hyroxsim.core.pacedata

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataOrigin
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

private const val BASE = "https://example.test/pace"
private const val BUNDLED = "2026.09.15"

/** 번들 스냅샷을 다른 버전으로 다시 찍어 낸 가짜 서버. */
private class FakeServer(version: String, revoked: List<String> = emptyList()) : PaceDataHttpClient {
    val files = mutableMapOf<String, ByteArray>()
    val requests = mutableListOf<String>()
    var offline = false

    init {
        val entries = HyroxDivision.entries.joinToString(",") { division ->
            val text = resource("pace/v4/$BUNDLED/${division.raw}.json")
                .replace(Regex("\"dataset_version\"\\s*:\\s*\"[^\"]+\""), "\"dataset_version\":\"$version\"")
            val bytes = text.encodeToByteArray()
            val name = "v4/$version/${division.raw}.json"
            files["$BASE/$name"] = bytes
            """{"name":"$name","sha256":"${sha256(bytes)}","bytes":${bytes.size}}"""
        }
        val revokedJson = revoked.joinToString(",") { "\"$it\"" }
        files["$BASE/manifest.json"] = (
            """{"manifest_version":1,"published_at":"2026-11-01","dataset_version":"$version",""" +
                """"schema_version":4,"files":[$entries],"revoked":[$revokedJson]}"""
            ).encodeToByteArray()
    }

    override fun get(url: String, maxBytes: Int): ByteArray {
        requests += url
        if (offline) throw IOException("no network")
        val bytes = files[url] ?: throw IOException("404 $url")
        if (bytes.size > maxBytes) throw IOException("too large")
        return bytes
    }

    companion object {
        fun resource(path: String): String =
            FakeServer::class.java.classLoader!!.getResourceAsStream(path)!!.bufferedReader().use { it.readText() }

        fun sha256(bytes: ByteArray): String =
            MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

private class MemoryLog : PaceDataRefreshLog {
    override var lastSuccessEpochMs = 0L
    override var lastFailureEpochMs = 0L
}

class PaceDataRepositoryTest {

    private lateinit var root: File
    private val cacheDir get() = File(root, "pace-cache")
    private var now = 1_800_000_000_000L
    private val log = MemoryLog()
    private val config = PaceDataConfiguration(manifestUrl = "$BASE/manifest.json")

    @Before
    fun setUp() {
        root = Files.createTempDirectory("pace-test").toFile()
    }

    @After
    fun tearDown() {
        root.deleteRecursively()
    }

    private fun repository(server: PaceDataHttpClient) =
        PaceDataRepository(cacheDir, server, log, config, clock = { now })

    @Test
    fun startsOnTheBundledSnapshot() {
        val repo = repository(FakeServer("2026.11.01"))
        assertEquals(BUNDLED, repo.current.datasetVersion)
        assertEquals(PaceDataOrigin.Bundled, repo.current.origin)
        assertTrue(repo.current.isComplete)
    }

    @Test
    fun newerCatalogueIsDownloadedValidatedAndKeptAcrossRestarts() = runTest {
        val server = FakeServer("2026.11.01")
        val repo = repository(server)

        val result = repo.refreshIfNeeded()

        assertEquals(PaceDataRefreshResult.Updated("2026.11.01"), result)
        assertEquals("2026.11.01", repo.current.datasetVersion)
        assertEquals(PaceDataOrigin.Cached, repo.current.origin)
        assertEquals("2026.11.01", repo.dataset(HyroxDivision.MixedDouble)?.datasetVersion)
        assertEquals(10, server.requests.size) // 목록 1 + 디비전 9

        // 앱을 다시 켠 것처럼 새로 만든다. 네트워크 없이도 받아 둔 표를 쓴다.
        val offline = FakeServer("2026.11.01").apply { offline = true }
        val restarted = repository(offline)
        assertEquals("2026.11.01", restarted.current.datasetVersion)
        assertTrue(offline.requests.isEmpty())
    }

    @Test
    fun sameVersionIsLeftAlone_andNothingIsDownloaded() = runTest {
        val server = FakeServer(BUNDLED)
        val repo = repository(server)
        assertEquals(PaceDataRefreshResult.UpToDate, repo.refreshIfNeeded())
        assertEquals(listOf("$BASE/manifest.json"), server.requests)
        assertEquals(PaceDataOrigin.Bundled, repo.current.origin)
    }

    @Test
    fun offlineNeverCrashes_andKeepsTheBundledSnapshot() = runTest {
        val repo = repository(FakeServer("2026.11.01").apply { offline = true })
        val result = repo.refreshIfNeeded()
        assertTrue(result is PaceDataRefreshResult.Failed)
        assertEquals(BUNDLED, repo.current.datasetVersion)
        assertFalse(cacheDir.exists())
    }

    @Test
    fun tamperedFileRejectsTheWholeUpdate() = runTest {
        val server = FakeServer("2026.11.01")
        // 길이는 같고 내용만 다른 파일 — 체크섬에서 걸린다.
        val key = "$BASE/v4/2026.11.01/womenProSingle.json"
        val original = server.files.getValue(key)
        server.files[key] = original.copyOf().also { it[it.size / 2] = (it[it.size / 2] + 1).toByte() }

        val result = repository(server).let { repo ->
            repo.refreshIfNeeded().also {
                assertEquals(BUNDLED, repo.current.datasetVersion)
            }
        }
        assertTrue(result is PaceDataRefreshResult.Failed)
        assertFalse("nothing half-installed", cacheDir.exists())
    }

    /** 체크섬은 맞지만 표가 틀린 경우 (잘못된 빌드). 검증에서 걸린다. */
    @Test
    fun invalidTableRejectsTheWholeUpdate() = runTest {
        val server = FakeServer("2026.11.01")
        val key = "$BASE/v4/2026.11.01/menOpenSingle.json"
        val broken = server.files.getValue(key).decodeToString()
            .replaceFirst(Regex("\"division\"\\s*:\\s*\"menOpenSingle\""), "\"division\":\"menProSingle\"")
            .encodeToByteArray()
        assertFalse(broken.contentEquals(server.files.getValue(key)))
        server.files[key] = broken
        val manifestKey = "$BASE/manifest.json"
        val oldEntry = Regex("""\{"name":"v4/2026\.11\.01/menOpenSingle\.json"[^}]*\}""")
        server.files[manifestKey] = server.files.getValue(manifestKey).decodeToString().replace(
            oldEntry,
            """{"name":"v4/2026.11.01/menOpenSingle.json","sha256":"${FakeServer.sha256(broken)}","bytes":${broken.size}}""",
        ).encodeToByteArray()

        val repo = repository(server)
        assertTrue(repo.refreshIfNeeded() is PaceDataRefreshResult.Failed)
        assertEquals(BUNDLED, repo.current.datasetVersion)
        assertFalse(cacheDir.exists())
    }

    @Test
    fun checksAreThrottled_butFailuresRetrySooner() = runTest {
        val server = FakeServer(BUNDLED)
        val repo = repository(server)
        repo.refreshIfNeeded()
        assertEquals(PaceDataRefreshResult.Skipped, repo.refreshIfNeeded())
        now += 23 * 3_600_000L
        assertEquals(PaceDataRefreshResult.Skipped, repo.refreshIfNeeded())
        now += 2 * 3_600_000L
        assertEquals(PaceDataRefreshResult.UpToDate, repo.refreshIfNeeded())

        server.offline = true
        now += 25 * 3_600_000L
        assertTrue(repo.refreshIfNeeded() is PaceDataRefreshResult.Failed)
        now += 30 * 60_000L
        assertEquals(PaceDataRefreshResult.Skipped, repo.refreshIfNeeded())
        server.offline = false
        now += 31 * 60_000L
        assertEquals(PaceDataRefreshResult.UpToDate, repo.refreshIfNeeded())
        // 강제 확인은 주기를 무시한다.
        assertEquals(PaceDataRefreshResult.UpToDate, repo.refreshIfNeeded(force = true))
    }

    @Test
    fun corruptCacheFallsBackToBundled() = runTest {
        repository(FakeServer("2026.11.01")).refreshIfNeeded()
        File(cacheDir, "rowing.json").delete()
        File(cacheDir, "${HyroxDivision.MenProDouble.raw}.json").writeText("{ not json")

        val repo = repository(FakeServer("2026.11.01").apply { offline = true })
        assertEquals(BUNDLED, repo.current.datasetVersion)
        assertFalse("the broken cache is removed", cacheDir.exists())
    }

    @Test
    fun revokedDownloadedVersionDropsBackToBundled() = runTest {
        repository(FakeServer("2026.11.01")).refreshIfNeeded()
        // 서버가 그 버전을 철회하고 번들 버전으로 되돌렸다.
        val repo = repository(FakeServer(BUNDLED, revoked = listOf("2026.11.01")))
        assertEquals("2026.11.01", repo.current.datasetVersion)

        repo.refreshIfNeeded(force = true)

        assertEquals(BUNDLED, repo.current.datasetVersion)
        assertEquals(PaceDataOrigin.Bundled, repo.current.origin)
        assertFalse(cacheDir.exists())
    }

    @Test
    fun plaintextManifestUrlIsRefused() = runTest {
        val server = FakeServer("2026.11.01")
        val repo = PaceDataRepository(
            cacheDir, server, MemoryLog(), PaceDataConfiguration(manifestUrl = "http://example.test/pace/manifest.json"),
        )
        assertTrue(repo.refreshIfNeeded() is PaceDataRefreshResult.Failed)
        assertTrue(server.requests.isEmpty())
    }
}
