package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.LrcParser
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import java.net.URLEncoder

/**
 * QQ / 酷狗 的歌词适配（M7/T17）。
 *
 * 全部走内置 Node 服务（127.0.0.1），不额外引入依赖：
 *  - QQ 歌词：上游 getLyric 返回 LRC 文本；
 *  - 酷狗歌词：复用项目自带的 KugouKrc（KRC 逐字，按歌名/歌手/时长检索）。
 *
 * QQ / 酷狗不接评论区（上游 QQ 评论不可用，酷狗不纳入评论区），不提供评论适配入口。
 */
internal object PlatformExtras {
    suspend fun qqLyrics(songmid: String): List<LyricLine> {
        if (songmid.isBlank()) return emptyList()
        val json =
            NodeHttp.get("http://127.0.0.1:32124/getLyric?songmid=" + encode(songmid))
                ?: return emptyList()
        val lrc = json.optJSONObject("response")?.optString("lyric").orEmpty()
        return LrcParser.parse(lrc)
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
