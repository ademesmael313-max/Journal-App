package com.ledgerline.app.domain.calendar

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.util.Currency
import java.util.Locale

/**
 * Display formatting for the P&L calendar. Always signed (except exact zero,
 * shown as "$0") so direction is never carried by color alone. The minus is
 * U+2212, matching the rest of the app.
 */
object PnlCalendarFormat {

    private val MC = MathContext.DECIMAL128
    private const val MINUS = "−"

    /** "$", "€", "£", "¥"… for a currency code; falls back to "USD " style code text. */
    fun currencySymbol(currencyCode: String): String {
        val code = currencyCode.trim().uppercase(Locale.US)
        if (code.isEmpty()) return "$"
        return runCatching {
            Currency.getInstance(code).getSymbol(Locale.US)
        }.getOrDefault("$code ")
    }

    /**
     * Compact cell money: whole units below 1k ("+$362", "−$22"), one decimal
     * above ("−$1.3k", "+$12.5k"), M above a million. Zero renders "$0".
     */
    fun compactMoney(amount: BigDecimal, symbol: String): String {
        val rounded = amount.setScale(2, RoundingMode.HALF_UP)
        if (rounded.compareTo(BigDecimal.ZERO) == 0) return "${symbol}0"
        val sign = if (rounded > BigDecimal.ZERO) "+" else MINUS
        val abs = rounded.abs(MC)
        val intAbs = abs.setScale(0, RoundingMode.HALF_UP)
        val body = when {
            abs >= BigDecimal("1000000") -> trimmed(abs.divide(BigDecimal("1000000"), MC)) + "M"
            abs >= BigDecimal("1000") || intAbs >= BigDecimal("1000") ->
                trimmed(abs.divide(BigDecimal("1000"), MC)) + "k"
            else -> intAbs.toPlainString()
        }
        return "$sign$symbol$body"
    }

    /** Full money with thousands grouping: "+$1,359.50". Zero renders "$0.00". */
    fun fullMoney(amount: BigDecimal, symbol: String): String {
        val scaled = amount.setScale(2, RoundingMode.HALF_UP)
        if (scaled.compareTo(BigDecimal.ZERO) == 0) return "${symbol}0.00"
        val sign = if (scaled > BigDecimal.ZERO) "+" else MINUS
        return "$sign$symbol${groupThousands(scaled.abs(MC).toPlainString())}"
    }

    /** Signed percent: "+2.4%", "−0.8%", "+12%". Null (unknown) renders "—". */
    fun percent(percent: BigDecimal?): String {
        if (percent == null) return "—"
        val scaled = percent.setScale(1, RoundingMode.HALF_UP)
        if (scaled.compareTo(BigDecimal.ZERO) == 0) return "0%"
        val sign = if (scaled > BigDecimal.ZERO) "+" else MINUS
        return "$sign${trimmed(scaled.abs(MC))}%"
    }

    /** Signed R multiple: "+1.25R", "−0.8R", "+2R". Null renders "—". */
    fun rMultiple(r: BigDecimal?): String {
        if (r == null) return "—"
        val scaled = r.setScale(2, RoundingMode.HALF_UP)
        if (scaled.compareTo(BigDecimal.ZERO) == 0) return "0R"
        val sign = if (scaled > BigDecimal.ZERO) "+" else MINUS
        return "$sign${trimmed(scaled.abs(MC))}R"
    }

    /** "+$362 · 2 trades" style pieces are composed by callers; this is the sign/magnitude core. */
    fun signPrefix(amount: BigDecimal): String = when {
        amount > BigDecimal.ZERO -> "+"
        amount < BigDecimal.ZERO -> MINUS
        else -> ""
    }

    private fun trimmed(value: BigDecimal): String {
        val scaled = value.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
        return if (scaled.scale() < 0) {
            scaled.setScale(0).toPlainString()
        } else {
            scaled.toPlainString()
        }
    }

    private fun groupThousands(plain: String): String {
        val negative = plain.startsWith("-")
        val unsigned = plain.removePrefix("-")
        val parts = unsigned.split(".")
        val intPart = parts[0]
        val grouped = StringBuilder()
        var count = 0
        for (i in intPart.length - 1 downTo 0) {
            grouped.append(intPart[i])
            count++
            if (count % 3 == 0 && i > 0) grouped.append(',')
        }
        val reversed = grouped.reverse().toString()
        val decimals = if (parts.size > 1) "." + parts[1] else ""
        return (if (negative) "-" else "") + reversed + decimals
    }
}
