package com.puncturepro.core

import java.math.BigDecimal
import java.math.RoundingMode
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Currency
import java.util.Locale
import java.util.UUID
import kotlin.math.abs

/** All money is stored as integer minor units (fils). */
object Money {
    fun format(minor: Long, currency: String = "QAR", withSymbol: Boolean = true): String {
        val value = BigDecimal(minor).movePointLeft(2)
        val nf = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
            isGroupingUsed = true
        }
        val body = nf.format(value)
        return if (withSymbol) "$currency $body" else body
    }

    fun compact(minor: Long, currency: String = "QAR"): String {
        val v = minor / 100.0
        val text = when {
            abs(v) >= 1_000_000 -> String.format(Locale.US, "%.1fM", v / 1_000_000)
            abs(v) >= 10_000 -> String.format(Locale.US, "%.1fk", v / 1_000)
            else -> String.format(Locale.US, "%.0f", v)
        }
        return "$currency $text"
    }

    fun decimal(minor: Long): BigDecimal = BigDecimal(minor).movePointLeft(2)

    fun toMinor(value: String): Long? {
        val cleaned = value.replace(",", ".").trim()
        if (cleaned.isEmpty()) return null
        return runCatching {
            BigDecimal(cleaned).movePointRight(2).setScale(0, RoundingMode.HALF_UP).longValueExact()
        }.getOrNull()
    }

    fun percentOf(minor: Long, percent: Int): Long =
        BigDecimal(minor).multiply(BigDecimal(percent)).divide(BigDecimal(100), 0, RoundingMode.HALF_UP).longValueExact()

    fun symbolFor(code: String): String = runCatching { Currency.getInstance(code).symbol }.getOrDefault(code)
}

object Dates {
    val zone: ZoneId get() = ZoneId.systemDefault()
    private val dayFmt = DateTimeFormatter.ofPattern("dd MMM")
    private val dayYearFmt = DateTimeFormatter.ofPattern("dd MMM yyyy")
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")
    private val isoDay = DateTimeFormatter.ISO_LOCAL_DATE
    private val stamp = DateTimeFormatter.ofPattern("dd MMM · HH:mm")

    fun startOfDay(date: LocalDate, zone: ZoneId = Dates.zone): Long =
        date.atStartOfDay(zone).toInstant().toEpochMilli()

    fun endOfDay(date: LocalDate, zone: ZoneId = Dates.zone): Long =
        date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

    fun todayStart(zone: ZoneId = Dates.zone): Long = startOfDay(LocalDate.now(zone), zone)

    fun day(ms: Long, zone: ZoneId = Dates.zone): LocalDate =
        Instant.ofEpochMilli(ms).atZone(zone).toLocalDate()

    fun shortDate(ms: Long, zone: ZoneId = Dates.zone): String =
        Instant.ofEpochMilli(ms).atZone(zone).format(dayFmt)

    fun fullDate(ms: Long, zone: ZoneId = Dates.zone): String =
        Instant.ofEpochMilli(ms).atZone(zone).format(dayYearFmt)

    fun time(ms: Long, zone: ZoneId = Dates.zone): String =
        Instant.ofEpochMilli(ms).atZone(zone).format(timeFmt)

    fun stamp(ms: Long, zone: ZoneId = Dates.zone): String =
        Instant.ofEpochMilli(ms).atZone(zone).format(stamp)

    fun isoDay(date: LocalDate): String = date.format(isoDay)

    fun parseDay(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()

    fun toIso(ms: Long): String = Instant.ofEpochMilli(ms).toString()

    fun parseIso(text: String?): Long? {
        if (text.isNullOrBlank()) return null
        return runCatching { Instant.parse(text).toEpochMilli() }
            .recoverCatching { LocalDateTime.parse(text).atZone(ZoneId.of("UTC")).toInstant().toEpochMilli() }
            .recoverCatching { java.time.OffsetDateTime.parse(text).toInstant().toEpochMilli() }
            .getOrNull()
    }

    fun relative(ms: Long, zone: ZoneId = Dates.zone): String {
        val now = System.currentTimeMillis()
        val diff = now - ms
        return when {
            diff < 60_000 -> "just now"
            diff < 3_600_000 -> "${diff / 60_000}m ago"
            Dates.day(ms, zone) == LocalDate.now(zone) -> time(ms, zone)
            diff < 7 * 86_400_000L -> shortDate(ms, zone)
            else -> fullDate(ms, zone)
        }
    }

    fun greeting(zone: ZoneId = Dates.zone): String {
        val hour = LocalDateTime.now(zone).hour
        return when {
            hour < 12 -> "Good morning"
            hour < 17 -> "Good afternoon"
            else -> "Good evening"
        }
    }
}

object Ids {
    fun new(): String = UUID.randomUUID().toString()
    fun short(id: String): String = id.take(8).uppercase(Locale.US)
}

fun String.initials(): String =
    split(' ', '-', '_').filter { it.isNotBlank() }.take(2).map { it.first().uppercaseChar() }.joinToString("")
        .ifEmpty { "?" }

fun Int.plural(word: String): String = if (this == 1) word else "${word}s"
