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

## 17. 任务 3 歌单链接导入、真机验收与 1.4.0-pre.7-expressive 留痕

- 2026-12-25：任务 3 分六批完成并提交本地 `main`：`91f1b1f`（链接提取与安全校验 + 7 平台解析器 / 不支持平台提示 + fixture 13 项）、`a3a61cf`（OkHttp 传输、`PlaylistLinkImportHost`、宿主接线 5 项）、`9babdff`（匹配引擎扩展与 `PlaylistTrackBatchMatcher` 并发/取消/去重 16 项）、`306c933`（通用 `ImportScreen`、`ImportFlowSpec`、`AppController` 交互状态机与「导入歌单链接」创建入口）、`6af891c`（宿主 `PlaylistLinkImportFlow` 解析 → 匹配 → 结果 → 保存与 `ImportedPlaylistMeta` 元数据，网易云源 ID 直连详情、显式封面参数与测试）、`e9b5713` + `eb4f5d8`（导入歌单详情 `PlaylistActionRegistry`「重新匹配未匹配项」：待匹配条目 JSON、`REMATCH_UNMATCHED` 能力、`PLAYLIST_LINK_REMATCH` 流程、去重追加与摘要/能力更新、适配器路由修复）。
- 自动验证：最终 `:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（24 套件 / 158 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（57 套件 / 318 项，0 失败）全部通过；导入页无平台枚举分支。
- 真机验收（PLK110，`3B15AV00WL600000`，Android 17 / API 37）：网易云直连 `https://music.163.com/playlist?id=5479209385` 实时识别《七里香-周杰伦》，14/14 首「原平台曲目 ID 一致」匹配并保存为带「本地」标识的本地歌单；Deezer `https://www.deezer.com/playlist/14828181383`（设备直连超时，验收时经桌面 `adb reverse` + 设备全局代理访问，结束后恢复）识别《Taylor Swift》，8 首中 6 首跨平台高可信匹配、2 首未匹配，保存 6 首并带本地标识；酷我链接即时提示「暂不支持该平台链接（酷我音乐）」；详情「重新匹配未匹配项」进度「读取歌单 → 匹配歌曲 → 写入歌单」完整走通，终态「未匹配到新的歌曲，仍有 2 首未匹配」；另有 Deezer 英文译名歌单 8 首全部未匹配并明确显示原因、0 匹配不创建空歌单（跨语言译名为已知限制）。
- 真机发现并修复 2 个缺陷：（A）`LegacyMusicAdapter` 未路由 `PLAYLIST_LINK_REMATCH` 导致入口提示「当前版本不支持此操作」——补充直通并排除文件夹后台适配；（B）重新匹配终态匹配步骤误用合并后总数显示「已匹配 6 首」——改为本次待匹配实际匹配数「已匹配 X / N 首」并补单测断言，Release 重构建后真机复测显示「已匹配 0 / 2 首」。
- 升版与发布：`versionCode` 87 → 88、`versionName` → `1.4.0-pre.7-expressive`（`README.md` 同步）；`:androidApp:assembleRelease` 成功（R8 + `lintVitalRelease` 通过），`zipalign -p 4` 与 Android 调试证书签名，`dist/ASMusic-1.4.0-pre.7-expressive-arm64.apk` 24,054,448 B、SHA-256 `fb6265060911b85fa41129aea739dd9b1750e304a34f4ec4c738330deb6ab9f3`；`dist/` 同步新增源码快照与更新 `RELEASE_NOTES.md` / `SHA256SUMS.txt`。Release 在 PLK110 覆盖安装保留数据，确认 `versionCode=88` / `versionName=1.4.0-pre.7-expressive`，冷启动、两个导入歌单与本地标识、Release 包内重新匹配流程均正常，无 `FATAL EXCEPTION`。提交并带本地代理推送 `origin main` 与 tag `v1.4.0-pre.7-expressive`，创建 GitHub pre-release 上传 APK、源码快照与 `SHA256SUMS.txt`。详见 Redesign 文档第 33 节。
- 待推进：按总计划进入任务 4（QQ 音乐 / 酷狗音乐多平台补全与修复，先做 4.4.0 真机接口探测）。

## 18. 歌曲封面平台圆点与 1.4.0-pre.8-expressive 留痕

- 2026-12-25：歌曲封面平台标识（用户补充要求「不要 icon，圆点就行」）——新增 `expressive-ui/.../components/PlatformCoverDot.kt`：`tx`/`qq` 绿色 `0xFF0E9F5B`、`kg`/`kugou` 蓝色 `0xFF1479E8` 纯色 12dp 圆点（无字母/图标/点击，仅保留平台读屏语义，其余平台不渲染）；新增 `SongCover` 包装在封面左下角内缩 3dp 叠加圆点，`TrackRow`（搜索、歌单 / 专辑 / 歌手详情、队列等所有歌曲列表行）与底部悬浮播放器 `MiniPlayerBar` 接入，播放页大封面不使用。新增 `PlatformCoverDotRobolectricTest`（3 项）。验证：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（25 套件 / 162 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（70 套件 / 410 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过。详见 Redesign 文档第 38 节。
- 升版与发布：`versionCode` 88 → 89、`versionName` → `1.4.0-pre.8-expressive`（`README.md` 同步）；按用户要求跳过 4.4.4 全平台真机回归，直接发布并覆盖安装到真机。`dist/ASMusic-1.4.0-pre.8-expressive-arm64.apk` 24,079,024 B、SHA-256 `520bab73cf37c0f2520e9145562d34bab20609825f1eec8f09d336f29087d2f8`，Android 调试证书 SHA-256 与 pre.6 / pre.7 一致；`adb -s 3B15AV00WL600000 install -r` 覆盖安装成功并保留数据，确认 `versionCode=89` / `versionName=1.4.0-pre.8-expressive`；按用户要求未做功能验收，等待用户自行验看反馈。`dist/` 同步新增源码快照、`RELEASE_NOTES.md` 与 `SHA256SUMS.txt`；提交并推送 `origin main` 与 tag `v1.4.0-pre.8-expressive`，并在 GitHub 创建 pre-release 上传 APK、源码快照与 `SHA256SUMS.txt`。详见 Redesign 文档第 38 节。
- 待推进：等待用户真机验收反馈；通过后继续 4.4.4 剩余收尾与下一阶段任务。

## 19. 任务 4 收尾：来源 badge、播放动作注册表与评论边界留痕

