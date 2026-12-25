package com.asmusic.expressive.ui

import com.asmusic.expressive.ui.registry.ExpressiveRegistries
import com.asmusic.expressive.ui.screens.AccountsScreen
import com.asmusic.expressive.ui.screens.AlbumDetailScreen
import com.asmusic.expressive.ui.screens.ArtistDetailScreen
import com.asmusic.expressive.ui.screens.LikedDetailScreen
import com.asmusic.expressive.ui.screens.LocalPlaylistDetailScreen
import com.asmusic.expressive.ui.screens.PlaylistDetailScreen
import com.asmusic.expressive.ui.screens.ScriptsScreen
import com.asmusic.expressive.ui.screens.SearchScreen
import com.asmusic.expressive.ui.screens.SelfCheckScreen
import com.asmusic.expressive.ui.screens.SettingsScreen
import com.asmusic.expressive.ui.screens.StatsScreen
import com.asmusic.expressive.ui.screens.registerDefaultLibrarySections

/**
 * 组合根：在这里组装全部扩展注册项。
 * 新增页面、音乐库分区、歌曲动作、歌单动作或标签贡献时，只在本文件追加注册，
 * 不修改 `ExpressiveApp` 的中央路由分发，也不修改音乐库页面结构。
 */
internal fun buildExpressiveRegistries(): ExpressiveRegistries =
    ExpressiveRegistries().apply {
        registerDefaultDestinations()
        registerDefaultLibrarySections(librarySections)
    }

private fun ExpressiveRegistries.registerDefaultDestinations() {
    destinations.register<AppRoute.Search> { _, controller, _ -> SearchScreen(controller) }
    destinations.register<AppRoute.PlaylistDetail> { route, controller, state ->
        PlaylistDetailScreen(route, controller, state)
    }
    destinations.register<AppRoute.AlbumDetail> { route, controller, state ->
        AlbumDetailScreen(route, controller, state)
    }
    destinations.register<AppRoute.ArtistDetail> { route, controller, state ->
        ArtistDetailScreen(route, controller, state)
    }
    destinations.register<AppRoute.LocalPlaylistDetail> { route, controller, state ->
        LocalPlaylistDetailScreen(route, controller, state)
    }
    destinations.register<AppRoute.LikedDetail> { _, controller, state -> LikedDetailScreen(controller, state) }
    destinations.register<AppRoute.Settings> { _, controller, state -> SettingsScreen(controller, state) }
    destinations.register<AppRoute.Accounts> { _, controller, state -> AccountsScreen(controller, state) }
    destinations.register<AppRoute.Stats> { _, controller, state -> StatsScreen(controller, state) }
    destinations.register<AppRoute.SelfCheck> { _, controller, state -> SelfCheckScreen(controller, state) }
    destinations.register<AppRoute.Scripts> { _, controller, _ -> ScriptsScreen(controller) }
}
