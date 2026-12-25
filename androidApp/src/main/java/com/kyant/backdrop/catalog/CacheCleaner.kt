package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.CacheScope
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 设置页「清除缓存」的分范围清理流程。
 *
 * 从 [MusicBridgeImpl.clearCache] 抽出：
 * - [CacheScope.All]：清全部缓存（数据 + 图片 + 音频）；
 * - [CacheScope.Data]：只清数据缓存（歌单/歌曲等）；[CacheScope.Images]：只清图片缓存；
 * - [CacheScope.Audio]：只清播放音频缓存；
 * 清理完成后统一刷新缓存信息与最近播放列表，让设置页立即显示新的占用。
 */
internal class CacheCleaner(
    private val clearData: suspend () -> Unit,
    private val clearImages: suspend () -> Unit,
    private val clearAll: suspend () -> Unit,
    private val clearAudio: () -> Unit,
    private val refreshCacheInfo: suspend () -> Unit,
    private val refreshRecentSongs: suspend () -> Unit,
    private val dispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun clear(scope: CacheScope) {
        withContext(dispatcher) {
            when (scope) {
                CacheScope.All -> {
                    clearAll()
                    clearAudio()
                }

                CacheScope.Data -> {
                    clearData()
                }

                CacheScope.Images -> {
                    clearImages()
                }

                CacheScope.Audio -> {
                    clearAudio()
                }
            }
        }
        refreshCacheInfo()
        refreshRecentSongs()
    }
}
