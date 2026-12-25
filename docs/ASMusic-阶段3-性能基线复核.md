# ASMusic 阶段 3 · 性能基线复核

2026-11-22 · 对应[项目诊断与整改计划书](<ASMusic-项目诊断与整改计划书.md>)第 5 节。阶段 0 读数见[Android 真机基线](<ASMusic-阶段0-Android基线.md>)，阶段 1、2 见[核心入口](<ASMusic-阶段1-核心入口.md>)、[组件统一](<ASMusic-阶段2-组件统一.md>)。

## 0. 结论摘要

1. **阶段 0 的慢帧读数全部来自 debuggable 调试包。** 同源代码打成接近发布配置（R8 压缩、非 debuggable）后，同一设备同一场景的慢帧比例从 17.5%–25.0% 降到 0.31%–0.33%，冷启动 TotalTime 从 1664–1780 ms 降到 395–444 ms。调试包上的帧耗时主要由 ART 解释器与 JIT 桥贡献（采样占比约 31%），不能当作用户体验证据。
2. **接近发布配置下仍高于 16.7 ms 帧预算的是转场类场景**：一体化播放器上拖展开 28 ms（P50）、收起 29 ms、歌曲详情进入 32 ms、歌词进入 22 ms；标签切换（14–17 ms）、新歌滚动（17.8 ms）、本地音乐（P95 48 ms）已达标。
3. **瓶颈位置随构建变化**：调试包卡在 UI 线程的布局与录制（P90 98 ms），接近发布配置反过来是 RenderThread（P50 6.8 ms）成为主要成本，UI 线程只剩 1–2 ms。
4. 测量基座有三处缺口，直接决定下一步能做什么：release 包逐帧 profile 缓冲不稳定；本机 logcat 被禁用（调试包里的 `ASMusicFrame` 监控写不进日志）；perfetto 配置与 trace_processor 不可用。

本轮改动：`AndroidManifest.xml` 增加 `<profileable android:shell="true" />`（测量前提，已批准）。形变材质的两版实验（E5/E6）只用于取证，源码已回滚，未留在仓库里。

## 1. 测量条件

| 项 | 值 |
|---|---|
| 设备 | 23013RK75C（mondrian），Android API 37，物理 1440×3200 / 560 dpi，应用运行在 1080×2400 / 420 dpi 覆盖 |
| 刷新率 | `mActiveRenderFrameRate` 60.000004 Hz；帧预算 16.67 ms |
| 系统状态 | 电量 100%，电池温度 29.7 °C，系统字号 1.0，USB 供电，Wi-Fi 开启 |
| UI 模式 | 装机实测为**一体化底栏**（设置勾选），与阶段 2 文档「已恢复经典悬浮」不一致，见第 6 节。主表按一体化模式采集，经典模式只补测冷启动与标签切换 |
| 调试包 | 1.4.0-pre.3，debuggable，安装 2026-11-22 12:26:10（沿用阶段 2 构建） |
| 接近发布包 | 同一工作区 `:androidApp:assembleRelease`（`isMinifyEnabled=true`、`isShrinkResources=true`），命令行注入 debug 签名安装，**未改动仓库文件**；安装 12:42:23 |
| 数据来源 | `am start -W`（TotalTime）、`dumpsys gfxinfo`（系统口径慢帧与分位）、`dumpsys gfxinfo framestats`（逐帧分段）、`dumpsys meminfo`、`simpleperf --app`（采样栈） |
| 每场景流程 | `force-stop` → 冷启动 → 等 8 s → `gfxinfo reset` → 动作 → 等 1 s → 采集 |

接近发布包的完整命令（签名与密码来自本机 debug keystore，不写入仓库）：

```bash
export ANDROID_HOME=C:/Users/Administrator/AppData/Local/Android/Sdk
export JAVA_HOME=C:/Users/Administrator/.jdks/jbr-21.0.11
./gradlew :androidApp:assembleRelease --console=plain \
  -Pandroid.injected.signing.store.file=$HOME/.android/debug.keystore \
  -Pandroid.injected.signing.store.password=android \
  -Pandroid.injected.signing.key.alias=androiddebugkey \
  -Pandroid.injected.signing.key.password=android
```

