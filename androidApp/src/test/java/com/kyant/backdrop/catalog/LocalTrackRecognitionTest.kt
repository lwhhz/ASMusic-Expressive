package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalTrackRecognitionTest {
    private val uri = "content://media/external_primary/audio/media/42"

    private fun row(
        displayName: String = "ReoNa - Amore.mp3",
        title: String? = displayName.substringBeforeLast('.'),
        artist: String? = null,
        durationMs: Long = 277_656L,
        isMusic: Boolean = true,
        relativePath: String? = "Music/ASMusicAccept/",
        dataPath: String? = null,
        mimeType: String? = "audio/mpeg",
    ) = LocalMediaRow(
        uri = uri,
        displayName = displayName,
        title = title,
        artist = artist,
        album = "Amore",
        albumId = 7L,
        durationMs = durationMs,
        trackNo = null,
        genre = "Pop",
        bitrateKbps = 320,
        sizeBytes = 11_107_309L,
        isMusic = isMusic,
        mimeType = mimeType,
        relativePath = relativePath,
        dataPath = dataPath,
        downloaded = true,
    )

    @Test
    fun localFolderCarriesVolumeAndPreservesCase() {
        val song =
            resolveLocalTrack(
                row =
                    row(relativePath = "Music/林间电台/夜航/").copy(
                        volumeId = "primary",
                        volumeLabel = "内部存储",
                        folder = normalizeLocalFolder("Music\\林间电台//夜航/"),
                    ),
                isReadable = { true },
                probeDurationMs = { 0L },
            )
        assertNotNull(song)
        assertEquals("primary", song!!.localVolumeId)
        assertEquals("内部存储", song.localVolumeLabel)
        assertEquals("Music/林间电台/夜航", song.localFolder)
    }

    @Test
    fun legacyDataPathDerivesFolderRelativeToStorageRoot() {
        assertEquals("Music/夜航", localFolderFromDataPath("/storage/emulated/0/Music/夜航/01 - Test.flac"))
        assertEquals("Music/夜航", localFolderFromDataPath("/storage/1234-ABCD/Music/夜航/01 - Test.flac"))
        assertEquals("Music", localFolderFromDataPath("/sdcard/Music/a.mp3"))
        assertEquals("", normalizeLocalFolder(" / / "))
    }

    @Test
    fun deletedFileStillReturnedByMediaStoreIsDropped() {
        val alive =
            resolveLocalTrack(
                row = row(),
                isReadable = { true },
                probeDurationMs = { 0L },
            )
        val deleted =
            resolveLocalTrack(
                row = row(),
                isReadable = { false },
                probeDurationMs = { error("unreadable row should not probe") },
            )
        assertNotNull(alive)
        assertNull(deleted)
    }

    @Test
    fun untaggedFileNameFallbackParsesArtistTitleAndTrackNumber() {
        val song =
            resolveLocalTrack(
                row = row(displayName = "03 - 林间电台 - 慢速环线.mp3", title = "03 - 林间电台 - 慢速环线"),
                isReadable = { true },
                probeDurationMs = { 0L },
            )!!
        assertEquals("慢速环线", song.name)
        assertEquals("林间电台", song.artist)
        assertEquals(3, song.trackNo)
        assertEquals(MusicPlatform.Local, song.platform)
        assertEquals(uri, song.sourceId)
        assertEquals("Amore", song.album)
        assertEquals(7L, song.albumId)
        assertEquals("Pop", song.genre)
        assertEquals(320, song.bitrateKbps)
        assertEquals(277_656L, song.durationMs)
        assertEquals(11_107_309L, song.sizeBytes)
        assertTrue(song.downloaded)
    }

    @Test
    fun realTagsTakePrecedenceOverFileName() {
        val song =
            resolveLocalTrack(
                row = row(displayName = "03 - wrong - name.mp3", title = "Amore", artist = "ReoNa"),
                isReadable = { true },
                probeDurationMs = { 0L },
            )!!
        assertEquals("Amore", song.name)
        assertEquals("ReoNa", song.artist)
    }

    @Test
    fun missingDurationIsProbedAndCorruptFileIsSkipped() {
        val recovered =
            resolveLocalTrack(
                row = row(durationMs = 0L),
                isReadable = { true },
                probeDurationMs = { 180_000L },
            )!!
        val corrupt =
            resolveLocalTrack(
                row = row(durationMs = 0L),
                isReadable = { true },
                probeDurationMs = { null },
            )
        assertEquals(180_000L, recovered.durationMs)
        assertNull(corrupt)
    }

    @Test
    fun nonMusicFlaggedAudioFallsBackOnlyForMusicLikeFiles() {
        val inDownload =
            resolveLocalTrack(
                row = row(isMusic = false, relativePath = "Download/", durationMs = 10_000L),
                isReadable = { true },
                probeDurationMs = { 0L },
            )
        val otherLongAudio =
            resolveLocalTrack(
                row = row(isMusic = false, relativePath = "Documents/", durationMs = 45_000L),
                isReadable = { true },
                probeDurationMs = { 0L },
            )
        val systemRingtone =
            resolveLocalTrack(
                row = row(isMusic = false, relativePath = "Ringtones/", durationMs = 45_000L),
                isReadable = { true },
                probeDurationMs = { 0L },
            )
        val shortClip =
            resolveLocalTrack(
                row = row(isMusic = false, relativePath = "Documents/", durationMs = 8_000L),
                isReadable = { true },
                probeDurationMs = { 0L },
            )
        assertNotNull(inDownload)
        assertNotNull(otherLongAudio)
        assertNull(systemRingtone)
        assertNull(shortClip)
    }

    @Test
    fun legacyDataPathAlsoExcludesSystemSoundDirectories() {
        val legacyMusic =
            resolveLocalTrack(
                row =
                    row(
                        displayName = "Amore.flac",
                        relativePath = null,
                        dataPath = "/storage/emulated/0/Music/Artist/Amore.flac",
                        mimeType = "audio/flac",
                    ),
                isReadable = { true },
                probeDurationMs = { 0L },
            )
        val legacyAlarm =
            resolveLocalTrack(
                row =
                    row(
                        displayName = "alarm.mp3",
                        isMusic = false,
                        relativePath = null,
                        dataPath = "/storage/emulated/0/Alarms/alarm.mp3",
                    ),
                isReadable = { true },
                probeDurationMs = { 0L },
            )
        assertNotNull(legacyMusic)
        assertNull(legacyAlarm)
        assertFalse(legacyMusic!!.name.contains("."))
    }
}
