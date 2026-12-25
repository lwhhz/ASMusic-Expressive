package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MusicPlatform
import com.kyant.backdrop.catalog.appstore.music.syntheticSongId
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 内置 Node 搜索的上游 JSON → Song 映射：
 * - QQ 走 musicu.fcg 新结构（body.item_song[]，file.media_mid 进 platformExtra）；
 * - 酷狗保持 data.lists[]，兼容 null 的 EMixSongID 与坏行。
 */
class PlatformSearchTest {
    @Test
    fun parseQqSearchMapsMusicuSchema() {
        val data =
            JSONObject(
                """
                {
                  "body": {
                    "item_song": [
                      {
                        "mid": "0039MnYb0qxYhV",
                        "id": 102065756,
                        "name": "晴天",
                        "title": "<em>晴天</em>",
                        "interval": 269,
                        "singer": [{"mid": "0025NhlN2yWrP4", "name": "周杰伦"}],
                        "album": {"mid": "002fRO0N4FftzY", "name": "叶惠美", "title": "<em>叶惠美</em>"},
                        "file": {"media_mid": "003Qui1q2u1Zho", "size_128mp3": 1, "size_320mp3": 2},
                        "pay": {"pay_play": 1}
                      },
                      {
                        "mid": "001n1M454UuqcG",
                        "name": "",
                        "title": "<em>好不容易</em>",
                        "interval": 0,
                        "singer": [{"mid": "s1", "name": "毛不易"}, {"mid": "s2", "name": "合唱"}],
                        "album": {"mid": "", "title": "<em>平凡的一天</em>"}
                      }
                    ]
                  }
                }
                """.trimIndent(),
            )
        val songs = NodeSearch.parseQqSearch(data)!!

        assertEquals(2, songs.size)
        val first = songs[0]
        assertEquals(syntheticSongId(MusicPlatform.QQMusic, "0039MnYb0qxYhV"), first.id)
        assertEquals("晴天", first.name)
        assertEquals("周杰伦", first.artist)
        assertEquals("叶惠美", first.album)
        assertEquals(269_000L, first.durationMs)
        assertEquals(
            "https://y.gtimg.cn/music/photo_new/T002R300x300M000002fRO0N4FftzY.jpg",
            first.coverUrl,
        )
        assertEquals("0039MnYb0qxYhV", first.sourceId)
        // 取流要 media_mid，不能再存数字 songid
        assertEquals("003Qui1q2u1Zho", first.platformExtra)
        assertEquals("002fRO0N4FftzY", first.albumSourceId)
        assertEquals("0025NhlN2yWrP4", first.artistSourceId)

        val second = songs[1]
        assertEquals("好不容易", second.name)
        assertEquals("毛不易/合唱", second.artist)
        assertEquals("平凡的一天", second.album)
        assertEquals(210_000L, second.durationMs)
        assertNull(second.coverUrl)
        // 没有 file.media_mid 时退回 songmid，保持旧缓存可解析
        assertEquals("001n1M454UuqcG", second.platformExtra)
    }

    @Test
    fun parseQqSearchRejectsMissingBodyOrList() {
        assertNull(NodeSearch.parseQqSearch(null))
        assertNull(NodeSearch.parseQqSearch(JSONObject("""{"other":1}""")))
        assertNull(NodeSearch.parseQqSearch(JSONObject("""{"body":{}}""")))
    }

    @Test
    fun parseQqSearchEmptyListIsRealNoResult() {
        val songs = NodeSearch.parseQqSearch(JSONObject("""{"body":{"item_song":[]}}"""))!!
        assertTrue(songs.isEmpty())
    }

