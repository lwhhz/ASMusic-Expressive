@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.InputChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.AppController
import com.asmusic.expressive.ui.AppRoute
import com.asmusic.expressive.ui.components.CoverArt
import com.asmusic.expressive.ui.components.EmptyBlock
import com.asmusic.expressive.ui.components.ErrorBlock
import com.asmusic.expressive.ui.components.LoadingBlock
import com.asmusic.expressive.ui.components.PlaylistCard
import com.asmusic.expressive.ui.components.SectionHeader
import com.asmusic.expressive.ui.components.ShapedPanel
import com.asmusic.expressive.ui.components.TrackRow
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.LocalBottomOverlayInset
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.SearchUiResult
import com.asmusic.expressive.ui.registry.LocalExpressiveRegistries
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SearchScreen(controller: AppController) {
    val catalog = controller.ports.catalog
    val registries = LocalExpressiveRegistries.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var history by remember { mutableStateOf(catalog.searchHistory()) }
    var result by remember { mutableStateOf<SearchUiResult?>(null) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var requestId by remember { mutableIntStateOf(0) }

    fun performSearch(
        raw: String,
        userInitiated: Boolean,
    ) {
        val q = raw.trim()
        if (q.isEmpty()) return
        if (userInitiated) {
            query = q
            focusManager.clearFocus()
            keyboard?.hide()
            runCatching { catalog.recordSearch(q) }
            history = catalog.searchHistory()
        }
        submitted = q
        loading = true
        error = null
        result = null
        val token = ++requestId
        scope.launch {
            runCatching { catalog.search(q) }
                .onSuccess { value ->
                    if (token == requestId) {
                        result = value
                        loading = false
                    }
                }.onFailure { throwable ->
                    if (token == requestId) {
                        error = throwable.message ?: "搜索失败"
                        loading = false
                    }
                }
        }
    }

    fun submit(raw: String) = performSearch(raw, userInitiated = true)

    // Typing settles for 350ms before the query is sent; newer input cancels the pending delay
    // and requestId drops responses that belong to older queries.
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.isEmpty()) {
            if (submitted.isNotBlank() || result != null || loading || error != null) {
                requestId++
                submitted = ""
                loading = false
                error = null
                result = null
            }
            return@LaunchedEffect
        }
        if (q == submitted) return@LaunchedEffect
        delay(350)
        performSearch(q, userInitiated = false)
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = controller::back) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "返回")
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                placeholder = { Text("搜索歌曲、歌手、专辑") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(onClick = { submit(query) }) {
                                Icon(Icons.Rounded.Search, contentDescription = "搜索")
                            }
                            IconButton(onClick = { query = "" }) {
                                Icon(Icons.Rounded.Close, contentDescription = "清空输入")
                            }
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { submit(query) }),
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = AppSpacing.sm, bottom = 112.dp + LocalBottomOverlayInset.current),
            verticalArrangement = Arrangement.spacedBy(AppSpacing.sm),
        ) {
            when {
                submitted.isBlank() -> {
                    if (history.isEmpty()) {
                        item(key = "hint") {
                            EmptyBlock(
                                title = "想听点什么？",
                                body = "输入歌曲、歌手或专辑名，按键盘上的搜索键开始查找。搜索记录只保存在本机。",
                            )
                        }
                    } else {
                        item(key = "history-header") {
                            SectionHeader(
                                title = "最近搜索",
                                actionLabel = "清空",
                                onAction = {
                                    runCatching { catalog.clearSearchHistory() }
                                    history = emptyList()
                                },
                            )
                        }
                        item(key = "history") {
                            FlowRow(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                history.forEach { term ->
                                    // 标准 InputChip：8dp 圆角矩形、32dp 高、18dp 尾部图标，
                                    // 与知识库 chips 规范一致，不再使用 MaterialShapes 异形。
                                    InputChip(
                                        selected = false,
                                        onClick = { submit(term) },
                                        label = {
                                            Text(
                                                text = term,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        },
                                        modifier = Modifier.widthIn(min = 88.dp),
                                        trailingIcon = {
                                            Box(
                                                modifier =
                                                    Modifier
                                                        .clickable {
                                                            runCatching { catalog.removeSearchHistory(term) }
                                                            history = catalog.searchHistory()
                                                        }.size(InputChipDefaults.Height),
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "移除 $term",
                                                    modifier = Modifier.size(InputChipDefaults.IconSize),
                                                )
                                            }
                                        },
                                        border =
                                            InputChipDefaults.inputChipBorder(
                                                enabled = true,
                                                selected = false,
                                                borderColor = MaterialTheme.colorScheme.outline,
                                            ),
                                    )
                                }
                            }
                        }
                    }
                }

                loading -> {
                    item(key = "loading") { LoadingBlock("正在搜索“$submitted”") }
                }

                error != null -> {
                    item(key = "error") {
                        ErrorBlock(message = error ?: "", onRetry = { submit(submitted) })
                    }
                }

                result != null -> {
                    val data = result!!
                    if (data.warnings.isNotEmpty()) {
                        item(key = "warnings") {
                            ShapedPanel(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                                shape = ExpressiveShapes.container("search-warnings"),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                            ) {
                                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    data.warnings.forEach { warning ->
                                        Text(
                                            warning,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                    }
                    if (data.isEmpty) {
                        item(key = "empty") {
                            EmptyBlock(
                                title = "没有找到“$submitted”",
                                body = "试试更短的关键词，或确认对应平台已经登录。",
                            )
                        }
                    }
                    if (data.songs.isNotEmpty()) {
                        item(key = "songs-header") {
                            SectionHeader(
                                title = "歌曲 · ${data.songs.size}",
                                actionLabel = "播放",
                                onAction = { controller.playAll(data.songs) },
                            )
                        }
                        items(data.songs, key = { "song-${it.key}" }) { track ->
                            TrackRow(
                                track = track,
                                onClick = { controller.playFrom(data.songs, track) },
                            )
                        }
                    }
                    if (data.artists.isNotEmpty()) {
                        item(key = "artists-header") { SectionHeader("歌手") }
                        item(key = "artists") {
                            LazyRow(
                                contentPadding = PaddingValues(horizontal = AppSpacing.md),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                            ) {
                                items(data.artists, key = { it.stableKey }) { artist ->
                                    Column(
                                        modifier =
                                            Modifier
                                                .width(92.dp)
                                                .clickable { controller.push(AppRoute.ArtistDetail(artist)) },
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        CoverArt(
                                            url = artist.avatarUrl,
                                            contentDescription = "${artist.name} 头像",
                                            modifier = Modifier.size(80.dp),
                                            shape = ExpressiveShapes.avatar(artist.stableKey).toExpressiveShape(),
                                            edgeDp = 256,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            artist.name,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (artist.subtitle.isNotBlank()) {
                                            Text(
                                                artist.subtitle,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (data.albums.isNotEmpty()) {
                        item(key = "albums-header") { SectionHeader("专辑") }
                        items(
                            data.albums.chunked(2),
                            key = { row -> "albums-${row.joinToString("|") { it.stableKey }}" },
                        ) { row ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = AppSpacing.md),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                row.forEach { album ->
                                    PlaylistCard(
                                        playlist = album,
                                        modifier = Modifier.weight(1f),
                                        onClick = { controller.push(AppRoute.AlbumDetail(album)) },
                                        badges = registries.badges.badgesFor(album.toBadgeSubject()),
                                    )
                                }
                                if (row.size == 1) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}
