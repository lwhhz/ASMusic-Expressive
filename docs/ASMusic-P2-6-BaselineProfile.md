# Baseline Profile 与 Macrobenchmark 落地说明（P2-6）

## 已落地内容

- 新增 `baselineprofile` 模块（`com.android.test`），应用 `androidx.baselineprofile` 1.5.0 插件，目标模块 `:androidApp`。
- `:androidApp` 应用同一插件，并声明 `implementation(libs.androidx.profileinstaller)` 与 `baselineProfile(project(":baselineprofile"))`。
- `BaselineProfileGenerator.startup()` 覆盖冷启动到首页首帧的关键路径；`StartupBenchmarks` 定义冷启动 TTID/TTFD 基准（`CompilationMode.None` 对比 `CompilationMode.Partial(BaselineProfileMode.Require)`，均为 5 次 COLD 启动）。
- 已在本机真机（`23013RK75C`，Android 17 / API 37，arm64-v8a）生成并提交：
  - `androidApp/src/release/generated/baselineProfiles/baseline-prof.txt`（2,095,966 字节，含 632 条 `com/kyant/` 应用类规则及依赖规则）
  - `androidApp/src/release/generated/baselineProfiles/startup-prof.txt`（仅启动旅程，当前内容与 baseline 相同）
- release APK 已合并自带 profile：`assets/dexopt/baseline.prof` 从 10,310 字节增至 13,120 字节，`baseline.profm` 为 742 字节。

## 产物核验

```powershell
# 重新生成（连接 API 33+ 真机或模拟器；非 root 设备即可）
./gradlew.bat :androidApp:generateReleaseBaselineProfile

# 构建发布包并核对 profile
./gradlew.bat :androidApp:assembleRelease :androidApp:lintRelease ktlintCheck
```

合并后的 profile 中间产物位于 `androidApp/build/intermediates/merged_art_profile/release/mergeReleaseArtProfile/baseline-prof.txt`（2,740,244 字节）；R8 压缩后写入 APK 的 `assets/dexopt/baseline.prof`。

## 冷启动基准运行方式

```powershell
# 先确认 shell 已是 root（本机 KernelSU 开启后 `adb shell id` 为 uid=0）
adb root

./gradlew.bat :baselineprofile:connectedNonMinifiedReleaseAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.asmusic.baselineprofile.StartupBenchmarks" `
  "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=Macrobenchmark"
```

> 必须显式传 `androidx.benchmark.enabledRules=Macrobenchmark`；否则 `MacrobenchmarkRule` 会以 `AssumptionViolatedException` 跳过（测试结果表现为 2 skipped）。

### 冷启动实测数据（2026-12-23，23013RK75C / Android 17，5 次 COLD，单位 ms）

| 编译模式 | TTID min / median / max | TTFD min / median / max |
| --- | --- | --- |
| Baseline Profile（Partial + Require） | 1125.4 / 1734.3 / 1864.4 | 1245.2 / 1832.0 / 1955.4 |
| 无预编译（None） | 1754.0 / 1822.3 / 1855.0 | 1978.2 / 2100.1 / 2201.2 |

- 开启 Baseline Profile 后：TTFD 中位数 2100.1 → 1832.0 ms（减少 268.1 ms，约 12.8%），TTID 中位数 1822.3 → 1734.3 ms（减少 88.0 ms），TTID 最小值 1754.0 → 1125.4 ms。
- 之前 root 兼容问题（`Cannot check size of /data/misc/perfetto-traces/trace_output.pb`）在 `adb shell id` 为 root（uid=0）后不再出现，`StartupBenchmarks` 正常输出指标（0 skipped / 0 failed），每次迭代的 perfetto trace 保存在设备 `/sdcard/Android/media/com.asmusic.baselineprofile/additional_test_output/`。
- 每个用例 5 个样本的 min/median/max 见上表；样本较少，只作为本机基线，不作发布门槛。

## 交互帧耗时基准（InteractionBenchmarks）

- 新增 `InteractionBenchmarks`：用 UiAutomator 依次点按底部标签「新歌 → 我的 → 统计 → 搜索 → 今天」（每次间隔 500 ms），`FrameTimingMetric` 采集帧耗时，对比 `CompilationMode.Partial(BaselineProfileMode.Require)` 与 `None`（各 5 次）。
- 运行方式：

```powershell
./gradlew.bat :baselineprofile:connectedNonMinifiedReleaseAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.asmusic.baselineprofile.InteractionBenchmarks" `
  "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=Macrobenchmark"
