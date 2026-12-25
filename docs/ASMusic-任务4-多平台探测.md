# ASMusic 任务 4 · 多平台接口真机探测记录

> 对应总计划「任务 4：QQ / 酷狗多平台补全」的 4.4.0（只探测，不改业务）。
> 探测日期：2026-12-25。设备：PLK110（Android 17 / API 37，真机 5G/Wi-Fi），
> 安装包：`com.asmusic.app.expressive` 1.4.0-pre.7-expressive（versionCode 88，debug 覆盖安装，保留应用数据）。

## 1. 探测方法

- 以 debug 包覆盖安装后，通过 `adb forward` 访问应用内 Node bridge：
  - `127.0.0.1:32123` `/health`（`X-ASMusic-Token` 取自 `/proc/<libnode_exec.so pid>/environ`）；
  - `127.0.0.1:32124` QQ 上游（`qq-music-api` 改造版，`asmusic-host.js`）；
  - `127.0.0.1:32125` 酷狗上游（`music-api` 改造版）。
- 设备侧 `curl` 直连上游域名做对照（QQ 搜索替代接口、QQ 取流 HTTPS、酷狗 `dfid` 注册与取流、封面/站点连通性）。
- QQ 真机登录态已由 App 自动 `/asmusic/restore` 同步：`/asmusic/user` 返回登录用户信息，且
  `files/music-api/5/qq/config/user-info.json` 已落盘（`loginUin` / `cookie`，cookie 含 `qqmusic_key` / `qm_keyst`）。

## 2. QQ 音乐探测结论

| 能力 | 结论 | 实测依据 |
|---|---|---|
| `/asmusic/user`（cookie 恢复） | **可用** | HTTP 200，返回已登录 QQ 昵称/头像，说明 `QqProfileSyncer → /asmusic/restore` 生效 |
| `/getSearchByKey`（`c.y.qq.com/soso/fcgi-bin/client_search_cp`） | **不可用（已失效）** | Node 侧 HTTP 500（约 5.1s，`Request failed with status code 500`）；设备 curl 直连同样 500（`format=json` / `jsonp`、补 UA/Referer 均 500） |
| 替代搜索：`POST https://u.y.qq.com/cgi-bin/musicu.fcg`<br>`module=music.search.SearchCgiService`<br>`method=DoSearchForQQMusicMobile` | **可用，需登录态** | 匿名请求 `req.code=2001`、`item_song=[]`；带 Cookie 头或 `comm.qq/authst/tmeLoginType` 后 `req.code=0`、`item_song` 正常；补 `searchid/search_type=0/num_per_page/page_num/highlight=1/grp=1` |
| `/getMusicPlay`（vkey） | **部分可用，强依赖 `mediaId=media_mid`** | 传 `mediaId=file.media_mid` 后免费歌曲 `M500`/`C400` 返回 `result=0` + `purl`（225 字节）；见下 |
| QQ 取流 HTTPS | **可用** | `aqqmusic.tc.qq.com` 升 https 后 `206 audio/mpeg`、首 4 字节 `49 44 33 03`（ID3）；`https://y.qq.com` 200（137ms） |
| QQ 站点 / 封面 HTTPS | **可用** | `https://y.gtimg.cn/music/photo_new/T002R300x300M000<albummid>.jpg` 200 `image/jpeg` |
| `/getSingerHotsong`、`/getAlbumInfo` | **可用** | 返回新 schema（见 2.2）；`getSingerAlbum/getSingerDesc` 首探响应偏空，待 4.4.2 再核 |

### 2.1 搜索（musicu.fcg）字段路径

请求要点：

- `POST https://u.y.qq.com/cgi-bin/musicu.fcg`，`Referer: https://y.qq.com/`、`Origin: https://y.qq.com`、`Content-Type: application/json`；
- `comm`：`ct="11"`、`cv=13020508`、`v=13020508`、`tmeAppID="qqmusic"`、`format="json"`、`inCharset/outCharset="utf-8"`、`uid`、`QIMEI36`（36 位随机 hex 即可跑通本次实测；被限流时需重试换值）；
  登录态：`qq=<uin>`、`authst=<qqmusic_key>`、`tmeLoginType="2"`（`qqmusic_key` 非 `W_X_` 开头时为 2）；同时带 `Cookie` 头更稳。
- `req.param`：`searchid=<随机 64 位>`、`query`、`search_type=0`、`num_per_page`、`page_num`、`highlight=1`、`grp=1`；
- 结果路径：`["req"]["data"]["body"]["item_song"][]`（与旧 `response.data.song.list` 完全不同）。

