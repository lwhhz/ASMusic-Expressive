# ASMusic 项目诊断与整改计划书

2026-11-22 · 评审稿 · 参考版本 1.4.0-pre.3（工作区与已装机的 P5 调试构建）

## 1. 范围与进度留档

本次交付是 Android 主线的诊断与整改规划，覆盖 Compose 共用界面、Android 播放与存储，以及直接影响体验的接口链路。此前功能工程暂停。原始任务、决策和一体化播放器迭代继续从 [多平台登录与聚合搜索任务书](<任务书-多平台登录与聚合搜索.md>) 读取。视觉基准继续从 [项目 iOS 26 设计规范](<UI设计规范-iOS26.md>) 读取。

| 阶段 | 当前进度与证据 |
|---|---|
| 多平台账号与聚合搜索 | 网易云、QQ、酷狗账号和聚合搜索已有实现，搜索支持单曲、专辑、艺人及各自详情路径。完整分平台回归留待整改前建立。 |
| 一体化播放器 | 已实现单容器形变、淡出、共享底栏玻璃、标签按压反馈和列表封面过渡。上轮在真机验证进入、退出、上拖。封面过渡中间帧仍待细看。 |
| P1–P3 歌单 | 收藏抽屉、本地歌单、展示排序和批量管理已实现。已验证两个网易云歌单的本机顺序重启保留、管理全选。网易云歌单仍按既定决策只读，批量写入本地和曲目重排边界待系统回归。 |
| P4–P5 下载与本地媒体 | 真机从歌单下载一首 FLAC 到 Music/ASMusic，确认徽标，关闭 Wi‑Fi 和移动数据并重启后从原歌单点播成功。系统音乐库授权后实际播放过一首扫描曲目。进行中的任务随进程结束中断。 |

## 2. 总体诊断

**优先修复功能可达性和交互语义，再展开整页视觉调整。** 目前已经有 iOS 风格的令牌和玻璃组件，但页面仍各自决定工具栏、按钮、弹层和安全区。播放器还把视觉模式与路由语义绑在一起，导致用户切换外观后实际能用的功能也变了。性能方面存在慢帧尾部，需要按场景定位后再决定优化顺序。

证据分为源码可见、真机已确认、待复现/归因。iOS、桌面和 Web 本轮未做真机或浏览器逐页验证。视觉结论来自组件和布局源码，尺寸、对比度和遮挡仍需结合截图及设备测试。

## 3. UI 一致性

