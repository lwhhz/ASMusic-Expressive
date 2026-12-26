package com.kyant.backdrop.catalog.expressive

import com.asmusic.expressive.ui.port.FolderPlaylistMeta
import com.kyant.backdrop.catalog.appstore.music.LocalPlaylist
import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.Song
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderPlaylistAdapterTest {
    private val treeUri = "content://com.android.externalstorage.documents/tree/primary%3AMusic%2FAlbums"
    private val uriA = "$treeUri/document/a.mp3"
    private val uriB = "$treeUri/document/b.mp3"

    private class MemoryStorage : OnlineMatchStorage {
        val values = mutableMapOf<String, String>()

        override fun read(key: String): String? = values[key]

        override fun write(
            key: String,
            value: String,
        ) {
            values[key] = value
        }
    }

    private class Recorder {
        var replacedId: String? = null
        var replacedSongs: List<Song>? = null
        var replacedMetadata: Map<String, String>? = null
        val metadataWrites = mutableListOf<Map<String, String>>()
        var saveResult = true

        fun playlist(id: String = "p1"): LocalPlaylist =
            LocalPlaylist(
                id = id,
                name = "Albums",
                songs = replacedSongs ?: emptyList(),
                metadata = replacedMetadata ?: emptyMap(),
            )
    }

    private fun managedSong(
        uri: String,
        name: String,
        artist: String = "林雾",
    ): Song =
        Song(
            id = 7L,
            name = name,
            artist = artist,
            album = "",
            platform = MusicPlatform.Local,
            sourceId = uri,
            sizeBytes = 1024L,
        )

    private fun candidate(
        sourceId: String = "42",
        name: String = "夜航信号",
        artist: String = "林雾",
        album: String = "夜航",
        coverUrl: String? = "https://img/42.jpg",
    ): TrackMetadataCandidate =
        TrackMetadataCandidate(
            platform = MusicPlatform.Netease,
            sourceId = sourceId,
            name = name,
            artist = artist,
            album = album,
            durationMs = 210_000L,
            coverUrl = coverUrl,
        )

    private fun playlist(
        vararg songs: Song,
        stamps: Map<String, Long> = mapOf(uriA to 100L, uriB to 200L),
    ): LocalPlaylist =
        LocalPlaylist(
            id = "p1",
            name = "Albums",
            songs = songs.toList(),
            metadata =
                mapOf(
                    FolderPlaylistMeta.KEY_TREE_URI to treeUri,
                    FolderPlaylistMeta.KEY_TRACK_STAMPS to TrackFileStamps.encode(stamps),
                ),
        )

    private fun adapter(
        storage: MemoryStorage = MemoryStorage(),
        recorder: Recorder,
        match: suspend (TrackMetadataQuery) -> TrackMetadataMatch?,
        sleeps: MutableList<Long> = mutableListOf(),
    ): FolderPlaylistAdapter =
        FolderPlaylistAdapter(
            cache = AdaptationMatchCache(storage),
            match = match,
            replacePlaylist = { id, songs, metadata ->
                recorder.replacedId = id
                recorder.replacedSongs = songs
                recorder.replacedMetadata = metadata
                recorder.saveResult
            },
            updateMetadata = { _, metadata ->
                recorder.metadataWrites += metadata
                true
            },
            concurrency = 2,
            retryDelayMs = 25L,
            now = { 5_000L },
            sleep = { sleeps += it },
        )

    @Test
    fun onlineMatchNeverOverwritesLocalTagMetadataAndKeepsEmbeddedCover() =
        runBlocking {
            val match = {
                TrackMetadataMatch(
                    candidate(name = "在线标题", artist = "在线歌手", album = "在线专辑", coverUrl = "https://img/online.jpg"),
                    112.5,
                )
            }
            val local = managedSong(uriA, "本地标题", "本地歌手").copy(album = "本地专辑", albumArtist = "本地专辑歌手")
            val first =
                adapter(recorder = Recorder(), match = { match() })
                    .adaptPlaylist(playlist(local))
                    .outcome.songs
                    .single()
            assertEquals("本地标题", first.name)
            assertEquals("本地歌手", first.artist)
            assertEquals("本地专辑", first.album)
            assertEquals("本地专辑歌手", first.albumArtist)
            assertEquals("https://img/online.jpg", first.coverUrl)

            val withArt = local.copy(coverUrl = null, hasEmbeddedArtwork = true)
            val second =
                adapter(recorder = Recorder(), match = { match() })
                    .adaptPlaylist(playlist(withArt))
                    .outcome.songs
                    .single()
            assertEquals("本地标题", second.name)
            assertNull(second.coverUrl)
        }

    @Test
    fun adaptsOnlyManagedSongsAndPreservesLocalIdentity() =
        runBlocking {
            val online =
                Song(
                    id = 99L,
                    name = "在线歌曲",
                    artist = "歌手乙",
                    platform = MusicPlatform.Netease,
                    sourceId = "wy:99",
                )
            val recorder = Recorder()
            val run =
                adapter(recorder = recorder, match = {
                    if (it.name == "夜航信号") {
                        TrackMetadataMatch(candidate(), 112.5)
                    } else {
                        null
                    }
                }).adaptPlaylist(playlist(managedSong(uriA, "夜航信号"), online, managedSong(uriB, "没有这首歌")))

            assertTrue(run.saved)
            assertEquals(FolderPlaylistMeta.ADAPT_PARTIAL, run.status)
            assertEquals(2, run.outcome.total)
            assertEquals(1, run.outcome.matched)
            assertEquals("p1", recorder.replacedId)
            assertEquals(FolderPlaylistMeta.ADAPT_RUNNING, recorder.metadataWrites.first()[FolderPlaylistMeta.KEY_ADAPT_STATUS])

            val songs = recorder.replacedSongs.orEmpty()
            val adapted = songs[0]
            assertEquals("夜航信号", adapted.name)
            assertEquals("林雾", adapted.artist)
            // 在线匹配只补充封面，不覆盖本地标签/文件名解析出的专辑。
            assertEquals("", adapted.album)
            assertEquals("https://img/42.jpg", adapted.coverUrl)
            assertEquals(MusicPlatform.Local, adapted.platform)
            assertEquals(uriA, adapted.sourceId)
            assertEquals(7L, adapted.id)

            val untouched = songs[1]
            assertEquals(online, untouched)

            val unmatched = songs[2]
            assertEquals("没有这首歌", unmatched.name)
            assertNull(unmatched.coverUrl)
            assertEquals(MusicPlatform.Local, unmatched.platform)
            assertEquals(uriB, unmatched.sourceId)

            val metadata = recorder.replacedMetadata.orEmpty()
            assertEquals(FolderPlaylistMeta.ADAPT_PARTIAL, metadata[FolderPlaylistMeta.KEY_ADAPT_STATUS])
            assertEquals("2", metadata[FolderPlaylistMeta.KEY_ADAPT_TOTAL])
            assertEquals("1", metadata[FolderPlaylistMeta.KEY_ADAPT_MATCHED])
            assertEquals("5000", metadata[FolderPlaylistMeta.KEY_ADAPT_UPDATED_AT])
        }

    @Test
    fun cacheHitSkipsMatchingAndFileChangeRetriesMatching() =
        runBlocking {
            val storage = MemoryStorage()
            var matchCalls = 0
            val firstRecorder = Recorder()
            val firstRun =
                adapter(storage, firstRecorder, {
                    matchCalls++
                    null
                }).adaptPlaylist(playlist(managedSong(uriA, "夜航信号")))

            assertEquals(FolderPlaylistMeta.ADAPT_UNMATCHED, firstRun.status)
            assertEquals(1, matchCalls)

            val cachedRecorder = Recorder()
            val cachedPlaylist =
                playlist(managedSong(uriA, "夜航信号")).copy(metadata = firstRecorder.replacedMetadata.orEmpty())
            val cachedRun =
                adapter(storage, cachedRecorder, {
                    matchCalls++
                    null
                }).adaptPlaylist(cachedPlaylist)
            assertEquals(FolderPlaylistMeta.ADAPT_UNMATCHED, cachedRun.status)
            assertEquals(1, matchCalls)

            val freshRecorder = Recorder()
            val freshRun =
                adapter(storage, freshRecorder, {
                    matchCalls++
                    TrackMetadataMatch(candidate(), 112.5)
                }).adaptPlaylist(cachedPlaylist, forceFreshMisses = true)
            assertEquals(FolderPlaylistMeta.ADAPT_COMPLETED, freshRun.status)
            assertEquals(1, freshRun.outcome.matched)
            assertEquals(2, matchCalls)

            val changedStamps = TrackFileStamps.encode(mapOf(uriA to 999L))
            val changedMetadata = cachedPlaylist.metadata + (FolderPlaylistMeta.KEY_TRACK_STAMPS to changedStamps)
            val changedPlaylist = cachedPlaylist.copy(metadata = changedMetadata)
            val changedCalls = arrayOf(0)
            val changedAdapter =
                adapter(
                    storage = storage,
                    recorder = Recorder(),
                    match = {
                        changedCalls[0]++
                        TrackMetadataMatch(candidate(name = "夜航信号"), 112.5)
                    },
                )
            val changedRun = changedAdapter.adaptPlaylist(changedPlaylist)
            assertEquals(FolderPlaylistMeta.ADAPT_COMPLETED, changedRun.status)
            assertEquals(1, changedCalls[0])
        }

    @Test
    fun matchFailureRetriesTwiceThenReturnsUnmatchedWithoutNegativeCache() =
        runBlocking {
            val storage = MemoryStorage()
            val sleeps = mutableListOf<Long>()
            var attempts = 0
            val recorder = Recorder()
            val run =
                adapter(
                    storage = storage,
                    recorder = recorder,
                    match = {
                        attempts++
                        error("网络异常")
                    },
                    sleeps = sleeps,
                ).adaptPlaylist(playlist(managedSong(uriA, "夜航信号")))

            assertEquals(2, attempts)
            assertEquals(listOf(25L), sleeps)
            val adapted = run.outcome.songs.single()
            assertEquals("夜航信号", adapted.name)
            assertEquals(FolderPlaylistMeta.ADAPT_UNMATCHED, run.status)
        }

    @Test
    fun saveFailureMarksFailedAndReturnsSavedFalse() =
        runBlocking {
            val recorder = Recorder().apply { saveResult = false }
            val run =
                adapter(
                    recorder = recorder,
                    match = { TrackMetadataMatch(candidate(), 112.5) },
                ).adaptPlaylist(playlist(managedSong(uriA, "夜航信号")))

            assertFalse(run.saved)
            assertEquals(FolderPlaylistMeta.ADAPT_COMPLETED, run.status)
            assertEquals(FolderPlaylistMeta.ADAPT_FAILED, recorder.metadataWrites.last()[FolderPlaylistMeta.KEY_ADAPT_STATUS])
        }

    @Test
    fun missingTreeUriFailsWithoutSaving() =
        runBlocking {
            val recorder = Recorder()
            val run =
                adapter(recorder = recorder, match = { null }).adaptPlaylist(
                    LocalPlaylist(id = "p1", name = "无目录", songs = listOf(managedSong(uriA, "夜航信号"))),
                )
            assertFalse(run.saved)
            assertEquals(FolderPlaylistMeta.ADAPT_FAILED, run.status)
            assertEquals(0, run.outcome.total)
            assertNull(recorder.replacedId)
        }

    @Test
    fun cancellationRestoresPendingState() =
        runBlocking {
            val recorder = Recorder()
            val outcome =
                runCatching {
                    adapter(recorder = recorder, match = { throw CancellationException("取消") })
                        .adaptPlaylist(playlist(managedSong(uriA, "夜航信号")))
                }
            assertTrue(outcome.isFailure)
            assertEquals(
                FolderPlaylistMeta.ADAPT_PENDING,
                recorder.metadataWrites.last()[FolderPlaylistMeta.KEY_ADAPT_STATUS],
            )
        }
}
