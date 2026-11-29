package com.quantstrato.quantmusic.util

import java.util.Locale

/** 毫秒 -> mm:ss（超过一小时显示 h:mm:ss）。 */
fun formatTime(ms: Long): String {
    val total = (ms.coerceAtLeast(0L)) / 1000
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
