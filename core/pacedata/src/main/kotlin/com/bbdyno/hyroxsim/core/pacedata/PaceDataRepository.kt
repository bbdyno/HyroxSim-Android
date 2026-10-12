package com.bbdyno.hyroxsim.core.pacedata

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataLoader
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataManifest
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataOrigin
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataSnapshot
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataVersion
import com.bbdyno.hyroxsim.core.domain.pace.PaceDataset
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** 대회 기록 표 목록이 있는 곳과 갱신 주기. iOS `PaceDataConfiguration` 과 같은 값이다. */
data class PaceDataConfiguration(
    /** iOS 앱이 쓰는 것과 같은 공개 주소 (GitHub Pages 가 iOS 저장소의 `docs/` 를 서빙한다). */
    val manifestUrl: String = DEFAULT_MANIFEST_URL,
    /** 확인에 성공한 뒤 다시 묻기까지. 표는 시즌에 몇 번 바뀐다. */
    val minimumRefreshIntervalMs: Long = 24 * 60 * 60 * 1000L,
    /** 확인에 실패한 뒤 다시 묻기까지. 연결이 끊겼다고 하루를 버리지 않는다. */
    val failureRetryIntervalMs: Long = 60 * 60 * 1000L,
    val requestTimeoutMs: Int = 15_000,
    /** 목록이 이보다 크다고 적은 파일은 받지 않는다. 지금 파일은 12 KB 쯤이다. */
    val maximumFileBytes: Int = 2 * 1024 * 1024,
) {
    companion object {
        const val DEFAULT_MANIFEST_URL = "https://bbdyno.github.io/HyroxSim-iOS/pace/manifest.json"
        const val MAXIMUM_MANIFEST_BYTES = 256 * 1024
    }
}

/** 네트워크를 가린 인터페이스. 테스트에서 가짜로 바꾼다. */
fun interface PaceDataHttpClient {
    /** `url` 의 본문. `maxBytes` 를 넘으면 실패한다. 실패는 예외로 알린다. */
    fun get(url: String, maxBytes: Int): ByteArray
}

/** `HttpURLConnection` 구현. https 만 받는다. */
class UrlConnectionPaceDataHttpClient(private val timeoutMs: Int = 15_000) : PaceDataHttpClient {
    override fun get(url: String, maxBytes: Int): ByteArray {
        val parsed = URL(url)
        require(parsed.protocol.equals("https", ignoreCase = true)) { "only https is allowed" }
        val connection = parsed.openConnection() as HttpURLConnection
        try {
            connection.connectTimeout = timeoutMs
            connection.readTimeout = timeoutMs
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            check(code == 200) { "HTTP $code" }
            // 리다이렉트가 평문으로 내려갔으면 버린다.
            check(connection.url.protocol.equals("https", ignoreCase = true)) { "redirected off https" }
            return connection.inputStream.use { stream ->
                val buffer = java.io.ByteArrayOutputStream()
                val chunk = ByteArray(8 * 1024)
                while (true) {
                    val read = stream.read(chunk)
                    if (read < 0) break
                    buffer.write(chunk, 0, read)
                    check(buffer.size() <= maxBytes) { "response larger than $maxBytes bytes" }
                }
                buffer.toByteArray()
            }
        } finally {
            connection.disconnect()
        }
    }
}

/** 마지막으로 확인한 시각을 남기는 곳. */
interface PaceDataRefreshLog {
    var lastSuccessEpochMs: Long
    var lastFailureEpochMs: Long
}

sealed interface PaceDataRefreshResult {
    /** 아직 다시 물을 때가 아니다. */
    data object Skipped : PaceDataRefreshResult
    /** 물어봤지만 지금 것이 최신이다. */
    data object UpToDate : PaceDataRefreshResult
    /** 새 표를 받아 바꿨다. */
    data class Updated(val datasetVersion: String) : PaceDataRefreshResult
    /** 실패했다. 쓰던 표를 그대로 쓴다. */
    data class Failed(val reason: String) : PaceDataRefreshResult
}

/**
 * 대회 기록 표의 단일 출처. "대회가 끝나면 데이터가 갱신된다" 를 맡는다.
 *
 * - 앱에 들어 있는 스냅샷으로 시작한다. 이전에 받아 둔 더 새 표가 디스크에 있으면 그것을 쓴다.
 * - [refreshIfNeeded] 가 목록(manifest)을 받아, 더 새 버전이면 9개 파일을 전부 받는다.
 *   파일마다 크기와 SHA-256 을 확인하고, 해석해서 `PaceDataSnapshot` 검증까지 통과한 다음에야
 *   디스크와 메모리를 바꾼다. 하나라도 어긋나면 아무것도 바꾸지 않는다.
 * - 어떤 실패도 예외로 나가지 않는다. 오프라인이면 쓰던 표(최악의 경우 번들)를 계속 쓴다.
 */
