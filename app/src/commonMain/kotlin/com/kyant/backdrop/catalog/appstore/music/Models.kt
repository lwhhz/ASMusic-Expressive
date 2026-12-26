package com.kyant.backdrop.catalog.appstore.music

import androidx.compose.runtime.Immutable

enum class PlaylistKind { Daily, PrivateFm, Exclusive, Liked, Custom, NewRelease }

/** Playback order of the up-next queue. */
enum class PlayMode {
    /** 顺序播放：播完整个列表后停止。 */
    Sequential,

    /** 循环播放：列表播完后从头再来。 */
    LoopAll,

    /** 单曲循环。 */
    RepeatOne,

    /** 随机顺序：只在当前列表内随机。 */
    Shuffle,

    ;

    fun next(): PlayMode = entries[(ordinal + 1) % entries.size]

    val label: String
        get() =
            when (this) {
                Sequential -> "顺序播放"
                LoopAll -> "循环播放"
                RepeatOne -> "单曲循环"
                Shuffle -> "随机播放"
            }
}

@Immutable
data class Song(
    val id: Long,
    val name: String,
    val artist: String,
    val album: String = "",
    val albumId: Long = 0L,
    val durationMs: Long = 210_000L,
    val coverUrl: String? = null,
    val trackNo: Int = 1,
    val genre: String = "流行",
    val commentCount: Int = 0,
    val favoriteCount: Int = 0,
    val bitrateKbps: Int = 320,
    val sizeBytes: Long = 0L,
    /** 来源平台；历史数据与网易云数据默认 Netease。 */
    val platform: MusicPlatform = MusicPlatform.Netease,
    /** 平台内真实 ID（QQ songmid / 酷狗 hash）；网易云可留空并回退 id.toString()。 */
    val sourceId: String = "",
    /** 聚合去重后命中的全部来源平台；空表示与 platform 相同。 */
    val tags: List<MusicPlatform> = emptyList(),
    /** P4：是否已下载到本地（P5 接入真实下载后写入）。 */
    val downloaded: Boolean = false,
    /** 平台私有附加 id（QQ songid / 酷狗 MixSongID），用于评论等接口。 */
    val platformExtra: String = "",
    /** 所属专辑的平台标识（QQ albummid / 酷狗 AlbumID）；网易云留空，回退 albumId。 */
    val albumSourceId: String = "",
    /** 所属艺人的平台标识（QQ singer.mid / 酷狗 SingerId）；网易云留空，回退 artistId。 */
    val artistSourceId: String = "",
    /** 同一首歌在各平台的变体（详情页可切换展示）；首个通常是自己。 */
    val variants: List<Song> = emptyList(),
    /** Netease artist id of the first artist; 0 when unknown. */
    val artistId: Long = 0L,
    /** All credited artists, in Netease order. */
    val artists: List<ArtistBrief> = emptyList(),
    /** 本地扫描歌曲所在存储卷与相对目录（展示用，保留大小写）。 */
    val localVolumeId: String = "",
    val localVolumeLabel: String = "",
    val localFolder: String = "",
    /** 本地文件内嵌标签扩展字段；在线歌曲保持默认空值。 */
    val albumArtist: String = "",
    val trackTotal: Int = 0,
    val discNo: Int = 0,
    val discTotal: Int = 0,
    val year: Int = 0,
    val composer: String = "",
    val lyricist: String = "",
    val localComment: String = "",
    val isrc: String = "",
    val bpm: Int = 0,
    /** 本地文件大小 + 修改时间，用于标签快照与封面缓存失效。 */
    val localFileModifiedMs: Long = 0L,
    val localTagSource: String = "",
    val hasEmbeddedArtwork: Boolean = false,
    val hasEmbeddedLyrics: Boolean = false,
) {
    val durationText: String
        get() {
            val total = durationMs / 1000
            val m = total / 60
            val s = total % 60
            return "$m:${if (s < 10) "0" else ""}$s"
        }
}

@Immutable
data class Playlist(
    val id: Long,
    val name: String,
    val subtitle: String,
    val coverUrl: String? = null,
    val songCount: Int = 0,
    val kind: PlaylistKind = PlaylistKind.Custom,
    val songs: List<Song> = emptyList(),
    /** 网易云个人歌单：当前登录账号是否为创建者。 */
    val owned: Boolean = false,
    /** 网易云歌单：当前登录账号是否已收藏（订阅）该歌单。 */
    val subscribed: Boolean = false,
)

