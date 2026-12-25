# ASMusic Expressive 第六轮计划：律动封面、随机形状与一体化播放容器

分支：`experiment/material-shapes`
本轮回退点：`c33c817`，分支/标签 `backup/expressive-pre-rhythm-shapes-20261224`
依据：知识库 spacing / color-system / motion / shape-system / slider；MD3 动效容器转换（container transform）与 Compose 共享元素官方文档（SharedTransitionLayout、sharedBounds、SeekableTransitionState）；AndroidX `androidx.graphics.shapes.Morph` 原生形变。用户要求一步一步推进、每步可编译可验证。

## 0. 规范与调研结论
- 间距：8dp 基线、16dp 结构间距。播放胶囊与底栏之间由 2dp 调整为 16dp 结构间距，气泡仍向上预留。
- 颜色：所有动态装饰（波纹、流星、红心、迷你进度）只使用主题色彩角色（primary/secondary/tertiary/on-*）及明度派生，不再混入封面取色；流星保留亮/中/暗层次。
- 形状：大体量与高宽比容器不直接拉伸 MaterialShapes（沿用既有经验）；封面自选提供原生 RoundedPolygon 形状池，形变用 AndroidX `Morph` + Compose 原生 spring/tween 动画，不手写顶点插值。
- 一体化过渡调研：官方推荐 `SharedTransitionLayout + AnimatedContent + sharedBounds/sharedElement` 做容器转换；可交互手势使用 `SeekableTransitionState` / 单一进度驱动。手机端首页+迷你栏必须持续留在组合树中作为背景，才能让“下滑收起”与“上滑展开”共享同一个连续进度。采用单一 `PlayerSheetState.progress` 驱动外层容器：几何（位置/宽高/圆角/颜色）从迷你栏矩形连续插值到全屏，内容在容器成长后段淡入；手势与自动动画写同一状态，因此手指拖动、松手回弹/完成、点击展开、顶部箭头、系统返回全部走同一套过渡，不再出现两套互不衔接的动画。

## 1. 封面律动 + 同形波纹
- 新增 `MusicPulseState`：播放且非减少动态时用帧时钟驱动节拍相位（无录音权限、无新依赖）；暂停或减少动态时归零。
- 封面：原呼吸（1→1.018，3400ms）叠加节拍轻微放大（最多额外 +2%），与长按流星蓄力缩放相乘。
- 波纹：在封面绘制层后方用同一封面 Shape 的 Outline Path 做 3 圈错相缩放描边（1.02→1.55 左右），颜色主题 primary/tertiary，随节拍相位扩散并渐隐；暂停/减少动态静止不扩散。
- 上一首/下一首 shape 共用同一呼吸与节拍数值，和封面同款同步呼吸。

## 2. 主题色流星与红心
- 流星色板改为主题 primary/secondary/tertiary 三个色相，各自生成暗/中/亮三档饱和度受控的颜色；光晕/冲击波用主题 primary。
- 右上红心未选：`primaryContainer / onPrimaryContainer`；已选：`primary / onPrimary`，颜色随播放页主题（含封面取色模式）切换，使用原生 `animateColorAsState`。

## 3. 上一首/下一首随机原生 Morph
- 形状池取原生 MaterialShapes 的不规则形态（Cookie4/6/7/9/12、PuffyDiamond、Slanted、Sunny 等）。
- 初始与每次切歌用 `Random` 选一个与当前不同的形状；`rememberMorphingShape` 使用 AndroidX `Morph` + Material3 `toPath` + Compose `animate`（spring）做原生形变；减少动态直接切换。
- 播放态下两侧 shape 与封面共用同一个呼吸/节拍相位。

## 4. 自选播放页封面形状
- `UiPreferences.playerCoverShape` 默认 `auto`（沿用按歌曲分配）；`SettingsPort.setPlayerCoverShape` 落盘 SharedPreferences。
- 选项：自动、Cookie4、Cookie6、Cookie7、Cookie9、Cookie12、PuffyDiamond、Slanted、Sunny（标签中文）。
- 播放页顶栏右侧新增形状态按钮（`tertiaryContainer/onTertiaryContainer`），打开 `ModalBottomSheet` 形状选择面板，九宫格预览 + 选中态；只影响播放页大封面及波纹/流星边界，列表与迷你栏不变。

## 5. 迷你栏进度胶囊与一体化容器过渡
- 抽出通用 `SeekCapsule`：视觉高圆角条、底/已播双色；点按切换播放/暂停；长按放大、隐藏图标/显示 4dp 滑块、上方 `inverseSurface` 气泡显示“当前 / 总时长”，拖动松手 seek；保留进度与快进/快退语义。播放页实例高 72dp、28dp 圆角、含播放图标；迷你栏实例高 24dp、最大圆角、无图标，语义描述用“播放进度”以免与迷你播放键重复。
- 手机端布局：首页/miniBar/navBar 持续组合；新增 `PlayerSheetState`（0=迷你栏，1=全屏）与 overlay 容器。surface 层按 progress 连续插值迷你栏矩形→全屏、圆角→0、颜色 barColor→surface；内容层同变换并在 `[0.38, 0.88]` 淡入；迷你栏在 `[0, 0.16]` 交叉淡出，保证起止帧完全重合。
- 手势：
  - 迷你栏上滑：同一 progress 跟手增加；松手 progress ≥ 0.24 调 `openPlayer()` 弹簧到 1，否则回 0 隐藏 overlay。
  - 播放页全屏任意位置下滑（排除全屏歌词/沉浸歌词/评论/队列打开时）：`detectVerticalDragGestures` 挂在页面根节点；progress 跟手减少；松手 progress < 0.82 调 `closePlayer()` 动画到 0，否则回弹 1。控件的点击、长按、横向拖动由子节点消费后不触发容器手势。
  - 顶部箭头、系统返回走 `controller.closePlayer()`，同样触发同一收起动画。
- 宽屏保持侧栏 AnimatedVisibility 逻辑，不受手机 overlay 影响。

## 6. 验证与交付
- 单元测试：MusicPulse 相位/减少动态、Morph 随机不同形状、theme meteor colors 亮暗、shape preference。
- Robolectric：播放页红心主题色/形状选择面板选择后 prefs 更新、迷你进度进度语义与点击播放、手机展开/收起容器状态、宽屏回归。
- 真机 `e91fb0f`：录制/截帧验证律动波纹、随机 Morph 切歌、红心主题色、胶囊间距、自选 shape 持久化、迷你进度长按气泡、全屏下滑跟手与上滑无缝打开；宽屏不回归。
- 更新 `docs/ASMusic-M3-Expressive-Redesign.md` 第 9.9 节；提交后打验收 tag。