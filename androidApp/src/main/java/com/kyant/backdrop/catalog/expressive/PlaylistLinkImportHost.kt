package com.kyant.backdrop.catalog.expressive

import com.kyant.backdrop.catalog.appstore.music.MusicBridge
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException

/** 把宿主的歌曲对象转换为轨道匹配/导入所需的元数据，不复制播放地址。 */
internal fun Song.toSourcePlaylistEntry(): SourcePlaylistEntry? {
    val cleanTitle = name.trim()
    if (cleanTitle.isEmpty()) return null
    val artistNames = artists.map { it.name.trim() }.filter { it.isNotEmpty() }
    val fallbackArtists = PlaylistLinkText.splitArtists(artist)
    val trackId = sourceId.trim().ifBlank { id.takeIf { it > 0L }?.toString().orEmpty() }
    return SourcePlaylistEntry(
        title = cleanTitle,
        artists = artistNames.ifEmpty { fallbackArtists },
        album = album.trim().takeIf { it.isNotEmpty() },
        durationMs = durationMs.takeIf { it > 0L },
        isrc = null,
        platformTrackId = trackId.takeIf { it.isNotEmpty() },
    )
}

/**
 * 宿主侧歌单链接导入依赖：真实 OkHttp 传输 + 默认解析器注册表 +
 * 网易云全量曲目加载器（复用现有 MusicBridge.playlistSongsResult 的登录态与缓存）。
 */
internal class PlaylistLinkImportHost(
    private val bridge: MusicBridge,
    private val httpTransport: PlaylistHttpTransport = OkHttpPlaylistHttpTransport(),
) {
    val registry: PlaylistLinkResolverRegistry by lazy {
        defaultPlaylistLinkResolverRegistry(
            NeteasePlaylistTracksProvider { playlistId -> loadNeteaseEntries(playlistId) },
        )
    }

    fun identify(text: String): PlaylistLinkIdentity = registry.identify(text)

    suspend fun resolve(text: String): PlaylistResolveResult = registry.resolve(text, httpTransport)

    private suspend fun loadNeteaseEntries(playlistId: Long): List<SourcePlaylistEntry>? {
        val result =
            try {
                bridge.playlistSongsResult(playlistId)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                return null
            }
        if (result.error != null) return null
        return result.value.mapNotNull { it.toSourcePlaylistEntry() }
    }
}
