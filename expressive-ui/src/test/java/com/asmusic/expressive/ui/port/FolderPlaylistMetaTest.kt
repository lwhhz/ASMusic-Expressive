package com.asmusic.expressive.ui.port

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPlaylistMetaTest {
    @Test
    fun treeUriAndRevokedStatusReadFromMetadata() {
        val metadata =
            mapOf(
                FolderPlaylistMeta.KEY_TREE_URI to "content://com.android.externalstorage.documents/tree/primary%3AMusic",
                FolderPlaylistMeta.KEY_LAST_SCAN_STATUS to FolderPlaylistMeta.STATUS_PERMISSION_REVOKED,
            )
        assertEquals(
            "content://com.android.externalstorage.documents/tree/primary%3AMusic",
            FolderPlaylistMeta.treeUriOf(metadata),
        )
        assertTrue(FolderPlaylistMeta.isPermissionRevoked(metadata))

        val okMetadata = mapOf(FolderPlaylistMeta.KEY_LAST_SCAN_STATUS to FolderPlaylistMeta.STATUS_OK)
        assertFalse(FolderPlaylistMeta.isPermissionRevoked(okMetadata))
        assertNull(FolderPlaylistMeta.treeUriOf(mapOf(FolderPlaylistMeta.KEY_TREE_URI to " ")))
        assertNull(FolderPlaylistMeta.treeUriOf(emptyMap()))
    }
}
