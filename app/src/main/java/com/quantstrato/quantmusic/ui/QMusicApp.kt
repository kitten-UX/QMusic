package com.quantstrato.quantmusic.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.quantstrato.quantmusic.ui.components.QMusicBackground
import com.quantstrato.quantmusic.ui.components.SystemBarsEffect

private enum class RootRoute { Library, Settings }

private enum class PlayerPage { Main, Lyrics, Detail }

/** 页面转场统一曲线：起步快、收尾稳，避免掉帧观感上的「黏」。 */
private val EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

@Composable
fun QMusicApp(
    viewModel: PlayerViewModel,
    darkTheme: Boolean = false
) {
    val playerState by viewModel.player.collectAsStateWithLifecycle()
    val libraryState by viewModel.library.collectAsStateWithLifecycle()
    val scanSettings by viewModel.scanSettings.collectAsStateWithLifecycle()
    val djEnabled by viewModel.djEnabled.collectAsStateWithLifecycle()
    val translationEnabled by viewModel.translationEnabled.collectAsStateWithLifecycle()
    val themeSettings by viewModel.themeSettings.collectAsStateWithLifecycle()

    var root by rememberSaveable { mutableStateOf(RootRoute.Library) }
    var showPlayer by rememberSaveable { mutableStateOf(false) }
    var page by rememberSaveable { mutableStateOf(PlayerPage.Main) }
    var miniBounds by remember { mutableStateOf(Rect.Zero) }

    val configuration = LocalConfiguration.current
    val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE

    SystemBarsEffect(immersive = showPlayer && isLandscape, darkTheme = darkTheme)

    LaunchedEffect(viewModel) {
        viewModel.openPlayerEvents.collect {
            page = PlayerPage.Main
            showPlayer = true
        }
    }

    BackHandler(enabled = showPlayer || root == RootRoute.Settings) {
        when {
            showPlayer && page != PlayerPage.Main -> page = PlayerPage.Main
            showPlayer -> showPlayer = false
            else -> root = RootRoute.Library
        }
    }

    QMusicBackground {
        AnimatedContent(
            targetState = root,
            transitionSpec = {
                (fadeIn(tween(240, easing = EmphasizedEasing)) +
                    slideInHorizontally(tween(300, easing = EmphasizedEasing)) { it / 12 }) togetherWith
                    fadeOut(tween(160))
            },
            label = "root"
        ) { route ->
            when (route) {
                RootRoute.Library -> LibraryScreen(
                    libraryState = libraryState,
                    playerState = playerState,
                    onPlay = viewModel::playQueue,
                    onOpenPlayer = { page = PlayerPage.Main; showPlayer = true },
                    onOpenSettings = { root = RootRoute.Settings },
                    onRefresh = viewModel::refreshLibrary,
                    onImported = viewModel::importUri,
                    onTogglePlay = viewModel::togglePlayPause,
                    onMiniPlayerBounds = { miniBounds = it }
                )

                RootRoute.Settings -> SettingsScreen(
                    settings = scanSettings,
                    djEnabled = djEnabled,
                    translationEnabled = translationEnabled,
                    themeSettings = themeSettings,
                    onBack = { root = RootRoute.Library },
                    onToggleFormat = viewModel::toggleFormat,
                    onFolderMode = viewModel::setFolderMode,
                    onAddFolder = viewModel::addFolderTree,
                    onRemoveFolder = viewModel::removeFolder,
                    onToggleDj = viewModel::setDjEnabled,
                    onToggleTranslation = viewModel::setTranslationEnabled,
                    onSeedColor = viewModel::setSeedColor,
                    onBackgroundColor = viewModel::setBackgroundColor,
                    onDynamicColor = viewModel::setDynamicColor
                )
            }
        }

        AnimatedVisibility(
            visible = showPlayer,
            // 播放页是从底部升起的整屏层，进场不做淡入，避免中途透出底下的曲库
            enter = slideInVertically(tween(380, easing = EmphasizedEasing)) { it },
            exit = fadeOut(tween(200)) + slideOutVertically(tween(260, easing = EmphasizedEasing)) { it / 6 }
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = page,
                    transitionSpec = { playerPageTransition(initialState, targetState) },
                    label = "playerPage"
                ) { target ->
                    when (target) {
                        PlayerPage.Main -> PlayerScreen(
                            state = playerState,
                            isLandscape = isLandscape,
                            miniPlayerBounds = miniBounds,
                            djEnabled = djEnabled,
                            djAvailable = playerState.djAvailable,
                            djAnalyzing = playerState.djAnalyzing,
                            onDismiss = { showPlayer = false },
                            onOpenLyrics = { page = PlayerPage.Lyrics },
                            onOpenDetail = { page = PlayerPage.Detail },
                            onToggleDj = { viewModel.setDjEnabled(!djEnabled) },
                            onSeekFraction = viewModel::seekToFraction,
                            onPrev = viewModel::previous,
                            onNext = viewModel::next,
                            onTogglePlay = viewModel::togglePlayPause,
                            onShuffle = viewModel::toggleShuffle,
                            onRepeat = viewModel::cycleRepeatMode
                        )

                        PlayerPage.Lyrics -> LyricsScreen(
                            state = playerState,
                            onBack = { page = PlayerPage.Main },
                            onOpenDetail = { page = PlayerPage.Detail },
                            onSeek = viewModel::seekTo
                        )

                        PlayerPage.Detail -> DetailScreen(
                            state = playerState,
                            onBack = { page = PlayerPage.Main }
                        )
                    }
                }
            }
        }

        val error = playerState.error
        if (error != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(start = 20.dp, end = 20.dp, bottom = 92.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.errorContainer)
                    .clickable { viewModel.clearError() }
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }
    }
}