复跑脚本：[measure-stage3.sh](<../scripts/measure-stage3.sh>)、[measure-stage3-tabs-loop.sh](<../scripts/measure-stage3-tabs-loop.sh>)、[measure-stage3-longlist.sh](<../scripts/measure-stage3-longlist.sh>)，原始数据在 `artifacts/stage3-measure/{r1,r2,r3,release,release-classic}/`。注意 r1–r3 目录内的文件名沿用阶段 0 脚本的 `classic` 前缀，但运行时 App 处于一体化模式（脚本以经典模式坐标驱动），按第 6 节的模式差异解读。

```bash
ADB=/c/Users/Administrator/AppData/Local/Android/Sdk/platform-tools/adb.exe \
  bash scripts/measure-stage3.sh e91fb0f artifacts/stage3-measure/release 3 all
```

## 2. 冷启动与标签切换

| 场景 | 构建 / 模式 | 次数 | 读数 |
|---|---|---|---|
| 冷启动 TotalTime | 调试包 | 3 | 1780 / 1664 / 1710 ms |
| 冷启动 TotalTime | 接近发布 · 一体化 | 3 | 395 / 439 / 415 ms |
| 冷启动 TotalTime | 接近发布 · 经典 | 2 | 424 / 444 ms |
| 五标签切换 | 调试包 | 4 | 帧数 52–228；慢帧 **17.5%–25.0%**；P50 53–150 ms；P90 350–1000 ms；P95 600–1250 ms |
| 五标签切换 | 接近发布 · 一体化 | 3 | 帧数 644–648；慢帧 **0.31%**；P50 14 ms；P90 26–28 ms；P95 31–34 ms |
| 五标签切换 | 接近发布 · 经典 | 1 | 帧数 612；慢帧 **0.33%**；P50 17 ms；P90 32 ms；P95 44 ms |

调试包标签切换的 4 次读数离散较大（P50 53→150 ms），与首访页面缓存、点击节奏和采样窗口有关；接近发布包 3 次几乎重合，说明该配置下读数稳定、可作对照。

## 3. 转场与其他场景（接近发布配置）

| 场景 | 帧数 | 系统口径慢帧 | P50 | P95 |
|---|---|---|---|---|
| 一体化播放器上拖展开 | 120 | 0.83% | **28 ms** | 81 ms |
| 播放器下拖收起 | 112 | 0.89% | **29 ms** | 81 ms |
| 歌单 → 歌曲详情 | 38 | 2.63% | **32 ms** | 93 ms |
| 详情 → 歌词（AMLL） | 196 | 1.02% | **22 ms** | 44 ms |
| 歌词 → 返回 | 74 | 0.00% | — | 32 ms |
| 新歌列表四次滑动 | 680 | 0.00% | 17.8 ms | 20 ms |
| 我的 → 本地音乐 | 38 | 0.00% | — | 48 ms |

对照：调试包同场景为播放器入口 12–38 帧、慢帧 39%–50%（阶段 0 表），歌曲详情进入 22 帧、慢帧 13.64%、P50 61 ms、P95 150 ms，返回 24 帧、P50 38 ms、P95 93 ms。

## 4. 帧内分段

逐帧分段只在调试包上稳定取得（release 包 `framestats` 缓冲对详情/歌词等场景返回空行，见第 5 节）。

调试包 · 一体化标签切换（111 帧）：

| 分段 | P50 | P90 | P95 | 最大 |
|---|---|---|---|---|
| UI（AnimationStart → SyncQueued） | 9.8 | 98.3 | 193.6 | 623.7 |
| 其中布局（→ PerformTraversalsStart） | 5.3 | 59.9 | 109.7 | 276.6 |
| 其中录制（DrawStart → SyncQueued） | 2.3 | 38.3 | 95.4 | 346.9 |
| RenderThread（issue → swap） | 3.6 | 7.7 | 11.0 | 25.9 |
| 整帧（intended → completed） | 30.6 | 243.0 | 421.1 | 1031.1 |

接近发布 · 一体化标签切换（3 次，每次 120 帧）：

