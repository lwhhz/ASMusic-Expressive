package com.kyant.backdrop.catalog

import com.kyant.backdrop.catalog.appstore.music.CollectOutcome
import com.kyant.backdrop.catalog.appstore.music.CollectOutcomePolicy
import org.junit.Assert.assertEquals
import org.junit.Test

class CollectOutcomePolicyTest {
    @Test
    fun successfulAddReturnsAdded() {
        assertEquals(CollectOutcome.Added, CollectOutcomePolicy.forMutation(add = true, ok = true))
    }

    @Test
    fun successfulRemoveReturnsRemoved() {
        assertEquals(CollectOutcome.Removed, CollectOutcomePolicy.forMutation(add = false, ok = true))
    }

    @Test
    fun failedMutationsReturnFailed() {
        assertEquals(CollectOutcome.Failed, CollectOutcomePolicy.forMutation(add = true, ok = false))
        assertEquals(CollectOutcome.Failed, CollectOutcomePolicy.forMutation(add = false, ok = false))
    }

    @Test
    fun removeToastUsesRemovedWording() {
        assertEquals("已从「我的歌单」移除", CollectOutcomePolicy.message(CollectOutcome.Removed, "我的歌单"))
        assertEquals("已加入「我的歌单」", CollectOutcomePolicy.message(CollectOutcome.Added, "我的歌单"))
        assertEquals("「我的歌单」已是目标状态", CollectOutcomePolicy.message(CollectOutcome.AlreadyThere, "我的歌单"))
        assertEquals("该歌单暂不支持写入", CollectOutcomePolicy.message(CollectOutcome.Unsupported, "我的歌单"))
        assertEquals("操作失败，请稍后重试", CollectOutcomePolicy.message(CollectOutcome.Failed, "我的歌单"))
    }
}
