@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package com.asmusic.expressive.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.toShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.asmusic.expressive.ui.design.AppSpacing
import com.asmusic.expressive.ui.design.ExpressiveShapes
import com.asmusic.expressive.ui.design.toExpressiveShape
import com.asmusic.expressive.ui.port.CommentPageUi
import com.asmusic.expressive.ui.port.CommentUi
import com.asmusic.expressive.ui.port.CommentsPort
import com.asmusic.expressive.ui.port.TrackUi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class CommentSortUi(
    val label: String,
) {
    Recommended("推荐"),
    Hottest("最热"),
    Latest("最新"),
}

/**
 * Full song comment sheet: recommendation/hottest/latest sorting, pagination, like/unlike,
 * threaded replies, publish, delete own comment and a login-aware composer.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(
    track: TrackUi,
    comments: CommentsPort,
    onDismiss: () -> Unit,
    onLogin: () -> Unit,
    onMessage: (String) -> Unit,
) {
    val loggedIn = comments.isLoggedIn
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val listState = rememberLazyListState()

    var sort by rememberSaveable(track.key) { mutableStateOf(CommentSortUi.Recommended) }
    var hotComments by remember(track.key) { mutableStateOf<List<CommentUi>>(emptyList()) }
    var latestComments by remember(track.key) { mutableStateOf<List<CommentUi>>(emptyList()) }
    var total by remember(track.key) { mutableIntStateOf(0) }
    var loading by remember(track.key) { mutableStateOf(true) }
    var loadingMore by remember(track.key) { mutableStateOf(false) }
    var hasMore by remember(track.key) { mutableStateOf(false) }
    var error by remember(track.key) { mutableStateOf<String?>(null) }
    var refreshKey by remember(track.key) { mutableIntStateOf(0) }

    var threadParent by remember(track.key) { mutableStateOf<CommentUi?>(null) }
    var replies by remember(track.key) { mutableStateOf<List<CommentUi>>(emptyList()) }
    var repliesLoading by remember(track.key) { mutableStateOf(false) }
    var repliesError by remember(track.key) { mutableStateOf<String?>(null) }
    var repliesTotal by remember(track.key) { mutableIntStateOf(0) }
    var composerReply by remember(track.key) { mutableStateOf<CommentUi?>(null) }
    var input by rememberSaveable(track.key) { mutableStateOf("") }
    var sending by remember(track.key) { mutableStateOf(false) }
    var pendingDelete by remember(track.key) { mutableStateOf<CommentUi?>(null) }

    fun updateComment(updated: CommentUi) {
        hotComments = hotComments.map { if (it.id == updated.id) updated else it }
        latestComments = latestComments.map { if (it.id == updated.id) updated else it }
        replies = replies.map { if (it.id == updated.id) updated else it }
        if (threadParent?.id == updated.id) threadParent = updated
        if (composerReply?.id == updated.id) composerReply = updated
    }

    fun removeComment(commentId: Long) {
        hotComments = hotComments.filterNot { it.id == commentId }
        latestComments = latestComments.filterNot { it.id == commentId }
        replies = replies.filterNot { it.id == commentId }
        if (composerReply?.id == commentId) composerReply = null
        if (threadParent?.id == commentId) {
            threadParent = null
            composerReply = null
        }
    }

    fun openThread(parent: CommentUi) {
        threadParent = parent
        composerReply = null
        replies = emptyList()
        repliesError = null
    }

    LaunchedEffect(track.key, refreshKey) {
        loading = true
        error = null
        val page =
            try {
                comments.page(track, 0, PAGE_SIZE)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                CommentPageUi(warning = "评论加载失败，请稍后重试")
            }
        hotComments = page.hotComments
        latestComments = page.comments
        total = page.total
        hasMore = page.hasMore
        error = page.warning.takeIf { page.comments.isEmpty() && page.hotComments.isEmpty() }
        loading = false
    }

    LaunchedEffect(track.key, threadParent?.id, refreshKey) {
        val parent = threadParent ?: return@LaunchedEffect
        repliesLoading = true
        repliesError = null
        val page =
            try {
                comments.replies(track, parent.id, 0, REPLY_PAGE_SIZE)
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (_: Throwable) {
                CommentPageUi(warning = "回复加载失败，请稍后重试")
            }
        replies = page.comments
        repliesTotal = page.total.coerceAtLeast(page.comments.size)
        repliesError = page.warning.takeIf { page.comments.isEmpty() }
        repliesLoading = false
    }

    fun loadMore() {
        if (loadingMore || !hasMore || loading) return
        scope.launch {
            loadingMore = true
            val page =
                try {
                    comments.page(track, latestComments.size, PAGE_SIZE)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    CommentPageUi(warning = "加载更多评论失败")
                }
            val merged = (latestComments + page.comments).distinctBy { it.id }
            latestComments = merged
            if (page.hotComments.isNotEmpty() && hotComments.isEmpty()) hotComments = page.hotComments
            total = maxOf(total, page.total)
            hasMore = page.hasMore
            if (page.warning != null) onMessage(page.warning)
            loadingMore = false
        }
    }

    fun toggleLike(comment: CommentUi) {
        if (!loggedIn) {
            onMessage("请先登录网易云音乐后再点赞")
            return
        }
        val next =
            comment.copy(
                likedByMe = !comment.likedByMe,
                liked = (comment.liked + if (comment.likedByMe) -1 else 1).coerceAtLeast(0),
            )
        updateComment(next)
        scope.launch {
            val result =
                try {
                    comments.like(track, comment.id, next.likedByMe)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            if (result?.ok == true) {
                result.comment?.let(::updateComment)
            } else {
                updateComment(comment)
                onMessage(result?.message ?: "点赞失败，请稍后再试")
            }
        }
    }

    fun send() {
        val text = input.trim()
        if (text.isBlank() || sending) return
        if (!loggedIn) {
            onMessage("请先登录网易云音乐后再发表评论")
            return
        }
        val target = composerReply ?: threadParent
        sending = true
        scope.launch {
            val result =
                try {
                    comments.post(track, text, target)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            if (result?.ok == true) {
                input = ""
                focusManager.clearFocus()
                val posted = result.comment
                if (target == null) {
                    if (posted != null) {
                        latestComments = listOf(posted) + latestComments.filterNot { it.id == posted.id }
                    } else {
                        refreshKey++
                    }
                    total += 1
                    onMessage("评论已发布")
                } else {
                    val parent = threadParent ?: target
                    val reply = posted ?: CommentUi(0, "我", content = text, time = "刚刚")
                    replies = replies + reply
                    repliesTotal += 1
                    val updatedParent = parent.copy(replyCount = parent.replyCount + 1)
                    updateComment(updatedParent)
                    threadParent = updatedParent
                    composerReply = null
                    latestComments =
                        latestComments.map { if (it.id == updatedParent.id) updatedParent else it }
                    onMessage("回复已发布")
                }
            } else {
                onMessage(result?.message ?: "发表评论失败，请稍后再试")
            }
            sending = false
        }
    }

    fun confirmDelete(comment: CommentUi) {
        scope.launch {
            val result =
                try {
                    comments.delete(track, comment.id)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    null
                }
            if (result?.ok == true) {
                val parentBefore = threadParent
                val isReplyDelete = parentBefore != null && comment.id != parentBefore.id
                removeComment(comment.id)
                if (isReplyDelete && parentBefore != null) {
                    repliesTotal = (repliesTotal - 1).coerceAtLeast(0)
                    val updatedParent = parentBefore.copy(replyCount = (parentBefore.replyCount - 1).coerceAtLeast(0))
                    updateComment(updatedParent)
                    threadParent = updatedParent
                } else {
                    total = (total - 1).coerceAtLeast(0)
                }
                onMessage("评论已删除")
            } else {
                onMessage(result?.message ?: "删除失败，请稍后再试")
            }
            pendingDelete = null
        }
    }

    val visibleComments =
        remember(sort, hotComments, latestComments) {
            when (sort) {
                CommentSortUi.Recommended -> (hotComments + latestComments).distinctBy { it.id }
                CommentSortUi.Hottest -> (hotComments + latestComments).distinctBy { it.id }.sortedByDescending { it.liked }
                CommentSortUi.Latest -> latestComments.sortedByDescending { it.timeMs }
            }
        }

    // Do NOT put a height modifier on ModalBottomSheet itself: the sheet surface is anchored
    // from the top of its dialog window, so `fillMaxHeight(0.94f)` leaves a transparent strip
    // at the bottom and makes the panel look like it is floating above the scrim. Let the sheet
    // wrap its content; the inner column owns the 92% height while the surface still sits flush
    // on the bottom edge (and extends behind the navigation bar, with content padded above it).
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        contentWindowInsets = { WindowInsets(0, 0, 0, 0) },
    ) {
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.92f)
                    .imePadding()
                    .navigationBarsPadding(),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (threadParent != null) {
                    IconButton(
                        onClick = {
                            threadParent = null
                            composerReply = null
                        },
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "返回全部评论")
                    }
                } else {
                    Spacer(Modifier.width(16.dp))
                }
                Column(Modifier.weight(1f)) {
                    Text(
                        text = if (threadParent == null) "评论" else "回复",
                        style = MaterialTheme.typography.titleLargeEmphasized,
                    )
                    val threadCount =
                        repliesTotal.coerceAtLeast(threadParent?.replyCount ?: 0).coerceAtLeast(replies.size)
                    Text(
                        text =
                            if (threadParent == null) {
                                if (total > 0) "$total 条评论" else "还没有评论"
                            } else {
                                "回复 @${threadParent?.user.orEmpty()} · $threadCount 条回复"
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "关闭评论")
                }
            }
            if (threadParent == null) {
                ExpressiveSegmentedControl(
                    options = CommentSortUi.entries.map { it to it.label },
                    selected = sort,
                    onSelect = { sort = it },
                    modifier =
                        Modifier
                            .align(Alignment.CenterHorizontally)
                            .widthIn(max = 420.dp)
                            .padding(horizontal = AppSpacing.md, vertical = 2.dp),
                )
            }
            HorizontalDivider(Modifier.padding(top = 4.dp))

            when {
                threadParent != null -> {
                    val parent = threadParent ?: return@Column
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(bottom = 8.dp),
                    ) {
                        item(key = "parent-${parent.id}") {
                            CommentRow(
                                comment = parent,
                                currentUserId = comments.currentUserId,
                                showDelete = parent.userId != 0L && parent.userId == comments.currentUserId,
                                onLike = { toggleLike(parent) },
                                onReply = {
                                    composerReply = null
                                    runCatching { focusRequester.requestFocus() }
                                },
                                onDelete = { pendingDelete = parent },
                            )
                        }
                        item(key = "reply-divider") {
                            HorizontalDivider(Modifier.padding(horizontal = AppSpacing.md))
                        }
                        when {
                            repliesLoading -> {
                                item(key = "replies-loading") {
                                    Box(
                                        modifier = Modifier.fillParentMaxWidth().fillParentMaxHeight(0.4f),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                            }

                            repliesError != null && replies.isEmpty() -> {
                                item(key = "replies-error") {
                                    Box(
                                        modifier = Modifier.fillParentMaxWidth().fillParentMaxHeight(0.4f),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SheetMessage(
                                            message = repliesError.orEmpty(),
                                            actionLabel = "重试",
                                            onAction = { refreshKey++ },
                                        )
                                    }
                                }
                            }

                            replies.isEmpty() -> {
                                item(key = "replies-empty") {
                                    Box(
                                        modifier = Modifier.fillParentMaxWidth().fillParentMaxHeight(0.5f),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SheetMessage("还没有回复，来说两句吧")
                                    }
                                }
                            }

                            else -> {
                                items(replies, key = { "reply-${it.id}" }) { reply ->
                                    val repeatsParentQuote =
                                        reply.replyToUser == parent.user &&
                                            reply.replyToContent?.trim() == parent.content.trim()
                                    CommentRow(
                                        comment = reply,
                                        currentUserId = comments.currentUserId,
                                        showDelete = reply.userId != 0L && reply.userId == comments.currentUserId,
                                        hideQuote = repeatsParentQuote,
                                        onClick = {
                                            composerReply = reply
                                            runCatching { focusRequester.requestFocus() }
                                        },
                                        onLike = { toggleLike(reply) },
                                        onReply = {
                                            composerReply = reply
                                            runCatching { focusRequester.requestFocus() }
                                        },
                                        onDelete = { pendingDelete = reply },
                                    )
                                    HorizontalDivider(Modifier.padding(horizontal = AppSpacing.md))
                                }
                            }
                        }
                    }
                }

                loading -> {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }

                error != null && visibleComments.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        SheetMessage(
                            message = error.orEmpty(),
                            actionLabel = "重试",
                            onAction = { refreshKey++ },
                        )
                    }
                }

                visibleComments.isEmpty() -> {
                    Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                        SheetMessage("还没有评论，来抢第一个沙发吧")
                    }
                }

                else -> {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxWidth().weight(1f),
                        contentPadding = PaddingValues(bottom = 8.dp),
                    ) {
                        items(visibleComments, key = { "comment-${it.id}" }) { comment ->
                            CommentRow(
                                comment = comment,
                                currentUserId = comments.currentUserId,
                                showDelete = comment.userId != 0L && comment.userId == comments.currentUserId,
                                onClick = { openThread(comment) },
                                onLike = { toggleLike(comment) },
                                onReply = { openThread(comment) },
                                onDelete = { pendingDelete = comment },
                            )
                            HorizontalDivider(Modifier.padding(horizontal = AppSpacing.md))
                        }
                        if (hasMore) {
                            item(key = "load-more") {
                                Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                    TextButton(onClick = ::loadMore, enabled = !loadingMore) {
                                        if (loadingMore) {
                                            CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                                            Spacer(Modifier.width(8.dp))
                                        }
                                        Text(if (loadingMore) "正在加载" else "加载更多评论")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider()
            val activeReply = composerReply ?: threadParent
            val specificReply = composerReply?.takeIf { it.id != threadParent?.id }
            Column(Modifier.fillMaxWidth().padding(horizontal = AppSpacing.sm, vertical = 6.dp)) {
                if (specificReply != null) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "回复 @${specificReply.user}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        TextButton(
                            onClick = {
                                composerReply = null
                                focusManager.clearFocus()
                            },
                            contentPadding = PaddingValues(horizontal = 8.dp),
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("取消回复")
                        }
                    }
                }
                if (!loggedIn) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "登录网易云音乐后参与评论",
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = onLogin,
                            modifier = Modifier.heightIn(min = 48.dp),
                        ) {
                            Text("去登录")
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        OutlinedTextField(
                            value = input,
                            onValueChange = { input = it.take(MAX_COMMENT_LENGTH) },
                            modifier = Modifier.weight(1f).focusRequester(focusRequester),
                            placeholder = {
                                Text(
                                    if (activeReply == null) "写评论…" else "回复 @${activeReply.user}…",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                            minLines = 1,
                            maxLines = 4,
                            shape = RoundedCornerShape(24.dp),
                            enabled = !sending,
                        )
                        Spacer(Modifier.width(4.dp))
                        IconButton(
                            onClick = ::send,
                            enabled = input.isNotBlank() && !sending,
                        ) {
                            if (sending) {
                                CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Send, contentDescription = "发送评论")
                            }
                        }
                    }
                    if (input.isNotEmpty()) {
                        Text(
                            text = "${input.length}/$MAX_COMMENT_LENGTH",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 16.dp),
                        )
                    }
                }
            }
        }
    }

    pendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("删除这条评论？") },
            text = { Text("删除后无法恢复。") },
            confirmButton = {
                TextButton(onClick = { confirmDelete(target) }) { Text("删除") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun CommentRow(
    comment: CommentUi,
    currentUserId: Long,
    showDelete: Boolean,
    hideQuote: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLike: () -> Unit,
    onReply: () -> Unit,
    onDelete: () -> Unit,
) {
    val content = remember(comment.content) { comment.content.trim() }
    val quoteContent = remember(comment.replyToUser, comment.replyToContent) { comment.replyToContent?.trim() }
    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .then(
                    if (onClick != null) {
                        Modifier.clickable(onClick = onClick)
                    } else {
                        Modifier
                    },
                ).padding(start = AppSpacing.md, end = AppSpacing.xs, top = 10.dp, bottom = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.sm),
    ) {
        CoverArt(
            url = comment.avatarUrl,
            contentDescription = null,
            modifier = Modifier.size(40.dp),
            shape = ExpressiveShapes.avatar("comment-${comment.id}-${comment.user}").toExpressiveShape(),
            edgeDp = 128,
        )
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = if (comment.userId != 0L && comment.userId == currentUserId) "${comment.user}（我）" else comment.user,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                if (comment.time.isNotBlank()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = comment.time,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            if (!hideQuote && comment.replyToUser != null && quoteContent != null) {
                Spacer(Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomEnd = 12.dp, bottomStart = 4.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                ) {
                    Text(
                        text = "回复 @${comment.replyToUser}：$quoteContent",
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CommentTextAction(
                    icon = Icons.Rounded.ChatBubbleOutline,
                    label = if (comment.replyCount > 0) "${comment.replyCount} 条回复" else "回复",
                    onClick = onReply,
                )
                if (showDelete) {
                    CommentTextAction(
                        icon = Icons.Rounded.Delete,
                        label = "删除",
                        onClick = onDelete,
                    )
                }
            }
        }
        CommentLikeAction(
            liked = comment.liked,
            likedByMe = comment.likedByMe,
            onLike = onLike,
        )
    }
}

@Composable
private fun CommentTextAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
) {
    Row(
        modifier =
            Modifier
                .heightIn(min = 36.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun CommentLikeAction(
    liked: Int,
    likedByMe: Boolean,
    onLike: () -> Unit,
) {
    val tint = if (likedByMe) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        modifier =
            Modifier
                .widthIn(min = 48.dp)
                .clip(MaterialShapes.Cookie4Sided.toShape())
                .background(if (likedByMe) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f) else Color.Transparent)
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (likedByMe) "取消点赞" else "点赞",
                    onClick = onLike,
                ).semantics { contentDescription = if (likedByMe) "取消点赞" else "点赞" }
                .padding(horizontal = 8.dp, vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            imageVector = if (likedByMe) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = if (liked > 0) liked.toString() else "赞",
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
        )
    }
}

@Composable
private fun SheetMessage(
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(actionLabel)
            }
        }
    }
}

private const val PAGE_SIZE = 20
private const val REPLY_PAGE_SIZE = 50
private const val MAX_COMMENT_LENGTH = 140