@Immutable
data class ArtistBrief(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    /** 来源平台（M8/T18）：搜索页的艺人分组要能按平台跳转与打标。 */
    val platform: MusicPlatform = MusicPlatform.Netease,
    /** 平台侧标识（QQ singer.mid / 酷狗 SingerId）；网易云用 id。 */
    val sourceId: String = "",
)

@Immutable
data class AlbumBrief(
    val id: Long,
    val name: String,
    val artist: String,
    val coverUrl: String? = null,
    /** 来源平台（M8/T18）。 */
    val platform: MusicPlatform = MusicPlatform.Netease,
    /** 平台侧专辑标识（QQ albummid / 酷狗 AlbumID）。 */
    val sourceId: String = "",
)

enum class MusicLoadErrorKind { Network, LoginRequired, RiskControl, Unknown }

@Immutable
data class MusicLoadError(
    val kind: MusicLoadErrorKind,
    val message: String,
)

data class MusicLoadResult<out T>(
    val value: T,
    val error: MusicLoadError? = null,
)

@Immutable
data class SearchPlatformError(
    val platform: MusicPlatform,
    val message: String,
)

@Immutable
data class SearchResults(
    val songs: List<Song> = emptyList(),
    val artists: List<ArtistBrief> = emptyList(),
    val albums: List<AlbumBrief> = emptyList(),
    /** Per-platform failures for aggregated search; never persisted in the result cache. */
    val platformErrors: List<SearchPlatformError> = emptyList(),
) {
    val isEmpty: Boolean get() = songs.isEmpty() && artists.isEmpty() && albums.isEmpty()
}

/** One karaoke word: when it lights up and for how long. */
@Immutable
data class LyricWord(
    val timeMs: Long,
    val durationMs: Long,
    val text: String,
)

@Immutable
data class LyricLine(
    val timeMs: Long,
    val text: String,
    /** Machine translation supplied by Netease (tlyric), when available. */
    val translation: String? = null,
    /** Word-by-word timings from the karaoke lyric (yrc). */
    val words: List<LyricWord> = emptyList(),
)

@Immutable
data class ArtistInfo(
    val id: Long,
    val avatarUrl: String?,
    val brief: String,
    val desc: String,
)

/**
 * Word timings for rendering a progressive highlight. Real yrc timings are used when
 * available; otherwise the line is split into characters (CJK) / words (latin) and the
 * duration is distributed evenly, so the AMLL-style sweep still works for line-only
 * lyrics (most of the JP catalogue has no yrc at all).
 */
fun LyricLine.timedWords(
    nextStartMs: Long,
    allowSynth: Boolean = true,
): List<LyricWord> {
    if (words.isNotEmpty()) return words
    if (!allowSynth) return emptyList()
    val span = (nextStartMs - timeMs).coerceAtLeast(600L)
    val usable = (span * 0.88f).toLong().coerceAtLeast(400L)
    val segments = mutableListOf<String>()
    var latin = StringBuilder()
    for (ch in text) {
        if (ch.code in 0x4E00..0x9FFF || ch.code in 0x3040..0x30FF || ch.code in 0xAC00..0xD7AF) {
            if (latin.isNotEmpty()) {
                segments += latin.toString()
                latin = StringBuilder()
            }
            segments += ch.toString()
        } else if (ch.isWhitespace()) {
            if (latin.isEmpty()) {
                segments += " "
            } else {
                latin.append(ch)
            }
        } else {
            latin.append(ch)
        }
    }
    if (latin.isNotEmpty()) segments += latin.toString()
    if (segments.isEmpty()) return listOf(LyricWord(timeMs, usable, text))
    val totalChars = segments.sumOf { it.length }.coerceAtLeast(1)
    var cursor = timeMs
    return segments.map { seg ->
        val dur = (usable.toDouble() * seg.length / totalChars).toLong().coerceAtLeast(40L)
        val word = LyricWord(cursor, dur, seg)
        cursor += dur
        word
    }
}

@Immutable
data class CommentItem(
    val id: Long,
    val user: String,
    val avatarUrl: String? = null,
    val content: String,
    val liked: Int = 0,
    val time: String = "",
    /** Epoch millis from Netease; 0 for local fixtures. Used by “按时间” sorting. */
    val timeMs: Long = 0L,
    val userId: Long = 0L,
    val likedByMe: Boolean = false,
    val replyCount: Int = 0,
    val replyToUser: String? = null,
    val replyToContent: String? = null,
)

