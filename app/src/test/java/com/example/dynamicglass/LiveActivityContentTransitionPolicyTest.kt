package com.example.dynamicglass

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveActivityContentTransitionPolicyTest {
    private fun snapshot(headline: String, detail: String = "detail", status: String = "进行中") =
        LiveActivityStore.Snapshot("app", "导航", "$headline $detail", headline, detail, status, 1L)

    @Test
    fun animatesChangedHeadlineForSameActivity() {
        assertTrue(LiveActivityContentTransitionPolicy.shouldAnimate(snapshot("直行"), snapshot("右转")))
    }

    @Test
    fun animatesChangedDetailOrStatus() {
        assertTrue(LiveActivityContentTransitionPolicy.shouldAnimate(snapshot("右转"), snapshot("右转", "前方路口")))
        assertTrue(LiveActivityContentTransitionPolicy.shouldAnimate(snapshot("右转"), snapshot("右转", status = "即将到达")))
    }

    @Test
    fun doesNotAnimateUnchangedPresentation() {
        assertFalse(LiveActivityContentTransitionPolicy.shouldAnimate(snapshot("直行"), snapshot("直行")))
    }

    @Test
    fun doesNotAnimateWhenActivityIdentityChanges() {
        val previous = snapshot("直行")
        val other = previous.copy(packageName = "other")
        assertFalse(LiveActivityContentTransitionPolicy.shouldAnimate(previous, other))
    }

    @Test
    fun doesNotAnimateInitialSnapshot() {
        assertFalse(LiveActivityContentTransitionPolicy.shouldAnimate(null, snapshot("直行")))
    }
}
