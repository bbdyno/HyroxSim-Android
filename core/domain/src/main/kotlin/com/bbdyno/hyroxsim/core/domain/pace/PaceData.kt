package com.bbdyno.hyroxsim.core.domain.pace

import com.bbdyno.hyroxsim.core.domain.HyroxDivision
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive

/** 표가 어디서 왔는지. 로그·진단용이다 — 숫자를 믿을지 말지를 이 값으로 가르지 않는다. */
enum class PaceDataOrigin { Bundled, Cached }

class PaceDataException(message: String) : Exception(message)

/**
 * 검증을 마친 디비전 표 묶음.
 *
 * [create] 가 표가 조회에 닿는 유일한 길이고 거기서 검증하므로, 확인하지 않은 표는 구조상
 * 나갈 수 없다. 하나라도 깨져 있으면 묶음 전체를 거부한다.
 */
class PaceDataSnapshot private constructor(
    val datasetVersion: String,
    val origin: PaceDataOrigin,
    private val datasets: Map<HyroxDivision, PaceDataset>,
) {
    val availableDivisions: List<HyroxDivision> get() = HyroxDivision.entries.filter { it in datasets }
    val isComplete: Boolean get() = availableDivisions.size == HyroxDivision.entries.size

    fun dataset(division: HyroxDivision): PaceDataset =
        datasets[division] ?: throw PaceDataException("no pace dataset for division '${division.raw}'")

    fun datasetOrNull(division: HyroxDivision): PaceDataset? = datasets[division]

    companion object {
        fun create(
            datasetVersion: String,
            origin: PaceDataOrigin,
            datasets: Map<HyroxDivision, PaceDataset>,
        ): PaceDataSnapshot {
            for (division in datasets.keys.sortedBy { it.raw }) {
                PaceDatasetValidator.validate(datasets.getValue(division), division, datasetVersion)
            }
            return PaceDataSnapshot(datasetVersion, origin, datasets)
        }
    }
}

@Serializable
data class PaceDataManifestFile(
    /** 매니페스트 기준 상대 경로. 예: `v4/2026.09.15/menOpenSingle.json`. */
    val name: String,
    /** 그 경로에서 서빙되는 바이트의 소문자 16진 SHA-256. */
    val sha256: String,
    val bytes: Int,
) {
    val division: HyroxDivision?
        get() {
            val base = name.substringAfterLast('/')
            if (!base.endsWith(".json")) return null
            return HyroxDivision.fromRaw(base.removeSuffix(".json"))
        }
}

class PaceDataManifestException(val reason: String) : Exception(reason)

