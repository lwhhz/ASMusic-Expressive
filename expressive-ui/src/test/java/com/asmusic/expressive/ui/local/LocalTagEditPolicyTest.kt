package com.asmusic.expressive.ui.local

import com.asmusic.expressive.ui.folder.SafTreeUris
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTagEditPolicyTest {
    private val mediaUri = "content://media/external/audio/media/42"
    private val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
    private val safUri = "$treeUri/document/primary%3AMusic%2Fsong.flac"

    @Test
    fun localMediaStoreAndFileSongsAreEditableWhenNotDownloaded() {
        assertTrue(LocalTagEditPolicy.canEdit("local", isLocal = true, downloaded = false, sourceId = mediaUri))
        assertTrue(
            LocalTagEditPolicy.canEdit("local", isLocal = true, downloaded = false, sourceId = "file:///storage/emulated/0/Music/a.mp3"),
        )
    }

    @Test
    fun onlineSongsAreNeverEditable() {
        assertFalse(LocalTagEditPolicy.canEdit("wy", isLocal = false, downloaded = false, sourceId = mediaUri))
        assertFalse(LocalTagEditPolicy.canEdit("qq", isLocal = false, downloaded = false, sourceId = "0039MnYb0qxYhV"))
        // 即使宿主传错 isLocal，平台不是 local 也拒绝。
        assertFalse(LocalTagEditPolicy.canEdit("wy", isLocal = true, downloaded = false, sourceId = mediaUri))
    }

    @Test
    fun downloadedLocalSongsAreExcluded() {
        assertFalse(LocalTagEditPolicy.canEdit("local", isLocal = true, downloaded = true, sourceId = mediaUri))
        assertFalse(
            LocalTagEditPolicy.canEdit(
                "local",
                isLocal = true,
                downloaded = true,
                sourceId = safUri,
                safAccessible = true,
            ),
        )
    }

    @Test
    fun safDocumentNeedsPersistedTreeAccess() {
        assertFalse(LocalTagEditPolicy.canEdit("local", isLocal = true, downloaded = false, sourceId = safUri))
        assertFalse(
            LocalTagEditPolicy.canEdit(
                "local",
                isLocal = true,
                downloaded = false,
                sourceId = safUri,
                safAccessible = false,
            ),
        )
        assertTrue(
            LocalTagEditPolicy.canEdit(
                "local",
                isLocal = true,
                downloaded = false,
                sourceId = safUri,
                safAccessible = true,
            ),
        )
        // 普通 document URI（不属于任何授权树）即使声明可写也不接受。
        assertFalse(
            LocalTagEditPolicy.canEdit(
                "local",
                isLocal = true,
                downloaded = false,
                sourceId = "content://com.android.providers.downloads.documents/document/msf%3A1",
                safAccessible = true,
            ),
        )
    }

    @Test
    fun treeUriOfDocumentRestoresOnlySafTreeDocuments() {
        assertEquals(treeUri, SafTreeUris.treeUriOfDocument(safUri))
        assertNull(SafTreeUris.treeUriOfDocument(mediaUri))
        assertNull(SafTreeUris.treeUriOfDocument(treeUri))
        assertNull(SafTreeUris.treeUriOfDocument("content://com.android.providers.downloads.documents/document/msf%3A1"))
    }

    @Test
    fun blankOrUnknownSourceIsNotEditable() {
        assertFalse(LocalTagEditPolicy.canEdit("local", isLocal = true, downloaded = false, sourceId = ""))
        assertFalse(LocalTagEditPolicy.canEdit("local", isLocal = true, downloaded = false, sourceId = "   "))
        assertFalse(
            LocalTagEditPolicy.canEdit("local", isLocal = true, downloaded = false, sourceId = "https://example.com/a.mp3"),
        )
    }
}