| 优先级 | 诊断 | 建议与验收 |
|---|---|---|
| 高 | 共用 AS 令牌与局部硬编码并存。设置还有独立的警示色，歌单新建、管理、收藏和播放器弹层各自处理圆角、高度及反馈。证据见 [AppStoreTheme.kt](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/AppStoreTheme.kt#L21>)、[AccountSheet.kt:209](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/AccountSheet.kt#L209>)、[PlaylistManagement.kt:34](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/PlaylistManagement.kt#L34>)、[MusicPages.kt:615](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicPages.kt#L615>)。 | 保留 AS，补齐语义色、字体角色、间距、圆角和交互状态。先统一标题/返回栏、单行与双行列表、批量工具栏、确认对话框和抽屉。开发时逐页核对连接、加载、空、失败和禁用状态。 |
| 高 | 播放器和标签栏靠真实测量与形变配合，页面列表仍各自使用固定底部填充。本地音乐和歌单详情可作为检查末行遮挡的起点。[MusicPages.kt:508](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicPages.kt#L508>) · [LocalMusicPage.kt:104](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/LocalMusicPage.kt#L104>) · [PlayerMorph.kt:111](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/PlayerMorph.kt#L111>) | 让页面从统一底栏可用区域取底部留白。经典/一体化 × 手势/三键 × 小屏/大字号下，验证最后一项与底部按钮完整可点，键盘弹出后搜索可用。保留当前单片玻璃与 16dp 间距。 |
| 高 | 部分播放器图标绘制时无文本描述。需要核对外层可点击节点是否提供动作名称。可见控件尺寸也要与实际触区分开验证。[PlayerMorph.kt:279](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/PlayerMorph.kt#L279>) | 播放/暂停、下一首、分享、收藏、队列和歌词都能由 TalkBack 识别，切换后名称与状态同步。Android 建议以 48dp 触区验收，视觉仍可保留现有比例。候选布局检查 200% 大字号、长标题、RTL、系统减少动态效果。 [Compose 无障碍默认行为](https://developer.android.google.cn/develop/ui/compose/accessibility/api-defaults?hl=en) |
| 中 | 实时玻璃、封面背景和半透明容器在不同页面使用方式不一。 | 玻璃集中用于底栏、播放器控制和少数浮层，大面积内容用稳定底色。为复杂封面、低性能设备或减少透明度提供实底样式作为候选。验收同时检查按压、高亮、模糊、对比度和帧表现。 [Apple Materials](https://developer.apple.com/design/human-interface-guidelines/materials) |

## 4. 功能入口与信息架构

| 优先级 | 当前路径及问题 | 推荐入口与验收 |
|---|---|---|
| 高 | **歌曲信息呈现随播放器风格分流。** 经典点歌进入歌曲详情，可到评论、歌手和专辑。合并模式直接进播放器，播放器没有这些导航回调。[MusicApp.kt:377](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L377>) · [MusicApp.kt:579](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L579>) · [MusicApp.kt:922](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L922>) | 给全屏播放器与歌曲行菜单提供「歌曲详情」，从同一歌曲/平台身份进入既有详情能力。全屏播放器的歌手和专辑可提供近路。保留底栏展开形变，查看信息不切歌、不重置队列。对本地曲目和无数据平台说明可用范围。 |
| 高 | **歌词入口过于隐蔽。** 合并模式靠点封面打开，首次使用缺少可发现提示。[PlayerMorph.kt:231](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/PlayerMorph.kt#L231>) | 保留快捷手势，并提供明确的「歌词」动作及语义。展开、返回、暂停和无歌词状态都测试。 |
| 高 | **下载的入口与结果分离。** 批量管理可下载，结束提示和歌曲徽标能反馈结果，系统扫描可以找到文件。已下载、正在排队与失败缺少统一可回看的位置。[MusicBridgeImpl.kt:128](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MusicBridgeImpl.kt#L128>) · [SharedMusic.kt:102](<../androidApp/src/main/java/com/kyant/backdrop/catalog/SharedMusic.kt#L102>) · [MusicPages.kt:534](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicPages.kt#L534>) | 优先为「我的 → 已下载」提供已完成文件的可回看入口，并在已有下载动作旁提示去向。歌曲行菜单中的单曲下载可一并评审。排队/失败状态先评估可否用现有队列展示。进程重启继续任务和新的下载引擎属独立工程。验收覆盖删除文件、权限拒绝、断网重启与缓存清理。 |
| 高 | **点歌曲、点播放与查看详情语义不清。** 歌曲行点开会起播并换队列，另有独立播放键。歌曲列表、搜索与本地入口应交叉检查。[MusicApp.kt:405](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L405>) · [MusicComponents.kt:163](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicComponents.kt#L163>) | 点行保留播放器入口的方案可以延续，同时固定播放键语义，再给歌曲详情与收藏提供明确次级入口。重按当前歌曲、从队列返回、连点两个结果、不支持版本都要有确定结果。 |
| 中 | **账号入口、设置和诊断混在头像路径里。** 当前头像常通向设置，设置再分流到账号、缓存、脚本和自检。[MusicApp.kt:549](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L549>) · [AccountSheet.kt:220](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/AccountSheet.kt#L220>) | 在「我的」区分账号卡和设置入口。设置依据账号、播放与歌词、存储与高级诊断分组。缓存和共享下载用独立命名。 |
| 中 | **一级导航分布待验证。** 五个标签为今天、新歌、我的、统计、搜索。新歌页同时承载排行榜，我的同时承载歌单、账号、播放历史与本地音乐。[MusicApp.kt:88](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L88>) · [MusicPages.kt:420](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicPages.kt#L420>) | 第一轮保留五标签，先做等价路径与页内分组。备选把「统计」放入「我的」、将「新歌」放入发现分区，依据任务测试和使用频率再变更。Apple 将标签栏用于一级分区。 [Apple Tab Bars](https://developer.apple.com/design/human-interface-guidelines/tab-bars) |

核心任务验收以入口清单为准。两种播放器模式下，普通列表、搜索结果、本地库和下载曲目分别走一遍播放、收藏、详情、歌词、队列与返回。把评论、歌手、专辑、下载结果和账号设置计入任务测试。主入口目标两次点按以内，歌曲或播放上下文内的次级动作目标两次以内。记录走错入口的次数及用户首次完成率。允许不支持的功能有解释，不留下无反馈按钮。

## 5. 性能诊断与测量

### 5.1 当次真机读数

Android API 37 真机上的已安装调试包。读取 adb dumpsys gfxinfo 与 meminfo，未重置累计计数。10,195 帧里，系统当前口径记录 679 个慢帧（6.66%），legacy 口径为 53.84%。帧耗时分位数 P50 / P90 / P95 / P99 是 20 / 53 / 73 / 150ms。单次内存快照总 PSS 约 282 MiB，总 RSS 约 478 MiB，Graphics 约 55 MiB，记录到 1 个 WebView。样本混合了多个操作，缺少场景、实际刷新率、热状态和冷/热缓存的对照。两种慢帧口径应分别记录，不能据此将问题归因于某个组件或将读数作为发布门槛。

> **口径更正（2026-11-22，阶段 3 复核）**：以上读数取自 debuggable 调试包。同源代码的非 debuggable 接近发布配置在同一设备上冷启动 395–444 ms、五标签切换慢帧 0.31%–0.33%（调试包为 17.5%–25.0%），调试包采样中 ART 解释器与调用桥约占 31%。本段与阶段 0 表保留为开发期记录；阶段 3 的对照与剩余热点见[阶段 3 性能基线复核](<ASMusic-阶段3-性能基线复核.md>)。

### 5.2 源码线索及归因实验

| 优先级 | 线索 | 怎样证实，再怎样处理 |
|---|---|---|
| 高 | **转场与玻璃。** 形变逐帧改变容器和封面的测量尺寸，页面又有淡出、底栏玻璃和封面背景。[PlayerMorph.kt:111](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/PlayerMorph.kt#L111>) · [MusicApp.kt:922](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L922>) | 分开录制标签切换、冷/热封面展开、慢拖与快速反向拖。各做关闭实时玻璃、关闭背景模糊的实验构建，分辨 Compose 布局和渲染提交。保留真实手势几何，只对可安全解耦的位移、透明度改为延迟读写。 [Compose 性能实践](https://developer.android.google.cn/develop/ui/compose/performance/bestpractices?hl=en) |
| 高 | **长列表与封面。** 我的与本地歌单存在整列组合，部分列表已使用惰性布局。图片缓存命中按 maxEdge 读取，miss 后的取图与写回仍需检查是否按尺寸收敛。[MusicPages.kt:508](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicPages.kt#L508>) · [LocalPlaylistPage.kt:73](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/LocalPlaylistPage.kt#L73>) · [MusicBridgeImpl.kt:1265](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MusicBridgeImpl.kt#L1265>) | 分别滚动 50、500、2000 首固定数据，记录组合数、首次图片时间、解码分配、同图并发请求次数。优先改热点列表并保留稳定平台键。对缓存未命中、缩略图、全屏封面三个尺寸档做实测。 |
| 高 | **启动与歌词。** 启动会安排缓存和内置音乐服务预热。播放时可保持歌词 WebView，暂停后延迟释放。[MainActivity.kt:99](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MainActivity.kt#L99>) · [MusicBridgeImpl.kt:386](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MusicBridgeImpl.kt#L386>) · [MusicApp.kt:1042](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L1042>) | 对照首次安装、热缓存和恢复播放。分离 Activity 首帧、首页可用、歌曲可播放和歌词首帧。对比 AMLL 常驻、进入才建、空闲预热，记录连续进出 10 次后的 PSS 与首次打开延迟。先确认牺牲的体验，再决定默认策略。 |
| 高 | **网络与响应时间。** 收藏抽屉可能并发读取多个在线歌单成员。切歌前会检查本地文件/播放缓存，未命中时再解析并探测音源。[MusicBridgeImpl.kt:642](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MusicBridgeImpl.kt#L642>) · [MusicBridgeImpl.kt:1728](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MusicBridgeImpl.kt#L1728>) · [MusicBridgeImpl.kt:2389](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MusicBridgeImpl.kt#L2389>) | 给点击、可见反馈、缓存命中、候选解析、URL 探测、首次出声分别记时。对 20 张歌单、弱网、单平台故障和连续切歌复测，确认后再限制并发、合并同一请求、复用有效结果。允许先显示本地可用动作，网络结果独立更新。 |
| 中 | **生命周期与状态。** Activity 销毁目前会释放 Bridge / 播放器并停止服务。播放进度分层已有处理。[MainActivity.kt:144](<../androidApp/src/main/java/com/kyant/backdrop/catalog/MainActivity.kt#L144>) · [MusicApp.kt:1082](<../app/src/commonMain/kotlin/com/kyant/backdrop/catalog/appstore/music/MusicApp.kt#L1082>) | 验证系统返回桌面、旋转、系统回收、通知控制和下载过程，确认哪些情境会丢任务、队列或进度。优化后每次都从通知和原入口双向验证。 |

### 5.3 发布前性能门槛草案

同一真机与同一数据集先做对照，再补一台中端设备。候选包用接近发布配置的非 Debuggable 构建。每组至少 10 次，保留数据、缓存和网络条件，记录热状态、分辨率和实际刷新档。采集启动 TTID/TTFD、每个交互场景的 frameOverrun P95、卡顿帧比例及 PSS；播放器另记本地起播与在线各段延迟。建议门槛为关键路径 P95 无回退超过 10%，最差两条交互路径的 P95 frameOverrun 比对照改善至少 20%，连续十次切页后内存无可重复的持续上涨。以首轮可复测基线核准指标，避免使用混合样本定目标。 [Android Macrobenchmark](https://developer.android.google.cn/topic/performance/benchmarking/macrobenchmark-overview?hl=en)

## 6. 开源调研与适配取舍

| 参考 | 核验结果 | 适配成本与风险 |
|---|---|---|
| [Android Performance Samples](https://github.com/android/performance-samples) | Apache-2.0，GitHub API 显示 2026-11-21 有推送，未归档。适合参考基准采集和样本工程。 | 建议评审后按官方 Macrobenchmark 指南搭建最小独立测试模块。中等成本，涉及构建变体、签名与设备稳定性。README 正文此次抓取失败，具体样本目录与版本待选用时核验。 |
| [Now in Android](https://github.com/android/nowinandroid) | Apache-2.0，GitHub API 显示 2026-11-22 有推送，未归档。可用于对照多屏导航与状态边界。 | 适合设计对照。直接移植会扩大 Android/KMP 适配面并影响现有玻璃播放器。README 正文此次抓取失败，模块级比对留到技术评审。 |
| 现有 Compose 与 Backdrop | 已有语义令牌、可复用组件和两种播放器形态。 | 推荐在既有实现上补齐导航出口和组件规范。收益是可分批交付、容易回归。需集中维护触区、insets 和玻璃降级策略。 |

Apple 资料用于视觉原则和入口组织，Android 资料用于平台行为、可达性与测量方法。项目保留自己的视觉标识及播放器设计。性能模块引入外部依赖、导航框架迁移和图片库替换均留作可单独评估的方案。

## 7. 分期、交付和回归

以下工期为单人粗估，依赖可复测的真机、测试账号及素材。各阶段可以单独验收，批准后再排期。

| 阶段 | 工作项 | 产出与退出标准 | 估计 |
|---|---|---|---|
| 0 现状基线 | 建立入口表、基准脚本、页面截图矩阵，按使用场景各跑一次两种模式。 | 入口可达性标明已测和待测，保留设备与测试条件，能够复跑最慢两个场景。 | 2–3 天 |
| 1 核心入口 | 补歌曲详情、歌词、下载结果。统一歌曲行次级动作、设置与账号入口。 | 核心流程逐项走通，下载断网、返回恢复、各平台缺失反馈均通过。 | 3–5 天 |
| 2 组件统一 | 先迁移列表与工具栏、弹层和语义令牌，再迁移首页、搜索、我的、设置、播放器、歌词和统计。 | 逐页截图对照，TalkBack、长文本、两种导航栏和大字号回归。合并玻璃、滑块按压、手势和歌词背景保留。 | 5–8 天 |
| 3 性能整改 | 根据阶段 0 的证据处理慢帧和响应延迟。先小批调整，依次测试冷热启动、转场、长列表与弱网。 | 对照构建指标可审计，最慢场景达到约定改善幅度，未引入体验回退。 | 4–7 天 |
| 4 收口 | 中端设备复测、功能矩阵回归、数据兼容验证、整理诊断数据。 | 每个改动点有验收记录。原有歌单、共享音乐文件、收藏、账号与偏好升级后可用。 | 2–3 天 |

优先做保守路线。统一组件及入口后，再依据测试决定是否缩减标签、调整 AMLL 默认预热，以及是否为下载增加持久任务管理。这三项分别决策，避免手势、导航和数据迁移同时变化。旧任务书继续留档，整改进度直接从这份计划书的阶段表和后续验收记录阅读。
