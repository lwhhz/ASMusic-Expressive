package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.MotionPolicy
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「减少动态效果」策略：应用开关与系统移除动画的合并规则。 */
class MotionPolicyTest {
    @Test
    fun systemAnimatorScaleZeroMeansAnimationsOff() {
        assertTrue(MotionPolicy.systemAnimationsOff(0f))
        assertTrue(MotionPolicy.systemAnimationsOff(-1f))
        assertFalse(MotionPolicy.systemAnimationsOff(1f))
        assertFalse(MotionPolicy.systemAnimationsOff(0.5f))
    }

    @Test
    fun reduceMotionCombinesUserSwitchAndSystemSetting() {
        assertFalse(MotionPolicy.reduceMotion(userEnabled = false, systemAnimationsOff = false))
        assertTrue(MotionPolicy.reduceMotion(userEnabled = true, systemAnimationsOff = false))
        assertTrue(MotionPolicy.reduceMotion(userEnabled = false, systemAnimationsOff = true))
        assertTrue(MotionPolicy.reduceMotion(userEnabled = true, systemAnimationsOff = true))
    }

    @Test
    fun staticAmllBackgroundIsForcedByReduceMotion() {
        assertFalse(MotionPolicy.useStaticAmllBackground(amllStaticBg = false, reduceMotion = false))
        assertTrue(MotionPolicy.useStaticAmllBackground(amllStaticBg = true, reduceMotion = false))
        assertTrue(MotionPolicy.useStaticAmllBackground(amllStaticBg = false, reduceMotion = true))
        assertTrue(MotionPolicy.useStaticAmllBackground(amllStaticBg = true, reduceMotion = true))
    }

    @Test
    fun lyricCardFlowRequiresUserOptInAndNoReduceMotion() {
        assertFalse(MotionPolicy.lyricCardFlows(lyricFlow = false, reduceMotion = false))
        assertTrue(MotionPolicy.lyricCardFlows(lyricFlow = true, reduceMotion = false))
        assertFalse(MotionPolicy.lyricCardFlows(lyricFlow = false, reduceMotion = true))
        assertFalse(MotionPolicy.lyricCardFlows(lyricFlow = true, reduceMotion = true))
    }
}
