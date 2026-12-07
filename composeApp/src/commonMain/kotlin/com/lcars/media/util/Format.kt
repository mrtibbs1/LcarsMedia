package com.lcars.media.util

expect fun currentTimeMillis(): Long

fun formatDuration(ms: Long, blankWhenZero: Boolean = true): String {
    if (ms <= 0) return if (blankWhenZero) "--:--" else "0:00"
    val totalSec = ms / 1000
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "$h:${m.pad2()}:${s.pad2()}" else "$m:${s.pad2()}"
}

private fun Long.pad2() = toString().padStart(2, '0')

fun formatBytes(bytes: Long): String {
    if (bytes < 1024) return "$bytes B"
    val units = listOf("KB", "MB", "GB", "TB")
    var value = bytes.toDouble() / 1024
    var i = 0
    while (value >= 1024 && i < units.lastIndex) {
        value /= 1024
        i++
    }
    val tenths = (value * 10).toLong()
    return "${tenths / 10}.${tenths % 10} ${units[i]}"
}

/** "3 H AGO", "2 DAYS AGO" … */
fun formatAgo(thenMs: Long, nowMs: Long): String {
    if (thenMs <= 0) return "NEVER"
    val mins = (nowMs - thenMs) / 60_000
    return when {
        mins < 1 -> "JUST NOW"
        mins < 60 -> "$mins MIN AGO"
        mins < 48 * 60 -> "${mins / 60} H AGO"
        else -> "${mins / (24 * 60)} DAYS AGO"
    }
}

/** "IN 5 DAYS", "IN 7 H" … */
fun formatUntil(targetMs: Long, nowMs: Long): String {
    val mins = (targetMs - nowMs) / 60_000
    return when {
        mins <= 0 -> "AT NEXT CHECK"
        mins < 60 -> "IN $mins MIN"
        mins < 48 * 60 -> "IN ${mins / 60} H"
        else -> "IN ${mins / (24 * 60)} DAYS"
    }
}

/** Decorative stardate for the header. */
fun stardate(ms: Long): String {
    val days = ms / 86_400_000L
    val tenth = (ms / 8_640_000L) % 10
    return "${78000 + days % 20000}.$tenth"
}

fun sanitizeFileName(name: String): String =
    name.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), "_")
        .trim()
        .trimEnd('.')
        .take(150)
        .ifBlank { "media" }
