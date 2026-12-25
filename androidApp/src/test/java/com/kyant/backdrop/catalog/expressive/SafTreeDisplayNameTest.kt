package com.kyant.backdrop.catalog.expressive

import org.junit.Assert.assertEquals
import org.junit.Test

class SafTreeDisplayNameTest {
    @Test
    fun usesLastDecodedPathSegmentAsFolderName() {
        assertEquals(
            "Music",
            SafTreeDisplayName.fromTreeUri(
                "content://com.android.externalstorage.documents/tree/primary%3AMusic",
            ),
        )
        assertEquals(
            "Albums",
            SafTreeDisplayName.fromTreeUri(
                "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FAlbums",
            ),
        )
        assertEquals(
            "现场 2024",
            SafTreeDisplayName.fromTreeUri(
                "content://com.android.externalstorage.documents/tree/primary%3AMusic%2F%E7%8E%B0%E5%9C%BA%202024/document/primary%3AMusic%2F%E7%8E%B0%E5%9C%BA%202024",
            ),
        )
    }

    @Test
    fun mapsRootsAndMalformedUrisToReadableFallbacks() {
        assertEquals(
            "内部存储",
            SafTreeDisplayName.fromTreeUri("content://com.android.externalstorage.documents/tree/primary%3A"),
        )
        assertEquals("文件夹歌单", SafTreeDisplayName.fromTreeUri("not-a-tree-uri"))
        assertEquals("文件夹歌单", SafTreeDisplayName.fromTreeUri("content://authority/tree/"))
    }
}
