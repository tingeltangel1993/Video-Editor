package com.tingeltangel.videoeditor.core.designsystem

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object VeFormat {
    private const val MINUTE = 60_000L
    private const val HOUR = 60 * MINUTE
    private const val DAY = 24 * HOUR

    /** Relative Zeitangabe auf Deutsch, z. B. „vor 5 Min.“, „gestern“, „03.12.2026“. */
    fun relativeTime(timestamp: Long, now: Long = System.currentTimeMillis()): String {
        val diff = (now - timestamp).coerceAtLeast(0)
        return when {
            diff < MINUTE -> "gerade eben"
            diff < HOUR -> "vor ${diff / MINUTE} Min."
            diff < DAY -> "vor ${diff / HOUR} Std."
            diff < 2 * DAY -> "gestern"
            diff < 7 * DAY -> "vor ${diff / DAY} Tagen"
            else -> date(timestamp)
        }
    }

    fun date(timestamp: Long): String = SimpleDateFormat("dd.MM.yyyy", Locale.GERMANY).format(Date(timestamp))

    fun dateTime(timestamp: Long): String = SimpleDateFormat("dd.MM.yyyy, HH:mm", Locale.GERMANY).format(Date(timestamp))
}