- 2026-12-25：按用户要求调整总计划——搜索结果的歌曲来源以封面左下角纯色圆点表示，不再新增文字来源 tag，其余保持原计划。完成 4.3.1 / 4.3.4 / 4.4.4 剩余代码：`TrackUi` 增加 `sourceLabel / sources / albumSourceId / artistSourceId / platformExtra / supportsComments`，`PlaylistUi` 增加 `sourceLabels / platformLabel`，`Song.toExpressiveTrack()` 与 `TrackUi.toLegacySong()` 完整 round-trip，`Playlist / LocalPlaylist / Daily / Heart / AlbumBrief` 与歌手页专辑补齐来源字段，`SearchAggregator` 缓存前缀升至 `search13:`；`BadgeRegistry` 默认注册 `platform-source` 来源胶囊（多来源 ` · ` 合并，网易云 / 本地不显示），接入搜索专辑卡、歌手页专辑卡、专辑详情与播放页当前变体；`PlayerStage` 高度改为内容自适应；新增 `PlayerActionRegistry`，`PlayerBottomDock` 按注册动作列表渲染（评论按 `supportsComments` 对 QQ / 酷狗隐藏，保留歌词 / 下载 / 分享），`CommentsSheet` 双重守卫；`PlatformDetailRepository.commentsFor()` 改为仅网易云触发请求，删除 `PlatformExtras.kugouComments` 及 `fetchKugouComments`；`PlayerScreen` 专辑 / 歌手路由优先平台字符串 ID、无效 ID 不可点击。
- 新增 / 扩展测试：`ExtensionRegistriesTest`（+1）、`DefaultSourceBadgeAndPlayerActionsTest`（2 项）、`PlayerPlatformBoundaryRobolectricTest`（8 项，含假 badge / 假播放动作扩展性验收与 320dp + 2.0x 字体）、`LegacyMusicMappingTest`（+1）、`CommentBoundaryTest`（2 项）、`SearchAggregatorTest` 缓存字段断言。最终门禁：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（27 套件 / 173 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（71 套件 / 413 项，0 失败）、`:androidApp:assembleDebug` 全部通过。真机矩阵按用户此前指示跳过，真机保留 `1.4.0-pre.8-expressive`（versionCode 89）未覆盖安装；评审清单与未验证项见 Redesign 文档第 39 节。
- 待推进：任务 4 代码与文档收尾完成；等待用户真机验收 / 发布安排，任务 5 暂不实施。

## 20. 1.4.0-pre.9-expressive 发布留痕

- 2026-12-25：按用户要求升版并发布：`versionCode` 89 → 90、`versionName` → `1.4.0-pre.9-expressive`（`README.md` 同步）。`:androidApp:assembleRelease` 成功（R8 + `lintVitalRelease` 0 errors / 0 warnings），`zipalign -p 4` 对齐并以 Android 调试证书（SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa`）签名。`dist/ASMusic-1.4.0-pre.9-expressive-arm64.apk` 24,083,120 B、SHA-256 `f2a0f0212ac55d721be427c0c0b30348229db0d8890277508c941938e998f889`；`aapt2` 确认 versionCode 90 / versionName `1.4.0-pre.9-expressive` / arm64-v8a，`apksigner verify` v2 / v3 通过；同步生成源码快照、`RELEASE_NOTES.md` 与 `SHA256SUMS.txt`。
- 真机：`adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110 成功并保留数据，`dumpsys package` 确认 `versionCode=90` / `versionName=1.4.0-pre.9-expressive`；按用户要求未做功能走查，由用户自行验收。
- 发布：提交并推送 `origin main` 与 tag `v1.4.0-pre.9-expressive`，在 GitHub 创建 pre-release 并上传 APK、源码快照与 `SHA256SUMS.txt`（远端 digest 与本地一致）。详见 Redesign 文档第 40 节。

## 22. 最近搜索药丸与泡泡破裂动画 / 1.4.0-pre.10-expressive 真机包与 GitHub Release

- 2026-12-25：按用户要求将搜索页“最近搜索”从默认 MD3 `InputChip` 改为与选项组一致的 Expressive `ToggleButton` 药丸（40dp、默认 Expressive 形状/按压形变、`surfaceContainerHigh` / `onSurfaceVariant`、`labelLarge`、最小宽 88dp、间距 8dp）；尾部叉号点击先播放 260ms 泡泡破裂动画（充气放大、淡出 + 主题色 `primary` 扩散圆角气泡环 + 8 颗飞散液滴），动画结束才删除搜索记录，降低动效时直接移除。更新既有药丸/删除触控目标（48dp）测试并新增动画时序测试；`:expressive-ui:testDebugUnitTest` 28 套件 / 176 项、`:androidApp:testDebugUnitTest` 71 套件 / 413 项及 ktlint / 边界校验全部通过。
- 版本升至 `1.4.0-pre.10-expressive`（versionCode 90 → 91，`README.md` 同步），收录第 21 节柱状图修复；`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）后对齐并使用调试证书签名，产物 `dist/ASMusic-1.4.0-pre.10-expressive-arm64.apk` 24,079,024 B、SHA-256 `e27fda73b78e49a9b3b8e3bb63f4ced2e7bb264963770405d26afc72a4126819`。通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110 成功并保留数据，确认 `versionCode=91` / `versionName=1.4.0-pre.10-expressive`；按用户要求不替用户做功能验收。
- 发布：按用户确认推送 `origin main` 与 tag `v1.4.0-pre.10-expressive`，在 GitHub 创建 pre-release 并上传 APK、源码快照与 `SHA256SUMS.txt`，远端 digest 与本地一致。详见 Redesign 文档第 42 节。

## 21. 收听统计柱状图修复留痕（未发版）

- 2026-12-25：按用户截图反馈修复“收听时段”柱状图——移除每根柱条的 MaterialShapes 不规则形状，改为普通顶部圆角柱状条（0 值不绘制、正值保留最小可见高度），并添加错峰弹簧增长动画（`scaleY` 自底向上，降低动效时直接显示终态）；图表摘要与坐标保持不变。新增 `StatsHourlyChartRobolectricTest`（2 项）；`:expressive-ui:testDebugUnitTest` 28 套件 / 175 项、`:androidApp:testDebugUnitTest` 71 套件 / 413 项及 ktlint / 边界校验 / `assembleDebug` 全部通过。该修复随后随 `1.4.0-pre.10-expressive` 覆盖安装到真机，见第 22 节。详见 Redesign 文档第 41 节。
## 23. 首页头部与双卡片改版、二级页顶部空白修复（未升版）

- 2026-12-25：按设计参考重做首页头部与“每日精选 / 心动模式”双卡片——超大粗体标题 + 降饱和副标题、右上共享 `PageHeaderAction` 圆形搜索/刷新/箭头按钮（同步发现 / 音乐库 / 我的）、32dp 大圆角双卡片、22dp 圆角封面 + 偏移阴影 + MaterialShapes 徽章、胶囊标签、主胶囊按钮 + 圆形次按钮（360dp 级手机保持横排，极窄/大字体才堆叠）；`DetailTopBar` 清除重复状态栏 inset，修复所有二级页状态栏下方多出的空白。新增 `PageHeaderAndDetailBarRobolectricTest` 并更新首页/歌单测试语义；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`、`:androidApp:ktlintCheck`、`:androidApp:assembleDebug` 全部通过，debug 包已覆盖安装到 PLK110 并截图核对首页与“我的 / 收听统计”二级页。未升版本号、未发 Release。详见 Redesign 文档第 43 节。

## 24. 顶栏控件 MaterialShape 随机变换、播放页右上控件切歌形变、首页暂隐心动模式卡片（未升版）

