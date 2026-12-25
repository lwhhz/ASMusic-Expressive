# ASMusic 版本留痕约定

2026-11-22 · 首次建立。此前所有改动只能靠文档记录，无法 diff 回溯；本文件定义此后所有整改的留痕方式。

## 1. 仓库现状

| 项 | 值 |
|---|---|
| 位置 | 工作区根目录（`D:\AI项目\ASMusic-1.3.68`） |
| 初始化 | 2026-11-22，`git init -b main`，仅本地，**无远端** |
| 基线提交 | `293bdc8` `chore: 建立版本留痕基线（阶段 0–3 成果快照）` |
| 跟踪文件 | 937 个（基线 293bdc8 为 935，加入本文件与回归清单后为 937）；含 Node 运行时 .so 三件套 |
| 仓库体积 | `.git` 约 38 MB |
| 行尾处理 | `core.autocrlf=false`，以工作区原样入库 |

## 2. 什么入库

- 源码：`app/`、`androidApp/`、`backdrop/`、`server/`、`iosApp/`、`web/`
- 文档：`docs/`（阶段文档、复核、回归清单）
- 脚本：`scripts/`（构建与测量脚本，含 `measure-stage3*.sh`）
- 设计资源：`artworks/`、图标与截图资源
- 构建配置：`build.gradle.kts`、`settings.gradle.kts`、`gradle/`、`gradle.properties`、`.gitattributes`、`.gitignore`

## 3. 什么不入库

| 排除项 | 原因 |
|---|---|
| `artifacts/` | APK、截图、原始 gfxinfo 抓取，约 1.5 GB；按 [测量数据说明](<../artifacts/stage3-measure/README.md>) 复跑即可 |
| `build/`、`*/build/`、`.gradle/`、`.kotlin/` | 构建产物与缓存 |
| `keys/`、`local.properties` | 签名材料与本机 SDK 路径 |
| `.idea/`、`.vscode/` | IDE 配置 |

## 4. 提交约定

- **一个小批次一次提交**：一次只包含一个可验收的改动（例如"本地歌单改惰性列表"），不要把多个不相关改动混在一起。
- **消息格式**：`type(scope): 摘要`，type 取 `feat`、`fix`、`perf`、`refactor`、`docs`、`test`、`chore`。
- **性能类提交必须带对照**：消息正文里写清改动前后的关键读数，并注明设备显示模式（60 Hz / 120 Hz）与构建类型（调试包 / 接近发布包）。原因见[阶段 3 复核第 5.1 节](<ASMusic-阶段3-性能基线复核.md>)。
- **验收记录**：阶段级验收写在 `docs/ASMusic-阶段N-*.md`，提交消息引用该文档路径。
- **不做的事**：不 amend 已作为验收依据的提交；不在同一个提交里同时改文档与无关代码（除非该文档就是这次改动的说明）。

## 5. 如何复核一次改动

```bash
git log --oneline                     # 看批次顺序
git show --stat 293bdc8               # 看某个提交包含哪些文件
git diff 293bdc8 HEAD -- app/src      # 只看某目录的累计改动
git log -p -- androidApp/src/main/java/com/kyant/backdrop/catalog/MusicBridgeImpl.kt
```

## 6. 已知冲突（需要决策）

`.gitattributes` 只有一行注释："仓库不使用 Git LFS：Node 运行时 .so 由 scripts/fetch-node-libs.sh 下载，不入库。"
而 `.gitignore` 里的注释写的是"三个 .so 必须入库，否则 clone 下来 JS 音乐源整体不可用"。

两处说法相反。**2026-11-22 决定：三个 .so 保留入库**（完整性优先，仓库因此约 38 MB），`.gitattributes` 的注释已同步改为同一说法。若日后改为脚本获取：

```bash
git rm --cached androidApp/src/main/jniLibs/arm64-v8a/libnode.so \
  androidApp/src/main/jniLibs/arm64-v8a/libnode_exec.so \
  androidApp/src/main/jniLibs/arm64-v8a/libc++_shared.so
```

并在 `.gitignore` 增加对应规则、同步修正两处注释。需要你确认后再执行。

## 7. 限制与建议

- **无远端**：磁盘损坏即丢失全部历史。建议至少定期 `git bundle create` 备份到另一块盘，或建私有远端。
- **证据不在仓库里**：`artifacts/` 只在磁盘上；如果换机器或清理磁盘，阶段 0–3 的截图与原始抓取会丢失。重要证据建议另存。
- 仓库含 47 MB 二进制，`git clone` 会比纯源码慢；如需瘦身见第 6 节。

## 8. ASMusic_Expressive 独立工程（GitHub 发布与任务 1 留痕）