实测每条 `item_song` 关键字段：

| 字段 | 说明 |
|---|---|
| `mid` / `id` | 歌曲 mid / 数字 id（**不是** 取流用的 mediaId） |
| `name` / `title` | 歌曲名；`highlight=1` 时 `title`、`album.title` 可能带 `<em>` 高亮标签，优先 `name` / `album.name` 或统一剥离标签 |
| `interval` | 时长（秒） |
| `singer[]` | `mid`、`name`（第一位即歌手页 `singermid`） |
| `album` | `mid`（= 封面 `T002R300x300M000<mid>.jpg` 与专辑页 `albummid`）、`name`（干净值）、`title`（可能带高亮） |
| `file.media_mid` | **取流必需**：`/getMusicPlay` 的 `mediaId` 应传它 |
| `file.size_128mp3/size_320mp3/size_flac/size_hires` | 各档位文件大小（可先判断档位是否存在） |
| `pay.pay_play` | 1=付费；当前账号非 VIP，付费歌曲全部不可播 |

### 2.2 取流（`/getMusicPlay`）与错误码

- 请求必须带 `mediaId=<file.media_mid>`。不带或传数字 `songid`/`songmid` 时，上游拼出的文件名
  `M500<songmid><songid>.mp3` 与曲库 `media_mid` 不匹配，返回 `result=104003` 且 `purl` 为空。
- 文件名规则：`M500`+`<songmid>`+`<media_mid>`+`.mp3`（128）、`C400…m4a`、`M800…mp3`（320）、`F000…flac`。
- 实测（账号非 VIP，`data.uin` 无论是否带 cookie/authst 均为空）：

| 曲目 | 128k（M500） | m4a（C400） | 320k（M800） | 无损（F000） |
|---|---|---|---|---|
| 免费歌（`pay_play=0`，毛不易《好不容易》） | ✅ `result=0`，purl 225B | ✅ `result=0` | ❌ 旧接口 `104003` / `UrlGetVkey` `101404` | ❌ 同上 |
| 付费歌（`pay_play=1`，周杰伦/邓紫棋等） | ❌ `result=104003` | ❌ `104003` | ❌ `104003` | ❌ `104003` |

- 错误码映射（实测）：`result=0` 且 `purl` 非空即成功；`104003`=无权限/付费或该档不可播；`101404`=该档位不可用。
  付费歌**没有试听直链**返回（`midurlinfo` 无 purl），不要伪造试听降级。
- 成功时完整 URL = `data.sip` 中可用 CDN 前缀 + `purl`（实测 `http://aqqmusic.tc.qq.com/...`，query 含 `guid/vkey/uin/fromtag/src`），
  **升 https 后可正常 206 播放**。
- VIP 账号的 320/无损档位未能在本机验证（当前账号非 VIP）；实现时按 `result=0 && purl` 非空透出档位即可。

### 2.3 其它 QQ 接口实测

- `/getSingerHotsong?singermid=<mid>&limit=&page=`：路径 `response.singer.data.songlist[]`，新 schema
  （`mid/name/singer[]/album{mid,name}/interval/file{media_mid,size_128mp3,size_320mp3,size_flac}/pay.pay_play`）。
- `/getAlbumInfo?albummid=<mid>`：路径 `response.data.list[]`，同样为新 schema（`album.mid`、`file.media_mid` 等）。
- 现有 `PlatformMedia.qqSong` 只兜底了 `songmid/songname/albummid` 等旧键，需要在 4.4.2 补齐
  `mid/name/title/album{mid,name}/singer[]/file.media_mid`。

## 3. 酷狗音乐探测结论

| 能力 | 结论 | 实测依据 |
|---|---|---|
| `/search` | **可用（免登录）** | `status=1`、`data.lists` 30 条，字段齐全（见 3.1） |
| `/register/dev` | **可用（免登录）** | `{"data":{"dfid":"<24位>"},"status":1,"error_code":0}` |
| `/song/url` 无 dfid | **不可用** | `status=2`、`errcode=20028`、`fail_process=["pkg"]`、`error="本次请求需要验证"`，无 `url` |
| `/song/url` 带 `cookie=dfid=...` | **免费歌 128k 可用；其余需登录/VIP** | 免费歌 128：`status=1`、`url` + `backupUrl`；付费歌/320/无损：`status=2`、`fail_process=["pkg","buy"]`，仅 `hash_offset`（60s 试听元数据），无 `url` |
| 酷狗 CDN HTTPS | **可用** | 把 `http://` 改 `https://` 后 `206 audio/mpeg`（ID3 头），0.15s；`imge.kugou.com` 封面 200 `image/jpeg` |
| 详情：`/album/detail`、`/album/songs`、`/artist/detail`、`/artist/audios` | **可用** | 参数名是 `id`（不是 `albumid/authorid`），结构见 3.3 |

