# QuantMusic

遵循 **Material Design 3** 的本地音乐播放器 · 0.15beta
包名 `com.quantstrato.quantmusic` · Kotlin + Jetpack Compose + Media3(ExoPlayer)

## 页面结构

```
曲库（主菜单）
 ├─ 左上角 Logo ─────────────▶ 设置（扫描、DJ、翻译、外观配色）
 └─ 点歌 ─▶ 播放页
              ├─ 上滑 ─────────▶ 收起回曲库（封面缩小飞入底部迷你播放器）
              ├─ 歌词按钮 ─────▶ 歌词页
              │                    └─ 点歌名 ─▶ 歌曲信息页
              ├─ DJ 过渡按钮 ──▶ 双解码器交叉混音（不可用时置灰）
              └─ 横屏 ─────────▶ 左 1 : 右 1.618 黄金比例全屏布局
```

- 全部页面切换使用 `AnimatedContent` 位移 + 淡入淡出，不做 Activity 硬切。
- 播放页与曲库之间是覆盖层 + 手势驱动转场：拖动时封面按进度实时缩放/位移到迷你播放器位置。

## 0.15beta 修复清单

| 问题 | 根因 | 修复 |
| --- | --- | --- |
| 切到歌词页 / 信息页时背景变透明 | 页面背景用 `alpha` 渐变的 `Brush`，且转场时前后两层同时淡入淡出，下层曲库会透出来 | `PlayerBackdrop` 改用 **不透明实色** `Brush`（`lerp(surface, primaryContainer, …)`，全程 alpha=1）；播放页进场改为 `slideInVertically`，不再 fade；根转场前进方向 `ExitTransition.None` |
| 切歌时专辑封面不跟着变 | `AlbumArt` 用 `produceState { if (value == null && …) }`，key 变化时 `value` 仍是上一首的 bitmap，永远命中"已加载"分支 | 改为 `LaunchedEffect(trackId, targetPx)` + `Crossfade`，先查 `ArtworkLoader.cached()` 命中缓存直接换图，未命中再异步解码 |
| 歌词句切换生硬、滑动后不回中间 | 行高亮切字号（15↔19sp）导致布局高度跳变，滚动位置漂移 | 字号固定 16sp，高亮只改 `graphicsLayer`（scale 0.93→1.04、alpha、translationY）；`centerOn()` 用 `repeat(3)` + `animateScrollBy` / `scrollBy` + `withFrameNanos` 做像素级居中；手滑结束 `delay(900)` 后自动回中 |
| DJ 过渡只是"渐弱" | 旧实现是单播放器音量曲线，本质仍是淡出淡入 | 重写为 **双解码器引擎**（见下文） |
| 动画不连贯 | 页面转场与内容动画缺少统一缓动 | 统一 `EmphasizedEasing = CubicBezierEasing(0.2f, 0f, 0f, 1f)`；返回用 `targetContentZIndex = -1` 做揭盖；标题/艺人用 `AnimatedContent` |
| 横屏像"窗口"、比例不对 | 四周留白 + 圆角卡片半透明底 | `LandscapePlayer` 去掉所有卡片与圆角，直接 `PlayerBackdrop` 铺满；`Row` 左 `weight(1f)` / 右 `weight(PHI)`，`PHI = 1.618f` |
| 横屏元素没对齐 | 封面尺寸与控件宽度各自计算 | 统一 `val side = minOf(maxWidth, (maxHeight - chrome).coerceAtLeast(88.dp))`，封面、歌名、进度、时间、控件全部 `width(side)` 左对齐 |
| 背景色不可改、缺少 MD3 自定义色 | 主题写死莫兰迪浅蓝 | 新增 `ui/theme/Palette.kt`：`ThemeSettings(seedArgb, backgroundArgb, dynamicColor)`，HSL 派生整套 tonal palette；设置页提供 8 个莫兰迪预设 + 色相滑块 + 7 个底色（含"自动"）+ Android 12+ 动态取色 |
| CI 无法启动 Gradle | 仓库缺 `gradle/wrapper/gradle-wrapper.jar`，`./gradlew` 直接报错 | 补入 8.11.1 官方 wrapper jar（43.5KB，校验 EOCD/中央目录一致、含 `GradleWrapperMain.class`），并把 `networkTimeout` 放宽到 120s |
| `TrackAnalyzer` 编译失败 | `codec` 声明为 `var codec: MediaCodec? = null`，循环内 `codec.dequeueInputBuffer(...)` 是可空调用，Kotlin 无法智能转换 | 改为 `val decoder = MediaCodec.createDecoderByType(mime)`，`codec = decoder` 留住 finally 释放，循环内全部走非空 `decoder` |

## DJ 双曲无缝衔接（真正的交叉混音）

`playback/PlaybackService.kt` 内维护主、副两个 `ExoPlayer`：

1. **自动选曲**：播放到剩余 `PRELOAD_LEAD_MS = 2500ms` 时，对 `nextMediaItemIndex` 的曲目调 `TrackAnalyzer.analyze`。
2. **算法解构声音**（`analysis/TrackAnalyzer.kt`）：
   - `MediaExtractor` + `MediaCodec` 解码最多 45s 的 PCM，按 `HOP_MS = 20` 求单声道 RMS 能量包络；
   - dB 域正向差分得 onset flux → 去均值 → 自相关，lag 落在 60–200 BPM 区间取峰，得到 BPM 与 `confidence = best/average - 1`；
   - `firstAttackMs()` 找第一个能量 > 10% 峰值且上升 > 1.6× 的位置，往前 90ms 预卷作为 `entryMs`（"从哪个位置进"）。