```

### 帧耗时实测数据（同上设备，5 次，单位 ms）

| 编译模式 | frameDurationCpuMs P50 / P90 / P95 / P99 | frameOverrunMs P50 / P90 / P95 / P99 |
| --- | --- | --- |
| Baseline Profile | 18.4 / 49.9 / 60.9 / 95.1 | 15.5 / 63.0 / 75.6 / 122.4 |
| None | 19.3 / 48.1 / 58.2 / 106.5 | 16.1 / 61.0 / 75.8 / 158.0 |

- Baseline Profile 主要改善尾帧：frameOverrun P99 158.0 → 122.4 ms，frameDurationCpu P99 106.5 → 95.1 ms；P50 也略有下降（19.3 → 18.4 ms）。
- 标签切换仍有 P90 50~61 ms 的帧耗时（重绘 + 页面数据加载），记为后续优化目标。

## 首页滚动帧耗时基准（ScrollBenchmarks）

- 新增 `ScrollBenchmarks`：在「今天」首页用 UiAutomator 上滑 4 次（浏览卡片列表）再下滑 2 次回到顶部，每次滑动后间隔 250 ms，`FrameTimingMetric` 采集帧耗时，对比 `CompilationMode.Partial(BaselineProfileMode.Require)` 与 `None`（各 5 次）。
- 运行方式：

```powershell
./gradlew.bat :baselineprofile:connectedNonMinifiedReleaseAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.asmusic.baselineprofile.ScrollBenchmarks" `
  "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=Macrobenchmark"
```

### 首页滚动实测数据（同上设备，5 次，单位 ms）

| 编译模式 | 帧数 min / median / max | frameDurationCpuMs P50 / P90 / P95 / P99 | frameOverrunMs P50 / P90 / P95 / P99 |
| --- | --- | --- | --- |
| Baseline Profile | 258 / 300 / 303 | 18.9 / 30.1 / 39.4 / 48.4 | 15.1 / 25.6 / 40.8 / 58.2 |
| None | 277 / 303 / 331 | 18.9 / 31.4 / 36.3 / 45.7 | 14.5 / 30.1 / 40.0 / 55.8 |

- 首页滚动整体 P50 接近 60 fps 预算（约 18.9 ms），Baseline Profile 对 P90 帧耗时/超时略有改善（31.4 → 30.1 ms、30.1 → 25.6 ms），P95/P99 与 None 互有高低，样本较少仅作本机基线。
- 首页滚动数据已写入 `artifacts/p31-scrollbench.txt` 及 `baselineprofile/build/outputs/connected_android_test_additional_output/nonMinifiedRelease/connected/23013RK75C - 17/`。

## 打开播放器/歌曲详情帧耗时基准（PlayerBenchmarks）

- 新增 `PlayerBenchmarks`：前置条件是设备已有当前播放歌曲（迷你播放条可见）；在「今天」首页点按 contentDescription 以「打开正在播放」开头的迷你播放条进入歌曲详情/播放器页，停留 1200 ms 后返回，再停留 600 ms，`FrameTimingMetric` 采集打开与返回过程的帧耗时，对比 `CompilationMode.Partial(BaselineProfileMode.Require)` 与 `None`（各 5 次）。
- 运行方式：

```powershell
./gradlew.bat :baselineprofile:connectedNonMinifiedReleaseAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.asmusic.baselineprofile.PlayerBenchmarks" `
  "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=Macrobenchmark"
