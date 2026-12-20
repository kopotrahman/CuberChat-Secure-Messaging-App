package com.cuberchat.messenger.ui.common

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.cuberchat.messenger.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

private val timeFormatter = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
private val dateFormatter = DateTimeFormatter.ofPattern("MMM d")

/** "10:42 AM" today, otherwise "Oct 14". */
fun formatListTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val dateTime = Instant.ofEpochMilli(epochMs).atZone(zone)
    return if (dateTime.toLocalDate() == LocalDate.now(zone)) timeFormatter.format(dateTime) else dateFormatter.format(dateTime)
}

fun formatMessageTime(epochMs: Long, zone: ZoneId = ZoneId.systemDefault()): String =
    timeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))

/** Compact countdown for disappearing messages: "45s", "4m", "2h", "6d". */
fun formatCountdown(remainingMs: Long): String {
    val s = (remainingMs / 1000).coerceAtLeast(0)
    return when {
        s < 60 -> "${s}s"
        s < 3600 -> "${s / 60}m"
        s < 86_400 -> "${s / 3600}h"
        else -> "${s / 86_400}d"
    }
}

/** Short label for a timer setting: "Off", "30s", "5m", "1h", "1d", "7d". */
@Composable
fun timerLabel(seconds: Long): String =
    if (seconds == 0L) stringResource(R.string.timer_off) else formatCountdown(seconds * 1000)

/** Label for an auto-lock option. */
@Composable
fun autoLockLabel(seconds: Long): String =
    if (seconds == 0L) stringResource(R.string.auto_lock_immediately) else formatCountdown(seconds * 1000)

/** Call length: "0:42", "12:05", "1:02:09". */
fun formatCallDuration(totalSeconds: Long): String {
    val s = totalSeconds.coerceAtLeast(0)
    val hours = s / 3600
    val minutes = (s % 3600) / 60
    val seconds = s % 60
    return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds) else "%d:%02d".format(minutes, seconds)
}