- 2026-12-25：`ASMusic_Expressive` 独立工程推送至 <https://github.com/lwhhz/ASMusic-Expressive>（`main` 初始提交 `c97ab98`，tag `v1.4.0-pre.5-expressive`，Release 附 APK、`source.zip` 与 `SHA256SUMS.txt`；`git push` 走本地代理 `127.0.0.1:7897`）。
- 任务 1 批次 1–4 已提交并推送：`a255ef4`（扩展注册表）、`0254345`（组合根与徽标）、`b346777`（数据模型与端口）、`983de3b`（歌单管理入口）；批次 5（歌曲动作弹层与歌单详情统一，含文档）随后提交。设计、偏差与自查评审见 [ASMusic-M3-Expressive-Redesign.md](<ASMusic-M3-Expressive-Redesign.md>) 第 23 节。
- 推进约定：严格小批次，每批完成代码 → ktlint / 边界校验 / expressive-ui 单测 / androidApp 单测 → 汇报 → `git commit` → 带代理 `git push`，等用户说“继续”再进入下一批。任务 1 遗留“本地歌单重排”UI 与端口为下一批。- 2026-12-25：任务 1 批次 6 补齐本地歌单重排——`LibraryPort` 增加 `reorderLocalPlaylistTracks` / `reorderLocalPlaylists`（`LegacyMusicAdapter` 转发 `MusicBridge` 的 `reorderLocalPlaylist(s)`，`FakeMusicPorts` 同步实现）；歌曲动作弹层在本地歌单内按位置提供“上移 / 下移”，本地歌单详情管理菜单按 `PlaylistActionTarget.orderIndex / orderCount` 提供“上移歌单 / 下移歌单”。验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（107 项）、`:androidApp:testDebugUnitTest`（221 项）全通过，详见 Redesign 文档第 24 节。任务 1 的全部验收项（新建 / 改名 / 加歌 / 移出 / 重排 / 删除 / 本地标识 / 扩展性）已落地。

## 9. 任务 2 留痕（真机文件夹设为本地歌单）

- 2026-12-25：任务 2 批次 1 完成——新增 `FolderPlaylistMeta` 元数据键约定（`folderTreeUri` / 扫描时间与统计 / 状态）与 `folder/` 递归扫描纯逻辑（`FolderDocument`、`FolderTreeReader`、`FolderAudioTypes`、`TrackFileNameParser`、`FolderAudioScanner`、`NaturalOrder`），并补 `FolderAudioScannerTest`（5 项）与 `FolderPlaylistMetaTest`（1 项）。验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（113 项）、`:androidApp:testDebugUnitTest`（221 项）全通过，详见 Redesign 文档第 25 节。尚未接入 SAF 与界面。
- 推进约定不变：每批完成代码 → ktlint / 边界校验 / expressive-ui 单测 / androidApp 单测 → 汇报 → `git commit` → 带代理 `git push`，等用户说“继续”再进入下一批。

## 10. 任务 2 批次 2 留痕

- 2026-12-25：任务 2 批次 2 完成——新增 `SafTreeUris`（SAF 树归属纯字符串校验）与 `SafTreeUrisTest`（2 项）；宿主侧新增 `SafFolderTreeReader`（SAF `DocumentsContract` 查询子项）、`FolderTrackMapper` / `FolderTagReader` / `AndroidFolderTagReader`（`MediaMetadataRetriever` 标签读取与文件名回退、`platform = Local` + 文档 URI 身份）、`FolderPlaylistScanner`（扫描 → 标签 → 歌曲，带阶段/数量进度回调），并补 `FolderTrackMapperTest`（3 项）与 `FolderPlaylistScannerTest`（2 项）。验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（115 项）、`:androidApp:testDebugUnitTest`（226 项）全通过，详见 Redesign 文档第 26 节。尚未接入持久授权、端口/仓库、界面与 SAF 播放。

## 11. 任务 2 批次 3 留痕

- 2026-12-25：任务 2 批次 3 完成——`LocalPlaylistRepository` / `MusicBridge` / `LibraryPort` 新增带来源歌单创建（`createSourced` / `createSourcedLocalPlaylist`）、整体替换歌曲（`replaceSongs` / `replaceLocalPlaylistSongs` / `replaceLocalPlaylistTracks`）与元数据更新（`updateMetadata` / `updateLocalPlaylistMetadata`），`LegacyMusicAdapter` 与 `FakeMusicPorts` 同步实现；新增纯逻辑 `FolderRescanMergePlanner`（保留仍在文件与用户顺序、新文件追加末尾、消失移除、非文件夹歌曲原位保留）与 `FolderRescanMergeTest`（4 项），补 `FakeMusicPortsLocalPlaylistTest`（+1）与 `LocalPlaylistRepositoryTest`（+2），并清理存量 ktlint 违规。验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（120 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（228 项）全通过，详见 Redesign 文档第 27 节。尚未接入持久授权、创建入口、进度页与 SAF 播放。