    @Test
    fun parseKugouSearchMapsFieldsAndSkipsBrokenRows() {
        val json =
            JSONObject(
                """
                {
                  "status": 1,
                  "data": {
                    "lists": [
                      {
                        "FileHash": "HASH128",
                        "SongName": "你的微笑 (Live)",
                        "SingerName": "毛不易",
                        "AlbumName": "歌手·当打之年",
                        "AlbumID": "12345",
                        "MixSongID": "999",
                        "EMixSongID": null,
                        "Duration": 240,
                        "Image": "http://imge.kugou.com/stdmusic/{size}/cover.jpg",
                        "SingerId": [77]
                      },
                      {"SongName": "缺 hash 的坏行"},
                      null
                    ]
                  }
                }
                """.trimIndent(),
            )
        val songs = NodeSearch.parseKugouSearch(json)!!
        assertEquals(1, songs.size)
        val song = songs[0]
        assertEquals("HASH128", song.sourceId)
        assertEquals("你的微笑 (Live)", song.name)
        assertEquals("毛不易", song.artist)
        assertEquals("歌手·当打之年", song.album)
        assertEquals(240_000L, song.durationMs)
        assertEquals("https://imge.kugou.com/stdmusic/240/cover.jpg", song.coverUrl)
        assertEquals("999", song.platformExtra)
        assertEquals("12345", song.albumSourceId)
        assertEquals("77", song.artistSourceId)
    }

    @Test
    fun parseKugouSearchRejectsMissingLists() {
        assertNull(NodeSearch.parseKugouSearch(null))
        assertNull(NodeSearch.parseKugouSearch(JSONObject("""{"data":{}}""")))
        assertNull(NodeSearch.parseKugouSearch(JSONObject("""{"status":0,"error_code":20028}""")))
    }

    @Test
    fun parseKugouAlbumsMapsFieldsAndUpgradesCoverToHttps() {
        val json =
            JSONObject(
                """
                {
                  "status": 1,
                  "data": {
                    "lists": [
                      {
                        "albumid": 960399,
                        "albumname": "最伟大的作品",
                        "singer": "周杰伦",
                        "img": "http://imge.kugou.com/stdmusic/{size}/20220714.jpg",
                        "publish_time": "2022-07-15",
                        "songcount": 12
                      },
                      {"albumid": "bad-row"},
                      null
                    ]
                  }
                }
                """.trimIndent(),
            )

        val albums = NodeSearch.parseKugouAlbums(json)
        assertEquals(1, albums.size)
        val album = albums.single()
        assertEquals(960399L, album.id)
        assertEquals("960399", album.sourceId)
        assertEquals("最伟大的作品", album.name)
        assertEquals("周杰伦", album.artist)
        assertEquals(MusicPlatform.Kugou, album.platform)
        assertEquals("https://imge.kugou.com/stdmusic/240/20220714.jpg", album.coverUrl)
        assertTrue(NodeSearch.parseKugouAlbums(JSONObject("""{"data":{}}""")).isEmpty())
    }

    @Test
    fun parseKugouArtistsMapsPascalCaseFieldsAndAvatarTemplate() {
        val json =
            JSONObject(
                """
                {
                  "status": 1,
                  "data": {
                    "lists": [
                      {
                        "AuthorId": 3520,
                        "AuthorName": "周杰伦",
                        "Avatar": "http://singerimg.kugou.com/uploadpic/softhead/{size}/abc.jpg",
                        "FirstFrameImage": "http://singerimg.kugou.com/uploadpic/softhead/{size}/frame.jpg",
                        "AlbumCount": 43
                      },
                      {"AuthorId": 1, "AuthorName": ""}
                    ]
                  }
                }
                """.trimIndent(),
            )

        val artists = NodeSearch.parseKugouArtists(json)
        assertEquals(1, artists.size)
        val artist = artists.single()
        assertEquals(3520L, artist.id)
        assertEquals("3520", artist.sourceId)
        assertEquals("周杰伦", artist.name)
        assertEquals(MusicPlatform.Kugou, artist.platform)
        assertEquals(
            "https://singerimg.kugou.com/uploadpic/softhead/240/abc.jpg",
            artist.coverUrl,
        )
        assertTrue(NodeSearch.parseKugouArtists(null).isEmpty())
    }
}
