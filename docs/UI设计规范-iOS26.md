# UI 设计规范（iOS 26 Design System）

本项目的 UI 以 **iOS 26 Design System** 为基准。新增或改动任何界面之前，先读本文，再按需查阅原始规格：

- 设计系统源码：`D:\AI项目\第三方\ios26-design-system-main`（MIT）
- 组件规格：`packages/metadata/components/specs/<component>.md`（36 个）
- 页面模板：`packages/metadata/pages/iphone-examples|<ipad-examples>/`（48 个）
- 令牌实现：`packages/flutter/ios26_colors.dart` / `ios26_typography.dart` / `ios26_materials.dart` / `ios26_theme.dart`

项目内令牌入口：`app/src/commonMain/.../appstore/AppStoreTheme.kt`（`object AS`）。**不要在界面里写死颜色/字号/圆角。**

---

## 1. 颜色（iOS 26 · Dark）

| 令牌 | 值 | 用途 |
|---|---|---|
| `AS.Bg` | `#000000` | 页面背景（grouped primary） |
| `AS.Card` | `#1C1C1E` | 卡片 / 分组容器 |
| `AS.CardElevated` | `#2C2C2E` | 卡片内二级块、按钮底 |
| `AS.Text` | `#FFFFFF` | 主标签 |
| `AS.Text2` | `rgba(235,235,245,.60)` | 次级标签（副标题） |
| `AS.Text3` | `rgba(235,235,245,.30)` | 三级（占位、禁用） |
| `AS.Text4` | `rgba(235,235,245,.18)` | 四级（水印） |
| `AS.Separator` | `rgba(84,84,88,.55)` | 分隔线 |
| `AS.Fill`…`Fill4` | 白 36% / 32% / 24% / 18% | 控件填充层次 |
| `AS.Blue` | `#0088FF` | 强调色 / 选中态 |
| `AS.Red` | `#FF383C` | 危险 / 删除 |
| `AS.Green` | `#34C759` | 成功 |
| `AS.Orange` | `#FF8D28` | 警示 |
| 其余 | `Yellow/Mint/Teal/Cyan/Indigo/Purple/Pink` | 数据可视化、平台标签 |

规则：
- 一个界面最多用一个强调色（默认 Blue）；破坏性操作才用 Red。
- 文字对比度：正文用 `Text`，说明用 `Text2`，不要用 `Text3` 承载必须读的信息。
- 平台色（网易云红 / QQ 绿 / 酷狗蓝）只用于**来源标识**，不用于按钮态。

## 2. 字体（SF Pro 11 档）

| 样式 | 字号 / 行高 / 字距 | 用途 |
|---|---|---|
| `largeTitle()` | 34 / 41 / +0.40 | 页面大标题 |
| `title1()` | 28 / 34 / +0.38 | 一级页标题 |
| `sectionTitle()` | 22 / 28 / −0.26 | 分区标题 |
| `cardTitle()` | 20 / 25 / −0.45 | 卡片标题 |
| `rowTitle()` | 17 / 22 / −0.43 / Semibold | 列表行主标题 |
| `body()` | 17 / 22 / −0.43 | 正文 |
| `callout()` | 16 / 21 | 表单、次级正文 |
| `subtitle()` | 15 / 20 | 副标题 |
| `caption()` | 13 / 18 | 说明文字 |
| `caption1()` | 12 / 16 | 最次级说明 |
| `caption2()` | 11 / 13 | 时间戳、角标 |
| `eyebrow()` | 13 / 18 Bold +0.6 | 分区 eyebrow（ALBUM/ARTIST） |

规则：层级靠**字号 + 字重**区分，不靠颜色堆叠；中文行高不要小于 1.25 倍字号。

## 3. 间距与圆角（8pt 网格）

- 间距令牌：`Space1`=4 / `Space2`=8 / `Space3`=12 / `Space4`=16 / `Space5`=20 / `Space6`=24 / `Space8`=32
- 页面左右边距：`PagePad`=16dp；卡片内边距：`CardPad`=16dp
- 圆角：`ControlRadius`=10（按钮/输入框/segmented）、`CardRadius`=14（inset grouped 卡片）、`SheetRadius`=14（底部 sheet 顶部）
- 触控目标 ≥ **44×44pt**；列表行高：单行 44、双行 60、带封面 72

## 4. Liquid Glass 材质

- 组件级玻璃：blur sigma **20**（≈40px CSS blur），描边 1px 白 8%，暗色底 60% 黑
- 背景材质：sigma **25 / 50**（轻 / 重）
- 阴影：组件 40dp、背景 80dp，光源角 −45°
- 圆角对应：small 8 / medium 12 / large 14

## 5. 动效

- 默认弹簧：`dampingRatio .8–.92`，`stiffness 300–400`；页面进出 320ms
- 选中/按下反馈缩放 0.96–0.98；不要用线性 easing 做控件反馈
- 滚动隐藏/显示工具栏用 `animateFloatAsState` + 阈值 150dp（参考详情页 sticky）

## 6. 组件使用约定（项目内）

| 场景 | 组件 | 规则 |
|---|---|---|
| 页面标题 | `LargeHeader` | 34pt，随滚动淡出 |
| 分区 | `SectionHeader` | 22pt + 可选副标题 |
| 列表行 | `SongRow` / `PlaylistTile` | 行高 72 / 84；右侧只放一个主操作 |
| 底部弹层 | `CollectSheet` / `PlayQueueSheet` | 顶部圆角 14；遮罩 62% 黑；从底部 spring 进入 |
| 分段控件 | 3 段胶囊 | 选中 `AS.Blue` 白字，未选 `AS.Card` + `Text2` |
| 开关 | `SettingSwitchRow` | iOS 开关样式，整行可点 |
| 空态 | 居中注释 | 用 `AS.subtitle()`，不要放插画除非有明确设计 |
| 危险操作 | 红色文字按钮 + 二次确认 | 使用 `AS.Red` |

## 7. 新增 UI 的自检清单

1. 颜色/字号/圆角/间距是否全部来自 `AS` 令牌？
2. 触控目标是否 ≥44×44？列表行高是否符合 44/60/72？
3. 是否只有一个强调色、一处主操作？
4. 深色对比度是否足够（正文≥ Text2）？
5. 空态 / 加载态 / 失败态是否齐备？
6. 动效是否使用项目统一的 spring 参数？
7. 平台标识是否只用平台色小块，未影响按钮语义？

> 参考：iOS 26 Design System（MIT）。每个组件的精确 pt 数值、状态矩阵、无障碍要求见 `packages/metadata/components/specs/` 下对应文件。
