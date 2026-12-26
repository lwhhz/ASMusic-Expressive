@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularWavyProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppUiState
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.SongCover
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.PlaybackShapeGlyph
import com.asmusic.expressive.ui.design.PlaylistCoverShapeOption
import com.asmusic.expressive.ui.design.playlistCoverShapeFor
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.DetailUi
import com.asmusic.expressive.ui.port.PlaylistKindUi
import com.asmusic.expressive.ui.port.PlaylistUi
import com.asmusic.expressive.ui.port.TrackUi
import com.asmusic.expressive.ui.registry.PlaylistOriginIds

internal const val HEART_HERO_PLAYLIST_BODY_TEST_TAG = "heart-hero-playlist-body"
internal const val HEART_HERO_MANAGE_DIALOG_TEST_TAG = "heart-hero-manage-dialog"

internal fun quickHeroIdForPlaylist(playlist: PlaylistUi): String = "playlist-hero:${playlist.stableKey}"

internal fun playlistQuickHero(
    playlist: PlaylistUi,
    coverShapeId: String? = null,
): QuickHeroItem =
    QuickHeroItem(
        id = quickHeroIdForPlaylist(playlist),
        title = playlist.title,
        supporting = quickHeroPlaylistSupporting(playlist),
        icon = Icons.Rounded.Album,
        playlist = playlist,
        // 歌单 hero 的徽章形状跟随该歌单当前封面形状（含用户自定义封面形状）。
        badgeShape = PlaylistCoverShapeOption.resolve(playlist.stableKey, coverShapeId),
    )

internal fun quickHeroPlaylistSourceLabel(playlist: PlaylistUi): String =
    when {
        playlist.kind == PlaylistKindUi.Local || playlist.platformId == "local" -> {
            when (playlist.originId) {
                PlaylistOriginIds.FOLDER -> "文件夹歌单"
                PlaylistOriginIds.IMPORTED -> "导入歌单"
                else -> "本地歌单"
            }
        }

        playlist.platformLabel.isNotBlank() -> {
            "${playlist.platformLabel}歌单"
        }

        playlist.originId == PlaylistOriginIds.ONLINE -> {
            "在线歌单"
        }

        else -> {
            "个人歌单"
        }
    }

internal fun quickHeroPlaylistSupporting(playlist: PlaylistUi): String =
    listOf(
        if (playlist.songCount > 0) "${playlist.songCount} 首歌曲" else "",
        quickHeroPlaylistSourceLabel(playlist),
    ).filter { it.isNotBlank() }.joinToString(" · ")

/**
 * Read-only playlist page shown when a playlist hero is selected in the heart page.
 * Loads the full playlist through the same port the regular detail screen uses (local / folder /
 * imported playlists via [com.asmusic.expressive.ui.port.LibraryPort.localPlaylistTracks], online
 * playlists via [com.asmusic.expressive.ui.port.CatalogPort.playlistDetail]) and only exposes
 * 播放全部 / 随机播放 plus tap-to-play tracks — no edit actions and no download controls.
 */
