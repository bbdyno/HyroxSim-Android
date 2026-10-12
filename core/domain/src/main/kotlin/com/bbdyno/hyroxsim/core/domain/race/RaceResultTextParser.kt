package com.bbdyno.hyroxsim.core.domain.race

import com.bbdyno.hyroxsim.core.domain.StationKind
import kotlin.math.abs
import kotlin.math.max

/** 글자 인식이 돌려준 한 덩어리. 좌표는 이미지 크기에 대한 비율(0...1), 원점은 왼쪽 위. */
data class RecognizedTextLine(
    val text: String,
    val x: Double,
    val y: Double,
    val w: Double,
    val h: Double,
) {
    internal val midY: Double get() = y + h / 2
}

/** 결과 화면에서 읽어 낸 값. 못 읽은 것은 비어 있다 — 사용자가 확인·보완한 뒤 저장한다. */
data class ParsedRaceResult(
    val stationSeconds: Map<StationKind, Int> = emptyMap(),
    /** 러닝 랩, 1번부터. 못 읽은 랩은 null. */
    val runLapSeconds: List<Int?> = List(8) { null },
    val runTotalSeconds: Int? = null,
    val roxzoneSeconds: Int? = null,
    val totalSeconds: Int? = null,
    /** 화면에서 찾은 대회 이름 후보 (예: "HYROX 2025 ANAHEIM"). */
    val eventName: String? = null,
) {
    val missingStations: List<StationKind>
        get() = StationKind.standardOrder.filter { it !in stationSeconds }

    /** 완주 시간. 화면에 총 시간이 없으면(구간 표에는 없다) 구간을 더해서 낸다. */
    val resolvedTotalSeconds: Int?
        get() {
            totalSeconds?.let { return it }
            if (missingStations.isNotEmpty()) return null
            val rox = roxzoneSeconds ?: return null
            val laps = runLapSeconds.filterNotNull()
            val run = runTotalSeconds ?: (if (laps.size == 8) laps.sum() else null) ?: return null
            return run + rox + stationSeconds.values.sum()
        }

    /** 쓸 만한 것을 하나라도 읽었는가. */
    val isEmpty: Boolean
        get() = stationSeconds.isEmpty() && totalSeconds == null && runTotalSeconds == null
}

/**
 * HYROX 결과 화면의 글자에서 구간 기록을 찾는다.
 *
 * 두 가지 모양을 다룬다.
 * - **구간 표**: `Split | Time | Place` — 이름과 시간이 같은 줄에 있다.
 * - **공유 카드**: 이름 아래 줄에 시간이 있다.
 *
 * 그래서 이름마다 "같은 줄 오른쪽의 시간"을 먼저 찾고, 없으면 "바로 아래 줄의 시간"을 쓴다.
 */
object RaceResultTextParser {

    private sealed interface Label {
        data class Station(val kind: StationKind) : Label
        /** 1...8, 번호를 못 읽었으면 null. */
        data class Running(val number: Int?) : Label
        data object Roxzone : Label
        data object RunTotal : Label
        data object Total : Label
    }

    private class Time(val line: RecognizedTextLine, val seconds: Int)

    fun parse(lines: List<RecognizedTextLine>): ParsedRaceResult {
        val times = lines.mapNotNull { line -> seconds(line.text)?.let { Time(line, it) } }
        if (times.isEmpty()) return ParsedRaceResult()

        val stationSeconds = linkedMapOf<StationKind, Int>()
        val runLaps = MutableList<Int?>(8) { null }
        var runTotal: Int? = null
        var roxzone: Int? = null
        var total: Int? = null

        val usedTimes = mutableSetOf<Int>()
        val unnumberedRuns = mutableListOf<Pair<Double, Int>>()

        // 위에서 아래로. 같은 시간을 두 이름이 나눠 갖지 않게 한다.
        for (line in lines.sortedBy { it.y }) {
            if (seconds(line.text) != null) continue
            val label = label(line.text) ?: continue
            val match = nearestTime(line, times, usedTimes) ?: continue
            usedTimes += match
            val value = times[match].seconds
            when (label) {
                is Label.Station -> if (label.kind !in stationSeconds) stationSeconds[label.kind] = value
                is Label.Running -> {
                    val number = label.number
                    if (number != null && number in 1..8 && runLaps[number - 1] == null) {
                        runLaps[number - 1] = value
                    } else {
                        unnumberedRuns += line.y to value
                    }
                }
                Label.Roxzone -> if (roxzone == null) roxzone = value
                Label.RunTotal -> if (runTotal == null) runTotal = value
                Label.Total -> if (total == null) total = value
            }
        }

        // 번호를 못 읽은 러닝("Running !")은 비어 있는 칸에 위에서부터 채운다.
        // 빈 칸 수와 딱 맞을 때만 — 어긋나면 잘못된 랩에 넣느니 비워 둔다.
        val emptySlots = runLaps.indices.filter { runLaps[it] == null }
        if (unnumberedRuns.isNotEmpty() && unnumberedRuns.size == emptySlots.size) {
            emptySlots.zip(unnumberedRuns.sortedBy { it.first }).forEach { (slot, run) ->
                runLaps[slot] = run.second
            }
        }

        return ParsedRaceResult(
            stationSeconds = stationSeconds,
            runLapSeconds = runLaps,
            runTotalSeconds = runTotal,
            roxzoneSeconds = roxzone,
            totalSeconds = total,
            eventName = eventName(lines),
        )
    }

