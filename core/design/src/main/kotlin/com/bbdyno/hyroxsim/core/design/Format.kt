package com.bbdyno.hyroxsim.core.design

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** 시간 표기. 어디서나 같은 모양이 되도록 한곳에 둔다. */
object HyroxFormat {

    /** `1:05:09` — 한 시간 미만이면 `52:07`. */
    fun hms(seconds: Double): String {
        val total = seconds.roundToLong().coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun hmsMs(ms: Long): String = hms(ms / 1000.0)

    /** `4:07` — 분이 60을 넘어도 분으로 적는다 (`72:10`). */
    fun ms(seconds: Double): String {
        val total = seconds.roundToLong().coerceAtLeast(0)
        return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
    }

    /** 운동 중 타이머. 항상 두 자리 분 — 숫자 폭이 흔들리지 않는다. */
    fun timer(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        val h = total / 3600
        val m = (total % 3600) / 60
        val s = total % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%02d:%02d", m, s)
    }

    /** `+0:12` / `−1:03`. 1초 미만은 `±0:00`. */
    fun signed(seconds: Double): String {
        if (abs(seconds) < 1) return "±0:00"
        return (if (seconds > 0) "+" else "−") + ms(abs(seconds))
    }

    /** "18%", "0.6%", 범위 밖이면 "<0.1%" / ">99.9%". */
    fun percent(value: Double, clamped: Boolean = false): String {
        if (clamped) return (if (value < 50) "<" else ">") + trimmed(value) + "%"
        if (value < 1) return trimmed(value) + "%"
        return "${Math.round(value)}%"
    }

    private fun trimmed(value: Double): String {
        val text = String.format(Locale.US, "%.1f", value)
        return if (text.endsWith(".0")) text.dropLast(2) else text
    }

    /** `m:ss` 또는 `h:mm:ss` 입력을 초로. 형식이 아니면 null. */
    fun parseDuration(text: String): Int? {
        val parts = text.trim().split(":")
        if (parts.size !in 2..3) return null
        val numbers = parts.map { part ->
            if (part.isEmpty() || part.length > 3 || !part.all(Char::isDigit)) return null
            part.toInt()
        }
        if (numbers.drop(1).any { it >= 60 }) return null
        val total = numbers.fold(0) { acc, n -> acc * 60 + n }
        return if (total > 0) total else null
    }
}