@Composable
internal fun PlaylistHeroBody(
    playlist: PlaylistUi,
    controller: AppController,
    state: AppUiState,
    modifier: Modifier = Modifier,
) {
    val isLocal = playlist.kind == PlaylistKindUi.Local || playlist.platformId == "local"
    val load =
        rememberLoad("heart-hero-playlist", playlist.stableKey, state.refreshToken) {
            if (isLocal) {
                controller.ports.library.localPlaylistTracks(playlist)
            } else {
                controller.ports.catalog.playlistDetail(playlist)
            }
        }
    when (load) {
        LoadState.Loading -> {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingBlock(label = "正在加载歌单")
            }
        }

        is LoadState.Failure -> {
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                ErrorBlock(message = load.message, onRetry = controller::refresh)
            }
        }

        is LoadState.Success -> {
            PlaylistHeroContent(
                playlist = playlist,
                detail = load.value,
                controller = controller,
                state = state,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun PlaylistHeroContent(
    playlist: PlaylistUi,
    detail: DetailUi,
    controller: AppController,
    state: AppUiState,
    modifier: Modifier = Modifier,
) {
    val listState = remember(playlist.stableKey) { LazyListState() }
    val tracks = detail.tracks
    LazyColumn(
        state = listState,
        modifier = modifier.testTag(HEART_HERO_PLAYLIST_BODY_TEST_TAG),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        item(key = "playlist-hero-header") {
            PlaylistHeroHeader(playlist = playlist, detail = detail, controller = controller)
        }
        if (!detail.warning.isNullOrBlank()) {
            item(key = "playlist-hero-warning") {
                Text(
                    text = detail.warning,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
        if (tracks.isEmpty()) {
            item(key = "playlist-hero-empty") {
                Text(
                    text = "这个歌单还没有歌曲",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                )
            }
        } else {
            itemsIndexed(tracks, key = { _, track -> "playlist-hero-track:${track.key}" }) { index, track ->
                val current = state.player.current?.key == track.key
                PlaylistHeroTrackRow(
                    index = index,
                    track = track,
                    isCurrent = current,
                    isPlaying = current && state.player.isPlaying,
                    onClick = { controller.playFrom(tracks, track) },
                )
            }
        }
    }
}

@Composable
private fun PlaylistHeroHeader(
    playlist: PlaylistUi,
    detail: DetailUi,
    controller: AppController,
) {
    val title = detail.title.ifBlank { playlist.title }
    val meta =
        when {
            detail.subtitle.isBlank() -> quickHeroPlaylistSupporting(playlist)
            detail.subtitle.contains("首") -> detail.subtitle
            else -> "${detail.tracks.size} 首歌曲 · ${detail.subtitle}"
        }
    val hasTracks = detail.tracks.isNotEmpty()
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        CoverArt(
            url = detail.coverUrl ?: playlist.coverUrl,
            contentDescription = "$title 封面",
            modifier = Modifier.size(112.dp),
            shape = playlistCoverShapeFor(playlist.stableKey).toExpressiveShape(),
            edgeDp = 512,
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmallEmphasized,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        if (meta.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = meta,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.height(14.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Button(
                onClick = { controller.playAll(detail.tracks) },
                enabled = hasTracks,
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(6.dp))
                Text("播放全部", maxLines = 1)
            }
            FilledTonalButton(
                onClick = { controller.shuffleAll(detail.tracks) },
                enabled = hasTracks,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            ) {
                Icon(Icons.Rounded.Shuffle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("随机播放", maxLines = 1)
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun PlaylistHeroTrackRow(
    index: Int,
    track: TrackUi,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val rowShape = RoundedCornerShape(22.dp)
    val titleColor =
        if (isCurrent) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    val supportingColor =
        if (isCurrent) {
            MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.74f)
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        }
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(rowShape)
                .background(
                    if (isCurrent) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        Color.Transparent
                    },
                ).clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp), contentAlignment = Alignment.CenterStart) {
            if (isCurrent) {
                PlaybackShapeGlyph(
                    isPlaying = isPlaying,
                    modifier = Modifier.size(20.dp),
                    color = MaterialTheme.colorScheme.primary,
                    contentDescription = if (isPlaying) "正在播放" else "当前曲目",
                )
            } else {
                Text(
                    text = (index + 1).toString(),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        SongCover(
            url = track.coverUrl,
            platformId = track.platformId,
            modifier = Modifier.size(48.dp),
            shape = ExpressiveShapes.trackCover(track.key).toExpressiveShape(),
            edgeDp = 256,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text =
                    buildList {
                        // 不可用提示放在最前，避免超长歌手 / 专辑把它挤出单行省略范围。
                        if (track.unavailable) add("文件不可用")
                        addAll(listOf(track.artist, track.album).filter { it.isNotBlank() }.distinct())
                    }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = supportingColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = track.durationText,
            style = MaterialTheme.typography.labelMedium,
            color = supportingColor,
        )
    }
}

/**
 * Picker for adding a personal playlist module to the heart page hero strip. Lists online
 * personal playlists together with local playlists (manual / folder / imported) and hides
 * playlists that are already part of the strip.
 */
@Composable
internal fun HeartHeroPlaylistPickerSheet(
    playlists: List<PlaylistUi>,
    loading: Boolean,
    errorMessage: String?,
    alreadyAddedKeys: Set<String>,
    onPick: (PlaylistUi) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp)
                    .padding(top = 4.dp, bottom = 20.dp),
        ) {
            Text("添加个人歌单", style = MaterialTheme.typography.titleLargeEmphasized)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "选择一个个人歌单作为自定义模块，支持本地歌单、在线歌单和文件夹歌单。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(16.dp))
            when {
                loading -> {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularWavyProgressIndicator()
                    }
                }

                errorMessage != null -> {
                    Text(
                        text = "加载个人歌单失败：$errorMessage",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    )
                }

                playlists.isEmpty() -> {
                    Text(
                        text = "还没有个人歌单。可以在「音乐库」新建本地歌单、从文件夹或歌单链接导入，或登录网易云后创建在线歌单。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                    )
                }

                else -> {
                    val available = playlists.filterNot { it.stableKey in alreadyAddedKeys }
                    if (available.isEmpty()) {
                        Text(
                            text = "所有个人歌单都已经添加。",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            items(available, key = { it.stableKey }) { playlist ->
                                HeroPlaylistPickerRow(playlist = playlist, onClick = { onPick(playlist) })
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroPlaylistPickerRow(
    playlist: PlaylistUi,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(min = 60.dp)
                .clip(MaterialTheme.shapes.large)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CoverArt(
            url = playlist.coverUrl,
            contentDescription = null,
            modifier = Modifier.size(44.dp),
            shape = playlistCoverShapeFor(playlist.stableKey).toExpressiveShape(),
            edgeDp = 256,
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = playlist.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = quickHeroPlaylistSupporting(playlist),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = Icons.Rounded.Add,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
    }
}

/**
 * Opened by long-pressing the hero strip: reorders or removes the user's custom playlist heroes.
 * The heart-mode hero stays pinned first and is not editable here.
 */
@Composable
internal fun HeartHeroManageDialog(
    heroes: List<QuickHeroItem>,
    onMoveUp: (QuickHeroItem) -> Unit,
    onMoveDown: (QuickHeroItem) -> Unit,
    onRemove: (QuickHeroItem) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag(HEART_HERO_MANAGE_DIALOG_TEST_TAG),
        title = { Text("管理自定义模块", style = MaterialTheme.typography.headlineSmallEmphasized) },
        text = {
            Column(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
            ) {
                Text(
                    text = "心动模式固定在最前。调整自定义模块的顺序，或移除不再需要的模块。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(8.dp))
                if (heroes.isEmpty()) {
                    Text(
                        text = "还没有自定义模块。点击 hero 条末尾的加号添加个人歌单。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 8.dp),
                    )
                } else {
                    heroes.forEachIndexed { index, hero ->
                        HeroManageRow(
                            hero = hero,
                            canMoveUp = index > 0,
                            canMoveDown = index < heroes.lastIndex,
                            onMoveUp = { onMoveUp(hero) },
                            onMoveDown = { onMoveDown(hero) },
                            onRemove = { onRemove(hero) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("完成") }
        },
    )
}

@Composable
private fun HeroManageRow(
    hero: QuickHeroItem,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier =
                Modifier
                    .size(36.dp)
                    .clip(hero.badgeShape.toExpressiveShape())
                    .background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = hero.icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = hero.title,
                style = MaterialTheme.typography.titleMediumEmphasized,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hero.supporting,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onMoveUp, enabled = canMoveUp) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowUp,
                contentDescription = "上移「${hero.title}」",
                modifier = Modifier.size(22.dp),
            )
        }
        IconButton(onClick = onMoveDown, enabled = canMoveDown) {
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = "下移「${hero.title}」",
                modifier = Modifier.size(22.dp),
            )
        }
        IconButton(onClick = onRemove) {
            Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "移除「${hero.title}」",
                modifier = Modifier.size(22.dp),
            )
        }
    }
}
