package com.quantstrato.quantmusic.data

import android.content.Context
import android.net.Uri

/**
 * 记录用户通过 SAF 手动导入的音频文件（持久化读权限）。
 */
class ImportStore(context: Context) {

    private val prefs = context.applicationContext
        .getSharedPreferences("qmusic_imports", Context.MODE_PRIVATE)

    fun add(uri: Uri) {
        val current = prefs.getStringSet(KEY, emptySet()).orEmpty().toMutableSet()
        current.add(uri.toString())
        prefs.edit().putStringSet(KEY, current).apply()
    }

    fun uris(): List<Uri> = prefs.getStringSet(KEY, emptySet())
        .orEmpty()
        .mapNotNull { value -> runCatching { Uri.parse(value) }.getOrNull() }

    private companion object {
        const val KEY = "imported_uris"
    }
}
