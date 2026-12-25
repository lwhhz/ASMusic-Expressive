# ASMusic Expressive（独立工程）

从 ASMusic 主仓库拆分出的 **Material 3 Expressive 前端**独立 Android 工程，版本与主仓库当前版本一致：`1.4.0-pre.10-expressive`（versionCode 91，应用 ID `com.asmusic.app.expressive`，minSdk 24，仅 arm64-v8a）。

## 模块结构

| 模块 | 内容 |
|---|---|
| `:expressive-ui` | 纯 Material 3 Expressive Compose UI（页面、主题、动效、MaterialShapes、组件），不依赖 classic UI / Haze / backdrop |
| `:androidApp` | Expressive 应用入口 `ExpressiveActivity`、播放服务与音源/缓存/歌词运行引擎、AMLL 歌词资源与 Node 原生库 |
| `:app` | 与 UI 解耦的领域模型、播放队列/缓存/音源策略与 Android 端歌词解析实现 |

已移除 classic 液态玻璃 UI、`MainActivity`、`backdrop` / `haze` 依赖与 `baselineprofile` 模块；`app` 模块只保留 Expressive 运行时和单元测试需要的领域代码。

## 构建

需要 JDK 21 与 Android SDK（compileSdk 37 / build-tools 37.0.0）。用环境变量指定 SDK，或在仓库根创建本地 `local.properties`（已被 `.gitignore` 忽略）：

```properties
sdk.dir=/path/to/Android/Sdk
```

```bash
./gradlew :androidApp:assembleDebug
./gradlew :androidApp:assembleRelease
./gradlew :androidApp:testDebugUnitTest :expressive-ui:testDebugUnitTest
```

Release 签名沿用主仓库方式：将 keystore 放到 `keys/appstore-release.jks`，密码放入 `local.properties` 或对应环境变量；未提供时产出未签名包。

## 说明

- 本项目只包含 Expressive 版本；不包含 classic 液态玻璃界面。
- 登录 cookie/token、本地 `local.properties`、签名 keystore 与 `token.txt` 均不在仓库内。
- 详细 Material 3 Expressive 重做记录见 `docs/ASMusic-M3-Expressive-Redesign.md`。
- 本项目不是网易云音乐官方客户端，仅用于个人学习与界面/播放链路研究。