- 2026-12-25：顶层页右上 `PageHeaderAction` 换成 MaterialShape chip 池随机形状，`ExpressiveActivity.onStart()` 自增 `appEntryEpoch` 触发冷启动 / 后台返回时重随机并走官方 `Morph` + `defaultSpatialSpec` 形变；同页两个控件以负间距抵消 48dp 触控内边距，匹配播放页右上两控件 2dp 视觉间距。播放页右上形状选择 / 喜欢控件提升到 `PlayerScreen`，按 `track.key` 用 `rememberMorphingRandomChipPair` 切歌随机换新并形变；封面 shape 实际逻辑不变。首页暂隐心动模式卡片、每日精选改全宽，心动模式后端与功能保留。`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:testDebugUnitTest`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:assembleDebug` 全部通过；按要求未做真机实测、未升版、未发 Release。详见 Redesign 文档第 44 节。

## 25. 顶栏控件再靠近、弹性绳心动挂件与心动模式下拉页面（未升版）

- 2026-12-25：顶层页右上两控件间距由 `-6dp` 调至 `-8dp`（右控件保持原位、左控件右移约 2dp，可见间距 0dp，并更新间距测试）。新增 `HeartPendantOverlay` 物理模拟弹性绳挂件（锚点在页面中线与右控件左侧之间，`SoftBurst + Favorite` 徽章、自由拖动/甩动/弹性积分/132dp 拉伸阈值触发）与 `HeartModePageOverlay` 重做心动模式页（520ms 二次加速自由落体 + 弹簧回弹，停靠在底部播放器上方；含心动 Hero 卡、开启/退出心动、候选歌单与播放入口）。`ExpressiveApp` 接入顶层页挂件显隐、返回优先收起、手机端 bottomInset 避让与宽屏内容列停靠。新增挂件拖动开页/关闭回归测试；`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:testDebugUnitTest`、`:expressive-ui:verifyExpressiveBoundary`、`:androidApp:assembleDebug` 全部通过，按用户要求直接覆盖安装到 PLK110 由用户自验。未升版本号、未发 Release。详见 Redesign 文档第 45 节。

## 26. 启动 ANR 修复、顶栏间距回调、挂件拉距/预览/初速度掉落（未升版）

- 2026-12-25：修复 PLK110 启动 ANR——ANR 堆栈显示 RenderThread 卡在 `SkBaseShadowTessellator::computeConcaveShadow`，移除挂件 `SoftBurst` 徽章的 `shadowElevation`（改为 0dp 扁平风格）后启动正常。顶栏 actions 槽间距由 `-8dp` 调回 `0dp`（可见形状间距 8dp，右控件不动、左控件左移）。挂件去掉绳顶圆环；触发拉距改为可用高度 50%；拖动接近阈值时心动页从顶部按进度滑出预览，松手未触发收回；触发时把挂件当前向下速度与预览进度传给心动页，页面自预览位置以重力 + 初速度自由落体并带轻微回弹。更新既有测试的间距与拖动距离；`:expressive-ui:ktlintCheck` 与 `:androidApp:assembleDebug` 通过，按用户要求未真机自测，直接覆盖安装到 PLK110 由用户验收。详见 Redesign 文档第 46 节。

## 27. 挂件短触不触发预览、绳子上端接页面底边（未升版）

- 2026-12-25：挂件拖动增加 220ms 按住解锁预览阈值，短时间随手拉一下松手不再滑出心动预览页；按住/持续拖动才显示预览。预览出现时绳子顶部锚点改为跟随心动页底边（共享 `heartModePageHeight`/`heartModePeekDp` 计算），不再固定在界面顶部。`:expressive-ui:ktlintCheck` 与 `:androidApp:assembleDebug` 通过，按用户要求未真机自测，直接覆盖安装到 PLK110 由用户验收。详见 Redesign 文档第 47 节。

## 28. 心动页影子随下移渐变（未升版）

- 2026-12-25：预览页/掉落页固定阴影改为随页面可见高度（`visibleHeight / pageHeight`）从 0 渐变至 12dp，在 `graphicsLayer` 中动态设置 `shadowElevation`，与预览交接连续、自由落体过程中阴影逐渐显现。`:expressive-ui:ktlintCheck` 与 `:androidApp:assembleDebug` 通过，按用户要求未真机自测，直接覆盖安装到 PLK110 由用户查看效果。详见 Redesign 文档第 48 节。

## 29. 心动页松手加速缩回（未升版）

- 2026-12-25：挂件未触发掉落松手/取消时不再瞬间隐藏预览页，改为记录当前露出比例并按 `start * (1 - t²)` 逐渐加速缩回顶部（120–360ms），影子与绳子上端锚点随页面底边一起回退，到顶后自然消失。`:expressive-ui:ktlintCheck` 与 `:androidApp:assembleDebug` 通过，按用户要求未真机自测，直接覆盖安装到 PLK110 由用户验收。详见 Redesign 文档第 49 节。

## 30. 挂件加大与每日精选五封面扇形轮播（未升版）

- 2026-12-25：挂件徽章 34→42dp、触控区 48→56dp、图标 17→21dp。每日精选卡片去掉封面下方小字，封面改为五张 88×114dp 卡片按 -22°~+22° 扇形展开（沿弧线/重叠/微阴影描边），收集歌单及歌曲全部封面去重后每 3.2s 轮播一位并带淡入缩放过渡。`:expressive-ui:ktlintCheck` 与 `:androidApp:assembleDebug` 通过，按用户要求未真机自测，直接覆盖安装到 PLK110 由用户查看效果。详见 Redesign 文档第 50 节。

## 31. 心动挂件跟随现实重力倾斜（未升版）

- 2026-12-25：`HeartPendant.kt` 接入 `TYPE_GRAVITY`（回退加速度计）传感器与低通滤波，按屏幕旋转把传感器数据重映射为屏幕坐标系的重力方向，限幅 ±78°；动态有效重力 42%–100%，平衡点随重力方向/强度实时计算，挂件静置时随现实机身倾斜摆动，平放时收紧，传感器变化超阈值唤醒物理循环、平衡后停止；生命周期绑定注册/解绑。徽章随摆角旋转加深（0.45 倍、限幅 32°）。`:expressive-ui:ktlintCheck`、挂件回归单测与 `:androidApp:assembleDebug` 通过，按用户要求直接推真机自验，未升版。详见 Redesign 文档第 51 节。

## 32. 每日精选随机按键对齐播放键高度与播放键自适应宽度（未升版）

- 2026-12-25：每日精选卡片随机按钮改为 48dp 与播放键同高（图标 22dp）；播放键使用 `weight(1f)` 自适应行内剩余宽度，按钮间距 12dp，窄宽堆叠阈值提高到 148dp，避免大按钮过近或重叠。`:expressive-ui:ktlintCheck` 与 `:androidApp:assembleDebug` 通过，直接覆盖安装到 PLK110 自验，未升版。详见 Redesign 文档第 52 节。

## 33. 心动模式页面关闭缩回动画（未升版）

- 2026-12-25：心动页关闭不再瞬间移除，改为页面从静止向上加速缩回顶部（180–340ms，`fraction²`），阴影随可见高度渐隐，完成后才卸载；关闭按钮、返回键、Tab/路由切换统一走 `requestCloseHeartPage` → 动画 → `finishCloseHeartPage`，中途关闭可从当前偏移接管。`:expressive-ui:ktlintCheck`、相关回归单测与 `:androidApp:assembleDebug` 通过，直接覆盖安装到 PLK110 自验，未升版。详见 Redesign 文档第 53 节。

## 34. 封面内存缓存淘汰 CME 修复（未升版）

- 2026-12-25：定位封面不显示根因是 `MusicCache.memoryPut` 在 access-order `LinkedHashMap` 迭代中调用 `get()` 触发 `ConcurrentModificationException`，缓存满后每次新封面解码都会失败回退占位图。抽取 `ImageMemoryLru` 使用 `entry.value` + `Iterator.remove()` 安全淘汰并加锁；新增 `ImageMemoryLruTest` 回归。`:androidApp:ktlintCheck`、相关单测与 `:androidApp:assembleDebug` 通过，已直接覆盖安装到 PLK110，未升版。详见 Redesign 文档第 54 节。

## 35. 1.4.0-pre.11-expressive 发布（首页/顶栏/心动挂件与心动页/封面修复汇总）

- 2026-12-25：按用户要求发一版 GitHub Release 并推送真机。版本升至 `1.4.0-pre.11-expressive`（`versionCode` 91 → 92，`README.md` 同步），汇总 pre.10 之后 12 个提交（首页头部与双卡片改版、二级页顶部空白、顶栏/播放页控件 MaterialShape 随机形变、弹性绳心动挂件与重力倾斜、心动模式页与缩回动画、每日精选五封面扇形轮播、按钮尺寸及封面缓存 CME 修复）。
- 构建与签名：`:androidApp:assembleRelease` 成功（R8 + `lintVitalRelease` 0 errors / 0 warnings），`zipalign -p 4` 对齐后使用 Android 调试证书（SHA-256 `7c81667e8bdc2adc769112a4a5728ed3ce2c6830820d417bee8d056881f4e3fa`）签名；产物 `dist/ASMusic-1.4.0-pre.11-expressive-arm64.apk` 24,103,600 B、SHA-256 `b8b38777b5b386ad7ac57f3130647d62867bea1f8465d96e6713dd1f9c320976`；`aapt2` 确认 `versionCode=92` / `versionName=1.4.0-pre.11-expressive` / `arm64-v8a`，`apksigner verify` v2 / v3 通过；同步生成源码快照、`RELEASE_NOTES.md` 与 `SHA256SUMS.txt`。
- 真机：`adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110 成功并保留数据，`dumpsys package` 确认 `versionCode=92` / `versionName=1.4.0-pre.11-expressive`；按用户要求未做功能自测，由用户自行验收。
- 发布：推送 `origin main` 与 tag `v1.4.0-pre.11-expressive`，在 GitHub 创建 pre-release 并上传 APK、源码快照与 `SHA256SUMS.txt`，远端 digest 与本地一致。详见 Redesign 文档第 55 节。

