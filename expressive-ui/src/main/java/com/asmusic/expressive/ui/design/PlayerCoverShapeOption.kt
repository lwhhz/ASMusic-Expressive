package com.asmusic.expressive.ui.design

import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialShapes
import androidx.graphics.shapes.RoundedPolygon

/**
 * Player artwork silhouette options. [Auto] keeps the per-track shape derived from the track key;
 * every other entry pins the player cover (and its rhythm ripple) to a chosen MaterialShape.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
enum class PlayerCoverShapeOption(
    val id: String,
    val label: String,
    val polygon: RoundedPolygon?,
) {
    Auto("auto", "跟随歌曲", null),
    Cookie4("cookie4", "四边曲奇", MaterialShapes.Cookie4Sided),
    Cookie6("cookie6", "六边曲奇", MaterialShapes.Cookie6Sided),
    Cookie7("cookie7", "七边曲奇", MaterialShapes.Cookie7Sided),
    Cookie9("cookie9", "九边曲奇", MaterialShapes.Cookie9Sided),
    Cookie12("cookie12", "十二边曲奇", MaterialShapes.Cookie12Sided),
    PuffyDiamond("puffy_diamond", "蓬松菱形", MaterialShapes.PuffyDiamond),
    Slanted("slanted", "斜切", MaterialShapes.Slanted),
    Sunny("sunny", "阳光", MaterialShapes.Sunny),
    ;

    fun resolve(trackKey: String): RoundedPolygon = polygon ?: ExpressiveShapes.trackCover(trackKey)

    companion object {
        fun fromId(id: String): PlayerCoverShapeOption = entries.firstOrNull { it.id == id } ?: Auto
    }
}