## 12. 任务 2 批次 4 留痕

- 2026-12-25：任务 2 批次 4 完成——expressive-ui 新增通用导入流程端口与进度页（`port/ImportFlow.kt`、`screens/ImportProgressScreen.kt`、`AppController` 的 `ImportProgress` 路由与状态、`MusicPorts.imports`），`ExpressiveComposition` 通过 `PlaylistCreationProvider` 注册「从文件夹创建本地歌单」入口并把 `ImportProgress` 注册到 `DestinationRegistry`；宿主新增 `SafFolderPermissionStore`（`takePersistableUriPermission` 只读持久授权 / 查询 / 释放）、`SafTreeDisplayName`、`FolderPlaylistImportFlow`（目录选择 → 校验授权 → 扫描与标签读取 → 创建带 `folder` 来源与扫描统计的本地歌单），`ExpressiveActivity` 接入 `OpenDocumentTree` 并把结果注入 `LegacyMusicAdapter`。新增 `ImportFlowControllerTest`（5 项）、`PlaylistManagementRobolectricTest` 文件夹入口进度页用例（+1）、`SafTreeDisplayNameTest`（2 项）与 `FolderPlaylistImportFlowTest`（5 项）。验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（126 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（235 项）全通过，详见 Redesign 文档第 28 节。联网适配步骤仍为占位，重扫 / 重新授权 / SAF 播放待下一批。
## 13. 任务 2 批次 5 留痕

- 2026-12-25：任务 2 批次 5 完成——新增 `PlaylistCapabilityIds` 与 `FolderPlaylistCapabilities`，`PlaylistUi` 携带 `capabilities`，`ExpressiveComposition` 通过能力驱动注册「重新扫描」「重新授权」歌单动作；`ImportFlowPort` 升级为 `ImportFlowRequest(flowId, arguments)`，流程结果支持 `actionFlowId/actionArguments` 跨流程恢复，`AppController` 与 `ImportProgressScreen` 相应升级为动态标题与中性结果文案。宿主新增 `FolderPlaylistMaintenanceFlow`（重扫合并、扫描统计与授权失效 / 扫描失败 / 空目录状态落盘，重新授权换目录、更新 `treeUri` 并释放旧授权），`LegacyMusicAdapter` 组合导入 / 维护端口、按系统持久授权对账歌单状态并在详情提示失效。新增 `FolderPlaylistCapabilitiesTest`（2 项）、`FolderPlaylistMaintenanceFlowTest`（7 项），扩展 `ImportFlowControllerTest`（+1）与 `PlaylistManagementRobolectricTest`（+1）。验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（130 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（242 项）全通过，详见 Redesign 文档第 29 节。联网适配动作与引擎、SAF 播放链路及真机验收待后续批次。
## 14. 任务 2 批次 6 留痕

- 2026-12-25：任务 2 批次 6 完成——新增共享 `TrackMetadataMatcher` / `MetadataSourceRegistry` / `NeteaseMetadataSource`、`TrackFileFingerprint` / `AdaptationMatchCache` / `TrackFileStamps`，`LocalTrackMatcher` 评分委托共享实现；新增 `FolderPlaylistAdapter`（低并发 2、按指纹缓存与文件变化重配、异常短重试 2 次、高分才更新显示字段且保留 `platform = Local` / 原 id / 文档 URI、`adapted / partial / unmatched / failed / pending` 状态落盘、取消恢复待适配）与 `FolderPlaylistAdaptationFlow`（准备 / 匹配 / 写回三步与手动强刷负缓存）。expressive-ui 扩展 `FolderPlaylistMeta`（stamps 与适配状态键、`adaptStatusLabel` / `withAdaptStatus`），注册能力驱动的「联网适配」动作与 `FOLDER_ADAPT`；`LegacyMusicAdapter` 接入共享缓存、适配引擎与流程，创建 / 重扫 / 重新授权完成后后台自动适配，并在 `localPlaylists()` 对未完成且授权有效的歌单自动续跑与对账中断的适配中状态。新增 `FolderPlaylistMetaAdaptationTest`（3 项）、`TrackMetadataMatchingTest`（6 项）、`FolderPlaylistAdapterTest`（6 项）、`FolderPlaylistAdaptationFlowTest`（4 项），扩展 `PlaylistManagementRobolectricTest`（+1）。验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（134 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（258 项）全通过，详见 Redesign 文档第 30 节。SAF 播放链路与真机验收、APK 重构建待下一批。

## 15. 任务 2 批次 7 留痕

