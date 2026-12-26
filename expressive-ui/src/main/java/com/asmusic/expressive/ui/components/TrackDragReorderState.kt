package com.asmusic.expressive.ui.components

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/** 详情页歌曲行在 LazyColumn 中的稳定 key 前缀（`detail-<trackKey>`）。 */
internal const val TRACK_ITEM_KEY_PREFIX: String = "detail-"

// 手指需累计移动超过该像素才视为真正开始拖动；用于过滤长按保持期间的系统抖动。
private const val DRAG_ACTIVATION_PX: Float = 8f

// 相邻槽位换位滞回（相对行高）：越过分界后需再深入约 12% 行高才换位，换位后需反向越过对称距离才换回。
private const val SWAP_HYSTERESIS: Float = 0.25f

/** 长按拖动排序的纯逻辑：只做位置搬运与命中测试，便于单测。 */
object DragReorderPolicy {
    /** 把 [key] 移到 [targetKey] 当前所在的位置；任一项不存在或位置相同时保持原顺序。 */
    fun moveKey(
        order: List<String>,
        key: String,
        targetKey: String,
    ): List<String> {
        val from = order.indexOf(key)
        val to = order.indexOf(targetKey)
        if (from < 0 || to < 0 || from == to) return order
        return order.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** 返回纵向坐标 [pointerY] 命中的歌曲 key；不在任何歌曲行内返回 null。 */
    fun targetKeyAt(
        slots: List<TrackDragSlot>,
        pointerY: Float,
    ): String? = slots.firstOrNull { pointerY >= it.top && pointerY < it.bottom }?.key

    /**
     * 拖动时的目标歌曲：优先命中指针所在行；落在行间距或列表头尾时取纵向距离最近的行，
     * 避免拖到表头/底部留白时目标丢失，导致拖动占位行被回收或列表停住不动。
     */
    fun targetKeyForDrag(
        slots: List<TrackDragSlot>,
        pointerY: Float,
    ): String? {
        if (slots.isEmpty()) return null
        slots.firstOrNull { pointerY >= it.top && pointerY < it.bottom }?.let { return it.key }
        return slots.minByOrNull { slot -> abs(pointerY - (slot.top + slot.bottom) / 2f) }?.key
    }

    /**
     * 自动滚动速度（px/帧）：仅顶部三分之一与底部三分之一触发，中间三分之一不滚动；
     * 进入触发区后立即有最小滚动速度，越靠近列表边缘越快，到边缘达到 [maxStep]。
     */
    fun autoScrollSpeed(
        pointerY: Float,
        viewportTop: Float,
        viewportBottom: Float,
        maxStep: Float,
    ): Float {
        val height = viewportBottom - viewportTop
        if (height <= 0f || maxStep <= 0f) return 0f
        val zone = height / 3f
        val topTrigger = viewportTop + zone
        val bottomTrigger = viewportBottom - zone
        return when {
            pointerY < topTrigger -> {
                val ratio = ((topTrigger - pointerY) / zone).coerceIn(0f, 1f)
                -maxStep * (MIN_SCROLL_FRACTION + (1f - MIN_SCROLL_FRACTION) * ratio)
            }

            pointerY > bottomTrigger -> {
                val ratio = ((pointerY - bottomTrigger) / zone).coerceIn(0f, 1f)
                maxStep * (MIN_SCROLL_FRACTION + (1f - MIN_SCROLL_FRACTION) * ratio)
            }

            else -> {
                0f
            }
        }
    }

    /**
     * 拖动项卡片中心是否已经足够越过当前槽位、值得换到目标槽位。
     * 加入 [deadband] 滞回，避免在相邻槽位分界线附近来回抖动换位。
     */
    fun shouldSwapToTarget(
        cardCenter: Float,
        ownCenter: Float,
        targetCenter: Float,
        deadband: Float,
    ): Boolean = abs(cardCenter - targetCenter) + deadband < abs(cardCenter - ownCenter)

    private const val MIN_SCROLL_FRACTION = 0.08f
}

data class TrackDragSlot(
    val key: String,
    val top: Int,
    val bottom: Int,
)

/**
 * 长按拖动排序状态：按 LazyColumn 可见行位置计算目标槽位，拖动行跟随手指、其余行实时让位；
 * 拖到列表上下边缘时自动滚动；松手后把新顺序交给调用方提交。状态本身不发起网络请求。
 */
@Stable
class TrackDragReorderState(
    val listState: LazyListState,
    private val scope: CoroutineScope,
    private val onPickUp: () -> Unit,
    private val onStep: () -> Unit,
    private val onDrop: () -> Unit = {},
) {
    var draggingKey by mutableStateOf<String?>(null)
        private set
    var pointerWindowY by mutableFloatStateOf(0f)
        private set
    var listWindowTop by mutableFloatStateOf(0f)
    val orderedKeys: SnapshotStateList<String> = mutableStateListOf()

    private var dragStartOrder: List<String> = emptyList()
    private var autoScrollJob: Job? = null

    // 长按刚触发时手指还未真正移动：此时不启动自动滚动和目标换位，避免按住不动就自动滚走并乱序。
    private var dragActivated: Boolean = false
    private var accumulatedDragY: Float = 0f

    /** 按下时手指相对被拖行顶部的距离，拖动全程保持该抓取点跟手，避免触发瞬间行跳到指尖中心。 */
    var grabOffsetY: Float = 0f
        private set
    private var draggedRowHeight: Int = 1

    /** 被拖行当前应处的窗口纵坐标（未缩放时的行顶部）。 */
    fun draggedTopWindowY(): Float = pointerWindowY - grabOffsetY

    /** 没有拖动时把外部最新顺序同步进来（刷新、上移下移后）。 */
    fun sync(keys: List<String>) {
        if (draggingKey != null) return
        if (orderedKeys.toList() != keys) {
            orderedKeys.clear()
            orderedKeys.addAll(keys)
        }
    }

    fun beginDrag(
        key: String,
        localY: Float,
        currentOrder: List<String>,
    ) {
        if (orderedKeys.toList() != currentOrder) {
            orderedKeys.clear()
            orderedKeys.addAll(currentOrder)
        }
        dragStartOrder = currentOrder
        draggingKey = key
        val item =
            listState.layoutInfo.visibleItemsInfo
                .firstOrNull { it.key == "$TRACK_ITEM_KEY_PREFIX$key" }
        val itemOffset = item?.offset ?: 0
        draggedRowHeight = item?.size?.coerceAtLeast(1) ?: 1
        grabOffsetY = localY
        dragActivated = false
        accumulatedDragY = 0f
        pointerWindowY = listWindowTop + itemOffset + localY
        onPickUp()
        startAutoScroll(key)
    }

    /** 按本次拖动增量移动手指的窗口纵坐标；拖拽行绘制时跟随该坐标。 */
    fun dragBy(
        key: String,
        deltaY: Float,
    ) {
        if (draggingKey != key) return
        pointerWindowY += deltaY
        accumulatedDragY += abs(deltaY)
        if (accumulatedDragY >= DRAG_ACTIVATION_PX) dragActivated = true
        if (dragActivated) updateTarget(key)
    }

    /** 结束 [key] 的拖动并返回发生变化的顺序；不是当前被拖行或顺序未变化时返回 null。 */
    fun finishDrag(key: String): List<String>? {
        if (draggingKey != key) return null
        val changed = orderedKeys.toList().takeIf { it != dragStartOrder }
        clearDrag()
        if (changed != null) onDrop()
        return changed
    }

    /** 仅当被取消的手势属于当前被拖行时才回滚顺序；其他行滑出屏幕等取消事件不得中断正在进行的拖动。 */
    fun cancelDrag(key: String) {
        if (draggingKey != key) return
        val anchorIndex = listState.firstVisibleItemIndex
        val anchorOffset = listState.firstVisibleItemScrollOffset
        orderedKeys.clear()
        orderedKeys.addAll(dragStartOrder)
        // 取消时把被拖行放回原位置；若继续让列表按被拖行 key 锚定，视口会跳到被拖行原来所在的远端。
        listState.requestScrollToItem(anchorIndex, anchorOffset)
        clearDrag()
    }

    private fun clearDrag() {
        draggingKey = null
        autoScrollJob?.cancel()
        autoScrollJob = null
    }

    private fun startAutoScroll(key: String) {
        autoScrollJob?.cancel()
        autoScrollJob =
            scope.launch {
                while (draggingKey == key) {
                    autoScrollStep(key)
                    withFrameNanos { }
                }
            }
    }

    private suspend fun autoScrollStep(key: String) {
        if (!dragActivated) return
        val info = listState.layoutInfo
        val rowHeight = draggedRowHeight.coerceAtLeast(1)
        val pointerInViewport = pointerWindowY - listWindowTop
        val maxStep = rowHeight * 0.16f
        val speed =
            DragReorderPolicy.autoScrollSpeed(
                pointerY = pointerInViewport,
                viewportTop = info.viewportStartOffset.toFloat(),
                viewportBottom = info.viewportEndOffset.toFloat(),
                maxStep = maxStep,
            )
        if (speed == 0f) return
        val currentIndex = orderedKeys.indexOf(key)
        // 已拖到歌曲列表首/尾索引时停止滚动：避免继续滚过被拖项后槽位从指尖滑走又反向换位形成来回抖动。
        if (speed < 0f && (currentIndex <= 0 || !listState.canScrollBackward)) return
        if (speed > 0f && (currentIndex >= orderedKeys.lastIndex || !listState.canScrollForward)) return
        val consumed = listState.scrollBy(speed)
        if (consumed != 0f) updateTarget(key)
    }

    private fun updateTarget(key: String) {
        val slots = visibleTrackSlots(listState.layoutInfo.visibleItemsInfo)
        if (slots.isEmpty()) return
        val ownSlot = slots.firstOrNull { it.key == key }
        val rowHeight = (ownSlot?.bottom?.minus(ownSlot.top) ?: draggedRowHeight).toFloat().coerceAtLeast(1f)
        val cardCenterInList = draggedTopWindowY() + rowHeight / 2f - listWindowTop
        val target =
            if (ownSlot != null) {
                val otherSlots = slots.filter { it.key != key }
                val candidate = DragReorderPolicy.targetKeyForDrag(otherSlots, cardCenterInList) ?: return
                val targetSlot = otherSlots.firstOrNull { it.key == candidate } ?: return
                val ownCenter = (ownSlot.top + ownSlot.bottom) / 2f
                val targetCenter = (targetSlot.top + targetSlot.bottom) / 2f
                if (!DragReorderPolicy.shouldSwapToTarget(cardCenterInList, ownCenter, targetCenter, rowHeight * SWAP_HYSTERESIS)) {
                    return
                }
                candidate
            } else {
                DragReorderPolicy.targetKeyForDrag(slots.filter { it.key != key }, cardCenterInList) ?: return
            }
        val current = orderedKeys.toList()
        val next = DragReorderPolicy.moveKey(current, key, target)
        if (next != current) {
            val anchorIndex = listState.firstVisibleItemIndex
            val anchorOffset = listState.firstVisibleItemScrollOffset
            orderedKeys.clear()
            orderedKeys.addAll(next)
            // 列表重排时 Compose 默认会按“首个可见项 key”重新锚定滚动位置，首项位置被换动时视口会瞬间跳一行，
            // 与自动滚动叠加后造成卡片与槽位来回抖动；这里显式保持当前视口 index/offset 不随重排漂移。
            listState.requestScrollToItem(anchorIndex, anchorOffset)
            onStep()
        }
    }

    private fun visibleTrackSlots(items: List<LazyListItemInfo>): List<TrackDragSlot> =
        items.mapNotNull { item ->
            val raw = item.key as? String ?: return@mapNotNull null
            if (!raw.startsWith(TRACK_ITEM_KEY_PREFIX)) return@mapNotNull null
            TrackDragSlot(
                key = raw.removePrefix(TRACK_ITEM_KEY_PREFIX),
                top = item.offset,
                bottom = item.offset + item.size,
            )
        }
}

@Composable
internal fun rememberTrackDragReorderState(
    listState: LazyListState,
    scope: CoroutineScope,
    onPickUp: () -> Unit,
    onStep: () -> Unit,
    onDrop: () -> Unit = {},
): TrackDragReorderState = remember(listState, scope) { TrackDragReorderState(listState, scope, onPickUp, onStep, onDrop) }
