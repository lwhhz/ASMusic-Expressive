package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.SelfCheckItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * 音源自检与修复的编排（从 [MusicBridgeImpl.selfCheck] / [MusicBridgeImpl.selfRepair] 抽出）：
 * 自检只在 IO 线程跑运行时检查；修复按顺序清空脚本 URL 缓存、停掉 Node、重写启用的脚本文件、
 * 重启 Node 运行时，最后再跑一次运行时检查返回结果。
 */
internal class SourceSelfCheckController(
    private val clearUrlCache: () -> Unit,
    private val stopNode: () -> Unit,
    private val rewriteSources: () -> Unit,
    private val restartNode: () -> Unit,
    private val check: () -> List<SelfCheckItem>,
) {
    suspend fun selfCheck(): List<SelfCheckItem> =
        withContext(Dispatchers.IO) {
            check()
        }

    suspend fun selfRepair(): List<SelfCheckItem> =
        withContext(Dispatchers.IO) {
            clearUrlCache()
            stopNode()
            rewriteSources()
            restartNode()
            check()
        }
}