- 2026-12-25：任务 2 批次 7 完成——SAF 播放链路接入：expressive-ui 扩展 `SafTreeUris.isDocumentUnderAnyTree` 并收紧 `isTreeUri`（标准 tree URI 才算树，带 `/document/...` 的文档 URI 不再误判），`TrackUi` 新增 `unavailable` 状态、`TrackRow` 副标题前部显示「文件不可用」；宿主新增 `LocalPlaybackPolicy`（`content://` 仅放行 MediaStore 或当前持久授权树下的 SAF 文档，`file://` 仅旧下载索引，并筛出不可读 SAF 歌曲）、`LocalPlaybackMessages` 与 `LocalUnavailableSkipTracker`；`SharedMusic.canPlayLocal` / `uriFor`、`SafFolderPermissionStore.isDocumentReadable` 与 `LegacyMusicAdapter.localPlaylistTracks` 接入持久授权与可读性校验并标记「文件不可用」行；`MusicBridgeImpl` / `MusicRuntime` / `PlaybackStarter` 对本地文件不可用（预检失败或 ExoPlayer 出错）提示并自动跳到下一首，整列不可用或无法前进时停止并提示重新扫描 / 重新授权，手动切歌与成功起播重置防循环记录，`resumeRetry` 本地歌曲重走本地校验而非在线取流。新增 / 扩展 `SafTreeUrisTest`（3 项）、`TrackRowUnavailableRobolectricTest`（2 项）、`LocalPlaybackPolicyTest`（3 项）、`LocalPlaybackRecoveryTest`（6 项）。验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（137 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（267 项）全通过，详见 Redesign 文档第 31 节。本机当前无 adb 连接设备，任务 2 真机验收与 APK 重构建待设备连接后进行。

## 16. 任务 2 真机验收、缺陷修复与 1.4.0-pre.6-expressive 留痕

- 2026-12-25：任务 2 真机验收在 PLK110（序列号 `3B15AV00WL600000`，Android 17 / API 37，1080×2354）完成，先后使用 Debug 包与 Release 包：多级子目录递归 5/5 音频、跳过 2 项非音频；取消 / 空目录 / 损坏文件结果明确无崩溃；重命名文件重扫保留 0 / 新增 5 / 移除 5；联网适配自动与手动均 2/5 匹配（Amore、勇者带专辑与封面），其余保留本地信息，状态「部分未匹配」且重启保留；4 首 SAF 歌曲可 ExoPlayer 播放（MediaSession PLAYING / position 递增 / metadata 正确），损坏文件自动跳过并提示；强杀重启后无需重选目录；移出授权树显示「文件不可用」前缀、播放全部自动跳过、全部不可用停止并提示重新扫描 / 重新授权；通过改写 `folderTreeUri` 模拟授权失效显示横幅与 `folderLastScanStatus=permissionRevoked`，经真实系统选择器重新授权恢复 `ok / partial` 并可播；重命名、删除歌单与重扫均验证落盘，测试歌单与 `/sdcard/Music/ASMusicAccept` 已清理，用户原目录 20 个文件未动。
- 真机发现并修复 2 个缺陷：（A）`MusicBridgeImpl.showToast` 仅写 `MusicState.toast` 而 Expressive UI 未消费——`MusicPorts` 新增 `messages: Flow<String> = emptyFlow()`，`ExpressiveApp` 收集并调用 `controller.showMessage`，`LegacyMusicAdapter` 用 `MutableSharedFlow` + `snapshotFlow { state.toast }`（读后清空）桥接，新增 Robolectric 测试 `hostMessageFromPortsShowsSnackbar`（expressive-ui 138 项，+1）；（B）冷启动恢复当前曲目 `playFrom` 在 `shouldResumeInsteadOfRestart` 分支直接 `player.toggle()` 因无 media item 空转——改为 `if (!st.playing) toggle()` 走重起播与 pendingSeek 链路。修复后 `:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（138 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（267 项）全通过。
- 升版与发布：`versionCode` 86 → 87、`versionName` → `1.4.0-pre.6-expressive`（`README.md` 同步）；`:androidApp:assembleRelease` 构建（R8 + `lintVitalRelease` 0 errors / 0 warnings）、`zipalign -p 4` 与 Android 调试证书签名，`dist/ASMusic-1.4.0-pre.6-expressive-arm64.apk` 23,993,008 B、SHA-256 `96cb635b1e695c1536cd9440af4a9c97bc69582be06cffe010162d73501046c7`；Release 在 PLK110 覆盖安装保留数据，确认 `versionCode=87`、`versionName=1.4.0-pre.6-expressive`，冷启动、Snackbar（旧测试队列残留触发本地不可用提示）、每日精选播放均正常，无 `FATAL EXCEPTION`。已推送 `main` 与 tag `v1.4.0-pre.6-expressive`，并在 GitHub 创建 pre-release 上传 APK、源码快照与 `SHA256SUMS.txt`（远端 digest 校验一致）。详见 Redesign 文档第 32 节。
- 待推进：按总计划进入任务 3（导入歌单分享链接并匹配平台可播歌曲）。