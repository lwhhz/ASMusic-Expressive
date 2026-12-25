package com.kyant.backdrop.catalog.expressive

/** 内置解析器清单：只在这里汇总注册，导入调度层与界面不出现任何平台枚举分支。 */
internal fun defaultPlaylistLinkResolvers(neteaseTracksProvider: NeteasePlaylistTracksProvider? = null): List<PlaylistLinkResolver> =
    listOf(
        NeteasePlaylistLinkResolver(neteaseTracksProvider),
        QqPlaylistLinkResolver(),
        KugouPlaylistLinkResolver(),
        SpotifyPlaylistLinkResolver(),
        AppleMusicPlaylistLinkResolver(),
        DeezerPlaylistLinkResolver(),
        YouTubeMusicPlaylistLinkResolver(),
    )

internal fun defaultPlaylistLinkResolverRegistry(
    neteaseTracksProvider: NeteasePlaylistTracksProvider? = null,
): PlaylistLinkResolverRegistry = PlaylistLinkResolverRegistry(defaultPlaylistLinkResolvers(neteaseTracksProvider))
