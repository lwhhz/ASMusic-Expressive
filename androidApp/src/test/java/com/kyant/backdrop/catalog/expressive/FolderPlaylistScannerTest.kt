package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.folder.FolderDocument
import com.asmusic.expressive.ui.folder.FolderTreeReader
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPlaylistScannerTest {
    private val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic"
    private val firstUri = "$treeUri/document/primary%3AMusic%2F02.mp3"
    private val secondUri = "$treeUri/document/primary%3AMusic%2FCD1%2F01.flac"
    private val coverUri = "$treeUri/document/primary%3AMusic%2Fcover.jpg"

    private class FakeReader(
        private val children: Map<String, List<FolderDocument>>,
    ) : FolderTreeReader {
        override suspend fun listChildren(
            treeUri: String,
            directoryDocumentId: String?,
        ): List<FolderDocument> = children[directoryDocumentId.orEmpty()].orEmpty()
    }

    private fun directory(
        id: String,
        name: String,
    ) = FolderDocument(
        documentId = id,
        documentUri = "$treeUri/document/$id",
        displayName = name,
        mimeType = "vnd.android.document/directory",
        isDirectory = true,
    )

    private fun audio(
        id: String,
        name: String,
        mime: String,
        uri: String,
        sizeBytes: Long = 2048L,
    ) = FolderDocument(
        documentId = id,
        documentUri = uri,
        displayName = name,
        mimeType = mime,
        sizeBytes = sizeBytes,
        lastModified = 1000L,
    )

    @Test
    fun scannerBuildsLocalSongsReadsTagsAndReportsProgress() =
        runBlocking {
            val progress = mutableListOf<FolderScanProgress>()
            val reader =
                FakeReader(
                    mapOf(
                        "" to
                            listOf(
                                directory("cd1", "CD1"),
                                audio("a1", "02 - 林间电台 - 慢速环线.mp3", "audio/mpeg", firstUri),
                                FolderDocument(
                                    documentId = "cover",
                                    documentUri = coverUri,
                                    displayName = "cover.jpg",
                                    mimeType = "image/jpeg",
                                ),
                            ),
                        "cd1" to
                            listOf(
                                audio("a2", "01 - 夜航信号.flac", "audio/flac", secondUri, sizeBytes = 8192L),
                            ),
                    ),
                )
            val tagReader =
                FolderTagReader { uri ->
                    if (uri == firstUri) {
                        FolderTrackTags(
                            title = "慢速环线",
                            artist = "林间电台",
                            album = "夜航",
                            durationMs = 201_000L,
                            bitrateKbps = 256,
                            trackNumber = 4,
                        )
                    } else {
                        throw IllegalStateException("损坏文件")
                    }
                }
            val scanner = FolderPlaylistScanner(reader, tagReader, onProgress = { progress += it })
            val outcome = scanner.scan(treeUri)

            assertEquals(2, outcome.scan.entries.size)
            assertEquals(1, outcome.scan.skippedNonAudio)
            assertEquals(1, outcome.tagFailures)
            assertEquals(listOf(firstUri, secondUri), outcome.songs.map { it.sourceId })
            assertTrue(outcome.songs.all { it.platform == MusicPlatform.Local })

            val first = outcome.songs[0]
            assertEquals("慢速环线", first.name)
            assertEquals("林间电台", first.artist)
            assertEquals("夜航", first.album)
            assertEquals(201_000L, first.durationMs)
            assertEquals(4, first.trackNo)
            assertEquals(256, first.bitrateKbps)
            assertEquals(2048L, first.sizeBytes)

            val second = outcome.songs[1]
            assertEquals("夜航信号", second.name)
            assertEquals("未知艺人", second.artist)
            assertEquals("", second.album)
            assertEquals(1, second.trackNo)
            assertEquals(0L, second.durationMs)
            assertEquals(0, second.bitrateKbps)
            assertEquals(8192L, second.sizeBytes)

            assertEquals(
                listOf(
                    FolderScanProgress(FolderScanStage.SCANNING_FILES, 0, 0),
                    FolderScanProgress(FolderScanStage.READING_TAGS, 0, 2),
                    FolderScanProgress(FolderScanStage.READING_TAGS, 1, 2),
                    FolderScanProgress(FolderScanStage.READING_TAGS, 2, 2),
                ),
                progress,
            )
        }

    @Test
    fun emptyFolderSkipsTagStageAndReportsOnlyScanStart() =
        runBlocking {
            val progress = mutableListOf<FolderScanProgress>()
            var tagReads = 0
            val reader =
                FakeReader(
                    mapOf(
                        "" to
                            listOf(
                                FolderDocument(
                                    documentId = "cover",
                                    documentUri = coverUri,
                                    displayName = "cover.jpg",
                                    mimeType = "image/jpeg",
                                ),
                            ),
                    ),
                )
            val scanner =
                FolderPlaylistScanner(
                    reader = reader,
                    tagReader =
                        FolderTagReader {
                            tagReads++
                            FolderTrackTags()
                        },
                    onProgress = { progress += it },
                )
            val outcome = scanner.scan(treeUri)

            assertTrue(outcome.songs.isEmpty())
            assertEquals(0, outcome.tagFailures)
            assertEquals(1, outcome.scan.skippedNonAudio)
            assertEquals(0, tagReads)
            assertEquals(listOf(FolderScanProgress(FolderScanStage.SCANNING_FILES, 0, 0)), progress)
        }
}