## 36. 首页新碟/排行榜调整与“查看全部”二级页（随 pre.12 发布）

- 2026-12-25：首页“新碟上架”缩到 4 张；“排行榜”由横向滑动改为同级网格并展示 4 个；两处“去发现”改为“查看全部”，分别进入新增的 `NewAlbumsScreen`（24 条一页、滑到底自动加载，点进专辑）与 `ChartsScreen`（全量榜单网格，点进歌单）。目录层 `newAlbums` 增加 offset/limit 分页，Netease 直接请求、缓存 key 按页区分，代理路径保持降级。测试见 Redesign 第 56 节；`ktlintCheck`、边界校验与 185 + 416 项单测全过。

## 37. 热门推荐“查看全部”与 1.4.0-pre.12-expressive 发布

- 2026-12-25：按用户要求“热门推荐也这样改”并升版发布。首页热门推荐去重后只展示前 4 个并增加“查看全部”，新增 `HotPlaylistsScreen`（与 `NewAlbumsScreen` 共用 `PagedCatalogScreen`，每页 24 条自动分页）；目录层 `hotPlaylists` 增加 offset/limit 参数并贯通 Netease 直连、代理与缓存 key（默认 12 条继续使用 `hotplaylists` key）。
- 验证：`CatalogPagesRobolectricTest` 4 项通过；`:expressive-ui:testDebugUnitTest` 186 项、`:androidApp:testDebugUnitTest` 416 项、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过。
- 发布：版本升至 `1.4.0-pre.12-expressive`（`versionCode` 93，`README.md` 同步）；产物 `dist/ASMusic-1.4.0-pre.12-expressive-arm64.apk` 24,115,888 B、SHA-256 `2275370232cbd98a23e90ce403aa152a48128e9ab779d9b62453d7a6a64dfe10`，`apksigner verify` v2 / v3 通过；`adb -s 3B15AV00WL600000 install -r` 覆盖安装 PLK110 成功，`dumpsys package` 确认 `versionCode=93` / `versionName=1.4.0-pre.12-expressive`；推送 `origin main` 与 tag `v1.4.0-pre.12-expressive`，GitHub pre-release 上传 APK、源码快照与 `SHA256SUMS.txt`，远端 digest 与本地一致。详见 Redesign 第 57 节。

## 38. Explayer 更名、正式签名与 1.4.0 正式版发布

- 2026-12-25：按用户要求发布正式版并把仓库、软件更名为 Explayer：`applicationId` 改为 `com.explayer.app`，`versionName` 改为 `1.4.0`（`versionCode` 94），应用名与界面/下载目录/水印/剪贴板等品牌文案、README、脚本同步改名；`namespace` 保持不变，内部日志 tag 与协议头（`X-ASMusic-Token` 等）未改以免破坏既有协议。
- 签名：本地生成 `keys/appstore-release.jks`（RSA 4096、别名 `appstore`、CN=Explayer，validity 10000 天），密码保存在被 `.gitignore` 忽略的 `local.properties`；`signingConfigs.release` 开启 v2 / v3 签名，APK 证书 SHA-256 `33485bc4280e2e76b67202626d2e480ee1d919ca6f2f83cd8684b05a26f356bd`。密钥与密码均未提交，后续升级需沿用同一 keystore。
- 验证：`:expressive-ui:ktlintCheck`、`:androidApp:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（186 项）、`:androidApp:testDebugUnitTest`（416 项）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过；`aapt2` 确认 `com.explayer.app` / `1.4.0` / `94` / `Explayer` / `arm64-v8a`，`apksigner verify` v2 / v3 通过。
- 产物与安装：`dist/Explayer-1.4.0-arm64.apk` 24,105,333 B、SHA-256 `1df5a61b4894c5040bce743ad21932c2dc03851469b9319d87a1d0a5a7bef64b`；用 `adb -s 3B15AV00WL600000 install -r` 安装到 PLK110 成功（全新包 `firstInstallTime=2026-12-25 23:35:35`），启动确认进程存活，未做功能自测。
- 发布：GitHub 仓库更名为 `lwhhz/Explayer`，推送 `main` 与 tag `v1.4.0` 并发布正式 Release（Latest）https://github.com/lwhhz/Explayer/releases/tag/v1.4.0 ，上传 APK、源码快照与 `SHA256SUMS.txt`；原 8 个 `1.4.0-pre.5~pre.12` pre-release 全部转为 draft 非公开。详见 Redesign 第 58 节。


## 39. 心动页单按钮开关心动模式（未升版）

- 2026-12-26：按用户要求将挂件下拉心动页的开启/关闭合并为一个切换按钮——已登录未开启显示「开启心动」（primary / onPrimary），进行中显示「退出心动模式」（surfaceContainerHigh / onSurface + Favorite 图标），点击即退出；移除按钮下方的文字退出按钮，保留开启 / 退出 Snackbar 提示。新增 Robolectric 测试 `heartModePageSingleButtonTogglesHeartModeWithoutSecondaryExitText`；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（204 项）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease` 通过；release 包直接覆盖安装到 PLK110 由用户查看效果（未升版）。详见 Redesign 文档第 59 节。