/** 새 표가 있는지 알려 주는 목록. iOS 저장소의 `docs/pace/manifest.json` 과 같은 모양이다. */
@Serializable
data class PaceDataManifest(
    @SerialName("manifest_version") val manifestVersion: Int,
    @SerialName("published_at") val publishedAt: String = "",
    @SerialName("dataset_version") val datasetVersion: String,
    @SerialName("schema_version") val schemaVersion: Int,
    val files: List<PaceDataManifestFile>,
    val coverage: Map<String, JsonElement> = emptyMap(),
    /** 차단 목록. 여기 있는 버전은 설치하지 않고, 이미 설치돼 있으면 번들로 되돌린다. */
    val revoked: List<String> = emptyList(),
) {
    val seasonLabel: String? get() = runCatching { coverage["season_label"]?.jsonPrimitive?.content }.getOrNull()
    val events: Int? get() = runCatching { coverage["events"]?.jsonPrimitive?.intOrNull }.getOrNull()
    val athletesPublished: Int?
        get() = runCatching { coverage["athletes_published"]?.jsonPrimitive?.intOrNull }.getOrNull()

    /**
     * 목록을 확인하고 디비전마다 파일 하나씩을 돌려준다.
     *
     * `name` 은 네트워크에서 온 값이고 나중에 기준 URL 과 캐시 경로에 이어 붙는다. 그래서
     * `../../etc/passwd` 나 절대 경로는 여기서 반드시 걸러진다.
     */
    fun validatedFiles(
        supportedSchemaVersions: IntRange = PaceDatasetValidator.supportedSchemaVersions,
        maximumFileBytes: Int = 2 * 1024 * 1024,
        requireAllDivisions: Boolean = true,
    ): Map<HyroxDivision, PaceDataManifestFile> {
        if (manifestVersion !in SUPPORTED_MANIFEST_VERSIONS) fail("manifest_version $manifestVersion is not supported")
        if (schemaVersion !in supportedSchemaVersions) fail("schema_version $schemaVersion is not supported")
        if (datasetVersion.isEmpty()) fail("dataset_version is empty")
        if (datasetVersion in revoked) fail("dataset_version '$datasetVersion' is listed as revoked")

        val byDivision = mutableMapOf<HyroxDivision, PaceDataManifestFile>()
        for (file in files) {
            if (!isSafeRelativePath(file.name)) fail("file name '${file.name}' is not a safe relative path")
            if (!isHexChecksum(file.sha256)) fail("file '${file.name}' has a malformed sha256")
            if (file.bytes <= 0 || file.bytes > maximumFileBytes) fail("file '${file.name}' declares ${file.bytes} bytes")
            // 이 빌드가 모르는 디비전 파일은 건너뛴다 — 미래의 목록이 하나 더할 수 있다.
            val division = file.division ?: continue
            if (division in byDivision) fail("manifest lists division '${division.raw}' more than once")
            byDivision[division] = file
        }
        if (requireAllDivisions) {
            HyroxDivision.entries.firstOrNull { it !in byDivision }
                ?.let { fail("manifest is missing division '${it.raw}'") }
        }
        return byDivision
    }

    companion object {
        val SUPPORTED_MANIFEST_VERSIONS: IntRange = 1..1

        /** 상위 폴더 이동이나 절대 경로가 없고 `.json` 으로 끝나는 상대 경로인가. */
        fun isSafeRelativePath(name: String): Boolean {
            if (name.isEmpty() || name.startsWith("/") || name.startsWith("\\")) return false
            if (!name.endsWith(".json")) return false
            if (name.contains("://")) return false
            val components = name.split("/")
            if (components.size > 8) return false
            return components.none { it.isEmpty() || it == "." || it == ".." || it.contains("\\") }
        }

        fun isHexChecksum(value: String): Boolean =
            value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

        private fun fail(reason: String): Nothing = throw PaceDataManifestException(reason)
    }
}

/** `YYYY.MM.DD` 버전 비교. 숫자로 비교해서 `2026.9.7` 이 `2026.09.15` 보다 앞에 온다. */
object PaceDataVersion {

    fun compare(lhs: String, rhs: String): Int {
        val left = lhs.split(".")
        val right = rhs.split(".")
        for (index in 0 until maxOf(left.size, right.size)) {
            val l = left.getOrElse(index) { "" }
            val r = right.getOrElse(index) { "" }
            if (l == r) continue
            val ln = l.toIntOrNull()
            val rn = r.toIntOrNull()
            return if (ln != null && rn != null) ln.compareTo(rn) else l.compareTo(r)
        }
        return 0
    }

    fun isNewer(candidate: String, current: String): Boolean = compare(candidate, current) > 0
}

/** JSON 해석과 앱에 들어 있는 스냅샷 읽기. 네트워크는 여기서 하지 않는다. */
object PaceDataLoader {

    private val json = Json { ignoreUnknownKeys = true }

    fun decodeManifest(text: String): PaceDataManifest =
        json.decodeFromString(PaceDataManifest.serializer(), text)

    fun decodeDataset(text: String): PaceDataset =
        json.decodeFromString(PaceDataset.serializer(), text)

    @Volatile
    private var bundled: PaceDataSnapshot? = null

    fun bundledManifest(): PaceDataManifest = decodeManifest(readResource("pace/manifest.json"))

    /** 앱에 들어 있는 스냅샷. 한 번만 읽는다. */
    fun loadBundled(): PaceDataSnapshot {
        bundled?.let { return it }
        return synchronized(this) {
            bundled ?: run {
                val manifest = bundledManifest()
                val files = manifest.validatedFiles()
                val datasets = files.mapValues { (_, file) -> decodeDataset(readResource("pace/${file.name}")) }
                PaceDataSnapshot.create(manifest.datasetVersion, PaceDataOrigin.Bundled, datasets).also { bundled = it }
            }
        }
    }

    private fun readResource(path: String): String {
        val stream = PaceDataLoader::class.java.classLoader?.getResourceAsStream(path)
            ?: throw PaceDataException("pace data resource '$path' is missing")
        return stream.bufferedReader().use { it.readText() }
    }
}