| 分段 | P50 | P90 | P95 | 最大 |
|---|---|---|---|---|
| UI | 1.0–1.1 | 2.1–2.5 | 2.8–4.0 | 7.6 |
| 其中布局 | 0.5 | 1.5–1.8 | 2.0–3.1 | 6.2 |
| 其中录制 | 0.4 | 0.6–0.7 | 0.7–0.8 | 2.5 |
| RenderThread | 6.8–7.0 | 8.1–8.2 | 8.3–8.5 | 11.8 |
| 整帧 | 14.2–14.3 | 15.9–17.2 | 17.8–21.7 | 25.6 |

接近发布 · 新歌滚动（120 帧）：UI P50 1.3 / 布局 0.6 / 录制 0.6 / RenderThread 7.3 / 整帧 17.8 ms。

## 4.1 形变成本归因实验（本轮追加）

形变（上拖展开 / 下拖收起）是接近发布配置下唯一明显超出帧预算的场景。为定位成本，依次做了单因素实验构建（每次只改一处，同一设备、同一手势、同一采集流程；RT 为 RenderThread 段 p50/p90，单位 ms）：

| 变体 | 改动 | 展开 RT | 收起 RT | gfx P50 / P95（展开、收起） |
|---|---|---|---|---|
| 基线 | 无 | 10.8 / 30.7 | 12.4 / 32.3 | 28/69 · 38/77 |
| E1 | 去掉封面背景的 `Modifier.blur(14.dp)` | 9.9 / 22.4 | 11.8 / 27.8 | 32/69 · 34/77 |
| E2 | 去掉播放器自身那层 `drawBackdrop` 玻璃 | **2.7 / 8.8** | **2.8 / 5.8** | **14/23 · 15/21** |
| E3 | 保留模糊与质感、只去掉 `lens()` 折射 | 无变化 | 无变化 | 29/69 · 29/69 |
| E4 | 模糊半径 8 dp → 3 dp（保留 `lens`） | 11.5 / 27.0 | 12.2 / 29.7 | 29/61 · 30/85 |
| E5 | 手势期间换成静态材质（`graphicsLayer` alpha + `clip` 圆角 + 竖向渐变） | 5.9–8.8 / 14.2–24.4 | 5.9–10.7 / 15.3–21.6 | 21–28 / 32 |
| E6 | 同材质改成 `drawBehind` 直画圆角矩形（不建图层、不 clip） | **3.7–4.6 / 8.2–14.1** | **3.7–4.6 / 8.2–14.1** | 20–21 / — |
| E7 | 手势期间改画冻结的窗口快照（PixelCopy，1/10 缩放）+ alpha 直接乘进 draw + 形变期关掉封面背景模糊 | 4.5–4.9 / 8.3–10.5 | 4.0–4.5 / 5.6–6.4 | 17–18 / — |
| E8 | 快照改取页面图层（`GraphicsLayer.toImageBitmap()`，不含底栏与浮层） | **4.5 / 8.2–9.3** | **4.3 / 6.0** | **17.9–18.2** / — |

结论：

- **成本不在 Compose 侧**。形变期间 UI 线程只有 4.2–4.9 ms（P50），布局 1.8 ms、录制 2.4 ms；全部高于预算的部分都在 RenderThread，且随"播放器自身那块玻璃层"出现或消失整体变化一个数量级（E2 让 RT 降到 2.7 ms）。
- **不是半径问题，也不是折射问题**。E3、E4 证明 `lens()` 与模糊半径几乎不影响耗时；成本来自每帧按新尺寸重新采集并重绘一次 backdrop（面板在形变中每帧改变高度与位置）。
- 底栏那块静态玻璃不产生这个问题（它不移动，静止时零重绘），所以问题只出现在会逐帧改尺寸的那一层。
- E1 的收益（RT p90 降低约 27%）伴随详情页背景观感变化，不作为默认改动。
- 把手势期间的面板换成静态材质（E5/E6）能把 RT 压到 3.7–4.6 ms、整帧 P50 压到 20–21 ms，但拖动中面板从"磨砂玻璃"变成"近黑实底"，与计划书阶段 3 退出条件「未引入体验回退」冲突，未采用。对比截图见 [原材质](<../artifacts/stage3-measure/exp/mid-drag-1.png>) 与 [静态材质](<../artifacts/stage3-measure/exp/b-mid-drag-1.png>)。

### 4.1.1 落地方案：冻结背景快照（决策 C）

