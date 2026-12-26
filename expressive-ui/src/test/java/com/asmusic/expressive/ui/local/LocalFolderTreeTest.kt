package com.asmusic.expressive.ui.local

import com.asmusic.expressive.ui.port.TrackUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalFolderTreeTest {
    private fun track(key: String) =
        TrackUi(
            key = "local:$key",
            title = key,
            artist = "测试歌手",
            platformId = "local",
            platformLabel = "本地",
            isLocal = true,
        )

    private fun entry(
        key: String,
        volumeId: String = "primary",
        volumeLabel: String = "内部存储",
        folders: List<String> = emptyList(),
    ) = LocalFolderTrack(
        volumeId = volumeId,
        volumeLabel = volumeLabel,
        folderSegments = folders,
        track = track(key),
    )

    @Test
    fun keepsOnlyPathsLeadingToSongsAndPrunesEmptySiblings() {
        val tree =
            LocalFolderTree.build(
                listOf(
                    entry("b-direct", folders = listOf("Music", "A", "B")),
                    entry("b-child", folders = listOf("Music", "A", "B", "Extra")),
                    entry("c-one", folders = listOf("Music", "C")),
                    entry("root-song"),
                ),
            )
        val root = tree.page(null)
        assertEquals("内部存储", root.title)
        assertEquals(4, root.totalSongCount)
        assertEquals(listOf("Music"), root.folders.map { it.name })
        assertEquals(listOf("local:root-song"), root.tracks.map { it.key })
        assertEquals(listOf("内部存储"), root.breadcrumbs.map { it.label })

        val music = tree.page(root.folders.single().id)
        assertEquals(listOf("A", "C"), music.folders.map { it.name })
        assertEquals(3, music.totalSongCount)
        assertTrue(music.tracks.isEmpty())
        assertEquals(listOf("内部存储", "Music"), music.breadcrumbs.map { it.label })

        val folderA = tree.page(music.folders.first { it.name == "A" }.id)
        assertEquals(listOf("B"), folderA.folders.map { it.name })
        assertEquals(2, folderA.totalSongCount)

        val folderB = tree.page(folderA.folders.single().id)
        assertEquals(listOf("Extra"), folderB.folders.map { it.name })
        assertEquals(listOf("local:b-direct"), folderB.tracks.map { it.key })
        assertEquals(listOf("local:b-direct", "local:b-child"), folderB.allTracks.map { it.key })
        assertEquals(listOf("内部存储", "Music", "A", "B"), folderB.breadcrumbs.map { it.label })
    }

    @Test
    fun multipleVolumesStartAtSyntheticRootThenVolume() {
        val tree =
            LocalFolderTree.build(
                listOf(
                    entry("internal", folders = listOf("Music", "Album")),
                    entry("external", volumeId = "sd:1", volumeLabel = "外置存储", folders = listOf("Podcasts", "Radio")),
                ),
            )
        val root = tree.page(null)
        assertEquals("本地音乐", root.title)
        assertEquals(setOf("内部存储", "外置存储"), root.folders.map { it.name }.toSet())
        assertTrue(root.tracks.isEmpty())
        assertEquals(listOf("本地音乐"), root.breadcrumbs.map { it.label })

        val external = root.folders.first { it.name == "外置存储" }
        val externalPage = tree.page(external.id)
        assertEquals("外置存储", externalPage.title)
        assertEquals(listOf("Podcasts"), externalPage.folders.map { it.name })
        assertEquals(listOf("本地音乐", "外置存储"), externalPage.breadcrumbs.map { it.label })

        val podcasts = tree.page(externalPage.folders.single().id)
        assertEquals(listOf("Radio"), podcasts.folders.map { it.name })
        assertEquals(1, podcasts.totalSongCount)
        val radio = tree.page(podcasts.folders.single().id)
        assertEquals(listOf("本地音乐", "外置存储", "Podcasts", "Radio"), radio.breadcrumbs.map { it.label })
        assertEquals(1, radio.totalSongCount)
    }

    @Test
    fun unknownFolderFallsBackToEntryAndCanonicalFolderListKeepsBothVolumes() {
        val tree =
            LocalFolderTree.build(
                listOf(
                    entry("one", folders = listOf("Music")),
                    entry("two", volumeId = "sd:2", volumeLabel = "存储卡", folders = listOf("Music")),
                ),
            )
        val root = tree.page(null)
        assertEquals("本地音乐", root.title)
        assertEquals(2, root.folders.size)
        val ids = root.folders.map { it.id }
        assertEquals(2, ids.toSet().size)

        val missing = tree.page("does-not-exist")
        assertEquals("本地音乐", missing.title)
        assertEquals(2, missing.folders.size)

        val emptyPage = LocalFolderTree.build(emptyList()).page(null)
        assertEquals("本地音乐", emptyPage.title)
        assertTrue(emptyPage.folders.isEmpty())
        assertTrue(emptyPage.tracks.isEmpty())
        assertNotNull(emptyPage)
    }

    @Test
    fun sameFolderNameUnderDifferentParentsGetsDistinctIds() {
        val tree =
            LocalFolderTree.build(
                listOf(
                    entry("left", folders = listOf("Music", "Left", "Same")),
                    entry("right", folders = listOf("Music", "Right", "Same")),
                ),
            )
        val music =
            tree.page(
                tree
                    .page(null)
                    .folders
                    .single()
                    .id,
            )
        val left = tree.page(music.folders.first { it.name == "Left" }.id)
        val right = tree.page(music.folders.first { it.name == "Right" }.id)
        val leftSame = tree.page(left.folders.single().id)
        val rightSame = tree.page(right.folders.single().id)
        assertTrue(leftSame.id != rightSame.id)
        assertEquals(listOf("local:left"), leftSame.tracks.map { it.key })
        assertEquals(listOf("local:right"), rightSame.tracks.map { it.key })
    }

    @Test
    fun folderTracksSortByDiscAndTrackNumberBeforeTitle() {
        fun item(
            key: String,
            trackNo: Int,
            discNo: Int = 1,
        ) = LocalFolderTrack(
            volumeId = "primary",
            volumeLabel = "内部存储",
            folderSegments = listOf("Music"),
            track = track(key).copy(title = key, trackNo = trackNo, discNo = discNo),
        )
        val tree =
            LocalFolderTree.build(
                listOf(
                    item("untagged", 0),
                    item("disc2-track1", 1, discNo = 2),
                    item("disc1-track10", 10, discNo = 1),
                    item("disc1-track2", 2, discNo = 1),
                ),
            )
        val page =
            tree.page(
                tree
                    .page(null)
                    .folders
                    .single()
                    .id,
            )
        assertEquals(
            listOf("local:disc1-track2", "local:disc1-track10", "local:disc2-track1", "local:untagged"),
            page.tracks.map { it.key },
        )
    }
}
