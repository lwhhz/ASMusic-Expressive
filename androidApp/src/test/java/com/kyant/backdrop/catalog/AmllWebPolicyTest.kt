package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.AmllWebPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AmllWebPolicyTest {
    @Test
    fun onlyBundledIndexIsAllowedInWebView() {
        assertTrue(AmllWebPolicy.isAllowedPageUrl("https://appassets.androidplatform.net/assets/amll/index.html"))
        assertFalse(AmllWebPolicy.isAllowedPageUrl("https://appassets.androidplatform.net/assets/amll/page.js"))
        assertFalse(AmllWebPolicy.isAllowedPageUrl("file:///android_asset/amll/index.html"))
        assertFalse(AmllWebPolicy.isAllowedPageUrl("https://evil.example/index.html"))
    }

    @Test
    fun externalHttpLinksGoToBrowserAndLocalSchemesAreBlocked() {
        assertTrue(AmllWebPolicy.isExternalBrowserUrl("https://example.com/path"))
        assertTrue(AmllWebPolicy.isExternalBrowserUrl("http://example.com"))
        assertFalse(AmllWebPolicy.isExternalBrowserUrl("https://appassets.androidplatform.net/assets/amll/index.html"))
        assertFalse(AmllWebPolicy.isExternalBrowserUrl("file:///sdcard/secret.txt"))
        assertFalse(AmllWebPolicy.isExternalBrowserUrl("javascript:alert(1)"))
        assertFalse(AmllWebPolicy.isExternalBrowserUrl("intent://scan/"))
    }

    @Test
    fun webMessageOriginMatchesLocalAssetOriginOnly() {
        assertTrue(AmllWebPolicy.isAllowedMessageOrigin("https://appassets.androidplatform.net"))
        assertTrue(AmllWebPolicy.isAllowedMessageOrigin("https://appassets.androidplatform.net/"))
        assertFalse(AmllWebPolicy.isAllowedMessageOrigin("https://appassets.androidplatform.net.evil.com"))
        assertFalse(AmllWebPolicy.isAllowedMessageOrigin("http://appassets.androidplatform.net"))
        assertFalse(AmllWebPolicy.isAllowedMessageOrigin("file://"))
        assertFalse(AmllWebPolicy.isAllowedMessageOrigin(null))
    }

    @Test
    fun seekMessagesAndFallbackPathsAreStrictlyParsed() {
        assertEquals(1234L, AmllWebPolicy.parseSeekMessage("seek:1234"))
        assertEquals(0L, AmllWebPolicy.parseSeekMessage("seek:0"))
        assertNull(AmllWebPolicy.parseSeekMessage("seek:-1"))
        assertNull(AmllWebPolicy.parseSeekMessage("seek:12.5"))
        assertNull(AmllWebPolicy.parseSeekMessage("seek:999999999999"))
        assertNull(AmllWebPolicy.parseSeekMessage("other:123"))
        assertEquals(
            9876L,
            AmllWebPolicy.parseSeekUrl("https://appassets.androidplatform.net/user/seek/9876"),
        )
        assertNull(AmllWebPolicy.parseSeekUrl("https://appassets.androidplatform.net/user/seek/../secret"))
        assertNull(AmllWebPolicy.parseSeekUrl("https://evil.example/user/seek/9876"))
    }

    @Test
    fun localFontAndCoverNamesRejectTraversal() {
        assertTrue(AmllWebPolicy.isSafeFontFile("imported_123.ttf"))
        assertTrue(AmllWebPolicy.isSafeFontFile("custom.otf"))
        assertFalse(AmllWebPolicy.isSafeFontFile("../secret.ttf"))
        assertFalse(AmllWebPolicy.isSafeFontFile("font.ttf/../../x"))
        assertTrue(AmllWebPolicy.isSafeCoverFile("1a2b3c4d.img"))
        assertFalse(AmllWebPolicy.isSafeCoverFile("../1a2b3c4d.img"))
        assertFalse(AmllWebPolicy.isSafeCoverFile("1a2b3c4d.jpg"))
        assertEquals(
            "https://appassets.androidplatform.net/user/cover/1a2b3c4d.img",
            AmllWebPolicy.coverUrl("1a2b3c4d.img"),
        )
    }
}