E7/E8 是最终采用的实现，效果接近"整层去掉"的下限，同时保留磨砂玻璃观感：

- **手势开始时抓一次背景快照**：优先 `backdrop.graphicsLayer.toImageBitmap()`（页面图层，不含底栏与浮层，对应 [MusicApp.kt:536](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L536>) 的 `layerBackdrop`），失败时退回 Android 端的 PixelCopy 窗口截图。
- **形变期间只画这张静态图**：按窗口坐标对齐、`clipPath` 裁成面板轮廓，再叠原来的暗色表面（0.62）与顶部高光；不再每帧重采背景。
- **alpha 直接乘进各笔 draw**，不再为整块面板开 `graphicsLayer` 离屏层（E5 → E6 的差距就来自这层）。
- **形变期间关掉封面背景的 14 dp 模糊**（`p >= 0.999f` 才开），静止态外观不变。
- 非 Android 平台（无快照能力）仍走原来的实时玻璃，行为不变。

实测：展开整帧 P50 29.1 → 17.9–18.2 ms（RT p90 30.7 → 8.2–9.3），收起 P50 52.3 → 17.9–18.1 ms（RT p90 32.3 → 6.0），两个方向都进到 16.7 ms 预算附近。

形变中的玻璃只在 0 < progress < 0.85 时可见（progress = 0 与 1 时 alpha 都为 0），**任何静止状态都不受影响**；因此"手势期间换材质"不改变收起态与展开态的外观，只改变拖动过程的观感。

## 4.2 设备端测量链路补充

按第 9 节决策，`androidApp/src/main/AndroidManifest.xml` 已加入 `<profileable android:shell="true" />`。之后 release 构建上 `dumpsys gfxinfo framestats` 能稳定拿到逐帧分段（形变可 65 / 54 帧），`simpleperf record --app` 也能在非 debuggable 包上采样（形变采样中 RenderThread 占 50.5%，主线程 42.0%；RT 采样里 Skia 字形栅格化与驱动符号占比较高，另有明显的内存分配抖动）。

## 4.3 长列表与封面（2000 首）

测试数据：注入 3 条可删除的合成歌单（50 / 500 / 2000 首，全部指向同一张已缓存封面），验证后已删除并恢复原始数据。测量在接近发布配置、同一会话内完成，刷新率 120 Hz。

| 场景（2000 首） | 改前（`Column` + `verticalScroll`，全部行一次性组合） | 改后（`LazyColumn` + 惰性行） |
|---|---|---|
| 打开歌单：帧数 / 慢帧 | 4 帧 / 50% | 86 帧 / 1.16% |
| 打开歌单：P50 / P95 | 4700 ms / 4700 ms | 15 ms / 32 ms |
| 打开后 PSS | **501 MB** | 130 MB |
| 六次滑动：帧数 / 慢帧 | 38 帧 / 50% | 1394 帧 / 0.07% |
| 六次滑动：P50 / P95 | 300 ms / 500 ms | 11 ms / 13 ms |
| 滑动后 PSS | **521 MB** | 148 MB |

50 首与 500 首在改后与 2000 首几乎一致（滑动 P50 10–11 ms、P95 13 ms、PSS 145–147 MB），说明成本已与歌单长度解耦。改前 2000 首那次，组合与首帧直接把主线程堵了约 4 秒，属于随时可能 ANR/OOM 的量级。

改动：

- [LocalPlaylistPage.kt](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/LocalPlaylistPage.kt>)：正文从 `Column`+`verticalScroll` 改为 `LazyColumn`（工具栏、计数、空态转成 item，歌曲行转成 `items(key = platformKey)`），管理模式与普通模式共用同一套惰性行；管理模式的 44 dp 封面从 512 px 档降到 256 px。
- [MusicApp.kt](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt>)：本地歌单页改用共享的 `playlistScroll`（LazyListState），进入时回到顶部。
- [PlayQueueSheet.kt](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/PlayQueueSheet.kt>)：40 dp 队列封面改为 256 px 档。
- [MusicBridgeImpl.kt](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MusicBridgeImpl.kt>)：同一张图（url + maxEdge）的并发请求合并为一次解码/下载，避免列表里多行共用封面时重复取图。

