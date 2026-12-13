package app.swipesort.ui.components

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

object MediaFormat {
    /** Date + time in the user's locale, e.g. "13.12.2026, 14:05" (de) or "Dec 13, 2026, 2:05 PM" (en). */
    fun dateTime(epochMillis: Long, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
            .withLocale(locale)
            .format(Instant.ofEpochMilli(epochMillis).atZone(ZoneId.systemDefault()))

    /** Megabytes with one decimal in the user's locale ("12.3" / "12,3"). */
    fun megabytes(bytes: Long, locale: Locale = Locale.getDefault()): String =
        String.format(locale, "%.1f", bytes / 1_000_000.0)
}