3. **准备**：副播放器 `ClippingConfiguration.setStartPositionMs(entryMs)`、`volume = 0`、`prepare()`。
4. **等功率交叉**（`startFade()`，步长 40ms）：
   `main.volume = cos(t·π/2)`、`aux.volume = sin(t·π/2)` —— 两条曲线平方和为 1，响度全程恒定。
5. **交接**（`handoff()`）：主播放器 `seekTo(aux.currentPosition)`，静音保持 `HANDOFF_SETTLE_MS = 280ms`，再用 300ms 把声音从 aux 交还主播放器，随后 `aux.stop()`。
6. **失败回滚**：`abortMix()` 恢复主播放器音量与 `MixState`。

节拍检测置信度不足时**不判"不支持"**，退化为 `fade = 5000ms` 的等功率长交叉（音乐类型上仍是无缝的）；只有连音频轨都解不出来（如纯 DSD、加密流）才把按钮置灰，此时 `PlayerUiState.djAvailable = false`、`djAnalyzing` 期间显示"DJ 分析中"。

## 版本与签名

- `versionName = "0.15beta"`，`versionCode = 15`；此后每版 +0.05，`versionCode = 版本号 × 100`（0.15 → 15，0.20 → 20）。
- 固定签名：`keystore/quantmusic.jks`（alias / storePassword / keyPassword 均为 `quantmusic`），debug 与 release 共用，**保证后续版本可覆盖升级**。该文件随仓库托管，GitHub Actions 直接用它签名。

## 构建（GitHub Actions）

本地不跑 Gradle，全部交给 CI。仓库 <https://github.com/kitten-UX/QMusic> **首次推送**：

```bash
cd /home/admin/文档/Code/QMusic
git init -b main
git add -A
git commit -m "feat: QuantMusic 0.15beta"
git remote add origin https://github.com/kitten-UX/QMusic.git
git push -u origin main
```

推送后 workflow 会因 `on: push` 自动触发；之后也可以手动触发与取包：

```bash
gh workflow run android-build.yml --ref main
gh run watch
gh run download <run-id> --name QuantMusic-apk
```

> 注意：仓库里必须包含 `gradle/wrapper/gradle-wrapper.jar`（43KB），否则 `./gradlew` 无法启动。该文件已入库，不要被 `.gitignore` 挡掉；同时 `keystore/quantmusic.jks` 也需入库，否则 release 签名步骤失败。

Workflow：`.github/workflows/android-build.yml`
- JDK 17 (temurin)、Android SDK `platforms;android-35` + `build-tools;35.0.0`
- `packages` 必须写成**单行空格分隔**（`'platforms;android-35 build-tools;35.0.0'`）。写成 YAML 多行块会被 `setup-android` 整体当成一个包名，报 `Failed to find package 'platforms;android-35\nbuild-tools;35.0.0'`。
- 显式写 `local.properties` 的 `sdk.dir`（`ANDROID_SDK_ROOT` 与 `ANDROID_HOME` 双兜底），否则 AGP 在 CI 上定位不到 SDK。
- `gradle/actions/setup-gradle@v4` 负责依赖缓存，Gradle 版本由 `gradle/wrapper/gradle-wrapper.properties` 锁定为 8.11.1（`networkTimeout` 放宽到 120s，避免首次拉 130MB 发行包超时）
- 产物 `out/*.apk` → artifact **`QuantMusic-apk`**，保留 30 天；失败时额外上传 `build-reports`

如需本地构建（可选）：`./gradlew :app:assembleDebug`（产物在 `app/build/outputs/apk/debug/`）。

## 代码结构

```
app/src/main/java/com/quantstrato/quantmusic
├── MainActivity.kt              # edge-to-edge、系统栏明暗、ACTION_VIEW
├── analysis/TrackAnalyzer.kt    # PCM 解码 + RMS 包络 + onset + BPM 自相关
├── data/
│   ├── MediaStoreRepository.kt  # 曲库查询 + 扫描过滤
│   ├── SettingsStore.kt         # 扫描过滤 / DJ / 翻译 / 主题（seed、背景、动态色）
│   ├── MetadataReader.kt        # 元数据 + 编码 + 全景声判定
│   ├── HiResInspector.kt        # FLAC / WAV 位深解析
│   ├── LyricsTranslator.kt      # 「原文 (翻译: 译文)」识别（全角/半角冒号）
│   ├── ArtworkLoader.kt         # 内嵌封面解码 + LruCache
│   └── lyrics/                  # ID3 / MP4 / FLAC / LRC 解析器
├── playback/PlaybackService.kt  # MediaSessionService + 双解码器 DJ 混音
└── ui/
    ├── QMusicApp.kt             # 导航与页面转场
    ├── PlayerViewModel.kt       # UI 状态、trackOf 兜底、DJ 可用性探测
    ├── PlayerScreen.kt          # 竖屏 / 横屏（黄金比例、全屏无卡片）
    ├── LyricsScreen.kt          # 歌词页
    ├── DetailScreen.kt          # 歌曲信息页
    ├── SettingsScreen.kt        # 设置页（含外观配色区）
    ├── theme/Palette.kt         # ThemeSettings + tonal palette 派生
    └── components/              # 封面、波浪控件、歌词视图、背景
```

## 说明

- 歌词来源：ID3 `SYLT`/`USLT` → MP4 `©lyr` → FLAC Vorbis → 同名 `.lrc`（UTF-8/GBK 自动识别）。
- 歌词翻译只识别括号内带「翻译:」前缀的片段，译文以 `onSurfaceVariant` 小一号字显示在原句下方，设置里可关闭。
- 杜比全景声是否点亮取决于设备解码能力与系统空间音频开关；引擎侧已开浮点输出、8 声道、`SPATIALIZATION_BEHAVIOR_AUTO`。
- 动态取色仅 Android 12（API 31）以上可用，低版本回落到自定义种子色。