## 40. 快捷页顶部 Hero 条与动态胶囊（未升版）

- 2026-12-26：按用户第 2 项（软件内不改名「快捷页」，仍叫心动模式）在挂件下拉页胶囊区与封面之间新增 `QuickHeroStrip` Expressive Hero 条：28dp 圆角、8dp 间距、选中项大卡（`surface` + SoftBurst 主色图标徽章 + 标题/副标题，高 112dp，多 hero 时宽 = 可用宽 − 8 − 56，单 hero 上限 360dp）、未选中项 56dp 小卡（`surfaceContainerHigh` + 圆形图标），宽度 spring 切换并可随减少动效降级，条目 `Role.Tab` 选中语义与「第 N 项，共 M 项」读屏描述；当前心动模式模块作为第 1 个 hero。`HeartPageTopChrome` 胶囊改为动态展示当前选中 hero 的 icon + title（心动 hero = Favorite +「心动模式」；后续专辑/歌单 hero 显示专辑名 + 专辑图标），长名省略不挤关闭按钮；主体内容在 hero 条下方保留 ≥24dp 间距。新增 `QuickHeroStripRobolectricTest`（2 项）与 `ExpressiveAppRobolectricTest.heartPageShowsQuickHeroStripBetweenCapsuleChromeAndCover`；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（33 套件 / 207 项）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease` 通过；release 包直接覆盖安装到 PLK110 由用户查看效果（未升版）。详见 Redesign 文档第 60 节。
## 41. 快捷页 Hero 加号与只读个人歌单模块（未升版）

- 2026-12-26：按用户第 3 项在 `QuickHeroStrip` 心动模式 hero 后新增 56×112dp 加号卡，打开「添加个人歌单」底部选择器（合并 `personalPlaylists` 与 `localPlaylists`，覆盖本地 / 文件夹 / 导入 / 在线歌单，过滤已添加并处理加载、失败、空态与全部已添加）；选中后在该页展示完整可滚动、只读的歌单模块（`HeartHeroPlaylist.kt` 的 `PlaylistHeroBody`），仅保留「播放全部 / 随机播放」与点击曲目播放，不含编辑与下载操作；胶囊随当前 hero 切换为歌单图标 + 歌单名称。新增 `UiPreferences.heartPageHeroPlaylistKeys` 并经 `SettingsPort.setHeartPageHeroPlaylistKeys` / `AppController.addHeartPageHeroPlaylist` 持久化到 `heart_page_hero_playlists`，重启后恢复已添加 hero。
- 验证：新增 `HeartHeroPlaylistTest`（3 项）、`QuickHeroStripRobolectricTest.addCardFollowsSingleHeartHeroAndInvokesAdd`、`ExpressiveAppRobolectricTest` 两项端到端测试（添加只读歌单页、恢复在线歌单 hero）；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（34 套件 / 213 项）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease` 通过；release 包直接覆盖安装到 PLK110 由用户查看效果（未升版）。详见 Redesign 文档第 61 节。
## 42. 自定义 Hero 长按管理、随机徽章形状与九边曲奇统一（未升版）

- 2026-12-26：按用户新增三项要求：1）心动页 hero 条支持长按 hero 打开 `HeartHeroManageDialog` 管理弹窗，上移 / 下移自定义歌单 hero、移除自定义 hero（心动模式固定第 1 位不可移除），新增 `AppController.moveHeartPageHeroPlaylist` / `removeHeartPageHeroPlaylist`，当前选中 hero 被移除时回退心动模式；2）新增自定义 hero 时随机挑选一个 `MaterialShapes` 徽章形状（`ExpressiveShapes.heroBadgeShapes` 10 个池且排除九边曲奇）并持久化到 `UiPreferences.heartPageHeroPlaylistShapes` / `heart_page_hero_playlist_shapes`，优先避开其他自定义 hero 已用形状，旧数据用 key 稳定兜底；3）心动模式 hero 卡片图标徽章、心动页封面心形角标、心动挂件徽章与音乐库「我喜欢的音乐」卡片图标徽章统一由 `SoftBurst` 改为 `Cookie9Sided`（九边曲奇）。
- 验证：`HeartHeroPlaylistTest` 7 项、`ExpressiveAppRobolectricTest` 新增长按管理端到端测试并通过；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（34 套件 / 218 项）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease` 通过；release 包直接覆盖安装到 PLK110 由用户查看效果（未升版）。详见 Redesign 文档第 62 节。
## 43. Hero 点击圆角修复、选中持久化、徽章跟随封面形状与挂件物理恢复（未升版）

- 2026-12-26：1）`QuickHeroCard` 与 `QuickHeroAddCard` 在点击修饰符前补 `.clip(QuickHeroShape)`，修复 hero 收起 / 展开态被点击时点击高亮直角溢出 28dp 圆角卡片的问题；2）新增 `UiPreferences.heartPageHeroSelectedId` / `SettingsPort.setHeartPageHeroSelectedId` / `AppController.selectHeartPageHero` / `heart_page_hero_selected_id`，打开页面从偏好恢复上次选中的 hero，点击或添加歌单后写回，失效选中项仅在歌单 hero 列表加载成功后回退并持久化，关闭重开与转屏/重建后不再回到心动模式；3）撤销随机徽章形状方案与 `heartPageHeroPlaylistShapes` 偏好，`playlistQuickHero` 的徽章形状改为跟随 `ExpressiveShapes.playlistCover(playlist.stableKey)`（与歌单封面一致），心动模式 hero 保持九边曲奇；4）`HeartPendant.kt` 将重力改为 snapshot state + 每次采样动态读取 display rotation + `snapshotFlow` 唤醒物理模拟，`ON_RESUME` 强制重新注册传感器并重置滤波，修复转屏与退出重进应用后挂件静止不响应真实重力。
- 验证：`HeartHeroPlaylistTest` 4 项、`ExpressiveAppRobolectricTest` 新增选中持久化与失效回退两项测试；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（34 套件 / 217 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:assembleRelease` 通过；release 包直接覆盖安装到 PLK110（versionCode 94 / 1.4.0，15:10:53）由用户查看效果（未升版）。详见 Redesign 文档第 63 节。

## 44. 我的歌单自定义封面 MaterialShape 与 1.4.1 正式版发布

