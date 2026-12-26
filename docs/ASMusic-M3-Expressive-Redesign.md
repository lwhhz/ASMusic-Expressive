# ASMusic Material 3 Expressive 前端重做说明

本文记录 Expressive 前端的设计来源、隔离边界、页面与组件、运行时接线、验证方式和已知缺口。设计输入来自仓库外的 `Android-MD3-Knowledge` 知识库，以及下列公开研究与案例（只借鉴原则和模式，不复刻界面与素材）：

- Google Design 的 Material 3 Expressive 研究：强调情绪表达、层级焦点、形状与色彩个性，以及有物理感的动效。
- Material Design 官方 *Building with M3 Expressive*：按钮组、加载指示器、悬浮工具栏、波浪进度等组件及其使用边界。
- Android Developers 的 Jetcaster Expressive 案例：媒体类应用的自适应布局、边到边内容与 Expressive 组件组合。
- Pocket Casts 与 Material 团队的合作研究：播放类应用把主要操作做大、把次级操作收进上下文工具栏的可用性结论。
- 知识库中的 Offbeat、Brewday、PrismGallery 样本：主题取色、动效降级和列表/网格节奏。

## 1. 设计概念：唱片台（Record Deck）

1. **少而稳的四个一级页**：今天、发现、音乐库、我的。旧版“新碟”并入发现，收听统计归入“我的”，避免功能并列过多。
2. **内容先行，操作为辅**：首页首先是每日精选/今日歌曲/推荐歌单/新碟；播放主按钮只在播放器放大，列表和卡片保持轻量。
3. **播放上下文常驻**：底部迷你播放器 + 可展开的全屏播放器 + 播放队列底部弹层 + 全屏原生日志歌词，互相可往返。
4. **颜色有纪律**：卡片与列表使用主题色；只有全屏播放器顶部渐变使用封面取色，避免整屏花哨。
5. **动效表达状态而不是装饰**：播放中才启用封面呼吸和波浪进度；暂停、非播放或“减少动态”时退回普通线性进度与静态内容。

## 2. 隔离边界

**发布与分支策略（当前口径）**：Expressive 是官方正式分发版本，由独立 `expressive` 分支维护与发布；`main` 保留旧 classic 液态玻璃版本作为历史归档。classic 已不再作为发布目标或并排比较对象，不将 expressive 的改动合并进 classic 发布分支。日常发布默认构建 `assembleExpressiveRelease`。2026-12-24 起，原 `experiment/material-shapes` 分支上的评论区修复、MaterialShapes 前端与播放页改版已整体合入 `expressive`（合并提交 `0e213cf`），正式成为 Expressive 发行代码的一部分；实验分支与合入前备份保留用于追溯与回退。

计划最初考虑独立 Git worktree，但仓库当时存在大量未提交改动，实际改为**同一工作区内用模块、构建变体、包名和数据空间隔离**，旧液态玻璃页面源码未修改：

| 边界 | 实现 |
| --- | --- |
| UI 模块 | 新增 `:expressive-ui`，只依赖 Compose BOM 2026.12.00、Material3 1.5.0、material-icons-extended、activity-compose；不依赖 `:app`、`:backdrop`、`:androidApp`，不导入 `com.kyant.*`、Haze、`com.github.kyant` |
| 边界检查 | `:expressive-ui:verifyExpressiveBoundary` 扫描源码 import 与模块 build 文件，并挂到 `check` |
| 构建变体 | `androidApp` 增加 `ui` flavor 维度：`classic` 与 `expressive`；Expressive 使用 `com.asmusic.app.expressive`、`1.4.0-pre.4-expressive`，minSdk 24（Material3 1.5.0 要求），classic 保持 23 |
| 桌面入口 | `androidApp/src/expressive/AndroidManifest.xml` 移除旧 `MainActivity`，以 `ExpressiveActivity` 作为 launcher，应用名 `ASMusic Expressive`，使用独立自适应图标 |
| 数据空间 | 独立 applicationId 带来独立沙盒；Expressive 新增 SharedPreferences `expressive_ui_preferences` 只存主题模式、动态取色、动效模式，其余偏好经端口读写旧设置 |
| 宿主解耦 | 新增 `AppHost` 接口与注册表；`MainActivity`、`MusicBridgeImpl`、`MusicRuntime` 不再直接引用 `MainActivity.instance`；`PlaybackService` 通过 `getLaunchIntentForPackage(packageName)` 找当前变体入口；FileProvider authority 改为 `${applicationId}.fileprovider` |
| 真实数据接线 | 只有 `androidApp/src/expressive/.../LegacyMusicAdapter.kt` 接触旧 `MusicBridge`；`:expressive-ui` 只认识 `MusicPorts` 接口 |

## 3. 模块与页面结构

```
expressive-ui/src/main/java/com/asmusic/expressive/ui/
├─ port/        MusicPorts.kt（端口契约）、FakeMusicPorts.kt（预览/测试假数据）
├─ design/      Theme.kt（品牌色/动态色、MotionScheme、减少动态）、CompositionLocals.kt
├─ components/  Components.kt（封面、分段按钮、播放键、列表行、空/错/加载态、悬浮工具条等）
├─ screens/     Home / Discover / Library / Profile / Search / DetailScreens /
│               PlayerScreen / Settings / Accounts / Stats / SelfCheck
├─ AppController.kt  导航、队列/播放控制、反馈消息
└─ ExpressiveApp.kt  应用壳、导航栏/导航轨、迷你播放器、全屏播放层

androidApp/src/expressive/java/com/kyant/backdrop/catalog/expressive/
├─ ExpressiveActivity.kt   注册宿主、初始化运行时、系统减少动态、挂载 ExpressiveApp
└─ LegacyMusicAdapter.kt   将 MusicBridge / MusicState 映射为 MusicPorts
```

页面与路由：

- **今天**：未登录时保留登录引导卡；登录后展示“每日精选”整卡 Hero（合成歌单，可点“查看歌单”进入完整歌单，也可播放/随机）、热门推荐（公开推荐歌单网格）、新碟上架（专辑网格）、排行榜（横滑）、你的歌单（横滑）与心动池 Banner（合成歌单，可播放或进入详情）。移除独立“今日歌曲”列表，避免与每日精选重复展示同一批歌曲；所有封面卡均可进入歌单或专辑详情。
- **发现**：ButtonGroup 分段切换“新碟 / 专辑 / 榜单”，双列封面网格，点击进入专辑或歌单详情。
- **音乐库**：ButtonGroup 分段“歌单 / 最近 / 本地 / 下载”；喜欢音乐卡片、本地权限引导与本地搜索。
- **我的**：账号卡、累计/今日/连续指标、本周目标进度、账号与登录、收听统计、诊断与修复、设置、版本信息。
- **搜索**：输入框带提交与清空按钮、历史 FlowRow 芯片可单删/清空、歌曲/歌手横滑/专辑双列结果、平台告警。
- **详情**：歌单、专辑、歌手、本地歌单、喜欢详情共用封面 Hero + 播放全部/随机/下载 + 曲目列表；歌手页额外展示专辑网格。
- **全屏播放器**：封面呼吸（仅播放且非减少动态）、封面取色顶部渐变、喜欢、可拖进度条/无障碍自定义动作、模式/上下一首/84dp 播放键/队列、`HorizontalFloatingToolbar`（喜欢/歌词/下载/分享海报）。
- **歌词与队列**：全屏逐行歌词（高亮、字号、翻译、点击行跳转、底部进度与控制；歌词源带逐字时间轴时，当前行随播放进度逐字点亮，可在设置中关闭“逐字高亮”）；紧凑窗口的队列是 `ModalBottomSheet`，展开窗口的队列直接替换右侧播放面板作为二级页（返回箭头/系统返回回到播放面板）；两者都支持拖拽柄上下重排（拖到列表可视区域上下边缘时自动滚动并继续换位）、上/下移无障碍按钮、点击切歌、切换播放模式。原生歌词顶部“沉浸”按钮进入 AMLL 沉浸歌词，分享歌词海报走旧桥生成并调起系统分享。
- **AMLL 沉浸歌词**：`:expressive-ui` 内自包含 `AmllImmersiveLyrics`，复用主工程离线 `assets/amll` 页面但只通过独立端口与本地 `WebViewAssetLoader` 取封面/接收进度回调；不做任何 `com.kyant.*` 引用。原生歌词是默认路径，AMLL 只在显式进入时挂载，隐藏系统栏并在退出时恢复；离开即停止加载并销毁唯一 WebView；打开时会等待歌词替换完成后重新推送 `amllSetTime`/`amllSetPlaying`，暂停进入也定位到当前行；封面按 1024px 上限解码并以 JPEG 92 缓存为同源资源，供流体采样与静态模糊背景共用；减少动态时使用静态封面背景。行数据带逐字时间轴时向 AMLL 传入 `w` 字词区间。
- **设置 / 账号 / 统计 / 自检**：主题与动态取色、动效模式、音质、歌词字号/翻译/逐字高亮、周目标、缓存统计与确认清理、自检与修复、三平台二维码登录（2 秒轮询）、24 小时柱状图与 Top 榜。

自适应：宽度 `< 600dp` 使用底部 NavigationBar，播放器仍为全屏覆盖层；`>= 600dp` 使用左侧 NavigationRail，展开播放器时在右侧以常驻面板显示（`>= 840dp` 时面板宽 420dp，否则为窗口宽度 42% 且不小于 280dp），内容列表与迷你播放器保持可见；面板内的队列作为二级页替换播放器，不弹全屏底部弹层。详情页在 `>= 600dp` 采用左侧封面/信息/操作与右侧曲目列表双栏（`>= 840dp` 左栏 360dp，主操作“播放全部”为整行主按钮，“随机/下载”为次按钮行），`< 600dp` 保持封面与三枚操作按钮同一行。`>= 720dp` 的 `PlayerScreen` 仍保留封面/控制双栏，以适配竖屏平板等宽而高的场景。一级返回手势由 `PredictiveBackHandler` 接管，按手势进度对内容做轻微缩放与透明度预览，减少动态时关闭预览。所有一级内容通过 `WindowInsets.safeDrawing` 避开状态栏与手势区。

## 4. Expressive 组件使用

- `ButtonGroup` + `toggleableItem`：设置分段、发现分段、音乐库分段、音质/主题/目标等。
- `LinearWavyProgressIndicator`：仅在播放中且未减少动态时用于进度；其他情况 `LinearProgressIndicator`。
- `HorizontalFloatingToolbar`：播放器次级操作收纳。
- `ContainedLoadingIndicator`（`LoadingBlock`）、大圆角 Surface 卡片、强调字重 typography、Material `MotionScheme.expressive()/standard()`。
- `AnimatedContent` / `AnimatedVisibility` / `Crossfade`：播放/暂停图标、全屏播放层与页面切换，时长和是否启用受 `LocalReduceMotion` 控制。

## 5. 运行时映射要点

- `PlayerPort` 用 `snapshotFlow` 观察 `MusicState` 的当前曲、播放状态、队列、播放模式、喜欢、登录、账号与下载集合；进度单独合并 `positionMs/durationMs`。播放、切歌、拖动、队列重排、喜欢、音质均转发旧桥。
- `CatalogPort` 并行拉取每日推荐、心动池、个人歌单、新碟、公开热门歌单与榜单；搜索调用 `searchMulti` 并保留各平台错误为 warning；网易云专辑/歌手使用直连接口，QQ/酷狗走 `albumDetail`/`artistDetail`。每日精选与心动池在映射层生成稳定键 `daily:wy` / `heart:wy` 的合成歌单，`playlistDetail` 对这两类歌单返回完整曲目。
- `LibraryPort` 区分个人歌单、本地歌单与本地/下载/最近/喜欢曲目；本地权限通过 `suspendCancellableCoroutine` 包装旧回调；下载前过滤本地条目。
- `LyricsPort` 对网易云走 `lyricResult`，其余平台走 `lyricFor`，空结果给出“这首歌暂时没有歌词”；映射到 `LyricLineUi` 时保留 `LyricWord` 的逐字时间轴（`timeMs/durationMs/text`），无逐字数据的行 `words` 为空并自动退回整行高亮。
- `AccountsPort` 创建二维码、轮询状态、登出；统计与自检直接映射旧 `PlayStats` / 自检结果。
- `SettingsPort` 读取旧设置与新 Expressive 偏好并合并为 `UiPreferences`；旧 `setAudioCacheLimitMb` 的 512–20480 MB 限制决定选项为 512MB/1GB/2GB/4GB。
- 系统“移除动画”（`ANIMATOR_DURATION_SCALE == 0`）在 `ExpressiveActivity.onResume` 重新读取，与旧 `motionReduced`、新动效偏好共同决定是否降级。

## 6. 验证

已执行的自动化与构建验证：

```bash
./gradlew :expressive-ui:testDebugUnitTest          # 26/26 通过：AppController 7 + LyricsIndex/MotionPolicy 6 + Robolectric Compose 13
./gradlew :expressive-ui:verifyExpressiveBoundary   # 通过
./gradlew :expressive-ui:compileDebugAndroidTestKotlin  # 通过（设备测试 APK 可编译）
./gradlew :expressive-ui:ktlintCheck                # 通过
./gradlew ktlintCheck                               # 全仓通过
./gradlew :androidApp:testClassicDebugUnitTest      # 通过
./gradlew :androidApp:testExpressiveDebugUnitTest   # 通过（LegacyMusicMappingTest 8 项）
./gradlew :androidApp:assembleClassicDebug          # 通过
./gradlew :androidApp:assembleExpressiveDebug       # 通过
./gradlew :androidApp:assembleClassicRelease        # 通过
./gradlew :androidApp:assembleExpressiveRelease     # 通过
./gradlew :baselineprofile:assembleNonMinifiedRelease  # 通过
```

自动化测试覆盖说明：

- 纯 JVM：控制器状态归约/路由返回/队列重排/模式循环、歌词二分索引（含重复时间戳与万行时间线）、逐字歌词活动词索引与文本一致性降级、减少动态策略（波浪/封面呼吸/AMLL 流体背景）以及 `MotionPolicy` 组合。
- 适配器映射（`androidApp/src/testExpressive/.../LegacyMusicMappingTest.kt`，8 项）：网易云/QQ/酷狗/本地同 ID 的稳定键不互撞并可回建旧 `Song`、每日精选/心动池合成歌单可点击且稳定键唯一、下载标记合并、本地歌单封面回退与 stableKey、播放模式往返、队列索引越界钳制、加载部分失败保留上游错误或回退文案、逐字歌词字段保留。
- `ExpressiveAppRobolectricTest`（Robolectric 4.16.1 + Compose UI Test，固定 411×891dp/560dpi）：四个一级页切换、播放/暂停、打开播放器、队列重排与播放模式切换、拖拽柄语义节点存在、搜索提交与历史、输入 350ms 防抖自动搜索且不污染历史、设置主题/减少动态持久化、首页网络错误与重试；首页存在“每日精选”且不存在“今日歌曲”，点击“查看歌单”进入完整歌单并显示“歌曲 · 6”与“播放全部”；`w700dp` 导航改左侧 Rail、详情页左封面右曲目双栏（断言标题位于曲目表左侧）、`w840dp` 展开 Rail 下打开播放器且列表仍可见，并在侧栏打开队列进入二级页、关闭后回到“正在播放”；`ar-rXA-ldrtl` 伪 RTL 导航与页面；`fontScale = 2.0` 下首页主卡与播放器可操作；封面/取色失败回退主题色。
- `src/androidTest/.../ExpressiveAppTest.kt` 保留了等价的设备 Compose 交互用例（供非 MIUI 设备或 CI 运行）。当前真机为 MIUI，`connectedDebugAndroidTest` 启动测试 Activity 时被系统后台启动策略阻塞（测试进程存活但 Activity 未进入前台）；因此本机以 Robolectric 结果为准，设备组未标记为通过。

真机走查（Xiaomi 23013RK75C，Android 17 / API 37，1440×3200，560dpi）覆盖：

- 冷启动首页、未登录引导卡、新碟真实网络数据、封面加载与占位渐变；
- 发现分页（新碟/榜单）与榜单详情 100 首真实数据、详情页标题与列表；
- 点歌播放、队列自动切歌、迷你播放器、全屏播放器、暂停/继续、上一首/下一首；
- 全屏歌词真实时间轴高亮、歌词页内队列弹层、迷你播放器的立即切歌、分享歌词海报调起系统分享；
- 音乐库各分段、本地权限引导、未登录空态；
- 我的概览（真实收听统计 2 次/3 分钟/1 天、目标 3/700）、设置、浅色主题切换、动态取色、缓存统计与确认框、自检与修复（18 项正常 / 5 项提醒 / 0 项异常）、统计 24 小时柱状图；
- 账号页网易云二维码创建与轮询；
- 搜索输入 “Jay” 后提交，返回 20 首跨平台真实结果；本轮另验证输入停顿后自动搜索（搜索页输入防抖）、队列第一项通过拖拽柄下滑一位后序号从 1 变为 2，返回键依次关闭队列弹层、收起播放器并退至桌面；
- 宽屏/自适应由 `w700dp`、`w840dp` Robolectric 用例覆盖常驻侧栏播放器、详情双栏与侧栏队列；
- 平板真机走查（OnePlus OPD2409，Android 17 / API 37，2400×3392 @420dpi）：横屏 `w1292dp×h914dp` 与竖屏 `w914dp×h1292dp` 均验证 Rail、首页、专辑详情双栏（横屏左栏 360dp、竖屏未展开播放器时左栏 264dp）、右侧 420dp 播放面板和面板内队列替换视图；真机发现并修复详情操作区在大屏下“下载”图标单独掉到第二行的问题（现为整行主按钮 + 随机/下载次按钮行），并修复侧栏队列仍弹底部大弹层的问题；队列拖到列表底部边缘可自动滚动到末尾并把第 1 首拖到第 14 位，向上拖回也触发反向自动滚动，测试后队列顺序已恢复；歌词页显示随播放进度的当前行高亮，AMLL 沉浸面板使用真实封面背景并正常退出；
- 亮色主题状态栏/导航栏图标：`ExpressiveApp` 把主题明暗回调给宿主 `ExpressiveActivity`，通过 `WindowCompat.getInsetsController` 设置 `isAppearanceLightStatusBars`/`isAppearanceLightNavigationBars`，亮色下图标为深色、深色下恢复浅色；平板真实登录态截图确认状态栏时间与系统图标为黑色。
- 宽屏信息密度：发现页与音乐库按窗口宽度使用 2/3/4/5 列自适应卡片网格（<600dp 2 列、<900dp 3 列、<1100dp 4 列、更宽 5 列），分段控件与喜欢卡片限宽 640dp。平板亮色真实数据截图确认发现页一屏可见 8 张封面、音乐库一屏可见 5 张歌单封面，不再出现超大卡片。
- 首页重做与去重：删除独立“今日歌曲”列表，每日精选作为同一份合成歌单只出现一次；每日精选、心动池、热门推荐、新碟上架、排行榜与个人歌单均可进入完整详情。平板真机（OnePlus OPD2409，横屏亮色，未登录公开数据）核对：Hero “查看歌单”进入 31 首完整歌单，热门推荐首卡进入 35 首完整歌单，新碟首张进入 16 首专辑详情，飙升榜进入 100 首榜单详情，个人歌单进入 93 首详情；5 列网格与横滑区填充宽屏。同时把详情页封面解码档位统一为 512px，修复大尺寸详情封面在部分网易云封面 URL 上只显示占位渐变的问题。
- 性能基线（Expressive 官方分发，OnePlus OPD2409 横屏，清空 gfxinfo 后四次同坐标滑动，今天页已加载信息流）：

| 指标 | expressive 实测 |
|---|---|
| 冷启动 `am start -W TotalTime`（3 次，ms） | 825 / 829 / 882，中位 829 |
| 滑动帧 50 / 90 / 95 / 99 分位（`dumpsys gfxinfo`） | 10 / 12 / 21 / 93ms |
| Janky frames | 20 / 367（5.45%），无超过 700ms 的卡死帧 |
| 结束后 `TOTAL PSS` | 261,501 KB |

classic 已废弃，不再作为性能或体验对照基线。
- 横屏/宽屏 NavigationRail 布局；
- “减少动态”下播放器显示普通进度条、封面不呼吸，歌词滚动改为直接跳转；
- 独立应用包安装与冷启动；
- AMLL 沉浸歌词：播放中从原生歌词“沉浸”进入，离线 bundle 渲染日文原文+中文翻译并定位当前行；暂停在 1:37 打开时准确居中“だけど僕らもう未来なんて、ない”；返回退出后系统状态栏/手势栏恢复；连续进出两次无崩溃；
- 200% 字体真机抽查：首轮发现每日精选卡封面右侧按钮被挤压成竖排“随机”及歌手名过度截断，已改为大字体下封面/标题纵向排布、按钮 FlowRow 换行、元数据可折两行；复测按钮与标题完整可读（系统 `font_scale` 已恢复 1.0）。

## 7. 已知缺口与后续

1. **自适应范围（已确认不做折叠屏）**：已实现并测试 `<600dp` 底部导航、`>=600dp` 左侧 NavigationRail、`>=600dp` 展开播放器常驻右侧面板（列表保持可见）、`>=600dp` 详情页左右双栏、`>=720dp` 全屏播放器双栏、宽屏面板内队列二级页；已在 OnePlus OPD2409 平板横竖屏真机走查并通过 700dp/840dp Robolectric 配置。经确认本轮不适配折叠手机/铰链姿态。
2. **无障碍与预测性返回范围（已确认不做 TalkBack 走查）**：核心可点击控件保留中文 `contentDescription` 或文本语义，Compose 语义测试已定位按钮；一级页面返回已改用 `PredictiveBackHandler` 并按手势进度做缩放/淡化预览，播放器全屏层仍用 `BackHandler` 收起、弹层走系统默认返回；未在真机手势导航中逐帧观察预测性返回动画。RTL 仅用 `ar-rXA-ldrtl` 伪语言验证导航/页面不崩，未逐页检查镜像细节。TalkBack 完整流程按要求不执行。
3. **性能基线首轮已量化，场景收集已脚本化**：上表已记录 Expressive 在平板上的冷启动、信息流滑动帧与内存基线；歌单长列表滚动、播放器展开/收起已由 `scripts/measure-expressive-scenarios.sh` 按轮采集 gfxinfo 分位与 TOTAL PSS（见第 12 节与 `artifacts/expressive-perf-20261224/`）。实测暴露的歌单滚动 P90 偏抖与播放器首次展开重帧留待后续单独立项优化。
4. **登录态深度流程**：Expressive 与 classic 均已在平板登录真实账号；已用真实账号数据走查今天页、发现页与音乐库的歌单/封面展示。登录后的心动池同步、喜欢同步、下载与本地权限实际音乐写入仍建议逐项完整走查；适配器字段映射已由 `LegacyMusicMappingTest` 覆盖。classic 已废弃，不再作为对照对象。
5. **设备 Compose 测试执行环境**：按当前决定跳过 `:expressive-ui:connectedDebugAndroidTest`（无其他可用设备）；`androidTest` 用例保留并可编译，供后续 CI/模拟器执行，本机自动化以 Robolectric Compose 用例为准。
6. **搜索与重排交互细节**：搜索已实现输入 350ms 防抖自动查询，并用 `requestId` 丢弃过期响应（显式提交仍立即触发并写入历史，自动搜索不污染历史）；队列已支持专属拖拽柄直接上下拖动重排、拖到可视区域上下边缘自动滚动、稳定键避免换序重建打断手势，并保留上/下移按钮。
7. **AMLL 背景观感**：封面改为 1024px 上限、JPEG 92 同源缓存，供流体采样与静态模糊背景共用；已用真实网络封面在平板进入/退出沉浸歌词验证。减少动态走静态封面路径、完整动效走流体路径的逻辑仍由单测覆盖；不同封面在低亮度/高对比场景下的主观观感可继续抽查。
8. **逐字歌词 / 旧文档**：`LyricLineUi` 已保留旧歌词仓库 yrc/KRC 解析出的逐字时间轴，原生歌词当前行按 `LyricsIndex.activeWordIndex` 逐字点亮（文本拼接不一致时回退整行），AMLL 通过 `w` 字段接收同一份时间轴；设置页新增“逐字高亮”开关，无逐字数据的歌曲自动退化为整行高亮。真机验证了当前行歌词与 AMLL 渲染，另需用带明确 yrc 的主流歌曲逐字核对视觉节奏。`docs/` 中历史任务书记录保持原样，README、CONTRIBUTING、CI 和 `scripts/build-android.*` 已更新为显式变体命令，其中 Expressive 发布命令与独立 `expressive` 分支策略为当前正式分发口径（`main` 仅归档 classic）。
## 8. 首页深化：发现页转型、心动模式、封面配色与评论区（2026-12-24）

本轮按知识库 `Android-MD3-Knowledge` 的 M3 Expressive 规范补齐首页内容密度与播放页互动，四项改动均已落到 Expressive 与真实网易云适配层。

### 8.1 内容调研与发现页转型
- 网易云首页的信息层级为：每日推荐、心动模式、私人雷达/歌手推荐、热门推荐歌单、新碟上架、排行榜与个人歌单。上一轮首页已覆盖每日精选、热门推荐、新碟、榜单与个人歌单，原发现页只有“新碟/专辑/榜单”三段，与首页重复，故转型为**分类歌单广场**。
- 分类为：全部、华语、流行、摇滚、民谣、电子、说唱、爵士、古典、轻音乐、影视原声、游戏、动漫、欧美、日语、韩语、粤语；顶部 `FilterChip` 横向滚动，网格按 `responsiveGridColumns` 自适应 2/3/4/5 列，支持分页“加载更多「分类」歌单”直至全部展示。
- 数据源：`https://music.163.com/api/playlist/list?cat=<分类>&limit=<n>&offset=<n>&order=hot`（公开 GET，Referer/浏览器 UA，返回 `playlists[].id/name/coverImgUrl/playCount/trackCount/creator.nickname` 与 `total`）；封面归一化为 `?param=400y400`。实测 `全部` 679、`流行` 2583、`华语` 1955 条；点击任意歌单进入 `AppRoute.PlaylistDetail` 查看完整曲目。

### 8.2 心动模式与首页并排双卡
- 官方心动模式依据“我喜欢的音乐（红心歌单）+ 当前播放歌曲”推荐，特点是**已喜欢的老歌与算法推荐的新歌交替**；该功能依赖网易云登录，未登录时点击会提示“需要登录网易云才能使用心动模式”并跳转账号页。
- 首页旧 `DailyHero` 与底部 `HeartPoolBanner` 已替换为 `HeroPair`：左卡“今日推荐 / 每日精选”，右卡“官方推荐 / 心动模式”，使用 `Row(height(IntrinsicSize.Min))` 等高并排；字体缩放 ≥1.5 时纵向堆叠，避免大字体挤压。
- 心动卡主按钮调用 `controller.ports.player.enterHeartMode(true)`，进行中显示“心动模式进行中”；“心动歌单”可进入未播放的完整合成歌单，“试听歌单”播放合成歌单；`fillHeartStream` 按官方逻辑在 `nextRecommended()` 与 `nextLikedOldSong()` 间交替，`heartPoolSongs()` 合并心动接口与红心歌单并去重，最多 12 首。

### 8.3 外观：封面配色（全局 / 仅播放页）
- 设置 → 外观 → “封面配色”提供“关闭 / 全局 / 仅播放页”，持久化于 Expressive 偏好 `cover_color_mode`。
- `Theme.kt` 的纯 Kotlin `coverDerivedColorScheme(base, palette)` 由封面主色衍生 primary/onPrimary/primaryContainer/secondary/tertiary/表面层次与 outline，保留 error 色与明暗基底；`ExpressiveTheme` 新增 `colorSchemeOverride`。
- 全局模式：`ExpressiveApp` 监听 `state.player.current?.coverUrl` 与模式，经 `ports.artwork.palette(url)` 取色后覆盖整个 `AppShell`（首页、发现、音乐库、我的、设置及评论 Sheet 同步变色）。
- 仅播放页模式：`PlayerScreen` 外层取色并嵌套 `MaterialTheme` 包裹 `PlayerScreenContent`（含 AMLL 沉浸歌词、全屏歌词与停靠队列）；AppShell 保持默认主题。

### 8.4 歌曲评论区与播放页工具栏
- 播放页底部 `HorizontalFloatingToolbar` 原来的第二个喜欢按钮替换为 `ChatBubbleOutline` 评论按钮（`contentDescription = "查看评论"`），顶部标题行原有喜欢按钮保留；工具栏顺序为：评论、歌词、下载、分享。
- 新增 `CommentsSheet.kt`（`ModalBottomSheet`）：评论总数、推荐/最热/最新排序、分页加载 20 条、点赞/取消点赞、楼中楼回复与父评论引用（被回复用户/内容）、发表评论（140 字上限）、删除自己的评论（确认弹窗）、未登录时底部“登录网易云音乐后参与评论 / 去登录”、加载/空态/错误重试。
- 接口：评论列表 `/weapi/v1/resource/comments/R_SO_4_$id`；点赞 `/weapi/v1/comment/like|unlike`（失败回退旧 `/api/comment/like`）；发表 `/weapi/resource/comments/add`；删除 `/weapi/resource/comments/delete`；楼中楼使用新版 `/weapi/resource/comment/floor/get`，参数 `parentCommentId`、`threadId=R_SO_4_$id`、`limit`、`time`——旧 `/weapi/comment/floor` 已返回 404 “接口未找到”。`parseCommentPage` 兼容 `data.total` / `data.totalCount`、空列表成功响应与错误响应，并读取 `showFloorComment.replyCount` 回退。
- 真机只读验证了评论列表、总数（例如 1470 / 9800 / 21 条）、推荐/最热/最新切换、空楼中楼状态；为避免向真实账号发布内容，发表/删除/点赞写接口未在真机实际提交，逻辑由单测与接口解析覆盖。

### 8.5 本轮验证
- 自动化：`ktlintCheck`、`verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（含新增 `CoverColorSchemeTest` 3 项与首页/发现/评论/设置 UI 测试）、`:androidApp:testExpressiveDebugUnitTest`（含新增 `NeteaseCommentParseTest` 4 项）通过；`:androidApp:assembleExpressiveDebug` 与 Release 构建通过。
- 平板真机（OnePlus OPD2409，Android 17 / API 37，2400×3392 @420dpi）：首页今日推荐/心动模式双卡并排；登录态点击“开启心动”成功播放并提示“已开启心动模式：红心老歌与新歌交替推荐”；发现页分类切换（华语）与进入歌单详情（28 首）正常；播放页右下工具栏仅顶部一个喜欢图标、底部评论入口可打开评论区；设置“全局”时首页/我的/评论 Sheet 随封面变为暖黄配色，“仅播放页”时首页恢复中性主题而右侧播放面板仍保持封面暖黄配色。

### 8.6 下一轮待办（用户已指定）
- 下载音质选择弹窗、已下载歌曲删除、下载与本地歌曲的在线封面/歌词适配；本轮不扩展实现。（已于第 10 节完成）

## 9. 正式版界面：评论区 UI 打磨与 MaterialShapes 融入（2026-12-24）

本节改动最初在独立实验分支 `experiment/material-shapes` 上迭代，先修复评论区 UI，再把 M3 Expressive 的 `MaterialShapes` 融入封面、播放器控件、底部迷你播放栏、当前曲目、播放动效与各类小组件；只改表现层，不覆盖既有功能、不新增功能。上一轮的下载/本地歌曲等待办按用户要求本轮跳过。第九轮收尾后已整体转正合入 `expressive` 正式分支（见 9.16），本节的“实验”措辞仅保留为过程记录。

### 9.1 实验前备份与回退
- 备份提交：`56634f6`（`checkpoint: Expressive 前端实验前快照（2026-12-24，评论区修复与 MaterialShapes 之前）`），包含接手时全部未提交工作树、`expressive-ui` 模块、文档与测试。
- 备份分支 `backup/expressive-pre-shapes-20261224` 与标签 `backup-expressive-pre-shapes-20261224` 均指向 `56634f6`。
- 完整回退（保留实验现场）：在项目根目录执行 `git stash push -u -m "material-shapes-experiment"`，再 `git switch backup/expressive-pre-shapes-20261224`；恢复实验：`git switch experiment/material-shapes` 后 `git stash pop`。
- 单文件回退：`git restore --source=56634f6 -- <file>`；实验新增的 `design/ExpressiveShapes.kt` 在彻底回退时需手动删除。

### 9.2 评论区 UI 修复
- 修复评论正文尾随换行导致的行高不一致（展示前 `trim()`）；评论行改为左侧头像 + 昵称/时间 + 正文/引用 + 回复/删除，右侧独立点赞列（心形始终有“赞”或数量，避免点击跳动）；压缩上下留白提高平板同屏条数；排序分段控件限宽 420dp 居中。
- 楼中楼：空态/错误态用 `fillParentMaxHeight` 居中；页头显示“回复 @用户 · N 条回复”；仅在点击具体回复时出现“回复 @xxx / 取消回复”，并聚焦输入框；与顶楼内容重复的引用块隐藏（`hideQuote`）；删除回复同步维护 `repliesTotal` 与父评论 `replyCount`。
- 保留分页、140 字上限、点赞、发布、删除、登录态分支与既有测试依赖的文本/描述（“关闭评论”“发送评论”“最热”“最新”“写评论…”等）。

### 9.3 MaterialShapes 体系与落地
- 新增 `design/ExpressiveShapes.kt`：按角色维护封面/小封面/头像/标记/卡片/胶囊/光环形状池，按稳定 key 的哈希确定性选形，保证同一首歌在列表、迷你栏、播放页轮廓一致；提供 `RoundedPolygon.toExpressiveShape()`、`MorphShape`、`rememberMorphShape`、`PlaybackShapeGlyph`（Circle↔Cookie4Sided 循环形变 + 慢速旋转，减少动态/暂停时静止）。
- 共享组件 `Components.kt`：`CoverArt` 支持任意 `Shape`；`ExpressivePlayButton` 在 Circle↔Cookie4Sided 间随播放状态弹簧形变；新增 `ShapedIconButton`（48dp 触控目标 + 语义）；`SectionHeader` 加形状标记；`TrackRow` 当前曲目用 Slanted 选中底、播放形变标记、小封面形状；`PlaylistCard` 封面形状与标题字重；`PageTitle` 增加 Slanted 装饰条；加载/错误/空态与 `LightPill` 使用形状徽章。
- 页面接入：首页双卡（Arch/Slanted 封面、形状标记、Cookie 规则下的形状化图标）、播放页（形状封面 + 旋转光环、Heart 喜欢按钮、播放模式/上一首/下一首/队列形状按钮、Slanted 装饰条、歌词页与队列拖拽高亮）、底部迷你栏（封面/播放入口/下一首/播放中形变标记）、详情页（封面/头像形状 + 光环）、搜索（历史 chip 形状、歌手头像）、我的/统计/音乐库/账号（头像形状、指标图标、柱状图不规则形状条、SoftBurst 喜欢徽章）、评论区（头像形状与点赞胶囊）。
- 关键取舍：`MaterialShapes` 多边形在大宽高比容器上会深度切角，`Surface(shape=...)` 还会把命中测试裁到轮廓内，实测平板上每日精选卡左下“播放 31 首”与右上“查看歌单”点不到。为此新增无裁剪的 `ShapedPanel`（只绘制形状背景、不裁内容与命中区域），文本密集/含按钮的大卡片改用非对称圆角容器 `ExpressiveShapes.container(key)` / `playerBarShape`，把 Cookie/Puffy/Slanted/Heart/SoftBurst 等形状留给封面、头像、图标、徽章、指示器与动效，兼顾大胆轮廓与可读、可点。

### 9.4 本轮验证
- `:expressive-ui:compileDebugKotlin`、`:expressive-ui:ktlintCheck`、`:expressive-ui:testDebugUnitTest`（32 项，含 700dp/840dp 宽屏用例）、`:androidApp:assembleExpressiveDebug` 通过；调试过程中用一次性几何探针确认 Cookie9 等在 16%/86% 位置会落在轮廓外，修复后删除探针。
- 真机（OnePlus OPD2409，横屏 2400×3392 @420dpi，`5acc91d4`）走查：首页双卡按钮可点、播放 31 首正常开始并切换封面主色；底部迷你栏形状封面/形变播放按钮/下一首可点，播放中显示波浪进度与形变标记；右侧播放页封面 + 旋转光环、喜欢按钮、五枚形状控制按钮与形变暂停图标显示正常，无崩溃；音乐库/我的页面卡片带非对称圆角与形状封面、指标徽章；评论区列表密度、头像形状与输入框显示正常（输入框保留圆角胶囊以避免宽高比拉伸下轮廓怪异）。

### 9.5 二次修正：大宽高比遮罩自适应与评论面板贴底
- 问题：`MaterialShapes.Arch`/`Slanted` 直接作为首页顶部两张横向封面与当前选中歌曲整行的蒙版，在大宽高比下被等比缩放成压扁拱形/斜四边形，视觉变形明显；评论区打开时底部悬空且四角变圆。
- 首页双卡封面：`CoverArt` 改用 `ExpressiveShapes.heroMediaShape`（自适应圆角矩形，圆角按短边 24% 计算并限制在 18–28dp），保留大幅面可读性；MaterialShapes 改为贴在封面右上角的独立小贴纸——每日精选 `Cookie6Sided` + 音符、心动模式 `SoftBurst` + 红心，不再被拉伸。
- 选中歌曲行：`TrackRow` 选中底改用 `ExpressiveShapes.selectedRowBackgroundShape`（自适应圆角矩形，圆角随行高在 14–22dp 间自适应），保留行内 `PlaybackShapeGlyph` 形变播放标记与形状小封面，MaterialShapes 仍承担状态与封面识别。
- 评论区悬空根因：上一轮把 `Modifier.fillMaxHeight(0.94f)` 传给了 `ModalBottomSheet` 自身，Material3 的 sheet surface 从对话框窗口顶部锚定，因此只占 94% 高度并在屏幕底部留下 6% 透明条（约 48dp），看起来像悬浮圆角卡片。现从 `ModalBottomSheet` 移除高度 `modifier`，显式 `contentWindowInsets = { WindowInsets(0, 0, 0, 0) }`，由内部 `Column` 承担 `fillMaxHeight(0.92f)` 与 `imePadding()`/`navigationBarsPadding()`；面板 surface 完整贴住屏幕底边并在导航栏区域保持背景连续，内容不被系统栏遮挡。
- 新增 `AdaptiveRoundedRectShape` 与 `AdaptiveRoundedRectShapeTest`（宽幅圆角仅随高度变化、夹取区间、不超过短边一半 3 项），`:expressive-ui:ktlintCheck`、`:expressive-ui:testDebugUnitTest`（35 项）、`:androidApp:assembleExpressiveDebug` 通过。真机复测：首页两张卡片为圆角矩形封面 + Cookie/SoftBurst 徽章，选中歌曲行为圆角矩形高亮且播放形变标记正常；评论区连续关闭/返回/重新打开两次，面板底边始终贴底、输入框完整可见，无悬空与圆角跳变。实验前备份 `56634f6` 与 `backup/expressive-pre-shapes-20261224` 分支/tag 仍保留，可随时回退。

### 9.6 第三轮修正：无阴影高对比迷你栏、底部滚动歌词与形状校准
- 知识库依据：`01-Foundations/elevation.md` 强调层级可通过不同颜色角色而非阴影表达（重叠容器使用对比色角色）；`01-Foundations/color-system.md` 的 `inverseSurface`/`inverseOnSurface` 角色族用于浮层/高对比反向配色；`01-Foundations/shape-system.md` 避免在拉长容器里强行套非圆角 MaterialShapes。
- 底部迷你播放栏：移除 `ShapedPanel` 的 `shadowElevation = 2.dp`；改用 `inverseSurface` 背景 + `inverseOnSurface` 内容 + `inversePrimary` 强调色（播放/暂停按钮填充 `inversePrimary`、图标用 `inverseSurface`；下一首按钮用半透明 `inverseOnSurface` 容器；波浪进度条使用 `inversePrimary` 与半透明轨道）。`ExpressivePlayButton` 增加可选 `containerColor`/`contentColor` 参数；去阴影后仍以强对比色角色与页面背景清晰分离。
- 底部播放栏滚动歌词：新增 `components/MiniLyricTicker.kt`，由 `MiniPlayerBar` 复用 `LyricsPort` 按曲目加载歌词、`LyricsIndex.currentLine` 随播放进度取当前行；当前歌词按行垂直滑入切换，超长行使用 `basicMarquee` 横向滚动两遍，并在下方显示翻译；减少动态模式下改为静态单行截断。无歌词或未加载时回退显示歌手名；小标题保留歌名。新增 `UiPreferences.showMiniLyrics`（默认开启，持久化到 expressive 首选项），设置页歌词区新增“底部播放栏歌词”开关，并复用已有“显示翻译”开关（更新说明为播放页与底部播放栏同步生效）；开关在真机实时切换验证通过，均保留可回退默认开启状态。
- 播放页：封面后方旋转光环原偏移 `x/y = size * 0.035` 导致旋转中心不同心，现移除偏移、尺寸改为 `size * 1.08` 并与封面同心，旋转稳定居中；喜欢按钮的 `MaterialShapes.Heart` 改为偏正方形的 `Cookie4Sided`（选中用 primary 填充与白心图标），并用注释说明图标承担心形语义而非按钮外轮廓；同时去掉歌手行前的 Slanted 变形短条。
- 四个主页面（今天/发现/音乐库/我的）共用 `PageTitle`：去掉副标题左侧的 Slanted 装饰条与包裹 Row，副标题直接跟随标题左对齐，避免小尺寸 Slanted 被压扁变形。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:testDebugUnitTest`（36 项，新增迷你栏歌词/译文显示、进度换行、设置开关与语义点击测试）、`:androidApp:assembleExpressiveDebug` 通过；真机走查首页/我的标题无装饰形变、底部栏无阴影且黑底粉调强对比、歌词与译文随曲目显示、两枚歌词开关实时生效、播放页光环居中与喜欢方块形状选中态正常。实验前备份与回退路径保持不变。

### 9.7 第四轮修正：主题色迷你栏、歌词位置与进度条、等高首页卡、播放页手势与控件呼吸
- 知识库依据：`01-Foundations/elevation.md` 与 `color-system.md` 的“用颜色角色而非阴影表达层级”原则——上一轮 `inverseSurface` 纯黑对比过重，本轮改为深浅主题下的深色主题角色：亮色用 `primary` 底 + `onPrimary` 内容，暗色用 `primaryContainer` 底 + `onPrimaryContainer` 内容；仍保持 `ShapedPanel` 零阴影（`shadowElevation` 默认 0），用色彩分离保证可读性。
- 底部迷你播放栏：歌词从歌名下方移出，放到歌名/歌手信息块与控件组之间的空白区域，紧贴控件组左侧右对齐（`MiniLyricTicker(alignEnd = true)`，宽屏与手机紧凑布局均生效）；翻译继续显示在歌词下方并受“显示翻译/底部播放栏歌词”两个开关实时控制。控件组补齐“上一首”（Cookie6Sided）+ 形变播放/暂停按钮 + “下一首”（Cookie4Sided），保留“上一首/播放/暂停/下一首”语义。进度条替换原波浪/线性进度为自定义 `MiniPlayerProgressBar`：在栏内水平/底部内缩的 7dp 胶囊（`RoundedCornerShape(percent = 50)`），轨道色与播放器底色完全一致，已播放部分用 `lerp(barColor, onBar, 0.28f)` 稍亮，并带可访问的 `播放进度` 语义。
- 首页等高：`HeroPair` 中 `HeartModeCard` 去掉原先 `padding(top = 14.dp)` 的错落偏移，两张卡片在 `IntrinsicSize.Min` 行内同为 `weight(1f).fillMaxHeight()`；真机确认“每日精选/心动模式”顶底边对齐。
- 播放页防误关与手势：`AppController.selectTab` 改为只切换 tab 与清空 `backStack`，不再重置 `playerExpanded/queueExpanded`，宽屏侧边栏切换页面时播放页保持打开；关闭方式保留收起箭头、系统返回，并新增从顶部栏下滑关闭的手势（`detectVerticalDragGestures` 累计下拉，取消/未达 88dp 阈值时 `spring` 回弹，超过阈值调用 `closePlayer()`，整页随拖动位移并轻微淡出）。底部迷你栏新增向上拖动打开播放页（60dp 阈值、拖动时上移/微放大反馈，未达阈值回弹），打开/关闭过渡改为 `slideInVertically/slideOutVertically` 从底部整页滑入滑出 + 淡入淡出，减少动态模式下仍为 0 时长淡入淡出。
- 播放页控件呼吸：播放中且未开启减少动态时，播放模式/上一首/形变播放键/下一首/队列/喜欢按钮通过 `rememberInfiniteTransition` 共享 1800ms 往返呼吸相位，各自以不同相位、小幅 `sin` 缩放（`graphicsLayer` 仅图层失效，不触发整页重组）；播放键背后增加随呼吸扩散渐隐的圆形光环；暂停或减少动态时无动画、无光环。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:testDebugUnitTest`（37 项，新增 `AppControllerTest.selectingTabDoesNotCloseExpandedPlayer`，并扩展迷你栏测试覆盖“下一首/上一首”切换及原有歌词/译文/开关语义）、`:androidApp:assembleExpressiveDebug` 通过。新真机 `e91fb0f`（1440×3200 @560dpi，Android 真机）安装走查：首页两卡等高；迷你栏深主题色无阴影、胶囊进度与已播亮色可见，歌词与译文位于歌名与控件组之间并右对齐，上一首/播放/下一首三键可用；播放页顶部下滑可关闭回首页，迷你栏上滑可打开播放页；封面光环同心；播放页控件呼吸动效连续抓帧测得播放键尺寸在 258–266px 间随相位变化；喜欢按钮为偏方 Cookie4Sided。实验前备份 commit `56634f6`、分支 `backup/expressive-pre-shapes-20261224` 与同名 tag 保持不变，可随时回退。

### 9.8 第五轮重做：播放页 8 组重做与长按封面流星收藏
计划文档：`docs/ASMusic-Player-Redesign-Plan.md`。本轮先在实验分支建立新回退点：commit `b12dc20`（`checkpoint: 播放页重做前 Expressive 实验现场快照（2026-12-24）`），分支/标签 `backup/expressive-pre-player-redesign-20261224` 指向同一提交；旧回退点 `56634f6` / `backup/expressive-pre-shapes-20261224` 保持不动。回退时可 `git switch backup/expressive-pre-player-redesign-20261224`（或 `git restore --source=b12dc20 -- <file>` 单文件回退）。

- 去呼吸与去光环：删除播放页控件组的 `rememberInfiniteTransition` 呼吸动画与播放键光环（仅保留封面本身的轻微呼吸）；删除播放页封面后方的旋转光环；删除 `DetailScreens.kt` 详情头图（歌单/专辑/歌手共用）封面背后错位下移的 `haloShape` 底形，真机歌单详情确认封面为独立形状、无错位底形。
- 底栏调深与三件套同行：底部控制行拆为左侧 `Cookie7Sided` 播放模式、中间 56dp 胶囊底栏（评论/歌词/下载/分享四按钮）、右侧 `Cookie9Sided` 播放队列，三者同高、间距 8dp、互不合并，右上角不再放列表按钮；胶囊底栏容器改为更深的主题色（亮色 `lerp(secondaryContainer, primary, 0.20)`、暗色 `lerp(secondaryContainer, primaryContainer, 0.35)`），零阴影，左右形状按钮用 `primaryContainer/onPrimaryContainer`。
- 巨大翻页控件：新增 `screens/PlayerControls.kt` 的 `PlayerStage`：左侧 `Cookie4Sided` 上一首、右侧 `Cookie6Sided` 下一首，尺寸 `min(maxWidth*0.42, 196dp)`，分别向屏幕外偏移 `shapeSize/3`、只露出 2/3；图标向屏幕内偏移 `shapeSize/6`，位于“可见区域与屏幕边缘”的水平中心。中间歌名/歌手·专辑居中放在两侧形状之间的文本车道（`padding = 可见宽度 + 10dp`），最多 2 行歌名 + 1 行支持信息并省略，真机长标题“沉溺（你让我…”换行后未侵入两侧形状。
- 播放进度胶囊：新增 `PlaybackCapsule` 替换原独立进度条与播放键：72dp 高、28dp 圆角的圆角矩形长条，底 `primary`、已播部分 `lerp(primary, onPrimary, 0.26f)`、图标 `onPrimary`；点按切换播放/暂停；长按 500ms 后放大 1.04 并隐藏播放/暂停图标，显示 4dp 竖向滑块，上方弹出 `inverseSurface/inverseOnSurface` 圆角气泡显示“当前 / 总时长”，拖动松手调用 `seekToFraction`；保留播放/暂停语义、进度范围语义及“快进/快退百分之十”无障碍动作。
- 顶栏红心：右上角原列表入口替换为 `ShapedIconButton` 红心（`Cookie4Sided` 偏方形轮廓，选中填充 `primary` + 实心红心图标，语义“喜欢/取消喜欢”）；原评论、歌词、下载、分享与队列逻辑保持可用。
- 长按封面流星收藏：新增 `screens/CoverMeteor.kt`（`CoverMeteorState` 状态机 + `CoverMeteorOverlay` 画布，位于播放页渐变背景之后、封面与控件之前绘制，因此流星从封面背后向四周射出）。未喜欢时，长按封面 500ms 进入蓄力，1.5s 内封面逐渐放大（最多 +12%）并从封面边缘 360° 持续发射且发射频率随蓄力平方增长（`4 + 84·c²` 条/秒，上限 220 颗），蓄满时触发双冲击波 + 88 颗流星爆发、封面弹一下并完成收藏（`toggleLike` 并提示“已加入我喜欢的音乐”）；提前松手取消蓄力并弹簧收回、不收藏；已喜欢时只提示“《曲名》已在喜欢的音乐中”，不取消喜欢；切歌和重置时清空粒子。流星颜色改为高饱和主题色 + 封面彩色取色（带色相偏移的蓝/青/金/粉/薄荷与主题 tertiary），亮头白芯 + 多段渐变拖尾；减少动态模式长按直接完成收藏、不播放连续动画。
- 顺带修复：首页“每日精选/心动模式”两卡标题被右侧“查看歌单/心动歌单”按钮挤压成“每日…”的问题——把链接按钮移到顶部标签行、标题独占下一行（两卡仍等高并排）；真机确认完整显示“每日精选”“心动模式”。清理 `PlayerScreen.kt`、`DetailScreens.kt`、`HomeScreen.kt` 中因重做产生的无用 import。
- 自动化：新增 `CoverMeteorStateTest` 5 项（蓄力粒子随进度增长且封顶、爆发冲击波/88 粒子及淡出停止、重置清空、无封面边界不生成、流星配色高饱和且互不重复）；`ExpressiveAppRobolectricTest` 新增 1 项，覆盖新播放页巨大上一首/下一首点击切歌、顶部唯一红心喜欢/取消喜欢、“播放模式：列表循环→单曲循环”切换、进度胶囊范围语义与“快进百分之十”动作；`ExpressiveAppRobolectricTest` 原有 17 项（含 700dp/840dp 宽屏、200% 字体、RTL、评论、首页双卡）继续通过。`:expressive-ui:ktlintCheck`、`:expressive-ui:testDebugUnitTest`（共 43 项）、`:androidApp:assembleExpressiveDebug` 通过。
- 真机走查（`e91fb0f`，1440×3200 @560dpi）：首页两卡完整标题且等高；进入歌单详情无错位底形；迷你栏上滑打开播放页、顶部栏下滑关闭；巨大上一首/下一首点击切换正常（含两行长标题不越界）；底栏循环模式按钮切换后图标变化并提示“单曲循环”、队列面板显示“300 首 · 单曲循环”；底栏评论打开评论 Sheet、歌词打开全屏歌词、下载提示入队、分享提示正在准备歌词分享图，均能正常返回；长按封面蓄力/满蓄力彩色流星爆发、红心变实心并提示“已加入我的喜欢的音乐”，已喜欢长按仅提示不取消，短按未蓄满松手不收藏；长按播放胶囊放大隐藏图标并显示“当前 / 总时长”气泡、拖动松手正常（前轮已验）。真机停留在播放页（悬溺已取消喜欢、歌曲播放中）。

### 9.9 第六轮：律动封面、随机 Morph、自选封面形状与一体化播放容器
计划文档：`docs/ASMusic-Rhythm-Shapes-Plan.md`。本轮回退点：commit `c33c817`，分支/标签 `backup/expressive-pre-rhythm-shapes-20261224`；更早的 `b12dc20`、`56634f6` 备份保持不变。知识库依据：`01-Foundations/spacing.md`（8dp 基线、16dp 结构间距）、`color-system.md`（动态装饰只用主题色角色）、`shape-system.md`（大容器不直接拉伸 MaterialShapes，形变用原生 `androidx.graphics.shapes.Morph` + Compose spring）、`motion.md` 与 Material3 容器转换/Compose `SharedTransitionLayout` 官方调研结论（单一可交互进度驱动连续容器）。

- 封面律动与同形波纹：新增 `design/MusicPulse.kt`，播放且非减少动态时由帧时钟驱动 0.56s 的纯视觉节拍（奇偶拍 1/0.72 accent），暂停或减少动态归零；封面在既有呼吸上叠加最多 +2% 的节拍缩放；`screens/CoverRhythm.kt` 用当前封面 Shape 的 Outline Path 在封面后方绘制 3 圈错相的 `primary/tertiary` 主题色描边波纹，随节拍扩散并渐隐，暂停/减少动态时静止。
- 主题色流星与红心：`CoverMeteor` 改为仅使用主题 `primary/secondary/tertiary` 派生的 12 色亮/中/暗色板，不再混入封面取色；播放页右上红心选中/未选中分别用 `primary/onPrimary` 与 `primaryContainer/onPrimaryContainer` 并随播放页主题（含封面取色模式）经 `animateColorAsState` 过渡。
- 上一首/下一首随机原生 Morph：形状池取 Cookie4/6/7/9/12、PuffyDiamond、Slanted、Sunny；切歌时用 `Random` 重选一对互不相同且避开上一对的形状，`rememberMorphingShape` 用 AndroidX `Morph` + Material3 `toPath` + 原生 spring 形变（减少动态直接切换）；两侧控件与封面共享同一呼吸/节拍相位。
- 自选播放页封面形状：新增 `PlayerCoverShapeOption` 9 项（自动跟随歌曲 + 8 个 MaterialShapes），`UiPreferences.playerCoverShape` 持久化到 SharedPreferences（`player_cover_shape`），`LegacyMusicAdapter`/`FakeMusicPorts`/`AppController` 全链路接线；播放页顶栏右侧新增跟随当前形状的形状态按钮，打开三列九宫格 `PlayerCoverShapeSheet`，选中后封面与波纹、流星边界同步变形并落盘，重启与切歌保持。
- 播放胶囊间距：`PlaybackCapsule` 与底栏之间按知识库结构间距由 2dp 调为 16dp；新增通用 `components/SeekCapsule.kt` 供播放页与迷你栏复用（点按切线、长按放大隐藏图标/显示滑块+上方时长气泡、拖动松手 seek，保留进度范围与快进/快退无障碍语义）。
- 一体化播放容器：新增 `design/PlayerSheetState.kt` 与 `ExpressivePlayerSheet.kt`。手机端首页+迷你栏+导航栏常驻，单一 `progress`（0=迷你栏、1=全屏）驱动 overlay 容器几何：迷你栏矩形连续插值到全屏、圆角 28/28/12/28→0、底栏主题色→播放页 `surface`（由播放页回传，兼容封面取色主题）；内容层用同一圆角路径裁剪并在 `[0.38,0.88]` 淡入由 0.94→1 缩放，迷你栏在 `[0,0.16]` 交叉淡出，起止帧重合。迷你栏上滑/播放页全屏任意位置（歌词、评论、队列等模态开启时除外）下滑、顶部箭头、系统返回全部写同一状态；展开阈值 0.24、收起阈值 0.82，drag 在 draw/graphicsLayer lambda 中读取避免逐帧重组；宽屏保留原侧栏逻辑。
- 迷你栏进度胶囊：旧 `MiniPlayerProgressBar` 替换为 `SeekCapsule`（24dp 高、最大圆角、轨道与迷你底栏同色、已播更亮、无图标、语义“播放进度”），长按放大 1.08 倍显示手柄与上方溢出气泡，点按只切换播放不打开播放页。
- 自动化：新增 `MusicPulseAndSheetTest` 5 项（节拍信封/时钟、skipPair 随机互异且避开上一对、封面形状选项 9 项与解析、sheet 拖动 clamp 与减少动态 settle）；`ExpressiveAppRobolectricTest` 追加 3 项（迷你进度点按切换不展开播放页、形状面板选择写偏好并关闭、收起按钮动画回首页且播放继续），原有 43 项（含宽屏、字体、RTL、评论、首页）继续通过；`CoverMeteorStateTest` 更新主题色断言。`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（共 51 项，0 失败）、`:androidApp:assembleExpressiveDebug` 全部通过。
- 真机走查（`e91fb0f`，1440×3200 @560dpi）：首页与迷你栏正常；迷你进度点按切换且不误开播放页；长按出现 1:57/3:41 气泡与手柄、1.08 倍缩放完全落在迷你栏内不溢出面板；迷你栏上滑容器连续生长中段与全屏展开；播放页全屏下滑容器收缩裁剪回首页；顶栏箭头收起；形状面板选择 PuffyDiamond 后封面与波纹同步变形并落盘 `player_cover_shape=puffy_diamond`，重启/切歌保持且翻页 shape 随机变化；红心、主题色波纹与节拍律动正常。截图见会话 `shots/v8-*.png`、`v9-home.png`、`v9-mini-scrub.png`、`v9-after-scrub.png`。

### 9.10 第七轮：真实音频律动、三层迷你进度、歌词页预测返回与官方按压反馈
计划文档：`docs/ASMusic-RealAudio-Lyrics-Back-Plan.md`。回退点：commit `8883425`，分支/标签 `backup/expressive-pre-real-audio-lyrics-20261224`。知识库依据：`01-Foundations/motion.md`（Expressive fast spatial `dampingRatio=0.6f, stiffness=800f`，按压缩放 0.96，减少动态降级 `snap()`）、`01-Foundations/interaction-states.md` 与 `02-Components/buttons.md`（pressed 状态层 10%、保留涟漪、预测性返回支持组件）。

- 真实音频驱动的非固定节拍律动：`androidApp` 侧新增 `LegacyAudioAnalyzer`，用 Media3 `AudioProcessor` 在解码后旁路采样 PCM，计算低频/中频/高频 RMS 能量，经 `AudioReactivePort` 送到 UI；`MusicPulse` 重写为平滑能量 + 自适应基线 + onset 起始点检测，波纹由 onset 事件队列不定时触发，封面/巨大翻页控件呼吸跟随真实能量；暂停、切歌或减少动态时归零。
- 迷你播放器三层结构与长按调时长：Layer 1 底层形状背景；Layer 2 进度按同一 shape 裁剪覆盖整个宽度的底层；Layer 3 放封面/信息/控件/歌词，正常状态无缝融合。长按整条迷你栏隐藏 Layer 3，在播放器外上方升起更大的时间气泡并横向拖动 scrub，松手 seek 后恢复；不再做整条放大，也移除了点进度暂停。
- 歌词页合并、模式记忆与预测性返回：新增 `screens/LyricsOverlay.kt`。全屏歌词作为自下而上弹簧进入的覆盖层，`PredictiveBackHandler` 把系统返回手势 progress 1:1 写入页面位移（`progress.snapTo(1f - event.progress)`），取消回弹、提交滑出后关闭，返回键走同一路径；`UiPreferences.lyricsImmersive` 持久化到 SharedPreferences（`lyrics_immersive`），顶栏“普通 / 沉浸”分段一点切换并在重进时保持；沉浸页保留同一退出/返回路径。播放页 `PlayerSheetState` 的返回进度也接入 `PredictiveBackHandler`，宽屏队列面板与侧栏各有独立返回处理。
- 沉浸歌词质感与黑白控件：顶栏改为黑到透明纵向渐变，底部加透明到黑渐变；新增与普通页同款的进度条 + 上一首/播放/下一首控件，固定黑白配色不跟随主题；`ExpressiveSeekBar` 开放 `progressColor/trackColor` 供两套配色复用；进入沉浸时隐藏系统栏并记录/恢复原浅色状态栏图标设置，首帧用组合时捕获的 status/navigation inset 锁定顶栏与底栏位置，避免 inset 归零导致图标压状态栏。
- 官方物理按压反馈：新增 `components/PressFeedback.kt`（`collectIsPressedAsState` + `spring(0.6f, 800f)` 缩放至 0.96，减少动态 snap；`ExpressiveIconButton` 保留 M3 默认 10% 状态层/涟漪）；接入顶栏图标、红心/形状按钮、巨大上一首/下一首、播放暂停胶囊、底部工具栏、歌词页顶栏与播放控件；`SeekCapsule` 点按时 0.96 弹簧缩放 + 10% 状态层，长按 scrub 放大与点按 toggle 行为保持不变。
- 自动化：`ExpressiveAppRobolectricTest` 新增 `lyricsModeSwitchPersistsAndKeepsTransportControls`（进入歌词、切换沉浸落盘、黑白同款控件存在、退出重进保持偏好、切回普通）；同时修复迷你栏根语义 `mergeDescendants = true` 使既有文本点击用例继续通过。`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（共 52 项，0 失败）、`:androidApp:assembleExpressiveDebug` 全部通过。
- 真机走查（`e91fb0f`，1440×3200 @560dpi）：真实播放歌曲时封面外出现不规律主题色波纹（`v10-player-1/3.png`），暂停静止；迷你栏三层进度满宽填充，长按隐藏第三层并在外部显示大气泡 `0:53 / 4:19`（`v10-scrub.png`）；播放页打开、普通/沉浸切换与落盘、退出重进保持、系统返回键关闭歌词均通过（`v11-*`、`v11b-*`）；沉浸页 inset 修复后顶栏位于状态栏下方、底部黑白控件与安全区正常（`v11b-immersive.png`、`v12-final-immersive-2.png`）；播放页播放胶囊长按进入 scrub 显示时间气泡与滑块（`v11b-press-capsule.png`）。首次切入沉浸 WebView 加载前有约 2–3 秒黑帧，加载完成后歌词与渐变正常。
- 已知验证限制：adb `input motionevent` 注入的边缘拖动未能触发系统预测返回手势，因此歌词页/播放页预测返回的“跟手中段与取消回弹”仅通过代码路径、单测与 `KEYCODE_BACK` 提交路径验证，未在真机录到预测返回跟手帧；宽屏队列面板返回分支仅代码实现，未在真机走查。

### 9.11 第八轮：律动门槛、翻页形状裁切、迷你栏慢速上滑卡死、歌手/专辑控件与评论图标对齐
回退点：commit `33b0db7`，分支/标签 `backup/expressive-pre-round8-20261224`。知识库参考：`02-Components/chips.md`（32dp 容器、18dp 图标、主题色角色）、`01-Foundations/icons.md`（同一套图标保持统一风格与视觉体量，允许不扭曲几何的光学修正）、`01-Foundations/interaction-states.md`。

- 真实音频律动更易触发：`MusicPulseState` 过门槛由 `baseline+0.115 / rise 0.06 / drive 0.34 / gap 0.14` 降到 `baseline+0.052 / rise 0.025 / drive 0.22 / gap 0.11`，基线自适应上下速率改为 1.1 / 0.4；`LegacyAudioAnalyzer` 把归一化上限从 -10 dB 放宽到 -4 dB（6 dB 余量）并下调低/中/高频增益（1.6 / 1.3 / 2.0），避免母带响度把 bass/level 顶到 1.0 饱和而压平能量上升。新增单测验证 0.28 的中等能量上升也能触发 ripple。
- 翻页 MaterialShapes 裁切修复：逐一计算 `skipShapePool` 的归一化边界均在 [0,1] 内（`Cookie4Sided`、`PuffyDiamond`、`Sunny` 等恰好触边），裁切来自 `PlayerStage` 外层 `BoxWithConstraints` 与内层 lane 的 `clipToBounds()` 把呼吸/律动/按压放大后的形状切片。移除两处裁剪，文字区左右安全距由 `visibleWidth + 10dp` 加到 `+16dp`。真机播放态确认 Cookie/Slanted/Puffy 等边缘完整，且标题、歌手/专辑控件不贴边。
- 迷你播放器慢速上滑卡死修复：根因是 `withTimeoutOrNull(longPressTimeoutMillis)` 包住了整个初始等待和拖拽循环；上滑持续时间超过长按超时后，拖拽循环在 `awaitPointerEvent` 处被超时取消，`beginDrag()` 留下的 `overlayActive=true` 与半开 progress 永远等不到 `openPlayer/settle`，此时 `playerExpanded` 仍为 false，系统返回也无法触发收起。重构为超时只保护滑前面的检测阶段，识别为垂直拖拽后立即跳出超时作用域再单独跑拖拽循环（并按 down 起点计入首段位移）；返回处理补兜底：`PlayerScreen` 的 sheet `PredictiveBackHandler` 在 `!playerExpanded` 时直接 `settle(0)`，`AppShell` 返回在残留 overlay 时优先收起。真机 `e91fb0f` 复测：650ms 按住后移动回弹/scrub 正常、1.5s 慢速上滑完整展开、普通快速上滑展开、系统返回正常收起。
- 播放页歌手/专辑控件：歌名下方纵向排列两枚 32dp 胶囊控件（18dp Person / Album 图标）。歌手使用 `primaryContainer` 底 + `onPrimaryContainer.copy(alpha=0.78f)` 淡色文字，专辑使用 `primary` 底 + `onPrimary` 深色文字，均带官方 0.96 按压反馈与涟漪。点击通过 `ArtistUi` / `PlaylistUi(kind=Album)` 构造 `ArtistDetail` / `AlbumDetail` 路由；手机形态先 `closePlayer()` 收起到迷你栏再跳转，宽屏 dock 保留播放页；本地歌曲保留展示但不可跳转。新增 Robolectric 用例覆盖歌手/专辑详情跳转与播放页收起。
- 评论图标视觉对齐：真机截图像素测量显示 `ChatBubbleOutline` 是底栏四个图标中唯一的描边版，且其指向尾部导致视觉重心比其余三个图标高约 4px（≈1.2dp）。按图标规范统一为同组填充风格 `Icons.Rounded.ChatBubble`，再对不对称气泡做不动几何的光学下移 `1.5dp`；复测暗像素重心：评论 156.3、字幕 155.3、下载 156.2、分享 157.1（同一基线，差 <2px）。
- 自动化：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（54 项，0 失败，新增歌手/专辑跳转与低门槛律动两个用例）、`:androidApp:assembleExpressiveDebug` 全部通过。真机走查截图：`r8-fix-hold650.png`、`r8-fix-swipe1500.png`、`r8-playing-a/b/c.png`、`r8-player-natasha.png`、`r8-artist-page.png`、`r8-album-page3.png`、`r8-back-from-player.png`、`r8-quick-swipe-open.png`、`crop-toolbar-r8.png`。

### 9.12 第九轮：悬浮底栏、发现页分段按钮、迷你栏长按修复与随机静态形状时间气泡

回退点：commit `c3e8b39`，分支/标签 `backup/expressive-pre-round9-20261224` / `expressive-round9-base-20261224`。知识库参考：`02-Components/navigation-bar.md`、`02-Components/button-group.md`、`01-Foundations/shape-system.md`（12dp/28dp 均属圆角十档合法值；马甲形变只用于交互状态/进行中/环境变化，不用于本处静态气泡）。

- 悬浮导航底栏：新增 `ExpressiveShapes.floatingNavigationBarShape`（`topStart/topEnd=12dp` 小圆角、`bottomEnd/bottomStart=28dp` 大圆角）。`AppNavigationBar` 改为 `Surface` 包裹的原 `NavigationBar`：`surfaceContainerHigh`、零阴影、`WindowInsets(0)`、外置 `padding(start/end=16dp, top=4dp, bottom=8dp)`，选中/未选/指示器角色与四项导航语义保持不变。迷你播放器 `playerBarShape` 左下角由 28dp 改为 12dp，与右下角一致。
- 发现页分类按钮组：`Components.kt` 新增 `ExpressiveScrollableSegmentedControl`（横向滚动 `Row` + `ToggleButton` + 全圆角 `ToggleButtonShapes`，高 40dp、水平内边距 18dp、间距 8dp、列表左右 16dp，选中 `primary/onPrimary`、未选 `surfaceContainerHigh/onSurfaceVariant`），`DiscoverScreen` 替换原 `LazyRow + FilterChip`，筛选逻辑与状态不变，视觉对齐音乐库分段按钮。
- 迷你播放器长按修复：重构 `SeekCapsule` 手势——向上滑打开播放页的识别只接受向上位移，长按后的水平/向下抖动阈值放宽到 `touchSlop * 2.5f`；长按等待超时后拖动以最后触点 x 为原点避免进度跳变；`scrubbing` 用 `try/finally` 保证取消/松手后一定恢复第三层。长按触发时第三层隐藏，第二层满宽进度条露出，播放器外上方出现时间气泡，横向拖动实时 seek。
- 随机静态 MaterialShape 时间气泡：新增 `components/ScrubTimeBubble.kt`（136×84dp、`inverseSurface/inverseOnSurface`、零阴影）；第一行当前时间用大号 `titleLargeEmphasized` + `tnum`，第二行“总长 M:SS”用小号 `labelMedium` 72% 不透明度。`ExpressiveShapes.bubblePool` 收录 Cookie4/6/7/9/12、PuffyDiamond、Slanted、Sunny，`randomBubbleShape(exclude)` 每次长按触发时随机选形并避开上一次；拖动全程不 morph。迷你播放器与播放页 `SeekCapsule` 共用该气泡。
- 悬浮底栏联动修复：`SnackbarHost` 底距按实际底部占用动态计算（前台页 `92dp` + 迷你栏 `72dp` + `12dp`），避免消息盖住迷你播放器控件；切换 Tab 或 push/pop 路由时主动 `dismiss` 当前 snackbar，防止上一页的瞬态消息覆盖新页面底部内容。
- 自动化：`ExpressiveAppRobolectricTest` 新增 `miniPlayerLongPressHidesLayerThreeAndShowsScrubBubble`（长按 700ms 出现“总长 3:34”且标题语义清除，拖到 75% 松手 seek 落在 45–65s）与 `playerCapsuleLongPressShowsScrubBubbleAndSeeks`（播放页胶囊长按出气泡、拖到 80% 松手 seek >150s）；`MusicPulseAndSheetTest` 新增 `randomBubbleShapeStaysInPoolAndAvoidsRepeatingPrevious`。`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（57 项，0 失败）、`:androidApp:assembleExpressiveDebug` 全部通过。
- 真机走查（`e91fb0f`，1440×3200 @560dpi）：首页底栏悬浮显示上 12dp 小圆角、下 28dp 大圆角，迷你播放器左右下角均为小圆角；发现页分类为可横向滚动的音乐库同款 pill 按钮组；迷你栏静止长按 1.4s 与长按带轻微抖动后拖动均稳定隐藏第三层、露出第二层进度条与播放器外气泡，多次长按气泡形状随机变化（Cookie / PuffyDiamond / Slanted）且拖动过程无形变，文字清晰未被异形裁切；播放页播放胶囊长按气泡正常（`1:46 / 总长 2:30`）并随拖动更新。截图：`r9new-home.png`、`r9new-discover.png`、`r9new-longpress.png`、`r9new-scrub.png`、`r9new-player.png`、`r9new-cap.png`、`r9new-capdrag.png`。

### 9.13 第九轮补充：气泡等比 MaterialShape 与主题色、迷你栏对齐悬浮底栏

回退点：仍为第九轮基线 `c3e8b39`（`backup/expressive-pre-round9-20261224`）；上一提交 `3798f03` 为补充前现场。

- 气泡等比不形变：`ScrubTimeBubble` 从 `136×84dp` 横向矩形改为 `112×112dp` 正方形画布，并去掉 `width/height` 参数改为单一 `size`。MaterialShapes 的归一化网格为 1:1，方形边界下 `toShape()` 的横纵缩放系数完全相同，因此任何随机形状都只等比缩放、不会被横向拉伸或纵向压扁；文案在正方形内居中排版，`水平内边距 18dp`。`SeekCapsule` 的 reserve 高度与越界偏移、迷你栏的气泡横向定位都改用统一的 `bubbleSize`。
- 气泡跟随主题色：`ScrubTimeBubble` 不再使用 `inverseSurface/inverseOnSurface`，亮色主题采用 `primary/onPrimary`，暗色主题采用 `primaryContainer/onPrimaryContainer`，与无阴影主题色播放器的角色体系一致；文字仍保持 `tnum` 等宽数字与两行层级。
- 迷你栏对齐悬浮底栏：`AppShell` 中迷你播放器外边距由 `horizontal 8dp / vertical 6dp` 改为与导航栏相同的 `start/end=16dp`，`MiniPlayerBar` 的 `ShapedPanel` 与内层内容行固定 `80dp` 高，与悬浮 `NavigationBar` 的 80dp 视觉高度、左右边界完全一致；中间间距 8dp（迷你栏底 4dp + 导航栏顶 4dp）。Snackbar 动态底距中迷你栏占用同步更新为 `88dp`。
- 长按不改变进度条高度：迷你栏第三层仅做透明度隐藏、第二层进度始终 `matchParentSize` 铺满 80dp 正常栏高；长按 scrub 不缩放、不加高。新增单测断言长按前后迷你栏高度一致。
- 自动化：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（57 项，0 失败）、`:androidApp:assembleExpressiveDebug` 通过。
- 真机走查（`e91fb0f`）：UI 层级实测迷你播放器 `[56,2514][1384,2794]`、悬浮导航栏 `[56,2822][1384,3102]`，宽度均 1328px、高度均 280px（80dp），左右边界完全对齐；长按迷你栏第三层隐藏、第二层仍为 80dp 高，气泡为正方形主题色等比 MaterialShape（`1:46 / 总长 2:30`），拖动后位置跟随、形状不形变；播放页播放暂停胶囊长按同样显示主题色等比气泡（`1:01 / 总长 2:30`）。截图：`r10-home.png`、`r10-longpress.png`、`r10-longpress-drag.png`、`r10-player.png`、`r10-cap.png`、`r10-capdrag.png`。

### 9.14 第九轮补充二：真浮动底栏、播放页气泡不占布局与 1:1 描边气泡

回退点：上一提交 `92b8dda`；第九轮基线备份 `backup/expressive-pre-round9-20261224`（`c3e8b39`）保持不动。

- 去掉底部大底：手机布局由 `Column { AppContent(weight); Mini; Nav }` 改为 `Box { AppContent(fillMaxSize); Column(Alignment.BottomCenter) { Mini; Nav } }`，页面内容真正铺满并滚动到悬浮播放器/底栏下方，圆角外侧、两栏之间与列表底部均可透出内容；宽屏仍保留原侧栏/底栏分离布局。新增 `design/ExpressiveLayout.kt` 的 `LocalBottomOverlayInset`，手机布局按实际悬浮占用（迷你栏 `88dp`、导航栏 `92dp`）注入，首页/发现/音乐库/我的/搜索/详情/设置/账号/统计/自检的列表 `contentPadding.bottom` 叠加该值，保证最后一条内容可完整滚出悬浮栏上方。
- 播放页气泡不再挤压布局：`PlaybackCapsule` 的 `SeekCapsule` 改为 `reserveBubbleSpace = false`，根高度从 `112+10+72=194dp` 恢复为胶囊自身 `72dp`；气泡从胶囊上方向外绘制并允许盖住歌手/专辑控件与文字，长按前后封面、翻页控件与底栏位置不变。
- 两侧气泡统一 1:1 与主题色描边：`ScrubTimeBubble` 增加 `wrapContentHeight(unbounded = true, align = Alignment.Top)`，避免父级固定高度（迷你栏 80dp、播放页胶囊 72dp）把 112dp 方形画布纵向压扁——此前迷你栏气泡因此实际渲染为 112×80dp 的拉伸形状；现在迷你栏与播放页气泡均以完整 112×112dp 正方形测量。两个气泡共享 2dp 描边：亮色主题为 `lerp(primary, onPrimary, 0.36)` 的亮主题色，暗色主题为 `primary`。
- 自动化：更新测试滚动点击辅助方法在 `performScrollTo` 后走语义点击，避免列表最后一行在视口底部被悬浮栏挡住时测试误触；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（57 项，0 失败）、`:androidApp:assembleExpressiveDebug` 通过。
- 真机走查（`e91fb0f`）：首页卡片与热门封面真实滚动/显示在悬浮迷你栏与导航栏下方，圆角外及两栏间可见内容；迷你栏静止长按后第二层仍为 80dp 高，气泡洪泛填充测得 `372×372px`（含 2dp 描边后 `386×386px`，比例 1.0）并带亮主题色描边；播放页长按前后布局位置一致，气泡正方形带描边浮在胶囊上方并盖住歌手/专辑控件。截图：`r11-home.png`、`r11-longpress2.png`、`r11-player.png`、`r11-cap.png`。

### 9.15 第九轮补充三：播放页翻页控件与歌曲信息整组自动居中

- 问题：`PlaybackCapsule` 取消气泡预留高度后，手机端播放页 `weight(1f)` 封面区吸收全部剩余高度，`PlayerStage`（上一首/下一首 + 歌名/歌手/专辑整组）紧贴播放暂停胶囊上方。
- 修复：手机端播放页将封面与 `PlayerStage` 放入胶囊上方的同一个自适应区域。按可用高度与宽度计算封面尺寸（宽/高不够时自动缩小，最高 `340dp`），跳过控件与歌曲信息作为一个整体始终位于封面底部与播放暂停胶囊顶部之间的垂直中点：上下间距 `stageGap = (availableHeight - topGap - artSize - stageHeight) / 2`，`PlayerStage` 顶部偏移为 `topGap + artSize + stageGap`；封面距顶栏保留 `12dp`，胶囊与底栏布局保持不变。
- 验证：新增 Robolectric 用例 `playerStageIsCenteredBetweenCoverAndPlaybackCapsule` 断言该组到封面底部与胶囊顶部的上下间距一致且大于 `24px`。`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（58 项，0 失败）、`:androidApp:assembleExpressiveDebug` 通过。
- 真机走查（`e91fb0f`）：无障碍节点实测封面底部 `y=1538`、胶囊顶部 `y=2612`、上一首/下一首图标中心 `y=2075`（恰为中点 `2075`）；长按胶囊气泡浮出时布局位置不变。截图：`r12-home.png`、`r12-player.png`、`r12-cap.png`。

### 9.16 转正合入 `expressive` 正式分支

- 合入前在 `expressive` 当前提交 `8afc819` 建立备份分支 `backup/expressive-pre-promote-20261224` 与标签 `backup-expressive-pre-promote-20261224`，随时可整分支回退；`experiment/material-shapes` 保留在 `1f2cf2e` 作为过程现场。
- 在 `expressive` 上以 `--no-ff` 合入 `experiment/material-shapes`，生成合并提交 `0e213cf`（`merge: 将 MaterialShapes 实验 UI 转正为 expressive 正式界面`）；`main` 保持不动，仍作为 classic 归档。
- 转正后在同一代码上复验：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（58 项，0 失败）、`:expressive-ui:compileDebugAndroidTestKotlin`、`:androidApp:testExpressiveDebugUnitTest`（195 项，0 失败）、`:androidApp:assembleExpressiveDebug` 与 `:androidApp:assembleExpressiveRelease` 全部通过，确认实验 UI 已是官方 `expressive` 分发代码的一部分。

## 10. 下载体验补齐：音质选择弹窗、已下载删除与在线封面/歌词适配（2026-12-24）

按 8.6 的三项待办逐项落地，只补齐 Expressive 前端与适配层能力，不改变既有播放与下载主流程。

### 10.1 下载音质选择弹窗
- 端口：`LibraryPort.downloadQualities(tracks)` 返回 `DownloadQualityUi` 列表，`download(tracks, qualityLevel)` 接收用户所选音质；`FakeMusicPorts` 同步支持并记录请求，便于单测断言。
- 适配层：单曲（网易云）调用 `bridge.songQualities` 展示真实可用音质、码率/大小与会员锁定状态（锁定项置灰不可选；过滤无对应音质阶梯的 192K“较高”档，避免选了却静默降到 128K）；批量或其他平台回退到 `Hi-Res / 无损 / 极高 / 标准` 四档并按时长估算大小。选中档位经 `MusicBridge.downloadSongs(songs, qualityLevel)` → `SongDownloader` → `resolveUrl(..., qualityLevel)` 透传；旧系统存储权限授权后重试仍保留已选音质。
- UI：新增 `DownloadQualitySheet`（M3 Expressive 底部弹窗），由 `AppController.requestDownload` 统一拉起，详情页“下载”与播放页下载按钮共用；已在本机/已下载歌曲不弹空弹窗而给出提示；默认选中设置里的默认音质，加载中显示波浪进度指示器。

### 10.2 已下载歌曲删除
- `SharedMusic.deleteDownload`：按平台 key（或本地 URI 反查）定位索引，删除 MediaStore/文件音频、索引与在线元数据；删除失败时保留索引并返回失败。
- `MusicBridge.deleteDownloadedSong` → `LocalLibraryRepository.deleteDownload`：成功后同步移除 `state.downloadedSongKeys`；接入 `LibraryPort.deleteDownload`。
- UI：音乐库“下载”页每行增加删除按钮，二次确认弹窗后执行删除并刷新列表、Snackbar 提示结果。

### 10.3 下载与本地歌曲的在线封面/歌词适配
- 下载元数据：下载完成（含已存在跳过）时把原平台、`sourceId`、歌名、歌手、专辑、时长、在线封面等写入 `shared_music_downloads_meta_v1`；扫描下载时恢复为原平台歌曲（而非 `Local`），因此封面直接加载在线地址、歌词/评论按原平台与真实 id 获取，而播放仍通过下载索引读取本地文件；旧版仅存 key→URI 的下载仍可从 key 解析平台与 `sourceId`，无封面时走在线匹配。真机实测发现旧下载仅靠文件名匹配会因“歌名 - 歌手”文件名格式失败，因此下载列表会对缺封面/未知歌手的旧下载调用 `songDetail(id)` 补全在线信息，并通过 `MusicBridge.rememberDownloadedMeta` 回写元数据持久化，后续扫描直接命中。
- 本地歌曲匹配：新增 `LocalTrackMatcher`，按歌名 + 歌手 + 时长在网易云搜索结果中打分（Dice 字符相似度、歌手匹配、时长容差；相差超过 20 秒视为不同版本）选出最可信匹配；结果内存 + `SharedPreferences` 持久化缓存、同曲并发去重、失败做 10 分钟负缓存、并发搜索上限 2。
- 在线封面：本地歌曲与缺少封面元数据的旧下载通过 `LocalOnlineCover` 伪 URL 交给 `ArtworkPort`，匹配成功后懒加载真实封面并派生色板；本地歌单封面使用首曲封面提示；歌词分享海报对本地歌曲先匹配封面再出图。
- 在线歌词：`LyricsPort.lyrics` 对 `Local` 歌曲先匹配在线曲目，再沿用原歌词链路；匹配不到时提示“未匹配到在线歌词”。
- 下载目录扫描不再把已下载歌曲写入本地 id 索引（`songsById` 仅收录真正的 `Local` 曲目），避免远程歌曲真实 id 被误判为本地歌曲而拦截在线歌词。

### 10.4 本轮验证
- 自动化：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:expressive-ui:testDebugUnitTest`（65 项，0 失败；含新增下载弹窗/删除/本地与已下载提示等 5 项单测与 2 项 Robolectric UI 测试）、`:androidApp:testExpressiveDebugUnitTest`（203 项，0 失败；含新增 `OnlineAdaptationTest` 8 项）、`:androidApp:compileExpressiveDebugAndroidTestKotlin`、`:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease` 全部通过。说明：`androidApp` 主源集与 androidTest 源集在未改动文件/既有段落（`MusicPlayer.kt`、`LegacyAudioAnalyzer.kt`、`SongDownloaderTest.kt` 存量代码）仍有原仓库的 ktlint 告警，本轮改动与新增文件未新增告警。
- 未覆盖：真机/模拟器上的实际下载、删除与本地歌曲匹配交互未在本地运行（仅通过 JVM/Robolectric 单测与编译构建验证；真机实测结果见 10.5）。

### 10.5 真机实测（2026-12-24，Redmi 23013RK75C / Android 17 / 1440×3200）
- 安装：`:androidApp:assembleExpressiveDebug` 安装覆盖到真机（保留原数据），启动与播放正常，全程无崩溃。
- 音质弹窗与下载：播放页点下载弹出“选择下载音质”，网易云单曲展示真实 7 档：超清母带(JM)/沉浸环绕声(Sky) 置灰“需要会员”，高清环绕声(JE) 高解析音源，Hi-Res 1578 kbps · 约 36.1 MB，无损 808 kbps · 约 18.5 MB，极高 320 kbps · 约 7.3 MB，标准 128 kbps · 约 2.9 MB（无 192K 档）。改选“极高 320K”后开始下载，MediaStore 落盘文件约 7.3 MB（与估算吻合），`shared_music_downloads_v1` 新增记录、`shared_music_downloads_meta_v1` 写入 `bitrateKbps=320` 及完整元数据；播放页下载按钮变为已下载图标，再次点击只弹“已下载，可在音乐库的下载页管理”提示，不弹空弹窗。
- 已下载歌曲播放与在线适配：下载页显示新下载歌曲的在线封面与“Fozik佛子克 · 你的不经意”；点击后正常播放，播放页使用封面主色，歌词页加载中文同步歌词。
- 已下载删除：点击下载页行尾删除按钮弹出二次确认；确认后列表移除该歌曲并提示“已删除《你的不经意》的下载”，同时核对 MediaStore 行已消失、`shared_music_downloads_v1` 索引与元数据均移除。
- 本地歌曲在线适配：本地页 6 首带标签歌曲（Amore / Anytime Anywhere / Be The Hero / Cagayake!GIRLS / Hello / LUCKY）自动匹配并加载在线封面与色板，匹配缓存写入 `expressive_local_matches_v1`；播放本地 `Amore` 时封面、主题色与完整双语同步歌词正常加载。
- 旧下载回填：设备原有 2 首仅存 key→URI 的旧下载在修复前显示“未知艺人”与占位图标；补上 `songDetail(id)` 回填并持久化后，重新进入下载页显示正确歌名/歌手/专辑与在线封面（悬溺 · 葛东琪 · 第二街区；昔涟 · 张韶涵 / HOYO-MiX），播放页封面、色板与歌词均正常。
- 收尾：测试下载的《你的不经意》已通过删除功能清理；设备原有 2 首旧下载保留。补丁后重新执行 `:expressive-ui:testDebugUnitTest`（65 项）、`:androidApp:testExpressiveDebugUnitTest`（203 项）、`:androidApp:assembleExpressiveRelease` 与 Expressive 源集 ktlint 均通过。

## 11. 切歌随机形状与长按时间气泡修复（2026-12-24）

### 11.1 上一首/下一首切歌随机 MaterialShapes 形变
- 复用与抽离：新增 `rememberMorphingSkipPair(trackKey, reduceMotion)`，首次从 `ExpressiveShapes.skipPair()` 随机取一对，切歌（`trackKey` 变化）时用 `skipPair(exclude = 当前对)` 重新抽取并避开上一对，再交给 `rememberMorphingShape` 驱动形变；减少动态模式直接切换而不播形变。
- 官方动效：`rememberMorphingShape` 移除原先硬编码的 `spring(0.64f, 240f)`，改用主题提供的 `MaterialTheme.motionScheme.defaultSpatialSpec<Float>()` 官方空间弹簧（主题已按减少动态在 `MotionScheme.expressive()` / `standard()` 间切换）；形变继续走 AndroidX 官方 `Morph`，与知识库所述“MaterialShapes 任意两两可 morph、默认使用 expressive motion scheme、自定义动画使用 `spring(dampingRatio, stiffness)`”一致。
- 接入范围：底部迷你播放器 `MiniPlayerBar`、歌词页共用组件 `LyricsTransportControls`（普通歌词页与沉浸式 AMLL 歌词页共用，改一处即同步生效）、播放页巨大 `PlayerStage` 均统一走该 helper。
- 歌词页切歌保持：`lyricsOpen` 不再以 `track.key` 作为 `remember` key；切歌时歌词页保持打开并原地刷新曲目、歌词与播放状态，上一首/下一首可直接连续使用并观察形状形变；歌词加载仍按新曲目 `key` 重载。

### 11.2 长按时间气泡分段渲染修复
- 根因：`ScrubTimeBubble` 在 80dp 迷你栏 / 72dp 播放页胶囊内用 `wrapContentHeight(unbounded = true)` 溢出绘制，但自身布局高度和 `AnimatedVisibility` 动画层仍被父约束压成 80dp/72dp；进入动画的缩放/淡入图层按该边界裁剪，导致气泡先只显示一部分，动画结束图层移除后底部才补齐。
- 修复：`ScrubTimeBubble` 改用 `requiredSize(size)` 锁定 112dp 正方形；迷你播放器与播放页 `SeekCapsule` 的 `AnimatedVisibility` 增加 `wrapContentHeight(unbounded = true, align = Alignment.Top)`，让动画图层本身也按完整 112dp 测量并顶部对齐，外层容器仍保持原 80dp/72dp 高度、气泡继续向上浮出。
- 回归测试：`ScrubTimeBubble` 增加 `testTag("scrub-time-bubble")`；`ExpressiveAppRobolectricTest` 在迷你播放器与播放页胶囊长按分支断言气泡语义节点宽高均为 112dp，并补充普通/沉浸式歌词页上一首、下一首点击切歌测试。

### 11.3 本轮验证
- 自动化：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（65 项，0 失败）、`:androidApp:testExpressiveDebugUnitTest`（203 项，0 失败）、`:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease` 全部通过。
- 真机实测（Redmi 23013RK75C / Android 17 / 1440×3200）：覆盖安装 `:androidApp:assembleExpressiveDebug` 后，迷你播放器连续切歌时上一首/下一首形状逐首随机变化且避开上一对（`animator_duration_scale=10` 慢放可见中间形变帧，随后已恢复 `null`）；普通歌词页与沉浸式歌词页分别连续点下一首、上一首，歌词页保持打开并刷新新曲歌词，两个按钮同步随机 Morph；播放页胶囊长按与迷你播放器长按气泡（慢放抓帧）从进入动画开始即完整显示整朵 MaterialShape，无底部缺失或二次补齐，松手后气泡正常收起。

## 12. 脚本导入/自检收口与 Expressive 性能场景采集（2026-12-24）

### 12.1 Expressive 音源脚本导入与管理
- 新增 `ScriptsPort`（并入 `MusicPorts`）由 `LegacyMusicAdapter` 适配：脚本列表通过 `snapshotFlow { state.scripts }` 实时同步；内置目录取固定提交 `PdoneCatalogCommit` 前 7 位；链接导入复用桥接层 `importScriptFromUrl`（仅 HTTPS、校验钉死 SHA-256，raw GitHub 失败时走 gh-proxy.org）。
- 新增 `ScriptsScreen`（路由 `AppRoute.Scripts`）：已导入脚本支持启用/停用与删除确认；本地 `.js` 文件通过宿主 `openScriptPicker()` 选择，`ExpressiveActivity` 读取内容后用系统 `Toast` 反馈结果；支持 HTTPS 链接导入；内置音源逐项导入/更新/卸载。
- 入口：`设置 → 脚本与诊断 → 音源脚本 / 自检与修复`，以及 `我的 → 音源脚本 / 诊断与修复`；自检页继续覆盖运行环境、网络、播放内核、Node 运行时、音源脚本、缓存存储与权限。
- 自检联动修复：此前启用脚本后只清解析缓存，未把启用脚本写入 `node_sources`，自检会报“1 个脚本文件缺失，可在「自检与修复」里修复”。现 `MusicBridgeImpl` 在脚本变化回调与启动 IO 阶段调用 `SourceScriptWriter.rewrite(config.scripts)` 轻量同步启用脚本；真机导入内置 HelloWorld 并启用后自检由 `20 项正常 · 2 项提醒 · 1 项异常` 变为 `21 项正常 · 2 项提醒 · 0 项异常`。
- 真机实测（Redmi 23013RK75C / Android 17）：文件选择器可拉起；内置 HelloWorld 通过钉死提交链接导入成功（v260925，默认停用）；启用/停用、删除确认、Toast 与列表实时刷新均正常；测试后已删除测试脚本与设备上的临时示例文件。

### 12.2 性能场景脚本化采集
- 新增 `scripts/measure-expressive-scenarios.sh`：`bash scripts/measure-expressive-scenarios.sh SERIAL OUTDIR [ROUNDS] [SCENARIO]`，`SCENARIO=playlist|player|all`，默认 3 轮。每轮 `force-stop` 冷启动 `com.asmusic.app.expressive`，用 `uiautomator` 语义节点定位入口与按钮，不依赖固定分辨率；Git Bash 下自动关闭 MSYS 路径转换。
  - `playlist`：`今天 → 每日精选 → 查看歌单`，分别采集详情打开 `playlist-open` 与 6 次上下滑动长列表 `playlist-scroll`。
  - `player`：迷你播放条上滑展开 `player-expand`、播放页顶栏下滑收起 `player-collapse`。
  - 每场景每轮重置并采集 `dumpsys gfxinfo`（frames / Janky / P50 / P90 / P95 / P99）与 `dumpsys meminfo`（TOTAL PSS），输出 `summary.tsv`、`meta.txt`、原始文本与截图。
- 真机数据（Redmi 23013RK75C，Android 17 / API 37，1440×3200，`animator_duration_scale=null`，3 轮；产物 `artifacts/expressive-perf-20261224/`）：

| 场景 | frames（3 轮） | Janky frames（3 轮） | P50 / P90 / P95 / P99（ms） | 结束 TOTAL PSS（KB） |
|---|---|---|---|---|
| 歌单打开 `playlist-open` | 86 / 96 / 92 | 1 / 1 / 1（约 1.1%） | 8 / 46 / 150 / 250（中位） | 215,044（190,055–226,784） |
| 歌单长列表滚动 `playlist-scroll` | 474 / 554 / 550 | 25 / 15 / 23（2.7%–5.3%） | P50 11–17；P90 53–57；P95 61–69；P99 85–109 | 211,331–231,590 |
| 播放器展开 `player-expand` | 14 / 12 / 12 | 5 / 5 / 5（35.7%–41.7%） | P50 48–89；P90/P95/P99 均为 200 | 196,232–233,513 |
| 播放器收起 `player-collapse` | 108 / 102 / 108 | 1 / 4 / 1（0.9%–3.9%） | P50 16–18；P90 46–48；P95 48–53；P99 57–81 | 280,778–289,163 |

- 结论：播放器收起已较平滑；歌单长列表滚动有 2.7%–5.3% Janky、P90 53–57ms，播放器首次展开只有 12–14 帧且含 5 帧 200ms（首次组合成/绘制重帧），作为后续专项优化的优先输入；本轮仅完成采集与留档，未顺带改渲染逻辑。

### 12.3 本轮验证
- 自动化：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（68 项，0 失败）、`:androidApp:testExpressiveDebugUnitTest`（203 项，0 失败）、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:androidApp:compileExpressiveDebugAndroidTestKotlin`、`:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease` 全部通过。
- 工作区保护：`MusicBridgeImpl.kt` 维持既有混合换行，`git diff --numstat` 为 `33 / 7`；`artifacts/` 按仓库 `.gitignore` 不入库，本轮性能采集原始产物保留在 `artifacts/expressive-perf-20261224/`（`summary.tsv`、`meta.txt`、三轮 gfx/mem 原文、场景截图与启动日志）。

## 13. 播放页首次展开重帧定位与静态形状缓存（2026-12-24）

### 13.1 根因定位
- 复核确认不是采集方式导致：去掉 `uiautomator` 轮询、以及关闭动画后，Debug 包仍稳定复现首帧 `draw` 约 180ms 与 3–5 帧 200ms。
- `simpleperf` DWARF 采样显示 Debug 主线程热点为 Compose 首帧重组/绘制解释执行，以及设备已启用的 SCENE 无障碍服务触发的 `AndroidComposeViewAccessibilityDelegateCompat.semanticsChangeChecker` 语义树遍历；临时停用该无障碍服务后 Debug 仍余 3 帧 200ms，说明 Debug 解释器是主因。
- 改用 R8 优化后的 Release 包（`:androidApp:assembleExpressiveRelease` 产物用调试证书临时签名，不改仓库签名配置）同场景实测：展开 56–60 帧、仅 1 帧 Janky（约 1.7%）、P50 16ms、P90 26ms、P95 31–32ms、P99 36ms。结论：原 12.2 中 200ms/12–14 帧的展开数据是 Debug 包失真，Release 用户路径的首次展开已基本流畅；优化目标改为消除静态 Shape 每帧重建路径的确定性开销，而不是针对 Debug 解释器做布局重排。

### 13.2 改动
- `MorphShape.createOutline` 增加按尺寸缓存的 outline：同一尺寸下复用已变换的 `Path`，避免每帧重新 `Morph.toPath` 并分配 `Path`/`Matrix`。
- `rememberMorphingShape` 在 `to.value == target && progress >= 1f` 的静止态直接返回 `MaterialShapes.toShape` 缓存的静态 `Shape`，不再构造空闲的 `Morph`；切歌时仍由 `Morph` + 弹性动画完成过渡，小播放条、普通/沉浸歌词页与播放页的随机跳过按钮行为不变。

### 13.3 真机复测与验证
- Release 对比（Redmi 23013RK75C，Android 17，`scripts/measure-expressive-scenarios.sh ... 3 player`，原始汇总在 `artifacts/expressive-perf-20261224-release/`）：

| 场景 | 指标 | 改动前（3 轮） | 改动后（3 轮） |
|---|---|---|---|
| 播放器展开 `player-expand` | frames | 56 / 58 / 60 | 60 / 62 / 60 |
|  | Janky frames | 1 / 1 / 1（约 1.7%） | 1 / 1 / 1（约 1.6–1.7%） |
|  | P50 / P90 / P95 / P99（ms） | 16 / 26 / 31–32 / 36 | 17 / 22–31（中位 24）/ 29–32 / 34–38 |
| 播放器收起 `player-collapse` | frames / Janky | 150 / 152 / 150；1 / 1 / 1 | 150 / 152 / 148；1 / 1 / 1 |
|  | P50 / P90 / P95 / P99（ms） | 13–16 / 18–19 / 20–21 / 28–31 | 13–16 / 17–20 / 18–21 / 30–31 |

- 结论：静态形状路径复用后展开 P90 中位数由 26ms 降至 24ms（单轮仍有 31ms 波动），Janky 均维持 1 帧，收起基本持平；改进幅度有限，符合单批次小优化预期。Debug 包改动后复测仍为 12 帧、5–6 帧 Janky，仅用于确认功能无回归，不作为性能指标。
- 自动化：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`、`:androidApp:testExpressiveDebugUnitTest`、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease` 通过。
- 真机冒烟：主页迷你播放器、播放页展开、连续两次「下一首」均正常，截图中封面与左右跳过按钮形状逐首变化、无透明或错位；测试后已将设备恢复为 Debug 包并清理临时采样文件。

## 14. Release 歌单场景复测与主线程 I/O 收敛（2026-12-24）

### 14.1 Release 歌单打开与长列表滚动复测
- 用第 13 节同款临时签名 Release 包执行 `bash scripts/measure-expressive-scenarios.sh e91fb0f OUT 3 playlist`，与 12.2 的 Debug 三轮数据对照（原始汇总在 `artifacts/expressive-perf-20261224-release/release-playlist-summary.tsv`）：

| 场景 | 指标 | Debug（12.2，3 轮） | Release（3 轮） |
|---|---|---|---|
| 歌单打开 `playlist-open` | frames | 86 / 96 / 92 | 54 / 54 / 54 |
|  | Janky frames | 1 / 1 / 1 | 2 / 1 / 2（1.85%–3.70%） |
|  | P50 / P90 / P95 / P99（ms） | 8 / 46 / 150 / 250（中位） | 9 / 24–34 / 36–38 / 40–46 |
| 歌单长列表滚动 `playlist-scroll` | frames | 474 / 554 / 550 | 1030 / 1124 / 1022 |
|  | Janky frames | 15–25（2.7%–5.3%） | 1 / 1 / 1（0.09%–0.10%） |
|  | P50 / P90 / P95 / P99（ms） | P50 11–17；P90 53–57；P95 61–69；P99 85–109 | P50 9–10；P90 11–18；P95 11–18；P99 13–18 |
|  | 结束 TOTAL PSS（KB） | 211,331–231,590 | 154,633–165,120 |

- 结论：歌单长列表滚动在 Release 下三轮均仅 1 帧 Janky、P90 11–18ms，确认 12.2 的 P90 53–57ms/2.7%–5.3% 同样是 Debug 失真，不需要按 Debug 数据做列表专项优化；歌单打开仍有 1–2 帧 Janky（约 2%–4%，P90 24–34ms），属于可继续观察的轻微首开开销。

### 14.2 封面解码与歌词解析移出主线程
- `ImageRepository.loadImage` 整体切到 `withContext(Dispatchers.IO)`：缓存读取、远程拉取后的图片解码（`RemoteImageDecoder.decode`）与回写缓存都不再占用主线程。
- `LegacyMusicAdapter` 的 `artworkPort.image/palette` 与 `lyricsPort.lyrics` 切到 `withContext(Dispatchers.IO)`：本地歌曲在线匹配、歌词请求与 `LyricRepository` 的 JSON 解析、行映射均在 IO 线程完成，协程取消仍按原样向上抛出。
- Release 播放页复测（3 轮 `player`，`artifacts/expressive-perf-20261224-release/after-io-player-summary.tsv`）：展开 60 / 58 / 56 帧、Janky 1 / 1 / 1、P50 16–17ms、P90 25–30ms、P95 28–30ms、P99 38ms；收起 148–150 帧、1 帧 Janky、P90 18–19ms。与 13.3 相比剩余单帧 Janky 未消失，说明它不是封面解码或歌词解析阻塞主线程造成的。
- 当前 Release 包追加一轮 `playlist` 回归（`after-io-playlist-summary.tsv`）：歌单打开 52 帧、2 帧 Janky、P90 21ms；长列表滚动 1046 帧、1 帧 Janky、P90 11ms，列表封面加载无回归。
- 后续若继续压低展开剩余 1 帧，可优先验证：`PlayerScreen` 的 `rememberLoad("player-lyrics", track.key)` 在展开动画开始时即启动并可能在动画期间回写状态触发重组；可改为展开完成后或打开歌词页时再加载，再以 Release 实测对比。

### 14.3 本轮验证
- 自动化：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`、`:androidApp:testExpressiveDebugUnitTest`、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:androidApp:compileExpressiveDebugAndroidTestKotlin`、`:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease` 全部通过。
- 真机冒烟：Release 包下播放页展开封面正常、歌单页封面与滚动正常，logcat 无崩溃；测试完成后已恢复安装 Debug 包并保留应用数据，无障碍服务与 `animator_duration_scale=null` 状态未改变。
- 注：`ktlintMainSourceSetCheck` 仍会报告主源码集中既有的 `MusicPlayer.kt` / `LegacyAudioAnalyzer.kt` 样式问题，与本轮改动文件无关，本轮未一并修改。

## 15. P0-1 用户音源脚本终极隔离：QuickJS 沙箱替代 Node `vm`（2026-12-24）

### 15.1 方案与边界
- 只落地 P0-1 一项：用户导入的 LX 音源脚本从 Node `vm` / `worker_threads` 迁移到应用内 QuickJS 独立运行时；不引入 `isolatedProcess`。原因：Node 还承载内置可信的 QQ / 酷狗上游（需要网络、私有文件与本地代理），而 `isolatedProcess` 无权限读取应用私有文件，无法继续承载这些上游。
- 依赖：`io.github.dokar3:quickjs-kt-android:1.1.4`；JVM 单测通过 `UnitTestRuntimeClasspath` 替换为 `quickjs-kt-jvm:1.1.4`，使沙箱用例可在本地 JVM 运行。
- 保留既有 LX 协议、simple `sourceInfo()/resolve()` 协议、`StreamResolver` 的 `/resolve`→探测→官方回退链路、以及“仅 HTTPS / 阻断内网 / 响应限长”的取流策略；未放宽全局明文 HTTP 策略。

### 15.2 QuickJS 沙箱实现
- 新增 `QuickJsSourceResolver`：每次源解析创建独立 `QuickJs` 实例，内存上限 64MB、最大栈 1MB、单次总预算 4.2s、JS 求值超时 4s、宿主 fetch 超时 4s（均支持测试注入 `QuickJsSandboxConfig`）；`evaluate()` 采用顶层 `await __asmusicRunSource(...)` 等待异步结果，超时/内存炸弹/语法错误均归一化为单个脚本的失败结果而非崩溃。
- 隔离面：不注入 `process` / `fs` / `child_process` / 环境变量；`require` 仅放行 `crypto` / `buffer` / `url`（含 `node:` 前缀），其余模块直接报错；动态 `import` 无 ModuleLoader。宿主仅绑定 `__asmusicLog`（限流 + `SecretRedactor` 脱敏）、`__asmusicCrypto`（digest/hmac/random/uuid）、`__asmusicResolveUrl`、`__asmusicDelay/CancelDelay`、`__asmusicFetch/AbortFetch`。
- 兼容层（`quickjs_source_bootstrap.js`）：提供 `lx.EVENT_NAMES/on/send/request/utils/env/version/currentScriptInfo/handler`、`fetch`/`Request`/`Response`/`Headers`、`AbortController`、`URL`/`URLSearchParams`、`TextEncoder`/`TextDecoder`、`Buffer`、`btoa`/`atob`/`unescape`、定时器、`crypto` webcrypto 子集、安全 `require` 与有界 `console`（20 行/秒、200 行、64KB、512 字符/行）；`global`/`self` 指向 `globalThis`。runner 复刻原 Node 的 simple resolve 与 LX `musicUrl` 流程，`finally` 清理残留定时器与未完成 fetch，避免脚本残留异步任务阻塞结果。
- 宿主网络出口 `SecureSourceFetch` + `SourceFetchPolicy`：仅 HTTPS；逐跳重定向最多 5 次，跨源剥离 `authorization`/`cookie`，301/302 POST 与 303 转 GET；响应超过 4MB 拒绝；总超时；`SafeDns` 校验 DNS 全部解析结果为公网地址以防 DNS rebinding；IPv4 私网/保留/组播与 IPv6（回环、ULA、链路本地、组播、IPv4 映射/兼容、NAT64、文档地址）做字节级拦截；请求体上限 2MB、头数量上限 64、URL 上限 8192。
- 接入：`NodeSourceResolver.resolve` 改为直接委托 `QuickJsSourceResolver.resolve`，保留 `NodeScriptResult` 与 `MusicBridgeImpl` 调用签名（未触碰 `MusicBridgeImpl.kt` 既有混合换行）；自检页“音源脚本”项追加最近一次 QuickJS 解析摘要（不含 URL / 脚本内容），`ScriptsScreen` 说明文案同步改为 QuickJS 隔离沙箱。

### 15.3 Node 侧下线用户脚本执行
- `androidApp/src/main/assets/node_source_server.js` 重写为仅内置上游宿主：只保留鉴权、`GET /health`、QQ（32124）与酷狗（32125→126 内部代理）上游启动，移除 `vm`、`worker_threads`、`sourceFetch`、`loadSource`、`resolveSourceLocal`、`resolveInWorker` 与 `POST /resolve`；`/resolve` 现返回 404。
- `NodeProcess` 继续保留 `node_sources` 同步与自检文件存在性检查（兼容既有 `SourceScriptWriter` / 自检标签），但 Node 进程不再读取该目录；`ScriptEngine`、`StreamResolver`、`OfficialStreamPolicy` 中过时的 Node 解析注释同步更新。

### 15.4 自动化验证
- 新增 `QuickJsSourceSandboxTest`（7 项：bare simple resolve、LX `request/send` + web/crypto API、清理残留定时器、内存炸弹恢复、脚本语法错误、无限循环超时中断、禁访问 `process`/文件/受限 `file:`/`http:` fetch）与 `SourceFetchPolicyTest`（4 项：地址策略、URL/方法/头校验、IPv6 映射写法、DNS/重定向边界等），`./gradlew.bat :androidApp:testExpressiveDebugUnitTest --tests "com.kyant.backdrop.catalog.SourceFetchPolicyTest" --tests "com.kyant.backdrop.catalog.QuickJsSourceSandboxTest"` 11 项全通过。
- 另用真机导入过的 LX 音源样本脚本（约 21KB）在 JVM QuickJS + 假 fetcher 下验证：成功解析并返回 `https://cdn.example.com/sample.mp3`（16ms，无异常）。
- `:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease` 与 `:androidApp:testExpressiveDebugUnitTest`（214 项，0 失败）全量通过，Debug/Release APK 均包含 `lib/arm64-v8a/libquickjs.so`；`:androidApp:compileExpressiveDebugAndroidTestKotlin`、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary` 通过；未运行全局 `ktlintFormat`。

### 15.5 真机实测（Redmi 23013RK75C / Android 17 / API 37 / 1440×3200）
- 安装 `:androidApp:assembleExpressiveDebug`（保留应用数据），冷启动无崩溃；Node 进程更新为新资产（`files/node_source_server.js` 5785B）。
- 用 adb forward + Node 进程 token 验证新服务：`GET /health` 返回 `{"ok":true,"tx":"ready","kg":"ready"}`；`POST /resolve`（带合法 token、传入任意 source）返回 404；确认用户脚本不再进入 Node 执行。
- 自检与真实脚本：在“音源脚本”导入内置 `ChangQing v1.3.0`（长青SVIP音源）并启用，播放每日精选曲目 `PERFECT` 正常出声；重新执行完整自检显示 `21 项正常 · 2 项提醒 · 0 项异常`，其中“音源脚本”项为 `1 个已启用 · 长青SVIP音源 · QuickJS 已返回地址 · 1ms`，证明 QuickJS 在 Android 真机上实际执行脚本并返回播放地址。
- 说明：该机 ROM 的 `logcat` 主缓冲区无应用日志（`logd` main buffer 0 B readable），因此真机验证以自检摘要、MediaSession 播放状态与实际出声/界面结果为准；测试后已通过脚本管理删除测试脚本并清理同步文件，保留设备原有脚本目录与 Debug 包（`animator_duration_scale=null`、无障碍服务未改动）。

## 16. 波纹层级、默认设置与迷你播放器长按兼容性修复（2026-12-24）

### 16.1 播放页封面波纹放到控件层之下
- 问题：`CoverRipple` 的最大扩散半径会超出封面边界，而 portrait 的整块 artwork/stage 容器绘制在 `PlayerTopBar` 之后、wide 的左侧 artwork 容器与右侧控件同层，导致溢出的波纹覆盖右上角控件。
- 改动：`PlayerScreen.kt` 仅调整层叠顺序，不裁剪波纹——portrait 的 artwork `BoxWithConstraints` 与 wide 的左侧 artwork `BoxWithConstraints` 均加 `.zIndex(-1f)`，使封面、波纹与左右大跳过按钮组成的 stage 整体位于顶栏、播放胶囊与底部 dock 等 chrome 之下；`CoverRipple` 自身的绘制逻辑与封面内部前后关系不变。
- 真机验证：PLK110 播放中截图确认波纹在顶栏文字、右上角按钮与跳过控件下方，控件清晰不被压住。

### 16.2 默认设置调整
- 三层默认值同步修改，确保首次安装与读取缺失键时一致：
  - `expressive-ui/.../port/MusicPorts.kt` 的 `UiPreferences`：`dynamicColor=false`、`motionMode=MotionModeUi.Full`、`showMiniLyrics=false`、`wifiQuality="exhigh"`、`audioCacheLimitMb=1024`；`coverColorMode=Off`、`wordByWord=true`、`mobileQuality="exhigh"` 原本已符合。
  - `androidApp/src/expressive/.../LegacyMusicAdapter.kt` 的 `readExpressivePrefs()`：motion 回退 `Full`、dynamic 回退 `false`、mini lyrics 回退 `false`；cover color 仍 `Off`、theme 仍 `System`。
  - `androidApp/src/main/.../AppConfig.kt`：`wifiQuality` 默认 `"exhigh"`、`wordByWord` 默认 `true`、`audioCacheLimitMb` 默认 `1024`（`mobileQuality` 原本 `"exhigh"`）。
- 未提及项均未改动；设备上已有的用户偏好继续保留（实测 PLK110 已存的 `cover_color_mode=Global`、`mobile_quality=lossless` 未被覆盖，仅缺失项落到新默认）。

### 16.3 迷你播放器长按进度条与气泡兼容性修复
- 排查结论：旧逻辑在超时等待阶段，手指水平或向下移动超过 `touchSlop * 2.5`（约 20dp）即 `abandoned=true` 放弃长按，真实手指按住时的轻微滚动或提前横向拖动就会被误判；同时 `pointerInput(sheet, sheetTravelPx, reduceMotion)` 以窗口/布局相关值作 key，尺寸或 inset 波动引起重组时可能重启 `pointerInput` 协程、取消正在进行的按压。
- 改动（`ExpressiveApp.kt` 的 `MiniPlayerBar`）：
  - 改为 `.pointerInput(Unit)`，新增 `latestReduceMotion = rememberUpdatedState(reduceMotion)`，通过 `latestSheet/latestTravel/latestReduceMotion` 读取最新值，不再因外部参数变化重启手势协程。
  - 移除超时等待阶段的横向/向下 abandon，改为记录 `movedBeyondTapSlop`；超时后始终进入 scrub，并以最后位置 `lastX` 作为拖动原点避免跳变；提前释放若已超过 tap slop 则不再误触发“点击打开播放页”。
  - 向上滑打开播放页与 wide 布局原有分支保持不变。

### 16.4 自动化与真机验证
- 测试适配与新增：`miniPlayerShowsLyricsTranslationWithSwitches` 在 `showMiniLyrics` 默认关闭后显式 seed `true`；`playerDownloadOpensQualitySheetAndQueuesPickedQuality` 因默认 Wi‑Fi 音质改为 `exhigh`，选中“无损”后等待一次重组再点击下载；新增 `defaultUiPreferencesMatchReleaseDefaults`、`miniPlayerLongPressToleratesFingerMovementBeforeTimeout`、`miniPlayerLongPressWorksInWideLayout` 3 项回归测试。
- 自动化全通过：`:expressive-ui:testDebugUnitTest`（71 项，0 失败）、`:androidApp:testExpressiveDebugUnitTest`（214 项，0 失败）、`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:androidApp:compileExpressiveDebugAndroidTestKotlin`、`:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease`。
- 真机（PLK110，Android 17 / API 37，1080×2354，物理密度 560 / override 480）：安装 Debug 包覆盖旧 Release 并保留用户数据；`input touchscreen swipe` 静态长按正常显示气泡与进度条；`input motionevent` 模拟 DOWN→100ms 后 MOVE（超过旧 abandon 阈值）→等待超时→继续 MOVE，气泡正常出现且进度由 1:07 调到 1:55，UP 后恢复；临时 `wm density 280` 切换 wide 布局验证长按出气泡，随后已恢复 `480`；全程未清应用数据，Redmi 设备本轮不在线。

## 17. 切歌后迷你播放器长按失效的根因修复（2026-12-24）

### 17.1 根因
- 第 16 节将手势改为 `.pointerInput(Unit)` 后，手势协程在列表生命周期内只启动一次（首次指针事件触发），之后跨曲目复用；而 `scrubbing`、`scrubFraction`、`bubbleShape` 使用 `remember(track.key)` 按曲目重建状态对象。
- 冷启动后首次长按正常（手势协程与当前曲目的状态对象一致）；切歌后 `remember(track.key)` 生成新状态，但常驻的手势协程仍持有旧状态引用，超时后写入的是已被丢弃的旧 `MutableState`，界面仍按新状态 `scrubbing=false` 绘制，因此看不到进度条/气泡，直到强杀重启。上一轮回归测试未在切歌前先长按，指针协程在切歌后才首次启动，恰好绕过了该路径。

### 17.2 修复与回归测试
- `ExpressiveApp.kt` 的 `MiniPlayerBar`：将 `scrubbing` / `scrubFraction` / `bubbleShape` 改为不带 `track.key` 的 `remember`，保证手势协程捕获的状态对象在曲目切换后仍有效；新增 `LaunchedEffect(track.key)` 显式重置 `scrubbing=false`、`scrubFraction=0f` 并重新随机 `bubbleShape`，保留每首歌气泡形状随机变化的效果。
- 回归测试 `miniPlayerLongPressWorksAfterSwitchingTrack`：先长按一次启动手势协程并松手，再点“下一首”切到 `慢速环线`，再次长按断言 `总长 3:58` 气泡出现且尺寸为完整 112dp；已验证该用例在修复前代码上失败（`ComposeTimeoutException`），修复后通过。

### 17.3 验证
- 自动化：`:expressive-ui:testDebugUnitTest`（72 项，0 失败）、`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary` 通过；此前同一份修改已通过 `:androidApp:testExpressiveDebugUnitTest`（214 项）、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:androidApp:compileExpressiveDebugAndroidTestKotlin`、`:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease`。
- 真机（PLK110，Android 17 / API 37，1080×2354）：安装 Debug 覆盖并保留数据；播放后连续两次点“下一首”（`Gun` → `NEON`），每次切歌后长按均正常弹出气泡与进度条，按住拖动至约 47% 后松手，播放进度跳到约 `1:41`（总长 `3:28`），界面恢复第三层且未再复现“必须强杀重启”的问题。

## 18. 1.4.0-pre.4-expressive Release 构建与真机安装（2026-12-24）

- 版本号：`androidApp/build.gradle.kts` 的 `versionCode` 84 → 85，`versionName` `1.4.0-pre.3` → `1.4.0-pre.4`，Expressive 变体最终为 `1.4.0-pre.4-expressive`。
- 构建：`:androidApp:assembleExpressiveRelease` 通过（R8、lintVital 无新增错误/告警）；生成 `androidApp-expressive-release-unsigned.apk` 后用 `zipalign` 对齐并以 Android 调试证书签名（证书 SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa`，与上一版一致），产物为 `dist/ASMusic-1.4.0-pre.4-expressive-arm64.apk`（24,538,655 B，SHA-256 `b770ba047e38da19c2d61d5a4692d714c35d760ab9eb64cc2ecd5b1f7205882d`，仅 arm64-v8a）。
- 真机（PLK110，Android 17 / API 37）：`adb install -r` 覆盖已装 Debug 包且保留用户数据；`dumpsys package` 确认 `versionCode=85`、`versionName=1.4.0-pre.4-expressive`；冷启动后首页、封面配色与当前播放歌曲数据正常，无崩溃日志。
- Release 手势复测：播放后先长按迷你播放器弹出气泡（`1:47 / 总长 3:19`），松手后点“下一首”切歌，再长按并横向拖动，气泡与进度条正常出现（`1:06 / 总长 5:31`），松手后播放进度跳到约 `2:07`，第三层正常恢复；确认修复在 R8 Release 包上生效。

## 19. 设置/音乐库分段按钮居中修复与发现页分类按钮组重做（2026-12-24）

### 19.1 文字偏右根因
- 旧 `ExpressiveSegmentedControl` 基于 `ButtonGroup { toggleableItem(icon = {}, weight = 1f) }`。Material3 1.5.0 中 `icon` 非空（即使传空 lambda `{}`）仍会采用 `ButtonWithIconContentPadding`（start 16dp / end 24dp）并预留 8dp 图标间距，内容区整体右移。
- 360dp 屏上设置页三列胶囊宽约 272px、内容区仅约 128px，而“跟随系统 / 仅播放页 / 完整动效 / 减少动态”四字标签实际墨迹宽约 164px，被压缩到 128px 布局盒后从左偏右的起点向右溢出，实测墨迹中心相对胶囊中心右偏约 +20px；两字标签偏 +2~5px 不等。
- 旧发现页使用 `ExpressiveScrollableSegmentedControl`：横向滚动、`CircleShape`、按内容宽度排布，右侧第 5 个分类被裁切，且与音乐库的 M3 Expressive `ToggleButton` 形变（未选全圆角、按下小圆角、选中中圆角）不一致。

### 19.2 修改
- `expressive-ui/.../components/Components.kt`：`ExpressiveSegmentedControl` 改为等宽 `Row` + 每项 `Modifier.weight(1f)`；新增私有 `SegmentedPill` 直接使用 `ToggleButton`（不传 `shapes`，沿用官方默认形变），选中 `primary/onPrimary`、未选 `surfaceContainerHigh/onSurfaceVariant`、高 40dp、横向内边距改为对称 4dp，长标签 `maxLines = 1`。
- 同一文件新增 `ExpressiveSegmentedGrid(options, selected, onSelect, columns, horizontalPadding = AppSpacing.md, horizontalSpacing = 12.dp, verticalSpacing = 12.dp)`：按列数分行、每行等宽 `weight(1f)`、不足列补空位，复用 `SegmentedPill`；删除旧的 `ExpressiveScrollableSegmentedControl` 及相关导入。
- `expressive-ui/.../screens/DiscoverScreen.kt`：分类区改为 `ExpressiveSegmentedGrid`，列数按 `((maxWidth + 12.dp - AppSpacing.md * 2) / 84.dp).toInt().coerceIn(3, 8)` 自适应（72dp 最小单元 + 12dp 间距）。360dp 屏上 17 个分类排成 4 列 × 5 行（最后一行“粤语”左对齐等宽），不再横向裁切；卡片区自然下移。
- 复用 `ExpressiveSegmentedControl` 的评论区“推荐/最热/最新”与设置页所有分组一并继承修正，无需单独改动。

### 19.3 真机截图与像素核对（PLK110，1080×2354，override density 480 / 360dp）
- 完整截图覆盖：设置页 4 屏（主题模式、封面配色、动态效果、Wi-Fi/移动网络音质、音频缓存上限、歌词字号、每周目标）、音乐库顶部四按钮、发现页 17 分类网格；Debug 覆盖安装（保留数据）下逐组测量，Release 安装后复拍发现页确认渲染一致。
- 设置页：三列胶囊宽 272px，四字标签墨迹宽 164–165px（“跟随系统 / 完整动效 / 减少动态 / 仅播放页”），墨迹中心相对胶囊中心水平偏差由旧版约 +20px 降至 **-2.0 ~ 0.0px**（即 ≤0.6dp），垂直偏差 -1.0 ~ -0.5px；四列胶囊宽 194px（“标准/较高/高品质/无损”“512 MB/1 GB/2 GB/4 GB”“小/标准/大/特大”“5/12/17/25 小时”），最宽标签“512 MB”147px、“12 小时”138px，水平偏差 **-1.5 ~ +0.5px**，无溢出。
- 音乐库：四胶囊宽 219px，“歌单/最近/本地/下载”水平偏差 -1.0 ~ 0.0px，垂直 -1.0 ~ 0.0px；选中态圆角矩形、未选中全圆角，与发现页一致。
- 发现页：四列等宽胶囊宽 219px，17 个标签（含四字“影视原声”墨迹 163px、末行“粤语”）水平偏差 **-1.5 ~ +2.0px**、垂直 -1.5 ~ 0.0px；末行“粤语”0.0px 居中，选中“全部”为与音乐库一致的中圆角矩形。

### 19.4 自动化与 Release 复建
- 新增 Robolectric 用例 `discoverCategoryGridWrapsAllCategoriesIntoEqualWidthPills`：断言 17 分类全部可见、首行四列顶部对齐、各胶囊等宽（±2px 内）、末行换行，并点击“粤语”切到“粤语 · 每日推荐”。
- 自动化全通过：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（73 项，0 失败）、`:androidApp:testExpressiveDebugUnitTest`（214 项，0 失败）、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:androidApp:compileExpressiveDebugAndroidTestKotlin`、`:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease`。
- 重新对齐签名 Release 并覆盖 `dist/ASMusic-1.4.0-pre.4-expressive-arm64.apk`：24,526,367 B，SHA-256 `85b7ae594cea931ef7ac06769e8ecd9433797d963eef4d0296dedd01df6c831a`，版本仍为 `1.4.0-pre.4-expressive`（versionCode 85）。`adb install -r` 覆盖 Debug 并保留用户数据；`dumpsys package` 确认版本，冷启动进入发现页胶囊网格显示正常，logcat 无 `FATAL EXCEPTION`。

## 20. 发现页分类恢复横向滚动与按钮组按压缩放弹簧（2026-12-25）

### 20.1 背景与知识库结论
- 第 19 节的 4 列 × 5 行分类网格虽然与音乐库视觉统一，但 5 行高度占用了首屏并下推歌单卡片。本次按要求恢复为**单行横向滚动**，同时保留统一 40dp 胶囊、默认 M3 Expressive 形变与文字居中，不再使用旧的 `CircleShape` 覆盖。
- 依据知识库 `02-Components/button-group.md`：Standard button group 的“按下/选中会改变自身与相邻按钮的宽度和形状（相邻按钮被挤压让位）”，且组本身单行不换行；再对照 Material 3 1.5.0 源码 `ButtonGroup.kt` 确认 Compose 侧实现：官方 `ButtonGroup` 容器提供 `Modifier.animateWidth(interactionSource, compressionLimit)`（内部 `EnlargeOnPressNode` + `ButtonGroupMeasurePolicy`）驱动宽度联动——按下时目标项宽度放大，相邻项被挤压变窄，松手后弹簧回弹；默认 `ButtonGroupDefaults.ExpandedRatio = 0.15f`，首个/末个按钮最多扩张自身宽度的 15%，中间按钮向两侧各扩张一半；`compressionLimit` 用于限制邻项最多被压多少，未传时默认取 `ButtonDefaults.ContentPadding` 的结束内边距（24dp），可按内容自定义以避免长文字被压裁切。

### 20.2 实现
- `Components.kt`：`ExpressiveSegmentedControl`（设置页、音乐库、评论区共用）重新用官方 `ButtonGroup` 包裹，改用 `ButtonGroupScope.customItem` 承载内部私有 `SegmentedPill`（`ToggleButton`），并对每项应用官方 `Modifier.animateWidth(interactionSource, SegmentedSqueezeCompression)` 与 `weight(1f)`。之前导致文字偏右的 `ButtonGroup.toggleableItem(icon = {})` 仍不再使用。
- 压缩上限取 `8.dp`（小于官方默认 24dp）：自定义胶囊只有 4dp 水平内边距，若沿用默认 24dp 上限，四列“17 小时 / 12 小时”等长标签在邻项被压时可能贴边裁切；8dp 上限下所有实际标签（压缩后最宽 `17 小时`）仍完整居中，同时按压放大/挤压观感清晰。
- 新增 `ExpressiveScrollableSegmentedControl`：同样由 `ButtonGroup` + `customItem` + 每项 `animateWidth` 实现；外层 `Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = AppSpacing.md)`，内部 `Arrangement.spacedBy(8.dp)`，每项固定 84dp 宽（`itemWidth` 参数可调），一行横向滚动；固定宽度既保留全圆角/中圆角形变与留白，也给邻项压缩留出余量，避免四字分类被压到文字溢出。删除第 19 节的 `ExpressiveSegmentedGrid`。
- `DiscoverScreen.kt`：分类区改回单行 `ExpressiveScrollableSegmentedControl`，移除 `categoryColumns` 自适应列数计算与网格；17 个分类保持同一行横向滚动（360dp 屏首屏可见约 4 个胶囊，第 4 个右侧露出滚动提示，可滑到“粤语”等末尾分类）。

### 20.3 自动化与真机实测
- 新增/更新 3 个 Robolectric 用例：
  - `discoverCategoryRowScrollsHorizontallyWithEqualPillWidths`：断言所有分类处于同一水平行、胶囊等宽、末尾“粤语”布局在视口右侧，并滚动到“粤语”点击切到“粤语 · 每日推荐”。
  - `discoverCategoryPillsSqueezeNeighborsWhilePressed`：按住“华语”后断言自身变宽、左右邻项“全部/流行”变窄、非邻接“摇滚”不变，松手后全部回到原宽（±2px）。
  - `librarySegmentedPillsSqueezeNeighborsWhilePressed`：按住音乐库“最近”断言同等联动与回弹（设置页与评论区复用同一 `ExpressiveSegmentedControl`）。
- 自动化全通过：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（**75 项**，0 失败）、`:androidApp:testExpressiveDebugUnitTest`（**214 项**，0 失败）、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:androidApp:compileExpressiveDebugAndroidTestKotlin`、`:androidApp:assembleExpressiveDebug`、`:androidApp:assembleExpressiveRelease`。
- PLK110 真机实测（Debug 覆盖安装后逐组执行 `input motionevent DOWN/UP` 并截屏测量，随后 Release 复测发现页）：
  - 发现页横向滚动：`input swipe` 后分类行平滑滚到“民谣 / 电子 / 说唱 / 爵士”，无网格换行、无卡片列数变化；按住“华语”时“华语”由 252px 扩到 290px，左右邻项“全部 / 流行”由 252px 压到 233px，“摇滚”保持 252px，松手回弹并选中华语、歌单刷新为该分类。
  - 音乐库：静止四胶囊均 219px；按住“最近”时“最近”扩到 251px，“歌单 / 本地”压到 203px，“下载”保持 219px；松手回弹，标签始终居中。
  - 设置页三列：静止 272px；按住已选“全局”时“关闭 / 仅播放页”由 272px 压到 252px，“全局”向两侧扩张；“完整动效 / 跟随系统 / 仅播放页”等四字标签在按压状态下仍完整居中。
  - 设置页四列（每周目标）：按住“12 小时”时左右邻项“5 小时 / 17 小时”各压缩约 15px，文字完整无裁切；松手回弹。测试后已将临时改动的 `week_goal_minutes` 恢复为默认 700；Release 设置页复核四选项均未被改动。
- Release 重新对齐签名覆盖 `dist/ASMusic-1.4.0-pre.4-expressive-arm64.apk`：24,538,655 B，SHA-256 `48448879b33afc9afbcc6b37e4cad883d9d00ec2f732bd9d834d1853f86e0b3e`，版本仍为 `1.4.0-pre.4-expressive`（versionCode 85）。`adb install -r` 覆盖设备并保留数据；冷启动进入发现页横向分类行与按压弹簧正常（按住已选“全部”同样触发首末项单侧扩张与邻项压缩），logcat 无 `FATAL EXCEPTION`。

## 21. 横屏回竖屏界面压缩与上滑播放器起点圆角修复（2026-12-25）

### 21.1 横屏后转回竖屏界面变窄
- 真机现象（PLK110，Android 17 / API 37）：在应用内将系统旋转设为横屏（`user_rotation=1` 或 `3`）后再转回竖屏（`0`），整页内容仍保留横屏挖孔侧约 40dp（120px）的安全内边距，底部导航等内容的水平范围由正常的 `x 48..1031` 收缩为 `48..911` 或 `171..1031`。
- 根因：`ExpressiveActivity` 在清单中自行处理 `orientation|screenSize` 配置变更，Activity 不重建；转向竖屏后 Compose 侧缓存的 `WindowInsets.safeDrawing` 没有随窗口实际 insets 刷新，横屏挖孔侧内边距残留到竖屏。
- 修复：`ExpressiveActivity` 直接监听 `android.R.id.content` 的实时 insets（`WindowInsetsCompat.Type.systemBars() or displayCutout() or ime()`），将 `left/top/right/bottom` 放入 `safeDrawingInsets` 状态传给 `ExpressiveApp`；`expressive-ui` 新增 `ExpressiveInsets.kt`，提供 `ExpressiveSafeDrawingInsets`、`LocalExpressiveSafeDrawingInsets` 与 `@Composable Modifier.expressiveSafeDrawingPadding()`；`ExpressiveApp` 新增参数 `safeDrawingInsets: ExpressiveSafeDrawingInsets? = null` 并在根容器提供 `Local`，替换 5 处 `windowInsetsPadding(WindowInsets.safeDrawing)`（`ExpressiveApp` 2 处、`PlayerScreen` 2 处含队列面板、`LyricsOverlay` 1 处）；单测/预览中没有宿主值时回退到 Compose 默认 `WindowInsets.safeDrawing`。

### 21.2 上滑底部播放器过渡动画起点左下角圆角不一致
- 真机现象：上滑底部播放器时，过渡动画起始帧左下角为大圆角（28dp），而静止的底部播放器左下角为小圆角（12dp），两者不吻合。
- 根因：`ExpressivePlayerSheet.kt` 的 `sheetContainerPath` 中 `bottomLeftCornerRadius = CornerRadius(topCorner)` 误把顶部 28dp 圆角用于左下角。
- 修复：抽出 `internal fun sheetCornerRadiiPx(progress, density)`，返回 `SheetCornerRadii(topLeft, topRight, bottomRight, bottomLeft)`；底部两角统一取 12dp（与 `ExpressiveShapes.playerBarShape` 一致），随进度插值收缩到 0，`sheetContainerPath` 改用该结果绘制四角。
- 新增单测 `ExpressivePlayerSheetShapeTest`（2 项）：起点四角半径与 `ExpressiveShapes.playerBarShape` 的 outline 完全一致；进度 0.5 时顶 14dp / 底 6dp、进度 1 时全部为 0，越界进度被 clamp。

### 21.3 自动化与真机验证
- 独立工程 `ASMusic_Expressive` 与主仓库 `ASMusic-1.3.68` 同步修复后均通过：`:expressive-ui:testDebugUnitTest`（**77 项**，0 失败）、`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:testExpressiveDebugUnitTest`（**214 项**，0 失败）、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`。
- PLK110 真机（`user_rotation=1` 与 `3` 两个方向分别横屏后回竖屏）：底部导航水平范围恢复为 `(48, 1031)`，不再被压缩。
- 上滑播放器拖动起始帧沿底边向上逐行取像素，左下/右下内缩曲线对称一致：`k=0` 为 31/34、`k=12` 为 9/9、`k=32` 为 0/1，符合 12dp（36px）小圆角圆弧；继续上滑可完整打开播放器，操作正常。验证结束后已恢复 `user_rotation=0` 并将应用留在前台。

## 22. 1.4.0-pre.5-expressive Release 构建、真机安装与推送（2026-12-25）

- 版本号：主仓库 `androidApp/build.gradle.kts` `versionCode` 85 → 86、`versionName` `1.4.0-pre.4` → `1.4.0-pre.5`（Expressive 变体最终为 `1.4.0-pre.5-expressive`）；独立工程 `ASMusic_Expressive` 同步为 `versionCode = 86`、`versionName = "1.4.0-pre.5-expressive"`，`README.md` 同步。
- 同步与提交：将本轮修复涉及的 6 个 `expressive-ui` 文件、新增单测与 `ExpressiveActivity` 同步到主仓库 `expressive` 分支（保留仓库 flavor 目录结构 `androidApp/src/expressive/java/...`），功能与版本号提交为 `c339a65`（`fix(expressive): 修复横屏回竖屏 insets 残留压缩与上滑播放器起点左下角圆角不一致并升至 1.4.0-pre.5`）。
- 构建与门禁：主仓库 `:expressive-ui:testDebugUnitTest`（77 项，0 失败）、`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:testExpressiveDebugUnitTest`（214 项，0 失败）、`:androidApp:ktlintExpressiveSourceSetCheck`、`:androidApp:ktlintTestExpressiveSourceSetCheck`、`:androidApp:assembleExpressiveRelease` 全部通过（BUILD SUCCESSFUL，1m 44s），`lintVitalExpressiveRelease` 0 errors / 0 warnings。
- 签名产物：`androidApp-expressive-release-unsigned.apk`（24,520,512 B）经 `zipalign -p 4` 对齐，使用 Android 调试证书（别名 `androiddebugkey`，证书 SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa`，与 pre.4 一致）签名，产物为 `dist/ASMusic-1.4.0-pre.5-expressive-arm64.apk`（24,538,655 B，SHA-256 `8646efcaf63444de673325673885851a079a8a9cc8be7a4180aa1c7ec89fc70f`，仅 arm64-v8a，含 `libquickjs.so`、`libnode.so` 等 6 个 so）。
- 真机安装（PLK110，序列号 `3B15AV00WL600000`，Android 17 / API 37，1080×2354，override density 480）：`adb install -r` 覆盖已装 Debug 包并保留用户数据，`dumpsys package` 确认 `versionCode=86`、`versionName=1.4.0-pre.5-expressive`；冷启动进入首页，当前播放歌曲与用户数据正常，logcat 无 `FATAL EXCEPTION`。
- Release 复测：横屏（`user_rotation=1`）再回竖屏后底部导航水平范围恢复 `(48, 1031)`；上滑播放器拖动起始帧像素测量左下/右下底角内缩曲线对称一致（`k=0` 为 31/34、`k=12` 为 9/9、`k=32` 为 0/0），与 12dp 小圆角理论曲线（36px 半径）吻合，松手后回弹收起正常。
- 推送：`expressive` 分支已通过本地代理推送到 `origin`（`https://github.com/lwhhz/ASMusic.git`），推送前远端位于 `20a0cfb`，与本地无分叉。

## 23. 任务 1：本地歌单统一管理（扩展注册表 + 本地歌单入口，2026-12-25）

### 23.1 背景与范围
按阶段计划「任务 1：本地歌单功能（归入“我的歌单”并显示“本地”标识）」分 5 个小批次推进：先落地扩展注册表框架，再把本地歌单并入“我的歌单”、补齐新建/重命名/删除/加歌/移出，并让 `TrackRow` 的歌曲动作弹层与详情页标题/tag 完全由注册表驱动。

### 23.2 批次 1：扩展注册表（commit a255ef4）
- `expressive-ui/.../registry/` 新增：`BadgeRegistry`（`BadgeTone` / `BadgeSpec` / `BadgeSubject` / `BadgeProvider`）、`TrackActionRegistry`（`TrackActionContext(track, localPlaylistId)` / `TrackActionSpec` / `TrackActionProvider`）、`PlaylistCreationRegistry`（`PlaylistCreationContext(localPlaylists)` / `PlaylistCreationEntry` / `PlaylistCreationProvider`）、`PlaylistActionRegistry`（`PlaylistActionTarget(playlistId, title, originId, capabilities, isLocal)` / `PlaylistActionSpec` / `PlaylistActionProvider`）、`LibrarySectionRegistry`、`DestinationRegistry`、`PlaylistOpenRegistry`、`ExpressiveRegistries`（`destinations / librarySections / playlistCreation / playlistActions / playlistOpen / trackActions / badges`，`LocalExpressiveRegistries`、`LocalTrackActionLauncher`）与 `PlaylistOriginIds`（ONLINE / MANUAL / FOLDER / IMPORTED）。
- 合并规则：同一 id 保留 priority 更高者，结果按 priority 降序、id 升序；空白 id / label 丢弃；未声明、被禁用或无处理器的动作 `perform` 返回 false。

### 23.3 批次 2：组合根与徽标（commit 0254345）
- 新增 `ExpressiveComposition.kt` 作为组合根：`buildExpressiveRegistries(controller)` 注册默认目的地（`registerDefaultDestinations`，11 个 `AppRoute`）、默认音乐库分区（歌单 / 最近 / 本地 / 下载）、默认徽标、默认创建入口、默认歌单动作与默认歌曲动作，以及歌单打开规则。
- `ExpressiveApp` 新增 `registries` 参数并通过 `CompositionLocalProvider` 提供 `LocalExpressiveRegistries` 与 `LocalTrackActionLauncher`；`LibraryScreen` 退化为只渲染壳层。
- 新增 `components/Badges.kt`：`ExpressiveBadge` / `ExpressiveBadgeRow`，用 `clearAndSetSemantics` 设置 `contentDescription`，可访问性读作整句而非逐字。
- `AppController` 增加 `ConfirmDialogState` / `confirmAction` / `dismissConfirmDialog` / `confirmConfirmDialog` 与 `requestLocalPermission`。

### 23.4 批次 3：数据模型与端口（commit b346777）
- `LocalPlaylist` 向后兼容扩展 `originId`（默认 `manual`，未知来源原样保留）与 `metadata`；`LocalPlaylistStore` / `LocalPlaylistRepository` 支持读写旧 JSON 与 `.bak` 恢复。
- `MusicPorts` 的 `LibraryPort` 新增 5 个带默认实现的本地歌单 CRUD 方法（`createLocalPlaylist` / `renameLocalPlaylist` / `deleteLocalPlaylist` / `addTracksToLocalPlaylist` / `removeTracksFromLocalPlaylist`）；`PlaylistUi` 增加 `originId` / `metadata`；`LegacyMusicAdapter`、`LegacyMusicMapping` 负责映射；`FakeMusicPorts` 预置本地歌单 id `9001`「本地收藏」（`originId=manual`，初始 3 首）。
- 单测：`LocalPlaylistStoreTest`、`LocalPlaylistRepositoryTest`、`FakeMusicPortsLocalPlaylistTest`、`LegacyMusicMappingTest`。

### 23.5 批次 4：歌单管理入口（commit 983de3b）
- 端口签名统一为 `playlistId: String`；`PlaylistActionSpec` 新增 `confirmationConfirmLabel`；`LibrarySectionScope` 持有 `registries`。
- `AppController` 新增 `PlaylistCreationDialogState`、`TextInputDialogState` 与 `openPlaylistCreation / dismissPlaylistCreation / requestTextInput / dismissTextInput / submitTextInput / createLocalPlaylist / renameLocalPlaylist / deleteLocalPlaylist`（空名称保持弹窗并提示“名称不能为空”；删除栈顶本地歌单详情时先出栈再刷新）。
- 新增 `components/Dialogs.kt`：`PlaylistCreationDialog`（`AlertDialog`，按 `PlaylistCreationRegistry.entriesFor` 渲染入口）与 `TextInputDialog`（应用内遮罩层：主窗口内 `Box` + scrim + `Surface(extraLarge)` + `OutlinedTextField` + `BackHandler`）。偏差说明：计划写的是 `AlertDialog + OutlinedTextField`，但 Robolectric 下在 Dialog 窗口内放 `OutlinedTextField` 会 `AppNotIdleException`（60s 挂起），因此改为同窗口遮罩层；自动聚焦、取消关闭、空白校验留在弹窗并提示“名称不能为空”的交互不变。
- 新增 `screens/PlaylistManagement.kt`：`PlaylistUi.toBadgeSubject()` / `toPlaylistActionTarget()`、`PlaylistActionsMenu`（48dp `MoreVert`，`contentDescription="歌单管理"`，destructive 用 error 色）与 `triggerPlaylistAction`（有确认文案时走 `controller.confirmAction`）。
- `LibrarySections.kt`：“我的歌单”合并网易云歌单 + 本地歌单，头部 `SectionHeader("我的歌单", actionLabel="新建 / 添加")`；本地歌单卡片带“本地”徽标；本地 Tab 移除本地歌单网格，只保留权限卡 / 本地歌曲 / 空态；`playlistGrid` 增加 `badgesFor` 槽位。
- `DetailScreens.kt`：`DetailBody` 增加 `actions` 槽位，本地歌单详情接入 `PlaylistActionsMenu`。
- 修复 Snackbar 竞态：删除 `ExpressiveApp` 中 `LaunchedEffect(state.tab, state.backStack.size) { currentSnackbarData?.dismiss() }`，改为在 `AppController` 的 `selectTab / push / replaceTop / back` 清空 `message`，避免“删除歌单 → 返回 → 新提示被同帧取消”。

### 23.6 批次 5：歌曲动作弹层与歌单详情统一
- `AppController` 新增 `TrackActionSheetState`、`TrackPlaylistPickerState` 与 `openTrackActions / dismissTrackActions / openAddToPlaylist / dismissTrackPlaylistPicker / addTrackToLocalPlaylist / requestCreatePlaylistForTrack / createLocalPlaylistWithTrack / removeTrackFromLocalPlaylist`：成功提示“已添加到歌单《X》”“已创建并添加到歌单《X》”“已从歌单移除《X》”，失败提示“读取本地歌单失败，请稍后重试”“添加到歌单失败，请稍后重试”“创建歌单失败，请稍后重试”“移出歌单失败，请稍后重试”。
- `PlaylistOpenRegistry`：共享 `LibrarySections` 不再写 `if (playlist.kind == PlaylistKindUi.Local) push(LocalPlaylistDetail) else push(PlaylistDetail)`，统一调用 `registries.playlistOpen.open(playlist)`；默认匹配规则在 `ExpressiveComposition.registerDefaultPlaylistOpenRules` 注册（本地 → `LocalPlaylistDetail`，兜底 → `PlaylistDetail`）。
- 默认歌曲动作（`ExpressiveComposition.registerDefaultTrackActions`）：任意歌曲都可“添加到歌单”（`PlaylistAdd`，priority 10）；`localPlaylistId != null` 时追加“从当前歌单移除”（`RemoveCircleOutline`，priority 5，非 destructive，避免误解为删除文件）；处理器分别调用 `controller.openAddToPlaylist` 与 `removeTrackFromLocalPlaylist`。
- `Components.kt` 的 `TrackRow` 新增 `localPlaylistId: String? = null`，读取 `LocalTrackActionLauncher` 与 `TrackActionRegistry.actionsFor`：有动作且有入口时在行尾显示 48dp“更多”按钮（`contentDescription="更多操作：<歌名>"`），否则不占位。
- 新增 `screens/TrackActionSheets.kt`：`TrackActionSheet`（`ModalBottomSheet(skipPartiallyExpanded = true)` + `LazyColumn`，标题“歌曲操作”，动作列表完全来自注册表；点击后 `onDismiss()` 再 `registry.perform`，支持 `enabled` / `destructive` / `icon`）；`TrackPlaylistPickerSheet`（标题“添加到歌单”，首项“新建歌单并添加”，随后列出 `localPlaylists` 的名称与“N 首歌曲·仅保存在本机”；空态提示“还没有本地歌单，可以先新建一个；本地歌单只保存在本机。”）。`ExpressiveApp` 在组合根提供稳定的 `LocalTrackActionLauncher`，并在 `AppShell` 渲染两个弹层。
- `DetailScreens.kt`：`DetailHero` 与 `DetailBody` 增加 `badges: List<BadgeSpec>` 槽位与 `localPlaylistId: String?` 透传；本地歌单详情顶栏改为统一标题“歌单”，标题下展示注册表生成的“本地”徽标；“本地歌单”不再作为写死文案出现在详情标题中。

### 23.7 自查评审（批次 5 收尾）
- 扩展性验收：只注册一个假的 `TrackActionSpec`、`BadgeSpec` 与 `PlaylistCreationEntry`，公共歌单页 / 卡片 / 歌曲行无需改动即可显示并响应（`fakeBadgeAndCreationEntryShowUpAndRespondWithoutChangingPublicPages`、`fakeTrackActionIsListedInSheetAndRespondsWithoutChangingSharedPages`）。
- 共享界面硬分支检查：`LibrarySections` 的歌单点击分支已移入 `PlaylistOpenRegistry`；`DetailScreens` 不再按本地/在线写死标题；`TrackRow` 不感知具体动作，只读注册表与 launcher。
- 偏差与遗留：
  1. `TextInputDialog` 为应用内遮罩层而非 `AlertDialog`（Robolectric 兼容，原因见 23.5）；错误提示当前走 Snackbar“名称不能为空”，未在字段下方显示 `errorText`，后续可评估在不破坏测试的前提下补齐。
  2. 本地歌单“排序 / 重排”UI 与端口尚未接入（`LocalPlaylistRepository` 已有 `reorder` / `reorderPlaylists`，`MusicBridge` 已有 `reorderLocalPlaylist(s)`），任务 1 验收中的“重排”留待下一小批次。
  3. “从当前歌单移除”不做 destructive 配色，且只移出歌单、不删除下载与本地文件。
- ktlint 经验：`chain-method-continuation` 会把“同行链式调用 + lambda / 可空链”判为违规，遇到时拆成局部变量或换行；`const val` 必须 `SCREAMING_SNAKE_CASE`；新文件必须有末尾换行。

### 23.8 自动化验证
- `:expressive-ui:ktlintCheck` 通过；`:expressive-ui:verifyExpressiveBoundary` 通过。
- `:expressive-ui:testDebugUnitTest`：**102 项**全通过（批次 4 后 95 项 → +7：`PlaylistManagementRobolectricTest` 4→8、`AppControllerTest` 13→15、`ExtensionRegistriesTest` 5→6）。
- `:androidApp:testDebugUnitTest`：**221 项**全通过。
- 本批只做单元测试与 Robolectric 验证，未重新构建/安装 Release APK。
## 24. 任务 1 批次 6：本地歌单歌曲与歌单重排（2026-12-25）

### 24.1 端口与适配
- `LibraryPort` 新增 `reorderLocalPlaylistTracks(playlistId, orderedTrackKeys)` 与 `reorderLocalPlaylists(orderedIds)`（默认 `false`）；未列出的歌曲 / 歌单保持原相对顺序排在最后，与 `LocalPlaylistRepository.reorder` / `reorderPlaylists` 语义一致。
- `LegacyMusicAdapter` 分别转发 `bridge.reorderLocalPlaylist` 与 `bridge.reorderLocalPlaylists`（空列表直接返回 `false`）；`FakeMusicPorts` 用相同算法在内存实现，供单测与预览使用。
- `MusicPorts` 注释说明：只影响歌单内顺序 / 歌单顺序，不修改下载或本地文件。

### 24.2 歌曲上移 / 下移（注册表驱动）
- `TrackActionContext` 新增 `orderedTrackKeys: List<String> = emptyList()`（本地歌单内的完整歌曲顺序）；`TrackRow` 新增 `localTrackOrder: List<String> = emptyList()` 并透传到上下文；`detailSupplementalItems` 只在本地歌单详情传入 `detail.tracks.map { it.key }`。
- `ExpressiveComposition` 默认歌曲动作：本地歌单内 `index > 0` 提供“上移”（priority 8，`KeyboardArrowUp`）；`index < lastIndex` 提供“下移”（priority 7，`KeyboardArrowDown`）；弹层顺序为 添加到歌单(10) → 上移(8) → 下移(7) → 从当前歌单移除(5)。处理器调用 `controller.moveLocalPlaylistTrack(...)`。
- `AppController.moveLocalPlaylistTrack(playlistId, orderedTrackKeys, trackKey, offset)`：越界或未知歌曲直接忽略；重排后调用端口；成功 `refresh()` + “已调整歌曲顺序”，失败“调整歌曲顺序失败，请稍后重试”。

### 24.3 本地歌单排序
- `PlaylistActionTarget` 新增 `orderIndex: Int = -1` 与 `orderCount: Int = 0`。
- `LocalPlaylistDetailScreen` 新增第二路加载 `localPlaylists`（key `"local-playlist-order"`，随 `refreshToken` 刷新），计算当前歌单在本地歌单中的位置并写入 `PlaylistActionTarget`；默认歌单动作在 `isLocal` 且 `orderIndex > 0` 时提供“上移歌单”(8)，`orderIndex < orderCount - 1` 时提供“下移歌单”(7)，菜单顺序为 重命名(10) → 上移歌单(8) → 下移歌单(7) → 删除歌单(0)。只有一个本地歌单或顺序未知时不显示移动项。
- `AppController.moveLocalPlaylist(playlistId, offset)`：读取 `localPlaylists()` 当前顺序、交换一位后调用 `reorderLocalPlaylists`；成功 `refresh()` + “已调整歌单顺序”，失败“调整歌单顺序失败，请稍后重试”。

### 24.4 测试与验证
- `FakeMusicPortsLocalPlaylistTest` +1：重排歌曲（未列出项后置、缺失歌单返回 `false`）；重排歌单（先交换两首，再传单个 id 验证未列出的歌单排在最后）。
- `AppControllerTest` +2：`moveLocalPlaylistTrack` 重排 / 刷新 / 提示 / 越界忽略；`moveLocalPlaylist` 交换本地歌单顺序 / 提示 / 已在首位再上移忽略。
- `PlaylistManagementRobolectricTest` +2：本地歌单详情第一首只有“下移”没有“上移”，下移后数据与界面行序同步变化，最后一首再“上移”；菜单中“上移歌单 / 下移歌单”按位置显隐并交换本地歌单在 `seed` 中的顺序。
- 结果：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary` 通过；`:expressive-ui:testDebugUnitTest` **107 项**全通过（批次 5 后 102 → +5：Robolectric 2、`AppControllerTest` 2、`FakeMusicPortsLocalPlaylistTest` 1）；`:androidApp:testDebugUnitTest` **221 项**全通过。

### 24.5 自查评审
- 共享界面仍无来源 / 类型硬分支：移动项由注册表根据 `orderIndex / orderCount` 与 `TrackActionContext.orderedTrackKeys` 生成，`TrackRow` 与 `DetailScreens` 不判断动作 id 或歌单来源。
- 任务 1 验收的“新建、改名、加歌、移出、重排、删除”均已具备界面、控制器与端口；重排采用可访问的“上移 / 下移”菜单项而非拖拽（拖拽可作为后续增强）。歌单顺序在本地歌单详情的管理菜单中调整，与重命名、删除共用同一菜单。
- 加歌去重（按 `TrackUi.key` 跳过已有歌曲）、未列出项后置排序与 repository 写盘逻辑一致；旧 JSON 迁移、原子写入失败不改内存已由批次 3 单测覆盖。
- 本批只做单元测试与 Robolectric 验证，未重新构建 / 安装 Release APK。

## 25. 任务 2 批次 1：文件夹歌单元数据约定与递归扫描纯逻辑（2026-12-25）

### 25.1 元数据约定
- 新增 `port/FolderPlaylistMeta.kt`：定义文件夹来源写入 `PlaylistUi.metadata` / `LocalPlaylist.metadata` 的键（`folderTreeUri`、`folderLastScanAt`、`folderScanTotal` / `folderScanAdded` / `folderScanRemoved` / `folderScanSkipped`、`folderLastScanStatus`）与状态值（`ok` / `empty` / `permissionRevoked` / `failed`），提供 `treeUriOf` 与 `isPermissionRevoked`。沿用 `LocalPlaylistStore` 已支持的 `meta` JSON 字段持久化，不改数据模型，旧数据保持兼容。
- 共享界面后续只通过来源能力 / 注册表判断文件夹歌单动作，不直接比较 `origin`。

### 25.2 递归扫描纯逻辑（与 Android 解耦，可纯 JVM 测试）
- `folder/FolderDocuments.kt`：`FolderDocument`（文档 id、URI、显示名、MIME、大小、修改时间、是否目录）与 `FolderTreeReader`（`listChildren(treeUri, directoryDocumentId)`，null 表示树根；生产实现留待下一批接 SAF `DocumentsContract.buildChildDocumentsUriUsingTree`）。
- `folder/FolderAudioTypes`：支持 MIME 以 `audio/` 开头，或扩展名白名单（mp3、flac、m4a、aac、ogg、oga、opus、wav、amr、wma、ape）。
- `folder/TrackFileNameParser`：解析「01 - 歌手 - 歌名」「02 - 歌名」「歌手 - 歌名」「03.歌名」「(05) 歌名」「[06] 歌名」「01 - 歌手 - 歌名 - Live」等；无法判断时整段词干作标题；剥离扩展名只认 ASCII 字母数字，避免把「03.海边的频率」误当扩展名。
- `folder/FolderAudioScanner`：广度递归目录（默认上限深度 8、条目 5000、音频 2000，超出置 `truncated`），不可读目录计入 `skippedUnreadable` 并继续，非音频计入 `skippedNonAudio`，音频按「相对目录自然序 → 曲目号（缺省排后）→ 文件名自然序」排序；协程取消会立即抛出。
- `NaturalOrder`：数字段按数值比较（CD2 < CD10、2 < 10），字母忽略大小写，稳定兜底。

### 25.3 测试与验证
- 新增 `FolderAudioScannerTest` 5 项：递归过滤与排序及字段解析；深度上限截断；条目数 / 音频数上限；不可读目录跳过并汇报；文件名解析 10 组样例。
- 新增 `FolderPlaylistMetaTest` 1 项：文件树 URI 与授权失效状态读取。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary` 通过；`:expressive-ui:testDebugUnitTest` **113 项**（批次 6 后 107 → +6）；`:androidApp:testDebugUnitTest` **221 项**全通过。仅单测，未构建 APK / 真机验证。

### 25.4 自查评审与下一批
- 纯逻辑不依赖 Android，放在 expressive-ui 供宿主适配层后续复用；不包含来源枚举分支。
- 局限：目前只有纯逻辑与元数据键，尚未接入 SAF 树读取、标签读取与界面；`FolderTreeReader` 的 SAF 实现、`takePersistableUriPermission` 与扫描编排在下一批。

## 26. 任务 2 批次 2：宿主侧 SAF 文档树读取、标签读取与歌曲构建（2026-12-25）

### 26.1 SAF 文档树读取与树归属判定
- `folder/SafTreeUris`（expressive-ui 纯逻辑）：`treeDocumentId` / `isTreeUri` / `isDocumentUri` / `isDocumentUnderTree`；只接受 `content://<authority>/tree/<treeId>/document/<documentId>` 且 authority、treeId 与授权树一致的文档 URI，普通 `/document/...`、其它 tree、其它 authority 或 `file://` 一律拒绝，为后续 SAF 播放链路校验做准备。
- `SafFolderTreeReader`（androidApp）：实现 `FolderTreeReader`；根目录通过 `DocumentsContract.getTreeDocumentId` 取 treeId，子目录用 `buildChildDocumentsUriUsingTree` 查询；投影 `document_id` / `_display_name` / `mime_type` / `_size` / `last_modified`，生成 `buildDocumentUriUsingTree` 文档 URI 并按目录 MIME 识别目录。缺 id 的行跳过，空大小/时间归零。

### 26.2 标签读取与歌曲构建
- `FolderTrackMapper`：扫描条目 + 可选标签 → `Song`，身份固定 `platform = Local`、`sourceId = 文档 URI`、`id = syntheticSongId(Local, documentUri)`；标签优先，空白/缺失回退文件名推断，歌手缺失为“未知艺人”，曲目号回退顺序为标签 → 文件名 → 1，`genre` 为空、时长/码率缺省归零；`parseTrackNumber` 支持 `3/12`、`03` 等标签写法。
- `FolderTagReader` / `AndroidFolderTagReader`：通过 `MediaMetadataRetriever.setDataSource(context, uri)` 读取标题、歌手（缺失回退专辑艺人）、专辑、时长、码率（kbps）与曲目号；失败或异常返回 null，并在 finally 释放 retriever。
- `FolderPlaylistScanner`：在 `Dispatchers.IO` 串起「扫描文件 → 读取标签 → 生成歌曲」；以 `FolderScanStage`（`SCANNING_FILES` / `READING_TAGS`）与 `FolderScanProgress(stage, done, total)` 回调汇报阶段与数量；单文件标签失败计入 `tagFailures` 并继续，取消在下一个文件前生效，空目录不进入标签阶段。

### 26.3 测试与验证
- `SafTreeUrisTest` 2 项（expressive-ui）：同树文档通过；跨 tree、跨 authority、普通 document URI、`file://` 与畸形 URI 拒绝。
- `FolderTrackMapperTest` 3 项：标签优先并保留本地身份；标签缺失/空白回退文件名；曲目号解析。
- `FolderPlaylistScannerTest` 2 项：递归 + 过滤 + 标签 + 进度顺序 + 标签失败继续；空目录跳过标签阶段。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary` 通过；`:expressive-ui:testDebugUnitTest` **115 项**（批次 1 后 113 → +2）；`:androidApp:testDebugUnitTest` **226 项**（批次 1 后 221 → +5）。`:androidApp:ktlintCheck` 主源码集通过，测试源码集仅剩存量 `LocalPlaylistRepositoryTest` 违规（未改动）。
- 仅单测，未构建 APK / 真机验证；`SafFolderTreeReader` 与 `AndroidFolderTagReader` 依赖 Android API，尚未在 JVM 单测中直接覆盖。

### 26.4 自查评审与下一批
- 局限：尚未实现持久授权（`takePersistableUriPermission`）、端口 / 仓库创建文件夹歌单、界面入口与 SAF 播放链路；`SafTreeUris` 已为播放校验准备。
- 下一批：文件夹歌单持久化与重扫合并——`LocalPlaylistRepository` / `MusicBridge` / `LibraryPort` 支持创建来源为文件夹的歌单、整体替换歌曲与更新扫描元数据，并补纯逻辑重扫合并（保留仍在文件与用户顺序、新文件追加末尾、消失移除）。

## 27. 任务 2 批次 3：文件夹歌单持久化与重扫合并（2026-12-25）

### 27.1 持久化（仓库 / 桥接 / 端口）
- `LocalPlaylistRepository`：新增 `createSourced(name, originId, metadata, songs)`（名称或来源为空返回 null；歌曲按 `platformKey` 去重保序并清空 variants；元数据过滤空键空值；封面取首曲；沿用时间戳 id 与 order 递增），`create(name)` 改为委托 `createSourced(MANUAL, ...)`；新增 `replaceSongs(id, songs, metadata?)` 整体替换歌曲并可选替换来源元数据（`originId` 不变、封面跟随首曲、歌曲清空时封面清空），以及 `updateMetadata(id, metadata)` 只更新元数据。
- `MusicBridge` / `MusicBridgeImpl`：新增 `createSourcedLocalPlaylist` / `replaceLocalPlaylistSongs` / `updateLocalPlaylistMetadata` 并转发仓库。
- `LibraryPort`：新增 `createSourcedLocalPlaylist(name, originId, metadata, tracks)`、`replaceLocalPlaylistTracks(playlistId, tracks, metadata?)`、`updateLocalPlaylistMetadata(playlistId, metadata)`（默认空实现）；`LegacyMusicAdapter` 通过 `songOf` 还原歌曲（任一 `TrackUi` 无法还原即返回 null / false，避免静默丢歌）后转发 `MusicBridge`；`FakeMusicPorts` 同步在内存实现（`FakeLocalPlaylist.metadata` 可变、歌曲去重、元数据清洗）。

### 27.2 重扫合并纯逻辑
- `folder/FolderRescanMerge.kt`：`FolderRescanMergePlanner.merge(existingKeys, scannedKeys, isManaged)` 返回 `FolderRescanMerge(orderedKeys, keptKeys, addedKeys, removedKeys)`。只管理 `isManaged` 判定为文件夹来源的条目：保留仍在文件与用户原顺序、新扫描到（按扫描顺序）追加末尾、消失的移除；不属于该文件夹的歌曲（在线歌曲、MediaStore 本地歌曲、其他 tree 的本地歌曲）保持原位置不动。

### 27.3 测试与验证
- 新增 `FolderRescanMergeTest` 4 项（expressive-ui）：混合顺序保留 / 追加 / 移除；全部替换；未管理本地歌曲保留 + 重复扫描去重；空扫描移除受管歌曲。
- `FakeMusicPortsLocalPlaylistTest` +1：创建带来源歌单（空名 / 空来源拒绝、元数据清洗、歌曲去重、origin / metadata 透传）、整体替换（更新元数据、去重）、只更新元数据、缺失歌单返回 false。
- `LocalPlaylistRepositoryTest` +2：`createSourced` 校验 / 去重 / 清洗 / 排序与重载；`replaceSongs` / `updateMetadata` 跨实例持久化、保留 origin、不传 metadata 保留原值、歌曲清空清空封面、缺失 id 返回 false；同时修复该测试文件、`LegacyMusicAdapter` 与 `FolderTrackMapper` 的存量 ktlint 违规。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary` 通过；`:expressive-ui:testDebugUnitTest` **120 项**（批次 2 后 115 → +5）；`:androidApp:ktlintCheck` 与 `:androidApp:testDebugUnitTest` **228 项**（批次 2 后 226 → +2）全通过。仅单测，未构建 APK / 真机验证。

### 27.4 自查评审与下一批
- 端口只新增通用“带来源歌单”能力，不含文件夹专用分支，任务 3 导入歌单可复用 `createSourcedLocalPlaylist` 与 `replaceLocalPlaylistTracks`；重扫合并为纯逻辑，生产调用时由调用方传入 `isManaged`（按 treeUri 判定文档归属，下一批实现）。
- 局限：尚未接入持久授权 / 目录选择器、创建入口与进度页、SAF 播放链路。
- 下一批：文件夹创建流程入口——`SafFolderPermissions`（持久授权读取 / 查询 / 释放）、`PlaylistCreationProvider` 注册“从文件夹创建”、目录选择结果与 `FolderPlaylistScanner` 对接（扫描后创建带来源歌单或重扫合并替换），并补对应测试。

## 28. 任务 2 批次 4：SAF 持久授权、文件夹创建入口与通用导入进度页（2026-12-25）

### 28.1 通用导入流程（expressive-ui）
- `port/ImportFlow.kt`：新增 `ImportStepStateUi` / `ImportStepUi` / `ImportFlowUpdate` / `ImportFlowPhaseUi` / `ImportFlowResult` / `ImportFlowIds.FOLDER_PLAYLIST` 与 `ImportFlowPort`（含 `Unsupported`）；`MusicPorts` 新增 `imports` 字段。
- `AppController`：新增 `AppRoute.ImportProgress(flowId)`、`ImportProgressScreenState`、`startImportFlow` / `cancelImportFlow` / `performImportAction` / `dismissImportFlow`；取消停在可重试的「已取消 / 重新开始」状态，迟到更新被忽略，`back()` 离开进度页时取消任务并清理状态。
- `screens/ImportProgressScreen.kt`：只渲染状态——标题、详情、确定/不确定进度条、步骤列表（等待 / 进行中 / 完成 / 跳过 / 失败）、终态结果卡与来源给定的主按钮及「返回」；不含文件夹来源分支。
- `ExpressiveComposition`：把 `AppRoute.ImportProgress` 注册到 `DestinationRegistry`；默认创建入口追加 `folder` 贡献（「从文件夹创建本地歌单」，图标 `FolderOpen`），处理器调用 `controller.startImportFlow(ImportFlowIds.FOLDER_PLAYLIST)`；`LibraryScreen` 与创建弹窗未修改。
- `FakeMusicPorts`：`FakeMusicState.importFlow` 可替换（默认完成一次示例导入），端口动态转发该实现，便于控制器与界面测试。

### 28.2 宿主 SAF 持久授权、目录选择与流程编排（androidApp）
- `SafFolderPermissionStore`：`takePersistableRead(Uri)` 只申请 `FLAG_GRANT_READ_URI_PERMISSION` 并核对系统 `persistedUriPermissions`；`hasPersistedRead(treeUri)` 先用 `SafTreeUris.isTreeUri` 校验再核对持久只读授权；`release(treeUri)` 释放授权。不申请 `MANAGE_EXTERNAL_STORAGE`。
- `ExpressiveActivity`：注册 `ActivityResultContracts.OpenDocumentTree`；选择成功后调用 `takePersistableRead`，以 `FolderPickResult.Picked / Cancelled / PermissionDenied / Failed` 返回；通过 `folderPicker` 注入 `LegacyMusicAdapter`。
- `FolderPlaylistImportFlow`：实现 `ImportFlowPort`；先推送「扫描文件 / 读取标签 / 联网适配」三步描述；校验持久授权后调用 `FolderPlaylistScanner`（SAF 读取 + 标签读取），在进度回调里更新前两步状态与数量；零音频返回 `Empty` +「重新选择文件夹」；扫描或创建失败返回 `Failed` +「重试」；成功后用 `SafTreeDisplayName` 推导歌单名和 `folderPlaylistMetadata`（treeUri / 时间 / total / added / removed / skipped / status=ok）创建 `origin = folder` 本地歌单并返回歌单 id。`联网适配` 步骤本批为 `Pending` 占位，下一批接入。
- `SafTreeDisplayName`：纯逻辑解码 SAF treeId，取路径最后一段作为歌单名（根 `primary:` →「内部存储」，异常回退「文件夹歌单」）。
- `LegacyMusicAdapter`：构造函数新增 `folderPicker`（默认返回不支持），`ports.imports = folderImportFlow`。

### 28.3 测试与验证
- `ImportFlowControllerTest`（5 项，expressive-ui）：完成态步骤 / 结果 / 歌单 id；空结果保留动作并重试重启；取消后忽略迟到更新；完成后主按钮清理路由；返回取消并清理。
- `PlaylistManagementRobolectricTest.folderCreationEntryRunsImportFlowAndShowsGenericProgressScreen`（1 项）：从「新建 / 添加」点击文件夹入口进入通用进度页，显示步骤与完成结果并返回音乐库。
- `SafTreeDisplayNameTest`（2 项）与 `FolderPlaylistImportFlowTest`（5 项）：完成创建元数据与步骤、空文件夹不创建、缺持久授权不扫描、取消 / 扫描失败、未知流程 / 创建失败。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest` **126 项**（批次 3 后 120 → +6）；`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest` **235 项**（批次 3 后 228 → +7）全通过。仅单测，未构建 APK / 真机验证。

### 28.4 自查评审与下一批
- 扩展性：共享页无文件夹来源分支；创建入口、步骤与结果均由注册表与流程描述提供，后续链接导入可复用 `ImportFlowPort` 与 `ImportProgressScreen`。
- 局限：联网适配步骤仅占位；授权仅覆盖首次创建，重扫 / 重新授权 / 歌单动作与 SAF 播放链路尚未实现；真机持久授权需在 `e91fb0f` 上验证。
- 下一批：歌单详情通过 `PlaylistActionRegistry` 增加「重新扫描 / 联网适配 / 重新授权」（来源能力驱动），重扫复用 `FolderRescanMergePlanner` 与 `replaceLocalPlaylistTracks`，并落盘扫描统计与授权失效状态；随后接入 SAF 播放与在线适配。
## 29. 任务 2 批次 5：来源能力驱动的歌单动作与文件夹重扫 / 重新授权（2026-12-25）

### 29.1 来源能力与歌单动作（expressive-ui）
- 新增 `registry/PlaylistCapabilityIds.kt`：`RESCAN`、`REAUTHORIZE`、`ADAPT_METADATA` 三个能力标识，动作贡献者只按能力显隐，不读取来源枚举。
- `PlaylistUi` 新增 `capabilities: Set<String> = emptySet()`，`PlaylistUi.toPlaylistActionTarget()` 透传到 `PlaylistActionTarget.capabilities`；`folder/FolderPlaylistCapabilities.fromMetadata(metadata)` 在元数据含文件树 URI 时声明三项能力，宿主 `LegacyMusicMapping` 与 `FakeMusicPorts` 均通过它填充。
- `ExpressiveComposition.registerDefaultPlaylistActions`：`RESCAN` 能力 → 「重新扫描」（`Refresh`，`folder-rescan` 处理器调用 `startImportFlow(FOLDER_RESCAN, {playlistId})`）；`REAUTHORIZE` 能力 → 「重新授权」（`FolderOpen`，`folder-reauthorize` 处理器调用 `startImportFlow(FOLDER_REAUTH, {playlistId})`）；共享界面无 `origin == folder` 分支。`ADAPT_METADATA` 已声明能力，动作与真实适配引擎在下一批一起接入，避免出现不可用占位按钮。
- 通用导入端口升级：`ImportFlowRequest(flowId, arguments)` 取代裸 `flowId` 参数，`ImportFlowIds` 新增 `FOLDER_RESCAN` / `FOLDER_REAUTH`，`ImportFlowArguments.PLAYLIST_ID` 约定歌单参数；`ImportFlowResult` 新增 `actionFlowId` / `actionArguments`，权限失败可由重扫直接转向重新授权流程。
- `AppController`：`AppRoute.ImportProgress(flowId, arguments)` 与 `ImportProgressScreenState` 保存参数；`startImportFlow(flowId, arguments)` 透传请求，完成态写回动作字段；`performImportAction()` 优先按 `actionFlowId` 与 `actionArguments` 恢复，否则按当前流程与参数重试；取消 / 返回清理逻辑保持不变。
- `ImportProgressScreen`：顶栏标题跟随来源推送的 `title`，结果标题改为中性文案（已完成 / 没有找到音频 / 需要重新授权 / 操作未完成 / 已取消），供导入、重扫、重新授权复用。

### 29.2 重扫与重新授权流程（androidApp）
- 新增 `FolderPlaylistMaintenanceFlow`（实现 `ImportFlowPort`）：
  - **重新扫描**：校验歌单、`treeUri` 与持久读取授权；缺少授权时落盘 `permissionRevoked` 并返回 `PermissionRequired`，恢复动作指向 `FOLDER_REAUTH` 并携带歌单 id。扫描通过 `FolderPlaylistScanner` 进行，步骤为「扫描文件 / 读取标签 / 联网适配（待适配占位）」。合并调用 `FolderRescanMergePlanner`：旧歌单中仍存在且位于当前持久授权树下的本地歌曲按用户顺序保留（更新为最新标签），新文件追加末尾，消失文件移除；在线歌曲等外来歌曲原位保留。落盘 `folderLastScanAt / folderScanTotal / folderScanAdded / folderScanRemoved / folderScanSkipped / folderLastScanStatus`；扫描异常落盘 `failed` 并返回可重试失败。空文件夹保留歌单（仅保留外来歌曲）并标记 `empty`，结果给出「重新选择文件夹」。
  - **重新授权**：重新调用 `OpenDocumentTree`；取消 / 拒绝授权 / 文件夹选择失败分别返回可恢复终态；选中目录通过 `SafTreeUris.isTreeUri` 与持久授权校验后扫描，成功则更新 `treeUri`、歌曲与扫描统计并释放旧目录授权（新旧不同时）；空文件夹、取消、拒绝授权或扫描异常不修改原歌单、不释放旧授权。歌单名称保持用户命名不变。
- `LegacyMusicAdapter`：抽出 `scanFolder` 共用扫描器；新增 `folderMaintenanceFlow` 与 `importsPort` 组合端口，按 `flowId` 分发到 `FolderPlaylistImportFlow` 或 `FolderPlaylistMaintenanceFlow`，未知流程返回不支持。
- 授权失效对账：`localPlaylists()` 通过 `reconcileFolderPermission` 核对系统当前持久授权，授权被撤销时落盘 `permissionRevoked`，重新授予后恢复 `ok`（状态未变化时不写盘）；`localPlaylistTracks()` 在持久授权缺失时返回提示「文件夹授权已失效，歌曲暂时不可用；请在歌单菜单中点击『重新授权』」。

### 29.3 测试与验证
- `ImportFlowControllerTest` 新增 `permissionResultCanRedirectRecoveryActionToAnotherFlowWithArguments`，并把请求 / 重试断言迁移到 `ImportFlowRequest` 语义。
- `FolderPlaylistCapabilitiesTest`（2 项）：含 `treeUri` 声明三项能力，空 / 空白元数据无能力。
- `PlaylistManagementRobolectricTest.folderPlaylistMenuShowsCapabilityActionsAndStartsRescanFlowWithArguments`（1 项）：带文件夹元数据的本地歌单在详情菜单出现「重新扫描」「重新授权」，点击「重新扫描」进入通用进度页并透传 `FOLDER_RESCAN` 与歌单 id。
- 宿主 `FolderPlaylistMaintenanceFlowTest`（7 项）：重扫保留顺序 / 追加 / 移除 / 外来歌曲保留 / 统计落盘；授权失效标记并转向重新授权；空重扫移除受管歌曲并保留外来歌曲；扫描失败落盘 `failed`；重新授权新目录更新 `treeUri` / 歌曲统计并释放旧授权；取消、拒绝与空目录不改歌单；缺参 / 歌单不存在 / 未知流程提示。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest` **130 项**（批次 4 后 126 → +4）；`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest` **242 项**（批次 4 后 235 → +7）全通过。仅单测，未构建 APK / 真机验证。

### 29.4 自查评审与下一批
- 扩展性：歌单动作由能力集合驱动，来源映射只声明能力；进度页完全由流程描述渲染；恢复动作支持跨流程跳转且参数由来源携带。
- 局限：重新扫描与重新授权后的「联网适配」步骤仍为占位；SAF 播放链路未接入，因此授权缺失时歌曲虽列在歌单中但还不能被 ExoPlayer 跳过；真机持久授权、目录选择与重扫待 `e91fb0f` 验证。
- 下一批：接入联网适配——抽取 `TrackMetadataMatcher` 与 `MetadataSourceRegistry`（先接网易云），以「文档 URI + size + lastModified」指纹缓存匹配结果，后台低并发批量适配并支持取消，只在高度可信时更新显示信息且保持 `platform=Local` / `sourceId` 不变，歌单详情与列表展示「适配中 / 已适配 / 部分未匹配」状态，并注册「联网适配」动作。
## 30. 任务 2 批次 6：联网歌曲信息适配（2026-12-25）

### 30.1 共享匹配器、来源注册表与指纹缓存
- expressive-ui `port/FolderPlaylistMeta.kt`：新增 `KEY_TRACK_STAMPS`、`KEY_ADAPT_STATUS`、`KEY_ADAPT_TOTAL`、`KEY_ADAPT_MATCHED`、`KEY_ADAPT_UPDATED_AT` 与状态常量 `ADAPT_PENDING / ADAPT_RUNNING / ADAPT_COMPLETED / ADAPT_PARTIAL / ADAPT_UNMATCHED / ADAPT_FAILED`；`adaptStatusLabel()` 返回「待适配 / 适配中 / 已适配 / 部分未匹配 / 未匹配 / 适配失败」，`withAdaptStatus()` 在歌单列表与详情副标题追加状态；`ImportFlowIds` 新增 `FOLDER_ADAPT`。
- expressive-ui `ExpressiveComposition`：`ADAPT_METADATA` 能力注册「联网适配」动作（`folder-adapt`，图标 `Search`，优先级 7），处理器调用 `startImportFlow(FOLDER_ADAPT, {playlistId})`；共享界面仍只按能力显隐，无来源分支。
- 宿主 `TrackMetadataMatching.kt`：抽出共享 `TrackMetadataMatcher`，候选来自 `MetadataSourceRegistry`（`MetadataSource` 接口 + `NeteaseMetadataSource` 适配现有 `bridge.search`，后续 QQ / 酷狗按同一接口注册）；评分标题 60 / 歌手 30 / 时长 25；Live / Remix / 伴奏 / 现场 / 翻唱等版本标记不一致或时长差 > 20 秒直接拒配；单个来源失败继续聚合，全部失败才抛错。`LocalTrackMatcher` 保留既有在线封面匹配 API，评分与候选选择委托共享实现，旧测试保持通过。
- `TrackFileFingerprint.of(documentUri, sizeBytes, lastModifiedMs)` 生成 SHA-256 指纹；`AdaptationMatchCache` 基于既有 `OnlineMatchStorage` 持久化匹配结果（长期）与未匹配负缓存（10 分钟 TTL，过期后视为未命中）；`TrackFileStamps` 以 JSON 对象保存歌单内每个文档 URI 的 `lastModified`。

### 30.2 适配引擎与手动流程（androidApp）
- 新增 `FolderPlaylistAdapter`：只处理当前持久授权树下的 `platform = Local` 受管歌曲，外来/在线歌曲原位保留；按指纹命中缓存直接复用，文件变化（URI / size / lastModified）自动重新匹配；低并发 2（`Semaphore`）；单曲匹配异常最多尝试 2 次（默认间隔 400ms），最终仍未匹配时返回原歌曲且不写负缓存；仅当得分 ≥ `ACCEPT_SCORE`（60）才更新歌名 / 歌手 / 专辑 / 封面，强制保留原 `id`、`platform = Local` 与文档 `sourceId`，不复制在线 id，绝不切换在线播放。运行前写入「适配中」元数据；结束后落盘 `adapted`（全部匹配或空）/ `partial`（部分匹配）/ `unmatched`（全未匹配）与总数 / 匹配数 / 更新时间并调用 `replacePlaylist` 写回；保存失败回写 `failed` 且返回 `saved = false`；协程取消时在 `NonCancellable` 中恢复 `pending` 后重抛。
- 新增 `FolderPlaylistAdaptationFlow`（实现 `ImportFlowPort`，仅响应 `FOLDER_ADAPT`）：步骤为「准备本地曲目 / 联网匹配歌曲信息 / 写回歌单」，进度回调更新已完成数与匹配数；手动触发使用 `forceFreshMisses = true` 忽略未匹配负缓存重试；无受管歌曲给出「歌单里没有需要联网适配的文件夹歌曲」；歌单缺失、缺目录信息、加载异常、保存失败均返回可读失败结果与「重试」动作。

### 30.3 宿主接线与自动后台适配（androidApp）
- 新建歌单、重新扫描、重新授权开始落盘 `folderTrackStamps` 与初始 `pending / total / matched=0`（`FolderPlaylistImportFlow` 与 `FolderPlaylistMaintenanceFlow` 统一写入）。
- `LegacyMusicAdapter`：抽出共享 `onlineMatchStorage`；新增 `metadataSourceRegistry`、`trackMetadataMatcher`、`adaptationMatchCache`、`folderPlaylistAdapter` 与 `folderAdaptationFlow`；`importsPort` 分发 `FOLDER_ADAPT`，并在创建 / 重扫 / 重新授权 `Completed` 且有歌单 id 时后台入队适配（手动适配完成后不重复触发）。`enqueueFolderAdaptation` 校验持久授权与受管歌曲后后台执行，`adaptingPlaylists` 并发集合防止重复入队并覆盖手动流程进行中的去重；异常吞掉但保留协程取消。
- `localPlaylists()`：对未适配 / 待适配 / 适配中 / 失败的文件夹歌单（排除授权失效与空目录）在持久授权有效且存在受管歌曲时自动入队，以支持重启后续跑；对已不在适配集合中的 `adapting` 状态先对账回 `pending`，避免进程中断后永久卡在进行中；已适配 / 部分未匹配 / 未匹配不会自动重试。

### 30.4 测试与验证
- expressive-ui 新增 `FolderPlaylistMetaAdaptationTest`（3 项）覆盖全部状态标签、空总数 / 缺状态 / 未知状态返回 null、副标题拼接；`PlaylistManagementRobolectricTest` 新增 `folderPlaylistMenuStartsAdaptMetadataFlowWithPlaylistId`（1 项）并扩展现有文件夹菜单用例断言「联网适配」可见，点击后进入通用进度页并透传 `FOLDER_ADAPT` 与歌单 id。
- 宿主新增 `TrackMetadataMatchingTest`（6 项：评分与版本 / 时长冲突拒配、来源聚合与单源 / 全失败、共享匹配器选优与不可匹配标题、指纹变化与缓存持久化 / 负缓存过期、stamps 编解码、网易云来源转换）；`FolderPlaylistAdapterTest`（6 项：仅适配受管歌曲并保留本地身份与外来歌曲、负缓存短路 / 手动强刷 / 文件变化重查、匹配异常重试 2 次不写负缓存、保存失败回写 `failed`、缺 treeUri、取消恢复 `pending`）；`FolderPlaylistAdaptationFlowTest`（4 项：步骤 / 进度 / 部分匹配消息、全部匹配消息、无受管歌曲、非法请求 / 加载异常 / 保存失败）。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest` **134 项**（批次 5 后 130 → +4）；`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest` **258 项**（批次 5 后 242 → +16）全通过。仅单测，未构建 APK / 真机验证。

### 30.5 自查评审与下一批
- 扩展性：元数据来源通过 `MetadataSource` 注册表接入，后续增加 QQ / 酷狗只需实现来源接口；歌单动作仍由能力集合驱动；手动与自动适配共用同一 `FolderPlaylistAdapter` 与持久缓存。
- 局限：当前仅接入网易云来源；重启后不会自动重试「未匹配」（保留负缓存 10 分钟，可由用户手动「联网适配」重试）；授权被撤销或空目录时无需适配；SAF 播放链路（`SharedMusic` / `LocalLibraryRepository`）仍未接入，真机 `e91fb0f` 上的持久授权、重扫、后台适配与播放验证留到任务 2 收尾批次。
- 下一批：接入 SAF 播放链路——`SharedMusic.canPlayLocal` / `uriFor` 与 `LocalLibraryRepository.playbackUri` 使用持久授权校验文档 URI，ExoPlayer 遇到不可用文件给出提示并自动跳过到下一首，随后进行任务 2 真机验收与 APK 重构建。

## 31. 任务 2 批次 7：SAF 播放链路与不可用文件自动跳过（2026-12-25）

### 31.1 SAF 文档授权校验与「文件不可用」行内状态（expressive-ui）
- `SafTreeUris`：新增 `isDocumentUnderAnyTree(documentUri, treeUris)`——文档 URI 必须属于当前持久授权集合中的某一棵标准 tree URI，集合内的普通文档 URI、`file://` 或非法串都会被忽略；同时收紧 `isTreeUri`，只有 `content://authority/tree/<treeId>`（恰两段路径）才算树 URI，带 `/document/...` 的文档 URI 不再被误判为树（`treeDocumentId` 保持可同时解析两类 URI，兼容既有调用）。
- `TrackUi` 新增 `unavailable: Boolean = false`（数据驱动，不按来源分支）；`TrackRow` 副标题在 `unavailable` 时把「文件不可用」放在最前（`文件不可用 · 歌手 · 专辑`），避免超长歌手 / 专辑被单行省略挤掉，纯文本线索不依赖颜色。
- 新增 `TrackRowUnavailableRobolectricTest`（2 项）：不可用行显示「文件不可用」前缀；正常行不出现该提示。`SafTreeUrisTest` 扩展至 3 项（多树归属、普通文档 / 非法条目不当授权树、`isTreeUri(document)` 为 false）。

### 31.2 宿主 SAF 播放链路与自动跳过（androidApp）
- 新增纯逻辑 `LocalPlaybackPolicy`：`canPlay(value, mediaStoreAuthority, persistedReadTrees, isIndexedDownload)`——`content://` 只接受 MediaStore authority 或持久授权树下属于任一 tree 的 SAF 文档，其它任意 `content://`（含非树文档 URI、其它 authority）拒绝；`file://` 只接受旧下载索引；`unreadableLocalDocuments(songs, isReadable)` 只挑出 `Local` 且 `SafTreeUris.isDocumentUri` 的 sourceId 去重后探测，返回不可读集合。
- `SharedMusic.canPlayLocal` 改用 `LocalPlaybackPolicy` 并实时读取 `resolver.persistedUriPermissions` 的只读树 URI（不缓存）；`SharedMusic.uriFor` 的本地分支同时要求 `canPlayLocal(sourceId)` 与 `isReadable`（`openAssetFileDescriptor(..., "r")` 可读且非空），`LocalLibraryRepository.playbackUri` 继续复用两者，MediaStore / 旧下载 `file://` / 已下载流媒体分支行为不变。`isReadable` 额外捕获 `UnsupportedOperationException`。
- `SafFolderPermissionStore.isDocumentReadable(documentUri)`：文档属于当前持久授权树且可打开读取才为 true，供歌单详情逐行探测（IO 线程执行）。`LegacyMusicAdapter.localPlaylistTracks` 用 `LocalPlaybackPolicy.unreadableLocalDocuments` + `isDocumentReadable` 在 `Dispatchers.IO` 计算不可读集合，给对应本地曲目 `copy(unavailable = true)`；在线 / MediaStore / 已下载歌曲不探测。
- 自动跳过：新增 `LocalPlaybackMessages` 与 `LocalUnavailableSkipTracker`（纯逻辑，按歌曲 id 记录同一轮跳过里已失败的歌曲；仍有未失败队列歌曲才继续，重复命中或全部失败即停）。`PlaybackStarter` 本地取 URI 失败时提示文案改为 `文件不可用，请重新扫描或重新授权`。
- `MusicBridgeImpl`：新增 `localUnavailableSkips`；本地歌曲取 URI 失败（`PlaybackStarter.onPlaybackUnavailable` 且当前歌曲 `platform == Local`）或 ExoPlayer 起播 / 播放中出错（`MusicRuntime` 的 `onError` 改走新增的 `MusicBridgeImpl.onPlayerError`，本地歌曲按文件不可用处理、其它平台保持原「播放失败」提示）时：未跳过前提示「《歌名》文件不可用，已自动跳过」并内部调用 `queueNavigator.next()`（不重置防循环记录）；再次失败 / 队列无未尝试歌曲 / 跳转未生效（如顺序播放最后一首）则停下并提示「文件不可用，请重新扫描或重新授权」。用户在 `play` / `playFrom` / `next` / `previous` / `playQueueIndex` 手动选歌切歌、成功起播（`onPlayerPlayingChanged(true)`）时重置记录；`resumeRetry` 对本地歌曲改为重走 `start(song)`（重新校验 + 自动跳过），不再误走在线取流。通知栏 / 队列 / 切歌 / 媒体会话恢复共用 `MusicPlayer` 中同一 ExoPlayer MediaItem（本地 URI 由 `SharedMusic.uriFor` 统一给出）。

### 31.3 测试与验证
- expressive-ui：`SafTreeUrisTest` +1（3 项）、新增 `TrackRowUnavailableRobolectricTest`（2 项）。
- androidApp：新增 `LocalPlaybackPolicyTest`（3 项：content URI 只放行 MediaStore 与授权 SAF 文档、file scheme 需旧索引且其他 scheme 拒绝、不可读探测只覆盖本地 SAF 歌曲并去重）、`LocalPlaybackRecoveryTest`（6 项：有未尝试歌曲才跳过、单曲 / 空队列立即停止、同一轮重复命中停止、重复队列 id 不误判、reset 重开一轮、提示文案）。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest` **137 项**（批次 6 后 134 → +3）；`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest` **267 项**（批次 6 后 258 → +9）全通过。仅单测；本机 `adb devices` 当前无连接设备，未构建 APK / 真机验证。

### 31.4 自查评审与下一批
- 扩展性：不可用是 `TrackUi` 的数据状态，`TrackRow` 无来源分支；本地 URI 规则集中在 `LocalPlaybackPolicy`，`SharedMusic` 与歌单行探测复用同一规则；自动跳过防循环为纯逻辑可单测。
- 局限：行级不可读探测对 SAF 文档逐个 `openAssetFileDescriptor`（仅在打开歌单详情时于 IO 线程执行，超大歌单会有相应耗时）；自动跳过的「是否前进」依赖 `st.currentSong` / `queueIndex` 的同步变化，顺序播放到最后一首或队列仅一首时只提示不循环；`isTreeUri` 收紧后仅影响把带 `/document/...` 的 URI 当树 URI 的旧（错误）用法，既有合法 tree URI 调用不受影响。
- 下一批：任务 2 真机验收与 APK 重构建（实际使用 PLK110，序列号 `3B15AV00WL600000`）——覆盖多级子目录递归、取消 / 无权限 / 空目录 / 损坏文件结果、强杀重启后直接播放、撤销授权后「文件不可用」行显示与播放全部自动跳过、重新授权入口、适配后显示信息与重启保留；通过后按发布流程重构建并更新留痕，详见第 32 节。

## 32. 任务 2 真机验收、缺陷修复与 1.4.0-pre.6-expressive Release（2026-12-25）

### 32.1 真机验收（PLK110，序列号 `3B15AV00WL600000`）
- 设备：`3B15AV00WL600000`（PLK110，Android 17 / API 37，1080×2354，density 480），Debug 包验收后再覆盖安装 Release 包；未使用此前文档中的 `e91fb0f`。
- 测试素材：在 `/sdcard/Music/ASMusicAccept` 建立多级目录，从用户既有 `/sdcard/Music/ASMusic` 拷贝 4 首真实 MP3（ID3 无标题 / 歌手，走文件名解析），按 `TrackFileNameParser` 约定 `歌手 - 歌名` 重命名为根级 `ReoNa - Amore.mp3`、`一级/子目录A/YOASOBI - 勇者.mp3`、`一级/子目录A/再下一级/星野源 - 喜劇.mp3`、`一级/子目录B/milet - Anytime Anywhere.mp3`；另放非音频 `一级/说明.txt`、`空目录/readme.txt` 与 8192 B 随机字节的 `损坏/未知歌手 - 坏文件.mp3`。
- 选择器与扫描：
  - 系统目录选择器取消 → 流程页「已取消选择文件夹，未创建歌单」+ 重新选择 / 返回。
  - 选 `空目录` → 「没有找到音频…已跳过 1 项非音频或不可读内容」。
  - 选 `ASMusicAccept` → 递归发现 5/5 首音频、跳过 2 项非音频；「已读取 5 首，1 首回退文件名信息」；创建歌单 `ASMusicAccept`，`files/user_data/local_playlists.json` 顶层 `{"v":[...]}`，`meta.folderTreeUri`、`folderLastScanStatus=ok`、适配统计与 `platform=Local`、`sourceId` 为授权树内 SAF 文档 URI。
- 重扫：重命名文件后「重新扫描」结果「保留 0 首，新增 5 首，移除 5 首；已跳过 2 项」，歌曲 URI / 元数据更新。
- 联网适配（创建后自动与手动各一次）：均 **2/5 匹配**（`Amore`→ReoNa/Amore、`勇者`→YOASOBI/勇者，写入专辑与网易云封面）；`喜劇`/星野源、`Anytime Anywhere`/milet、坏文件/未知歌手未匹配并保留本地信息；状态「5 首歌曲 · 部分未匹配」，强杀重启后保留。
- SAF 播放（MediaSession 验证 `state=PLAYING`、position 递增、metadata 正确）：`Amore`、`勇者`、`Anytime Anywhere`、`喜劇` 均可由 ExoPlayer 播放，上一首 / 下一首 / 播放全部正常；损坏文件触发 ExoPlayer 错误后自动跳到下一首（列尾回环 `Amore`），修复 A 后显示 Snackbar「《坏文件》文件不可用，已自动跳过」。
- 强杀重启（`am force-stop`）：歌单卡片 / 详情、适配信息与封面保留；无需重选目录；修复 B 后冷启动直接点恢复的当前曲目或其它曲目均可起播。
- 文件移出授权树（单文件 `喜劇` 及整目录隐藏）：行副标题前缀「文件不可用 · …」；播放全部自动跳过，全部不可用时停止（MediaSession `state=NONE`）并显示 Snackbar「文件不可用，请重新扫描或重新授权」。
- 授权失效与重新授权：adb 无直接撤销系统 SAF 持久授权的命令且 `run-as` 无法读取 `/sdcard`，通过改写 `local_playlists.json` 的 `folderTreeUri` 为不存在的 `tree/primary%3AMusic%2FASMusicMissing` 模拟撤销——详情页显示横幅「文件夹授权已失效，歌曲暂时不可用；请在歌单菜单中点击「重新授权」」，落盘 `folderLastScanStatus=permissionRevoked`（此时行未标不可用是系统仍持有真实授权导致的模拟残留）；随后经「歌单管理 → 重新授权 →」系统选择器重选 `ASMusicAccept`，结果「已更新文件夹授权《ASMusicAccept》：保留 5 首，新增 0 首，移除 0 首；已跳过 2 项」，`meta` 恢复真实 `treeUri`、`folderLastScanStatus=ok`、`folderAdaptStatus=partial`，横幅消失且播放恢复。
- 歌单管理与清理：重命名为 `ASMusicAccept2` 成功落盘并显示 Snackbar「已重命名为《ASMusicAccept2》」；删除歌单成功（JSON 变空数组、Snackbar「已删除歌单《ASMusicAccept2》」）；已删除设备测试目录 `/sdcard/Music/ASMusicAccept`，用户原有 `/sdcard/Music/ASMusic` 20 个文件未改动。

### 32.2 真机验收发现并修复的缺陷
- 修复 A（宿主 toast 未显示在 Expressive Snackbar）：`MusicBridgeImpl.showToast` 仅写 `MusicState.toast`，Expressive UI 未消费。`MusicPorts` 新增 `messages: Flow<String> = emptyFlow()`；`ExpressiveApp` 以 `LaunchedEffect(ports)` 收集并调用 `controller.showMessage(it)`；`LegacyMusicAdapter` 用 `MutableSharedFlow<String>` 配合 `snapshotFlow { state.toast }`（读到后清空）接入；新增 Robolectric 测试 `ExpressiveAppRobolectricTest.hostMessageFromPortsShowsSnackbar`。真机复测坏文件跳过与全部不可用 Snackbar 可见。
- 修复 B（冷启动恢复的当前曲目无法起播）：`MusicBridgeImpl.playFrom` 在 `QueueEntryPolicy.shouldResumeInsteadOfRestart` 分支原先直接 `player.toggle()`；进程重启后 `MusicPlayer` 尚无 media item，`player.play()` 空转。改为 `if (!st.playing) toggle()`，走 `PlaybackToggleHandler` 的 `start(song)` 重起播链路与 pendingSeek。真机验证冷启动后点恢复曲目可播、点坏文件自动跳到 `Amore` 并提示跳过、点 `喜劇` 正常播放、全部不可用时停止并提示重新扫描 / 重新授权。
- 说明：真实系统选择器返回 `PermissionDenied` 未能在真机 UI 触发，由既有单测覆盖；真实系统层 SAF 授权撤销未通过 adb 触发，采用元数据模拟撤销 + 真实重新授权流程验证。

### 32.3 版本、验证与 Release 产物
- 版本号：`androidApp/build.gradle.kts` `versionCode` 86 → 87，`versionName` `1.4.0-pre.5-expressive` → `1.4.0-pre.6-expressive`（任务 1–2 全部改动均在 pre.5 之后，故升为 pre.6）；`README.md` 同步。
- 最终门禁（修复 B 后）：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest` **138 项**（+1）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest` **267 项** 全通过（0 失败）。
- Release 构建：`:androidApp:assembleRelease` 成功，`lintVitalRelease` 0 errors / 0 warnings；unsigned 23,978,361 B 经 `zipalign -p 4` 对齐后用 Android 调试证书（别名 `androiddebugkey`，SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa`）签名，产物 `dist/ASMusic-1.4.0-pre.6-expressive-arm64.apk` 23,993,008 B、SHA-256 `96cb635b1e695c1536cd9440af4a9c97bc69582be06cffe010162d73501046c7`，包名 `com.asmusic.app.expressive`、versionCode 87 / `1.4.0-pre.6-expressive`，仅 `arm64-v8a`（6 个 so：`libandroidx.graphics.path`、`libc++_shared`、`libdatastore_shared_counter`、`libnode`、`libnode_exec`、`libquickjs`）。
- Release 真机覆盖安装（`3B15AV00WL600000`）：`adb install -r` 保留数据成功；`dumpsys package` 确认 `versionCode=87`、`versionName=1.4.0-pre.6-expressive`；冷启动进入首页、用户数据正常、logcat 无 `FATAL EXCEPTION`；在 Release 包上旧测试队列残留触发「文件不可用，请重新扫描或重新授权」Snackbar（确认本地不可用提示在 R8 包生效），随后播放每日精选 MediaSession `PLAYING`、暂停后 `PAUSED`，播放队列已替换为正常在线歌单。
- 附件与留痕：`dist/` 更新 `ASMusic-1.4.0-pre.6-expressive-arm64.apk`、`.apk.idsig`、`ASMusic-1.4.0-pre.6-expressive-source.zip`、`RELEASE_NOTES.md`、`SHA256SUMS.txt`；`docs/ASMusic-版本留痕.md` 第 16 节；提交并带本地代理推送 `origin main` 与 tag `v1.4.0-pre.6-expressive`；已创建 GitHub pre-release `https://github.com/lwhhz/ASMusic-Expressive/releases/tag/v1.4.0-pre.6-expressive` 并上传 APK、源码快照与 `SHA256SUMS.txt` 三个附件（远端 digest 与本地一致）。

### 32.4 自查评审与下一批
- 扩展性：真机验收未改变既有扩展结构；修复 A 让宿主消息经 `MusicPorts.messages` 通用流进入 UI Snackbar，不依赖具体来源；修复 B 复用既有 `toggle()` 重起播链路，无新增分支。
- 局限：`TrackFileNameParser` 仍约定 `歌手 - 歌名`，下载文件名 `歌名 - 歌手` 会被反解析（既有取舍，后续如需可单独评估）；SAF 逐行可读探测与自动跳过仍受限于系统授权状态；系统 `PermissionDenied` 选择器结果与真实撤销授权只有单测覆盖，真机用元数据模拟替代。
- 下一批：按总计划推进 **任务 3：导入歌单分享链接，转换为本地歌单并自动匹配平台可播歌曲**（`PlaylistLinkResolverRegistry` + 扩展 `TrackMetadataMatcher` + 通用导入流程与结果页，先探测并固化网易云 / QQ / 酷狗公开歌单 fixture）。

## 33. 任务 3 歌单链接导入、真机验收与 1.4.0-pre.7-expressive Release（2026-12-25）

### 33.1 分批实现摘要
- **批次 1 链接解析层（`91f1b1f`）**：新增 `PlaylistLinkParsing.kt`（从分享文案提取首个 http(s) URL、HTTPS/域名白名单/跳转每跳校验、拒绝私网与环回、响应体上限、超时、单曲链接与空歌单识别）、`PlaylistLinkResolverRegistry` / `PlaylistLinkResolverDefaults` 与网易云（`wy`）、QQ（`tx`）、酷狗（`kg`）、Spotify、Apple Music、YouTube Music、Deezer 解析器；酷我、汽水、咪咕、Tidal、Amazon Music、SoundCloud 明确返回「暂不支持该平台链接（平台名）」；固化各平台 fixture 与 `PlaylistLinkResolversTest`（13 项）。
- **批次 2 宿主 HTTP 与解析器接线（`a3a61cf`）**：新增 `OkHttpPlaylistHttpTransport`（独立 OkHttp、手动跟随重定向、安全校验、响应体限流、超时）、`PlaylistLinkImportHost`（识别 + 解析缓存）与 `LegacyMusicAdapter.playlistLinkImportHost`；补充 `Song.toSourcePlaylistEntry()` 与 `PlaylistLinkImportHostTest`（5 项）。
- **批次 3 共享匹配引擎与批量匹配（`9babdff`）**：`TrackMetadataMatcher` 扩展 ISRC / 源 ID 精确命中、置信度与原因、版本 / 主歌手 / 时长拒配、候选优先级与缓存，`MetadataSourceRegistry` 支持 lookup；新增 `PlaylistTrackBatchMatcher`（并发 3–4、单曲超时、整单取消、按源顺序返回、重复匹配转为未匹配并标注「与第 N 首匹配到同一歌曲，已去重」）；新增 `PlaylistTrackBatchMatcherTest`（16 项）。
- **批次 4 通用 ImportScreen 与创建入口（`306c933`）**：expressive-ui 新增 `ImportFlowSpec` / `ImportFlowPort` / `InteractiveImportFlowPort` 及数据驱动 `ImportScreen`（输入实时识别与错误定位、进度可取消、结果「已匹配 / 低信度跳过 / 未匹配」三组、0 匹配禁止创建、保存 loading 与失败保留、200% 字号）；`AppController` 增加交互导入状态机；`PlaylistCreationRegistry` 注册「导入歌单链接」（id `link-import`），移除导入歌单「导入」徽标只保留「本地」标签。
- **批次 5 宿主链接导入流程与保存（`6af891c`）**：新增 `PlaylistLinkImportFlow`（同时实现 `ImportFlowPort` 与 `InteractiveImportFlowPort`）：实时识别平台与歌单标题、解析缓存 2 分钟、三步进度（解析链接 → 匹配歌曲 i/N → 完成）、结果分组与匹配原因、默认标题回退与 0 匹配返回 `Empty`；`saveImportResult` 按 `platformKey` 去重并以 `LocalPlaylistOrigin.IMPORTED` 创建歌单，写入 `ImportedPlaylistMeta` 的来源 URL、平台、歌单 id、原歌单名、导入时间、三项计数、未匹配摘要与截断标记；`NeteaseMetadataSource` 增加可注入 `detailProvider`，源 ID 直连歌曲详情不再触发搜索；`MusicBridge` / `LocalPlaylistRepository` 的带来源创建支持显式封面并回退首曲封面；新增 `PlaylistLinkImportFlowTest`（12 项）与封面相关仓库测试，修复 `MusicBridgeImpl.kt` 混合行尾下只做局部修改。
- **批次 6 重新匹配未匹配项与能力刷新（`e9b5713`、`eb4f5d8`）**：新增 `ImportedPlaylistCapabilities` 与 `PlaylistCapabilityIds.REMATCH_UNMATCHED`，导入歌单保存完整待匹配源曲目 JSON（`ImportedPlaylistMeta.KEY_PENDING_ENTRIES`，`ImportedPlaylistPendingEntries` 编解码）与 `KEY_SOURCE_PLATFORM_NAME` / `KEY_LAST_REMATCH_AT`；仅存在待匹配记录时详情页经 `PlaylistActionRegistry` 提供「重新匹配未匹配项」（`link-rematch`，priority 7），触发 `ImportFlowIds.PLAYLIST_LINK_REMATCH`（无输入阶段，直接进度）。宿主 `PlaylistLinkImportFlow.runRematchImport` 读取原歌单元数据、批量重新匹配待匹配曲目、按 `platformKey` 去重追加到原歌单末尾、保留原顺序与来源元数据、更新计数 / 摘要 / 最后重匹配时间，全部解决后移除待匹配键使能力自动消失。`LocalPlaylistDetailScreen` 的动作目标改用刷新后的本地歌单描述，确保重新匹配后菜单能力即时更新；`LegacyMusicAdapter` 路由 `PLAYLIST_LINK_REMATCH` 并避免误触发文件夹后台适配；`PlaylistManagementRobolectricTest` 新增菜单出现 / 触发 / 能力消失用例。

### 33.2 自动化验证
- 最终门禁：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（24 套件 / **158 项**，0 失败；任务 3 前 138 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（57 套件 / **318 项**，0 失败；任务 3 前 267 项）全部通过。
- 覆盖范围：URL 提取/域名/HTTPS/重定向、各平台 fixture、不支持平台与私密/失效提示、ISRC 与源 ID 精确命中、版本/主歌手/时长拒配、跨平台匹配、并发/取消/去重、进度/结果/保存 Robolectric、导入元数据与待匹配序列化、重新匹配追加/全匹配清除能力/去重/失败重试与路由；导入页无平台枚举分支，新增假解析器或假曲库源仅需注册即可参与。

### 33.3 真机验收（PLK110，序列号 `3B15AV00WL600000`）
- 设备：`3B15AV00WL600000`（PLK110，Android 17 / API 37，1080×2354，density 480），Debug 包验收后覆盖安装最终 Release 包。
- **国内直连**：粘贴 `https://music.163.com/playlist?id=5479209385`，输入阶段实时识别「已识别：网易云音乐 · 《七里香-周杰伦》」；解析匹配结果「已匹配 14 首，低信度跳过 0 首，未匹配 0 首」，14 首均为「原平台曲目 ID 一致 · 歌名完全一致」；保存为本地歌单《七里香-周杰伦》14 首，出现在「我的歌单」并显示「本地歌单，仅保存在本机」标识与封面，详情顺序与源一致。
- **国外平台**：设备网络直连 Deezer 超时；验收时临时通过桌面 `adb reverse tcp:7897 tcp:7897` 与设备全局 HTTP 代理访问，验收后已恢复设备代理与默认输入法。`https://www.deezer.com/playlist/14828181383` 实时识别「Deezer · 《Taylor Swift》」；8 首中 6 首跨平台高可信匹配（如 The Fate of Ophelia、Shake It Off、Blank Space 等，原因「跨平台高可信 · 歌名完全一致 · 歌手匹配」），2 首未匹配；保存为本地歌单《Taylor Swift》6 首并带本地标识，详情显示 6 首且重启保留。
- **不支持链接**：`https://www.kuwo.cn/playlist_detail/1` 在输入阶段即时提示「暂不支持该平台链接（酷我音乐）」，不进入解析。
- **重新匹配未匹配项**：打开《Taylor Swift》详情 → 歌单管理可见「重新匹配未匹配项」；首次点击因宿主适配器未路由新 flowId 返回「当前版本不支持此操作」，修复后 Debug 与最终 Release 均走通：进度页标题「重新匹配未匹配项」，步骤「读取歌单（待重新匹配 2 首）→ 匹配歌曲（已匹配 0 / 2 首）→ 写入歌单（无新增歌曲）」，终态提示「未匹配到新的歌曲，仍有 2 首未匹配」，可点「完成」返回详情；全部匹配后能力消失由单测 / Robolectric 覆盖。
- **已知限制**：另一 Deezer 歌单 `16110387603` 可识别解析（8 首），但曲名为英文译名（如 Nocturne 对应《夜曲》）且网易云源未返回可利用的 ISRC，结果页 8 首均未匹配并明确显示原因，0 匹配时禁止创建空歌单；跨语言译名匹配需后续版本补充别名 / 多语言检索（不在任务 3 范围内）。
- **Release 覆盖安装**：`adb install -r` 保留数据成功；`dumpsys package` 确认 `versionCode=88`、`versionName=1.4.0-pre.7-expressive`；冷启动首页正常、无 `FATAL EXCEPTION`，两个导入歌单与本地标识保留，Release 包内重新匹配流程复测通过。

### 33.4 真机验收发现并修复的缺陷
- 修复 A（重新匹配入口报「当前版本不支持此操作」）：`LegacyMusicAdapter.importsPort.runImportFlow` 仅对 `PLAYLIST_LINK_IMPORT` 直通 `PlaylistLinkImportFlow`，新 flowId `PLAYLIST_LINK_REMATCH` 落入不支持分支。改为同时路由 `PLAYLIST_LINK_REMATCH`，并在完成回调中排除该 flowId 的文件夹后台适配触发。
- 修复 B（重新匹配终态「匹配歌曲」步骤计数错误）：终态进度曾使用合并后的歌单总数显示「已匹配 6 首」（且首次修正只改了写入前更新、被写入后更新覆盖）。改为按本次待匹配曲目的实际匹配数显示「已匹配 X / N 首」；`PlaylistLinkImportFlowTest` 增加终态三步 detail 断言，Release 重构建后真机复测显示「已匹配 0 / 2 首」。

### 33.5 版本、验证与 Release 产物
- 版本号：`androidApp/build.gradle.kts` `versionCode` 87 → 88，`versionName` `1.4.0-pre.6-expressive` → `1.4.0-pre.7-expressive`；`README.md` 同步。
- 最终门禁（修复 B 后）：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest` **158 项**、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest` **318 项** 全通过（0 失败）。
- Release 构建：`:androidApp:assembleRelease` 成功（R8 压缩优化、`lintVitalRelease` 通过）；unsigned 24,038,785 B 经 `zipalign -p 4` 对齐后用 Android 调试证书（别名 `androiddebugkey`，SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa`）签名，产物 `dist/ASMusic-1.4.0-pre.7-expressive-arm64.apk` 24,054,448 B、SHA-256 `fb6265060911b85fa41129aea739dd9b1750e304a34f4ec4c738330deb6ab9f3`，包名 `com.asmusic.app.expressive`、仅 `arm64-v8a`。
- 附件与留痕：`dist/` 新增 `ASMusic-1.4.0-pre.7-expressive-arm64.apk`、`.apk.idsig`、`ASMusic-1.4.0-pre.7-expressive-source.zip`、更新 `RELEASE_NOTES.md` 与 `SHA256SUMS.txt`（pre.6 产物保留）；`docs/ASMusic-版本留痕.md` 第 17 节；提交并带本地代理推送 `origin main` 与 tag `v1.4.0-pre.7-expressive`；创建 GitHub pre-release 并上传 APK、源码快照与 `SHA256SUMS.txt`。

### 33.6 自查评审与下一批
- 扩展性：平台识别与解析全部经 `PlaylistLinkResolverRegistry`，匹配源经 `MetadataSourceRegistry`，导入界面由 `ImportFlowSpec` 与能力 / 注册表驱动，无平台枚举分支；重新匹配以 `ImportedPlaylistMeta` 待匹配记录 + 能力贡献者挂到详情菜单，不改页面中央路由。
- 局限：跨语言译名歌单依赖歌名/歌手文本，英文译名且无可用 ISRC 时可能全部未匹配（结果页明确展示且不创建空歌单）；国外平台解析与直连可用性受设备网络影响，本次 Deezer 验收通过宿主代理访问；默认匹配源仍只有网易云，QQ / 酷狗待任务 4 修复登录态与搜索后自动纳入。
- 下一批：按总计划进入 **任务 4：多平台功能补全与修复（QQ 音乐 / 酷狗音乐）**，先做 4.4.0 真机接口探测再接入登录态、搜索、详情与播放；任务 3 的跨平台匹配能力将随 `MetadataSourceRegistry` 自动增强。

## 34. 任务 4 进行中：4.4.0 真机接口探测与体验修复（2026-12-25）

### 34.1 4.4.0 真机接口探测（只探测，不改业务）
- 完整记录见 [`docs/ASMusic-任务4-多平台探测.md`](ASMusic-任务4-多平台探测.md)（PLK110 / Android 17 真机、真实 QQ 与酷狗登录数据）。
- QQ 结论：`/asmusic/user` 显示 cookie 已由 `/asmusic/restore` 正确同步；旧搜索 `/getSearchByKey`（`client_search_cp`）已失效（HTTP 500）；替代接口 `musicu.fcg` `DoSearchForQQMusicMobile` 需登录态（匿名 `req.code=2001`，带 cookie 或 `comm.qq/authst/tmeLoginType` 后 `req.code=0`），结果路径 `req.data.body.item_song[]`，含 `mid/name/singer[]/album{mid,name}/file.media_mid/file.size_*`；`/getMusicPlay` 必须传 `mediaId=file.media_mid`（否则文件名不匹配 `result=104003`），免费歌 128k/m4a 成功、付费歌与 320/无损返回 104003（账号非 VIP）；把 `http://` 升 `https://` 后 `aqqmusic.tc.qq.com` 可 206 播放，`y.qq.com`/`y.gtimg.cn` 均可达。
- 酷狗结论：`/search` 免登录可用（`FileHash/HQFileHash/SQFileHash/ResFileHash`、`SingerId`、`AlbumID`、`Image` http 模板）；`/register/dev` 免登录返回 24 位 `dfid`；`/song/url` 不带 dfid 返回 `errcode=20028 / fail_process=["pkg"]`，带 `cookie=dfid=...` 后免费歌 128k 返回 `status=1` + `url/backupUrl`（升 https 可播），付费歌/320/无损返回 `status=2 / fail_process=["pkg","buy"]` 且无试听直链；详情接口参数为 `id` 而非 `albumid/authorid`；`cookie_kg` 为 Keystore 加密，登录态 `/song/url` 待 4.4.1 注入后在 4.4.3 复核。

### 34.2 顺手修复两项体验问题
- **导入歌单链接页键盘遮挡**（`ImportScreen.kt`）：输入阶段与结果阶段 `LazyColumn` 重复套了 `.imePadding()`；应用壳层已通过 `expressiveSafeDrawingPadding()` 统一消费 `systemBars | displayCutout | ime`，双倍 IME 边衬把内容区压缩到极小、聚焦输入框时整页被顶出可视区。移除两处 `.imePadding()` 后，真机键盘弹出时文本框与「解析并匹配」按钮完整可见且可滚动。
- **最近搜索标签恢复标准圆角矩形**（`SearchScreen.kt`）：按知识库 `chips` 规范把 MaterialShapes 异形 `ShapedPanel` 替换为标准 `InputChip`（`MaterialTheme` 的 8dp 圆角 `CornerSmall`、32dp 高、18dp 尾部图标、`labelLarge` 单行省略、`min width 88dp`、`InputChipDefaults.inputChipBorder` 用 `colorScheme.outline` 保证 3:1 对比度）；尾部删除按钮包在 32dp 可点区域并自动获得 48dp 触控目标。新增 Robolectric 用例 `recentSearchChipsUseRemovableStandardChips` 验证移除记录、点击标签搜索与 48dp 触控目标；真机确认标签外观为普通圆角矩形且点击标签可发起搜索。

### 34.3 验证与状态
- 自动化：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（24 套件 / **159 项**，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（57 套件 / **318 项**，0 失败）全通过；修复提交 `fix(expressive): 修复导入页键盘双倍边衬并恢复最近搜索标准标签`。
- 真机：debug 包（同 versionCode 88 / pre.7 版本名）`adb install -r` 保留数据；截图与 UI dump 确认两项修复；探测期间临时文件与 `adb forward` 已清理，未改业务代码。
- 下一批：**4.4.1 登录态修复**（酷狗 `cookie_kg` 透传到搜索/取流/详情、`/register/dev` 获取并持久化 `dfid`、登录态恢复测试；QQ restore 已验证可用，补 search comm 登录字段），随后进入 4.4.2 搜索/详情与 4.4.3 取流/音质。

## 35. 任务 4 进行中：4.4.1 登录态修复（2026-12-25）

### 35.1 改动摘要
- **QQ 搜索接入 musicu.fcg 登录字段**：`music-api-host/asmusic-host.js` 新增 `POST /asmusic/search`，在 Node 侧读取 `/asmusic/restore` 同步到 `global.userInfo` 的 cookie，解析 `qq` / `qqmusic_key`（或 `qm_keyst`）并组装 `comm.qq` / `comm.authst` / `comm.tmeLoginType`（非 `W_X_` 开头为 `2`）、随机 36 位 `QIMEI36`，`req` 为 `music.search.SearchCgiService / DoSearchForQQMusicMobile`（`searchid/search_type=0/num_per_page/page_num/highlight=1/grp=1`），并附完整 Cookie 头与 Referer/Origin；返回上游 `req`（`code/data.body.item_song[]`）。`PlatformSearch.kt` 删掉失效的 `/getSearchByKey` 调用，改 `POST /asmusic/search`：`code=2001` 抛 `PlatformSearchException("QQ 音乐搜索需要先登录，请先在账号页登录 QQ 音乐")`，其余非 0 返回 null；解析新 schema 时剥离 `<em>`，`file.media_mid` 写入 `Song.platformExtra`（其余字段：`sourceId=mid`、`albumSourceId=album.mid`、`artistSourceId=singer[0].mid`、封面 `T002R300x300M000<albummid>.jpg` HTTPS）。因缓存里的 QQ `platformExtra` 与封面字段变化，`SearchAggregator` 聚合缓存 key 前缀 `search10:` → `search11:`。
- **酷狗 dfid 注册、持久化与 cookie 透传**：`AppConfig` 新增 `kgDfid`（数据键 `kg_dfid_v1`，普通偏好）；新增 `KugouNodeAuth`（`composeCookie` 合并登录 cookie 与 dfid，`;` 分隔不带空格，适配 Node 侧 Authorization 解析不 trim key）与 `KugouNodeSession`（`ensureDfid` 持久化值优先、并发只注册一次、失败不落盘可重试、缓存后不再请求；`cookieParam` 在无 dfid 且未登录时返回 null）。`NodeReadinessChecker` 新增 `prepareKugou` 钩子，酷狗上游首次 `ready` 时调用 `ensureDfid()`（失败不阻塞就绪）；`MusicBridgeImpl` 用 `NodeHttp.get("/register/dev?_t=...")` 注入并给 `NodeSearch.kugou` 传 `Authorization` 头。`NodeSearch.kugou` 支持 cookie 参数、`NodeHttp.get` 支持自定义请求头、`NodeQrChannel.fetchKugouProfile` 改走 Authorization 头，避免 token 进入 `/user/detail?cookie=` 访问日志；`MusicApiBundle.VERSION` 5 → 6，确保宿主胶水更新后重新解压到 `music-api/6`。
- **酷狗搜索字段修正**：`Image` 模板替换 `{size}=240` 后把 `http://` 升为 `https://`；`SingerId` 为数字数组时取首个 id（原实现 `optString` 会得到 `"[77]"`）。
- **登录态 / 凭据存储测试**：`CredentialStore` 抽出可注入的 `Codec` 与 `SharedPreferences` 内部构造（生产仍用 Android Keystore AES-GCM，公开构造签名不变）；新增 7 个测试类共 44 项：`PlatformSearchTest`（QQ 新 schema / 空结果 / 缺结构、酷狗坏行与封面升 https）、`KugouNodeSessionTest`（cookie 拼接、dfid 解析、持久化复用、并发单次注册、失败重试、注册失败降级）、`NodeReadinessCheckerTest`（QQ/KG 钩子、失败不阻塞、down/missing 立即失败、重试耗尽）、`QqProfileSyncerTest`（push→fetch 顺序、资料回填与缺字段保留）、`AccountStoreTest`（账号与搜索参与标记往返、坏 JSON / 未知平台容错、网易云优先投影）、`PlatformAccountSessionTest`（确认登录 / 登出分支）、`CredentialStoreTest`（密文落盘、跨实例解密、空白/损坏清理、加密失败保留旧值、旧明文迁移及失败保留）；`SearchAggregatorTest` 同步缓存 key。

### 35.2 自动化验证
- 最终门禁：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（24 套件 / **159 项**，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（64 套件 / **362 项**，0 失败；4.4.0 时为 57 套件 / 318 项）全部通过。
- 宿主 JS `node --check` 语法通过；`androidApp` 主代码 ktlint 与编译通过（仅保留既有告警）。

### 35.3 真机验证（PLK110，序列号 `3B15AV00WL600000`，debug 同版本覆盖安装保留数据）
- **首次搜索（冷启动首次拉起 Node）**：搜索「周杰伦」，`files/music-api/` 自动生成 `6/`；logcat `NODEJS-MOBILE` 依次出现 `[OK] /register/dev?_t=...`、`[OK] /search?keywords=周杰伦&limit=20`（URL 无 cookie/token），`ASMusicTiming: multi-search wy+tx+kg 1545ms songs=46 errors=0`；页面显示「歌曲 · 46」且无平台错误条；logcat 未出现 `token=` / `userid=` / `dfid=` 泄漏。
- **dfid 持久化**：`run-as` 拉取 `files/datastore/asmusic_settings.preferences_pb` 可见 `kg_dfid_v1` = 24 位 `0QfBQR21JU780p0VNn3pnwN5`。
- **node 接口直测**：`adb forward` + 进程 environ 中 `ASMUSIC_TOKEN` 调 `POST /asmusic/search`（keyword=好不容易, limit=3）返回 `code=0`、3 条 `item_song`（含 `file.media_mid`）；调酷狗 `GET /search` 取免费歌 hash 后，带 `Authorization: dummy=1;dfid=<dfid>` 请求 `/song/url?hash=...&quality=128` 返回 `status=1`，返回地址路径含小写 dfid `df0qfbqr21ju780p0vnn3pnwn5`，证明 Node 侧按我们拼装的多键 Authorization 头解析到 dfid（无空格分号格式可用）。
- **强杀重启后恢复**：`am force-stop` 再启动并点最近搜索「indian summer」，新 Node 进程日志中不再出现 `/register/dev`（复用已持久化 dfid），仅 `[OK] /search?keywords=indian+summer&limit=20`；`multi-search wy+tx+kg 2516ms songs=52 errors=0`，页面「歌曲 · 52」；QQ 登录态由 `/asmusic/restore` 在重启后重新同步成功。
- 已清理 `adb forward` 与临时探测文件；未改动真机登录数据（未卸载 / 未清数据）。

### 35.4 自查评审与下一批
- 扩展性：QQ 搜索的登录字段全部封装在宿主路由 `asmusic-host.js`，Kotlin 侧只传 `keyword/limit`；酷狗凭据拼装集中 `KugouNodeAuth`/`KugouNodeSession`，后续 4.4.3 取流直接复用 `cookieParam`；`NodeReadinessChecker` 通过平台钩子扩展，不把平台逻辑写进探测循环。
- 局限：QQ `code=2001`（未登录）只在代码路径处理，未在真机验证（当前账号保持登录，未执行登出）；酷狗登录态 `cookie_kg`（token/userid）对 `/song/url` 320/无损/付费歌的影响仍待 4.4.3 真机复核；`/asmusic/search` 依赖当前登录 cookie，未登录时 QQ 搜索会提示先登录（不再有匿名结果）。
- 下一批：**4.4.2 官方搜索与详情**（QQ 详情接口补齐新 schema、酷狗详情改 `id` 参数、`PlatformMedia.qqSong` 兼容 `file.media_mid`、两家接入 `MetadataSourceRegistry` 供歌单导入匹配；复核 QQ `getSingerAlbum/getSingerDesc` 异常响应），随后 4.4.3 取流与音质。

## 36. 任务 4 进行中：4.4.2 官方搜索与详情补全（2026-12-25）

### 36.1 改动摘要
- **酷狗搜索与详情统一凭据**：`PlatformLogin.kt` 新增 `NodeHttpResponse` 与 `NodeHttp.getResponse`（非 2xx 也保留 JSON 体，供识别业务错误码）；`PlatformSearch.kt` 的 `kugouResults` 并发请求 `type=song|album|author`（`pagesize` 按 `limit` 分配、`page=1`），三请求均带 `Authorization` 头（由 `KugouNodeAuth` 生成，不进 URL 访问日志），分组失败降级为空列表不丢歌曲；新增 `parseKugouAlbums`（小写 `albumid/albumname/singer/img`，封面模板 `{size}->240` 并升 https）与 `parseKugouArtists`（PascalCase `AuthorId/AuthorName/Avatar|FirstFrameImage`）；`error_code/errcode=152`（含 HTTP 502 响应体）映射为 `酷狗登录已失效，请重新登录`。
- **多平台聚合合并**：`SearchAggregator.kt` 注入签名改为 `suspend (String) -> SearchResults?`，`SearchMerger.merge` 按平台顺序收集全部上游 `artists` / `albums`，以 `platform.id + ":" + sourceId` 去重且上游优先于反推结果；聚合缓存 key 前缀 `search11:` → `search12:`，避免旧缓存覆盖新分组字段。
- **QQ 详情新 schema 修复**：`PlatformMedia.kt` 的 `qqSong` 兼容 `singer` 单对象或数组（`namesOf`/`firstMidOf`）、`artistSourceId` 取 `singer.mid`、取流 mediaId 优先 `file.media_mid` 再 `strMediaMid` / `songid`；专辑详情兼容顶层 `singername`、`albummid` 与 `singer` 单对象；`getSingerAlbum` 改为 `page=0`（上游 `begin=+page`，传 1 会漏首张）并兼容 `albumCount` 取 `total`；`getSingerDesc` 先解析 JSON `response` 再提取 `<desc><![CDATA[...]]></desc>`，保留换行；`qqSong` 剥离 `<em>` 并做空字段兜底。
- **酷狗详情修复**：`PlatformMedia.album/artist` 新增 `kugouCookie/qqBase/kgBase` 参数，酷狗 5 个详情请求（`album/detail`、`album/songs`、`artist/detail`、`artist/audios`、`artist/albums`）统一带 `Authorization` 头；`authors` 兼容数组与单对象；`platformExtra` 兼容 `album_audio_id`；封面/头像模板统一 https 并替换 `{size}`（400）；`long_intro` 为空数组时回退 `intro`（`readableIntro`）；`arrayLike` 按数值键排序；时长兼容秒/毫秒；`PlatformDetailRepository` 增加 `kugouAuth` 提供者，`MusicBridgeImpl` 注入 `kugouSession.cookieParam(config.cookieKg)`。
- **QQ/酷狗纳入元数据匹配**：`TrackMetadataMatching.kt` 新增 `PlatformMetadataSource`（未登录/未启用抛异常，平台错误上报消息），`MetadataSourceRegistry` 增加 `onSourceUnavailable` 回调（单源失败不阻塞其余来源）；`LegacyMusicAdapter.metadataSourceRegistry` 在平台已登录且搜索开关开启时注册 QQ / 酷狗来源，失败时 `TrackMetadata` 日志记录。

### 36.2 自动化验证
- 最终门禁：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（24 套件 / **159 项**，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（67 套件 / **377 项**，0 失败；4.4.1 为 64 套件 / 362 项）、`:androidApp:assembleDebug` 全部通过。
- 新增测试：`NodeSearchHttpTest`（JDK `HttpServer` 假服务：酷狗 song/album/author 三请求均带 `Authorization`、URL 不含 token/dfid、分组失败降级、152 → 重新登录、非 152 业务错误返回 null，4 项）、`PlatformMediaTest`（QQ 专辑 `singername/strMediaMid`、QQ 歌手 `page=0`/CDATA 换行、酷狗详情 5 请求 Authorization + https + 嵌套字段 + array-like 顺序、`long_intro=[]` 回退 `intro`，4 项）、`expressive/PlatformMetadataSourceTest`（禁用跳过不发请求且注册表继续网易云、启用转换候选、平台错误上报且不影响网易云，3 项）；`PlatformSearchTest` 与 `SearchAggregatorTest` 补充酷狗专辑/艺人解析与多平台分组合并去重、`search12:` 缓存用例。

### 36.3 真机验证（PLK110，序列号 `3B15AV00WL600000`，debug 覆盖安装保留数据）
- **冷启动搜索「周杰伦」**：`NODEJS-MOBILE` 日志出现 `[OK] /search?type=song|author|album&keywords=周杰伦...`（URL 无 token/dfid），`ASMusicTiming: multi-search wy+tx+kg 1305ms songs=39 errors=0`；页面「歌曲 · 39」无错误条。
- **搜索分组 UI**：歌曲列表下方「歌手」横向行包含网易云歌手、酷狗真实艺人（如「周杰伦音乐集」「周杰伦昆凌后援会」等，副标题「酷狗音乐」）及末尾 QQ 派生艺人「周杰伦」（副标题「QQ 音乐」）；「专辑」网格合并网易云专辑、酷狗真实专辑（《魔杰座》《十一月的萧邦》《我很忙》《七里香》《叶惠美》等）与 QQ 派生专辑。
- **酷狗歌手详情**（「周杰伦音乐集」，id=9895911）：日志 `[OK] /artist/detail|audios|albums?id=9895911...`；UI 显示名称、副标题「酷狗音乐 · 歌手」、简介「周杰伦音乐集」与「歌曲 · 1（蜗牛 3:01）」；首次发现 `long_intro=[]` 导致简介显示 `[]`，修复 `readableIntro` 后复验正常。
- **酷狗专辑详情**（《十一月的萧邦》，id=958909）：日志 `[OK] /album/detail?id=958909`、`[OK] /album/songs?id=958909&page=1&pagesize=50`；UI 显示封面、简介与「歌曲 · 12」（夜曲、蓝色风暴等）。
- **QQ 歌手详情**（派生歌手「周杰伦」）：`/getSingerHotsong` 成功，显示「歌曲 · 30」（发如雪、晴天等）；`/getSingerDesc` 返回的 1455 字简介已正常显示（含换行，UI 层级中可见「周杰伦（Jay Chou）…」；此前以为缺失是 UI dump 脚本正则未匹配长文本单引号属性所致，非应用缺陷）；歌手页底部专辑区显示 `getSingerAlbum(page=0)` 返回的专辑（《我很忙》《黄金甲》《依然范特西》等）。
- **QQ 专辑详情**（从 QQ 歌手页打开《我很忙》）：日志 `fcg_v8_album_info_cp.fcg request success`；UI 显示封面、完整简介、发行日期与「歌曲 · 10」（牛仔很忙、彩虹等）。
- **凭据与清理**：应用相关 logcat 过滤 `token=|userid=|dfid=|Authorization` 命中 0 条；已移除临时 `adb forward`；未卸载或清数据，真机登录态保留。

### 36.4 自查评审与下一批
- 扩展性：酷狗搜索分组解析、详情字段读取与元数据来源均以独立函数/类接入，`SearchMerger`、`MetadataSourceRegistry` 不新增平台分支；凭据统一走 `Authorization` 头与 `PlatformDetailRepository` 提供者，4.4.3 取流可直接复用。
- 局限：真机登录态下未触发酷狗 152，映射由单测假服务覆盖；酷狗详情页每个接口日志出现两次（页面/仓库并发重复拉取）为既有现象，未在本批处理；QQ 非 VIP 账号的 320/无损与酷狗登录态 320/无损/付费歌仍待 4.4.3 复核。
- 下一批：**4.4.3 取流与音质**（QQ `/getMusicPlay` 传 `mediaId=file.media_mid`、酷狗 `/song/url` 复用 `kugouSession.cookieParam(config.cookieKg)` 以 `Authorization` 头传递、按真实可播档位收敛 `QualityPolicy` 与错误提示）。

## 37. 任务 4 进行中：4.4.3 取流与音质（2026-12-25）

### 37.1 改动摘要
- **音质分档与生效档位（纯逻辑）**：新增 `PlatformQualityPolicy.kt`，把 App 统一的音质设置映射为 QQ / 酷狗请求阶梯，只允许向下回退、不越级升档：标准 / 较高 → `128`；高品质（`exhigh`）→ `320 → 128`；无损及以上（`lossless/hires/jyeffect/sky/jymaster`）→ `flac → 320 → 128`。`effectiveLevel()` 把平台实际档位归一为 App 档位（`flac/sq → lossless`、`320/hq → exhigh`、其余 → `standard`），保证缓存命中或回退后上报的是实际生效档位而不是请求档位。
- **取流规则与失败原因（纯逻辑）**：新增 `PlatformStreamPolicy.kt`：`http://` / `//` 播放地址统一升级为 `https://`，非 http(s) 协议丢弃，不放宽全局明文 HTTP 策略；`httpsCandidates` 去重后并发探测，`allPlainHttp` 用于在升级后探测全部失败时给出 `HttpsUnavailable`。错误码映射：QQ `104003 → NoPermission`、`101404` / 含「不存在 / 下架」→ `MissingMedia`、其余非空错误或空可用地址 → `QualityUnavailable`；酷狗 `error_code/errcode=152`、`20028` 或含「验证」→ `LoginExpired`，`status=2` 或 `fail_process` 含 `pkg/buy` 时已登录 → `NoPermission`、未登录 → `LoginRequired`。`ServiceNotReady / LoginRequired / LoginExpired / MissingMedia` 直接终止档位回退；多档失败按优先级保留最具体原因。`failureMessage()` 按原因给出中文提示（未就绪 / 请先登录 / 登录失效 / 缺少播放标识 / 无版权或会员 / 当前音质不可用 / HTTPS 被拦截 / 取流失败），QQ / 酷狗不再出现“导入并启用 JS 音源”的提示。
- **QQ / 酷狗内置取流**：新增 `PlatformStreamResolver.kt`，先从 `ensureReady(platform)` 确认内置 Node 服务就绪；QQ 还要求平台已登录且 `sourceId` 非空，调用 `/getMusicPlay?songmid=&mediaId=&quality=&resType=full`，`mediaId` 取 `Song.platformExtra`（搜索 / 详情写入的 `file.media_mid` 或 `strMediaMid`），缺失时回退 `songmid`；从 `data.playUrl[songmid].url` 与 `data.req_0.data.sip + midurlinfo[0].purl` 组装候选（`sip` 可有多个，`purl` 为空表示失败），按 `midurlinfo[0].result` 与 `playUrl[songmid].error`（仅字符串才算错误文案，成功时上游返回布尔 `false`）分类。酷狗调用 `/song/url?hash=&album_audio_id=&quality=`，`album_audio_id` 取 `platformExtra` 纯数字否则 `0`；登录 cookie 与 dfid 经 `kugouSession.cookieParam(config.cookieKg)` 放入 `Authorization` 请求头，不进入 URL；读取 `url` 与 `backupUrl` 数组，仅 `status=1` 且候选非空时探测。每档候选 URL 在 3 秒总预算内并发探测，成功即返回并记录 `effectiveLevel(quality)`；当前档全部失败才进入下一档。
- **取流编排与缓存**：重写 `StreamResolver.kt`：缓存改为 `CachedStream(url, effectiveLevel, savedAtMs)`，缓存 key 为 `song.id:requestedQuality`，TTL 10 分钟；命中且当前 URL 可探测时才复用，并保留缓存中的实际生效档位。QQ / 酷狗走内置 `PlatformStreamResolver` 优先，内置失败且用户启用了 JS 音源时才用脚本兜底（脚本失败仍返回内置的具体失败原因）；网易云仍保持脚本优先、官方接口兜底，并把官方解析结果包装成 `StreamOutcome`。
- **状态回写、缓存清理与错误提示**：`PlaybackUrlResolver`、`PlaybackStarter`、`PlaybackQualitySwitcher`、`MusicBridgeImpl` 改用 `StreamOutcome` / `StreamFailureReason` 传递失败原因；`PlaybackUrlResolver.onResolvedQuality` 将实际档位写回 `st.currentQuality` 并写快照（不再只用于脚本命中）；切档失败时保留旧流、旧音质覆盖与播放进度，只提示与原因匹配的文案；重试取流失败也按原因提示。`MusicBridgeImpl` 在平台账号确认 / 登出、网易云清缓存时清空 `scriptUrlCache`，避免切换账号后复用旧签名 URL。
- **测试**：新增 `PlatformQualityPolicyTest`（5 项）、`PlatformStreamResolverTest`（21 项）、`StreamResolverTest`（7 项），更新 `OfficialStreamPolicyTest`（5 项）。用 JDK `HttpServer` 假服务验证 QQ / 酷狗请求参数与 `Authorization` 头不进 URL、`http://` 升级 HTTPS 后探测、只向下回退、152 / 104003 / 20028 等错误映射、缺媒体 ID / 服务未就绪 / 空 URL / 仅 HTTP 地址分支；验证缓存 TTL、保留实际生效档位、QQ / 酷狗内置优先且脚本仅在失败后兜底、失败原因原样返回。

### 37.2 自动化验证
- 最终门禁：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（24 套件 / **159 项**，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（70 套件 / **410 项**，0 失败；4.4.2 为 67 套件 / 377 项，本批 +3 套件 / +33 项）、`:androidApp:assembleDebug` 全部通过。
- 新增用例构成：`PlatformQualityPolicyTest` 5 项（四档请求阶梯、平台档位到生效档位映射、仅支持 QQ / 酷狗）、`PlatformStreamResolverTest` 21 项（QQ / 酷狗正常取流、`mediaId` 与 `album_audio_id`、`Authorization` 头、HTTPS 升级与探测筛选、多候选并发、档位回退与终止条件、空 URL / 无媒体 ID / 未登录 / 未就绪 / 登录失效 / 无权限 / 仅 HTTP 等失败原因）、`StreamResolverTest` 7 项（10 分钟缓存与过期、生效档位保留、内置优先于脚本、脚本仅兜底、失败原因透传）。
- 既有非本批告警保持原样：`QqProfileSyncerTest.kt` 172–173 行 `!!` 告警、`PlatformMedia.kt` 两处 `when (Any?)` 告警；酷狗详情页每个接口日志出现两次为既有现象，未在本批处理。

### 37.3 真机验证（PLK110，序列号 `3B15AV00WL600000`，debug 覆盖安装保留数据）
- **验证方法**：在设置页切换「Wi‑Fi 音质」，每次切档后执行设置→「清除全部缓存」（仅清歌曲 / 封面 / 临时数据，不动账号、歌单与本地文件）并 `am force-stop` 重启 App，保证内存 URL 缓存为空且 `cached=false`；从 `shared_prefs/audio_cache_urls.xml` / `audio_cache_manifest.xml` 的 `js_<songId>_<requestedQuality>` 查实际 URL 文件与档位，从 `files/datastore/asmusic_settings.preferences_pb` 的 `currentQualityLevel` 核对实际生效档位。测试结束后已将 Wi‑Fi 音质恢复为无损（移动网络音质保持无损），未卸载、未清登录数据。
- **QQ《Crystals》**（`song.id=8265605851496456091`，`songmid=002JgdEz2GScan`，`mediaId=00339vHr3MPVw1`）：
  - Wi‑Fi `standard`：日志 `start ... cached=false`、`resolve=565ms url=ok`；Node 请求 `filename=["M500002JgdEz2GScan00339vHr3MPVw1.mp3"]`（128）成功；`audio_cache_urls.xml` 键 `js_8265605851496456091_standard` 指向 `https://aqqmusic.tc.qq.com/M50000339vHr3MPVw1.mp3`；快照 `currentQualityLevel=standard`。
  - Wi‑Fi `exhigh`：`cached=false`；Node 依次请求 `M800002JgdEz2GScan00339vHr3MPVw1.mp3`（320）成功 → `M500002JgdEz2GScan00339vHr3MPVw1.mp3`（128），`resolve=918ms url=ok`；缓存键 `js_..._exhigh` 实际文件为 `M500...mp3`；快照 `currentQualityLevel=standard`，证明 320 不可播时自动向下回退 128 并如实上报实际档位。
  - Wi‑Fi `lossless`：`cached=false`；Node 依次请求 `F000002JgdEz2GScan00339vHr3MPVw1.flac`（flac）→ `M800002JgdEz2GScan00339vHr3MPVw1.mp3`（320）→ 128（该行日志缓冲丢失，但最终 manifest 为 `M500...mp3`），`resolve=1018ms url=ok`；缓存键 `js_..._lossless` 实际 URL 为 `M50000339vHr3MPVw1.mp3`；快照 `currentQualityLevel=standard`。刷新 token 后直连 QQ 上游复核：该曲 flac / 320 均 `result=104003`、`purl` 为空、`error=暂无播放链接`，128 为 `result=0`、`purl=M50000339vHr3MPVw1.mp3`、`error=false`；多首 `pay=0` 免费曲同样 flac / 320 返回 `104003`、128 返回 `M500`（当前账号非 VIP）。
  - 追加 QQ 无损档《学猫叫（童声版）》（宋小睿，QQ 专辑，`song.id=6438197594564481499`）：`resolve=923ms url=ok`；manifest `js_6438197594564481499_lossless` 实际文件 `M500001SRRGK2eJE8I.mp3`；快照 `platform=tx`、`currentQualityLevel=standard`。
- **酷狗《学猫叫》**（腾格尔，`song.id=9057574071064054646`，`hash=28B69DC776814C2B2AD3BDFF66DEA346`，`album_audio_id=954245981`）：
  - Wi‑Fi `lossless`：日志 `start ... cached=false`、`resolve=564ms url=ok`；Node 依次 `[OK] /song/url?hash=28B69DC776814C2B2AD3BDFF66DEA346&album_audio_id=954245981&quality=flac` → `quality=320` → `quality=128`（URL 中无 cookie / dfid）；manifest `js_9057574071064054646_lossless` 实际文件 `ap1005_us2578400043_df0qfbqr21ju780p0vnn3pnwn5_pi2_mx954245981_qu128_pa151369488_ct441300_s85766628.mp3`（`qu128` 即实际 128）；快照 `platform=kg`、`currentQualityLevel=standard`。
  - Wi‑Fi `exhigh`：先播放另一首歌切走当前曲，再点击酷狗条目触发新的取流；`cached=false`，Node 依次 `quality=320` → `quality=128`（无 `flac`），`resolve=419ms url=ok`；manifest `js_9057574071064054646_exhigh` 实际文件 `..._qu128_pa151369488_ct360100_s3982131706.mp3`；快照 `currentQualityLevel=standard`。
  - Wi‑Fi `standard`：同样先切歌再点播；`cached=false`，Node 仅一次 `quality=128`（无 320 / flac），`resolve=240ms url=ok`；manifest `js_9057574071064054646_standard` 实际文件同为 `qu128` 版本；快照 `currentQualityLevel=standard`。
- **凭据与清理**：应用进程 logcat（含 `NODEJS-MOBILE`）按 `token / userid / dfid / Authorization / Cookie / vkey / uuid` 过滤，仅命中系统 binder 的 `AIBinder_linkToDeath ... cookie` 警告，无登录凭据或播放 URL 参数泄漏；已执行 `adb forward --remove-all` 清理临时端口转发；测试前后未卸载、未清数据。

### 37.4 自查评审与下一批
- 扩展性：分档策略（`PlatformQualityPolicy`）、错误分类 / 文案（`PlatformStreamPolicy`）与网络取流（`PlatformStreamResolver`）三层分离；取流器通过注入 `ensureReady` / `isLoggedIn` / `kugouAuth` / `firstPlayable` / `fetch` 适配假服务与并发探测，后续新增平台只需补策略分支与请求构造；状态层统一用 `StreamOutcome`，不把失败原因塞进字符串。
- 局限：当前 QQ 账号非 VIP，真机只验证了 320 / 无损被上游 `104003` 拒绝后向 128 回退的真实路径，320 / flac 成功返回的高档位路径由假服务单测覆盖；酷狗免费曲虽 `status=1` 但各档位实际均返回 `qu128`，高会员档位成功路径同样由单测覆盖；真机音质由设置页「Wi‑Fi 音质」驱动，播放页手动音质切换入口在 expressive-ui 暂未找到调用点，留待后续确认。酷狗详情日志重复与既有编译告警不在本批范围。
- 下一批：**4.4.4 全平台真机回归与文档收尾**（QQ / 酷狗 / 网易云搜索、详情、取流、登录态综合回归，版本与发布说明更新，按总文档 33.3 走 `1.4.0-pre.8-expressive` Release 流程）。

## 38. 歌曲封面平台圆点与 1.4.0-pre.8-expressive Release（2026-12-25）

### 38.1 歌曲封面平台圆点
- **需求**：列表歌曲（不含播放页大封面）封面左下角与底部播放器歌曲封面左下角增加平台标识；QQ 用绿色、酷狗用蓝色；按用户补充要求**不要图标或字母，纯色圆点即可**。
- **实现**：新增 `expressive-ui/.../components/PlatformCoverDot.kt`：
  - `platformCoverDotStyle(platformId)` 纯函数映射：`tx` / `qq` → 绿色 `0xFF0E9F5B`、语义「QQ 音乐」；`kg` / `kugou` → 蓝色 `0xFF1479E8`、语义「酷狗音乐」；其余平台（网易云 `wy`、本地 `local` 等）返回 `null`，不渲染任何节点。色值取自平台品牌色相并略压暗，在浅色 / 深色封面与主题下保持清晰可辨。
  - `PlatformCoverDot` 为 12dp `CircleShape` 纯色圆点，无文字、无图标、无点击行为，使用 `clearAndSetSemantics` 仅提供平台读屏语义，不增加触控目标，不影响列表行点击。
  - 新增 `SongCover` 共用包装：保持 `CoverArt` 为封面本体，在左下角内缩 3dp 叠加 `PlatformCoverDot`。`TrackRow`（搜索结果、每日精选、歌单 / 专辑 / 歌手详情、播放队列等所有歌曲列表行）与 `ExpressiveApp` 的底部悬浮播放器 `MiniPlayerBar` 改用 `SongCover`；播放页大封面仍直接使用 `CoverArt`，不显示圆点，符合「不是播放页的」约定。
- **测试**：新增 `PlatformCoverDotRobolectricTest`（3 项）：平台映射与色值（QQ 绿 / 酷狗蓝，其他平台为 null）；`TrackRow` 在 QQ / 酷狗显示对应圆点、网易云不显示；`ExpressiveApp` 底部播放器当前曲从 QQ 切到酷狗再切到网易云时，圆点语义随当前歌曲切换并在网易云时消失。
- **验证**：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（25 套件 / **162 项**，0 失败；较 4.4.3 +1 套件 / +3 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（70 套件 / **410 项**，0 失败）全部通过；`:androidApp:assembleRelease` R8 + `lintVitalRelease` 通过（0 errors / 0 warnings）。
- **自查评审**：圆点仅作为视觉 + 读屏标记，列表与底栏共用 `SongCover`，后续新增平台只需扩展 `platformCoverDotStyle` 一处映射；未引入新依赖，未触碰 `CoverArt` 既有形状与加载逻辑；播放页大封面与歌单 / 专辑封面不受影响。按用户要求未做真机功能测试，由用户自行验收。

### 38.2 1.4.0-pre.8-expressive Release
- **版本**：`versionCode` 88 → 89、`versionName` → `1.4.0-pre.8-expressive`（`README.md` 同步）。本版汇总 pre.7 之后的提交：4.4.0 真机接口探测与导入页键盘 / 最近搜索标签修复（`da2d2cf`、`e3f328b`）、4.4.1 QQ 登录搜索与酷狗 dfid / 登录态修复（`9b590a0`）、4.4.2 QQ / 酷狗搜索分组与详情补全及元数据匹配接入（`88c4482`）、4.4.3 QQ / 酷狗原生取流与分档回退（`fec92d1`），以及本批歌曲封面平台圆点（`b4607ef`）。
- **跳过项**：按用户要求跳过 4.4.4 全平台真机回归，直接构建并发布本版，由用户自行在真机验收功能；4.4.4 剩余回归与后续任务待用户反馈后再继续。
- **构建与产物**：`:androidApp:assembleRelease` 成功（R8 压缩优化 + `lintVitalRelease` 0 errors / 0 warnings），`zipalign -p 4` + Android 调试证书签名（证书 SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa`，与 pre.6 / pre.7 一致，可直接覆盖安装）。`dist/ASMusic-1.4.0-pre.8-expressive-arm64.apk` 24,079,024 B、SHA-256 `520bab73cf37c0f2520e9145562d34bab20609825f1eec8f09d336f29087d2f8`；同步生成 `dist/ASMusic-1.4.0-pre.8-expressive-source.zip`、`dist/RELEASE_NOTES.md` 与 `dist/SHA256SUMS.txt`。
- **真机推送**：Release APK 已通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110 真机并保留数据；确认 `versionCode=89`、`versionName=1.4.0-pre.8-expressive`。按用户要求未进行功能走查（未验证圆点显示、取流等），等待用户自行验收反馈。
- **发布**：提交并推送 `origin main` 与 tag `v1.4.0-pre.8-expressive`，在 GitHub 创建 pre-release 并上传 APK、源码快照与 `SHA256SUMS.txt`（远端 digest 与本地一致）。
- **后续**：等待用户真机验收反馈；如有问题优先修复并重新构建，否则继续 4.4.4 剩余收尾 / 下一阶段任务。

## 39. 任务 4 收尾：元数据贯通、来源 badge、播放动作注册表与评论边界（2026-12-25）

### 39.1 计划调整与范围
- 按用户要求修改总计划：**搜索结果的歌曲来源已由封面左下角纯色圆点表示，不再新增文字来源 tag**；搜索专辑卡、歌手页专辑卡、专辑详情、播放页来源 tag 与其他计划保持不变。任务 5 首页 2D 物理挂件仍暂不实施。
- 本批完成 4.3.1 剩余元数据贯通与来源 badge、4.3.4 播放页 `PlayerActionRegistry` 与 QQ / 酷狗评论边界、4.4.4 播放页字符串 ID 跳转与文档收尾；按用户此前指示**不执行全平台真机回归**，真机人工验收待用户安排。

### 39.2 改动摘要
- **元数据贯通**：`expressive-ui/.../port/MusicPorts.kt` 新增 `TrackSourceUi(platformId, label)`；`TrackUi` 增加 `sourceLabel`、`sources`、`albumSourceId`、`artistSourceId`、`platformExtra` 与能力属性 `supportsComments`（`tx` / `qq` / `kg` / `kugou` 为 false，网易云与本地保持 true，集中维护不散落平台分支）；`PlaylistUi` 增加 `sourceLabels`、`platformLabel`。宿主 `LegacyMusicMapping.kt`：`Song.toExpressiveTrack()` 从 `displayTags` 过滤出非网易云 / 非本地来源，网易云空字符串 ID 回退数字 ID；`TrackUi.toLegacySong()` 回填 `tags`（含规范平台 + 第三方来源）、`platformExtra`、`albumSourceId` / `artistSourceId`（网易云规范化为空）；`Playlist` / `LocalPlaylist` / `Daily` / `Heart` / `AlbumBrief` 映射补齐平台与来源字段；`LegacyMusicAdapter` 歌手页专辑列表补齐 `sourceLabels` / `platformLabel`。
- **搜索缓存升版**：`SearchAggregator.CACHE_KEY_PREFIX` 由 `search12:` 升至 `search13:`，强制旧缓存重取完整 `platformExtra` / `albumSourceId` / `artistSourceId` 与来源字段；`SearchAggregatorTest` 更新断言并验证缓存 JSON round-trip 保留平台字段。
- **数据驱动来源 badge**：`ExpressiveComposition.registerDefaultBadges()` 新增 `platform-source` 贡献：读取 `BadgeSubject.sourceLabels` 去重，按 ` · ` 合并为一个 `BadgeTone.Source` 胶囊（priority 8）；歌曲上下文（`attributes["subjectKind"] == "track"`）读屏文案为 `非网易云歌曲，来源：…`，其他上下文为 `来源：…`。`PlaylistUi.toBadgeSubject()` 传入 `platformLabel/sourceLabels`；搜索专辑网格与歌手页专辑网格的 `PlaylistCard` 接 registry badges；`AlbumDetailScreen` 计算并传入 `DetailBody`，沿用 `DetailHero` 槽位渲染；`PlayerStage` 在专辑 / 歌手 chips 下方用 `ExpressiveBadgeRow` 显示当前变体 `track.sourceLabel`（网易云 / 本地为空不显示），舞台由固定 `height(shapeSize)` 改为 `heightIn(min = shapeSize)`，内容增高不裁切；歌曲列表行 `TrackRow` 维持仅封面圆点、无文字来源 tag。
- **播放页字符串 ID 跳转**：`PlayerScreen` 专辑 / 歌手路由优先使用 `track.albumSourceId` / `track.artistSourceId`（QQ albummid / singer.mid、酷狗 AlbumID / SingerId），为空才回退 `albumId` / `artistId` 数字 ID；仍为空时控件保持不可点击；路由 `stableKey` 使用字符串 ID，专辑 `PlaylistUi` 携带当前来源标签；经由 `DestinationRegistry` 打开对应平台专辑 / 歌手页。
- **播放页动作注册表**：新增 `expressive-ui/.../registry/PlayerActionRegistry.kt`（`PlayerActionContext`、`PlayerActionSpec(id, icon, label, priority, isVisible, onClick, contentDescription?, iconOffsetY, tintAlpha)`、`PlayerActionProvider`、`PlayerActionRegistry`：按 id 去重保留更高 priority，`visibleActionsFor` 过滤隐藏项并按 priority 降序 / id 升序排列）；`ExpressiveRegistries` 增加 `playerActions`，`ExpressiveComposition.registerDefaultPlayerActions(controller)` 注册评论（40，`isVisible = track.supportsComments`）、歌词（30）、下载（20）、分享歌词海报（10）；`PlayerBottomDock` 改为接收 `actions` 列表并按数量等权渲染，不再写死四个按钮或假定固定高度；`CommentsSheet` 增加 `track.supportsComments` 渲染与打开双重守卫。
- **评论区数据边界**：`PlatformDetailRepository.commentsFor()` 委托顶层纯函数 `loadCommentsFor(song, neteaseComments)`，仅网易云触发回调（`sourceId` 数字优先，否则 `id`）；QQ / 酷狗 / 本地直接返回空且不调用 `ensureNodeReady`、不发起网络请求。`PlatformExtras` 删除 `kugouComments` 及 `CommentItem` 依赖，`fetchKugouComments` 构造参数移除；源码中仅保留网易云 `NeteaseApi` 的 `/comment/music`。

### 39.3 自动化验证
- 最终门禁全部通过（exit 0）：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（27 套件 / **173 项**，0 失败；pre.8 为 25 套件 / 162 项，本批 +2 套件 / +11 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（71 套件 / **413 项**，0 失败；pre.8 为 70 套件 / 410 项，本批 +1 套件 / +3 项）、`:androidApp:assembleDebug`。
- 新增 / 扩展测试：
  - `ExtensionRegistriesTest`（+1）：`PlayerActionRegistry` 按 id 高优先级去重、隐藏项过滤、priority 降序 / id 升序。
  - `DefaultSourceBadgeAndPlayerActionsTest`（2 项）：默认来源 badge 合并多来源为单胶囊、网易云 / 本地不输出平台来源、本地歌单仅本地 badge；QQ / 酷狗隐藏评论动作，网易云 / 本地保留评论动作。
  - `PlayerPlatformBoundaryRobolectricTest`（8 项）：QQ 播放页显示来源 tag、隐藏评论入口、保留歌词 / 下载 / 分享；网易云播放页不显示平台 tag 且评论可打开；QQ 专辑与歌手按 `tx:albumMid` / `tx:singerMid` 路由；无效 ID 时 chips 不可点击；搜索页 QQ 歌曲仅封面圆点（无文字来源 tag）、QQ 专辑卡与专辑详情显示来源 badge；320dp + 2.0x 字体播放页来源 tag 与收起按钮可见；**仅注入假 BadgeProvider 与假 PlayerActionProvider 即可在共享 PlayerStage / PlayerBottomDock 显示并触发，无需修改公共组件**。
  - `LegacyMusicMappingTest`（+1）：QQ / 酷狗 / 网易云 / 合并歌曲与专辑的来源、平台详情 ID、`platformExtra` round-trip；`FakeMusicPorts` demo 曲目补齐 `albumSourceId` / `artistSourceId`。
  - `CommentBoundaryTest`（2 项）：QQ / 酷狗 / 本地不调用网易云评论回调；网易云按 `sourceId`（回退 `id`）调用一次。
- 既有非本批告警保持原样：`QqProfileSyncerTest.kt` 172–173 行 `!!`、`PlatformMedia.kt` 两处 `when (Any?)`、`PlayerControls.kt` 既有 `Icons.Rounded.QueueMusic` 弃用提示、Robolectric 测试 `createComposeRule` 弃用提示。

### 39.4 评审清单与未验证项
- **知识库评审（Android-MD3-Knowledge）**：
  - 任务与导航：通过（代码 + Robolectric 路由断言）——专辑 / 歌手 chips 优先平台字符串 ID，无效 ID 不可点击；播放动作显隐由能力/状态驱动。
  - 主题与令牌：通过（代码）——来源胶囊复用 `BadgeTone.Source` 与 `ExpressiveBadgeRow`，按钮复用 `ExpressiveIconButton` / `ShapedIconButton`，无新增十六进制颜色；`PlayerStage` 改为内容自适应 `heightIn(min = shapeSize)`。
  - 主题覆盖：**未验证**——未做真机 / 截图确认浅色、深色、动态取色与封面配色下胶囊与工具栏观感；颜色均来自主题角色。
  - 组件选型与可扩展性：通过——`PlayerActionRegistry` / `BadgeRegistry` 仅提交描述，工具栏按 `actions` 数量渲染，`FlowRow` 支持多个 badge；假 badge / 假播放动作测试通过。
  - 适配与窗口：部分通过——Robolectric 覆盖 411dp 默认与 320dp + 2.0x 字体播放页；1.3x 字号、横屏 / 分屏 / 平板未单独运行。
  - 无障碍：代码与语义断言通过——来源胶囊提供结果导向读屏文案（歌曲上下文说明非网易云来源），圆点与平台来源不抢控件语义，动作按钮均带 `contentDescription`；TalkBack 实机走查未执行。
  - 状态与文案：通过（逻辑层）——QQ / 酷狗无评论入口且数据层不请求，网易云评论保持原逻辑；空来源不显示 badge；未验证真机评论分页 / 发送回归。
  - 动效：不适用——本批未新增页面转场或列表展开动效。
  - 测试与证据：自动化通过；真机矩阵**未验证**（用户明确跳过全平台真机回归，真机当前保留 `1.4.0-pre.8-expressive` 未覆盖安装）。
- **未验证真机项（待用户安排）**：搜索 / 专辑 / 歌手 / 播放页来源展示；点播放页专辑 / 歌手进入 QQ / 酷狗对应页面；QQ / 酷狗播放与切歌、强杀重启、三档音质回退；评论边界（QQ / 酷狗无入口、网易云正常）；网易云与本地歌曲无回归。

### 39.5 局限与后续
- 搜索歌曲来源按约定仅用封面圆点；来源 badge 仅用于专辑卡、专辑详情与播放页当前变体，`PlayerStage` 在 `sourceLabel` 为空时不查询 badge registry（网易云 / 本地不展示平台来源）。
- `TrackUi.sources` 只保留非网易云 / 非本地来源；合并歌曲以 QQ / 酷狗为主变体时 `toLegacySong()` 的 `tags` 仅回填规范平台 + 第三方来源，不再补回网易云来源（来源 badge 按需求不显示网易云）。
- 任务 4 代码与文档已完成；下一步按计划进入任务 5 前需先获得用户对任务 5 的详细说明，或先完成用户要求的真机验收 / 发布。

## 40. 1.4.0-pre.9-expressive Release（2026-12-25）

### 40.1 版本与构建
- 版本：`versionCode` 89 → 90、`versionName` → `1.4.0-pre.9-expressive`（`README.md` 同步）；汇总 pre.8 之后的提交 `d1c044e`（来源 badge、播放动作注册表、评论边界、播放页字符串 ID 跳转与文档）。
- 构建：`:androidApp:assembleRelease` 成功（R8 压缩优化 + `lintVitalRelease` 0 errors / 0 warnings），产物 `androidApp-release-unsigned.apk`；`zipalign -p 4` 对齐 + Android 调试证书（`~/.android/debug.keystore`，`androiddebugkey`）签名，证书 SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa` 与 pre.6 / pre.7 / pre.8 一致，可直接覆盖安装。
- 产物：`dist/ASMusic-1.4.0-pre.9-expressive-arm64.apk` 24,083,120 B、SHA-256 `f2a0f0212ac55d721be427c0c0b30348229db0d8890277508c941938e998f889`，`aapt2 dump badging` 确认 `versionCode=90` / `versionName=1.4.0-pre.9-expressive` / `native-code=arm64-v8a`；`apksigner verify` 通过（v2 / v3 签名）。同步生成 `ASMusic-1.4.0-pre.9-expressive-source.zip`、更新 `dist/RELEASE_NOTES.md` 与 `dist/SHA256SUMS.txt`。
- 自动化：沿用第 39 节全量门禁结果（`:expressive-ui:testDebugUnitTest` 27 套件 / 173 项 0 失败、`:androidApp:testDebugUnitTest` 71 套件 / 413 项 0 失败、ktlint 与边界校验通过、`assembleDebug` 通过）。

### 40.2 真机与发布
- 真机：Release APK 经 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（Android 17 / API 37）成功并保留数据；`dumpsys package com.asmusic.app.expressive` 确认 `versionCode=90`、`versionName=1.4.0-pre.9-expressive`。按用户要求未做功能走查，等待用户自行验收。
- 发布：提交并推送 `origin main` 与 tag `v1.4.0-pre.9-expressive`，在 GitHub 创建 pre-release 并上传 APK、源码快照与 `SHA256SUMS.txt`。
- 后续：等待用户真机验收反馈；任务 5 暂不实施。

## 41. 收听统计柱状图去 MaterialShapes 并加增长动画（2026-12-25）

- 问题：`StatsScreen.kt` 的“收听时段”柱状图此前用 `ExpressiveShapes.chip("hour-$index").toExpressiveShape()` 给每根柱条套不规则 MaterialShapes，截图呈现歪斜碎片状；小时内无播放时还以 4% 最小高度绘制短横点。
- 改动：新增私有 `HourlyBarChart`；柱条改为普通竖向圆角柱（`RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp)`，底部落在同一基线），继续使用主题 `primary`（高占比 100%，其余 55%）；0 值不绘制柱条，正值保留 6% 最小可见高度（`hourlyBarTargetRatio` 纯函数）。进入该列表项时 24 根柱条从底部按 12ms 错峰、`spring(dampingRatio = 0.8f, stiffness = 380f)` 以 `graphicsLayer(scaleY, TransformOrigin(0f, 1f))` 增长到目标高度；`LocalReduceMotion` 开启时直接显示终态、不播放动画。图表读屏摘要与坐标标签不变；外层卡片容器仍保留原 `ExpressiveShapes.container`，仅柱条不再使用 MaterialShapes。
- 验证：新增 `StatsHourlyChartRobolectricTest`（2 项：比例/零值辅助函数、`StatsScreen` 在降低动效下渲染摘要与 0/24 点标签）；全量门禁 `:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（28 套件 / 175 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（71 套件 / 413 项，0 失败）、`:androidApp:assembleDebug` 全部通过。该修复随后已随 `1.4.0-pre.10-expressive` 构建覆盖安装到真机，见第 42 节。

## 42. 最近搜索药丸与泡泡破裂动画（1.4.0-pre.10-expressive 真机包，2026-12-25）

- 问题：搜索页“最近搜索”此前为默认 MD3 `InputChip`（32dp / 8dp 圆角 / 描边），与页面其他 Expressive 选项组的药丸风格不一致（截图反馈）。
- 改动（`SearchScreen.kt`）：
  - 以私有 `RecentSearchPill` 替换 `InputChip`：复用 `ExpressiveSegmentedControl` 同款 `ToggleButton` 药丸（40dp 高、默认 Expressive `CornerFull` 未选中形状与按压形变、`surfaceContainerHigh` / `onSurfaceVariant`、`labelLarge`、最小宽 88dp、FlowRow 间距 8dp）；尾部关闭入口独立可点，语义仍为“移除 $term”，Compose 触控目标保持 48dp。
  - 叉号点击播放 260ms 泡泡破裂动画：0–28% 先充气放大（scale 1→1.10），随后药丸继续放大至 1.24 并淡出；`BubbleBurstOverlay` 同步绘制向外扩散的主题色 `primary` 圆角描边气泡环与 8 颗沿椭圆轨迹飞散、缩小淡出的液滴；动画结束后才调用 `removeSearchHistory(term)` 并刷新列表，期间禁用药丸点击避免重复触发。`LocalReduceMotion` 开启时跳过动画直接移除；`key(term)` 保证多项同时破裂时状态跟随词条。
- 验证：更新既有用例为 `recentSearchPillsUseExpressiveToggleStyleAndRemove`（40dp 药丸、删除触控目标 48dp、整颗药丸可发起搜索），新增 `recentSearchPillBurstsBeforeRemovingWhenMotionEnabled`（80ms 时条目与记录仍在，动画结束后才移除并删除记录）。全量门禁 `:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（28 套件 / 176 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（71 套件 / 413 项，0 失败）与 `:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过。
- 真机：版本升至 `1.4.0-pre.10-expressive`（`versionCode` 90 → 91，`README.md` 同步），同时收录第 41 节柱状图修复（提交 `ea0d9f5`）；Release APK 对齐并用调试证书签名（SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa`），产物 `dist/ASMusic-1.4.0-pre.10-expressive-arm64.apk` 24,079,024 B、SHA-256 `e27fda73b78e49a9b3b8e3bb63f4ced2e7bb264963770405d26afc72a4126819`；`adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（Android 17 / API 37）成功并保留数据，确认 `versionCode=91` / `versionName=1.4.0-pre.10-expressive`。按用户要求未替用户做功能验收。
- 发布：按用户确认提交并推送 `origin main` 与 tag `v1.4.0-pre.10-expressive`，在 GitHub 创建 pre-release 并上传 APK、源码快照与 `SHA256SUMS.txt`（https://github.com/lwhhz/ASMusic-Expressive/releases/tag/v1.4.0-pre.10-expressive ，远端 digest 与本地一致）。
## 43. 首页头部与双卡片改版、二级页顶部空白修复（未升版，2026-12-25）

- 需求：参考设计图重做首页顶部与“每日精选 / 心动模式”双卡片（配色沿用应用主题，不照搬参考图；顶部大字下的副标题降饱和、强化与大字的对比）；修复所有二级界面状态栏下方多出一块空白的问题；顶部右上角圆形控件同步覆盖发现 / 音乐库 / 我的。
- 改动（`Components.kt`）：
  - 新增共享 `PageHeaderAction`：官方 `FilledTonalIconButton` + `CircleShape`，`surfaceContainerHigh` / `onSurface`，20dp 图标，触控目标由 Compose 交互组件扩展；发现 / 音乐库的搜索、刷新与我的的刷新及首页右上控件统一使用。
  - `PageTitle` 改为 `displaySmallEmphasized` 大字 + `bodyMedium` 副标题；副标题经私有 `Color.desaturated(0.65f)` 降饱和保持亮度，标题行顶对齐、右侧动作间距 8dp、上偏移 4dp。
  - `DetailTopBar` 的 `TopAppBar` 显式设置 `windowInsets = WindowInsets(0, 0, 0, 0)`：宿主 `AppShell` 已通过 `expressiveSafeDrawingPadding()` 应用状态栏边衬，此前默认 `windowInsets` 又叠加一次 `statusBars`，导致所有二级页顶部空白；该修改覆盖 8 处调用（账号、详情、导入、音源脚本、自检、设置、统计等）。
- 改动（`HomeScreen.kt`）：抽出共享私有 `HeroCard` / `HeroTagPill` / `HeroPrimaryButton` / `HeroSecondaryButton`；卡片 32dp 圆角、封面 22dp 圆角，按容器亮度选黑色偏移阴影（深色 0.55 / 浅色 0.82）；每日用 `primaryContainer`、心动用 `secondaryContainer`，主按钮与徽章用 `primary` / `onPrimary`；顶部胶囊标签“今日”（`StarRate`）/“官方”（`Favorite`）、右上 40dp 圆形箭头、封面右上保留 MaterialShapes 徽章、标题 `headlineSmallEmphasized`、说明固定两行；底部主胶囊按钮 + 右侧 40dp 圆形图标按钮（随机 / 试听歌单），在 360dp 级手机上仍横排，窄于 120dp 或大字体时才上下堆叠；主按钮“播放 N 首”紧凑内边距与 16dp 图标，长文案“心动模式进行中”使用 `labelMediumEmphasized` 避免截断；整卡点击语义与既有测试查询保持不变。
- 测试：新增 `PageHeaderAndDetailBarRobolectricTest`（3 项：头部圆形 action 边界与可点、宿主 top inset 80px 时详情栏返回按钮 slack 约 12dp 未重复加状态栏、四个顶层页均使用共享圆形 action）；更新 `ExpressiveAppRobolectricTest` 与 `PlaylistManagementRobolectricTest` 对“查看歌单 / 随机”的查询改为 contentDescription。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`、`:androidApp:ktlintCheck` 与 `:androidApp:assembleDebug` 全部通过；debug 包已通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110 并截图核对首页双卡片横排、头部与“我的 / 收听统计”二级页顶部边距，均符合预期。本次未升版本号、未构建 Release、未发 GitHub release。

## 44. 顶栏控件 MaterialShape 随机变换、播放页右上控件切歌形变、首页暂隐心动模式卡片（未升版，2026-12-25）

- 需求：顶层页（首页 / 发现 / 音乐库 / 我的）右上角控件由圆形改为 MaterialShape，每次进入应用（冷启动与后台返回）随机变换成另一个 shape，并使用官方 Morph 变换动画；同一页两个控件的间距与播放页右上角两个控件一致（2dp 视觉间距）；播放页右上角形状选择 / 喜欢两个控件在切歌时随机变换成另一对 shape 并使用官方动画；首页暂时移除心动模式卡片，但保留心动模式全部功能逻辑。
- 顶层页控件：
  - `PageHeaderAction` 的 `shape` 改为默认 `ExpressiveShapes.chip(...).toExpressiveShape()`，仍使用官方 `FilledTonalIconButton` 40dp 视觉容器（48dp 触控目标），共享尺寸与状态层。
  - 新增 `LocalAppEntryEpoch`（`design/AppEntry.kt`）；`ExpressiveActivity.onStart()` 每次进入前台自增并经 `ExpressiveApp(appEntryEpoch = …)` 提供。首页 / 发现 / 音乐库通过 `rememberMorphingRandomChipPair(entryEpoch, reduceMotion)` 维护两个互不相同的 chip shape，我的通过 `rememberMorphingRandomChipShape` 维护单个 shape；触发变化时各自排除旧 shape 选取新 shape，并用 `rememberMorphingShape`（官方 `Morph` + `MaterialTheme.motionScheme.defaultSpatialSpec`）完成形变。冷启动直接取随机 shape，后台返回时可见形变。
  - 间距：`FilledTonalIconButton` 在 40dp 视觉外保留 4dp 触控内边距，`PageTitle` actions 行用 `Arrangement.spacedBy((-6).dp)` 抵消两侧不可见内边距，使可见 shape 间距为 2dp，与播放页右上角两个 48dp 控件的 2dp 间距一致；测试锁定该 2dp 视觉间距。
- 播放页右上控件：`rememberMorphingRandomChipPair(track.key, reduceMotion)` 提升到 `PlayerScreen`（位于封面配色 `MaterialTheme` 分支之上，避免配色加载/切换导致状态重置），向 `PlayerTopBar` 传入 `shapePickerShape` / `likeShape`；形状选择与喜欢两个 48dp 控件切歌时各自换新且互不相同、通过 `rememberMorphingShape` 官方形变；`PlayerTopBar` 不再接收 `shapeOption`，封面 shape 选择器的实际封面形状逻辑不变。
- 首页：移除 `HeroPair` / `HeartModeCard` / `toHeartCollectionForTracks`，仅保留每日精选卡片并改为全宽（`compact = false`）；心动模式的数据、端口、controller、设置与播放逻辑均未删除，只是首页入口暂时隐藏。更新 `ExpressiveAppRobolectricTest` 为校验首页无心动卡片、`MusicPulseAndSheetTest` 新增 `chipPair` / `randomChipShape` 去重与避开前值测试。
- 验证：`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:testDebugUnitTest`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:assembleDebug` 全部通过；按用户要求未做真机实测、未升版本号、未发 GitHub release。

## 45. 顶栏控件再靠近、首页弹性绳心动挂件与心动模式下拉页面（未升版，2026-12-25）

- 需求：顶层页右上角两个控件再靠近一点（右控件位置不动、左控件稍微右移）；在页面中线右侧到左控件左侧之间加入物理模拟 2D 挂件（顶部系弹性绳、下挂旧心动卡片封面右上角同款 `MaterialShapes.SoftBurst` + `Favorite` 徽章，可任意抓取拖动，拉伸超过阈值后从界面顶部拉下新页面）；新页面由慢到快自由落体、在底部播放器上方停下并带落地回弹，内容为自由设计的重做心动模式页面。完成后按用户要求直接推送真机、不替用户手测。
- 顶栏间距（`Components.kt`）：`PageTitle` actions 行负间距由 `-6dp` 调整为 `-8dp`；右侧 action 仍靠 trailing 对齐保持原位，左侧 action 右移约 2dp，可见形状间距由 2dp 收窄至 0dp；更新 `PageHeaderAndDetailBarRobolectricTest` 断言该 0dp 间距。
- 弹性绳挂件（新增 `screens/HeartPendant.kt`）：`HeartPendantOverlay` 覆盖顶层页内容区域，顶部 `y=0` 固定锚点，锚点 x 为 `width * 0.75 - 50dp` 并夹在页面中线右侧与右控件左侧之间；静止绳长 44dp、重力 1450dp/s²、刚度 95、阻尼 1.9，释放后用 ≤8ms 子步长积分弹性张力 + 重力 + 阻尼，并在接近平衡后自动停止帧循环；支持任意方向抓取拖动、速度估算甩动、屏幕范围夹紧与拉伸进度变色/变细；拉距达到 132dp 时触发长按触感并 `onPullOpen()`；绳用二次贝塞尔 Canvas 绘制，徽章 34dp（触控 48dp）随摆角轻旋并随拉伸微放大，沿用 `SoftBurst` + `Icons.Rounded.Favorite`、`primary` / `onPrimary`；提供“心动模式挂件”语义按钮作为无障碍入口。
- 心动模式下拉页（新增 `screens/HeartModePage.kt`）：`HeartModePageOverlay` 以 `BoxWithConstraints` + `clipToBounds` 实现顶部裁切，页面高度为内容区高度减去底部播放器/导航占位再留 14dp 余量（下限 220dp）；入场从 `-pageHeight` 平移出发，520ms 二次加速 `tween(Easing { it * it })` 自由落体到 0，再以 `spring(dampingRatio=0.58, stiffness=430)` + 135dp/s 初速度做小幅落地回弹；降低动效时直接落到终态。`HeartModePageContent` 自由设计为渐层头部 + 拖拽把手 + “心动模式”胶囊 + 标题/降饱和副标题 + `HeartHeroCard`（大封面、`SoftBurst` + `Favorite` 徽章、官方/进行中胶囊、歌单标题与副标题、登录开启/开启心动/心动模式进行中主按钮、圆形播放按钮、已开启时退出入口）+ “心动候选”列表（随机播放全部、最多 20 首 `TrackRow`，点击从候选列表播放）+ 空/加载/错误状态提示。
- 接入（`ExpressiveApp.kt`）：`AppShell` 新增 `heartPageVisible`，切换 tab / 进入二级路由时自动收起；`PredictiveBackHandler` 优先关闭心动页；仅顶层页、非全屏播放器且无 sheet 遮罩时显示挂件，心动页打开时替换挂件。手机端在底部栏与导航栏绘制之前叠加心动页，`bottomOverlayInset = (有播放器 ? 88dp : 0) + (顶层页 ? 92dp : 0)`，使页面停在底部播放器上方且不遮挡播放器/导航；宽屏端将内容区包进 `Box(weight(1f))` 再叠挂件/心动页，底部 `MiniPlayerBar` 仍在其下方，天然停靠播放器上方。
- 测试与验证：新增 `ExpressiveAppRobolectricTest.pendantPullOpensHeartModePageAndCloseDismissesIt`（拖动挂件超过阈值打开心动页，点“收起心动模式”后关闭并恢复挂件）；`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:testDebugUnitTest`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:assembleDebug` 全部通过。debug APK 将通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110，未替用户做真机功能验收；本次未升版本号、未发 GitHub release。

## 46. 启动 ANR 修复、顶栏控件间距回调、挂件拉距与带初速度的心动页掉落（未升版，2026-12-25）

- 启动 ANR 定位与修复：真机日志显示应用启动后 `Input dispatching timed out (Waited 5000ms for FocusEvent)`，ANR 堆栈中 RenderThread 卡在 `SkBaseShadowTessellator::computeConcaveShadow`。根因是 `HeartPendant` 的 `SoftBurst` 凹形徽章 `Surface` 设置了 `shadowElevation = 4.dp`，真机 GPU 为强凹形轮廓生成阴影耗时数秒导致主线程等待帧提交超时。将挂件徽章 `shadowElevation` 设为 `0.dp`（保持 Material 3 Expressive 扁平形状风格）后启动正常，无 ANR。
- 顶栏控件间距：`PageTitle` actions 行由 `-8dp` 改为 `0dp` 槽间距；`FilledTonalIconButton` 48dp 触控槽内 40dp 视觉形状的实际可见间距变为 8dp，右控件仍靠 trailing 固定，左控件左移。同步更新 `PageHeaderAndDetailBarRobolectricTest` 断言 8dp。
- 弹性绳挂件（`HeartPendant.kt`）：
  - 去掉绳顶的圆环绘制，仅保留从顶部锚点到徽章的弹性绳。
  - 触发阈值由固定 132dp 改为当前页面可用高度的 50%（`heightDp * 0.5f`），进度按静止平衡位置到触发距离归一化。
  - 新增 `previewContent` 槽位，拖动过程中把 0..1 拉距进度传给页面；未达阈值时顶部心动页以轻量预览层从顶部慢慢滑出（`smoothstep` 进度 × 页面高度 22%，上限 132dp），松手未触发则收回。
  - 达到阈值时通过 `onPullOpen(initialVelocityDp, previewProgress)` 传出挂件当前向下速度（平滑后的 `velY`，上限 2400dp/s）及触发进度，长按触感反馈保留。
- 心动页掉落（`HeartModePage.kt`）：新增 `HeartModePreviewOverlay` 预览层；`HeartModePageOverlay` 接收 `startPreviewProgress` 与 `initialVelocityDp`，从预览位置起跳，按恒定重力 4800dp/s² 与挂件初速度解算自由落体时长及二次缓动，使快甩时页面明显更快落下；落地后将冲击速度按比例映射为较小的弹簧初速度（90–280dp/s），保留轻微回弹并停在底部播放器/导航上方。
- 接入（`ExpressiveApp.kt`）：记录触发时的预览进度与初速度并传给 `HeartModePageOverlay`；宽屏/手机两套布局均在挂件层中嵌入对应 `bottomInset` 的 `HeartModePreviewOverlay`，返回键/切页仍通过 `closeHeartPage` 收起。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:compileDebugKotlin`、`:expressive-ui:compileDebugUnitTestKotlin`、`:androidApp:assembleDebug` 通过；同步更新既有测试的顶栏间距与挂件拖动距离。按用户要求未在真机做功能自测，直接覆盖安装到 PLK110 由用户查看效果；未升版本号、未发 GitHub release。

## 47. 挂件短触不触发预览、按住拖动时绳子上端改接页面底边（未升版，2026-12-25）

- 短触不滑出页面：`HeartPendant` 新增 220ms 按住解锁阈值（`PENDANT_PREVIEW_HOLD_MS`）与 `previewUnlocked` 状态；拖动时间不足 220ms 就松手时 `pullProgress` 直接清零，不渲染预览页；按住或持续拖动满 220ms 后才按当前拉距显示心动页预览。若短促快甩直接越过 50% 触发线，仍可按速度打开页面，但 `startPreviewProgress` 传 0，页面从顶部隐藏位置开始掉落，不会突然从预览位置出现。
- 绳子上端跟随页面底边：提取共享 `heartModePageHeight` 与 `heartModePeekDp`，`HeartPendantOverlay` 接收 `previewBottomInset` 并计算与预览页一致的底部露出高度；Canvas 绘制绳子时锚点 y 使用页面底边位置（未显示预览时为 0），徽章摆动参考系同步使用页面底边，绳子随页面滑出自然接在页面底边。手机端由 `ExpressiveApp` 传入 `previewBottomInset = bottomOverlayInset`，与预览页高度保持一致；宽屏默认 0。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:compileDebugKotlin`、`:expressive-ui:compileDebugUnitTestKotlin`、`:androidApp:assembleDebug` 通过；按用户要求未做真机自测，直接覆盖安装到 PLK110 由用户查看效果；未升版本号、未发 GitHub release。

## 48. 心动页/预览页影子随下移逐渐显现（未升版，2026-12-25）

- 问题：心动预览页与掉落页的 `Surface` 直接设置了固定 `shadowElevation`（预览 10dp / 掉落 12dp），页面刚露出顶部一丝时阴影就以全强度出现，观感生硬。
- 调整（`HeartModePage.kt`）：新增共享 `HeartPageShadowElevation = 12.dp` 与 `heartPageShadowReveal(pageHeight, visibleHeight)`，把阴影强度按“当前可见页面高度 / 页面总高度”从 0 线性渐变到 12dp；移除两个 `Surface` 上的固定 `shadowElevation`，改在各自 `graphicsLayer` 中设置 `shape = HeartPageShape` 与动态 `shadowElevation`。
- 预览页（`HeartModePreviewOverlay`）：可见高度为 `heartModePeekDp(...)`，影子随页面从顶部滑出按比例增强；掉落页（`HeartModePageOverlay`）：在 `graphicsLayer` 内直接读取 `dropOffset.value` 计算 `pageHeight + offset`，自由落体过程中随页面下移逐步显现影子，落地回弹阶段保持满强度，且与预览页交接时阴影强度连续。
- 验证：`:expressive-ui:ktlintCheck`、`:androidApp:assembleDebug` 通过；按用户要求未真机自测，直接覆盖安装到 PLK110 由用户查看效果；未升版本号、未发 GitHub release。

## 49. 挂件未触发掉落松手时的心动页加速缩回动画（未升版，2026-12-25）

- 问题：持有预览页但未达到 50% 触发距离时松手，原实现直接把 `pullProgress` 清零并停止渲染 `previewContent`，心动页在顶部瞬间消失。
- 调整：`HeartModePreviewOverlay` 参数改为 `peekFraction`（0..1 的最大露出比例），`HeartPendant.kt` 负责把拖动进度经 `heartPagePeekFraction` 映射后传入；新增 `retracting`、`retractStartFraction`、`retractFraction` 状态和 `LaunchedEffect(retracting)` 帧循环。未触发松手/取消时记录当前露出比例并开始缩回：`remaining = start * (1 - t²)`，持续时长 `120 + 240 * startFraction` 毫秒，从静止（t=0 速度 0）开始逐渐加速向上移动，到达顶部时页面与影子同时完全消失。
- 预览页 `HeartModePreviewOverlay` 按 `heartModeMaxPeekDp * peekFraction` 计算露出高度，影子仍随露出高度渐变；缩回过程中绳子顶部锚点继续跟随页面底边向上移动，徽章摆动参考系同步更新。缩回期间若再次按住挂件，会取消缩回并按新的拖动/按住计时重新开始。
- 验证：`:expressive-ui:ktlintCheck`、`:androidApp:assembleDebug` 通过；按用户要求未做真机自测，直接覆盖安装到 PLK110 由用户查看效果；未升版本号、未发 GitHub release。

## 50. 挂件加大易按、每日精选卡片五封面扇形轮播（未升版，2026-12-25）

- 挂件尺寸（`HeartPendant.kt`）：`PENDANT_BADGE_SIZE_DP` 由 34f 调至 42f、`PENDANT_TOUCH_SIZE_DP` 由 48f 调至 56f，心形图标由 17dp 调至 21dp；静置/弹性、锚点位置与拉距规则不变，触控区更大更好按。
- 每日精选卡片（`HomeScreen.kt`）：移除封面下方原 `supporting` 小字（歌单副标题/艺人）及其计算逻辑，`DailyFeatureCard` 不再接收 `note`；封面由单张大图改为 `FannedCoverDeck` 五张封面扇形（调研单手展开扑克牌效果：卡片沿弧线排布、下缘收拢、上缘展开、相邻重叠并带旋转）。
  - 布局参数：卡片 88×114dp（圆角 14dp），槽位角度 -22/-11/0/11/22°，水平偏移 -82/-41/0/41/82dp，纵向偏移 18/9/5/9/18dp；以 290dp 基准宽度自适应缩放（0.82–1 倍），右侧卡片压在左侧之上；每张卡带 4dp 阴影、主题色细描边和占位底色。
  - 轮播数据：`DailyFeatureCard` 用 `LinkedHashSet` 收集歌单封面 + 歌单内所有歌曲封面去重；`FannedCoverDeck` 每 3200ms 将 `cycle` 前进一位，五个槽位按 `(cycle + slot) % covers.size` 轮换展示全部封面；每张卡用 `AnimatedContent` 做 340ms 淡入+缩放、240ms 淡出+缩放；`LocalReduceMotion` 开启或仅 1 张封面时停止自动轮播。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:compileDebugKotlin`、`:expressive-ui:compileDebugUnitTestKotlin`、`:androidApp:assembleDebug` 通过；按用户要求未做真机自测，直接覆盖安装到 PLK110 由用户查看效果；未升版本号、未发 GitHub release。

## 51. 心动挂件跟随现实重力倾斜（未升版，2026-12-25）

- 传感器接入（`HeartPendant.kt`）：通过 `SensorManager` 优先使用 `TYPE_GRAVITY`，无重力传感器时回退 `TYPE_ACCELEROMETER`（`SENSOR_DELAY_GAME`，主线程 `Handler` 回调）；低通滤波（重力传感器时间常数 45ms、加速度计 120ms）后按屏幕 `display.rotation` 将设备自然坐标的传感器值重映射为屏幕坐标下的“现实重力向下”方向（`ROTATION_0/90/180/270` 与 Android 标准 accelerometer→screen 变换一致）。
- 方向与强度：将屏幕重力方向限制在相对屏幕向下 ±78° 内（避免倒置/极端角度把挂件甩出顶部），并随屏幕平面投影强度在 42%–100% 之间调节有效重力；机身接近水平时方向平滑回正到屏幕向下、有效重力降到最低，避免方向抖动。
- 物理与动画：重力加速度改为动态向量 `g * strength * (dirX, dirY)`；平衡位置与绳长随重力实时计算（`rest + g*strength/stiffness`），静置时挂件和绳子按重力方向倾斜，平放时绳子略收短。传感器回调仅在方向和强度变化超过阈值（1.5° / 0.03）且未拖动、未在模拟时唤醒帧循环；模拟接近动态平衡点后停止并吸附到当前重力的平衡位置，省电。徽章旋转跟随绳摆角系数 0.28→0.45、限幅 24°→32°，倾斜更明显。注册/反注册绑定 `Lifecycle` 的 `ON_RESUME` / `ON_PAUSE`，挂件离开组合时自动解绑。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:testDebugUnitTest --tests "...pendantPullOpensHeartModePageAndCloseDismissesIt"`、`:androidApp:assembleDebug` 通过；按用户习惯直接覆盖安装到 PLK110 由用户查看效果；未升版本号、未发 GitHub release。

## 52. 每日精选随机按键对齐播放键高度与播放键自适应宽度（未升版，2026-12-25）

- `HomeScreen.kt`：`HeroCard` 抽离 `HeroActionHeight = 48.dp`、`HeroActionSpacing = 12.dp`、`HeroRowMinWidth = 148.dp`。每日精选的随机按钮（`HeroSecondaryButton`）显式设为 48dp 圆形容器、图标 20→22dp，与播放主按钮高度一致；播放主按钮保持 `heightIn(min = 48.dp)` 并把横向内边距调至 12dp。
- 防重叠/过近：操作行 `Row` 改为 `fillMaxWidth()`，播放键使用 `Modifier.weight(1f)` 自适应剩余长度、文本单行省略；随机按钮固定 48dp，按钮间距由 8dp 调至 12dp；窄宽堆叠阈值由 120dp 提高到 148dp，堆叠时播放键占满行宽、随机按钮居中，避免紧贴或挤压。
- 验证：`:expressive-ui:ktlintCheck`、`:androidApp:assembleDebug` 通过；按用户要求直接覆盖安装到 PLK110 由用户查看效果；未升版本号、未发 GitHub release。

## 53. 心动模式页面关闭时加速缩回顶部动画（未升版，2026-12-25）

- `HeartModePage.kt`：`HeartModePageOverlay` 新增 `closing: Boolean` 与 `onCloseFinished` 参数；关闭时在 `LaunchedEffect(closing)` 中用 `dropOffset.animateTo(-pageHeightPx)` 把页面向上移出顶部，缓动为 `fraction²`（从静止开始逐渐加速缩回），时长按当前可见比例在 180–340ms 之间；`graphicsLayer` 的阴影随可见高度同步渐隐；动画完成后才调用 `onCloseFinished` 卸载页面；减少动效模式直接归位后卸载；若在掉落过程中关闭，则从当前偏移量接管并取消未完成的掉落/回弹动画。
- `ExpressiveApp.kt`：新增 `heartPageClosing` 状态，把原来直接移除页面的 `closeHeartPage()` 拆成 `requestCloseHeartPage()`（关闭按钮、返回键、切 Tab/路由变化统一触发）和 `finishCloseHeartPage()`（动画结束后清理 `heartPageVisible` 与启动参数）；两处 `HeartModePageOverlay` 传入 `closing` / `onClose` / `onCloseFinished`。关闭动画期间返回键仍优先消费，不会穿透到底层页面。
- 验证：`:expressive-ui:ktlintCheck`、挂件开初心动页并关闭的回归单测（`pendantPullOpensHeartModePageAndCloseDismissesIt`）、`:androidApp:assembleDebug` 通过；按用户习惯直接覆盖安装到 PLK110 由用户查看效果；未升版本号、未发 GitHub release。

## 54. 修复封面内存缓存淘汰触发 ConcurrentModificationException 导致封面不显示（未升版，2026-12-25）

- 根因：`MusicCache.memoryImages` 是 `accessOrder = true` 的 `LinkedHashMap`，原 `memoryPut()` 在淘汰时用 `memoryImages.keys.iterator()` 迭代，同时用 `memoryImages[eldestKey]` 取值扣减字节数。访问顺序模式下 `get()` 会修改链表并递增 modCount，导致迭代器抛 `ConcurrentModificationException`；此异常发生在 `MusicCache.image()` 成功解码后的写内存缓存入阶段，直接穿透 `ImageRepository.loadImage()` 与 `AuthoredArtwork`，被 `CoverArt` 的 `runCatching` 吞掉后回退成占位音符图。缓存达到 128 条或 36MB 后每次新封面（切歌、底部播放器、列表/专辑/歌单）都会触发，且异常前已执行 `put` 使 map 继续膨胀、无法完成淘汰，表现为“明明缓存过还是空白、播放页切歌最严重”。
- 修复：新增 `ImageMemoryLru<T>`（`androidApp`），用独立锁保护 access-order LRU；淘汰时通过 `entries.entries.iterator()` 的 `entry.value` 读取占用字节并用 `Iterator.remove()` 移除最旧项，不再在迭代中 `get()`；`MusicCache` 改用该封装，清理缓存/内存时同样走其线程安全 `clear()`。保留原有 128 条 / 36MB 上限与 LRU 语义。
- 新增回归测试 `ImageMemoryLruTest`：覆盖超过条目上限淘汰不抛异常且保留最新项、按字节上限连续淘汰与超大单图不入缓存、同 key 替换不泄漏字节计数。
- 验证：`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest --tests ImageMemoryLruTest --tests CacheEvictionPolicyTest`、`:androidApp:assembleDebug` 通过；直接覆盖安装到 PLK110 由用户查看效果；未升版本号、未发 GitHub release。

## 55. 1.4.0-pre.11-expressive 发布（首页/顶栏/心动挂件与心动页/封面修复汇总，2026-12-25）

- 版本：`androidApp/build.gradle.kts` `versionCode` 91 → 92，`versionName` `1.4.0-pre.10-expressive` → `1.4.0-pre.11-expressive`，`README.md` 同步；汇总 pre.10 之后的提交 `ca39c23`（首页头部与双卡片改版、二级页顶部空白修复）、`d2a7019`（顶栏与播放页右上控件 MaterialShape 随机形变并暂隐心动卡片）、`b33503d`（顶栏控件间距与弹性绳心动挂件）、`baa5dbc`（挂件 ANR 修复与拉绳预览/初速度掉落）、`0c90999`（短触不预览、绳子上端接页面底边）、`1d74ef9`（影子渐变）、`ae005d3`（松手缩回）、`dfe1cde`（挂件加大、每日精选五封面扇形轮播）、`fde7914`（挂件现实重力倾斜）、`fda5762`（随机键对齐高度与播放键自适应）、`5892249`（心动页关闭缩回动画）、`27dbe9d`（封面缓存淘汰 CME 修复）；同时沿用 pre.10 的统计柱状图修复与最近搜索药丸/泡泡破裂动画。
- Release 构建：`:androidApp:assembleRelease` 成功（R8 压缩优化 + `lintVitalRelease` 0 errors / 0 warnings）；unsigned APK 经 `zipalign -p 4` 对齐后使用 Android 调试证书（别名 `androiddebugkey`，证书 SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa`，与 pre.6~pre.10 一致）签名。
- 产物：`dist/ASMusic-1.4.0-pre.11-expressive-arm64.apk` 24,103,600 B、SHA-256 `b8b38777b5b386ad7ac57f3130647d62867bea1f8465d96e6713dd1f9c320976`；`aapt2 dump badging` 确认 `versionCode=92` / `versionName=1.4.0-pre.11-expressive` / `native-code=arm64-v8a`；`apksigner verify` 确认 v2 / v3 签名通过。生成源码快照 `ASMusic-1.4.0-pre.11-expressive-source.zip`，更新 `dist/RELEASE_NOTES.md` 与 `dist/SHA256SUMS.txt`。
- 真机：Release APK 经 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（Android 17 / API 37）成功并保留数据；`dumpsys package com.asmusic.app.expressive` 确认 `versionCode=92`、`versionName=1.4.0-pre.11-expressive`、`lastUpdateTime=2026-12-25 22:29:35`。按用户要求未做功能自测，等待用户自行验收。
- 发布：提交并推送 `origin main` 与 tag `v1.4.0-pre.11-expressive`，在 GitHub 创建 pre-release 并上传 APK、源码快照与 `SHA256SUMS.txt`：https://github.com/lwhhz/ASMusic-Expressive/releases/tag/v1.4.0-pre.11-expressive 。

## 56. 首页新碟/排行榜收敛与“查看全部”二级页（2026-12-25）

- 首页“新碟上架”改为最多 4 张（`homeAlbumPreview()`，新碟为空回退 `newReleases`，按 `stableKey` 去重）；“排行榜”从横向滚动卡片改为与新碟一致的响应式网格 `playlistGridRows`，同样只展示前 4 个（`homeChartPreview()`）；两处分区右侧动作由固定切换发现页改为“查看全部”。
- 新增路由 `AppRoute.NewAlbums` / `AppRoute.Charts` 与 `CatalogListScreens.kt`：`NewAlbumsScreen` 首次加载 24 条、滑动到底自动加载下一页、去重/错误重试/刷新/空态/“已展示全部新碟”提示，点击进入 `AlbumDetail`；`ChartsScreen` 展示全量 `catalog.charts()` 网格，点击进入 `PlaylistDetail`。两页共用 `CatalogListScaffold`（`DetailTopBar` + 标题副标题 + 响应式列数 + 底部播放器避让）与共享的 `playlistGridRows`。
- 目录接口分页：`CatalogPort.newAlbums(offset, limit)`、`MusicBridge.newAlbums(offset, limit)`、`MusicApi.newAlbums(offset, limit)`；`NeteaseDirect` 将 offset/limit 传入 `/api/album/new`（limit 限幅 1..100），`MusicBridgeImpl` 以 `newalbum`（默认 12 条）与 `newalbum:$offset:$limit` 分别缓存，`NeteaseApi` 代理路径保持返回 null 回退；`FakeMusicPorts` 同步支持切片。
- 测试：新增 `CatalogPagesRobolectricTest`（3 项：预览数量与去重上限 4；查看全部→新碟分页至第 30 条并进入专辑页；查看全部→完整 8 个榜单并进入歌单页）。`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（185 项）、`:androidApp:testDebugUnitTest`（416 项）、`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:androidApp:assembleDebug` 全部通过；Debug APK 已覆盖安装到 PLK110 并启动确认进程存活，未自测界面，待用户验收。

## 57. 热门推荐“查看全部”与 1.4.0-pre.12-expressive 发布（2026-12-25）

- 首页“热门推荐”与“新碟上架 / 排行榜”统一：`TodayUi.homeHotPreview()` 去重后取前 4 个；分区标题新增“查看全部”按钮并跳转新路由 `AppRoute.HotPlaylists`；首页三项均只展示 4 个，热门推荐与榜单为与新碟一致的响应式网格。
- 新增 `HotPlaylistsScreen`，并把 `NewAlbumsScreen` 与新页面收敛为通用 `PagedCatalogScreen`：首次请求 24 条，滑动到列表底部自动加载下一页（`loadPage(items.size, 24)`），按 `stableKey` 去重，支持首次失败重试、加载更多失败重试、空态与“已展示全部…”提示；热门推荐点击进入 `PlaylistDetail`。
- 目录层：`CatalogPort.hotPlaylists(offset = 0, limit = 12)` 与 `MusicBridge.hotPlaylists(offset, limit)`、`MusicApi.hotPlaylists(offset, limit)`；`NeteaseDirect` 请求 `/api/personalized/playlist?limit=...&offset=...`（limit 限幅 1..100），`NeteaseApi` 代理路径同步支持分页，`MusicBridgeImpl` 以 `hotplaylists`（offset=0, limit=12 兼容旧缓存）或 `hotplaylists:$offset:$limit` 缓存，`LegacyMusicAdapter` 新增 CatalogPort 透传，`FakeMusicPorts` 按切片返回。
- 测试：`CatalogPagesRobolectricTest` 扩到 4 项（首页三项预览上限 4；热门推荐查看全部分页至第 30 条并进入歌单详情；新碟上架分页；排行榜完整列表），`:expressive-ui:testDebugUnitTest` 共 186 项、`:androidApp:testDebugUnitTest` 共 416 项全部通过；`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:assembleRelease` 通过，`lintVitalRelease` 0 errors / 0 warnings。
- 版本与产物：`androidApp/build.gradle.kts` `versionCode` 92 → 93、`versionName` `1.4.0-pre.11-expressive` → `1.4.0-pre.12-expressive`，`README.md` 同步；`dist/ASMusic-1.4.0-pre.12-expressive-arm64.apk` 24,115,888 B、SHA-256 `2275370232cbd98a23e90ce403aa152a48128e9ab779d9b62453d7a6a64dfe10`，`aapt2` 确认 `versionCode=93` / `versionName=1.4.0-pre.12-expressive` / `arm64-v8a`，`apksigner verify` v2 / v3 通过；同步生成源码快照、更新 `dist/RELEASE_NOTES.md` 与 `dist/SHA256SUMS.txt`。
- 真机与发布：Release APK 通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（`versionCode=93`、`versionName=1.4.0-pre.12-expressive`、`lastUpdateTime=2026-12-25 23:15:27`）并保留数据，未做功能自测；提交并推送 `origin main` 与 tag `v1.4.0-pre.12-expressive`，GitHub pre-release 上传 APK、源码快照与 `SHA256SUMS.txt`：https://github.com/lwhhz/ASMusic-Expressive/releases/tag/v1.4.0-pre.12-expressive 。

## 58. 更名 Explayer、正式签名与 1.4.0 正式发布（2026-12-25）

- 品牌与包名：应用名、关于页、设置页、播放页副标题、个人页页脚、剪贴板标签、海报默认水印、下载目录（Music/Explayer）与构建/测量脚本统一改为 Explayer；`applicationId` 由 `com.asmusic.app.expressive` 改为 `com.explayer.app`，`namespace` 保持 `com.kyant.backdrop.catalog` 不变；`settings.gradle.kts` 的 `rootProject.name` 改为 `Explayer`；README 同步更新为 Explayer 1.4.0。由于包名变化，新包与旧 ASMusic Expressive 为两个独立应用，数据空间不互通。
- 版本与签名：`versionCode` 93 → 94、`versionName` 收敛为 `1.4.0`；按既有约定生成本地 release keystore `keys/appstore-release.jks`（RSA 4096、别名 `appstore`、CN=Explayer，PKCS12，有效期 10000 天），密码写入被忽略的 `local.properties`，未进入仓库；`signingConfigs.release` 显式启用 v2 与 v3 签名方案，keystore 存在时 `assembleRelease` 自动签名。
- 验证：`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（186 项）、`:androidApp:testDebugUnitTest`（416 项）全部通过；`:androidApp:assembleRelease` 通过（R8 + `lintVitalRelease` 0 errors / 0 warnings）；`aapt2 dump badging` 确认 `package=com.explayer.app`、`versionCode=94`、`versionName=1.4.0`、`application-label=Explayer`、`native-code=arm64-v8a`；`apksigner verify --verbose --print-certs` 确认 v2 / v3 均通过，签名证书 SHA-256 为 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。
- 产物与真机：`dist/Explayer-1.4.0-arm64.apk` 24,105,333 B、SHA-256 `1df5a61b4894c5040bce743ad21932c2dc03851469b9319d87a1d0a5a7bef64b`；`adb -s 3B15AV00WL600000 install -r` 首次安装到 PLK110 成功（`versionCode=94`、`versionName=1.4.0`、`firstInstallTime=2026-12-25 23:35:35`），启动后进程存活；按用户要求未做功能自测。
- 发布：GitHub 仓库 `lwhhz/ASMusic-Expressive` 更名为 `lwhhz/Explayer`，本地 `origin` 同步更新；提交并推送 `main` 与 tag `v1.4.0`，创建正式 Release（非 pre-release，Latest）https://github.com/lwhhz/Explayer/releases/tag/v1.4.0 ，上传 APK、源码快照与 `SHA256SUMS.txt`；原 `v1.4.0-pre.5-expressive` 至 `v1.4.0-pre.12-expressive` 共 8 个 pre-release 全部转为 draft（非公开）。


## 59. 心动页开启/关闭合并为单个切换按钮（未升版，2026-12-26）

- 按用户要求，挂件下拉的心动页主操作由「开启心动 / 心动模式进行中 + 按钮下方文字按钮『退出心动模式』」改为单个切换按钮：未登录「登录开启」仍跳转账号页；已登录未开启为「开启心动」（primary / onPrimary + PlayArrow）；进行中按钮文字变为「退出心动模式」（surfaceContainerHigh / onSurface + Favorite），再次点击直接退出心动模式；移除按钮下方的文字退出按钮，开启 / 退出 Snackbar 提示保留。
- 验证：新增 `heartModePageSingleButtonTogglesHeartModeWithoutSecondaryExitText`（Robolectric，断言进行中只保留一个退出按钮、退出后恢复开启且无残留文字）；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（32 套件 / 204 项）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease` 全部通过（R8 + `lintVitalRelease` 0 errors / 0 warnings）。release 包（versionCode 94 / 1.4.0，未升版）通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110 并启动存活，未做功能自测，由用户验收。

## 60. 快捷页（软件内仍名心动模式）顶部 Expressive Hero 条与动态胶囊（未升版，2026-12-26）

- 按用户第 2 项要求（「快捷页」仅为对话称呼，软件内名称与胶囊文案不改），在挂件下拉页顶部胶囊区与封面之间新增 `QuickHeroStrip`（`HeartModePage.kt`）。参照知识库 `02-Components/carousel.md` 的 Hero 布局尺寸：项圆角 28dp、项间距 8dp、小项宽 56dp、条左右内边距与页面内容对齐 24dp、条顶部距胶囊行 12dp；卡片高 112dp。选中项展开为大卡（`surface` 容器、`MaterialShapes.SoftBurst` + `primary` 48dp 图标徽章、`titleLargeEmphasized` 标题 + `bodyMedium` 副标题）；未选中项收为 56dp 小卡（`surfaceContainerHigh` + 圆形图标徽章）。宽度切换使用 spring（dampingRatio 0.78 / stiffness 380），`LocalReduceMotion` 时改用 `snap()`。条目以 `selectable(role = Role.Tab)` 暴露选中语义与读屏描述「{标题}，第 N 项，共 M 项」。
- 尺寸规则：多个 hero 时大卡宽 = 可用宽 − 8dp − 56dp（411dp 宽屏为 299dp）；仅 1 个 hero 时宽 = 可用宽（上限 360dp）。Hero 数据模型 `QuickHeroItem(id, title, supporting, icon)` 为数据驱动，当前仅注册第 1 个心动模式 hero（`HEART_QUICK_HERO_ID`，`heartQuickHero`，`Icons.Rounded.Favorite`），`rememberSaveable` 保存选中 id，后续个人歌单 hero 可直接追加。
- 动态胶囊：`HeartPageTopChrome` 改为接收当前选中的 `QuickHeroItem`，胶囊显示其 `icon` 与 `title`（心动 hero 即「心动模式」+ 心形；后续切到专辑 / 歌单 hero 时显示专辑名称与专辑图标；外层 `weight(1f)` + 单行省略，长名称不挤压关闭按钮）；拖拽预览 `HeartModePreviewOverlay` 使用默认心动 hero 标题。页面主体位于 hero 条下方并保留间距：非紧凑布局在 `weight(1f)` 占位后固定 24dp，紧凑滚动布局顶部 16dp。
- 验证：新增 `QuickHeroStripRobolectricTest`（2 项：单心动 hero 选中态、360dp 大卡与胶囊文案；切换第二个专辑 hero 后胶囊切换为专辑名称、大/小卡宽度 299dp / 56dp 互换）与 `ExpressiveAppRobolectricTest.heartPageShowsQuickHeroStripBetweenCapsuleChromeAndCover`（校验 hero 条位于胶囊下方、封面上方，且与封面间距 ≥ 24dp）。`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（33 套件 / 207 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease` 全部通过；release 包（versionCode 94 / 1.4.0，未升版）通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110 并启动存活，未做功能自测，由用户验收。
## 61. 快捷页 Hero 条新增「加号」与只读个人歌单模块（未升版，2026-12-26）

- 按用户第 3 项要求，在挂件下拉页 `QuickHeroStrip` 的心动模式 hero 之后追加 `QuickHeroAddCard` 加号卡（56×112dp、`surfaceContainerHigh`、40dp 圆形 `Add` 徽章、读屏「添加自定义模块」）；存在后续项或加号时心动大卡宽按「可用宽 − 8dp − 56dp」收起（411dp 宽屏 299dp），`QuickHeroStrip` 由横向滚动改为 `LazyRow`，选中项变化时自动滚动到选中位置（减少动效时直接跳转）。
- 加号打开 `HeartHeroPlaylistPickerSheet`（`ModalBottomSheet`，标题「添加个人歌单」，说明「选择一个个人歌单作为自定义模块，支持本地歌单、在线歌单和文件夹歌单。」）：并发加载 `library.personalPlaylists()` 与 `library.localPlaylists()`，合并展示在线歌单、本地歌单、文件夹歌单与导入歌单；已添加的歌单不重复出现，全部添加 / 无歌单 / 加载中 / 加载失败各有提示；每行显示 44dp 封面、名称与「N 首歌曲 · 来源」副文案（来源区分本地歌单 / 文件夹歌单 / 导入歌单 / 网易云歌单 / 在线歌单等）。
- 个人歌单 Hero：新增 `HeartHeroPlaylist.kt`——`quickHeroIdForPlaylist`（`playlist-hero:{stableKey}`）、`playlistQuickHero`（图标 `Icons.Rounded.Album`，标题为歌单名）、`PlaylistHeroBody`（本地 / 文件夹 / 导入歌单走 `library.localPlaylistTracks`，在线歌单走 `catalog.playlistDetail`，带加载与失败重试）。选中后顶部胶囊随当前 hero 变为歌单图标 + 歌单名称；下方内容切换为完整可滚动的歌单页 `PlaylistHeroContent`（`LazyColumn`，头部 112dp 封面、标题、歌曲数与来源元信息），仅保留「播放全部」与「随机播放」两个按钮（分别调用 `controller.playAll` / `controller.shuffleAll`），曲目行点击 `playFrom` 播放，显示序号或当前播放状态标记、48dp 封面、标题 / 歌手 · 专辑、时长；不提供编辑、重命名、删除、更多操作或下载按钮。切回心动模式 hero 仍显示原开启 / 退出心动内容。
- 持久化：`UiPreferences.heartPageHeroPlaylistKeys: List<String>`（`SettingsPort.setHeartPageHeroPlaylistKeys`，`FakeMusicPorts` 同步），`LegacyMusicAdapter.ExpressivePrefs` 新增 `heart_page_hero_playlists`（SharedPreferences，`\n` 分隔），`AppController.addHeartPageHeroPlaylist` 去重追加；重启后按保存顺序恢复个人歌单 hero（无效 key 忽略），选中失效时回退到心动模式 hero。
- 验证：新增 `HeartHeroPlaylistTest`（3 项：稳定 key / hero id、Album 图标与各来源副文案、空歌单）与 `QuickHeroStripRobolectricTest.addCardFollowsSingleHeartHeroAndInvokesAdd`；新增 `heartHeroAddCardOpensPersonalPlaylistPickerAndAddsReadOnlyPlaylistPage`（覆盖加号 → 选择器 → 添加本地歌单 → 胶囊 / hero 选中态 / 偏好持久化 / 只读页不含编辑与下载语义 / 播放全部与随机播放）与 `savedOnlinePlaylistHeroRestoresSwitchesCapsuleAndReturnsToHeartHero`（覆盖在线歌单 hero 持久化恢复、切换胶囊、随机播放与切回心动 hero）。`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（34 套件 / 213 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过；release 包（versionCode 94 / 1.4.0，未升版）通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110 并启动存活，未做功能自测，由用户验收。
## 62. 自定义 Hero 长按管理、随机徽章形状与九边曲奇统一（未升版，2026-12-26）

- 长按管理：`QuickHeroStrip` 新增 `onManage`，`QuickHeroCard` 改为 `combinedClickable`（保留 `Role.Tab`、`selected` 语义与读屏描述，长按动作标签「管理自定义模块」）。长按任意 hero 卡打开 `HeartHeroManageDialog`（`AlertDialog`，标题「管理自定义模块」，testTag `heart-hero-manage-dialog`），说明「心动模式固定在最前。调整自定义模块的顺序，或移除不再需要的模块。」，列出全部自定义歌单 hero：头像使用各自徽章形状 + 歌单图标、标题与副文案，右侧「上移 / 下移 / 移除」图标按钮（边界位置对应按钮禁用，读屏文案「上移「歌单名」」「下移「歌单名」」「移除「歌单名」」，无自定义 hero 时给出点击加号添加的提示）。`AppController` 新增 `moveHeartPageHeroPlaylist(stableKey, delta)` 与 `removeHeartPageHeroPlaylist(stableKey)`（移除时同步清理徽章形状）；所选 hero 被移除后 `LaunchedEffect(heroes)` 自动把选中项归一化回心动模式。
- 随机徽章形状：`ExpressiveShapes` 新增 `HeroBadgeShape`、`heroBadgeShapes`（10 个池：四边 / 六边 / 七边 / 十二边曲奇、Puffy、蓬松菱形、斜切、阳光、SoftBurst、四叶草；不含心动模式固定的九边曲奇）、`randomHeroBadgeShape(excludeIds, random)`、`resolveHeroBadgeShape(shapeId, key)` 与 `heroBadgeShapeById`。`AppController.addHeartPageHeroPlaylist` 新增时优先从其他自定义 hero 未使用的形状里随机挑选并写入 `UiPreferences.heartPageHeroPlaylistShapes`（`stableKey -> 形状 id`）；`LegacyMusicAdapter` 新增 SharedPreferences key `heart_page_hero_playlist_shapes`（按行 `stableKey=shapeId` 编解码），旧数据无映射时用歌单 key 做稳定哈希兜底，重启不重新随机。`QuickHeroItem` 新增 `badgeShape`，歌单 hero 选中大卡的 48dp 图标徽章改为按各自的 `badgeShape` 裁剪。
- 九边曲奇统一：心动模式 hero 卡片的图标徽章（`heartQuickHero.badgeShape = MaterialShapes.Cookie9Sided`）、心动页封面右上角心形角标、心动模式挂件徽章（`HeartPendant.badgeShape`）与音乐库「我喜欢的音乐」卡片图标徽章（`LibrarySections.LikedCard`）全部由 `MaterialShapes.SoftBurst` 改为 `MaterialShapes.Cookie9Sided`。
- 验证：`HeartHeroPlaylistTest` 扩至 7 项（形状池去重且不含九边曲奇、随机优先未使用形状与池耗尽回退、已存形状解析与旧数据稳定兜底、`playlistQuickHero` 携带徽章形状）；`ExpressiveAppRobolectricTest` 新增 `heartHeroLongPressOpensManageDialogReordersAndRemovesCustomHeroes`（长按打开弹窗 → 首项上移按钮禁用 → 下移后偏好顺序更新且 hero 选中态与编号跟随 → 移除当前选中 hero 回退心动模式并清理对应形状 → 移除其余项后仅保留所剩形状映射 → 点「完成」关闭弹窗），并在添加歌单测试中断言新 hero 写入合法随机形状。`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（34 套件 / 218 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过；release 包（versionCode 94 / 1.4.0，未升版）通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（lastUpdateTime 2026-12-26 14:53:41）并冷启动存活，未做功能自测，由用户验收。
## 63. Hero 点击圆角修复、选中持久化、徽章跟随封面形状与挂件物理恢复（未升版，2026-12-26）

- 点击反馈圆角：`QuickHeroCard` 的 `combinedClickable` 与 `QuickHeroAddCard` 的 `clickable` 之前补 `.clip(QuickHeroShape)`（与卡片相同的 28dp 圆角），点击 / 长按指示层不再以直角矩形溢出卡片圆角（收起态与展开态一致）。
- 选中 Hero 持久化：`UiPreferences` 新增 `heartPageHeroSelectedId`（默认 `HEART_PAGE_DEFAULT_HERO_ID = "heart"`），新增 `SettingsPort.setHeartPageHeroSelectedId`、`FakeMusicPorts` 同步实现、`AppController.selectHeartPageHero(heroId)`；`LegacyMusicAdapter` 以 SharedPreferences key `heart_page_hero_selected_id` 持久化并在 `combine` / `currentPreferences` 同步。`HeartModePageContent` 打开时从偏好恢复选中 hero，点击 hero 与加号选择歌单添加后立即写回偏好；失效选中项只在歌单 hero 列表加载成功（`LoadState.Success`）后归一化回心动模式并写回，避免加载中误回退。关闭再打开、转屏重建后停留在上次选中的自定义歌单 hero。
- 徽章形状跟随歌单封面：撤销上一轮「新增 hero 随机 MaterialShape」方案（移除 `ExpressiveShapes.HeroBadgeShape` / `heroBadgeShapes` / `randomHeroBadgeShape` / `resolveHeroBadgeShape`、`UiPreferences.heartPageHeroPlaylistShapes` 及 `heart_page_hero_playlist_shapes` 读写与 `AppController` 随机逻辑）；`playlistQuickHero` 的 `badgeShape` 改为 `ExpressiveShapes.playlistCover(playlist.stableKey)`，与歌单封面（`PlaylistCover`、歌单模块头部封面、选择器封面）使用同一形状，心动模式 hero 仍为九边曲奇 `Cookie9Sided`。
- 物理挂件恢复：`HeartPendant.kt` 重构重力链路——`PendantGravityTracker` 直接以 Compose snapshot state 保存 `gravity`，显示方向改为每次传感器采样时读取 `view.display.rotation`，转屏变化时重置滤波避免旧方向缓冲；`DisposableEffect` 在 `ON_RESUME` 强制重新注册传感器（先注销再注册并重置滤波）、`ON_PAUSE` / `ON_STOP` 注销；物理唤醒改为 `LaunchedEffect(gravityTracker, dragging, anchorXDp)` 内 `snapshotFlow { gravityTracker.gravity }` 收集，取代挂在 `DisposableEffect` 中、可能捕获旧 `anchorXDp` 状态委托且不会随尺寸变化重建的 `onGravityChanged` 回调。转屏、退后台重进应用后挂件继续受真实重力摆动。
- 验证：`HeartHeroPlaylistTest` 4 项（新增本地 / 文件夹 / 在线歌单 hero 徽章跟随 `ExpressiveShapes.playlistCover`，心动模式保持 `Cookie9Sided`）；`ExpressiveAppRobolectricTest` 新增 `selectedPlaylistHeroPersistsAfterClosingAndReopeningPage` 与 `invalidSavedHeroSelectionFallsBackToHeartModeAndPersistsDefault`，并在添加歌单与长按管理测试中断言选中 id 写入偏好、移除当前选中后回退并持久化 `"heart"`。`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（34 套件 / 217 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过；release 包（versionCode 94 / 1.4.0，未升版）通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（lastUpdateTime 2026-12-26 15:10:53）并启动存活，未做功能自测，由用户验收。

## 64. 我的歌单自定义封面 MaterialShape 与 1.4.1 正式版发布（2026-12-26）

- 封面形状模型：新增 `design/PlaylistCoverShapeOption.kt`——9 个选项（`auto` 跟随歌单 + 8 个显式形状：四边 / 六边 / 七边 / 九边 / 十二边曲奇、蓬松菱形 `PuffyDiamond`、斜切 `Slanted`、阳光 `Sunny`，与播放页 `PlayerCoverShapeOption` 的显式形状一致）；`fromId` 对未知 / `null` 回退 `Auto`，`resolve(stableKey, shapeId)` 在 `Auto` 时调用 `ExpressiveShapes.playlistCover(stableKey)`；提供 `LocalPlaylistCoverShapeIds`（`stableKey -> shapeId`）与 `@Composable playlistCoverShapeFor(stableKey)` 让所有歌单封面随偏好自动重组。
- 持久化链路：`UiPreferences` 新增 `playlistCoverShapes: Map<String, String>`（默认空），`SettingsPort.setPlaylistCoverShapes` / `FakeMusicPorts` 同步；`LegacyMusicAdapter` 新增 SharedPreferences key `playlist_cover_shapes`，按行 `stableKey=shapeId` 编解码（跳过空 key / 空值 / 非法 id），在 `combine`、`readExpressivePrefs`、`updateExpressivePrefs`、`currentPreferences` 全链路贯通；`AppController` 新增 `PlaylistCoverShapeTarget(stableKey, title)`、`AppUiState.playlistCoverShapeTarget`、`openPlaylistCoverShape` / `dismissPlaylistCoverShape` / `setPlaylistCoverShape`（选 `Auto` 时删除映射，空 key 防护）。
- 入口与权限边界：`PlaylistActionRegistry.PlaylistActionTarget` 新增 `stableKey` 并由 `PlaylistManagement.kt` 的 `toPlaylistActionTarget()` 传入；本地歌单动作注册新增 `playlist-cover-shape`（文案「自定义封面形状」、`Icons.Rounded.Category`、优先级 11）；在线歌单仅当 `subscribed || EDIT_TRACKS in capabilities`（即「我的歌单」内的个人 / 收藏歌单）显示该动作并保留收藏 / 取消收藏动作，普通公开在线歌单与专辑不暴露；`ExpressiveComposition.kt` 注册 `playlist-cover-shape` handler 打开根级弹层。
- 选择弹层：重构 `PlayerCoverShapeSheet.kt` 抽出通用 `CoverShapePickerSheet(title, description, options, currentId, autoPolygon, onSelect, onDismiss)` 与 `CoverShapeItem`，保留 `PlayerCoverShapeSheet` 包装并新增 `PlaylistCoverShapeSheet(targetTitle, currentId, autoPolygon, onSelect, onDismiss)`（标题「歌单封面形状」，说明包含目标歌单名，选择后立即保存并关闭）；`ExpressiveApp.kt` 提供 `LocalPlaylistCoverShapeIds provides state.preferences.playlistCoverShapes`，并在 `AppShell` 内渲染 `PlaylistCoverShapeSheet`。
- 渲染贯通：`PlaylistCard`（歌曲库 / 首页 / 搜索等所有歌单卡）、`HeartHeroPlaylist.kt` 的 `playlistQuickHero(playlist, coverShapeId)` 徽章与只读歌单模块头部封面、`HeartHeroPlaylistPickerSheet` 行封面、`HeartModePage.kt` 读取 `LocalPlaylistCoverShapeIds` 构建歌单 Hero、`DetailScreens.kt` 的 `PlaylistDetailScreen` / `LocalPlaylistDetailScreen` 头部封面（按 `playlistCoverKey = route.playlist.stableKey` 解析，无 key 时保持原逻辑）均统一使用自定义封面形状。
- 测试：`MusicPulseAndSheetTest.playlistCoverShapeOptionsResolveAutoAndExplicitShapes` 校验 9 个唯一 id、未知值回退 `Auto`、`Auto` 解析为 `ExpressiveShapes.playlistCover`、`sunny` 解析为 `MaterialShapes.Sunny` 及与播放页选项集合一致；`PlaylistManagementRobolectricTest` 新增 `localPlaylistCustomCoverShapeSheetSavesSelectionAndResetsToAuto`（本地歌单入口 → 选择蓬松菱形写入 `local:9001 -> puffy_diamond` 并关闭 → 重开选择跟随歌单清空映射）与 `ownedOnlinePlaylistMenuCustomizesCoverShape`（个人在线歌单入口写入 `playlist:wy:<id> -> cookie6`）；`OnlinePlaylistActionsTest` 更新为个人在线歌单显示「自定义封面形状」并可打开目标弹层、收藏后的在线歌单同时出现封面形状与取消收藏动作、非个人未收藏歌单仍只显示收藏、专辑无动作；`HeartHeroPlaylistTest` 扩至 4 项并断言 Hero 徽章跟随自定义封面形状与未知 id 回退；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（34 套件 / 220 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（77 套件 / 438 项，0 失败）全部通过。
- 版本、构建与产物：`androidApp/build.gradle.kts` `versionCode` 94 → 95、`versionName` `1.4.0` → `1.4.1`，`README.md` 同步；`:androidApp:assembleRelease` 通过（R8 + `lintVitalRelease` 0 errors / 0 warnings）；`aapt2 dump badging` 确认 `package=com.explayer.app`、`versionCode=95`、`versionName=1.4.1`、`application-label=Explayer`、`native-code=arm64-v8a`；`apksigner verify --verbose --print-certs` 确认 v2 / v3 通过，证书 SHA-256 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`；产物 `dist/Explayer-1.4.1-arm64.apk` 24,166,129 B、SHA-256 `2cf51e011d72d85078098a084569a9a02992e706ed133f1f427d7ed154645e70`，并生成 `dist/Explayer-1.4.1-source.zip`、更新 `dist/RELEASE_NOTES.md` 与 `dist/SHA256SUMS.txt`。
- 真机安装：构建完成后多次执行 `adb devices -l` 均未检测到 `3B15AV00WL600000`（设备列表为空，USB 设备中无 PLK110），`adb -s 3B15AV00WL600000 install -r dist\Explayer-1.4.1-arm64.apk` 未能执行（无设备）；本轮未完成自动推送真机，需待设备重新连接后安装，未做功能自测。
- 发布：提交并推送 `origin main` 与 tag `v1.4.1`，创建正式 GitHub Release（Latest，非 pre-release）https://github.com/lwhhz/Explayer/releases/tag/v1.4.1 ，上传 `Explayer-1.4.1-arm64.apk`、`Explayer-1.4.1-source.zip` 与 `SHA256SUMS.txt`；原 `v1.4.0` 保留为普通正式 Release。

## 65. 设置页「关于」入口、关于页与更新按钮、图标转正（未升版，2026-12-26）

- 端口与路由：`MusicPorts.kt` 新增更新领域模型 `AppUpdateInfoUi`、`AppUpdateCheckResultUi`（`UpToDate / Available / Failed`）、`AppUpdateStateUi`（`progress` 限幅 0..1）与 `AppUpdatePort`（`state`、`checkForUpdate()`、`downloadAndInstall(info)`、`requestInstall()`、`onHostResume()`），`MusicPorts` 增加 `update: AppUpdatePort = AppUpdatePort.Unsupported`；`AppRoute.About` 注册到 `destinations` 并接入 `ExpressiveComposition.kt`；`SettingsScreen` 的「关于」由静态版本卡改为 `ActionSetting("关于 Explayer", "版本 ${version} · 软件信息与检查更新")` 入口。
- 关于页（`AboutScreen.kt`）：顶部展示真实应用图标并裁成 30dp 圆角（`PackageManager.getApplicationIcon`；API 26+ 若为 `AdaptiveIconDrawable`，按中心 72dp 裁掉 18dp 自适应出血，使图标像桌面图标一样铺满圆角方块；失败回退 `MusicNote`），图标下标注软件名称 `Explayer` 与副标题 `Material 3 Expressive 音乐播放器`；再下方四张卡片展示软件简介、技术栈、设计规范（Material 3 Expressive / Android-MD3-Knowledge）与参考项目（Jetcaster Expressive、Pocket Casts × Material Design、Offbeat / Brewday / PrismGallery、LX Music 脚本协议）。
- 更新按钮：高 112dp、30dp 圆角 `primaryContainer` 按钮；左侧「当前版本」+ 版本号，右侧动态状态文案（`点击检查更新` / `正在检查更新…` / `已是最新 · 重新检查` / `发现 {版本} · 点击下载` / `正在下载 {n}%` / `下载失败 · 点击重试` / `下载完成 · 点击安装` / `检查失败 · 点击重试`）；发现更新、下载与安装阶段按钮内边缘绘制三层描边微光并缓慢呼吸，发现可用更新时在非减少动态模式下叠加 `UpdateMeteorOverlay` 绕按钮轮廓持续向外发射小流星；再次点击开始下载，进度填充按 `lerp(container, content, 0.16/0.14)` 内嵌在圆角轮廓内（与底部播放器同款处理），下载完成后自动发起安装请求，下载完成后点击可重新发起安装。
- 流星（`UpdateMeteor.kt`）：独立 `UpdateMeteorState` / `UpdateMeteorOverlay`，复用 `CoverMeteor.kt` 的 `meteorColors`；沿圆角矩形周长采样发射点，粒子宽约按钮高度 0.006–0.0125、尾长 0.24–0.36 倍飞行距离、发射率 22/s、上限 64 个，明显小于播放页长按封面流星；减少动态模式下不启动粒子，仅保留静止内边缘微光。
- 宿主更新能力（`AppUpdateManager.kt`）：检查 `https://api.github.com/repos/lwhhz/Explayer/releases/latest`，筛选 `Explayer-*.apk`（优先 arm64），用 GitHub asset 的 `digest`（sha256）与 `size` 校验；下载到 `cacheDir/updates`，手动跟随最多 5 次重定向，约每 80ms 更新进度；下载完成后通过 `FileProvider` 发起 `ACTION_VIEW` 安装请求，Android 8+ 若无「安装未知应用」权限先跳转 `ACTION_MANAGE_UNKNOWN_APP_SOURCES`，回到 Activity 后由 `onHostResume()` 继续安装。`LegacyMusicAdapter` 懒加载管理并注入 `MusicPorts.update`，`ExpressiveActivity.onResume` 转发恢复；Manifest 增加 `REQUEST_INSTALL_PACKAGES`，`file_paths.xml` 增加 `updates/` cache-path。
- 图标转正：用户确认此前上传的 `Untitled.jpg` 图标转正，保留上一轮改造的自适应前景 `drawable-nodpi/ic_expressive_foreground.png`、纯白 `drawable/ic_expressive_background.xml` 与 `mipmap-*/ic_launcher*.png`，并移除旧 vector / legacy XML；随本轮 release 包一起生效（工作区改动尚未提交）。
- 测试：新增 `AboutUpdateRobolectricTest`（3 项：设置入口→关于页与应用信息；无更新提示；发现 1.4.2→点击下载→进度文本与进度语义 50%→下载完成点击重新安装）、`UpdateMeteorStateTest`（粒子小、向外、最终停止）、`AppUpdateManagerTest`（版本号比较）。`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（36 套件 / 224 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（78 套件 / 439 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 通过）全部通过。
- 真机预览：release 包（versionCode 95 / 1.4.1，未升版，大小 24,221,909 B、SHA-256 `9023FA5FA1A33B13C40267C2D88ABC4AD38749D887B2DC3593200FD7B293A354`）通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（lastUpdateTime 2026-12-26 17:20:50）并启动存活；截图确认关于页图标 / 文案 / 卡片 / 更新按钮排版正常，实机点击按钮可访问 GitHub 并显示「已是最新 · 重新检查」（GitHub 最新正式 Release 仍为 v1.4.1，因此暂未在真机触发发现更新分支）。未提交、未推送、未发布新 Release。

## 66. 更换 logo.png 应用图标与关于页图标渲染修复（未升版，2026-12-26）

- 新应用图标：以项目根目录 `logo.png`（透明底、九边曲奇白底徽章 + 黑色音符与猫图案 + 柔和阴影）为源重新生成 `androidApp/src/main/res/drawable-nodpi/ic_expressive_foreground.png`（512×512 RGBA，完整徽章与阴影按 0.78 缩放居中，保证自适应图标 72dp 可视窗口内包含全部徽章与阴影）与 `mipmap-{mdpi,hdpi,xhdpi,xxhdpi,xxxhdpi}/ic_launcher*.png`（方形白底 0.94 缩放、圆形白底 0.82 缩放）；`ic_expressive_background.xml` 保持纯白，`mipmap-anydpi-v26/ic_launcher*.xml` 结构不变。
- 关于页图标放大裁切修复：`AboutScreen.AppIconBadge` 移除此前对 `AdaptiveIconDrawable` 设置负边界/外扩 1.5 倍的裁剪（该做法会把系统已映射到 bounds 的可视安全区再次放大，导致九边曲奇徽章被 116dp 圆角方块边缘裁掉）；改为直接 `setBounds(0, 0, 256, 256)` 绘制真实 `PackageManager.getApplicationIcon`，与系统「应用详情」页图标比例一致，完整展示徽章与阴影。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（36 套件 / 224 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（78 套件 / 439 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 通过）全部通过。
- 真机预览：release 包（versionCode 95 / 1.4.1，未升版，24,243,989 B，SHA-256 `2AE07007CFC2EC7EC00C10CE23A06139AF3797FCC137D0F8D1B79255DFA08387`）通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（lastUpdateTime 2026-12-26 17:41:13）并启动存活；实机截图确认系统「应用详情」页与关于页圆角图标均完整展示九边曲奇徽章、音符与猫图案，不再放大裁切。工作区未提交、未推送、未升版、未发布新 Release。

## 67. 关于页透明原图展示、桌面图标实验与关于页图标放大（未升版，2026-12-26）

- 关于页：复制透明底 `logo.png` 为 `expressive-ui/src/main/res/drawable-nodpi/ic_about_app_logo.png`，`AboutScreen.AppIconBadge` 改为直接 `Image(painterResource(R.drawable.ic_about_app_logo), ContentScale.Fit)`，删除白色 `Surface` 圆角底板、`AboutIconShape` 与旧的 Bitmap/Canvas/AdaptiveIconDrawable 绘制，透明九边曲奇徽章直接浮在页面背景上；随后按用户反馈将图标由 144dp 放大至 184dp。
- 桌面图标：用户要求不规则轮廓、不要默认圆角矩形包裹。实测 ColorOS 桌面会对所有第三方图标统一套底板与遮罩：透明背景 adaptive icon（透明 vector / `@android:color/transparent` / 透明 PNG / 白 alpha=1 PNG）均显示黑色圆角方块底板；移除 `mipmap-anydpi-v26` 改用透明 legacy PNG 会退化为白底圆角方块并缩小徽章；将 `windowBackground` / `colorBackground` 改透明无效果。用户确认当前「透明背景 adaptive + 黑色圆角底板 + 白色徽章」效果即可，不再调整桌面图标；`themes.xml` / `values-night/themes.xml` 已还原原设置，`drawable-nodpi/ic_expressive_background.png` 清理，`mipmap-anydpi-v26/ic_launcher*.xml` 保持 `<background android:drawable="@android:color/transparent" />` 与 `ic_expressive_foreground`，legacy `mipmap-*/ic_launcher*.png` 保持白底 0.94 / 圆形 0.82 版本。
- 验证与真机：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 通过）；release 包（versionCode 95 / 1.4.1，未升版，24,281,817 B，SHA-256 `81727F3BA0CF2479D09A16D7E1EC51B231219BFCF049329E6D47A94F1C560236`）通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（lastUpdateTime 2026-12-26 18:02:02）；本轮按用户要求直接推送、未做自动化真机自测与全量单测。工作区未提交、未推送、未升版、未发布新 Release。

## 68. 关于页透明原图与 1.4.2 正式版发布（2026-12-26）

- 关于页透明原图：复制透明底 `logo.png` 为 `expressive-ui/src/main/res/drawable-nodpi/ic_about_app_logo.png`，`AboutScreen.AppIconBadge` 直接 `Image(painterResource(R.drawable.ic_about_app_logo), ContentScale.Fit)`，删除白色 `Surface` 圆角底板、`AboutIconShape` 与旧 Bitmap/Canvas 绘制；按用户反馈将图标由 144dp 放大到 184dp。
- 桌面图标：`mipmap-anydpi-v26/ic_launcher*.xml` 采用透明背景 + `ic_expressive_foreground`（ColorOS 桌面会套黑色圆角底板并展示白色徽章）；`mipmap-*/ic_launcher*.png` 保留白底 0.94 / 圆形 0.82 legacy 版本；`themes.xml` 与 `values-night/themes.xml` 恢复原设置；用户确认当前桌面图标效果即可。
- README 与版本：`README.md` 头图 `assets/readme/app-icon.jpg` 替换为无损透明 PNG `assets/readme/app-icon.png`（与 `logo.png` 字节一致，53,449 B，SHA-256 `91d7f0cc9f853ebca1c2fe99a47ac9094cd3aabe0bc4724920d6f8a2b7e7e016`），新增设置页「关于」与内置更新特性说明；`androidApp/build.gradle.kts` `versionCode` 95 → 96、`versionName` 1.4.1 → 1.4.2，README 同步。
- 正式版内容：本版首次将 1.4.1 之后合入的设置页「关于」入口、关于页、内置 GitHub 更新检查/下载/安装（`AppUpdatePort`、`AppUpdateManager`、`UpdateMeteor`）与透明原图应用徽章打包发布。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（36 套件 / 224 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（78 套件 / 439 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过；`aapt2 dump badging` 确认 `package=com.explayer.app`、`versionCode=96`、`versionName=1.4.2`、`application-label=Explayer`、`native-code=arm64-v8a`；`apksigner verify` 确认 v2 / v3 通过，证书 SHA-256 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。
- 产物与发布：`dist/Explayer-1.4.2-arm64.apk` 24,281,817 B、SHA-256 `f556a0f5ac06cb2a335d028889d66d4c93b9e5f67ceea29d84fcb22fccf37a8c`；生成 `dist/Explayer-1.4.2-source.zip` 并更新 `dist/RELEASE_NOTES.md`、`dist/SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.2`，创建正式 GitHub Release（Latest，非 pre-release）https://github.com/lwhhz/Explayer/releases/tag/v1.4.2 ，上传 `Explayer-1.4.2-arm64.apk`、`Explayer-1.4.2-source.zip` 与 `SHA256SUMS.txt`。按用户要求不推真机，保留其 1.4.1 安装用于实测内置更新功能。

## 69. 检查更新按钮流星减速与三倍数量、1.4.3 公开预发布（2026-12-26）

- 流星调整（`UpdateMeteor.kt`）：粒子速度由按钮高度 0.62–1.28 倍/秒降为 0.38–0.80 倍/秒（约 0.62 倍），保持原有寿命与尾长比例；发射率 `EMIT_RATE` 22 → 66 / 秒（3 倍），上限 `MAX_PARTICLES` 64 → 192（3 倍）。
- 测试（`UpdateMeteorStateTest`）：新增至少 20 个粒子的三倍密度断言、速度上限 `<= rect.height * 0.85f` 的减速断言，粒子上限更新为 192。
- 版本与验证：`androidApp/build.gradle.kts` `versionCode` 96 → 97、`versionName` 1.4.2 → 1.4.3，`README.md` 同步；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（36 套件 / 224 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（78 套件 / 439 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 通过）全部通过；`aapt2 dump badging` 确认 `versionCode=97`、`versionName=1.4.3`、`package=com.explayer.app`、`native-code=arm64-v8a`；`apksigner verify` v2 / v3 通过，证书沿用 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。
- 公开预发布：产物 `dist/Explayer-1.4.3-arm64.apk` 24,281,817 B、SHA-256 `971d0c5bfc27194aee4074afb2cabc36b127c542d15af6c465f52828931ce5c8`；生成 `dist/Explayer-1.4.3-source.zip` 并更新 `dist/RELEASE_NOTES.md`、`dist/SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.3`，创建公开 Pre-release（非 draft）https://github.com/lwhhz/Explayer/releases/tag/v1.4.3 ，上传 APK、源码快照与 `SHA256SUMS.txt`，Gradle 最新正式版仍为 1.4.2；待用户确认效果后转为正式 Release（取消 prerelease 并设为 Latest）。按要求不推真机。

## 70. 1.4.3 转正、QQ/酷狗仅 JS 音源取流与更新下载目录清理（2026-12-26）

- 1.4.3 转正：确认效果后通过 GitHub API 将 `v1.4.3` Pre-release 更新为正式 Release（`prerelease=false`、`draft=false`、`make_latest=true`，标题改为 `Explayer 1.4.3`，说明更新为正式版），`/releases/latest` 返回 `v1.4.3`，附件不变（`Explayer-1.4.3-arm64.apk` 24,281,817 B、SHA-256 `971d0c5bfc27194aee4074afb2cabc36b127c542d15af6c465f52828931ce5c8`、源码快照与 `SHA256SUMS.txt`）。
- QQ/酷狗仅使用第三方 JS 音源取流：`StreamResolver` 移除 `platformStream` 参数，QQ/酷狗统一走 `resolveScriptOnly`，不再调用内置官方取流；未启用任何 JS 音源时返回新增的 `StreamFailureReason.SourceRequired`，提示「请先导入并启用第三方 JS 音源」，脚本启用但无可用地址时提示无法通过第三方 JS 音源获取可用地址。`PlatformStreamPolicy` 精简为取流结果类型与失败文案，删除 `PlatformStreamResolver.kt`、`PlatformQualityPolicy.kt` 及对应 26 项测试，`MusicBridgeImpl` 移除 `platformStreamResolver`；网易云仍保持脚本优先 + 官方兜底。
- 脚本取流协议增强：`StreamCandidatePolicy.songQuery` 透传 `platformExtra`，QQ 写入 `mediaId` / `strMediaMid`（`platformExtra` 缺失回退 `sourceId`），酷狗写入 `albumAudioId`；`quickjs_source_bootstrap.js` 的 LX `musicInfo` 增加 `strMediaMid` / `mediaId` / `albumAudioId` / `album_audio_id` / `platformExtra`，兼容依赖这些字段的第三方 QQ / 酷狗音源脚本。
- 测试：`StreamResolverTest` 重写为 7 项（QQ/酷狗仅走脚本且缓存/过期、未启用音源返回 `SourceRequired` 且不调用候选与官方、脚本无可用地址返回 `Unavailable`、网易云脚本优先与官方兜底、缓存地址失效后重新走脚本），`OfficialStreamPolicyTest` 更新 QQ/酷狗失败文案断言包含「第三方 JS 音源」且不出现「官方」，`StreamCandidatePolicyTest` 增加 QQ/Kugou `platformExtra` 字段映射，`QuickJsSourceSandboxTest` 增加 `lxHandlerReceivesPlatformExtraIdsForQqAndKugou`。全量门禁通过：expressive-ui 36 套件 / 224 项、androidApp 76 套件 / 417 项，0 失败；ktlint、`verifyExpressiveBoundary`、`:androidApp:assembleRelease` 通过。
- 内置更新下载器清理：`AppUpdateManager.downloadApk` 在每次新下载任务开始时调用 `cleanUpdateDirectory` 清空 cache `updates` 目录中的旧版本 APK、未完成 `.part` 与临时子目录；下载失败或取消时在 catch 中删除半成品 `.part`。新增 `cleanUpdateDirectory` 辅助函数与 `AppUpdateManagerTest` 两项用例（清理旧 APK/part/tmp/嵌套目录并保留目录本身、目录不存在时无操作）。本轮未升版本、未发新 Release、未推真机。

## 71. Explayer 1.4.4 正式版发布（QQ/酷狗仅 JS 音源取流与更新下载清理）

- 版本与内容：`versionCode` 97 → 98、`versionName` 1.4.3 → 1.4.4，`README.md` 同步；正式版包含 QQ / 酷狗播放与下载仅使用第三方 JS 音源取流（不请求官方音频流，未启用音源提示启用）、LX 脚本字段 `mediaId/strMediaMid/albumAudioId` 透传、内置更新下载器每次新任务前清理 cache `updates` 历史 APK / `.part` / 临时目录并在失败或取消时删除半成品。
- 验证：`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（36 套件 / 224 项，0 失败）、`:androidApp:testDebugUnitTest`（76 套件 / 417 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过；`aapt2 dump badging` 确认 `package=com.explayer.app`、`versionCode=98`、`versionName=1.4.4`、`application-label=Explayer`、`native-code=arm64-v8a`；`apksigner verify` v2 / v3 通过，证书沿用 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。
- 产物与发布：`dist/Explayer-1.4.4-arm64.apk` 24,277,589 B、SHA-256 `a04fc7c08cf1c1ca27c83d8dd3ad7e6235c902248da9a4576451b5e2695ba24c`；`dist/Explayer-1.4.4-source.zip` 与 `dist/SHA256SUMS.txt` 同步更新；提交并推送 `origin main` 与 tag `v1.4.4`，创建正式 GitHub Release（Latest，非 pre-release）：https://github.com/lwhhz/Explayer/releases/tag/v1.4.4 ，上传 APK、源码快照与 `SHA256SUMS.txt`。按用户要求不推真机。

## 72. Explayer 1.4.5 正式版发布（第三方 JS 音源协议兼容与 HTTP 取流地址升级）

- 真机问题调研：从真机 PLK110 提取 1.4.4 上全部 9 个已启用 JS 音源脚本、设置与 manifest，并用真实 QQ / 酷狗《晴天》复跑，定位两类根因：
  - **明文 HTTP 取流地址被系统策略拦截**：App 设置 `usesCleartextTraffic=false`，但星海给酷狗返回 `http://fsandroid.tx.kugou.com/...`、星澜给 QQ 返回 `http://ws.stream.qqmusic.qq.com/...`；JVM 侧可播，真机侧探测/播放被明文策略拒绝。实测这两个 CDN 均支持 HTTPS。`StreamCandidatePolicy.orderCandidates` 新增 `normalizeStreamUrl`，把脚本候选的 `http://` 统一升级为 `https://` 后再去重排序，不放宽全局 cleartext 策略。
  - **QuickJS 的 LX 协议兼容层不完整**：按 LX 官方自定义源协议，`lx.request` 回调应为 `(err, resp, body)`，此前只传 `(err, resp)`，依赖第三参 `body` 的脚本拿到 `undefined`；`lx.utils` 原为空对象，缺少 `buffer.from/bufToString`、`crypto.md5/aesEncrypt/rsaEncrypt/randomBytes`、`zlib.inflate/deflate`；`lx.env` 原为对象，协议要求 `'mobile'` 字符串；`lx.currentScriptInfo` 原为空，现按脚本头部 `@name/@description/@version/@author/@homepage` 注入并附带 `rawScript`；`lx.request` 补齐 `form`、`formData`、`timeout` 与取消函数返回值。Kotlin 侧 `QuickJsSourceResolver.handleCrypto` 新增 `aesEncrypt`（AES ECB/CBC PKCS5Padding）、`rsaEncrypt`（X509 PEM）、`inflate`、`deflate`。
- 真机脚本复测：轻量、星澜可为 QQ 取到可用地址，星海可为酷狗取到可用地址，升级 HTTPS 后均返回 206；星海 QQ 当前上游返回 503、星澜酷狗超时，非常刀 / 幻音 / 六音 / 溯音上游失效或不支持对应平台，不影响可用源出结果。
- 测试与版本：新增 `QuickJsSourceSandboxTest.lxProtocolCompatSupportsMobileEnvScriptInfoUtilsAndRequestOptions`（校验 `env`、`currentScriptInfo`、`rawScript`、MD5、AES-ECB/CBC、Buffer、zlib、form 请求、三参回调与 cancel 返回值）与 `StreamCandidatePolicyTest.orderCandidatesUpgradesPlainHttpStreamUrlToHttps`；全量门禁通过：`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（36 套件 / 224 项，0 失败）、`:androidApp:testDebugUnitTest`（76 套件 / 419 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）。`versionCode` 98 → 99、`versionName` 1.4.4 → 1.4.5，`README.md` 同步。
- 产物与发布：`aapt2 dump badging` 确认 `package=com.explayer.app`、`versionCode=99`、`versionName=1.4.5`、`application-label=Explayer`、`native-code=arm64-v8a`；`apksigner verify` v2 / v3 通过，证书沿用 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。`dist/Explayer-1.4.5-arm64.apk` 24,280,757 B、SHA-256 `f2b7e50a4ae9c6a5d8bbdac2b65b111e7469042ae48a3c54d32f8558d9a76574`；生成 `dist/Explayer-1.4.5-source.zip`，更新 `dist/RELEASE_NOTES.md` 与 `dist/SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.5`，创建正式 GitHub Release（Latest，非 pre-release）：https://github.com/lwhhz/Explayer/releases/tag/v1.4.5 ，上传 APK、源码快照与 `SHA256SUMS.txt`。本轮未将 1.4.5 推真机（真机保留本地修复验证构建）。

## 73. PR #1 合并、更新控件迁移与更新日志弹窗、1.4.6 正式版发布（2026-12-26）

- PR #1 合并：审阅 `JoyinJoester` 的 PR #1（`Fix embedded artwork for local tracks`，2 个提交、6 个文件、+117 / -7）：新增 `LocalEmbeddedArtwork.kt` 通过 `MediaMetadataRetriever` 读取本地音频内嵌封面并按 `maxEdge` 采样；`PlayerArtworkProvider` 本地歌曲走 `embedded:` 缓存并读取内嵌封面；`LocalOnlineCover.urlFor` 支持四段编码携带 `sourceUri` 并新增 `sourceUri(url)` 解析；`LegacyMusicAdapter` 的 `coverHintFor` / `ArtworkPort.image` / `ArtworkPort.palette` 优先使用内嵌封面、缺失时回退在线匹配；`OnlineAdaptationTest` 新增四段 URL 回归测试；附 PR 作者的 MuMu 验证截图。通过 GitHub API 以 merge commit 合并进 `main`（合并提交 `c598bdd10ae8f974cd8d000b7d26646e8512eedc`，提交说明中感谢 `@JoyinJoester`），保留作者归属；发布前先只完成合并，未立即发 Release。
- 更新控件迁移：`AboutScreen.kt` 移除更新逻辑、`UpdateButton` 与 `UpdateMeteor*` 依赖，只保留应用图标、名称与四张软件信息卡片；新增 `screens/UpdateControl.kt` 承载检查更新、下载安装、流星微光、内嵌进度与更新日志弹窗，并复用 `UpdateMeteorOverlay`；`ProfileScreen.kt` 在「设置」入口所属的 `entries` 列表面板之后、版本页脚之前新增独立 `item(key = "update") { UpdateControl(...) }`，不放入设置入口列表；`SettingsScreen` 的「关于 Explayer」描述同步改为「版本 x · 软件信息与设计说明」；控件外边距调整为 8dp + 8dp（总 16dp，与「我的」页面板左右对齐），高度、圆角、发现更新持续小流星、内边缘微光、内嵌进度条与下载后自动安装保持不变。
- 更新日志弹窗：`AppUpdateCheckResultUi.UpToDate` 由 `data object` 改为 `data class UpToDate(versionName, releaseNotes)`；`AppUpdateManager.checkForUpdate()` 无新版本时返回当前版本号与对应 Release 更新日志——当前版本即最新正式版时直接复用 `/releases/latest` 的 `body`，当前安装版本高于最新正式版时按 `/releases/tags/v{currentVersion}`（`v` 前缀缺失时回退 `{currentVersion}`）获取；有新版时 `Available(info)` 沿用其 `releaseNotes`。网络请求抽取为 `fetchReleaseJson` 并新增 `apiBaseUrl` 构造参数。`UpdateControl` 点击检查成功后弹出 `AlertDialog`（标题「更新日志」、版本标签「当前版本 x」或「新版本 x」、最大 360dp 可滚动正文、关闭按钮；日志为空时显示「该版本暂未提供更新日志。」）；检查失败仍用消息提示、不弹窗；发现更新后仍需再次点击按钮才开始下载。
- 测试与文档：`AboutUpdateRobolectricTest` 更新为 4 项（设置入口→关于页信息且确认关于页无更新按钮；「我的」页独立更新控件；无更新时展示当前版本更新日志；有更新时展示新版本更新日志后再下载、50% 内嵌进度与完成点击安装）；`AppUpdateManagerTest` 扩至 6 项（新增本地 `HttpServer` 模拟 GitHub API，验证发现有新版返回新版本日志、当前版本即最新时复用 latest 日志、当前版本高于最新正式版时按标签获取当前版本日志）；`FakeMusicPorts` 默认结果同步为 `UpToDate()`；`README.md` 同步版本号与 PR #1 / 更新日志说明。
- 验证：`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary` 通过；`:expressive-ui:testDebugUnitTest`（36 套件 / 225 项，0 失败）、`:androidApp:testDebugUnitTest`（76 套件 / 423 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）通过；`aapt2 dump badging` 确认 `package=com.explayer.app`、`versionCode=100`、`versionName=1.4.6`、`application-label=Explayer`、`native-code=arm64-v8a`；`apksigner verify` 确认 v2 / v3 签名通过，证书沿用 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。
- 版本、产物与发布：`versionCode` 99 → 100、`versionName` 1.4.5 → 1.4.6，`README.md` 同步；`dist/Explayer-1.4.6-arm64.apk` 24,284,029 B、SHA-256 `6b5f036129617632844fceda9db0f8a7b76e35ef46589b6425da13ee436634b7`；生成 `dist/Explayer-1.4.6-source.zip` 并更新 `dist/RELEASE_NOTES.md`、`dist/SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.6`，创建正式 GitHub Release（Latest，非 pre-release）https://github.com/lwhhz/Explayer/releases/tag/v1.4.6 ，Release 说明中向 PR 开发者 **JoyinJoester（@JoyinJoester）** 致谢并列出 PR #1，上传 APK、源码快照与 `SHA256SUMS.txt`。按用户要求本轮不推真机。
## 74. 本地歌曲删除后刷新残留修复与本地识别完善（未升版）

- 根因与真机证据：PLK110（`3B15AV00WL600000`，Android 17）MediaStore 仍保留已删除的 `/storage/emulated/0/Music/ASMusicAccept` 10 条旧记录，`content read` 新开其 URI 返回 `FileNotFoundException: ENOENT`；`SharedMusic.scan()` 原先直接信任 `is_music != 0` 查询结果，未校验每行 URI 是否仍可读，导致音乐库右上角刷新后残留歌曲。
- 扫描修复与完善：新增 `LocalTrackRecognition.kt`，扫描时逐行校验 URI 可读性（`openAssetFileDescriptor` 失败即过滤已删除/失效行），按各已挂载外部存储卷查询并排除 `is_trashed`；不再只收 `is_music != 0`，Music / Download 目录内的音频与超过 30 秒的常规音频可兜底纳入，Ringtones / Notifications / Alarms / Recordings / Audiobooks / Android 目录及短提示音排除；时长缺失时用 `MediaMetadataRetriever` 补探，损坏文件跳过；元数据兼容 MediaStore 标签与文件名回退（复用 `TrackFileNameParser` 解析「歌手 - 歌名」/曲目号），并补齐专辑 ID、流派、码率字段；结果按最终歌名排序。
- 测试与验证：新增 `LocalTrackRecognitionTest` 6 项（已删除旧行过滤、无标签文件名解析、标签优先、缺失时长补探与损坏跳过、非音乐标记兜底与系统提示音排除、旧版 `_data` 路径判断）；全量门禁通过：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（36 套件 / 225 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（77 套件 / 429 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 通过）。因未要求发布或推真机，本轮未升版本、未发 Release、未覆盖安装真机。

## 75. Explayer 1.4.7-pre.1 公开预发布（本地歌曲删除后刷新残留修复与本地识别完善）（2026-12-27）

- 版本与内容：`versionCode` 100 → 101、`versionName` 1.4.6 → `1.4.7-pre.1`，`README.md` 同步；公开预发布包含第 74 节的全部改动：修复本地歌曲被外部删除后音乐库右上角刷新仍残留（逐行校验 URI 可读性并过滤已删除 / 失效记录、排除 `is_trashed` / `is_pending` / 空文件、遍历已挂载存储卷），并完善本地歌曲识别（非音乐标记的 Music / Download 音频与 30 秒以上常规音频兜底纳入，排除系统提示音与录音目录，缺失时长用 `MediaMetadataRetriever` 补探并跳过损坏文件，文件名解析补全歌手 / 歌名 / 曲目号，补齐专辑 ID、流派与码率字段）。
- 验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:ktlintCheck`、`:expressive-ui:testDebugUnitTest`（36 套件 / 225 项，0 失败）、`:androidApp:testDebugUnitTest`（77 套件 / 429 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过；`aapt2 dump badging` 确认 `package=com.explayer.app`、`versionCode=101`、`versionName=1.4.7-pre.1`、`application-label=Explayer`、`native-code=arm64-v8a`；`zipalign -c 4` 通过；`apksigner verify` 确认 v2 / v3 签名通过，证书沿用 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。
- 产物与发布：`dist/Explayer-1.4.7-pre.1-arm64.apk` 24,286,645 B、SHA-256 `893b17bd56a07e5efb67839f2bb87c7b219582e9dfcd9d733f0d09c8ea9b0138`；生成 `dist/Explayer-1.4.7-pre.1-source.zip` 并更新 `dist/RELEASE_NOTES.md`、`dist/SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.7-pre.1`，创建公开 Pre-release（非 draft）https://github.com/lwhhz/Explayer/releases/tag/v1.4.7-pre.1 ，上传 APK、源码快照与 `SHA256SUMS.txt`，GitHub 最新正式版仍为 1.4.6，待用户确认效果后转为正式 Release。按要求本轮不推真机。

## 76. Explayer 1.4.8-pre.1 公开预发布（本地音乐按目录浏览）（2026-12-27）

- 基线与版本：基于远端 `v1.4.7-pre.1`（`versionCode=101`，提交 `9eb7821`）增量开发，`versionCode` 101 → 102、`versionName` 1.4.7-pre.1 → `1.4.8-pre.1`，`README.md` 同步。
- 目录模型：新增纯逻辑 `LocalFolderTree` / `LocalFolderTrack` 与端口模型 `LocalFolderPageUi`、`LocalFolderEntryUi`、`LocalFolderCrumbUi`；只为真实歌曲及其祖先目录建节点，空目录与无关同级目录自动裁剪，节点计数为子树歌曲数，支持多存储卷（单卷直接进入卷根、多卷先展示卷入口）与未知/已消失目录回退入口。
- 扫描与导航：`Song` 增加仅本地使用的 `localVolumeId` / `localVolumeLabel` / `localFolder` 字段；`LocalMediaRow` 与 `resolveLocalTrack` 透传该位置，`SharedMusic` 扫描按存储卷查询并保留原始大小写的 `RELATIVE_PATH`（旧系统从 `_data` 推导相对目录）。`LibraryPort` 新增 `localFolder(folderId)` / `invalidateLocalCache()`，`LegacyMusicAdapter` 缓存目录树并在显式刷新时失效；`AppRoute.LocalFolder` 注册到 `DestinationRegistry`，`LocalFolderScreen` 提供面包屑、子目录行、直属歌曲、「播放全部」与空目录回退，`LibrarySections.localSection` 改为展示入口页而非扁平列表。
- 测试与验证：新增 `LocalFolderTreeTest`（4 项）、`LocalFolderRobolectricTest`（1 项），扩展 `LocalTrackRecognitionTest` 2 项；全量门禁通过：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（38 套件 / 230 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（77 套件 / 431 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）。`aapt2` 确认 `versionCode=102` / `versionName=1.4.8-pre.1` / `native-code=arm64-v8a`，`zipalign -c 4` 与 v2 / v3 签名通过，证书沿用 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。发布时真机 `3B15AV00WL600000` 未连接 adb，未执行真机覆盖安装。
- 产物与发布：`dist/Explayer-1.4.8-pre.1-arm64.apk` 24,294,517 B、SHA-256 `7c1f38eadd8db59124c32f91bb1a0e3c99c450e954f4de48c1202706de476970`；生成源码快照并更新 `dist/RELEASE_NOTES.md`、`dist/SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.8-pre.1`，创建公开 Pre-release。

## 77. Explayer 1.4.8-pre.2 公开预发布（本地歌曲内嵌标签读取）（2026-12-27）

- 版本与原生桥接：在 1.4.8-pre.1（102）基础上将 `versionCode` 升至 103、`versionName` 升至 `1.4.8-pre.2`，`README.md` 同步。引入 TagLib 2.3.2（选用 MPL-1.1 许可，源码不改，位于 `androidApp/src/main/cpp/taglib-android/third_party/taglib`）与自有 JNI 桥接 `taglib_bridge.cpp`，通过文件描述符流式读取（不复制原文件、不依赖真实路径），链接静态 libc++ 并以 `-Wl,-z,max-page-size=16384` 保证 arm64 16KB 页对齐；新增 `THIRD_PARTY_NOTICES.md` 声明 TagLib / utfcpp 许可。
- 标签模型与优先级：新增 `LocalTagData` / `LocalTagReader` / `AndroidLocalTagReader`、`LocalTagStore`，读取标题、歌手、专辑、专辑歌手、曲目号/总数、碟号/总数、年份/日期、流派、作曲、作词、注释、内嵌歌词、内嵌封面、ISRC、BPM 及音频时长/码率/采样率/声道；`resolveLocalTrack` 按「真实内嵌标签 > MediaStore 缺省 > 文件名解析」逐字段回退，`Song`、`TrackUi`、MusicCache JSON 与 `FolderTrackTags` / `FolderTrackMapper` 扩展对应字段，目录内歌曲按碟号、曲目号排序（无曲目号排后）。扫描对标签读取并发上限 2，单曲解析失败仅该曲降级。
- 增量快照与懒加载：`LocalTagStore` 以 URI + 文件大小 + 修改时间版本化保存轻量标签快照，未修改文件不重复打开；内嵌歌词和封面按指纹落盘并内存 LRU 懒加载；封面伪 URL 与 `PlayerArtworkProvider` 缓存键加入文件指纹，标签改写后自动失效。
- 歌词、封面与旧歌单迁移：本地歌曲播放优先读取内嵌歌词，其次读取同目录同名 `.lrc`（`LocalSidecarLyrics`，支持 SAF 与 file URI），缺失时才走原有在线匹配；封面先走 TagLib 快照再回退 MediaMetadataRetriever。`FolderPlaylistAdapter.applyMatch` 改为在线匹配仅补充封面、不覆盖本地标题/歌手/专辑/标签字段；`migrateStoredFolderTags` 在首次打开旧版文件夹歌单时重读本地标签或文件名并写回，内嵌封面存在时丢弃旧在线封面。
- 测试与验证：新增 `LocalTagDataTest` 5 项、`FolderTrackTagTest` 2 项，扩展 `LocalTrackRecognitionTest` 2 项、`FolderPlaylistAdapterTest` 1 项、`LocalFolderTreeTest` 1 项；全量门禁通过：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（38 套件 / 231 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（79 套件 / 441 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）。`aapt2` 确认 `versionCode=103` / `versionName=1.4.8-pre.2` / `native-code=arm64-v8a`，`zipalign -c 4` 通过，`apksigner` 证书沿用 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`；`llvm-readelf` 确认 `libtaglib_bridge.so`（2,341,032 B）全部 LOAD 段按 `0x4000` 对齐。发布时真机 `3B15AV00WL600000` 未连接 adb，未执行真机覆盖安装。
- 产物与发布：`dist/Explayer-1.4.8-pre.2-arm64.apk` 25,032,248 B、SHA-256 `22ce15ffec93615e6ab1637f416c63d8cd2c6b19d49861eeda11a489f625cae8`；生成源码快照并更新 `dist/RELEASE_NOTES.md`、`dist/SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.8-pre.2`，创建公开 Pre-release。

## 78. Explayer 1.4.8-pre.3 公开预发布（Lyrico 外部标签编辑，仅本地歌曲）

- 版本与范围：在 1.4.8-pre.2（103）基础上将 `versionCode` 升至 104、`versionName` 升至 `1.4.8-pre.3`，`README.md` 同步。按 Lyrico 官方外部编辑协议（https://replica0110.github.io/Lyrico/guide/external-edit.html ）接入：`EDIT_TAG` action + 显式包名 `com.lonx.lyrico`（Debug 版 `com.lonx.lyrico.debug` 一并列入清单 `<queries>`），传入原始音频 URI、`audio/*` 类型、`ClipData` 与读写 URI 授权；`RESULT_OK` 为已保存，`RESULT_CANCELED` 为未保存退出，未安装时提示安装说明与官方地址（replica0110.github.io/Lyrico）。
- 入口与能力：`TrackUi` 新增显式能力 `canEditLocalTags`，由纯逻辑 `LocalTagEditPolicy` 判定：仅本地扫描、非软件内下载（含历史本地化下载记录）、来源为 MediaStore / `file://` 或当前持久授权 SAF 文档树的歌曲为真；在线歌曲、下载歌曲、未授权 SAF 文档均为假。`TrackActionRegistry` 仅在能力为真时返回「用 Lyrico 编辑标签」动作（priority 6，位于歌曲右侧三点小菜单），处理器委托 `AppController.editLocalTags` 与 `LocalTagEditorPort`，页面不写平台分支。
- 写权限与 SAF：`SafFolderPermissionStore` 选择文件夹时优先持久化读写授权（只给读时回退只读），新增 `isDocumentAccessible` / `isDocumentWritable`；旧版只有读授权的文件夹歌单在点击编辑时通过 `OpenDocumentTree`（定位原授权树）引导重新授权补齐写权限，`release` 同时释放读写。MediaStore 在 Android 11+ 用 `MediaStore.createWriteRequest` 申请写授权，Android 10 捕获 `RecoverableSecurityException` 走系统恢复授权，Android 9 及以下申请 `WRITE_EXTERNAL_STORAGE`；拿不到写授权直接提示，不复制临时文件。
- 保存后刷新：`LegacyMusicAdapter` 编排写权限申请 → 调起 Lyrico → 保存后失效 `LocalTagStore` 该曲快照 → 重读标签并写回文件夹歌单条目（`applyRefreshedFolderTags` / `refreshFolderSongInPlaylist`）→ 重扫本地库取得新歌曲 → 通过 `MusicState.replaceLocalSongMetadata` 替换当前曲与播放队列元数据并刷新媒体通知，不切换或重启正在播放音频；目录树缓存失效、当前封面指纹随新大小/修改时间自动换缓存键。未点保存返回时仅当检测到文件大小/修改时间变化才重读；`onHostResume` 对未走结果回调的返回同样按指纹兜底并通过 `MusicPorts.localLibraryChanges` 通知控制器刷新。
- 测试与验证：新增 `LocalTagEditPolicyTest` 6 项（MediaStore / `file://` 可编辑、在线与下载歌曲排除、SAF 需授权树、树 URI 还原、空来源拒绝）、`LocalTagEditRefreshTest` 4 项（标签重读字段覆盖并保留歌单身份、读失败只更新指纹、无内嵌封面保留旧封面、仅替换匹配 URI）；扩展 `LegacyMusicMappingTest` 1 项（本地标签编辑能力显式判定）。全量门禁通过：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（39 套件 / 237 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（80 套件 / 446 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）。`aapt2` 确认 `package=com.explayer.app`、`versionCode=104`、`versionName=1.4.8-pre.3`、`native-code=arm64-v8a`，清单包含两个 Lyrico 包可见性声明；`zipalign -c 4` 与 v2 / v3 签名通过，证书沿用 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。发布时真机 `3B15AV00WL600000` 未连接 adb，未执行真机覆盖安装。
- 产物与发布：`dist/Explayer-1.4.8-pre.3-arm64.apk` 25,040,736 B、SHA-256 `7bba639281ea8b4a864ce00a2ee2274785a6f9f66ed3790e86065f0c8be0c2cb`；生成源码快照并更新 `dist/RELEASE_NOTES.md`、`dist/SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.8-pre.3`，创建公开 Pre-release。

## 79. Explayer 1.4.8-pre.4 公开预发布（在线歌曲多源逐字歌词引擎，自研解析与解码）

- 版本与范围：在 1.4.8-pre.3（104）基础上将 `versionCode` 升至 105、`versionName` 升至 `1.4.8-pre.4`，`README.md` 同步。调研 Lyrico 项目（https://github.com/Replica0110/Lyrico ）的逐字歌词来源与公开接口协议，只借鉴歌词源接入方式，不使用其插件代码；在 `androidApp/src/main/java/com/kyant/backdrop/catalog/lyrics/` 自研纯 Kotlin 多源歌词引擎，默认覆盖全部在线歌曲（网易云、QQ、酷狗、本地曲目按平台路由）。
- 四个歌词源（均带公开搜索回退与匹配门槛）：网易云同平台优先用现有 `api.lyricResult(id)` 精确 ID（YRC + tlyric），跨平台优先已登录 `api.search(keyword)` 回调、失败或空再走公开 web 搜索；QQ 精确曲目调用 musicu `GetPlayLyricInfo` 取 QRC + 翻译 + 罗马音，跨平台走公开搜索取 `mid` / 数字 `id`；酷狗走 krcs 搜索与下载，按 `contenttype` 区分普通文本与 KRC；AMLL 走搜索与 `format=ttml` 详情。四个公开搜索接口于 2026-12-27 实测均 HTTP 200。
- 自研解码与解析：
  - **QQ QRC**：`QrcCipher.kt` 从零实现私有变体 3DES-ECB（三轮密钥顺序 D/E/D，轮密钥掩码 `0xfffffff0`，KC 位表），并处理两处非标准 SBOX 差异（第二盒 row1 col7 为 15、第四盒 row3 col5 为 10）与“字首位在最低位”存位；hex 密文解密后 zlib 解压为 XML `LyricContent`。`QrcLyrics.kt` 解析 QRC 字级时间、多行拼接、实体与翻译 700ms 合并；无 QRC 时用 Enhanced LRC 兜底，裸 Base64 歌词自动解码。
  - **酷狗 KRC**：`KrcLyrics.kt` 实现 Base64 → 去 4 字节头 → 16 字节 XOR 流 → zlib → 去 BOM/首字节 → 行级 `[start,duration]` 与字级 `<offset,duration,0>` 解析，并兼容普通 LRC / Enhanced LRC。
  - **AMLL TTML**：`TtmlParser.kt` 纯 Kotlin 解析 `<p>` / `<span>` 字词时间（支持 `hh:mm:ss.SSS`、`mm:ss.SSS`、秒与毫秒），提取 `ttm:role="x-translation"` 翻译，跳过 `x-bg` / `x-roman` / `x-transliteration`，并解码 XML 实体。
- 引擎与匹配策略：`LyricEngineCore.kt` 提供并发去重（相同请求合并）、持久库 → 内存缓存 → 多源并发网络（总预算 6 秒）+ 单源熔断（连续失败 2 次冷却 60 秒，半开失败继续冷却）；`LyricMatchPolicy` 以标题去括号规范化 + 编辑距离 ≥ 0.86、歌手 token 硬门槛、时长差 ≤ 8 秒、Live/伴奏/Remix/DJ/翻唱等版本一致性筛选候选，AMLL 无时长按中性分处理，总分 ≥ 0.78 才接受；`LyricTimingPolicy` 要求逐字行至少 2 行且覆盖 ≥ 40% 非空行才保留字级时间，否则退回整行高亮；排序按「真实逐字 > 精确 ID > 匹配分 > 源优先级（网易云 > QQ > 酷狗 > AMLL）」。
- 缓存、离线与下载联动：`MusicCacheLyricStore.kt` 将歌词包写入现有 `MusicCache`（键 `lyric3:平台:源ID:5秒时长桶:v1`，随清理缓存一起清理），逐字结果持久 7 天、仅行级结果 6 小时后允许升级；`LyricLibrary.kt` 在 `filesDir/lyric_library` 为已下载歌曲保存 SHA-256 命名的 `.lyr` 持久文件（精确键优先、同平台同源回退，写入不降级，清理缓存不影响）；`SongDownloader` 在下载完成后回调 `onDownloaded` 预取并持久化逐字歌词，删除已下载歌曲时调用 `forgetPersistent` 清理；`LyricBundleCodec` 以行式 `LYRICBUNDLE\t1` 序列化保存。下载歌曲离线播放可直接读取持久库，已缓存歌词离线也可读；未新增或修改任何设置默认值，逐字高亮仍沿用既有「逐字高亮」开关。
- 接线范围：`MusicBridgeImpl.lyricFor` / `lyricResult` 统一改走 `OnlineLyricEngine`（本地曲目保留内嵌歌词/同目录 lrc 路径，返回 null 后由原逻辑兜底；网易云 `listen` 等精确 ID 入口通过 `lyricResult(id)` 查询），`LyricHttp.kt` 使用 OkHttp、2.6 秒单请求超时与离线状态检测；旧 `LyricRepository` / 旧酷狗 KRC 文件保留但不再由桥调用。
- 测试与验证：新增 6 个测试类共 39 项，`QrcLyricsTest`（8 项：首块密文向量、畸形 hex、Base64、QRC 字时间/实体/相对时间、QQ XML 与翻译、Enhanced LRC、裸 LRC）、`TtmlParserTest`（2 项）、`KrcLyricsTest`（4 项：KRC 字偏移、BOM/垃圾容错、contenttype 2、Enhanced 兜底）、`LyricModelsTest`（8 项：查询键、时间策略、翻译合并、缓存分桶、编解码往返、匹配硬门槛、熔断、持久库不降级）、`LyricProvidersTest`（9 项：四源精确/搜索/错误候选过滤）、`OnlineLyricEngineTest`（8 项：逐字优先与缓存、行级 6 小时后升级、下载持久离线与删除清理、并发去重、超时取快源、熔断半开恢复、过期缓存不降级、离线无缓存报错）。完整门禁通过：`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（39 套件 / 237 项，0 失败）、`:androidApp:testDebugUnitTest`（86 套件 / 485 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）。`aapt2` 确认 `package=com.explayer.app`、`versionCode=105`、`versionName=1.4.8-pre.4`、`application-label=Explayer`、`native-code=arm64-v8a`；`zipalign -c 4` 与 v2 / v3 签名通过，证书沿用 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。发布时指定真机 `3B15AV00WL600000` 未连接 adb，未执行真机覆盖安装与真机验收。
- 产物与发布：`dist/Explayer-1.4.8-pre.4-arm64.apk` 25,065,528 B、SHA-256 `5efb1f25e8ed0e432840a66dd6e65c765bb01bf74f658115d4e4f2a1e1713bff`；生成源码快照并更新 `dist/RELEASE_NOTES.md`、`dist/SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.8-pre.4`，创建公开 Pre-release：https://github.com/lwhhz/Explayer/releases/tag/v1.4.8-pre.4 。
