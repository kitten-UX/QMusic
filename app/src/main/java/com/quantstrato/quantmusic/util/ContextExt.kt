package com.quantstrato.quantmusic.util

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper

/** 从 Compose 的 LocalView.context 中取出宿主 Activity。 */
tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
