package com.kyant.backdrop.catalog.lyrics

import com.kyant.backdrop.catalog.MusicCache
import org.json.JSONObject

/**
 * 把在线歌词（平台+ID+时长分桶+解析版本键）放进既有 MusicCache 的 data 目录：
 * 跟随「清除缓存」一起清掉；已下载歌曲另有 [LyricLibrary] 持久库，不会被这里清理影响。
 */
internal class MusicCacheLyricStore(
    private val cache: MusicCache,
) : LyricCacheStore {
    override suspend fun read(key: String): CachedLyricPayload? {
        val (obj, age) = cache.readWithAge(key, Long.MAX_VALUE) ?: return null
        val payload = obj.optString("p")
        if (payload.isBlank()) return null
        return CachedLyricPayload(
            encodedBundle = payload,
            wordsProbedEmpty = obj.optBoolean("nw", false),
            ageMs = age.coerceAtLeast(0L),
        )
    }

    override suspend fun write(
        key: String,
        encodedBundle: String,
        wordsProbedEmpty: Boolean,
    ) {
        cache.write(key, JSONObject().put("p", encodedBundle).put("nw", wordsProbedEmpty))
    }
}
