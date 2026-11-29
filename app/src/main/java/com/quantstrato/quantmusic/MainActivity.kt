package com.quantstrato.quantmusic

import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantstrato.quantmusic.data.SettingsStore
import com.quantstrato.quantmusic.ui.PlayerViewModel
import com.quantstrato.quantmusic.ui.QMusicApp
import com.quantstrato.quantmusic.ui.theme.QuantMusicTheme
import com.quantstrato.quantmusic.ui.theme.isDarkBackground

class MainActivity : ComponentActivity() {

    private val playerViewModel: PlayerViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(NAV_BAR_SCRIM, NAV_BAR_SCRIM)
        )
        super.onCreate(savedInstanceState)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            // 关闭系统栏强制对比度蒙层，防止状态栏 / 导航栏出现一条灰
            window.isNavigationBarContrastEnforced = false
            window.isStatusBarContrastEnforced = false
        }

        handleIntent(intent)

        setContent {
            val settings = remember { SettingsStore(applicationContext) }
            val themeSettings by settings.theme.collectAsStateWithLifecycle()
            val systemDark = isSystemInDarkTheme()
            val dark = themeSettings.isDarkBackground(systemDark)

            // 底色变深时状态栏图标必须跟着反色，否则会出现「白底白图标」
            LaunchedEffect(dark) {
                val style = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                }
                val navStyle = if (dark) {
                    SystemBarStyle.dark(Color.TRANSPARENT)
                } else {
                    SystemBarStyle.light(NAV_BAR_SCRIM, NAV_BAR_SCRIM)
                }
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = navStyle)
            }

            QuantMusicTheme(settings = themeSettings) {
                QMusicApp(playerViewModel = playerViewModel, darkTheme = dark)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.action != Intent.ACTION_VIEW) return
        val uri = intent.data ?: return
        playerViewModel.openExternal(uri)
    }

    private companion object {
        /** 三键导航栏的浅色蒙层，与页面背景接近，避免割裂。 */
        val NAV_BAR_SCRIM = 0xE6F6F7F8.toInt()
    }
}
