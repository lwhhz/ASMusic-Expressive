package com.asmusic.expressive.ui.folder

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderAudioScannerTest {
    private class FakeFolderTree(
        private val children: Map<String, List<FolderDocument>>,
    ) : FolderTreeReader {
        override suspend fun listChildren(
            treeUri: String,
            directoryDocumentId: String?,
        ): List<FolderDocument> {
            if (directoryDocumentId == "locked") throw SecurityException("permission denied")
            return children[directoryDocumentId.orEmpty()].orEmpty()
        }
    }

    private fun directory(
        id: String,
        name: String,
    ): FolderDocument =
        FolderDocument(
            documentId = id,
            documentUri = "content://tree/doc/$id",
            displayName = name,
            mimeType = "vnd.android.document/directory",
            isDirectory = true,
        )

    private fun audio(
        id: String,
        name: String,
        mime: String? = null,
    ): FolderDocument =
        FolderDocument(
            documentId = id,
            documentUri = "content://tree/doc/$id",
            displayName = name,
            mimeType = mime,
            sizeBytes = 1024L,
            lastModified = 1000L,
        )

    private fun file(
        id: String,
        name: String,
        mime: String,
    ): FolderDocument =
        FolderDocument(
            documentId = id,
            documentUri = "content://tree/doc/$id",
            displayName = name,
            mimeType = mime,
        )

    @Test
    fun scannerRecursesFiltersAndSortsByDirectoryThenTrackNumber() =
        runBlocking {
            val tree =
                FakeFolderTree(
                    mapOf(
                        "" to
                            listOf(
                                directory("cd10", "CD10"),
                                directory("cd2", "CD2"),
                                file("cover", "cover.jpg", "image/jpeg"),
                                audio("root-song", "root song.m4a", "audio/mp4"),
                                audio("voice", "voice note", "audio/ogg"),
                                file("readme", "readme.txt", "text/plain"),
                            ),
                        "cd2" to
                            listOf(
                                audio("slow", "2 - 林间电台 - 慢速环线.mp3", "audio/mpeg"),
                                audio("night", "10 - 林间电台 - 夜航信号.flac", "audio/flac"),
                                file("notes", "notes.txt", "text/plain"),
                            ),
                        "cd10" to
                            listOf(
                                audio("finale", "01 - 终章.mp3", "audio/mpeg"),
                                file("folder", "folder.jpg", "image/jpeg"),
                            ),
                    ),
                )
            val result = FolderAudioScanner(tree).scan("content://tree/root")

            assertEquals(
                listOf(
                    "root song.m4a",
                    "voice note",
                    "2 - 林间电台 - 慢速环线.mp3",
                    "10 - 林间电台 - 夜航信号.flac",
                    "01 - 终章.mp3",
                ),
                result.entries.map { it.displayName },
            )
            assertEquals(3, result.visitedDirectories)
            assertEquals(4, result.skippedNonAudio)
            assertEquals(0, result.skippedUnreadable)
            assertFalse(result.truncated)

            val slow = result.entries.first { it.displayName.startsWith("2 - ") }
            assertEquals("CD2", slow.relativeDirectory)
            assertEquals("CD2/2 - 林间电台 - 慢速环线.mp3", slow.relativePath)
            assertEquals(2, slow.trackNumber)
            assertEquals("慢速环线", slow.parsedTitle)
            assertEquals("林间电台", slow.parsedArtist)
            assertEquals("content://tree/doc/slow", slow.documentUri)

            val night = result.entries.first { it.displayName.startsWith("10 - ") }
            assertEquals(10, night.trackNumber)
            assertEquals("夜航信号", night.parsedTitle)

            val voice = result.entries.first { it.displayName == "voice note" }
            assertNull(voice.trackNumber)
            assertEquals("voice note", voice.parsedTitle)
            assertNull(voice.parsedArtist)
        }

    @Test
    fun scannerStopsAtDepthLimitAndMarksTruncated() =
        runBlocking {
            val tree =
                FakeFolderTree(
                    mapOf(
                        "" to listOf(audio("r", "r.mp3"), directory("d1", "d1")),
                        "d1" to listOf(audio("a", "a.mp3"), directory("d2", "d2")),
                        "d2" to listOf(audio("b", "b.mp3"), directory("d3", "d3")),
                        "d3" to listOf(audio("c", "c.mp3")),
                    ),
                )
            val scanner = FolderAudioScanner(tree, FolderScanLimits(maxDepth = 2))
            val result = scanner.scan("content://tree/root")

            assertEquals(listOf("r.mp3", "a.mp3", "b.mp3"), result.entries.map { it.displayName })
            assertEquals(3, result.visitedDirectories)
            assertTrue(result.truncated)
        }

    @Test
    fun scannerRespectsEntryAndAudioCountLimits() =
        runBlocking {
            val manyAudio =
                (1..6).map { index ->
                    audio("a$index", "$index.mp3")
                }
            val tree = FakeFolderTree(mapOf("" to manyAudio))

            val byEntries = FolderAudioScanner(tree, FolderScanLimits(maxEntries = 3)).scan("content://tree/root")
            assertEquals(3, byEntries.entries.size)
            assertTrue(byEntries.truncated)

            val byAudio = FolderAudioScanner(tree, FolderScanLimits(maxAudioFiles = 2)).scan("content://tree/root")
            assertEquals(2, byAudio.entries.size)
            assertTrue(byAudio.truncated)
        }

    @Test
    fun scannerSkipsUnreadableDirectoriesAndKeepsGoing() =
        runBlocking {
            val tree =
                FakeFolderTree(
                    mapOf(
                        "" to listOf(directory("locked", "私密目录"), audio("ok", "ok.mp3")),
                    ),
                )
            val result = FolderAudioScanner(tree).scan("content://tree/root")

            assertEquals(listOf("ok.mp3"), result.entries.map { it.displayName })
            assertEquals(1, result.visitedDirectories)
            assertEquals(1, result.skippedUnreadable)
            assertFalse(result.truncated)
        }

    @Test
    fun trackFileNameParserHandlesCommonPatterns() {
        assertEquals(
            ParsedTrackFileName(title = "夜航信号", artist = "林间电台", trackNumber = 1),
            TrackFileNameParser.parse("01 - 林间电台 - 夜航信号.mp3"),
        )
        assertEquals(
            ParsedTrackFileName(title = "慢速环线", artist = null, trackNumber = 2),
            TrackFileNameParser.parse("02 - 慢速环线.flac"),
        )
        assertEquals(
            ParsedTrackFileName(title = "雨停之前", artist = "林间电台", trackNumber = null),
            TrackFileNameParser.parse("林间电台 - 雨停之前.m4a"),
        )
        assertEquals(
            ParsedTrackFileName(title = "海边的频率", artist = null, trackNumber = 3),
            TrackFileNameParser.parse("03.海边的频率"),
        )
        assertEquals(
            ParsedTrackFileName(title = "24K Magic", artist = null, trackNumber = null),
            TrackFileNameParser.parse("24K Magic"),
        )
        assertEquals(
            ParsedTrackFileName(title = "没有回信", artist = null, trackNumber = null),
            TrackFileNameParser.parse("没有回信"),
        )
        assertEquals(
            ParsedTrackFileName(title = "夜航信号 - Live", artist = "林间电台", trackNumber = 1),
            TrackFileNameParser.parse("01 - 林间电台 - 夜航信号 - Live.mp3"),
        )
        assertEquals(
            ParsedTrackFileName(title = "清晨五号站", artist = null, trackNumber = 5),
            TrackFileNameParser.parse("(05) 清晨五号站.ogg"),
        )
        assertEquals(
            ParsedTrackFileName(title = "没有回信", artist = null, trackNumber = 6),
            TrackFileNameParser.parse("[06] 没有回信.wav"),
        )
        assertEquals(
            ParsedTrackFileName(title = "未知曲目", artist = null, trackNumber = null),
            TrackFileNameParser.parse("   "),
        )
    }
}
