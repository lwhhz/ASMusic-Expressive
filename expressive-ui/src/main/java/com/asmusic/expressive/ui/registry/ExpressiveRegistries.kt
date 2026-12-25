package com.asmusic.expressive.ui.registry

import androidx.compose.runtime.Stable
import androidx.compose.runtime.staticCompositionLocalOf

/**
 * 在组合根组装的扩展注册表集合。页面只读取自己关心的注册表；
 * 未来新增平台、来源类型、歌单类型、导入解析器、歌曲操作或标签时，只向对应注册表注册贡献，
 * 不改公共页面壳层，也不复制菜单 / 列表 / 播放器代码。
 */
@Stable
class ExpressiveRegistries {
    val destinations = DestinationRegistry()
    val librarySections = LibrarySectionRegistry()
    val playlistCreation = PlaylistCreationRegistry()
    val playlistActions = PlaylistActionRegistry()
    val playlistOpen = PlaylistOpenRegistry()
    val trackActions = TrackActionRegistry()
    val playerActions = PlayerActionRegistry()
    val badges = BadgeRegistry()
}

private val EmptyRegistries = ExpressiveRegistries()

/**
 * 当前组合树中的注册表集合，由 `ExpressiveApp` 在组合根提供。
 * 未提供时（Preview 等）返回空的注册表，页面不会因为缺少扩展注册而崩溃。
 */
val LocalExpressiveRegistries = staticCompositionLocalOf { EmptyRegistries }

/**
 * 打开歌曲「更多」动作弹层的入口，由 `ExpressiveApp` 在组合根提供。
 * `TrackRow` 只读取动作描述并在点击「更多」时调用；未提供时（Preview 等）不显示「更多」按钮。
 */
val LocalTrackActionLauncher = staticCompositionLocalOf<((TrackActionContext) -> Unit)?> { null }