class PaceDataRepository(
    private val cacheDirectory: File,
    private val http: PaceDataHttpClient,
    private val log: PaceDataRefreshLog,
    private val configuration: PaceDataConfiguration = PaceDataConfiguration(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val refreshLock = Mutex()
    private val bundled: PaceDataSnapshot = PaceDataLoader.loadBundled()

    private val _snapshot = MutableStateFlow(loadCached() ?: bundled)
    /** 지금 쓰는 표. 갱신되면 새 값이 흐른다. */
    val snapshot: StateFlow<PaceDataSnapshot> = _snapshot.asStateFlow()

    val current: PaceDataSnapshot get() = _snapshot.value

    fun dataset(division: HyroxDivision): PaceDataset? = current.datasetOrNull(division)

    /** 때가 됐으면 새 표가 있는지 확인한다. `force` 면 주기를 무시한다. */
    suspend fun refreshIfNeeded(force: Boolean = false): PaceDataRefreshResult = refreshLock.withLock {
        val now = clock()
        if (!force) {
            val sinceSuccess = now - log.lastSuccessEpochMs
            val sinceFailure = now - log.lastFailureEpochMs
            if (log.lastSuccessEpochMs > 0 && sinceSuccess in 0 until configuration.minimumRefreshIntervalMs) {
                return@withLock PaceDataRefreshResult.Skipped
            }
            if (log.lastFailureEpochMs > 0 && sinceFailure in 0 until configuration.failureRetryIntervalMs) {
                return@withLock PaceDataRefreshResult.Skipped
            }
        }
        val result = withContext(Dispatchers.IO) {
            try {
                refresh()
            } catch (e: Exception) {
                PaceDataRefreshResult.Failed(e.message ?: e.javaClass.simpleName)
            }
        }
        if (result is PaceDataRefreshResult.Failed) log.lastFailureEpochMs = now
        else {
            log.lastSuccessEpochMs = now
            log.lastFailureEpochMs = 0
        }
        result
    }

    private fun refresh(): PaceDataRefreshResult {
        val manifestUrl = configuration.manifestUrl
        require(manifestUrl.startsWith("https://")) { "manifest URL must be https" }
        val manifestBytes = http.get(manifestUrl, PaceDataConfiguration.MAXIMUM_MANIFEST_BYTES)
        val manifest = PaceDataLoader.decodeManifest(manifestBytes.decodeToString())

        // 차단 목록: 지금 쓰는 내려받은 표가 철회됐으면 번들로 되돌린다.
        val active = current
        if (active.origin == PaceDataOrigin.Cached && active.datasetVersion in manifest.revoked) {
            clearCache()
            _snapshot.value = bundled
        }

        val files = manifest.validatedFiles(maximumFileBytes = configuration.maximumFileBytes)
        if (!PaceDataVersion.isNewer(manifest.datasetVersion, current.datasetVersion)) {
            return PaceDataRefreshResult.UpToDate
        }

        val base = manifestUrl.substringBeforeLast('/')
        val payloads = mutableMapOf<HyroxDivision, ByteArray>()
        val datasets = mutableMapOf<HyroxDivision, PaceDataset>()
        for ((division, file) in files) {
            check(PaceDataManifest.isSafeRelativePath(file.name)) { "unsafe file name" }
            val bytes = http.get("$base/${file.name}", file.bytes)
            check(bytes.size == file.bytes) { "${file.name}: expected ${file.bytes} bytes, got ${bytes.size}" }
            check(sha256(bytes) == file.sha256) { "${file.name}: checksum mismatch" }
            payloads[division] = bytes
            datasets[division] = PaceDataLoader.decodeDataset(bytes.decodeToString())
        }
        // 여기서 9개 표를 전부 검증한다. 통과하지 못하면 예외 — 디스크는 건드리지 않았다.
        val snapshot = PaceDataSnapshot.create(manifest.datasetVersion, PaceDataOrigin.Cached, datasets)

        writeCache(manifestBytes, payloads)
        _snapshot.value = snapshot
        return PaceDataRefreshResult.Updated(manifest.datasetVersion)
    }

    // MARK: - 디스크

    private val manifestFile get() = File(cacheDirectory, MANIFEST_NAME)

    /** 받아 둔 표를 읽는다. 조금이라도 이상하면 지우고 null — 번들로 떨어진다. */
    private fun loadCached(): PaceDataSnapshot? {
        if (!manifestFile.isFile) return null
        return try {
            val manifest = PaceDataLoader.decodeManifest(manifestFile.readText())
            // 앱이 업데이트돼 번들이 같거나 더 새로워졌으면 받아 둔 것은 필요 없다.
            if (!PaceDataVersion.isNewer(manifest.datasetVersion, bundled.datasetVersion)) {
                clearCache()
                return null
            }
            val files = manifest.validatedFiles(maximumFileBytes = configuration.maximumFileBytes)
            val datasets = files.mapValues { (division, file) ->
                val bytes = File(cacheDirectory, "${division.raw}.json").readBytes()
                check(sha256(bytes) == file.sha256) { "cached ${division.raw} is corrupt" }
                PaceDataLoader.decodeDataset(bytes.decodeToString())
            }
            PaceDataSnapshot.create(manifest.datasetVersion, PaceDataOrigin.Cached, datasets)
        } catch (e: Exception) {
            clearCache()
            null
        }
    }

    /** 임시 폴더에 다 쓴 다음 한 번에 바꿔 놓는다. 쓰다 죽어도 반쪽 캐시가 남지 않는다. */
    private fun writeCache(manifestBytes: ByteArray, payloads: Map<HyroxDivision, ByteArray>) {
        val parent = cacheDirectory.parentFile ?: return
        val staging = File(parent, cacheDirectory.name + ".staging")
        staging.deleteRecursively()
        check(staging.mkdirs()) { "cannot create staging directory" }
        for ((division, bytes) in payloads) File(staging, "${division.raw}.json").writeBytes(bytes)
        File(staging, MANIFEST_NAME).writeBytes(manifestBytes)
        cacheDirectory.deleteRecursively()
        check(staging.renameTo(cacheDirectory)) { "cannot install downloaded pace data" }
    }

    private fun clearCache() {
        cacheDirectory.deleteRecursively()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    private companion object {
        const val MANIFEST_NAME = "manifest.json"
    }
}
