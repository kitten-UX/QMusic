package com.quantstrato.quantmusic.ui.theme

import androidx.compose.ui.unit.dp

/** 黄金比例，横向布局与竖排间距的基准。 */
const val PHI = 1.618f

/**
 * 统一尺寸常量：所有页面的留白、圆角、控件尺寸都从这里取，
 * 保证封面 / 标题 / 进度条 / 按钮严格对齐。
 */
object QDimens {
    /** 页面左右统一留白 */
    val Gutter = 24.dp
    val GutterTight = 16.dp

    /** MD3 触控最小尺寸 */
    val TouchTarget = 48.dp

    /** 播放键（介于 FAB 56 与大 FAB 96 之间，保持拇指舒适区） */
    val PlayButton = 64.dp
    val TransportIcon = 28.dp

    /** 波浪胶囊按钮高度 */
    val PillHeight = 40.dp

    /** 封面圆角（MD3 extraLarge 28dp） */
    val ArtRadius = 28.dp
    val ArtRadiusSmall = 12.dp
    val CardRadius = 28.dp
}