```

### 打开播放器实测数据（同上设备，5 次，单位 ms）

| 编译模式 | 帧数 min / median / max | frameDurationCpuMs P50 / P90 / P95 / P99 | frameOverrunMs P50 / P90 / P95 / P99 |
| --- | --- | --- | --- |
| Baseline Profile | 69 / 83 / 87 | 25.7 / 67.5 / 115.9 / 169.4 | 24.8 / 111.4 / 154.0 / 237.6 |
| None | 65 / 69 / 95 | 26.3 / 66.7 / 97.1 / 231.2 | 25.9 / 104.8 / 150.2 / 339.6 |

- 打开详情页涉及封面、统计、歌词卡片等多个接口与首帧绘制，P90 帧耗时约 67 ms；Baseline Profile 主要降低尾帧（frameOverrun P99 339.6 → 237.6 ms、frameDurationCpu P99 231.2 → 169.4 ms），P50/P90 基本持平，后续可结合减少动效与首屏请求合并继续优化。
- 数据记录：`artifacts/p35-playerbench.txt` 与 `baselineprofile/build/outputs/connected_android_test_additional_output/nonMinifiedRelease/connected/23013RK75C - 17/`。

## 歌词页打开帧耗时基准（LyricsBenchmarks）

- 新增 `LyricsBenchmarks`：前置条件是设备已有当前播放歌曲且能加载歌词；在「今天」首页点迷你播放条进入歌曲详情，必要时上滑使「歌词」入口可见后点按进入沉浸式歌词页，停留 1500 ms 后返回并回到首页，`FrameTimingMetric` 采集打开/关闭过程的帧耗时，对比 `CompilationMode.Partial(BaselineProfileMode.Require)` 与 `None`（各 5 次）。
- 运行方式：

```powershell
./gradlew.bat :baselineprofile:connectedNonMinifiedReleaseAndroidTest `
  "-Pandroid.testInstrumentationRunnerArguments.class=com.asmusic.baselineprofile.LyricsBenchmarks" `
  "-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.enabledRules=Macrobenchmark"
```

### 歌词页打开实测数据（同上设备，5 次，单位 ms）

| 编译模式 | 帧数 min / median / max | frameDurationCpuMs P50 / P90 / P95 / P99 | frameOverrunMs P50 / P90 / P95 / P99 |
| --- | --- | --- | --- |
| Baseline Profile | 126 / 133 / 176 | 18.3 / 65.1 / 83.3 / 133.3 | 15.4 / 85.7 / 117.0 / 156.1 |
| None | 114 / 121 / 163 | 20.2 / 64.6 / 84.8 / 131.4 | 16.9 / 81.7 / 113.4 / 185.7 |

- 歌词页涉及详情页滚动与歌词卡片/沉浸式歌词合成，P90 帧耗时约 65 ms；Baseline Profile 主要改善 P50 与尾帧（frameOverrun P99 185.7 → 156.1 ms，P50 16.9 → 15.4 ms），P90/P95 与 None 接近。
- 数据记录：`artifacts/p36-lyricsbench.txt` 与 `baselineprofile/build/outputs/connected_android_test_additional_output/nonMinifiedRelease/connected/23013RK75C - 17/`。

## 测试分层补充（P2-6）

- JVM 单测扩至 36 个类 / 180 项（新增：剩余策略类测试、本地歌单/播放历史迁移与损坏恢复、统计聚合等），通过 `testOptions.unitTests.isReturnDefaultValues = true` 让 `Log` 等 android.jar 桩返回默认值，并通过可注入的 `rename`（`AtomicRename.kt`）让两个文件存储在 JVM 上测试原子替换与 `.bak` 回退；instrumentation 回归缩减为 59 个类文件。
- Node 侧新增 `server/test/`（`npm test`，Node 22 内置 `node --test`，9 项全部通过）：覆盖非回环无 Token 拒绝启动、非法端口拦截；内置 Node 音源服务缺少/错误 Token 401、健康检查、未知路由 404、超大请求体 413、正常音源解析，以及卡死音源在 `ASMUSIC_RESOLVE_TIMEOUT_MS` 预算内返回 `timeout`。
- `.github/workflows/android-ci.yml` 的构建任务已加入 Node 22 与 `server` 的 `node --test` 步骤。

## 后续可扩展的 CUJ

- `InteractionBenchmarks` / `ScrollBenchmarks` / `PlayerBenchmarks` / `LyricsBenchmarks` 已覆盖底部标签切换、首页滚动、打开播放器/歌曲详情、打开歌词页；这些交互基准依赖登录态、当前播放歌曲与在线数据，纳入 CI 门槛前需固定测试账号、缓存与网络条件。