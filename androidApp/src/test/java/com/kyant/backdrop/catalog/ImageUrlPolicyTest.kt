package com.kyant.backdrop.catalog

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageUrlPolicyTest {
    @Test
    fun upgradesHttpImageUrlsToHttps() {
        assertEquals(
            "https://p2.music.126.net/avatar.jpg",
            normalizeRemoteImageUrl("http://p2.music.126.net/avatar.jpg"),
        )
        assertEquals(
            "https://imge.kugou.com/stdmusic/400/cover.jpg",
            normalizeRemoteImageUrl("HTTP://imge.kugou.com/stdmusic/400/cover.jpg"),
        )
    }

    @Test
    fun keepsHttpsAndNonHttpUrlsUnchanged() {
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R300x300.jpg",
            normalizeRemoteImageUrl("  https://y.gtimg.cn/music/photo_new/T002R300x300.jpg  "),
        )
        assertEquals("file:///tmp/cover.jpg", normalizeRemoteImageUrl("file:///tmp/cover.jpg"))
        assertEquals("", normalizeRemoteImageUrl(""))
    }
}
