package com.asmusic.expressive.ui.folder

import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.asmusic.expressive.ui.registry.PlaylistCapabilityIds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPlaylistCapabilitiesTest {
    @Test
    fun folderMetadataDeclaresRescanReauthorizeAndAdaptCapabilities() {
        val capabilities =
            FolderPlaylistCapabilities.fromMetadata(
                mapOf(FolderPlaylistMeta.KEY_TREE_URI to "content://authority/tree/primary%3AMusic"),
            )
        assertEquals(
            setOf(
                PlaylistCapabilityIds.RESCAN,
                PlaylistCapabilityIds.REAUTHORIZE,
                PlaylistCapabilityIds.ADAPT_METADATA,
            ),
            capabilities,
        )
    }

    @Test
    fun metadataWithoutTreeUriDeclaresNoFolderCapabilities() {
        assertTrue(FolderPlaylistCapabilities.fromMetadata(emptyMap()).isEmpty())
        assertTrue(
            FolderPlaylistCapabilities
                .fromMetadata(
                    mapOf(FolderPlaylistMeta.KEY_TREE_URI to " "),
                ).isEmpty(),
        )
    }
}