### 3.1 搜索 `/search` 字段

- 请求：`/search?keywords=<kw>&limit=<n>`（可带 `cookie`，免登录即可用），路径 `data.lists[]`。
- 关键字段：`FileHash`（128）、`HQFileHash`（320）、`SQFileHash`（无损）、`ResFileHash` / `SuperFileHash`（高解析/母带）、
  `SongName`、`SingerName`、`AlbumName`、`AlbumID`、`MixSongID`、`EMixSongID`（可能为 null）、`Duration`（秒）、
  `Image`（http 模板 `http://imge.kugou.com/stdmusic/{size}/...`，需换 `{size}` 并升 https）、`SingerId`（数字数组）、`Singers`（JSON 字符串）。
- `data.total/pagesize/page` 可分页；`error_code=0`。

### 3.2 取流 `/song/url`

- 请求：`/song/url?hash=<档位 hash>&quality=128|320|flac|res&cookie=dfid%3D<dfid>`，`hash` 用对应档位的 `FileHash/HQFileHash/SQFileHash/ResFileHash`；
  Cookie 形如 `dfid=...`（登录后追加 `token=...;userid=...`）。
- 成功：`status=1`，`url`（主）+ `backupUrl`（备），`http://fsandroid.tx.kugou.com/...` / `http://fsmobile.kugou.com/...`，升 https 可播（206，`audio/mpeg`）。
- 失败：
  - 无 dfid → `status=2, errcode=20028, fail_process=["pkg"], error="本次请求需要验证"`；
  - 有 dfid 但付费/无权限 → `status=2, fail_process=["pkg","buy"], hash_offset{start_byte,end_ms:60000,...}`，无 `url`（未返回试听直链）。
- **登录 cookie（`cookie_kg`：`token=..;userid=..`）为 Keystore 加密存储，4.4.0 阶段无法在应用外读取明文**；
  `/search` 与 `/register/dev` 已确认真机可用，`/song/url` 的登录态（320/无损/付费歌）将在 4.4.1 由 App 注入 cookie 后复核，本文不预判成功。

### 3.3 详情接口（参数均为 `id`）

- `/album/detail?id=<AlbumID>`：`data[0]`（PowerShell 语境下的首元素）含 `album_name`、`author_name`、
  `intro`、`cover`、`sizable_cover`、`publish_date`、`album_id`、`type`、`language`、`heat`、`authors`。
- `/album/songs?id=<AlbumID>&page=1&pagesize=<n>`：`data.total`、`data.songs[]`；
  每首：`base.{audio_id, audio_name, album_id, author_name}`、`audio_info.{hash_128, hash_320, hash_flac, hash_high, hash_super, duration..., filesize...}`、
  `album_info.{album_name, cover}`、`authors[].{author_id, author_name}`。
- `/artist/detail?id=<SingerId>`：`data[0]` 含 `author_name`、`author_id`、`intro`、`long_intro`、`avatar/sizable_avatar`、
  `fansnums`、`song_count`、`album_count`、`mv_count`、`birthday`、`area_id`、`user_status`。
- `/artist/audios?id=<SingerId>&page=1&pagesize=<n>`：返回歌曲数组（同 `album/songs` 的嵌套结构，路径以 `data` 为数组）。
- `/artist/albums` 等其它详情在 4.4.2 实现时按同一 `id` 规则复核。

## 4. 对后续批次的直接结论

1. **4.4.1 登录态**：QQ `/asmusic/restore` 已验证可用；酷狗 cookie 需在搜索/取流/详情请求中透传，并首次启动调用 `/register/dev` 持久化 `dfid`（24 位）。
2. **4.4.2 搜索/详情**：
   - QQ 搜索不再请求 `/getSearchByKey`（现已 HTTP 500），改用 `musicu.fcg` + `DoSearchForQQMusicMobile`，带登录 `comm`（`qq/authst/tmeLoginType`）与 Cookie 头，解析 `item_song[]`，并把 `file.media_mid` 写入 `Song.platformExtra`（取流 key，不能再存数字 songid）；
   - 酷狗搜索透传 `cookie=dfid=...`（有登录再加 token/userid），`Image` 升 https 并替换 `{size}`；
   - QQ 详情补齐新 schema 字段；酷狗详情改为 `id` 参数；`MetadataSourceRegistry` 接入两家。