- 2026-12-26：按用户「给我的歌单加上自定义封面shape的功能，做好之后发一版release到GitHub」要求，新增 `PlaylistCoverShapeOption`（跟随歌单 + 四边 / 六边 / 七边 / 九边 / 十二边曲奇、蓬松菱形、斜切、阳光 8 个显式形状，与播放页封面形状集合一致），以 `PlaylistUi.stableKey` 为 key 持久化到 `UiPreferences.playlistCoverShapes` / SharedPreferences `playlist_cover_shapes`；歌单详情「歌单管理」对本地歌单及「我的歌单」内的个人 / 收藏在线歌单新增「自定义封面形状」入口（普通公开在线歌单与专辑不显示），根级 `PlaylistCoverShapeSheet` 复用播放页形状选择器，选后立即生效；封面形状统一贯通歌单卡片、歌单详情头部、心动页 Hero 徽章与头部封面、只读歌单模块头部及歌单选择器。
- 验证：新增选项解析单测、本地与个人在线歌单 Robolectric 端到端测试及 Hero 徽章自定义形状断言；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（34 套件 / 220 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（77 套件 / 438 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 0 errors / 0 warnings）全部通过。
- 发布：版本升至 `1.4.1`（`versionCode` 95，`README.md` 同步）；产物 `dist/Explayer-1.4.1-arm64.apk` 24,166,129 B、SHA-256 `2cf51e011d72d85078098a084569a9a02992e706ed133f1f427d7ed154645e70`，`apksigner verify` v2 / v3 通过且证书沿用 1.4.0；生成 `dist/Explayer-1.4.1-source.zip` 并更新 `dist/RELEASE_NOTES.md`、`dist/SHA256SUMS.txt`；推送 `origin main` 与 tag `v1.4.1`，GitHub 正式 Release（Latest）上传 APK、源码快照与 `SHA256SUMS.txt`。构建后 `adb devices` 未检测到 `3B15AV00WL600000`，本轮未能自动覆盖安装到 PLK110，待设备重新连接后安装，未做功能自测。详见 Redesign 文档第 64 节。

## 45. 设置页「关于」入口、关于页与更新按钮、图标转正（未升版）

- 2026-12-26：按用户要求在设置页「关于」增加入口，新建关于页展示圆角自适应应用图标、Explayer 名称、软件简介、技术栈、设计规范与参考项目；下方新增 112dp 高圆角矩形更新按钮（左侧当前版本、右侧检查更新提示），发现新版本时持续向外发射按钮轮廓小流星并带内边缘微光，再点一次开始下载（进度内嵌按钮，与底部播放器一致），下载完成后自动发起安装请求。更新领域模型/`AppUpdatePort` 经端口与 `expressive-ui` 隔离，宿主 `AppUpdateManager` 直连 GitHub Releases API 检查 `lwhhz/Explayer` 最新正式版，筛选 arm64 `Explayer-*.apk` 并按 GitHub `digest` / `size` 校验，下载到 `cacheDir/updates` 后通过 `FileProvider` 发起安装（Android 8+ 缺权限先引导授权，回前台继续）。
- 验证：新增 `AboutUpdateRobolectricTest`（3 项）、`UpdateMeteorStateTest`、`AppUpdateManagerTest`；`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（36 套件 / 224 项，0 失败）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（78 套件 / 439 项，0 失败）、`:androidApp:assembleRelease`（R8 + `lintVitalRelease` 通过）全部通过。用户确认此前上传的 app 图标转正，相关自适应图标/legacy PNG 资源改动随本轮 release 包一起生效。
- 真机预览：release 包（versionCode 95 / 1.4.1，未升版，24,221,909 B，SHA-256 `9023FA5FA1A33B13C40267C2D88ABC4AD38749D887B2DC3593200FD7B293A354`）通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（lastUpdateTime 2026-12-26 17:20:50）并启动存活；实机截图确认界面排版正常，点击更新按钮可连通 GitHub 并显示「已是最新 · 重新检查」（当前最新正式版仍是 v1.4.1）。工作区尚未提交/推送，未升版、未发布新 Release。详见 Redesign 文档第 65 节。

## 46. 更换 logo.png 应用图标与关于页图标渲染修复（未升版）

- 2026-12-26：按用户要求把项目根目录 `logo.png`（透明底九边曲奇徽章 + 音符与猫图案）作为 app 图标，重新生成自适应前景 `drawable-nodpi/ic_expressive_foreground.png`（0.78 缩放居中，保证完整徽章与阴影落入 72dp 可视区）及 `mipmap-*` 方形/圆形 legacy PNG（白底，分别 0.94 / 0.82 缩放）。修复关于页 `AppIconBadge` 图标被放大的问题：移除对 `AdaptiveIconDrawable` 的 1.5 倍负边界裁剪，改为按正常 bounds 直接绘制系统应用图标，完整展示徽章与阴影。
- 验证与真机：`:expressive-ui:ktlintCheck`、`:expressive-ui:verifyExpressiveBoundary`、`:expressive-ui:testDebugUnitTest`（36 套件 / 224 项）、`:androidApp:ktlintCheck`、`:androidApp:testDebugUnitTest`（78 套件 / 439 项）、`:androidApp:assembleRelease` 全部通过；release 包（versionCode 95 / 1.4.1，未升版，24,243,989 B，SHA-256 `2AE07007CFC2EC7EC00C10CE23A06139AF3797FCC137D0F8D1B79255DFA08387`）已通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（lastUpdateTime 2026-12-26 17:41:13）并启动存活；实机截图确认系统应用详情页与关于页图标均完整展示，不再裁切。未提交/推送/发布。详见 Redesign 文档第 66 节。

## 47. 关于页透明原图展示、桌面图标与关于页图标放大（未升版）

- 2026-12-26：关于页图标改为直接展示透明底 `logo.png` 原始徽章（`ic_about_app_logo.png`，无圆角矩形底板），并按用户反馈由 144dp 放大至 184dp。桌面图标尝试透明自适应背景 / 透明 legacy 图标 / 主题背景透明等方式，ColorOS 桌面均会强制套圆角底板（透明自适应为黑底白徽章、legacy 为白底缩小徽章），用户确认当前效果即可、不再调整，保留透明背景 adaptive XML + `ic_expressive_foreground` 及白底 legacy PNG，主题恢复原 `windowBackground=black`。release 包（versionCode 95 / 1.4.1，未升版，24,281,817 B，SHA-256 `81727F3BA0CF2479D09A16D7E1EC51B231219BFCF049329E6D47A94F1C560236`）已通过 `adb -s 3B15AV00WL600000 install -r` 覆盖安装到 PLK110（lastUpdateTime 2026-12-26 18:02:02），按用户要求直接推送未自动自测。详见 Redesign 文档第 67 节。

## 48. 关于页透明原图与 1.4.2 正式版发布

- 2026-12-26：关于页图标改为直接展示透明底 `logo.png` 原图（无圆角底板）并放大到 184dp；桌面图标保留透明背景 adaptive + `ic_expressive_foreground`（ColorOS 下呈黑色圆角底板 + 白色徽章）；README 头图替换为无损透明 PNG `assets/readme/app-icon.png`（与 `logo.png` 同源同哈希）；版本升至 `1.4.2`（`versionCode` 96，`README.md` 同步）。全量质量门禁通过（expressive-ui 36 套件 / 224 项、androidApp 78 套件 / 439 项，0 失败）；产物 `dist/Explayer-1.4.2-arm64.apk` 24,281,817 B、SHA-256 `f556a0f5ac06cb2a335d028889d66d4c93b9e5f67ceea29d84fcb22fccf37a8c`，v2 / v3 签名校验通过，证书沿用 1.4.0 / 1.4.1；生成 `dist/Explayer-1.4.2-source.zip` 与 `SHA256SUMS.txt`，推送 `origin main` 与 tag `v1.4.2` 并创建 GitHub 正式 Release（Latest）：https://github.com/lwhhz/Explayer/releases/tag/v1.4.2 。按要求不推真机，由用户用 1.4.1 实测更新功能。详见 Redesign 文档第 68 节。

## 49. 检查更新按钮流星减速与三倍数量、1.4.3 公开预发布

- 2026-12-26：调整检查更新按钮流星特效：速度降为约 0.62 倍（0.38–0.80 倍按钮高度/秒），发射率 22→66/s，粒子上限 64→192；补充三倍密度与速度上限单测。版本升至 `1.4.3`（`versionCode` 97，`README.md` 同步），全量门禁通过（expressive-ui 36/224、androidApp 78/439，0 失败）；产物 `dist/Explayer-1.4.3-arm64.apk` 24,281,817 B、SHA-256 `971d0c5bfc27194aee4074afb2cabc36b127c542d15af6c465f52828931ce5c8`，v2 / v3 签名通过；推送 `origin main` 与 tag `v1.4.3`，创建公开 Pre-release：https://github.com/lwhhz/Explayer/releases/tag/v1.4.3 （Latest 正式版仍为 1.4.2），待用户确认后转正式 Release。按要求不推真机。详见 Redesign 文档第 69 节。

## 50. 1.4.3 转正、QQ/酷狗仅 JS 音源取流与更新下载清理

- 2026-12-26：`v1.4.3` 已由公开 Pre-release 转为正式 Release 并设为 Latest（https://github.com/lwhhz/Explayer/releases/tag/v1.4.3 ）。QQ / 酷狗播放与下载取流改为仅依赖已启用的第三方 JS 音源，移除 `PlatformStreamResolver` / `PlatformQualityPolicy` 及 26 项旧测试，未启用音源返回 `SourceRequired`；脚本查询透传 QQ `mediaId/strMediaMid` 与酷狗 `albumAudioId`，LX `musicInfo` 同步补充字段。更新下载器每次新任务前清理 cache `updates` 旧 APK / `.part` / 临时目录，失败或取消删除半成品。全量门禁通过（expressive-ui 36/224、androidApp 76/417，0 失败），`:androidApp:assembleRelease` 通过；本轮未升版本、未发布、未推真机。详见 Redesign 文档第 70 节。

## 51. Explayer 1.4.4 正式版发布

- 2026-12-26：发布 1.4.4（`versionCode` 98），包含 QQ/酷狗仅 JS 音源取流与更新下载目录清理；全量门禁通过（expressive-ui 36/224、androidApp 76/417，0 失败）；产物 `dist/Explayer-1.4.4-arm64.apk` 24,277,589 B、SHA-256 `a04fc7c08cf1c1ca27c83d8dd3ad7e6235c902248da9a4576451b5e2695ba24c`，v2 / v3 签名通过；推送 `origin main` 与 tag `v1.4.4` 并创建 GitHub 正式 Release（Latest）：https://github.com/lwhhz/Explayer/releases/tag/v1.4.4 ，不推真机。详见 Redesign 文档第 71 节。

## 52. Explayer 1.4.5 正式版发布

- 2026-12-26：发布 1.4.5（`versionCode` 99），修复第三方 JS 音源无法取流：真机提取 9 个启用脚本并复现，定位为脚本返回的 `http://` CDN 地址被 `usesCleartextTraffic=false` 拦截（`StreamCandidatePolicy.normalizeStreamUrl` 统一升级 HTTPS 后再探测），以及 QuickJS LX 协议兼容层缺口（`lx.request` 三参回调、`lx.utils` buffer/crypto/zlib、`lx.env='mobile'`、`lx.currentScriptInfo` 注入、`form/formData/timeout/cancel` 与 Kotlin AES/RSA/zlib 宿主实现）。新增对应 QuickJS 沙箱与候选地址升级测试；全量门禁通过（expressive-ui 36/224、androidApp 76/419，0 失败），ktlint、`verifyExpressiveBoundary`、`:androidApp:assembleRelease` 通过；产物 `dist/Explayer-1.4.5-arm64.apk` 24,280,757 B、SHA-256 `f2b7e50a4ae9c6a5d8bbdac2b65b111e7469042ae48a3c54d32f8558d9a76574`，v2 / v3 签名通过；推送 `origin main` 与 tag `v1.4.5` 并创建 GitHub 正式 Release（Latest）：https://github.com/lwhhz/Explayer/releases/tag/v1.4.5 。详见 Redesign 文档第 72 节。

