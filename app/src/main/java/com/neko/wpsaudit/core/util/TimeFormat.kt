package com.neko.wpsaudit.core.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TimeFormat {
    private val dateTime = SimpleDateFormat("MMM d, yyyy • HH:mm:ss", Locale.US)
    private val shortTime = SimpleDateFormat("MMM d, HH:mm", Locale.US)
    private val clockTime = SimpleDateFormat("HH:mm:ss", Locale.US)

    fun formatDateTime(ms: Long?): String = ms?.let { synchronized(dateTime) { dateTime.format(Date(it)) } } ?: "—"

    fun formatShort(ms: Long?): String = ms?.let { synchronized(shortTime) { shortTime.format(Date(it)) } } ?: "—"

    fun formatClock(ms: Long): String = synchronized(clockTime) { clockTime.format(Date(ms)) }

    fun formatRelative(ms: Long?, now: Long = System.currentTimeMillis()): String {
        if (ms == null) return "—"
        val delta = (now - ms).coerceAtLeast(0L) / 1000L
        return when {
            delta < 10 -> "just now"
            delta < 60 -> "${delta}s ago"
            delta < 3600 -> "${delta / 60}m ago"
            delta < 86400 -> "${delta / 3600}h ago"
            else -> "${delta / 86400}d ago"
        }
    }

    fun formatCountdown(remainingMs: Long): String {
        val total = (remainingMs.coerceAtLeast(0L) + 999L) / 1000L
        val minutes = total / 60
        val seconds = total % 60
        return "%d:%02d".format(Locale.US, minutes, seconds)
    }
}