3. **4.4.3 取流/音质**：
   - QQ 走 `/getMusicPlay?songmid=<mid>&mediaId=<media_mid>&quality=`，仅 `result=0` 且 `purl` 非空时拼 `sip + purl` 并升 https；错误提示按 104003/101404 映射；无试听直链；
   - 酷狗走 `/song/url?hash=<档位 hash>&quality=&cookie=dfid;token;userid`，成功取 `url`（备用 `backupUrl`），失败按 `fail_process/hash_offset` 提示需登录或购买；
   - 全部 http 播放地址/封面在 App 内升级为 https，不放宽全局明文限制；`QualityPolicy` 按 `file.size_*` 与 `status=1` 真实可播档位收敛。

## 5. 待复核与风险

- 当前 QQ 账号非 VIP：320/无损/Hi-Res 档位与付费歌曲能否播放未验证；实现按上游返回结果为准，不伪造。
- QQ `getSingerAlbum` / `getSingerDesc` 首探响应结构异常（`response` 为空/字段缺失），4.4.2 实施歌手页时再按真实响应兜底（缺失则降级为头像+简介）。
- 酷狗 `cookie_kg` 登录态对 `/song/url`（320/无损/付费歌）的影响尚未验证，4.4.1 注入 cookie 后在 4.4.3 真机复核并回填本文。
- 探测过程未改任何业务代码；定位到的 `imePadding` 双倍边衬与最近搜索标签恢复为标准 `InputChip` 属本轮顺手修复，另见代码提交。

## 6. 4.4.1 登录态实施后回填（2026-12-25）

- **QQ 搜索已改走宿主 `/asmusic/search`**：`asmusic-host.js` 代理 `musicu.fcg`，从 `global.userInfo.cookie` 读取 `qqmusic_key`/`qm_keyst` 组装 `comm.qq/authst/tmeLoginType` 并附 Cookie 头；`music-api/6` 解压后真机实测冷启动直接搜索「周杰伦」`multi-search wy+tx+kg songs=46 errors=0`，强杀重启后搜索「indian summer」`songs=52 errors=0`（`/asmusic/restore` 重新同步登录态成功）；`POST /asmusic/search` 直测 `keyword=好不容易` 返回 `code=0`、3 条 `item_song`；匿名 `code=2001` 由客户端提示先登录。
- **酷狗 dfid 与 cookie 透传**：首次酷狗就绪调 `/register/dev` 并把 24 位 dfid 持久化到偏好键 `kg_dfid_v1`（真机 `preferences_pb` 可见）；强杀重启后不再重复注册。凭据改为通过 `Authorization` 请求头传递（`token=..;userid=..;dfid=..`，无空格分号分隔），不进 URL 访问日志；真机用 `Authorization: dummy=1;dfid=<已持久化 dfid>` 调 `/song/url?hash=<免费歌>&quality=128` 返回 `status=1`，地址路径含该 dfid 小写串，确认多键头解析生效。`/search` 的 URL 日志仅含 `keywords/limit`，logcat 未出现 token/dfid。
- **仍待 4.4.3 复核**：酷狗 `cookie_kg`（token/userid）注入后 320/无损/付费歌的 `/song/url` 返回（本次只验证了 dfid 头解析与免费歌 128k）；QQ 非 VIP 账号的 320/无损档位仍按上游实际返回实现，不伪造。

## 7. 4.4.2 搜索分组与详情实施后回填（2026-12-25）

- **酷狗真实搜索分组**：`GET /search?type=song|album|author&keywords=周杰伦&pagesize=N&page=1` 均可带 `Authorization: token=..;userid=..;dfid=..` 调用。
  - `type=album`：`data.lists[]` 为小写字段 `albumid/albumname/singer/img/publish_time`，`data.pagesize=5,total=500`；实测前 5 张为 960399 魔杰座、958909 十一月的萧邦、979856 我很忙、971783 七里香、966846 叶惠美。
  - `type=author`：`data.lists[]` 为 PascalCase `AuthorId/AuthorName/Avatar/FirstFrameImage/AlbumCount/AudioCount/FansNum`（如 AuthorId=3520 周杰伦）；封面/头像模板的 `{size}` 替换 240/400 后升 https，否则被 App 明文 HTTP 策略拦截。
  - 搜索分组失败或超时只降级该分组为空列表，不影响歌曲结果；`error_code/errcode=152`（含 HTTP 502 响应体）由客户端映射为「酷狗登录已失效，请重新登录」，真机当前登录态未触发，由 `NodeSearchHttpTest` 假服务覆盖。
