# 任务 3 歌单链接解析 fixture

采集日期：2026-12-25，通过公开 HTTPS 页面/接口探测（使用真实公开歌单），以下文件均按需裁剪为 2–3 首代表曲目并同步调整计数，保留真实字段结构与编码（QQ HTML 实体、酷狗 http 封面、YouTube Music `\xHH` JS 字符串）。

| 平台 | 真实链接 / 接口 | 实测结果（探测时） | fixture |
| --- | --- | --- | --- |
| 网易云音乐 | `https://music.163.com/playlist?id=3778678`；`https://music.163.com/api/v6/playlist/detail?id=3778678` | 歌单《热歌榜》，`trackCount=200`，详情仅含前 10 首完整曲目 + 200 个 trackIds；完整曲目由 App 内 `NeteaseDirect.playlistSongs`（eapi/weapi）加载 | `netease_playlist_detail.json` |
| QQ 音乐 | `https://i.y.qq.com/n2/m/share/details/taoge.html?id=8033861539` → `https://y.qq.com/n/ryqq_v2/playlist/8033861539`；公开接口 `https://c.y.qq.com/qzone/fcg-bin/fcg_ucc_getcdinfo_byids_cp.fcg?type=1&json=1&utf8=1&onlysong=0&disstid=8033861539&format=json&inCharset=utf8&outCharset=utf-8&g_tk=5381`（需 `Referer: https://y.qq.com/`） | `songnum=30`，`songlist` 30 首完整返回；`dissname` 含 `&#12644;` 实体 | `qq_playlist.json` |
| 酷狗音乐 | `https://www.kugou.com/yy/special/single/9956973.html`（页面 SSR 仅 30 首 + `specialInfo` 标题封面）；`https://mobiles.kugou.com/api/v3/special/song?specialid=9956973&page=1&pagesize=100&version=8990`（HTTPS） | SSR 页 30 首；移动接口 `total=98`、`info` 98 首完整返回（`filename` 为“歌手 - 歌名”，`duration` 秒，`hash` 即 PlatformSearch 的 FileHash） | `kugou_special_page.html`、`kugou_special_song.json` |
| Spotify | `https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M` → embed 页 `https://open.spotify.com/embed/playlist/37i9dQZF1DXcBWIGoYBM5M` | `__NEXT_DATA__` 含完整 50 首 `trackList`（title/subtitle/duration/uri） | `spotify_embed_playlist.html` |
| Apple Music | `https://music.apple.com/us/playlist/todays-hits/pl.f4d106fed2bd41149aaacabb233eb5eb` | `serialized-server-data` 含 50 个 `trackLockup`（title/artistName/duration 毫秒/id）；JSON-LD 50 首但无艺人字段 | `apple_playlist.html` |
| Deezer | `https://www.deezer.com/en/playlist/908622995` → `https://api.deezer.com/playlist/908622995` | 公开 API 完整返回 50 首（含 isrc、artist、album、duration 秒、next=null） | `deezer_playlist.json` |
| YouTube Music | `https://music.youtube.com/playlist?list=PLFgquLnL59alCl_2TQvOiD5Vgm1hCaGSI` | `initialData` `/browse` 含 100 个 `musicResponsiveListItemRenderer` + continuation（单页最多 100）；另一公开歌单 `PLBCF2DAC6FFB574DE` 10 首无 continuation | `youtube_music_playlist.html` |
| 酷我音乐（暂不支持） | `https://www.kuwo.cn/playlist_detail/2762987123`、`/api/www/playlist/playListInfo` | 页面 430 / 500 反爬，API 返回 `The request is illegal!`；无可稳定公开解析数据，明确提示暂不支持 | 无 |

说明：以上为真实公开响应裁剪；完整响应大小分别约 NetEase 57 KB、QQ 25 KB、酷狗 API 168 KB、Spotify 87 KB、Apple 445 KB、Deezer 77 KB、YouTube Music 1.6 MB。YTM 超过 100 首时仅能取初始页，`truncated` 标记为 true，后续可在不改变接口的前提下补 continuation 拉取。
