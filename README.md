<p align="center">
  <img src="assets/readme/app-icon.png" alt="Explayer 应用图标" width="180">
</p>

# Explayer

基于 **Material 3 Expressive** 的 Android 音乐播放器。项目由 ASMusic Expressive 更名而来，当前预发布版本 `1.4.8-pre.2`（versionCode 103，应用 ID `com.explayer.app`，minSdk 24，仅 arm64-v8a）；最新正式版为 `1.4.6`。

> 下载正式版：[Releases · lwhhz/Explayer](https://github.com/lwhhz/Explayer/releases/latest)

## 特性

- 全面的 Material 3 Expressive 界面：动态取色、封面配色、MaterialShapes 形状与官方形变动效
- 首页、发现、播放页、歌词、歌单、歌手/专辑、本地与下载管理等完整音乐体验
- 网易云音乐账号与接口、多平台歌曲来源、逐字歌词、音频缓存与音源脚本
- QQ / 酷狗歌曲播放与下载仅由第三方 JS 音源解析音频，不向官方接口请求音频流
- 首页新碟上架、排行榜、热门推荐直达「查看全部」分页
- 顶部物理挂件与心动模式下滑页面、可自定义的 Hero 条与只读个人歌单模块
- 我的歌单自定义封面 MaterialShape（本地歌单与个人在线歌单，支持跟随歌单 / 8 种固定形状）
- 设置页「关于」展示透明底应用徽章与软件信息；「我的」页设置入口下方提供独立更新控件，支持检查更新、发现更新后流星微光提示、查看当前 / 新版本更新日志、下载进度内嵌与安装（每次下载前清理历史安装包与未完成临时文件）
- 本地歌曲自动读取音频内嵌封面，并在缺少内嵌封面时回退在线匹配（由 PR #1 贡献）
- 本地歌曲扫描校验 MediaStore 记录可用性，外部删除后刷新不再残留；支持多存储卷、非音乐标记音频兜底、文件名元数据补全与损坏文件过滤
- 本地音乐按存储卷与有歌目录逐级浏览：只显示通往歌曲的目录路径，支持面包屑返回、递归歌曲数与当前目录/子树播放

## 特色展示

| 播放页封面形状切换 | 播放页组件 | 收藏交互 |
| :---: | :---: | :---: |
| <img src="assets/readme/player-cover-shape-demo.gif" alt="播放页封面形状切换演示" width="220"> | <img src="assets/readme/player-components-demo.gif" alt="播放页组件演示" width="220"> | <img src="assets/readme/collection-demo.gif" alt="收藏演示" width="220"> |
| 封面在多种 MaterialShape 轮廓间切换，并联动封面配色 | Material 3 Expressive 播放控件与异形组件 | 收藏按钮与心形动效交互 |

## 模块结构

| 模块 | 内容 |
|---|---|
| `:expressive-ui` | 纯 Material 3 Expressive Compose UI（页面、主题、动效、MaterialShapes、组件），不依赖 classic UI / Haze / backdrop |
| `:androidApp` | 应用入口 `ExpressiveActivity`、播放服务与音源/缓存/歌词运行引擎、AMLL 歌词资源与 Node 原生库 |
| `:app` | 与 UI 解耦的领域模型、播放队列/缓存/音源策略与 Android 端歌词解析实现 |

已移除 classic 液态玻璃 UI、`MainActivity`、`backdrop` / `haze` 依赖与 `baselineprofile` 模块。

## 构建

需要 JDK 21 与 Android SDK（compileSdk 37 / build-tools 37.0.0）。用环境变量指定 SDK，或在仓库根创建本地 `local.properties`（已被 `.gitignore` 忽略）：

```properties
sdk.dir=/path/to/Android/Sdk
```

```bash
./gradlew :androidApp:assembleExpressiveDebug
./gradlew :androidApp:assembleRelease
./gradlew :expressive-ui:testDebugUnitTest :androidApp:testDebugUnitTest
```

Release 签名：将 keystore 放到 `keys/appstore-release.jks`（已被 `.gitignore` 忽略），并在 `local.properties` 或环境变量中提供：

```properties
RELEASE_STORE_PASSWORD=...
RELEASE_KEY_ALIAS=appstore
RELEASE_KEY_PASSWORD=...
```

未提供 keystore 时产出未签名包；正式发布包使用上述 release 签名。

## 说明

- 更名后应用 ID 变为 `com.explayer.app`，与旧的 `com.asmusic.app.expressive` 为两个独立应用，数据空间不互通。
- 登录 cookie/token、本地 `local.properties`、签名 keystore 与 `token.txt` 均不在仓库内。
- 详细 Material 3 Expressive 重做记录见 `docs/ASMusic-M3-Expressive-Redesign.md`。
- 本项目不是网易云音乐官方客户端，仅用于个人学习与界面/播放链路研究。