/** One page of song comments returned by the direct client. */
data class CommentPage(
    val total: Int = 0,
    val comments: List<CommentItem> = emptyList(),
    val hotComments: List<CommentItem> = emptyList(),
)

/** Result of posting or deleting a comment. */
data class CommentActionResult(
    val ok: Boolean = false,
    val comment: CommentItem? = null,
    val message: String? = null,
)

/** Order of the all-comments sheet. */
enum class CommentSort(
    val label: String,
) {
    Likes("最热"),
    Time("最新"),
}

/** Netease playable qualities, ordered from lowest to highest. */
enum class AudioQuality(
    val level: String,
    val label: String,
    val shortLabel: String,
    val rank: Int,
) {
    Standard("standard", "标准", "128K", 1),
    Higher("higher", "较高", "192K", 2),
    Exhigh("exhigh", "极高", "320K", 3),
    Lossless("lossless", "无损", "SQ", 4),
    Hires("hires", "Hi-Res", "HR", 5),
    Jyeffect("jyeffect", "高清环绕声", "JE", 6),
    Sky("sky", "沉浸环绕声", "Sky", 7),
    Jymaster("jymaster", "超清母带", "JM", 8),
    ;

    companion object {
        fun from(level: String?): AudioQuality = entries.firstOrNull { it.level == level } ?: Exhigh
    }
}

/** One quality actually offered for a song, with account permission. */
@Immutable
data class SongStream(
    val url: String,
    /** Level actually returned by Netease (may be lower than requested). */
    val level: String = "",
    val bitrate: Int = 0,
)

@Immutable
data class SongQuality(
    val quality: AudioQuality,
    val bitrate: Int = 0,
    val sizeBytes: Long = 0L,
    val playable: Boolean = true,
) {
    val level: String get() = quality.level
    val label: String get() = quality.label
    val shortLabel: String get() = quality.shortLabel
    val rank: Int get() = quality.rank
}

/** Netease-side social stats of a song: 红心 (like) count and comment count. */
@Immutable
data class SongSocial(
    val likeCount: Int = -1,
    val commentCount: Int = -1,
) {
    val hasLike: Boolean get() = likeCount >= 0
    val hasComments: Boolean get() = commentCount >= 0
}

@Immutable
data class UserProfile(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String? = null,
    val vip: Boolean = false,
)

@Immutable
data class SongStat(
    val name: String,
    val artist: String,
    val plays: Int,
)

@Immutable
data class ArtistStat(
    val name: String,
    val plays: Int,
)

@Immutable
data class PlayStats(
    val totalPlays: Int,
    val todayMinutes: Int,
    val weekMinutes: Int,
    val streakDays: Int,
    val topSongs: List<SongStat>,
    val topArtists: List<ArtistStat>,
    val hourly: List<Int>,
    /** true = numbers come from this app's own play log, false = merged with the Netease account. */
    val local: Boolean = false,
    /** Optional caption explaining where the numbers come from. */
    val note: String = "",
)

/** What is currently stored on disk. Sizes are bytes. */
@Immutable
data class CacheInfo(
    val dataBytes: Long = 0L,
    val imageBytes: Long = 0L,
    val songCount: Int = 0,
    val recentCount: Int = 0,
    val audioBytes: Long = 0L,
) {
    val totalBytes: Long get() = dataBytes + imageBytes + audioBytes
}

enum class CacheScope { All, Data, Images, Audio }

@Immutable
data class ScriptInfo(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val enabled: Boolean,
    val catalogId: String = "",
    val sourceUrl: String = "",
)

@Immutable
data class SongStorageInfo(
    val cachedBytes: Long = 0L,
    val downloadedBytes: Long = 0L,
    val downloaded: Boolean = false,
)

@Immutable
data class QrStatus(
    val code: Int,
    val message: String,
    val cookie: String?,
) {
    val isSuccess: Boolean get() = code == 803 && !cookie.isNullOrBlank()
    val isExpired: Boolean get() = code == 800
}

/** 二维码登录的统一状态；各平台自己的状态码在 channel 内映射到这里。 */
enum class QrState {
    /** 等待扫码。 */
    Waiting,

    /** 已扫码，等待手机端确认。 */
    Scanned,

    /** 已确认，凭据可用。 */
    Confirmed,

    /** 二维码过期，需要重新获取。 */
    Expired,

    /** 网络或本地服务异常。 */
    Failed,
}

