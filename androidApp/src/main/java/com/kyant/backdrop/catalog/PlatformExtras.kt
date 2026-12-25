package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.CommentItem
import com.kyant.backdrop.catalog.appstore.music.LrcParser
import com.kyant.backdrop.catalog.appstore.music.LyricLine
import java.net.URLEncoder

/**
 * QQ / 酷狗 的歌词与评论适配（M7/T17）。
 *
 * 全部走内置 Node 服务（127.0.0.1），不额外引入依赖：
 *  - QQ 歌词：上游 getLyric 返回 LRC 文本；
 *  - 酷狗歌词：复用项目自带的 KugouKrc（KRC 逐字，按歌名/歌手/时长检索）；
 *  - 酷狗评论：上游 comment/music?mixsongid=。
 *
 * QQ 评论接口上游已失效（返回 Don't have id or rootcommentid），暂不支持。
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

    suspend fun kugouComments(
        mixSongId: String,
        limit: Int = 20,
    ): List<CommentItem> {
        if (mixSongId.isBlank()) return emptyList()
        val url =
            "http://127.0.0.1:32125/comment/music?mixsongid=" + encode(mixSongId) +
                "&page=1&pagesize=" + limit
        val json = NodeHttp.get(url) ?: return emptyList()
        val list = json.optJSONArray("list") ?: return emptyList()
        val out = ArrayList<CommentItem>(list.length())
        for (i in 0 until list.length()) {
            val o = list.optJSONObject(i) ?: continue
            val content = o.optString("content")
            if (content.isBlank()) continue
            out +=
                CommentItem(
                    id = o.optLong("id", 0L),
                    user = o.optString("user_name").ifBlank { "酷狗用户" },
                    avatarUrl = o.optString("user_pic").takeIf { it.isNotBlank() },
                    content = content,
                    liked = o.optJSONObject("like")?.optInt("count", 0) ?: 0,
                    time = o.optString("addtime"),
                )
        }
        return out
    }

    private fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")
}
