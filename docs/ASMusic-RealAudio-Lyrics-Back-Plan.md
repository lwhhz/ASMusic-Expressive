# ASMusic Expressive 第七轮：真实音频律动、底部播放器三层进度、歌词页预测性返回与物理按压反馈

- 分支：`experiment/material-shapes`
- 起始提交 / 回退点：`8883425`，分支与标签 `backup/expressive-pre-real-audio-lyrics-20261224`
- 更早回退点：`c33c817` / `backup/expressive-pre-rhythm-shapes-20261224`、`b12dc20` / `backup/expressive-pre-player-redesign-20261224`、`56634f6` / `backup/expressive-pre-shapes-20261224` 保留不动。
- 原则：不覆盖现有功能、不新增产品功能；实验性改动小步推进，每步编译、测试并用真机 `e91fb0f` 走查；保留旧行为在宽屏、减少动态与测试环境下的回退路径。

## 知识库与官方依据

- 动效：`Android-MD3-Knowledge/motion.md` —— 组件内状态/按压反馈用弹簧；Expressive fast spatial 为 `dampingRatio = 0.6f, stiffness = 800f`；减少动态时降级为 `snap()`；转场不使用夸张弹跳，但组件按压允许官方弹性。
- 交互：`01-Foundations/interaction-states.md` —— 状态层与涟漪保留，按压缩放属于状态变化反馈；触控目标不小于 48dp。
- 按钮：`02-Components/buttons.md` —— 按下态状态层 10%，Expressive 按钮形状/尺寸约定；分段切换与 Toggle 属 Expressive 能力。
- 预测性返回：Android `PredictiveBackHandler`（activity-compose 1.13）手势 progress 驱动真实页面位移，取消时回弹、提交时完成退出；系统返回键走同一回调。
- 音频律动：网易云式跟随真实音频能量而非固定节拍；通过 Media3 `AudioProcessor` 在解码后、输出前无损旁路采样 PCM，计算低频/中频/高频 RMS 能量，UI 侧自适应基线 + 起始点（onset）检测触发不规则波纹。

## 步骤

1. **真实音频驱动的封面/波纹律动**
   - `MusicPorts` 新增可选 `AudioReactivePort`（默认静音）和 `AudioEnergyFrame(level/bass/mid/treble)`；Legacy 侧用 Media3 `AudioProcessor` 旁路分析 PCM，不申请录音权限，不改变输出。
   - 重写 `MusicPulseState`：平滑能量、频段、自适应基线、onset 检测（带最小间隔与上升沿）、事件队列 `RippleEvent`；暂停/减少动态归零；切歌重置。
   - `CoverRipple` 按事件队列绘制不规则主题色波纹；封面缩放与上一首/下一首呼吸跟随真实能量和 onset，不再使用 0.56s 固定节拍。
2. **底部播放器三层进度**
   - 迷你栏三层结构：Layer 1 底层 `ShapedPanel` 背景色；Layer 2 已播进度覆盖整个 shape 宽度并按同一 shape `clip`（不超出形状）；Layer 3 封面/信息/控件/歌词；正常状态只看得到无缝融合的进度色，不再单独放一条 24dp 胶囊。
   - 长按整个播放器（约 450ms）：Layer 3 淡出隐藏，播放器外上方升起更大的时间气泡，按住横向拖动 scrub，松手 seek 并恢复 Layer 3；长按期间不做整体缩放。
   - 移除迷你播放器“点进度暂停”和“按住进度条变大”的旧效果；普通点击仍打开播放页，迷你栏上滑打开与播放页容器过渡保留；无障碍进度语义保留为自定义进度操作，不与点击冲突。
3. **歌词页重构、模式记忆与预测性返回补全**
   - 普通歌词与沉浸歌词合并为同一页，由持久化的 `lyricsImmersive` 决定初始模式；顶栏提供“普通 / 沉浸”分段切换，一点切换，下次从播放页进入保持上次模式。
   - 歌词页从底部滑入（Expressive 减速弹簧）；`PredictiveBackHandler` 手势 progress 驱动整页向下位移、背后播放页显露，取消回弹、提交滑出后关闭；沉浸模式同一容器、同一返回路径。
   - 沉浸歌词：顶栏改为从黑到透明的渐变叠层；WebView 下方新增与普通歌词同款的进度条 + 上一首/播放暂停/下一首控件，固定黑白配色不跟随主题；底部加渐变衬底保证可读性。
   - 播放页 `PlayerSheetOverlay` 使用 `PredictiveBackHandler` 把系统返回手势 progress 直接写入共享 `PlayerSheetState.progress`（1→0），取消回 1、提交关闭；模态面板保持 Material3 自带返回；根路由现有预测性返回保留。
4. **播放页控件官方物理按压反馈**
   - 新增共用按压反馈（`MutableInteractionSource.collectIsPressedAsState` + `animateFloatAsState` + `spring(0.6f, 800f)`，减少动态 snap），应用到顶栏图标按钮、红心/形状按钮、巨大上一首/下一首、播放/暂停胶囊、底栏各图标与播放胶囊；保留 Material 涟漪/状态层。
5. **验证、文档与提交**
   - 单测：音频能量/onset/非周期波纹；迷你三层进度与长按 scrub 状态；歌词模式持久化与预测性返回状态；按压反馈弹簧参数。
   - Robolectric：迷你栏长按不触发打开/不再点进度暂停、模式切换落盘并在重进歌词保持、歌词页语义与返回关闭、播放页预测性返回。
   - 真机：真实播放歌曲看波纹不规则出现/暂停静止/弱段无波纹；迷你播放器满宽进度填充与长按隐藏第三层+外部大气泡；歌词页滑入、手势预测返回中段/取消/提交；模式记忆、沉浸渐变顶栏与黑白控件；控件按压回弹。
   - 文档补 `docs/ASMusic-M3-Expressive-Redesign.md` 第 9.10 节，提交并打验收 tag。

## 验收要点

- 波纹触发与音乐本身同步且不规律：安静段不冒波、鼓点/副歌起音时触发、不同强度波纹大小与亮度不同；暂停与减少动态时静止。
- 底部播放器：不存在独立小进度条；进度色填满播放器底层形状并被形状裁切；长按隐藏封面/文字/控件/歌词，外部大气泡显示时间并支持拖动；轻点播放器打开播放页；进度轻点不暂停、长按不放大播放器。
- 歌词：从播放页打开自下而上；系统返回手势能跟手把歌词页拉下并回弹/关闭；沉浸页同样支持预测性返回；普通/沉浸一点切换且重新进入保持；沉浸顶栏是渐变不是硬边；沉浸底部黑白播放控件与普通页同布局。
- 播放页所有可点控件按下有官方弹性缩放与涟漪/状态层，快速点击不卡顿。