## 53. PR #1 合并、更新控件迁移、更新日志弹窗与 1.4.6 正式版发布

- 2026-12-26：合并 `JoyinJoester` 的 PR #1（本地歌曲内嵌封面读取与在线封面回退兼容，6 文件 +117/-7，合并提交 `c598bdd`）。将更新控件从「关于」页迁移到「我的」页「设置」入口所属列表面板之后的独立区域（新建 `UpdateControl.kt`，不在设置入口列表内），关于页仅保留图标与软件信息；新增点击检查更新后的更新日志弹窗：无更新展示当前版本 Release 日志（同版复用 latest，高于最新正式版按 `releases/tags/v{当前版本}` 获取），有更新展示新版本日志，关闭后可再次点击下载安装。`AboutUpdateRobolectricTest` 4 项与 `AppUpdateManagerTest` 6 项（含本地模拟 GitHub API 校验三类日志获取分支）等全量门禁通过（expressive-ui 36/225、androidApp 76/423，0 失败），`:androidApp:assembleRelease` 通过；产物 `dist/Explayer-1.4.6-arm64.apk` 24,284,029 B、SHA-256 `6b5f036129617632844fceda9db0f8a7b76e35ef46589b6425da13ee436634b7`，v2 / v3 签名通过，证书沿用 1.4.0–1.4.5；版本升至 `1.4.6`（`versionCode` 100）。推送 `origin main` 与 tag `v1.4.6`，创建 GitHub 正式 Release（Latest）：https://github.com/lwhhz/Explayer/releases/tag/v1.4.6 ，Release 日志已向 PR 开发者 JoyinJoester（@JoyinJoester）致谢并列出 PR #1；按要求不推真机。详见 Redesign 文档第 73 节。
## 54. 本地歌曲删除后刷新残留修复与本地识别完善（未升版）

- 2026-12-26：修复本地歌曲在外部删除后音乐库右上角刷新仍显示的问题——真机确认 MediaStore 残留 10 条指向缺失文件的 `ASMusicAccept` 旧行且 URI 打开抛 `ENOENT`，新增 `LocalTrackRecognition.kt` 在扫描时校验每行 URI 可读性并过滤已删除/失效行，同时按已挂载卷查询、排除 `is_trashed`；完善本地识别：非 `is_music` 的 Music / Download 音频与常规长音频兜底纳入（排除系统提示音/录音目录与短片段），时长缺失用 `MediaMetadataRetriever` 补探并跳过损坏文件，MediaStore 标签缺失时用 `TrackFileNameParser` 从文件名补全歌手/歌名/曲目号，补齐专辑 ID、流派与码率，按最终歌名排序。新增 `LocalTrackRecognitionTest` 6 项；全量门禁通过（expressive-ui 36 套件 / 225 项、androidApp 77 套件 / 429 项，0 失败），`:androidApp:assembleRelease` 通过；未升版本、未发 Release、未推真机。详见 Redesign 文档第 74 节。

## 55. Explayer 1.4.7-pre.1 公开预发布

