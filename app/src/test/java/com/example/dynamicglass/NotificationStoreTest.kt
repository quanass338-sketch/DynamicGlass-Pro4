package com.example.dynamicglass

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificationStoreTest {

    @Before
    fun setUp() {
        NotificationStore.replaceAll(emptyList())
    }

    @After
    fun tearDown() {
        NotificationStore.replaceAll(emptyList())
    }

    @Test
    fun addOrUpdate_replacesSameKeyAndKeepsSelectedNotification() {
        val first = notice("first", timestamp = 300L)
        val selected = notice("selected", timestamp = 200L)
        NotificationStore.replaceAll(listOf(first, selected))
        NotificationStore.next()

        NotificationStore.addOrUpdate(notice("first", title = "Updated", timestamp = 400L))

        assertEquals("selected", NotificationStore.getCurrent()?.key)
        assertEquals("Updated", NotificationStore.getAll().first { it.key == "first" }.title)
        assertEquals(2, NotificationStore.getCount())
    }

    @Test
    fun addOrUpdate_selectsNewOtpWithoutChangingOrdinarySelectionPolicy() {
        NotificationStore.replaceAll(
            listOf(notice("first", timestamp = 300L), notice("selected", timestamp = 200L))
        )
        NotificationStore.next()
        assertEquals("selected", NotificationStore.getCurrent()?.key)

        NotificationStore.addOrUpdate(
            NoticeItem(
                key = "otp",
                appName = "Messages",
                title = "验证码 482916",
                text = "您的验证码为 482916",
                isCall = false,
                timestamp = 400L,
                packageName = "messages"
            )
        )

        assertEquals("otp", NotificationStore.getCurrent()?.key)
        assertEquals("482916", NotificationStore.getCurrent()?.otpCode)
    }

    @Test
    fun removingOtpRestoresPreviouslySelectedNotification() {
        NotificationStore.replaceAll(
            listOf(notice("newest", timestamp = 300L), notice("chosen", timestamp = 200L), notice("oldest", timestamp = 100L))
        )
        NotificationStore.next()
        assertEquals("chosen", NotificationStore.getCurrent()?.key)

        NotificationStore.addOrUpdate(otpNotice("otp-system", 400L))
        assertEquals("otp-system", NotificationStore.getCurrent()?.key)

        NotificationStore.removeByKey("otp-system")
        assertEquals("chosen", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun dismissingOtpRestoresPreviouslySelectedNotification() {
        NotificationStore.replaceAll(
            listOf(notice("newest", timestamp = 300L), notice("chosen", timestamp = 200L))
        )
        NotificationStore.next()
        NotificationStore.addOrUpdate(otpNotice("otp-hidden", 400L))

        assertTrue(NotificationStore.dismissCurrent())
        assertEquals("chosen", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun otpUpdateWithoutCodeRestoresPreviouslySelectedNotification() {
        NotificationStore.replaceAll(
            listOf(notice("newest", timestamp = 300L), notice("chosen", timestamp = 200L))
        )
        NotificationStore.next()
        NotificationStore.addOrUpdate(otpNotice("otp-update", 400L))
        NotificationStore.addOrUpdate(
            NoticeItem(
                key = "otp-update", appName = "Messages", title = "Message",
                text = "No verification code now", isCall = false, timestamp = 500L,
                packageName = "messages"
            )
        )

        assertEquals("chosen", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun addOrUpdate_enforcesQueueLimit() {
        NotificationStore.replaceAll((1..20).map { notice("notice-$it", timestamp = it.toLong()) })

        assertEquals(15, NotificationStore.getCount())
        assertFalse(NotificationStore.getAll().any { it.key == "notice-1" })
        assertTrue(NotificationStore.getAll().any { it.key == "notice-20" })
    }

    @Test
    fun undoDismiss_restoresHiddenNoticeWithoutStealingSelection() {
        NotificationStore.replaceAll(
            listOf(
                notice("first", timestamp = 300L),
                notice("second", timestamp = 200L),
                notice("third", timestamp = 100L)
            )
        )

        assertTrue(NotificationStore.dismissCurrent())
        assertEquals("second", NotificationStore.getCurrent()?.key)
        assertTrue(NotificationStore.hasUndo())

        assertTrue(NotificationStore.undoDismiss())

        assertEquals("second", NotificationStore.getCurrent()?.key)
        assertNotNull(NotificationStore.getAll().firstOrNull { it.key == "first" })
        assertFalse(NotificationStore.hasUndo())
    }

    @Test
    fun systemRemoval_invalidatesUndoForSameKey() {
        NotificationStore.replaceAll(listOf(notice("hidden", timestamp = 200L)))
        assertTrue(NotificationStore.dismissCurrent())

        NotificationStore.removeByKey("hidden")

        assertFalse(NotificationStore.hasUndo())
        assertFalse(NotificationStore.undoDismiss())
        assertNull(NotificationStore.getCurrent())
    }

    @Test
    fun newUpdateForDismissedKey_invalidatesOldUndoSnapshot() {
        NotificationStore.replaceAll(
            listOf(notice("hidden", title = "Old", timestamp = 200L), notice("other", timestamp = 100L))
        )
        assertTrue(NotificationStore.dismissCurrent())

        NotificationStore.addOrUpdate(notice("hidden", title = "New", timestamp = 300L))

        assertFalse(NotificationStore.hasUndo())
        assertFalse(NotificationStore.undoDismiss())
        assertEquals("New", NotificationStore.getAll().first { it.key == "hidden" }.title)
    }

    @Test
    fun clearAndReplaceAll_clearUndoState() {
        NotificationStore.replaceAll(listOf(notice("hidden", timestamp = 200L)))
        assertTrue(NotificationStore.dismissCurrent())
        NotificationStore.clearAll()

        assertEquals(0, NotificationStore.getCount())
        assertFalse(NotificationStore.hasUndo())
        assertFalse(NotificationStore.undoDismiss())

        NotificationStore.replaceAll(listOf(notice("another", timestamp = 100L)))
        assertTrue(NotificationStore.dismissCurrent())
        NotificationStore.replaceAll(listOf(notice("replacement", timestamp = 300L)))

        assertFalse(NotificationStore.hasUndo())
        assertFalse(NotificationStore.undoDismiss())
        assertEquals(listOf("replacement"), NotificationStore.getAll().map { it.key })
    }


    @Test
    fun clearAll_resetsOtpSelectionAcrossListenerLifecycle() {
        NotificationStore.replaceAll(
            listOf(notice("old-newest", timestamp = 300L), notice("old-selected", timestamp = 200L))
        )
        NotificationStore.next()
        NotificationStore.addOrUpdate(otpNotice("old-otp", 400L))
        assertEquals("old-otp", NotificationStore.getCurrent()?.key)

        NotificationStore.clearAll()

        NotificationStore.addOrUpdate(notice("fresh-newest", timestamp = 600L))
        NotificationStore.addOrUpdate(notice("fresh-selected", timestamp = 500L))
        NotificationStore.next()
        assertEquals("fresh-selected", NotificationStore.getCurrent()?.key)
        NotificationStore.addOrUpdate(otpNotice("fresh-otp", 700L))

        NotificationStore.removeByKey("fresh-otp")

        assertEquals("fresh-selected", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun removeByKey_preservesSelectionWhenAnotherNoticeIsRemoved() {
        NotificationStore.replaceAll(
            listOf(
                notice("first", timestamp = 300L),
                notice("selected", timestamp = 200L),
                notice("last", timestamp = 100L)
            )
        )
        NotificationStore.next()

        NotificationStore.removeByKey("first")

        assertEquals("selected", NotificationStore.getCurrent()?.key)
        assertEquals(2, NotificationStore.getCount())
    }

    @Test
    fun removeByKey_movesToValidNeighborWhenSelectedNoticeIsRemoved() {
        NotificationStore.replaceAll(
            listOf(
                notice("first", timestamp = 300L),
                notice("selected", timestamp = 200L),
                notice("last", timestamp = 100L)
            )
        )
        NotificationStore.next()

        NotificationStore.removeByKey("selected")

        assertEquals("last", NotificationStore.getCurrent()?.key)
        assertEquals(2, NotificationStore.getCount())
    }

    @Test
    fun replaceAll_preservesSelectionByKeyWhenPossible() {
        NotificationStore.replaceAll(
            listOf(
                notice("first", timestamp = 300L),
                notice("selected", timestamp = 200L),
                notice("last", timestamp = 100L)
            )
        )
        NotificationStore.next()

        NotificationStore.replaceAll(
            listOf(
                notice("newer", timestamp = 500L),
                notice("selected", title = "Refreshed", timestamp = 100L)
            )
        )

        assertEquals("selected", NotificationStore.getCurrent()?.key)
        assertEquals("Refreshed", NotificationStore.getCurrent()?.title)
    }

    @Test
    fun addOrUpdate_ignoresBlankKeys() {
        NotificationStore.addOrUpdate(notice("   ", timestamp = 100L))

        assertEquals(0, NotificationStore.getCount())
        assertNull(NotificationStore.getCurrent())
    }

    @Test
    fun concurrentAddOrUpdate_keepsKeysUniqueAndQueueWithinLimit() {
        val workers = 8
        val start = CountDownLatch(1)
        val done = CountDownLatch(workers)
        val executor = Executors.newFixedThreadPool(workers)

        try {
            repeat(workers) { worker ->
                executor.execute {
                    try {
                        start.await()
                        repeat(40) { iteration ->
                            val key = "worker-$worker-item-${iteration % 20}"
                            NotificationStore.addOrUpdate(
                                notice(key, title = "Update $iteration", timestamp = (worker * 100 + iteration).toLong())
                            )
                        }
                    } finally {
                        done.countDown()
                    }
                }
            }

            start.countDown()
            assertTrue("Workers did not finish in time", done.await(10, TimeUnit.SECONDS))

            val snapshot = NotificationStore.getAll()
            assertTrue(snapshot.size <= 15)
            assertEquals(snapshot.size, snapshot.map { it.key }.toSet().size)
            assertEquals(snapshot.size, NotificationStore.getCount())
            assertTrue(snapshot.any { it.key == NotificationStore.getCurrent()?.key } || snapshot.isEmpty())
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun concurrentAddAndRemove_keepsQueueSnapshotConsistent() {
        val workers = 8
        val start = CountDownLatch(1)
        val done = CountDownLatch(workers)
        val executor = Executors.newFixedThreadPool(workers)

        try {
            repeat(workers) { worker ->
                executor.execute {
                    try {
                        start.await()
                        repeat(60) { iteration ->
                            val key = "shared-${iteration % 20}"
                            if ((worker + iteration) % 2 == 0) {
                                NotificationStore.addOrUpdate(
                                    notice(key, title = "Worker $worker", timestamp = (worker * 100 + iteration).toLong())
                                )
                            } else {
                                NotificationStore.removeByKey(key)
                            }
                        }
                    } finally {
                        done.countDown()
                    }
                }
            }

            start.countDown()
            assertTrue("Workers did not finish in time", done.await(10, TimeUnit.SECONDS))

            val snapshot = NotificationStore.queueSnapshot()
            val all = NotificationStore.getAll()
            assertTrue(all.size <= 15)
            assertEquals(all.size, all.map { it.key }.toSet().size)
            assertEquals(all.size, snapshot.totalCount)
            if (all.isEmpty()) {
                assertNull(snapshot.current)
                assertEquals(0, snapshot.currentIndex)
            } else {
                assertNotNull(snapshot.current)
                assertTrue(all.any { it.key == snapshot.current?.key })
                assertTrue(snapshot.currentIndex in all.indices)
            }
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun replaceAll_deduplicatesRepeatedNotificationKeys() {
        val original = notice("same-key", title = "Original", timestamp = 100L)
        val duplicate = notice("same-key", title = "Duplicate", timestamp = 200L)
        val other = notice("other-key", timestamp = 150L)

        NotificationStore.replaceAll(listOf(original, duplicate, other))

        assertEquals(2, NotificationStore.getCount())
        assertEquals(1, NotificationStore.getAll().count { it.key == "same-key" })
        assertEquals("Original", NotificationStore.getAll().first { it.key == "same-key" }.title)
    }

    @Test
    fun notificationsFromDifferentAppsKeepIndependentGroups() {
        NotificationStore.replaceAll(
            listOf(
                notice("chat-1", timestamp = 300L).copy(packageName = "com.example.chat", appName = "Chat"),
                notice("mail-1", timestamp = 250L).copy(packageName = "com.example.mail", appName = "Mail"),
                notice("chat-2", timestamp = 200L).copy(packageName = "com.example.chat", appName = "Chat")
            )
        )

        val all = NotificationStore.getAll()
        assertEquals(3, all.size)
        assertEquals("com.example.chat", all[0].packageName)
        assertEquals("com.example.chat", all[1].packageName)
        assertEquals("com.example.mail", all[2].packageName)
        assertEquals(1 to 2, NotificationStore.currentAppGroupPosition())
    }

    private fun otpNotice(key: String, timestamp: Long) = NoticeItem(
        key = key,
        appName = "Messages",
        title = "验证码 482916",
        text = "您的验证码为 482916",
        isCall = false,
        timestamp = timestamp,
        packageName = "messages"
    )

    private fun notice(
        key: String,
        title: String = key,
        timestamp: Long
    ) = NoticeItem(
        key = key,
        appName = "Test",
        title = title,
        text = "Body",
        isCall = false,
        timestamp = timestamp,
        packageName = key
    )
}