/**
 * 播放页内部三层（主播放页 / 歌词 / 信息）的转场：
 * - 前进：新页面从下方（歌词）或右侧（信息）盖上来，旧页面**不做淡出**，
 *   否则中途会看到下面那一层，观感就是「背景透明」；
 * - 返回：旧页面滑走，新页面用 `targetContentZIndex = -1` 压在下面，
 *   这样才是「揭盖」而不是「硬切」。
 */
private fun playerPageTransition(from: PlayerPage, to: PlayerPage): ContentTransform {
    val forwardEnter = tween(380, easing = EmphasizedEasing)
    val forwardExit = tween(220, easing = EmphasizedEasing)
    val backEnter = tween(320, easing = EmphasizedEasing)
    val backExit = tween(340, easing = EmphasizedEasing)

    return when {
        from == PlayerPage.Main && to == PlayerPage.Lyrics ->
            (slideInVertically(forwardEnter) { it } + fadeIn(tween(160))) togetherWith ExitTransition.None

        from == PlayerPage.Lyrics && to == PlayerPage.Main ->
            ((fadeIn(backEnter) + slideInVertically(backEnter) { -it / 8 }) togetherWith
                slideOutVertically(backExit) { it }).withZIndex(-1f)

        from == PlayerPage.Detail && to != PlayerPage.Detail ->
            ((fadeIn(backEnter) + slideInHorizontally(backEnter) { -it / 10 }) togetherWith
                slideOutHorizontally(backExit) { it }).withZIndex(-1f)

        to == PlayerPage.Detail ->
            (slideInHorizontally(forwardEnter) { it } + fadeIn(tween(180))) togetherWith ExitTransition.None

        else ->
            (fadeIn(forwardEnter) + slideInVertically(forwardEnter) { it / 10 }) togetherWith
                fadeOut(forwardExit)
    }
}

/** 让「正在滑走的旧页面」盖在目标页之上，形成揭盖效果。 */
private fun ContentTransform.withZIndex(index: Float): ContentTransform =
    apply { targetContentZIndex = index }
