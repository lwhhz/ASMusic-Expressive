package com.asmusic.expressive.ui.design

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.graphics.shapes.RoundedPolygon

/**
 * 歌单封面轮廓选项。`Auto` 跟随歌单默认 MaterialShape（按 [ExpressiveShapes.playlistCover]
 * 的 stableKey 稳定推导）；其余选项把该歌单的卡片、详情页与心动页模块封面固定到所选形状。
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
enum class PlaylistCoverShapeOption(
    val id: String,
    val label: String,
    val polygon: RoundedPolygon?,
) {
    Auto("auto", "跟随歌单", null),
    Cookie4("cookie4", "四边曲奇", MaterialShapes.Cookie4Sided),
    Cookie6("cookie6", "六边曲奇", MaterialShapes.Cookie6Sided),
    Cookie7("cookie7", "七边曲奇", MaterialShapes.Cookie7Sided),
    Cookie9("cookie9", "九边曲奇", MaterialShapes.Cookie9Sided),
    Cookie12("cookie12", "十二边曲奇", MaterialShapes.Cookie12Sided),
    PuffyDiamond("puffy_diamond", "蓬松菱形", MaterialShapes.PuffyDiamond),
    Slanted("slanted", "斜切", MaterialShapes.Slanted),
    Sunny("sunny", "阳光", MaterialShapes.Sunny),
    ;

    fun resolve(stableKey: String): RoundedPolygon = polygon ?: ExpressiveShapes.playlistCover(stableKey)

    companion object {
        fun fromId(id: String?): PlaylistCoverShapeOption = entries.firstOrNull { it.id == id } ?: Auto

        /** 解析某张歌单最终使用的封面形状；未自定义或 id 未知时回退到默认形状。 */
        fun resolve(
            stableKey: String,
            shapeId: String?,
        ): RoundedPolygon = fromId(shapeId).resolve(stableKey)
    }
}

/** 当前生效的歌单自定义封面形状映射（`PlaylistUi.stableKey -> PlaylistCoverShapeOption.id`）。 */
val LocalPlaylistCoverShapeIds = compositionLocalOf<Map<String, String>> { emptyMap() }

/** 在 Composable 中解析歌单最终封面形状，自动响应自定义形状偏好变化。 */
@Composable
fun playlistCoverShapeFor(stableKey: String): RoundedPolygon =
    PlaylistCoverShapeOption.resolve(stableKey, LocalPlaylistCoverShapeIds.current[stableKey])
