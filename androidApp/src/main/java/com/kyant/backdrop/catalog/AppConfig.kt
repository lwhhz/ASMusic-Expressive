package com.kyant.backdrop.catalog

import android.content.Context
import com.kyant.backdrop.catalog.appstore.music.AmllFontFamilyPolicy
import com.kyant.backdrop.catalog.appstore.music.PlaylistKind
import com.kyant.backdrop.catalog.appstore.music.snapUiScale
import org.json.JSONArray
import org.json.JSONObject

/** Local settings + login cookie + imported JS sources. */
private const val DEFAULT_TTML_SOURCE = "https://amlldb.bikonoo.com/%p/%s.ttml"

class AppConfig(
    context: Context,
) {
    data class ScriptRecord(
        val id: String,
        val name: String,
        val version: String,
        val description: String,
        val enabled: Boolean,
        val content: String,
        val catalogId: String = "",
        val sourceUrl: String = "",
    )

    /** Stable fake client identity, generated once per install. */
    data class DeviceProfile(
        val nuid: String,
        val wnmcid: String,
        val deviceId: String,
        val createdAt: Long,
    )

    private val prefs = SettingsPrefs(context)
    private val secrets = CredentialStore(context)

    init {
        // 旧版本把登录凭据明文放在 music_app.xml，启动时一次性迁到 Keystore 加密存储。
        prefs.legacyPrefs?.let { legacy ->
            secrets.migrateLegacy(
                legacy,
                mapOf(
                    SECRET_COOKIE to "cookie",
                    SECRET_COOKIE_TX to "cookie_tx",
                    SECRET_COOKIE_KG to "cookie_kg",
                    SECRET_QR_KEY to "last_qr_key",
                    SECRET_PROXY_TOKEN to "proxy_token",
                ),
            )
        }
        // 其余设置项由 DataStore 一次性迁移并读取到内存快照，之后写入都在后台线程完成。
        prefs.initialize()
    }

    /**
     * true  = talk to music.163.com directly (default, works on the phone alone)
     * false = go through a self-hosted NeteaseCloudMusicApi proxy
     */
    var directMode: Boolean
        get() = prefs.getBoolean("direct_mode", true)
        set(value) {
            prefs.edit().putBoolean("direct_mode", value).apply()
        }

    /** "classic" = 整改前的悬浮胶囊底栏 + 胶囊播放器；"merged" = 贴底一体化底栏/播放器。 */
    var playerBarStyle: String
        get() = prefs.getString("player_bar_style", "classic") ?: "classic"
        set(value) {
            prefs.edit().putString("player_bar_style", value).apply()
        }

    /** 上次退出前的歌曲（songToJson）与进度，用于冷启动常驻显示。 */
    var lastSongJson: String
        get() = prefs.getString("last_song_json", "") ?: ""
        set(value) {
            prefs.edit().putString("last_song_json", value).apply()
        }

    var lastSongPosMs: Long
        get() = prefs.getLong("last_song_pos", 0L)
        set(value) {
            prefs.edit().putLong("last_song_pos", value).apply()
        }

    /** 上次播放队列与当前索引（JSON 数组，songToJson），用于冷启动恢复完整队列。 */
    var lastQueueJson: String
        get() = prefs.getString("last_queue_json", "") ?: ""
        set(value) {
            prefs.edit().putString("last_queue_json", value).apply()
        }

    var lastQueueIndex: Int
        get() = prefs.getInt("last_queue_index", 0)
        set(value) {
            prefs.edit().putInt("last_queue_index", value.coerceAtLeast(0)).apply()
        }

    /** 完整播放快照（当前歌曲、队列、索引、模式、音质、进度、心动上下文）。 */
    var playbackSnapshotJson: String
        get() = prefs.getString("playback_snapshot_v1", "") ?: ""
        set(value) {
            prefs.edit().putString("playback_snapshot_v1", value).apply()
        }

    var serverUrl: String
        get() = prefs.getString("server_url", "http://127.0.0.1:3000") ?: "http://127.0.0.1:3000"
        set(value) {
            prefs.edit().putString("server_url", value.trim()).apply()
        }

    private val deviceProfiles = DeviceProfileStore(prefs)

    /**
     * 设备标识只生成一次，见 [DeviceProfileStore]。
     */
    val deviceProfile: DeviceProfile
        get() = deviceProfiles.current()

    var cookie: String?
        get() = secrets.get(SECRET_COOKIE)
        set(value) {
            secrets.put(SECRET_COOKIE, value?.takeIf { it.isNotBlank() })
            prefs.edit().remove("cookie").apply()
        }

    /** 各平台账号（JSON 数组，仅昵称/头像等展示信息，不含登录凭据）。见 MusicState.accounts。 */
    var accounts: String
        get() = prefs.getString("accounts_v1", "[]") ?: "[]"
        set(value) {
            prefs.edit().putString("accounts_v1", value).apply()
        }

    /** QQ 音乐登录凭据（上游 cookie 串）。 */
    var cookieTx: String?
        get() = secrets.get(SECRET_COOKIE_TX)
        set(value) {
            secrets.put(SECRET_COOKIE_TX, value?.takeIf { it.isNotBlank() })
            prefs.edit().remove("cookie_tx").apply()
        }

    /** 酷狗音乐登录凭据（token=..;userid=..）。 */
    var cookieKg: String?
        get() = secrets.get(SECRET_COOKIE_KG)
        set(value) {
            secrets.put(SECRET_COOKIE_KG, value?.takeIf { it.isNotBlank() })
            prefs.edit().remove("cookie_kg").apply()
        }

    /** 自建代理的访问 token（可选，非本机代理时必须与 server 的 ASMUSIC_TOKEN 一致）。 */
    var proxyToken: String?
        get() = secrets.get(SECRET_PROXY_TOKEN)
        set(value) {
            secrets.put(SECRET_PROXY_TOKEN, value?.takeIf { it.isNotBlank() })
            prefs.edit().remove("proxy_token").apply()
        }

    /** 搜索历史（JSON 数组，最近优先，最多 20 条）。 */
    var playlistDisplayOrder: List<String>
        get() =
            prefs
                .getString("playlist_display_order_v1", null)
                ?.let { raw -> runCatching { JSONArray(raw) }.getOrNull() }
                ?.let { arr -> (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() } }
                ?: emptyList()
        set(value) {
            prefs.edit().putString("playlist_display_order_v1", JSONArray(value.distinct()).toString()).apply()
        }

    var searchHistory: List<String>
        get() =
            prefs
                .getString("search_history_v1", null)
                ?.let { raw -> runCatching { JSONArray(raw) }.getOrNull() }
                ?.let { arr -> (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { v -> v.isNotBlank() } } }
                ?: emptyList()
        set(value) {
            prefs.edit().putString("search_history_v1", JSONArray(value).toString()).apply()
        }

    /** 头像来源：default / platform:<id> / local:<path>（M5/T7）。 */
    var avatarSource: String
        get() = prefs.getString("avatar_source_v1", "default") ?: "default"
        set(value) {
            prefs.edit().putString("avatar_source_v1", value).apply()
        }

    /** 参与聚合搜索的平台 id（逗号分隔）；null = 从未配置，默认跟随已登录平台。 */
    var searchPlatforms: String?
        get() = prefs.getString("search_platforms_v1", null)
        set(value) {
            prefs.edit().putString("search_platforms_v1", value).apply()
        }

    var lastQrKey: String?
        get() = secrets.get(SECRET_QR_KEY)
        set(value) {
            secrets.put(SECRET_QR_KEY, value?.takeIf { it.isNotBlank() })
            prefs.edit().remove("last_qr_key").apply()
        }

    var todayKinds: List<PlaylistKind>
        get() =
            prefs
                .getString("today_kinds", null)
                ?.split(",")
                ?.mapNotNull { runCatching { PlaylistKind.valueOf(it) }.getOrNull() }
                ?.ifEmpty { null }
                ?: listOf(
                    PlaylistKind.Daily,
                    PlaylistKind.PrivateFm,
                    PlaylistKind.Exclusive,
                    PlaylistKind.Liked,
                )
        set(value) {
            prefs.edit().putString("today_kinds", value.joinToString(",") { it.name }).apply()
        }

    /** Playback capsule docked to the left edge instead of the right one. */
    var capsuleOnLeft: Boolean
        get() = prefs.getBoolean("capsule_on_left", false)
        set(value) {
            prefs.edit().putBoolean("capsule_on_left", value).apply()
        }

    /**
     * Corner radius of the capsule's expanded form on the song detail page.
     * 1 = full capsule, smaller = rounded rectangle.
     */
    var capsuleCorner: Float
        get() = prefs.getFloat("capsule_corner", 1f)
        set(value) {
            prefs.edit().putFloat("capsule_corner", value.coerceIn(0f, 1f)).apply()
        }

    /** Song-detail sticky header style: Solid or GradientBlur. */
    var hazeHeightDp: Float
        get() = prefs.getFloat("haze_height_dp", 262f).coerceIn(64f, 420f)
        set(value) {
            prefs.edit().putFloat("haze_height_dp", value.coerceIn(64f, 420f)).apply()
        }

    var hazeOpaqueDp: Float
        get() = prefs.getFloat("haze_opaque_dp", 150f).coerceIn(64f, 320f)
        set(value) {
            prefs.edit().putFloat("haze_opaque_dp", value.coerceIn(64f, 320f)).apply()
        }

    var hazeBlurDp: Float
        get() = prefs.getFloat("haze_blur_dp", 80f).coerceIn(0f, 140f)
        set(value) {
            prefs.edit().putFloat("haze_blur_dp", value.coerceIn(0f, 140f)).apply()
        }

    var uiScale: Float
        get() = snapUiScale(prefs.getFloat("ui_scale", 1f))
        set(value) {
            prefs.edit().putFloat("ui_scale", snapUiScale(value)).apply()
        }

    var hazeScrim: Float
        get() = prefs.getFloat("haze_scrim", 0.55f).coerceIn(0f, 1f)
        set(value) {
            prefs.edit().putFloat("haze_scrim", value.coerceIn(0f, 1f)).apply()
        }

    var detailHideTabs: Boolean
        get() = prefs.getBoolean("detail_hide_tabs", false)
        set(value) {
            prefs.edit().putBoolean("detail_hide_tabs", value).apply()
        }

    var detailTopStyle: String
        get() = prefs.getString("detail_top_style", "Solid") ?: "Solid"
        set(value) {
            prefs.edit().putString("detail_top_style", value).apply()
        }

    /** Weekly listening goal in minutes. */
    var weekGoalMinutes: Int
        get() = prefs.getInt("week_goal_minutes", 700)
        set(value) {
            prefs.edit().putInt("week_goal_minutes", value).apply()
        }

    /** Highest default quality on Wi-Fi / mobile data (AudioQuality.level). */
    var wifiQuality: String
        get() = prefs.getString("wifi_quality", "exhigh") ?: "exhigh"
        set(value) {
            prefs.edit().putString("wifi_quality", value).apply()
        }

    var mobileQuality: String
        get() = prefs.getString("mobile_quality", "exhigh") ?: "exhigh"
        set(value) {
            prefs.edit().putString("mobile_quality", value).apply()
        }

    /** Playback order: Sequential / LoopAll / RepeatOne / Shuffle. */
    var playMode: String
        get() = prefs.getString("play_mode", "LoopAll") ?: "LoopAll"
        set(value) {
            prefs.edit().putString("play_mode", value).apply()
        }

    /**
     * 非网易云歌曲的合成 id → 平台索引（JSON 数组）。
     *
     * 只存 id / 平台 / 平台内 ID，不含任何账号信息；用于重启后仍能认出「这是 QQ 的歌」。
     */
    var platformIndex: String
        get() = prefs.getString("platform_index_v1", "[]") ?: "[]"
        set(value) {
            prefs.edit().putString("platform_index_v1", value).apply()
        }

    // ---- lyric preferences ----
    var wordByWord: Boolean
        get() = prefs.getBoolean("lyric_word_by_word", true)
        set(value) {
            prefs.edit().putBoolean("lyric_word_by_word", value).apply()
        }

    var showTranslation: Boolean
        get() = prefs.getBoolean("lyric_translation", true)
        set(value) {
            prefs.edit().putBoolean("lyric_translation", value).apply()
        }

    var lyricGlow: Float
        get() = prefs.getFloat("lyric_glow", 0.55f)
        set(value) {
            prefs.edit().putFloat("lyric_glow", value).apply()
        }

    var lyricSpring: Float
        get() = prefs.getFloat("lyric_spring", 0.5f)
        set(value) {
            prefs.edit().putFloat("lyric_spring", value).apply()
        }

    /** QQ 音乐歌词开关（M7/T17）。 */
    var qqLyricEnabled: Boolean
        get() = prefs.getBoolean("qq_lyric_enabled", true)
        set(value) {
            prefs.edit().putBoolean("qq_lyric_enabled", value).apply()
        }

    var audioCacheLimitMb: Int
        get() = prefs.getInt("audio_cache_limit_mb", 1024).coerceIn(512, 20480)
        set(value) {
            prefs.edit().putInt("audio_cache_limit_mb", value.coerceIn(512, 20480)).apply()
        }

    var fluidBlurDp: Float
        get() = prefs.getFloat("fluid_blur_dp", 30f).coerceIn(0f, 64f)
        set(value) {
            prefs.edit().putFloat("fluid_blur_dp", value.coerceIn(0f, 64f)).apply()
        }

    var fluidWarp: Float
        get() = prefs.getFloat("fluid_warp", 1.4f).coerceIn(0f, 3f)
        set(value) {
            prefs.edit().putFloat("fluid_warp", value.coerceIn(0f, 3f)).apply()
        }

    var fluidSpeed: Float
        get() = prefs.getFloat("fluid_speed", 1f).coerceIn(0.1f, 3f)
        set(value) {
            prefs.edit().putFloat("fluid_speed", value.coerceIn(0.1f, 3f)).apply()
        }

    var fluidDark: Float
        get() = prefs.getFloat("fluid_dark", 0.5f).coerceIn(0f, 1f)
        set(value) {
            prefs.edit().putFloat("fluid_dark", value.coerceIn(0f, 1f)).apply()
        }

    var lyricFlow: Boolean
        get() = prefs.getBoolean("lyric_flow", false)
        set(value) {
            prefs.edit().putBoolean("lyric_flow", value).apply()
        }

    var lyricFont: Float
        get() = prefs.getFloat("lyric_font", 23f)
        set(value) {
            prefs.edit().putFloat("lyric_font", value).apply()
        }

    // ---- immersive (AMLL) typography ----
    var amllFontSize: Float
        get() = prefs.getFloat("amll_font_size", 34f).coerceIn(20f, 64f)
        set(value) {
            prefs.edit().putFloat("amll_font_size", value.coerceIn(20f, 64f)).apply()
        }

    var amllFontWeight: Float
        get() = prefs.getFloat("amll_font_weight", 700f).coerceIn(300f, 900f)
        set(value) {
            prefs.edit().putFloat("amll_font_weight", value.coerceIn(300f, 900f)).apply()
        }

    /** 0..7 与 SystemFontLabels / Android FAMILY_NAMES 一一对应（默认…圆润）。 */
    var amllFontFamily: Int
        get() = AmllFontFamilyPolicy.clamp(prefs.getInt("amll_font_family", 0))
        set(value) {
            prefs.edit().putInt("amll_font_family", AmllFontFamilyPolicy.clamp(value)).apply()
        }

    /** Master switch for the CC0 TTML lyrics; off = Netease lyric only. */
    var amllTtmlEnabled: Boolean
        get() = prefs.getBoolean("amll_ttml_enabled", true)
        set(value) {
            prefs.edit().putBoolean("amll_ttml_enabled", value).apply()
        }

    /** `%p` = directory (ncm-lyrics / raw-lyrics), `%s` = file name without extension. */
    var amllTtmlSource: String
        get() = prefs.getString("amll_ttml_source", DEFAULT_TTML_SOURCE) ?: DEFAULT_TTML_SOURCE
        set(value) {
            val text = value.trim().ifEmpty { DEFAULT_TTML_SOURCE }
            prefs.edit().putString("amll_ttml_source", text).apply()
        }

    /** Imported font file (absolute path), empty = use the system family below. */
    var amllFontFile: String
        get() = prefs.getString("amll_font_file", "") ?: ""
        set(value) {
            prefs.edit().putString("amll_font_file", value).apply()
        }

    var amllMaskProfanity: Boolean
        get() = prefs.getBoolean("amll_mask_profanity", true)
        set(value) {
            prefs.edit().putBoolean("amll_mask_profanity", value).apply()
        }

    /** Seconds the lyric view keeps the user's scroll before snapping back. */
    /** Download the next queue song into the audio cache while this one plays. */

    /** Keep the AMLL WebView (and its Pixi background) warm while playing. Off by default to save GPU/battery. */
    var keepAmllWarm: Boolean
        get() = prefs.getBoolean("keep_amll_warm", false)
        set(value) {
            prefs.edit().putBoolean("keep_amll_warm", value).apply()
        }

    /** Estimate per-character timings when the lyric source has no word data. */
    var lyricSynthWords: Boolean
        get() = prefs.getBoolean("lyric_synth_words", true)
        set(value) {
            prefs.edit().putBoolean("lyric_synth_words", value).apply()
        }

    /** Keep the already sung part highlighted instead of fading it back. */
    var lyricKeepSung: Boolean
        get() = prefs.getBoolean("lyric_keep_sung", true)
        set(value) {
            prefs.edit().putBoolean("lyric_keep_sung", value).apply()
        }

    /**
     * Experimental third-party word-level lyric source (Kugou KRC). Off by default:
     * it talks to Kugou's public lyric endpoints and the data belongs to them.
     */
    var kugouKrcEnabled: Boolean
        get() = prefs.getBoolean("kugou_krc_enabled", false)
        set(value) {
            prefs.edit().putBoolean("kugou_krc_enabled", value).apply()
        }

    /** 心动模式：在红心歌单播放时穿插算法推荐（实验性，默认关闭）。 */
    var heartMode: Boolean
        get() = prefs.getBoolean("heart_mode", false)
        set(value) {
            prefs.edit().putBoolean("heart_mode", value).apply()
        }

    /** 沉浸式歌词用静态（封面模糊）背景，省掉 Pixi 流体背景的开销。 */
    var amllStaticBg: Boolean
        get() = prefs.getBoolean("amll_static_bg", false)
        set(value) {
            prefs.edit().putBoolean("amll_static_bg", value).apply()
        }

    /** 「减少动态效果」应用内开关：强制静态歌词背景并关闭卡片流光。 */
    var reduceMotion: Boolean
        get() = prefs.getBoolean("reduce_motion", false)
        set(value) {
            prefs.edit().putBoolean("reduce_motion", value).apply()
        }

    var posterBg: Int
        get() = prefs.getInt("poster_bg", 0)
        set(value) {
            prefs.edit().putInt("poster_bg", value).apply()
        }

    var posterBlur: Int
        get() = prefs.getInt("poster_blur", 2)
        set(value) {
            prefs.edit().putInt("poster_blur", value).apply()
        }

    var posterRatio: Int
        get() = prefs.getInt("poster_ratio", 1)
        set(value) {
            prefs.edit().putInt("poster_ratio", value).apply()
        }

    var posterLines: Int
        get() = prefs.getInt("poster_lines", 4)
        set(value) {
            prefs.edit().putInt("poster_lines", value).apply()
        }

    var posterFont: Float
        get() = prefs.getFloat("poster_font", 1f)
        set(value) {
            prefs.edit().putFloat("poster_font", value).apply()
        }

    var posterTrans: Boolean
        get() = prefs.getBoolean("poster_trans", true)
        set(value) {
            prefs.edit().putBoolean("poster_trans", value).apply()
        }

    var posterInfo: Boolean
        get() = prefs.getBoolean("poster_info", true)
        set(value) {
            prefs.edit().putBoolean("poster_info", value).apply()
        }

    var posterAvatar: Boolean
        get() = prefs.getBoolean("poster_avatar", true)
        set(value) {
            prefs.edit().putBoolean("poster_avatar", value).apply()
        }

    var posterAlbum: Boolean
        get() = prefs.getBoolean("poster_album", true)
        set(value) {
            prefs.edit().putBoolean("poster_album", value).apply()
        }

    var posterWatermark: String
        get() = prefs.getString("poster_watermark", " By · Explayer") ?: " By · Explayer"
        set(value) {
            prefs.edit().putString("poster_watermark", value).apply()
        }

    var prefetchNext: Boolean
        get() = prefs.getBoolean("prefetch_next", true)
        set(value) {
            prefs.edit().putBoolean("prefetch_next", value).apply()
        }

    /** Buffer the whole track into the cache before playback starts. */
    var waitForCache: Boolean
        get() = prefs.getBoolean("wait_for_cache", true)
        set(value) {
            prefs.edit().putBoolean("wait_for_cache", value).apply()
        }

    var amllResumeDelay: Float
        get() = prefs.getFloat("amll_resume_delay_v2", 1.5f).coerceIn(0f, 10f)
        set(value) {
            prefs.edit().putFloat("amll_resume_delay_v2", value.coerceIn(0f, 10f)).apply()
        }

    var translationFont: Float
        get() = prefs.getFloat("lyric_translation_font", 15f)
        set(value) {
            prefs.edit().putFloat("lyric_translation_font", value).apply()
        }

    var scripts: List<ScriptRecord>
        get() =
            runCatching {
                val arr = JSONArray(prefs.getString("scripts", "[]") ?: "[]")
                (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    ScriptRecord(
                        o.optString("id"),
                        o.optString("name"),
                        o.optString("version"),
                        o.optString("description"),
                        o.optBoolean("enabled", true),
                        o.optString("content"),
                        o.optString("catalogId"),
                        o.optString("sourceUrl"),
                    )
                }
            }.getOrDefault(emptyList())
        set(value) {
            val arr = JSONArray()
            value.forEach {
                arr.put(
                    JSONObject()
                        .put("id", it.id)
                        .put("name", it.name)
                        .put("version", it.version)
                        .put("description", it.description)
                        .put("enabled", it.enabled)
                        .put("content", it.content)
                        .put("catalogId", it.catalogId)
                        .put("sourceUrl", it.sourceUrl),
                )
            }
            prefs.edit().putString("scripts", arr.toString()).apply()
        }

    /**
     * 酷狗设备标识 dfid（`/register/dev` 返回，24 位）。
     *
     * 取流 `/song/url` 必须随 cookie 携带 dfid，否则上游返回 errcode=20028；
     * 它不是登录凭据，但需要跨启动复用，所以存普通偏好而不是 Keystore。
     */
    var kgDfid: String?
        get() = prefs.getString(KEY_KG_DFID, null)?.trim()?.takeIf { it.isNotBlank() }
        set(value) {
            val next = value?.trim()?.takeIf { it.isNotBlank() }
            if (next == null) prefs.edit().remove(KEY_KG_DFID).apply() else prefs.edit().putString(KEY_KG_DFID, next).apply()
        }

    private companion object {
        const val KEY_KG_DFID = "kg_dfid_v1"
        const val SECRET_COOKIE = "cookie"
        const val SECRET_COOKIE_TX = "cookie_tx"
        const val SECRET_COOKIE_KG = "cookie_kg"
        const val SECRET_QR_KEY = "last_qr_key"
        const val SECRET_PROXY_TOKEN = "proxy_token"
    }
}