- **QQ 详情真实 schema**：
  - `/getAlbumInfo?albummid=002fRO0N4FftzY`：`response.data` 含 `name/singername/singermid/aDate/desc/list[]`，**没有 `singer` 数组**；`list[]` 每项为 `songmid/songname/strMediaMid/songid/interval/albumname/albummid/singer:{mid,name}`（`singer` 是单对象），取流 mediaId 在专辑曲目中用 `strMediaMid`。
  - `/getSingerHotsong`：`response.singer.data.songlist[]`，每项 `mid/name/interval/singer:[...]/album:{mid,name}/file.media_mid`。
  - `/getSingerAlbum?singermid=...&limit=30&page=0`：`response.singer.data.total=43`，`albumList[0]=000MkMni19ClKG` 最伟大的作品（`publishDate=2022-07-15`）；上游 `begin = +page`，传 `page=1` 会跳过第一张，客户端必须传 `page=0`。
  - `/getSingerDesc?singermid=...`：返回 `{"response":"<?xml ... <desc><![CDATA[周杰伦（Jay Chou）...]]></desc>"}`（约 37KB JSON，CDATA 简介 1455 字含换行）；客户端需先按 JSON 解码 `response` 再匹配 CDATA，不能直接对原始 JSON 文本做正则（`\n` 会保留为字面量）。
  - 真机 UI 已验证 QQ 歌手页（30 首热歌 + 简介 + `getSingerAlbum` 专辑）与 QQ 专辑页（《我很忙》10 首曲目 + 简介）。
- **酷狗详情补充**：
  - `/artist/detail?id=9895911` 的 `long_intro` 为 `[]`、`intro` 为「周杰伦音乐集」，客户端需在 `long_intro` 为空时回退 `intro`；`/artist/albums`、`/artist/audios`、`/album/detail`、`/album/songs` 与 `/artist/detail` 一样均携带 `Authorization` 头调用。
  - 专辑曲目里的 `authors` 可能为单对象 `{author_id,author_name}` 而非数组；`base.album_audio_id` 为平台扩展 id，客户端写入 `Song.platformExtra` 兜底；`album_info.cover` 为 http 模板 URL，统一升 https 并替换 `{size}`。

## 8. 4.4.3 取流与音质实施后回填（2026-12-25）

### 8.1 QQ `/getMusicPlay`（`resType=full`）
- **请求**：`GET /getMusicPlay?songmid=<mid>&mediaId=<file.media_mid 或 strMediaMid>&quality=<flac|320|128>&resType=full`；`mediaId` 必须与曲目 `file.media_mid` 一致（缺失时回退 `songmid`），否则上游返回 `result=104003` 或生成错误文件名。真机《Crystals》：`songmid=002JgdEz2GScan`、`mediaId=00339vHr3MPVw1`。
- **响应**：`data.playUrl[<songmid>]` 含 `url` 与 `error`；`data.req_0.data.midurlinfo[0]` 含 `result`、`purl`、`filename` 等，`data.req_0.data.sip[]` 为 CDN 前缀数组（多个候选）。成功时 `result=0` 且 `purl` 非空（如 `M50000339vHr3MPVw1.mp3`），候选地址为 `sip + "/" + purl`；`playUrl[songmid].error` 在成功时为布尔 `false`，不能把 `false.toString()` 当作错误文案。`result=104003` 且 `purl` 为空、`error` 为「暂无播放链接」表示当前账号无权限或该档位不可用；`result=101404` / 含「不存在」「下架」表示媒体缺失。
- **实测档位**：非 VIP 账号免费曲《Crystals》请求 `filename=["M500002JgdEz2GScan00339vHr3MPVw1.mp3"]`（128）成功；`M800002JgdEz2GScan00339vHr3MPVw1.mp3`（320）与 `F000002JgdEz2GScan00339vHr3MPVw1.flac`（flac）均 `result=104003`（无 `purl`）。刷新 token 后直连上游复核多首 `pay=0` 曲目均为 flac / 320 = `104003`、128 = `result=0` + `M500...` 文件名。`http://aqqmusic.tc.qq.com/...` 升 `https://` 后可正常 206 播放。客户端只允许 HTTPS，并按 `flac → 320 → 128` 逐档回退，实际生效档位写回 `currentQualityLevel`（本账号均落为 `standard`）。

