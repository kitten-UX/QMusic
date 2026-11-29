package com.quantstrato.quantmusic.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.quantstrato.quantmusic.util.findActivity

/**
 * 统一管理系统栏：
 * - 图标明暗跟随当前配色（深色底用浅色图标，反之亦然）；
 * - 横屏播放页进入沉浸模式，隐藏状态栏（下滑可临时唤出）。
 */
@Composable
fun SystemBarsEffect(immersive: Boolean, darkTheme: Boolean = false) {
    val view = LocalView.current
    val activity = remember(view) { view.context.findActivity() } ?: return
    val controller = remember(activity, view) {
        WindowCompat.getInsetsController(activity.window, view)
    }

    LaunchedEffect(immersive, controller, darkTheme) {
        val lightIcons = !darkTheme
        controller.isAppearanceLightStatusBars = lightIcons
        controller.isAppearanceLightNavigationBars = lightIcons
        if (immersive) {
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.statusBars())
        } else {
            controller.show(WindowInsetsCompat.Type.statusBars())
        }
    }

    DisposableEffect(controller) {
        onDispose { controller.show(WindowInsetsCompat.Type.statusBars()) }
    }
}
