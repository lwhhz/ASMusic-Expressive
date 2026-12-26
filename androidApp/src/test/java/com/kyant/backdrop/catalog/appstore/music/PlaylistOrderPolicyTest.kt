package com.kyant.backdrop.catalog.appstore.music

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaylistOrderPolicyTest {
    @Test
    fun mergeOrderReordersLoadedTracksAndKeepsUnloadedSlots() {
        val cloud = listOf(1L, 2L, 3L, 4L)
        val loadedNewOrder = listOf(4L, 1L, 3L)

        assertEquals(listOf(4L, 2L, 1L, 3L), PlaylistOrderPolicy.mergeOrder(cloud, loadedNewOrder))
    }

    @Test
    fun mergeOrderSupportsFullReorder() {
        val cloud = listOf(1L, 2L, 3L, 4L)
        assertEquals(listOf(4L, 3L, 2L, 1L), PlaylistOrderPolicy.mergeOrder(cloud, listOf(4L, 3L, 2L, 1L)))
    }

    @Test
    fun mergeOrderIgnoresUnknownLoadedIdsAndEmptyInputs() {
        val cloud = listOf(1L, 2L, 3L)
        assertEquals(listOf(3L, 2L, 1L), PlaylistOrderPolicy.mergeOrder(cloud, listOf(3L, 99L, 1L)))
        assertEquals(cloud, PlaylistOrderPolicy.mergeOrder(cloud, emptyList()))
        assertEquals(emptyList<Long>(), PlaylistOrderPolicy.mergeOrder(emptyList(), listOf(1L)))
        assertEquals(cloud, PlaylistOrderPolicy.mergeOrder(cloud, listOf(99L)))
    }
}