    /** "00:05:03", "1:03:29", "05:03" → 초. 글자 인식이 흔히 틀리는 O/o → 0, l/I → 1 을 되돌린다. */
    fun seconds(text: String): Int? {
        val cleaned = text
            .replace(" ", "")
            .replace("O", "0")
            .replace("o", "0")
            .replace("l", "1")
            .replace("I", "1")
            .replace(".", ":")
            .replace(";", ":")
        val parts = cleaned.split(":")
        if (parts.size !in 2..3) return null
        if (!parts.all { it.isNotEmpty() && it.length <= 2 && it.all(Char::isDigit) }) return null
        val numbers = parts.map { it.toIntOrNull() ?: return null }
        if (!numbers.drop(1).all { it < 60 }) return null
        val total = numbers.fold(0) { acc, n -> acc * 60 + n }
        return if (total > 0) total else null
    }

    private fun label(text: String): Label? {
        val lower = text.lowercase()
        val letters = lower.filter { it.isLetter() }

        // 합계류를 먼저 — "run total" 이 러닝으로, "total run-time" 이 총 시간으로 읽히면 안 된다.
        if (letters.contains("bestrun")) return null
        if (letters.contains("runtotal") || letters.contains("totalrun")) return Label.RunTotal
        if (letters.contains("totaltime") || letters == "total" || letters.contains("finishtime")) return Label.Total
        if (letters.contains("roxzone")) return Label.Roxzone

        if (letters.contains("ski")) return Label.Station(StationKind.SkiErg)
        if (letters.contains("sledpush")) return Label.Station(StationKind.SledPush)
        if (letters.contains("sledpull")) return Label.Station(StationKind.SledPull)
        if (letters.contains("burpee")) return Label.Station(StationKind.BurpeeBroadJumps)
        if (letters.contains("farmer")) return Label.Station(StationKind.FarmersCarry)
        if (letters.contains("sandbag") || (letters.endsWith("lunges") && letters.length > 6)) {
            return Label.Station(StationKind.SandbagLunges)
        }
        if (letters.contains("wallball")) return Label.Station(StationKind.WallBalls)

        if (letters.startsWith("running") || letters == "run") {
            val tail = lower.dropWhile { !it.isDigit() && it != '!' && it != '|' }
            val number = tail.filter { it.isDigit() }.toIntOrNull()
            return Label.Running(number)
        }
        // "1000m Row" — 러닝·록스존을 거른 뒤에 본다.
        if (letters.endsWith("row") || letters.contains("rowing") || letters.contains("mrow")) {
            return Label.Station(StationKind.Rowing)
        }
        return null
    }

    private fun nearestTime(label: RecognizedTextLine, times: List<Time>, used: Set<Int>): Int? {
        // 1) 같은 줄 오른쪽.
        var best: Int? = null
        var bestDistance = Double.MAX_VALUE
        times.forEachIndexed { index, time ->
            if (index in used) return@forEachIndexed
            val sameRow = abs(time.line.midY - label.midY) <= max(label.h, time.line.h) * 0.6
            if (!sameRow || time.line.x <= label.x) return@forEachIndexed
            val distance = time.line.x - label.x
            if (distance < bestDistance) {
                best = index
                bestDistance = distance
            }
        }
        best?.let { return it }

        // 2) 바로 아래 줄, 가로로 겹치는 것.
        times.forEachIndexed { index, time ->
            if (index in used) return@forEachIndexed
            val gap = time.line.y - (label.y + label.h)
            if (gap <= -label.h * 0.3 || gap >= label.h * 2.5) return@forEachIndexed
            val overlaps = time.line.x < label.x + label.w && label.x < time.line.x + time.line.w
            if (!overlaps) return@forEachIndexed
            if (gap < bestDistance) {
                best = index
                bestDistance = gap
            }
        }
        return best
    }

    /** "2025 ANAHEIM" 처럼 연도가 들어간 줄을 대회 이름으로 본다. */
    private fun eventName(lines: List<RecognizedTextLine>): String? {
        for (line in lines.sortedBy { it.y }) {
            val words = line.text.split(" ").filter { it.isNotEmpty() }
            if (words.size !in 2..5) continue
            val year = words.mapNotNull { it.toIntOrNull() }.firstOrNull { it in 2017..2100 } ?: continue
            if (seconds(line.text) != null) continue
            val rest = words.filter { it.toIntOrNull() != year }.joinToString(" ")
            if (!rest.any { it.isLetter() }) continue
            return "HYROX $year $rest"
        }
        return null
    }
}
