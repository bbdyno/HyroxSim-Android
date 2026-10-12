package com.bbdyno.hyroxsim.core.billing

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Currency
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 연간 요금제 옆에 붙이는 "월 환산 · N% 절약" 계산. 숫자는 전부 스토어가 준 가격에서 나온다.
 */
object PlanPricing {

    data class YearlyNote(
        /** 연간 가격을 12로 나눈 값의 표시용 문자열 (예: `₩2,417`). */
        val perMonthText: String,
        /** 월간 요금제 대비 절약률(%). 월간 가격을 모르거나 절약이 없으면 null. */
        val savingPercent: Int?,
    )

    fun yearlyNote(yearly: SubscriptionPlan, monthly: SubscriptionPlan?, locale: Locale = Locale.getDefault()): YearlyNote {
        val perMonthMicros = yearly.priceMicros / 12.0
        val text = formatMicros(perMonthMicros, yearly.currencyCode, locale)
        if (monthly == null || monthly.priceMicros <= 0 || monthly.currencyCode != yearly.currencyCode) {
            return YearlyNote(text, null)
        }
        val percent = ((1 - perMonthMicros / monthly.priceMicros) * 100).roundToInt()
        return YearlyNote(text, percent.takeIf { it > 0 })
    }

    /** 마이크로 단위 금액을 통화 형식으로. 통화의 기본 소수 자릿수를 따른다 (KRW 0, USD 2). */
    fun formatMicros(micros: Double, currencyCode: String, locale: Locale = Locale.getDefault()): String {
        val currency = runCatching { Currency.getInstance(currencyCode) }.getOrNull()
        val digits = currency?.defaultFractionDigits?.coerceAtLeast(0) ?: 2
        val amount = BigDecimal(micros / 1_000_000.0).setScale(digits, RoundingMode.HALF_UP)
        val format = NumberFormat.getCurrencyInstance(locale)
        if (currency != null) format.currency = currency
        format.minimumFractionDigits = digits
        format.maximumFractionDigits = digits
        return format.format(amount)
    }
}