未做：「我的」页仍是 `Column`+`verticalScroll`（条目数受歌单数量约束，当前规模下无可测代价）；封面落盘统一 800 px 的策略未改。

## 5.1 刷新率与跨时段漂移（标签切换）

针对阶段 3 记录里「标签切换 12:44 测得 P50 14 / P90 26–28，17:50 之后稳定在 P50 17 / P90 36–42」的问题：

- 同一会话连续 10 轮（60 Hz）：P50 恒为 17 ms，P90 32–42 ms，慢帧 0.49–0.51%，帧数 594–616 —— 会话内方差很小。
- 用同一构建做「去掉 `profileable`」A/B 构建，三次读数（P50 16–22、P90 36–38）与带 `profileable` 一致 —— 排除 manifest 因素。
- 设备重启后刷新率从 60 Hz 变为 **120 Hz**（`mActiveModeId` 回到 2，`mActiveRenderFrameRate=120.00001`）：同一构建同一脚本变成 P50 10–11 ms、P90 20–21 ms、慢帧 0.16%、帧数 1230。
- 尝试用 `settings put system peak_refresh_rate / min_refresh_rate 60.0` 固定帧率无效（`cmd display` 在本 ROM 没有设置模式的子命令），因此这台设备上帧率只能在测量时**记录**、不能**固定**。

结论：显示模式（60/120 Hz）对每帧耗时的影响约 40%，远大于被查的那 10 ms 漂移；12:44 与 17:50 同为「报告的 60 Hz」但仍有 3 ms 差，未找到确定原因（温度 28.8 °C、热状态 0、内存更低都不是解释）。可以确认的是：标签切换路径上本轮改动的代码都不执行（形变玻璃只在 `0 < progress < 0.85` 绘制），所以漂移不是本轮代码引起的。此后所有跨会话比较都必须同时记录 `mActiveModeId` 与 `mActiveRenderFrameRate`，并优先在同一会话内交替 A/B。

## 5. 测量基座缺口