/** 一次轮询的结果。 */
@Immutable
data class QrLoginStatus(
    val state: QrState,
    val message: String,
    /** [QrState.Confirmed] 时的平台凭据（cookie / token）；其余状态为 null。 */
    val credential: String? = null,
    val nickname: String? = null,
    val avatarUrl: String? = null,
    val userId: String = "",
)

fun formatCount(n: Int): String =
    when {
        n >= 100_000_000 -> "${n / 100_000_000}亿"
        n >= 10_000 -> "${n / 10_000}万"
        n >= 1000 -> "${n / 1000}k"
        else -> n.toString()
    }

/** 音乐来源平台。id 与 LX Music 脚本协议里的 source 字段一致（wy / tx / kg）。 */
enum class MusicPlatform(
    val id: String,
    val label: String,
    val shortLabel: String,
    /** 平台主题色（ARGB），用于来源 tag。 */
    val argb: Long,
) {
    Netease("wy", "网易云音乐", "网易云", 0xFFC62F2F),
    QQMusic("tx", "QQ 音乐", "QQ", 0xFF31C27C),
    Kugou("kg", "酷狗音乐", "酷狗", 0xFF2BB8FF),

    /** 本地歌曲/本地歌单（P3）：不是网络平台，不参与登录、搜索与在线解析。 */
    Local("local", "本地", "本地", 0xFF8E8E93),
    ;

    companion object {
        /** 未知或缺省返回 null，由调用方决定默认平台。 */
        fun fromId(id: String?): MusicPlatform? = entries.firstOrNull { it.id == id }

        /** 需要登录/联网的平台；本地平台不参与登录、聚合搜索与在线解析。 */
        val remote: List<MusicPlatform> get() = entries.filter { it != Local }
    }

    /** 是否是联网平台（本地为 false）。 */
    val isRemote: Boolean get() = this != Local
}

/** 头像来源（M5/T7）：默认占位 / 某个平台的头像 / 本地图片。 */
sealed interface AvatarSource {
    data object Default : AvatarSource

    data class Platform(
        val platform: MusicPlatform,
    ) : AvatarSource

    data class Local(
        val path: String,
    ) : AvatarSource

    /** 持久化短标识：default / platform:<id> / local:<path>。 */
    fun encode(): String =
        when (this) {
            Default -> "default"
            is Platform -> "platform:" + platform.id
            is Local -> "local:" + path
        }

    companion object {
        fun decode(raw: String?): AvatarSource {
            if (raw.isNullOrBlank()) return Default
            if (raw.startsWith("platform:")) {
                val platform = MusicPlatform.fromId(raw.removePrefix("platform:"))
                return if (platform != null) Platform(platform) else Default
            }
            if (raw.startsWith("local:")) {
                val path = raw.removePrefix("local:")
                return if (path.isNotBlank()) Local(path) else Default
            }
            return Default
        }
    }
}

/** 某个合成 id 对应的平台与平台内 ID；只用于「认出这不是网易云的 id」。 */
@Immutable
data class PlatformRef(
    val platform: MusicPlatform,
    val sourceId: String,
)

/**
 * 单个平台的账号状态。
 *
 * [cookieHint] 之类敏感信息不进这里：cookie 仍由各平台单独持久化，
 * 这个类只服务 UI 展示与「是否已登录 / 是否参与聚合搜索」。
 */
@Immutable
data class PlatformAccount(
    val platform: MusicPlatform,
    val loggedIn: Boolean = false,
    val userId: String = "",
    val nickname: String? = null,
    val avatarUrl: String? = null,
    val vip: Boolean = false,
    val lastLoginAt: Long = 0L,
    /** 是否参与聚合搜索；默认已登录即参与。 */
    val participateInSearch: Boolean = true,
)

/**
 * 由平台 + 平台内 ID 生成稳定的合成 Long 主键（FNV-1a 64）。
 *
 * Song.id 被缓存键、播放队列、最近播放、脚本解析整条链路当作 Long 使用，而 QQ 的
 * songmid 与酷狗的 hash 都是字符串。与其把整条链路改成 String，这里把「平台:源ID」
 * 折叠成 64 位整数：同一 (平台, 源ID) 每次启动都得到同一个值。结果屏蔽为正数，
 * 真正的防撞靠平台前缀。
 */
