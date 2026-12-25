package com.asmusic.expressive.ui.folder

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafTreeUrisTest {
    private val tree = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
    private val document =
        "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/primary%3AMusic%2FCD1%2F01.mp3"

    @Test
    fun acceptsDocumentInsideAuthorizedTree() {
        assertTrue(SafTreeUris.isTreeUri(tree))
        assertFalse(SafTreeUris.isTreeUri(document))
        assertTrue(SafTreeUris.isDocumentUri(document))
        assertTrue(SafTreeUris.isDocumentUnderTree(tree, document))
        assertEquals("primary%3AMusic", SafTreeUris.treeDocumentId(tree))
        assertEquals("primary%3AMusic", SafTreeUris.treeDocumentId(document))
        assertTrue(SafTreeUris.isDocumentUnderTree("$tree?query=1", document))
    }

    @Test
    fun rejectsOtherTreeAuthorityOrPlainDocumentUri() {
        assertFalse(
            SafTreeUris.isDocumentUnderTree(
                tree,
                "content://com.android.externalstorage.documents/tree/primary%3ADownload/document/primary%3ADownload%2F01.mp3",
            ),
        )
        assertFalse(
            SafTreeUris.isDocumentUnderTree(
                tree,
                "content://com.other.provider/tree/primary%3AMusic/document/primary%3AMusic%2F01.mp3",
            ),
        )
        assertFalse(
            SafTreeUris.isDocumentUnderTree(
                tree,
                "content://com.android.externalstorage.documents/document/primary%3AMusic%2F01.mp3",
            ),
        )
        assertFalse(
            SafTreeUris.isDocumentUnderTree(
                "file:///sdcard/Music",
                document,
            ),
        )
        assertFalse(SafTreeUris.isTreeUri("content://com.android.externalstorage.documents/document/primary%3AMusic"))
        assertFalse(SafTreeUris.isDocumentUri(tree))
        assertFalse(
            SafTreeUris.isDocumentUri(
                "content://com.android.externalstorage.documents/tree/primary%3AMusic/document/",
            ),
        )
        assertNull(SafTreeUris.treeDocumentId(""))
        assertNull(SafTreeUris.treeDocumentId("content:///tree/abc"))
    }

    @Test
    fun acceptsDocumentOnlyUnderOneOfThePersistedTrees() {
        val otherTree = "content://com.android.externalstorage.documents/tree/primary%3ADownload"
        assertTrue(SafTreeUris.isDocumentUnderAnyTree(document, listOf("file:///sdcard/Music", otherTree, tree)))
        assertFalse(SafTreeUris.isDocumentUnderAnyTree(document, emptyList()))
        assertFalse(SafTreeUris.isDocumentUnderAnyTree(document, listOf(otherTree)))
        assertFalse(SafTreeUris.isDocumentUnderAnyTree(document, listOf(document, "content://invalid")))
        assertFalse(SafTreeUris.isDocumentUnderAnyTree(tree, listOf(tree)))
        assertFalse(
            SafTreeUris.isDocumentUnderAnyTree(
                "content://com.example.provider/tree/primary%3AMusic/document/primary%3AMusic%2F01.mp3",
                listOf(tree),
            ),
        )
    }
}