- 2026-12-27：发布 1.4.7-pre.1（`versionCode` 101）公开预发布，包含本地歌曲被外部删除后刷新残留修复与本地歌曲识别完善；全量门禁通过（expressive-ui 36/225、androidApp 77/429，0 失败），ktlint、`verifyExpressiveBoundary`、`:androidApp:assembleRelease` 通过；产物 `dist/Explayer-1.4.7-pre.1-arm64.apk` 24,286,645 B、SHA-256 `893b17bd56a07e5efb67839f2bb87c7b219582e9dfcd9d733f0d09c8ea9b0138`，`zipalign` 与 v2 / v3 签名验证通过，证书沿用 1.4.0–1.4.6；推送 `origin main` 与 tag `v1.4.7-pre.1` 并创建公开 Pre-release：https://github.com/lwhhz/Explayer/releases/tag/v1.4.7-pre.1 ，上传 APK、源码快照与 `SHA256SUMS.txt`，最新正式版仍为 1.4.6；按要求不推真机，待确认后转正。详见 Redesign 文档第 75 节。

## 56. Explayer 1.4.8-pre.1 公开预发布

- 2026-12-27：在 1.4.7-pre.1（101）基础上逐项交付第 1 项「本地音乐按目录浏览」，`versionCode` 102。新增目录树纯逻辑与目录页：只保留有歌目录路径、子目录递归计数、单卷/多卷入口、直属歌曲与子树播放、面包屑与返回；扫描保留存储卷与相对目录，刷新使目录缓存失效。全量门禁通过（expressive-ui 38/230、androidApp 77/431，0 失败），ktlint、`verifyExpressiveBoundary`、`:androidApp:assembleRelease` 通过；产物 `dist/Explayer-1.4.8-pre.1-arm64.apk` 24,294,517 B、SHA-256 `7c1f38eadd8db59124c32f91bb1a0e3c99c450e954f4de48c1202706de476970`，`zipalign` 与 v2 / v3 签名验证通过，证书与 1.4.0–1.4.7 一致；发布时指定真机未连接 adb，未执行覆盖安装；推送 `origin main` 与 tag `v1.4.8-pre.1` 并创建公开 Pre-release。详见 Redesign 文档第 76 节。

## 57. Explayer 1.4.8-pre.2 公开预发布

- 2026-12-27：在 1.4.7-pre.1（101）基础上逐项交付第 2 项「本地歌曲内嵌标签读取」，`versionCode` 103。新增自有 JNI 封装的 TagLib 2.3.2 只读桥（16KB 对齐、MPL-1.1 第三方声明），流式读取内嵌标题/歌手/专辑/专辑歌手/曲目与碟号/年份/流派/作曲/作词/注释/歌词/封面/ISRC/BPM 与音频属性，按「内嵌标签 > MediaStore > 文件名」逐字段回退；标签快照按 URI+大小+修改时间持久化并版本失效，歌词/封面懒加载并优先于在线匹配，文件夹歌单在线适配不再覆盖本地元数据，旧歌单首次打开自动恢复本地标签。全量门禁通过（expressive-ui 38/231、androidApp 79/441，0 失败），ktlint、`verifyExpressiveBoundary`、`:androidApp:assembleRelease` 通过；`libtaglib_bridge.so` LOAD 对齐 0x4000；产物 `dist/Explayer-1.4.8-pre.2-arm64.apk` 25,032,248 B、SHA-256 `22ce15ffec93615e6ab1637f416c63d8cd2c6b19d49861eeda11a489f625cae8`，`zipalign` 与签名验证通过，证书与 1.4.0–1.4.8-pre.1 一致；发布时指定真机未连接 adb，未执行覆盖安装；推送 `origin main` 与 tag `v1.4.8-pre.2` 并创建公开 Pre-release。详见 Redesign 文档第 77 节。

## 58. Explayer 1.4.8-pre.3 公开预发布

- 2026-12-27：在 1.4.7-pre.1（101）基础上逐项交付第 3 项「Lyrico 外部标签编辑（仅本地歌曲）」，`versionCode` 104。按 Lyrico 外部编辑协议新增歌曲三点菜单动作「用 Lyrico 编辑标签」，由 `TrackUi.canEditLocalTags` 显式能力控制，仅本地扫描且非软件内下载的歌曲可编辑（在线歌曲与下载歌曲排除，SAF 要求持久授权并在旧只读授权时引导重新授权）；MediaStore 按系统版本申请写授权（createWriteRequest / RecoverableSecurityException / 旧系统权限），未安装 Lyrico 给出提示与官方指引。保存后只失效并重读该曲标签，写回文件夹歌单条目、替换当前曲与播放队列元数据并刷新封面/歌词缓存，不重启正在播放的音频；未点保存返回时按大小与修改时间变化兜底刷新。全量门禁通过（expressive-ui 39/237、androidApp 80/446，0 失败），ktlint、`verifyExpressiveBoundary`、`:androidApp:assembleRelease` 通过；产物 `dist/Explayer-1.4.8-pre.3-arm64.apk` 25,040,736 B、SHA-256 `7bba639281ea8b4a864ce00a2ee2274785a6f9f66ed3790e86065f0c8be0c2cb`，`zipalign` 与签名验证通过，证书与 1.4.0–1.4.8-pre.2 一致；发布时指定真机未连接 adb，未执行覆盖安装；推送 `origin main` 与 tag `v1.4.8-pre.3` 并创建公开 Pre-release。详见 Redesign 文档第 78 节。

## 59. Explayer 1.4.8-pre.4 公开预发布

- 2026-12-27：在 1.4.8-pre.3（104）基础上逐项交付第 4 项「在线歌曲多源逐字歌词引擎」，`versionCode` 105。调研 Lyrico 歌词源协议但不复用其插件代码，自研纯 Kotlin 四源在线歌词引擎（网易云 YRC/翻译、QQ QRC 私有变体 3DES 解密与 zlib/XML 解析、酷狗 KRC XOR/zlib 解码、AMLL TTML 字级解析与翻译），带公开搜索回退、标题/歌手/时长/版本匹配门槛、逐字覆盖率校验、6 秒并发预算与单源熔断、内存缓存、`MusicCache` 7 天/6 小时升级缓存、已下载歌曲持久 `.lyr` 歌词库与下载预取/删除清理；默认覆盖在线歌曲，下载歌曲持久离线可用；未修改任何设置默认值。新增 6 套件共 39 项歌词测试；全量门禁通过（expressive-ui 39/237、androidApp 86/485，0 失败），ktlint、`verifyExpressiveBoundary`、`:androidApp:assembleRelease` 通过；产物 `dist/Explayer-1.4.8-pre.4-arm64.apk` 25,065,528 B、SHA-256 `5efb1f25e8ed0e432840a66dd6e65c765bb01bf74f658115d4e4f2a1e1713bff`，`aapt2` 确认 `versionCode=105` / `versionName=1.4.8-pre.4` / `native-code=arm64-v8a`，`zipalign` 与 v2 / v3 签名验证通过，证书与 1.4.0–1.4.8-pre.3 一致；发布时指定真机未连接 adb，未执行覆盖安装；推送 `origin main` 与 tag `v1.4.8-pre.4` 并创建公开 Pre-release：https://github.com/lwhhz/Explayer/releases/tag/v1.4.8-pre.4 。详见 Redesign 文档第 79 节。