| 缺口 | 证据 | 影响 |
|---|---|---|
| 本机 logcat 被禁用 | `adb logcat -d` 恒为 0 行；`log -t ASMUSIC_TEST hello` 也取不到 | 调试包里 [MainActivity.kt:164](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MainActivity.kt#L164>) 的轻量帧监控（`ASMusicFrame`，含 `debugPage`）无法取证；需要换回设备端落盘或 instrument 输出 |
| 未加 profileable 时逐帧数据不全 | 加 profileable 之前，release 包的 `framestats` 在标签切换/滚动/本地音乐可取到 120 帧，在详情、歌词场景返回表头 0 行 | 详情与歌词的逐帧分解仍待复测；形变场景在加 profileable 后已稳定（65 / 54 帧，见第 4.1 节） |
| 采样受限 | `simpleperf record -p` 对非 root 拒绝；`--app` 需要 debuggable 或 profileable 包 | 加入 `<profileable android:shell="true" />` 后 release 包已可采样（第 4.2 节）；调试包的 4528 采样保留作解释器占比证据 |
| perfetto 不可用 | `/system/bin/perfetto` 存在，但配置文件在 `/data/local/tmp` 无法打开（errno 13），`trace_processor` 不可达 | 未采用系统跟踪路线 |

调试包标签切换的 14 s 采样（4528 samples，cpu-cycles:u）中，ART 解释器与调用桥合计约 31%：`ExecuteSwitchImplCpp` 10.8%、`artQuickToInterpreterBridge` 9.3%、`DoCall` 7.8%、`Execute` 2.1%、`GetFieldInfo` 1.3%，另有 `Jit::MaybeDoOnStackReplacement` 2.9%、`Jit::MethodEntered` 1.0%、`FindMethodToCall` 0.8%。Compose 自身符号合计不足 2%（`NodeCoordinator.rectInParent` 0.3%、`SemanticsNode.fillOneLayerOfSemanticsWrappers` 0.3%）。

## 6. 与现有文档的冲突

- 阶段 2 文档写「测试结束恢复装机时读取到的经典悬浮模式」，实测设置里勾选的是**一体化底栏**。本轮测量因此按一体化模式坐标进行，经典模式只补测了两项；两种模式的坐标差异（标签中心 117/328/539/751/963 对应一体化，142/341/540/745/945 对应经典）也是据此确认的。
- 阶段 0 的读数（含计划书 §5.1 的 679 个慢帧、P95 73 ms 混合样本）均来自调试包，需要标注口径，否则会被当作发布门槛基线。

## 7. 内存读数

| 场景 | 调试包 | 接近发布 |
|---|---|---|
| 冷启动后 PSS | 182.5 MiB | 136.8 MiB |
| 标签切换后 PSS | 222.9 MiB | 167.0 MiB |
| 歌词页 PSS（WebView=1） | 未采集 | 202.3 MiB |

## 8. 开源调研（未采用，供决策）

| 参考 | 许可证 | 活跃度 | 与本项目匹配 | 成本与风险 |
|---|---|---|---|---|
| [Macrobenchmark](https://developer.google.cn/jetpack/androidx/releases/benchmark)（`benchmark-macro-junit4` 1.5.0） | Apache-2.0 | 1.5.0 于 2026-10-07 发布 | 启动/帧端到端基准与 Baseline Profile | 需独立 `com.android.test` 模块、release-like 变体与真机；与 AGP 9.3.2 的组合未验证 |
| [JankStats](https://developer.android.google.cn/topic/performance/jankstats)（`metrics-performance` 1.0.0） | Apache-2.0 | 1.0.0 为最新稳定版 | 场景级卡顿长期观测 | 需在产品代码里挂 Window 与场景 state；API 24 以下回退 OnPreDraw |
| [Composition tracing](https://developer.android.google.cn/develop/ui/compose/tooling/tracing)（`runtime-tracing` 1.13.0） | Apache-2.0 | 已有 1.14.0-alpha01 | 重组切片进 Perfetto | 需 API 29+ 且依赖 Perfetto 分析链路，本机 `trace_processor` 不可用 |
| [android/performance-samples](https://github.com/android/performance-samples) | Apache-2.0 | 2026-11-21 有推送，未归档 | Macrobenchmark、JankStats、重组追踪样例 | 仅作参考模板；不能直接移植进 KMP 结构 |
| [android/nowinandroid](https://github.com/android/nowinandroid) | Apache-2.0 | 2026-11-22 有推送，未归档 | 多模块 Compose 基准结构 | 结构参考，模块级比对未做 |

上述调研只用于方案参考，按现有约束未引入任何依赖。

## 9. 待决策

1. **基线口径（2026-11-22 已批准）**：阶段 0 文档与计划书 §5.1 已加口径更正，本轮接近发布配置读数作为阶段 3 对照。
2. **测量前提（2026-11-22 已批准）**：manifest 已加 `<profileable android:shell="true" />`，release 上的逐帧分解与 `simpleperf --app` 可用，第 4.1 节实验即在此基座上完成。
3. **形变材质（2026-11-22 已决策 C 并落地）**：冻结背景快照方案见第 4.1.1 节；A（静态实底）与 B（保留实时玻璃）未采用。
4. **长列表与封面（2026-11-22 已落地）**：本地歌单页改为惰性列表、小行封面降到 256 px、同一张图并发请求合并，见第 4.3 节。仍未做：「我的」页整列组合、封面落盘 800 px 策略、在线歌单并发上限（需要弱网场景）。
5. **设备与网络**：弱网场景已获授权（adb 限速/代理），尚未执行；显示模式在重启后从 60 Hz 变为 120 Hz，跨会话比较必须先记录模式，见第 5.1 节。

## 10. 限制

单设备、单次场景、60 Hz、无中端对照、无弱网注入；标签切换在 12:44 与 14:05 两次测量之间出现约 +10 ms 的 P90 漂移，已用同一构建做 A/B 排除 `profileable` 因素，判定为设备/内容状态漂移，未找到确定原因，跨时段比较需要重测同一构建；测试期间多次用接近发布包（含 profileable 与各实验变体）替换调试包；长列表测量用的 3 条合成歌单（50/500/2000 首）与原始歌单数据备份见 `artifacts/stage3-measure/drift/`，测完已删除合成歌单并从备份还原。设备最终恢复调试包与一体化底栏模式；测试过程中当前播放曲目被切到 ROSÉ《On The Ground》，其余账号、下载与偏好未改动。