fun syntheticSongId(
    platform: MusicPlatform,
    sourceId: String,
): Long {
    val text = platform.id + ":" + sourceId
    var hash = 0xCBF29CE484222325uL.toLong()
    for (ch in text) {
        hash = hash xor ch.code.toLong()
        hash *= 0x100000001B3uL.toLong()
    }
    return hash and Long.MAX_VALUE
}

/** 展示用来源集合：未做跨平台合并时回退到自身平台。 */
val Song.displayTags: List<MusicPlatform>
    get() = tags.ifEmpty { listOf(platform) }

/** 平台内唯一键；QQ 与酷狗的同名 id 不会互撞。 */
val Song.platformKey: String
    get() = platform.id + ":" + sourceId.ifBlank { id.toString() }

fun formatBytes(bytes: Long): String =
    when {
        bytes >= 1_073_741_824L -> {
            val v = bytes * 100 / 1_073_741_824L
            "${v / 100}.${(v % 100).toString().padStart(2, '0')} GB"
        }

        bytes >= 1_048_576L -> {
            val v = bytes * 10 / 1_048_576L
            "${v / 10}.${v % 10} MB"
        }

        bytes >= 1024L -> {
            "${bytes / 1024L} KB"
        }

        else -> {
            "$bytes B"
        }
    }

/** 收藏抽屉里的一行（P1）：我喜欢 / 网易云歌单 / 本地歌单。 */
@Immutable
data class CollectRow(
    val kind: CollectKind,
    /** 网易云歌单 id（Liked 时为歌曲 id）。 */
    val id: Long = 0L,
    /** 本地歌单 id。 */
    val localId: String = "",
    val name: String,
    val coverUrl: String? = null,
    /** 当前歌曲是否已在该歌单/我喜欢里。 */
    val contains: Boolean = false,
    /** 是否可点（可加入）。 */
    val enabled: Boolean = false,
    /** 不可点时的说明文案。 */
    val note: String = "",
)

/** 收藏抽屉的行类型。 */
enum class CollectKind { Liked, Netease, Local }

/** 收藏操作结果。 */
enum class CollectOutcome { Added, Removed, AlreadyThere, Unsupported, Failed }

/** 本地歌单的来源标识；旧数据没有该字段时按 [MANUAL] 处理。 */
object LocalPlaylistOrigin {
    /** 用户手动新建（P3 起的默认来源）。 */
    const val MANUAL = "manual"

    /** 从设备文件夹创建，元数据里可保存文件夹 URI / 路径。 */
    const val FOLDER = "folder"

    /** 从链接或文件导入，元数据里可保存导入来源。 */
    const val IMPORTED = "imported"
}

/** 本地歌单（P3）：不同步任何平台，可收纳任意平台的歌曲。 */
@Immutable
data class LocalPlaylist(
    val id: String,
    val name: String,
    val coverUrl: String? = null,
    val songs: List<Song> = emptyList(),
    val createdAt: Long = 0L,
    /** 在「我的 › 本地」分组内的顺序，从 0 开始。 */
    val order: Int = 0,
    /** 来源标识，取值见 [LocalPlaylistOrigin]；不参与通用界面判断，由来源能力注册表解释。 */
    val originId: String = LocalPlaylistOrigin.MANUAL,
    /** 来源自定义元数据（文件夹 URI、导入链接、来源平台歌单 id 等），键值均为字符串。 */
    val metadata: Map<String, String> = emptyMap(),
)

/** 平台专辑详情（M8/T18）：曲目已映射成可直接播放的 Song。 */
@Immutable
data class PlatformAlbum(
    val platform: MusicPlatform,
    val sourceId: String,
    val name: String,
    val artist: String = "",
    val coverUrl: String? = null,
    val desc: String = "",
    val publishDate: String = "",
    val songs: List<Song> = emptyList(),
)

/** 平台歌手页里的专辑条目。 */
@Immutable
data class PlatformAlbumRef(
    val sourceId: String,
    val name: String,
    val artist: String = "",
    val coverUrl: String? = null,
    val publishDate: String = "",
)

/** 平台歌手详情（M8/T18）。热门歌曲/专辑可能为空（上游限制），页面需降级展示。 */
@Immutable
data class PlatformArtist(
    val platform: MusicPlatform,
    val sourceId: String,
    val name: String,
    val avatarUrl: String? = null,
    val brief: String = "",
    val desc: String = "",
    val albumCount: Int = 0,
    val songCount: Int = 0,
    val hotSongs: List<Song> = emptyList(),
    val albums: List<PlatformAlbumRef> = emptyList(),
)
