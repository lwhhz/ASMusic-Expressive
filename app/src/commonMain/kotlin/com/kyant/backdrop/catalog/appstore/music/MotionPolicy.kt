package com.kyant.backdrop.catalog.appstore.music

/**
 * 「减少动态效果」统一策略。
 *
 * 应用内开关（[MusicState.reduceMotion]）与系统级「移除动画」（动画时长缩放为 0）任一开启即生效；
 * 生效后：
 * - 沉浸式歌词固定使用静态封面背景，不再运行 Pixi 流体背景；
 * - 卡片歌词背景不再流动（即使用户单独开过「卡片流光」）。
 *
 * 这里只做纯布尔换算，方便在 JVM 单元测试里覆盖各种组合。
 */
object MotionPolicy {
    /** 系统动画时长缩放为 0 时视为开启「移除动画」。 */
    fun systemAnimationsOff(animatorDurationScale: Float): Boolean = animatorDurationScale <= 0f

    /** 应用开关与系统设置合并后的最终状态。 */
    fun reduceMotion(
        userEnabled: Boolean,
        systemAnimationsOff: Boolean,
    ): Boolean = userEnabled || systemAnimationsOff

    /** 沉浸式歌词是否使用静态封面背景。 */
    fun useStaticAmllBackground(
        amllStaticBg: Boolean,
        reduceMotion: Boolean,
    ): Boolean = amllStaticBg || reduceMotion

    /** 卡片歌词背景是否流动。 */
    fun lyricCardFlows(
        lyricFlow: Boolean,
        reduceMotion: Boolean,
    ): Boolean = lyricFlow && !reduceMotion
}
