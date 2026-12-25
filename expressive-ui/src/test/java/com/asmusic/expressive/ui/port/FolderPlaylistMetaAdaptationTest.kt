package com.asmusic.expressive.ui.port

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class FolderPlaylistMetaAdaptationTest {
    @Test
    fun adaptStatusLabelCoversAllStates() {
        assertEquals("待适配", FolderPlaylistMeta.adaptStatusLabel(metadata(FolderPlaylistMeta.ADAPT_PENDING, total = 3)))
        assertEquals("适配中", FolderPlaylistMeta.adaptStatusLabel(metadata(FolderPlaylistMeta.ADAPT_RUNNING, total = 3)))
        assertEquals("已适配", FolderPlaylistMeta.adaptStatusLabel(metadata(FolderPlaylistMeta.ADAPT_COMPLETED, total = 3)))
        assertEquals("部分未匹配", FolderPlaylistMeta.adaptStatusLabel(metadata(FolderPlaylistMeta.ADAPT_PARTIAL, total = 3, matched = 1)))
        assertEquals("未匹配", FolderPlaylistMeta.adaptStatusLabel(metadata(FolderPlaylistMeta.ADAPT_PARTIAL, total = 3, matched = 0)))
        assertEquals("未匹配", FolderPlaylistMeta.adaptStatusLabel(metadata(FolderPlaylistMeta.ADAPT_UNMATCHED, total = 3, matched = 0)))
        assertEquals("适配失败", FolderPlaylistMeta.adaptStatusLabel(metadata(FolderPlaylistMeta.ADAPT_FAILED, total = 3)))
    }

    @Test
    fun adaptStatusLabelIgnoresMissingStateOrEmptyTotal() {
        assertNull(FolderPlaylistMeta.adaptStatusLabel(emptyMap()))
        assertNull(FolderPlaylistMeta.adaptStatusLabel(metadata(FolderPlaylistMeta.ADAPT_RUNNING, total = 3, omitTotal = true)))
        val emptyStatus =
            mapOf(
                FolderPlaylistMeta.KEY_ADAPT_STATUS to FolderPlaylistMeta.ADAPT_COMPLETED,
                FolderPlaylistMeta.KEY_ADAPT_TOTAL to "0",
            )
        assertNull(FolderPlaylistMeta.adaptStatusLabel(emptyStatus))
        assertNull(FolderPlaylistMeta.adaptStatusLabel(metadata("unknown", total = 3)))
    }

    @Test
    fun withAdaptStatusAppendsOnlyWhenLabelExists() {
        val base = "文件夹 · 12 首"
        assertEquals("文件夹 · 12 首 · 已适配", FolderPlaylistMeta.withAdaptStatus(base, metadata(FolderPlaylistMeta.ADAPT_COMPLETED, total = 12)))
        assertEquals(base, FolderPlaylistMeta.withAdaptStatus(base, emptyMap()))
        assertEquals(base, FolderPlaylistMeta.withAdaptStatus(base, metadata(FolderPlaylistMeta.ADAPT_COMPLETED, total = 0)))
    }

    private fun metadata(
        status: String,
        total: Int,
        matched: Int = 0,
        omitTotal: Boolean = false,
    ): Map<String, String> =
        buildMap {
            put(FolderPlaylistMeta.KEY_ADAPT_STATUS, status)
            if (!omitTotal) put(FolderPlaylistMeta.KEY_ADAPT_TOTAL, total.toString())
            put(FolderPlaylistMeta.KEY_ADAPT_MATCHED, matched.toString())
        }
}
