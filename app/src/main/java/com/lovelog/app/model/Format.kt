package com.lovelog.app.model

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日 HH:mm", Locale.CHINA)
private val dateFormatter = DateTimeFormatter.ofPattern("yyyy年M月d日", Locale.CHINA)
private val shortDateFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd", Locale.CHINA)
private val timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.CHINA)

fun LocalDateTime.formatFull(): String = format(dateTimeFormatter)
fun LocalDate.formatFull(): String = format(dateFormatter)
fun LocalDate.formatIso(): String = format(shortDateFormatter)
fun LocalDateTime.formatTime(): String = format(timeFormatter)
fun LocalDate.formatTime(): String = ""

/** Detailed duration, used on records and the timer. */
fun formatDuration(seconds: Long): String {
    if (seconds <= 0L) return "0 分钟"
    val hours = seconds / 3600
    val minutes = (seconds % 3600) / 60
    val secs = seconds % 60
    return when {
        hours > 0 -> buildString {
            append(hours).append(" 小时")
            if (minutes > 0) append(" ").append(minutes).append(" 分钟")
            if (secs > 0 && minutes == 0L) append(" ").append(secs).append(" 秒")
        }
        minutes > 0 -> if (secs > 0) "$minutes 分 $secs 秒" else "$minutes 分钟"
        else -> "$secs 秒"
    }
}

/** Rounded summary duration for KPI cards and reports. */
fun formatDurationShort(seconds: Long): String {
    if (seconds <= 0L) return "0 分钟"
    val totalMinutes = Math.round(seconds / 60.0)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> "$hours 小时 $minutes 分钟"
        hours > 0 -> "$hours 小时"
        else -> "$minutes 分钟"
    }
}

/** Compact duration for dense cards, e.g. 30m / 1h 25m / 45s. */
fun compactDuration(seconds: Long): String {
    if (seconds <= 0L) return "0m"
    if (seconds < 60L) return "${seconds}s"
    val totalMinutes = Math.round(seconds / 60.0)
    val hours = totalMinutes / 60
    val minutes = totalMinutes % 60
    return when {
        hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
        hours > 0 -> "${hours}h"
        else -> "${minutes}m"
    }
}

fun LocalDate.toChineseMonthDay(): String = "${monthValue}月${dayOfMonth}日"

fun formatTimerClock(seconds: Long): String {
    val safe = seconds.coerceAtLeast(0L)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val secs = safe % 60
    return String.format(Locale.US, "%02d:%02d:%02d", hours, minutes, secs)
}
