package com.darkprince.vpn.ui.screens

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Дата и число оставшихся дней должны относиться к одному календарному дню на телефоне. */
internal data class SubscriptionDate(val day: LocalDate, val instant: Instant?) {
    fun daysFrom(today: LocalDate) = ChronoUnit.DAYS.between(today, day).toInt()
    val full: String get() = day.format(fullDate)
    fun label(short: Boolean) = day.format(if (short) numeric else natural)

    private companion object {
        val fullDate: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM.yyyy")
        val numeric: DateTimeFormatter = DateTimeFormatter.ofPattern("dd.MM")
        val natural: DateTimeFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("ru"))
    }
}

internal fun subscriptionDate(
    raw: String?,
    expireUnix: Long? = null,
    zone: ZoneId = ZoneId.systemDefault(),
): SubscriptionDate? {
    if (raw?.length == 10) {
        runCatching { LocalDate.parse(raw) }.getOrNull()?.let { return SubscriptionDate(it, null) }
    }
    val instant = raw?.let { value ->
        runCatching { OffsetDateTime.parse(value).toInstant() }
            .recoverCatching { LocalDateTime.parse(value).toInstant(ZoneOffset.UTC) }.getOrNull()
    } ?: expireUnix?.takeIf { it > 0 }?.let { runCatching { Instant.ofEpochSecond(it) }.getOrNull() }
        ?: return null
    return runCatching { SubscriptionDate(instant.atZone(zone).toLocalDate(), instant) }.getOrNull()
}
