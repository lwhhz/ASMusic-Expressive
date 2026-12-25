package com.kyant.backdrop.catalog.appstore.music

/**
 * Single source of truth for AMLL lyric font-family indices.
 * Order matches SystemFontLabels and Android's FAMILY_NAMES (8 entries):
 * 默认 / 细体 / 紧缩 / 中黑 / 衬线 / 等宽 / 手写 / 圆润.
 */
object AmllFontFamilyPolicy {
    const val MIN_INDEX = 0
    const val MAX_INDEX = 7

    fun clamp(index: Int): Int = index.coerceIn(MIN_INDEX, MAX_INDEX)
}
