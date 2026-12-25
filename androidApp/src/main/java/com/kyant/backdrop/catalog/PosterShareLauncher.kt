package com.kyant.backdrop.catalog

import android.graphics.Bitmap
import com.kyant.backdrop.catalog.appstore.music.PosterConfig
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 歌词海报分享入口（从 [MusicBridgeImpl.shareLyricPoster] 抽出）：
 * 在 IO 线程加载封面与头像（失败按无图处理）、按当前歌曲 / 歌词行 / 昵称 / 海报配置渲染位图，
 * 再交给 [share] 落盘并唤起系统分享；分享失败时 toast 提示。
 */
internal class PosterShareLauncher(
    private val scope: CoroutineScope,
    private val loadImage: suspend (String) -> Bitmap?,
    private val avatarUrl: () -> String?,
    private val nickname: () -> String?,
    private val posterConfig: () -> PosterConfig,
    private val render: (
        song: Song,
        line: String?,
        translation: String?,
        cover: Bitmap?,
        avatar: Bitmap?,
        nickname: String?,
        config: PosterConfig,
    ) -> Bitmap,
    private val share: (Bitmap) -> Unit,
    private val toast: (String) -> Unit,
) {
    fun shareLyricPoster(
        song: Song,
        line: String?,
        translation: String?,
    ) {
        scope.launch {
            val poster =
                withContext(Dispatchers.IO) {
                    val cover =
                        song.coverUrl
                            ?.let { runCatching { loadImage(it) }.getOrNull() }
                    val avatar =
                        avatarUrl()
                            ?.let { runCatching { loadImage(it) }.getOrNull() }
                    render(song, line, translation, cover, avatar, nickname(), posterConfig())
                }
            runCatching { share(poster) }
                .onFailure { toast("海报分享失败") }
        }
    }
}
