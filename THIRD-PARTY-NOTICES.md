# 第三方组件与许可证

本项目以 **AGPL-3.0** 发布（见仓库根目录 [LICENSE](LICENSE)）。原因是沉浸式歌词页面打包了
AMLL（Apple Music-like Lyrics），而 AMLL 采用 AGPL-3.0。

## 源码获取

AGPL-3.0 第 13 条要求向通过网络与程序交互的用户提供源码。本仓库即完整对应源码：

- Android 应用：`appstore-compose/`（Kotlin Multiplatform + Compose）
- AMLL 离线包构建脚本：`appstore-compose/web/amll/`（`pnpm install && node build.mjs`）
- 打包产物：`appstore-compose/androidApp/src/main/assets/amll/bundle.js` / `bundle.css`

## 组件清单

| 组件 | 版本 | 许可证 | 用途 | 使用方式 |
| --- | --- | --- | --- | --- |
| [@applemusic-like-lyrics/core](https://github.com/amll-dev/applemusic-like-lyrics) | 0.6.0 | **AGPL-3.0-only** | 沉浸式歌词渲染（`LyricPlayer`）、Pixi 流体背景（`BackgroundRender`） | 通过 esbuild 打包进 `assets/amll/bundle.js`，在 WebView 中运行 |
| [@applemusic-like-lyrics/lyric](https://github.com/amll-dev/applemusic-like-lyrics) | 1.1.0 | **AGPL-3.0-only** | TTML / LRC / YRC 歌词解析 | 同上，打包进 `bundle.js` |
| [pixi.js](https://github.com/pixi-js/pixi.js) | 7.4.3 | MIT | AMLL 的 WebGL 渲染后端 | 打包进 `bundle.js` |
| [@pixi/filter-bulge-pinch](https://github.com/pixi-js/filters) | 5.1.1 | MIT | AMLL 背景形变滤镜 | 打包进 `bundle.js` |
| [AMLL TTML DB](https://github.com/amll-dev/amll-ttml-db) | 滚动更新 | **CC0-1.0** | 逐字 TTML 歌词数据（按网易云歌曲 ID 拉取，本地缓存 7 天） | 运行时 HTTP 获取 `ncm-lyrics/{id}.ttml`，不随包分发 |
| [Haze](https://github.com/chrisbanes/haze) | 2.1.0 | Apache-2.0 | 顶栏渐进模糊 | Gradle 依赖 |
| [AndroidX Media3](https://github.com/androidx/media) | 1.5.1 | Apache-2.0 | 播放器 / 媒体会话 | Gradle 依赖 |
| [androidx.compose](https://developer.android.com/jetpack/compose) | — | Apache-2.0 | UI | Gradle 依赖 |
| Node.js Mobile | 见 `assets/node` | MIT 等 | JS 音源运行时 | 预编译二进制 |
| [amlv](https://github.com/dokar3/amlv) | 见 `assets/amlv/LICENSE.txt` | Apache-2.0 | 已停用的原生歌词视图（保留代码与许可） | 源码 |
| [backdrop](https://github.com/Kyant0/AndroidLiquidGlass) | — | Apache-2.0 | 液态玻璃组件 | 源码 |

| [酷狗 KRC 歌词接口](https://www.kugou.com/) | 非官方接口 | **实验性、默认关闭** | 逐字歌词兜底（按歌名/歌手/时长检索） | 运行时按需请求，仅本机缓存，不随包分发 |

| [Iconoir](https://github.com/iconoir-icons/iconoir) | MIT | 部分界面图标 | 从源 SVG 离线转换为 `ImageVector`（`Iconoir.kt`），仅保留用到的图标 |

## 合规说明

- AMLL 相关代码（`bundle.js`）以 AGPL-3.0 授权，任何再分发本 APK 的行为都必须同时提供
  上述完整源码，并保留本文件与 `LICENSE`。
- AMLL TTML DB 为 CC0-1.0（公有领域贡献），歌词数据版权归各贡献者与原权利人；本项目仅在
  运行时按需拉取并在本机缓存，不随 APK 分发。
- 本项目为本地界面与播放链路研究，非官方客户端，与网易云音乐及各版权方无关联。

### 关于酷狗 KRC（实验性功能）

- 「歌词源 › 酷狗 KRC 逐字」**默认关闭**，需用户主动开启。
- 开启后应用会以歌名/歌手/时长调用酷狗的公开歌词检索与下载接口，获取的逐字歌词**仅缓存于本机**，不随安装包分发、不上传。
- 歌词内容的版权归酷狗音乐及相应权利人所有；该功能仅用于个人播放场景，请勿据此二次分发或商用。
- 若权利人提出异议，该功能可整体移除，不影响其它歌词来源（TTML / 网易云）。

## 内置多平台服务（QQ 音乐 / 酷狗音乐）

| 组件 | 版本 | 许可证 | 用途 | 使用方式 |
| --- | --- | --- | --- | --- |
| [qq-music-api](https://github.com/Rain120/qq-music-api) | 1.0.5 | **MIT** | QQ 音乐扫码登录与搜索 | 打包为 `androidApp/src/main/assets/music-api.zip`，首次启动解压到应用私有目录，由内置 Node 运行时在 `127.0.0.1:32124` 启动 |
| [kugoumusicapi](https://github.com/MakcRe/KuGouMusicApi) | 1.6.3 | **MIT** | 酷狗音乐扫码登录与搜索 | 同一个 zip，`127.0.0.1:32125` |
| [colors](https://www.npmjs.com/package/colors) | 1.4.0 | **MIT** | 上游 `util/colors.js` 运行时依赖（上游 package.json 未声明，属上游打包遗漏，由本项目补齐） | 随 zip 分发 |
| asmusic-host.js | — | 本项目原创 | 装配 Koa 与上游 koa-router 的**宿主胶水**（非上游代码） | `assets/music-api-host/asmusic-host.js`，解压后复制到 `qq/` |

说明：

- 两个上游项目都是**非官方逆向接口封装**，无官方 SLA，接口可能随时失效。失效时该平台自动降级（Node `/health` 返回 `tx`/`kg` 为 `down`），不影响网易云与本地播放。
- 上游代码**未做任何修改**；仅新增本项目原创的宿主胶水 `asmusic-host.js`（跳过 babel 转译与 npm 版本自检，均为 Android 环境必需），并补齐 `colors` 依赖。
- 登录 cookie 只写入本机 SharedPreferences，不上传；解压目录位于应用私有存储（`filesDir/music-api/<版本>/`）。
- 依据 AGPL-3.0，本仓库即完整对应源码；上游源码见上表链接。若权利人提出异议，可整体移除 `music-api.zip`，其余功能不受影响。

## 图标：Arcticons（CC BY-SA 4.0）

- 项目：Arcticons — https://github.com/Arcticons-Team/Arcticons
- 页面：https://arcticons.onn.sh/
- 许可证：Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0)
  https://creativecommons.org/licenses/by-sa/4.0/
- 用途：`app/src/commonMain/.../music/PlatformLogos.kt` 中的「网易云音乐」与「QQ 音乐」两个标识，
  路径数据取自 Arcticons 的 `neteasecloudmusic` 与 `qq-music` 图标（经 Iconify 分发）。
- 修改说明：仅重排为 Kotlin `ImageVector`、统一 48×48 视口、改为单色描边并在 UI 中按平台配色着色；
  未改动图形本身的形状。按 CC BY-SA 4.0 要求，上述图标（含修改后的版本）继续以 CC BY-SA 4.0 授权。
- 「酷狗音乐」标识为本项目自绘的简化图形（开源图标库未收录该 logo），不属于 Arcticons 素材。