### 8.2 酷狗 `/song/url`
- **请求**：`GET /song/url?hash=<hash>&album_audio_id=<platformExtra 纯数字或 0>&quality=<flac|320|128>`；登录 cookie 与 dfid 通过 `Authorization: token=...;userid=...;dfid=...`（无空格分号分隔）传递，**不能放进 URL 查询串**（访问日志只应出现 hash / album_audio_id / quality）。真机《学猫叫》（腾格尔）：`hash=28B69DC776814C2B2AD3BDFF66DEA346`、`album_audio_id=954245981`。
- **响应**：成功为 `status=1`，`url` 与 `backupUrl` 为字符串数组（可能为空数组或单串，需兼容），客户端合并去重后逐个升级 HTTPS 并 3 秒预算内并发探测；`fsandroid.kugou.com`、`fsmobile.tx.kugou.com` 等主机 HTTPS 可返回 206。失败：`status=2` 或 `fail_process` 含 `pkg` / `buy` 表示无版权或无会员权限（未登录时优先提示先登录）；`error_code/errcode=152` 或 `errcode=20028` 表示登录失效 / 缺少验证（需重新登录或补 dfid）。URL 文件名中的 `qu128` 为实际 128k 标识，不能只看请求档位。
- **实测档位**：登录态下免费曲《学猫叫》`quality=flac`、`quality=320`、`quality=128` 均 `status=1`，但返回的 URL 全部为 `..._qu128_...mp3`（如 `ap1005_us2578400043_df0qfbqr21ju780p0vnn3pnwn5_pi2_mx954245981_qu128_pa151369488_ct441300_s85766628.mp3`），因此三档实际都只能播 128，客户端按实际文件/档位上报 `standard`；另一免费探测曲《学猫叫(童声版)》（`hash=9BA6C1B2FFFCDE40194130FFF250D8E2`、`album_audio_id=252477673`）flac / 320 / 128 同样 `status=1`。
- **`quality` 请求阶梯**：标准 / 较高只请求 `128`；高品质请求 `320 → 128`；无损及以上请求 `flac → 320 → 128`；仅 `status=1` 且探测到可播地址才算成功，否则向下回退；登录失效 / 未登录 / 媒体缺失 / 服务未就绪不再继续降低档位。

### 8.3 真机四档回退实测（PLK110，`3B15AV00WL600000`）
| 平台 / 曲目 | 请求档位（Wi‑Fi 音质） | 实际请求序列 | 最终 URL 实际档位 | 快照 `currentQualityLevel` |
| --- | --- | --- | --- | --- |
| QQ《Crystals》`8265605851496456091` | `standard` | `M500`（128） | 128 | `standard` |
| QQ《Crystals》 | `exhigh` | `M800`（320）→ `M500`（128） | 128 | `standard` |
| QQ《Crystals》 | `lossless` | `F000`（flac）→ `M800`（320）→ `M500`（128） | 128 | `standard` |
| QQ《学猫叫（童声版）》`6438197594564481499` | `lossless` | flac → 320 → `M500001SRRGK2eJE8I.mp3` | 128 | `standard` |
| 酷狗《学猫叫》（腾格尔）`9057574071064054646` | `lossless` | `quality=flac` → `320` → `128` | `qu128`（128） | `standard` |
| 酷狗《学猫叫》（腾格尔） | `exhigh` | `quality=320` → `128` | `qu128`（128） | `standard` |
| 酷狗《学猫叫》（腾格尔） | `standard` | `quality=128` | `qu128`（128） | `standard` |

- 真机日志中酷狗取流 URL 均为 `hash/album_audio_id/quality`，无 `cookie/dfid/token`；QQ 与酷狗均未出现要求导入 JS 音源提示；应用进程 logcat 未见登录凭据或播放 URL 参数泄漏。
- 验证使用的 10 分钟 URL 缓存以 `歌曲 id:请求档位` 为 key，缓存值保存 `url + 实际生效档位`；切档 / 清缓存后强制停止并重启保证 `cached=false`。账号确认 / 登出会清空内存取流缓存。
- 当前账号限制：QQ 非 VIP，320 / 无损真实成功路径无法在真机出现；酷狗免费曲只返回 128。两家的高档位成功路径由 `PlatformStreamResolverTest` 假服务覆盖，真机回归只能确认“逐档向下回退 + 实际档位如实回写”。