package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.SelfCheckLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 自检展示规则：堆内存比例与 85% 告警阈值、可用空间的文案与告警阈值、播放进度 / 状态文案、
 * Node 文件大小单位切换。
 */
class SelfCheckPolicyTest {
    @Test
    fun heapRatioAndDetail() {
        assertEquals(0, SelfCheckPolicy.heapRatio(usedMb = 50, maxMb = 0))
        assertEquals(50, SelfCheckPolicy.heapRatio(usedMb = 50, maxMb = 100))
        assertEquals("已用 50MB / 上限 100MB（50%）", SelfCheckPolicy.heapDetail(50, 100))
    }

    @Test
    fun heapWarnsAtEightyFivePercentOrAbove() {
        assertFalse(SelfCheckPolicy.heapWarn(usedMb = 84, maxMb = 100))
        assertTrue(SelfCheckPolicy.heapWarn(usedMb = 85, maxMb = 100))
        assertTrue(SelfCheckPolicy.heapWarn(usedMb = 100, maxMb = 100))
        assertFalse("上限为 0 时比例为 0，不告警", SelfCheckPolicy.heapWarn(usedMb = 100, maxMb = 0))
    }

    @Test
    fun storageFreeLevelWarnsWhenUnreadableOrBelowFiveHundredMb() {
        assertEquals(SelfCheckLevel.Warn, SelfCheckPolicy.storageFreeLevel(-1))
        assertEquals(SelfCheckLevel.Warn, SelfCheckPolicy.storageFreeLevel(0))
        assertEquals(SelfCheckLevel.Warn, SelfCheckPolicy.storageFreeLevel(499))
        assertEquals(SelfCheckLevel.Pass, SelfCheckPolicy.storageFreeLevel(500))
        assertEquals(SelfCheckLevel.Pass, SelfCheckPolicy.storageFreeLevel(20_000))
    }

    @Test
    fun storageFreeTextSwitchesToGbAtTenThousandMb() {
        assertEquals("无法读取", SelfCheckPolicy.storageFreeText(-1))
        assertEquals("0MB", SelfCheckPolicy.storageFreeText(0))
        assertEquals("499MB", SelfCheckPolicy.storageFreeText(499))
        assertEquals("10239MB", SelfCheckPolicy.storageFreeText(10_239))
        assertEquals("10.0 GB", SelfCheckPolicy.storageFreeText(10_240))
        assertEquals("20.0 GB", SelfCheckPolicy.storageFreeText(20_480))
    }

    @Test
    fun storageFreeDetailOnlyAppendsHintWhenSpaceIsLow() {
        assertEquals("无法读取", SelfCheckPolicy.storageFreeDetail(-1))
        assertEquals("200MB · 空间不足，缓存与下载可能失败", SelfCheckPolicy.storageFreeDetail(200))
        assertEquals("2000MB", SelfCheckPolicy.storageFreeDetail(2_000))
        assertEquals("500MB", SelfCheckPolicy.storageFreeDetail(500))
    }

    @Test
    fun durationFormatsMinutesAndZeroPaddedSeconds() {
        assertEquals("0:00", SelfCheckPolicy.duration(0))
        assertEquals("0:00", SelfCheckPolicy.duration(-5_000))
        assertEquals("0:59", SelfCheckPolicy.duration(59_999))
        assertEquals("1:00", SelfCheckPolicy.duration(60_000))
        assertEquals("1:05", SelfCheckPolicy.duration(65_000))
        assertEquals("3:20", SelfCheckPolicy.duration(200_000))
    }

    @Test
    fun playbackPositionCoversIdlePlayingAndPaused() {
        assertEquals("空闲", SelfCheckPolicy.playbackPosition(false, false, 0, 0))
        assertEquals("空闲", SelfCheckPolicy.playbackPosition(false, true, 65_000, 200_000))
        assertEquals("播放中 1:05 / 3:20", SelfCheckPolicy.playbackPosition(true, true, 65_000, 200_000))
        assertEquals("已暂停", SelfCheckPolicy.playbackPosition(true, false, 65_000, 200_000))
    }

    @Test
    fun fileSizeLabelUsesKbUnderOneMbAndOneDecimalMbOtherwise() {
        assertEquals("0 KB", SelfCheckPolicy.fileSizeLabel(0))
        assertEquals("1 KB", SelfCheckPolicy.fileSizeLabel(1))
        assertEquals("1 KB", SelfCheckPolicy.fileSizeLabel(1_023))
        assertEquals("1 KB", SelfCheckPolicy.fileSizeLabel(1_024))
        assertEquals("5 KB", SelfCheckPolicy.fileSizeLabel(4_608))
        assertEquals("1.0 MB", SelfCheckPolicy.fileSizeLabel(1_048_576))
        assertEquals("5.0 MB", SelfCheckPolicy.fileSizeLabel(5_242_880))
    }

    @Test
    fun platformAccountDetailFallsBackToLoggedIn() {
        assertEquals("小明 · 凭据已保存", SelfCheckPolicy.platformAccountDetail("小明"))
        assertEquals("已登录 · 凭据已保存", SelfCheckPolicy.platformAccountDetail(null))
    }

    @Test
    fun builtInServiceDetailShowsQuestionMarkForBlankValues() {
        assertEquals("QQ=ok · 酷狗=down", SelfCheckPolicy.builtInServiceDetail("ok", "down"))
        assertEquals("QQ=? · 酷狗=?", SelfCheckPolicy.builtInServiceDetail("", "  "))
        assertEquals("QQ=? · 酷狗=?", SelfCheckPolicy.builtInServiceDetail(null, null))
        assertEquals("QQ=ready · 酷狗=?", SelfCheckPolicy.builtInServiceDetail("ready", ""))
    }

    @Test
    fun scriptCheckNoneEnabledIsWarning() {
        val verdict = SelfCheckPolicy.scriptCheck(emptyList(), missingCount = 0)

        assertEquals(SelfCheckLevel.Warn, verdict.level)
        assertEquals("没有启用的脚本，网易云歌曲回退官方接口；其他平台需要 JS 音源", verdict.detail)
    }

    @Test
    fun scriptCheckMissingFilesIsFailure() {
        val verdict = SelfCheckPolicy.scriptCheck(listOf("LX", "IKun"), missingCount = 2)

        assertEquals(SelfCheckLevel.Fail, verdict.level)
        assertEquals("2 个脚本文件缺失，可在「自检与修复」里修复", verdict.detail)
    }

    @Test
    fun scriptCheckAllPresentIsPassWithNames() {
        val verdict = SelfCheckPolicy.scriptCheck(listOf("LX", "IKun"), missingCount = 0)

        assertEquals(SelfCheckLevel.Pass, verdict.level)
        assertEquals("2 个已启用 · LX, IKun", verdict.detail)
    }

    @Test
    fun lyricSourcesDetailMapsSwitches() {
        assertEquals(
            "TTML 开 · 酷狗 KRC 关 · 逐字 开",
            SelfCheckPolicy.lyricSourcesDetail(ttml = true, kugouKrc = false, wordByWord = true),
        )
        assertEquals(
            "TTML 关 · 酷狗 KRC 开 · 逐字 关",
            SelfCheckPolicy.lyricSourcesDetail(ttml = false, kugouKrc = true, wordByWord = false),
        )
    }
}
