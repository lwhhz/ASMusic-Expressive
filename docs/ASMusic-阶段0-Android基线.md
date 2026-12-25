# ASMusic 阶段 0 · Android 真机基线

2026-11-22 · 对应[项目诊断与整改计划书](<ASMusic-项目诊断与整改计划书.md>)。历史任务记录见[原任务书](<任务书-多平台登录与聚合搜索.md>)。

> **口径更正（2026-11-22，阶段 3 复核）**：本文全部读数取自 debuggable 调试包。阶段 3 的对照测量显示，调试包的帧耗时主要由 ART 解释器与 JIT 桥贡献（采样约 31%），同源代码打成非 debuggable 的接近发布配置后，慢帧从 17.5%–25.0% 降到 0.31%–0.33%，冷启动从 1664–1780 ms 降到 395–444 ms。本文数据保留为开发期历史记录，不再作为用户侧性能结论或发布门槛基线；新增对照见[阶段 3 性能基线复核](<ASMusic-阶段3-性能基线复核.md>)。

## 测量条件

- 设备 23013RK75C（mondrian），Android API 37。逻辑屏幕 1080 × 2400，覆盖密度 420 dpi，系统字号比例 1.0。测前显示采样约 60 Hz，实际刷新率未逐场景记录。
- 调试版 1.4.0-pre.3，安装时间 2026-11-22 11:24:54。Wi-Fi 开启，USB 供电，电池 29.4 °C。沿用现有账号、数据和缓存。
- 每个有效场景一轮。冷启动指结束进程后重新启动。启动时间取 am start -W 的 TotalTime，帧数据取 gfxinfo，PSS 为场景结束后的单点快照。交互场景先重置帧统计。截图和原始文本已保存。

## 测量结果

| 场景 | 经典悬浮：帧数 / P95 / 慢帧 / PSS | 一体化：帧数 / P95 / 慢帧 / PSS |
|---|---|---|
| 进程冷启动 | 63 / 550 ms / 9.52% / 188 MiB | 21 / 700 ms / 28.57% / 181 MiB |
| 五标签切换一轮 | 66 / 1000 ms / 24.24% / 442 MiB | 86 / 650 ms / 18.60% / 221 MiB |
| 新歌列表四次滑动 | 296 / 113 ms / 0.00% / 269 MiB | 330 / 105 ms / 0.00% / 207 MiB |
| 我的 → 本地音乐 | 184 / 93 ms / 0.00% / 263 MiB | 184 / 89 ms / 0.00% / 218 MiB |
| 歌曲详情或全屏播放器 | 12 / 600 ms / 50.00% / 345 MiB | 38 / 200 ms / 39.47% / 233 MiB |

冷启动 TotalTime 分别为 1458 ms、1330 ms。两种播放器入口的用户动作不同：经典从歌单点歌进入歌曲详情，一体化从底栏上拖展开。慢帧采用系统当前口径。即使显示 0%，也应同时看帧耗时分布和 legacy 计数。首轮样本用于定位复测优先级，发布判断需相同负载重复采样，特别是标签切换和冷启动。内存数据受页面、进程历史和缓存影响。

第一次标为 merged 的采集实际仍处于经典模式，已排除。有效的一体化样本来自先在设置确认勾选后重新采集的目录。经典播放器第一次点击没有产生帧，已改用实际歌单歌曲行并重测。测试结束已恢复原有的一体化模式，并核验设置勾选。

## 入口与截图矩阵

| 路径 | 经典悬浮 | 一体化 | 证据等级 |
|---|---|---|---|
| 启动 → 今天 | 已采集 | 已采集 | 截图和启动时长 |
| 今天 → 新歌 → 我的 → 统计 → 搜索 → 今天 | 已采集 | 已采集 | 整段统计和终态截图，逐标签内容待单独核验 |
| 新歌列表上下滚动 | 已采集 | 已采集 | 场景统计和终态截图 |
| 我的 → 本地音乐 | 已采集 | 已采集 | 场景统计和终态截图，授权和实际播放沿用 P5 验证 |
| 歌单点歌 → 详情 | 真机树确认歌曲、评论和专辑曲目可见 | 当前点歌走全屏播放器 | 经典真机确认，一体化路由经源码确认 |
| 底栏上拖 → 全屏播放器 | 经典另有胶囊入口 | 真机树确认正在播放、收藏、队列和音质 | 一体化真机确认 |
| 全屏 → 歌词、歌曲信息、收藏、队列 | 歌曲详情有信息入口 | 信息入口缺失，歌词依赖封面手势 | 源码核对，逐项回归待做 |
| 下载结果 | 歌曲行徽标，暂无统一已下载页 | 同左 | 旧轮次真机通过断网重启播放，入口经源码核对 |
| 账号管理、深层设置、三平台搜索 | 源码已盘点 | 同左 | 分平台真机回归待做 |

[经典歌曲详情截图](<../artifacts/baseline-android/classic-player.png>) · [一体化播放器截图](<../artifacts/baseline-android-verified/merged-player.png>) · [经典本地音乐截图](<../artifacts/baseline-android/classic-library.png>) · [一体化本地音乐截图](<../artifacts/baseline-android-verified/merged-library.png>)

## 复跑

在同一设备上打开应用，从设置选定测试模式并核对勾选。用[测量脚本](<../scripts/measure-android-baseline.sh>)逐个运行场景。使用不同的输出目录保存复测。脚本按 1080 × 2400 的控件坐标操作。

```bash
export ADB=/c/Users/Administrator/AppData/Local/Android/Sdk/platform-tools/adb.exe
bash scripts/measure-android-baseline.sh e91fb0f merged startup artifacts/baseline-repeat
bash scripts/measure-android-baseline.sh e91fb0f merged tabs artifacts/baseline-repeat
```

其他场景名为 scroll、library、player。运行一体化 player 前回到今天，确认已恢复一首歌曲。运行经典 player 前打开「我的 → 日语流行」，让 otukare 在可见的首行。采集后核对终态画面。阶段 3 再用接近发布的构建为冷启动、标签切换和播放器入口跑多轮受控比较，并补齐歌词冷启动、弱网切歌、长列表规模和第二台设备。

[经典标签切换原始记录](<../artifacts/baseline-android/classic-tabs-gfx.txt>) · [一体化标签切换原始记录](<../artifacts/baseline-android-verified/merged-tabs-gfx.txt>) · [一体化冷启动记录](<../artifacts/baseline-android-verified/merged-startup-start.txt>)
