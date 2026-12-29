package com.example.dynamicglass

import android.content.Context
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
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class NotificationStoreTest {

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        context.getSharedPreferences("dynamic_glass_notification_state", Context.MODE_PRIVATE)
            .edit().clear().commit()
        NotificationStore.initialize(context)
        NotificationStore.replaceAll(emptyList())
    }

    @After
    fun tearDown() {
        NotificationStore.replaceAll(emptyList())
    }

    @Test
    fun readStateSurvivesStoreReinitializationAndFreshUpdateResetsUnread() {
        NotificationStore.replaceAll(listOf(notice("persisted", timestamp = 100L)))
        assertTrue(NotificationStore.markRead("persisted"))
        assertEquals(0, NotificationStore.unreadCount())

        NotificationStore.initialize(RuntimeEnvironment.getApplication())
        assertEquals(0, NotificationStore.unreadCount())

        NotificationStore.addOrUpdate(notice("persisted", title = "Updated", timestamp = 200L))
        assertEquals(1, NotificationStore.unreadCount())
    }

    @Test
    fun addOrUpdate_returnsTrueOnlyForFirstOccurrenceOfNotificationKey() {
        assertTrue(NotificationStore.addOrUpdate(notice("ongoing", title = "Started", timestamp = 100L)))
        assertFalse(NotificationStore.addOrUpdate(notice("ongoing", title = "Progress 50%", timestamp = 200L)))
        assertFalse(NotificationStore.addOrUpdate(notice("ongoing", title = "Progress 80%", timestamp = 300L)))
        assertTrue(NotificationStore.addOrUpdate(notice("new-message", timestamp = 400L)))
        assertEquals(2, NotificationStore.getCount())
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
    fun queueSortsHighPriorityGroupsFirstAndKeepsSameAppTogether() {
        NotificationStore.replaceAll(
            listOf(
                notice("app-a-normal", timestamp = 900L, priority = 0, packageName = "app-a"),
                notice("app-b-high", timestamp = 700L, priority = 2, packageName = "app-b"),
                notice("app-a-high", timestamp = 800L, priority = 1, packageName = "app-a"),
                notice("app-c-normal", timestamp = 1000L, priority = 0, packageName = "app-c")
            )
        )
        val queue = NotificationStore.getAll()
        assertEquals("app-b-high", queue[0].key)
        assertEquals(listOf("app-a-high", "app-a-normal"), queue.subList(1, 3).map { it.key })
        assertEquals("app-c-normal", queue[3].key)
    }

    @Test
    fun callNotificationsRankAboveOtherPriorityGroups() {
        NotificationStore.replaceAll(
            listOf(
                notice("urgent-priority", timestamp = 900L, priority = 2, packageName = "urgent-app"),
                notice("call", timestamp = 500L, packageName = "call-app").copy(isCall = true)
            )
        )
        assertEquals("call", NotificationStore.getAll().first().key)
    }


    @Test
    fun appGroupsCountNoticesAndCycleBetweenAllAndPerAppViews() {
        NotificationStore.replaceAll(
            listOf(
                notice("chat-1", timestamp = 500L, packageName = "chat"),
                notice("mail-1", timestamp = 400L, packageName = "mail"),
                notice("chat-2", timestamp = 300L, packageName = "chat"),
                notice("mail-2", timestamp = 200L, packageName = "mail"),
                notice("mail-3", timestamp = 100L, packageName = "mail")
            )
        )

        val groups = NotificationStore.appGroups()
        assertEquals(2, groups.size)
        assertEquals(3, groups.first { it.packageName == "mail" }.count)
        assertEquals(2, groups.first { it.packageName == "chat" }.count)
        assertEquals(5, NotificationStore.getCount())

        NotificationStore.cycleGroupFilter()
        assertEquals("chat", NotificationStore.selectedGroup())
        assertEquals(2, NotificationStore.getCount())
        assertTrue(NotificationStore.getAll().size == 5)
        assertTrue(NotificationStore.getCurrent()?.packageName == "chat")
        assertEquals(1, NotificationStore.pageSnapshot().pageCount)

        NotificationStore.cycleGroupFilter()
        assertEquals("mail", NotificationStore.selectedGroup())
        assertEquals(3, NotificationStore.getCount())
        assertEquals(2, NotificationStore.pageSnapshot().pageCount)

        NotificationStore.cycleGroupFilter()
        assertNull(NotificationStore.selectedGroup())
        assertEquals(5, NotificationStore.getCount())
    }


    @Test
    fun groupCyclingUsesDisplayedPriorityOrderAndDirectSelectionWorks() {
        NotificationStore.replaceAll(
            listOf(
                notice("chat-new", timestamp = 900L, priority = 0, packageName = "chat"),
                notice("mail-urgent", timestamp = 500L, priority = 2, packageName = "mail")
            )
        )

        assertEquals("mail", NotificationStore.appGroups().first().packageName)
        NotificationStore.cycleGroupFilter()
        assertEquals("mail", NotificationStore.selectedGroup())
        assertEquals("mail-urgent", NotificationStore.getCurrent()?.key)

        assertTrue(NotificationStore.selectGroup("chat"))
        assertEquals("chat", NotificationStore.selectedGroup())
        assertEquals("chat-new", NotificationStore.getCurrent()?.key)
        assertFalse(NotificationStore.selectGroup("missing"))
        assertEquals("chat", NotificationStore.selectedGroup())

        assertTrue(NotificationStore.selectGroup(null))
        assertNull(NotificationStore.selectedGroup())
        assertEquals("mail-urgent", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun appGroupsTrackUnreadCountsAndOpeningDetailsMarksNoticeRead() {
        NotificationStore.replaceAll(
            listOf(
                notice("chat-1", timestamp = 500L, packageName = "chat"),
                notice("chat-2", timestamp = 400L, packageName = "chat"),
                notice("mail-1", timestamp = 300L, packageName = "mail")
            )
        )
        assertEquals(2, NotificationStore.appGroups().first { it.packageName == "chat" }.unreadCount)
        assertEquals(3, NotificationStore.unreadCount())

        assertTrue(NotificationStore.markRead("chat-1"))
        assertEquals(1, NotificationStore.appGroups().first { it.packageName == "chat" }.unreadCount)
        assertEquals(2, NotificationStore.unreadCount())
        assertFalse(NotificationStore.markRead("missing"))
    }

    @Test
    fun newNotificationUpdateBecomesUnreadAndSnapshotSyncPreservesReadState() {
        NotificationStore.replaceAll(
            listOf(
                notice("chat-1", timestamp = 500L, packageName = "chat"),
                notice("chat-2", timestamp = 400L, packageName = "chat")
            )
        )
        NotificationStore.markRead("chat-1")
        NotificationStore.replaceAll(
            listOf(
                notice("chat-1", title = "Refreshed", timestamp = 600L, packageName = "chat"),
                notice("chat-2", timestamp = 400L, packageName = "chat")
            )
        )
        assertEquals(1, NotificationStore.appGroups().first { it.packageName == "chat" }.unreadCount)

        NotificationStore.addOrUpdate(notice("chat-1", title = "New activity", timestamp = 700L, packageName = "chat"))
        assertEquals(2, NotificationStore.appGroups().first { it.packageName == "chat" }.unreadCount)
    }

    @Test
    fun removingLastNoticeInSelectedAppGroupReturnsToAllApps() {
        NotificationStore.replaceAll(
            listOf(
                notice("chat-1", timestamp = 300L, packageName = "chat"),
                notice("mail-1", timestamp = 200L, packageName = "mail")
            )
        )
        NotificationStore.cycleGroupFilter()
        assertEquals("chat", NotificationStore.selectedGroup())
        NotificationStore.removeByKey("chat-1")
        assertNull(NotificationStore.selectedGroup())
        assertEquals(1, NotificationStore.getCount())
        assertEquals("mail-1", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun dismissingSelectedNoticeKeepsAppGroupFilterOnRemainingItems() {
        NotificationStore.replaceAll(
            listOf(
                notice("chat-1", timestamp = 300L, packageName = "chat"),
                notice("chat-2", timestamp = 200L, packageName = "chat"),
                notice("mail-1", timestamp = 100L, packageName = "mail")
            )
        )
        NotificationStore.cycleGroupFilter()
        assertEquals("chat", NotificationStore.selectedGroup())
        assertTrue(NotificationStore.dismissCurrent())
        assertEquals("chat", NotificationStore.selectedGroup())
        assertEquals(1, NotificationStore.getCount())
        assertEquals("chat-2", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun appGroupPagingNeverLeaksNotificationsFromAnotherPackage() {
        NotificationStore.replaceAll(
            listOf(
                notice("a1", timestamp = 500L, packageName = "a"),
                notice("b1", timestamp = 400L, packageName = "b"),
                notice("a2", timestamp = 300L, packageName = "a"),
                notice("a3", timestamp = 200L, packageName = "a")
            )
        )
        NotificationStore.cycleGroupFilter()
        assertEquals("a", NotificationStore.selectedGroup())
        var page = NotificationStore.pageSnapshot()
        assertEquals("a1", page.first?.key)
        assertEquals("a2", page.second?.key)
        NotificationStore.movePage(true)
        page = NotificationStore.pageSnapshot()
        assertEquals("a3", page.first?.key)
        assertNull(page.second)
        assertEquals("a", NotificationStore.getCurrent()?.packageName)
    }

    @Test
    fun addOrUpdate_enforcesQueueLimit() {
        NotificationStore.replaceAll((1..20).map { notice("notice-$it", timestamp = it.toLong()) })

        assertEquals(15, NotificationStore.getCount())
        assertFalse(NotificationStore.getAll().any { it.key == "notice-1" })
        assertTrue(NotificationStore.getAll().any { it.key == "notice-20" })
    }

    @Test
    fun pageSnapshot_groupsTwoItemsAndLeavesSingleFinalCard() {
        NotificationStore.replaceAll((1..5).map { notice("n$it", timestamp = (10 - it).toLong()) })
        var page = NotificationStore.pageSnapshot()
        assertEquals("n1", page.first?.key)
        assertEquals("n2", page.second?.key)
        assertEquals(0, page.pageIndex)
        assertEquals(3, page.pageCount)
        NotificationStore.movePage(true)
        page = NotificationStore.pageSnapshot()
        assertEquals("n3", page.first?.key)
        assertEquals("n4", page.second?.key)
        assertEquals(1, page.pageIndex)
        NotificationStore.movePage(true)
        page = NotificationStore.pageSnapshot()
        assertEquals("n5", page.first?.key)
        assertNull(page.second)
        assertEquals(2, page.pageIndex)
    }

    @Test
    fun movePageWrapsAcrossPairsAndCardSelectionStaysWithinPage() {
        NotificationStore.replaceAll((1..5).map { notice("n$it", timestamp = (10 - it).toLong()) })
        NotificationStore.selectPageItem(true)
        assertEquals("n2", NotificationStore.getCurrent()?.key)
        assertEquals("n1", NotificationStore.pageSnapshot().first?.key)
        assertEquals("n2", NotificationStore.pageSnapshot().second?.key)
        NotificationStore.movePage(true)
        assertEquals("n3", NotificationStore.getCurrent()?.key)
        NotificationStore.movePage(true)
        assertEquals("n5", NotificationStore.getCurrent()?.key)
        NotificationStore.movePage(true)
        assertEquals("n1", NotificationStore.getCurrent()?.key)
        NotificationStore.movePage(false)
        assertEquals("n5", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun getNext_returnsTheImmediateNextCarouselItemFromCurrentSelection() {
        NotificationStore.replaceAll(
            listOf(
                notice("first", timestamp = 300L),
                notice("second", timestamp = 200L),
                notice("third", timestamp = 100L)
            )
        )
        NotificationStore.next()

        assertEquals("second", NotificationStore.getCurrent()?.key)
        assertEquals("third", NotificationStore.getNext()?.key)

        NotificationStore.next()
        assertEquals("first", NotificationStore.getNext()?.key)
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
    fun higherPriorityNotificationPreemptsCombinedQueueSelection() {
        NotificationStore.replaceAll(
            listOf(
                notice("normal", timestamp = 500L, priority = 1, packageName = "chat"),
                notice("older", timestamp = 400L, priority = 1, packageName = "mail")
            )
        )
        NotificationStore.next()
        assertEquals("older", NotificationStore.getCurrent()?.key)

        NotificationStore.addOrUpdate(
            notice("urgent", timestamp = 600L, priority = 5, packageName = "alerts")
        )

        assertEquals("urgent", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun higherPriorityPreemptionKeepsTwoCardPageAndSelectionAligned() {
        NotificationStore.replaceAll(
            (1..5).map { index ->
                notice(
                    "notice-$index",
                    timestamp = (1_000L - index),
                    priority = 1,
                    packageName = "app-$index"
                )
            }
        )
        NotificationStore.selectPageItem(true)
        assertEquals("notice-2", NotificationStore.getCurrent()?.key)

        NotificationStore.addOrUpdate(
            notice("urgent", timestamp = 10L, priority = 5, packageName = "urgent-app")
        )

        val page = NotificationStore.pageSnapshot()
        assertEquals("urgent", NotificationStore.getCurrent()?.key)
        assertEquals("urgent", page.first?.key)
        assertEquals(0, page.selectedIndex)
        assertEquals(0, page.pageIndex)
        assertEquals(3, page.pageCount)
    }

    @Test
    fun replaceAll_keepsOlderHighPriorityNoticeWhenEnforcingQueueLimit() {
        val recentNotices = (1..16).map { index ->
            notice(
                "recent-$index",
                timestamp = (1_000L - index),
                priority = 0,
                packageName = "recent-$index"
            )
        }
        val olderUrgent = notice(
            "older-urgent",
            timestamp = 1L,
            priority = 5,
            packageName = "urgent-app"
        )

        NotificationStore.replaceAll(recentNotices + olderUrgent)

        assertEquals(15, NotificationStore.getCount())
        assertEquals("older-urgent", NotificationStore.getCurrent()?.key)
        assertTrue(NotificationStore.getAll().any { it.key == "older-urgent" })
        assertFalse(NotificationStore.getAll().any { it.key == "recent-16" })
    }

    @Test
    fun priorityIncreaseDuringSnapshotSyncPreemptsCombinedQueueSelection() {
        NotificationStore.replaceAll(
            listOf(
                notice("normal", timestamp = 500L, priority = 1, packageName = "chat"),
                notice("urgent", timestamp = 400L, priority = 1, packageName = "mail")
            )
        )
        NotificationStore.next()
        assertEquals("urgent", NotificationStore.getCurrent()?.key)

        NotificationStore.replaceAll(
            listOf(
                notice("normal", timestamp = 500L, priority = 1, packageName = "chat"),
                notice("urgent", timestamp = 600L, priority = 5, packageName = "mail")
            )
        )

        assertEquals("urgent", NotificationStore.getCurrent()?.key)
    }

    @Test
    fun priorityReordering_keepsSelectedNoticeAndAppFilterStable() {
        NotificationStore.replaceAll(
            listOf(
                notice("a-first", timestamp = 400L, priority = 0, packageName = "app-a"),
                notice("a-selected", timestamp = 300L, priority = 0, packageName = "app-a"),
                notice("b-normal", timestamp = 200L, priority = 0, packageName = "app-b")
            )
        )
        assertTrue(NotificationStore.selectGroup("app-a"))
        NotificationStore.next()
        assertEquals("a-selected", NotificationStore.getCurrent()?.key)

        // A newly arriving urgent notice moves app-b ahead of app-a.
        NotificationStore.addOrUpdate(
            notice("b-urgent", timestamp = 500L, priority = 5, packageName = "app-b")
        )
        assertEquals("app-a", NotificationStore.selectedGroup())
        assertEquals("a-selected", NotificationStore.getCurrent()?.key)

        // Updating the selected item can reorder both its app group and its
        // position within that group, but must not steal the user's selection.
        NotificationStore.addOrUpdate(
            notice("a-selected", title = "Urgent update", timestamp = 600L, priority = 5, packageName = "app-a")
        )
        assertEquals("app-a", NotificationStore.selectedGroup())
        assertEquals("a-selected", NotificationStore.getCurrent()?.key)
        assertEquals("Urgent update", NotificationStore.getCurrent()?.title)
    }

    @Test
    fun priorityReordering_duringActiveSnapshotSync_preservesSelectedNotice() {
        NotificationStore.replaceAll(
            listOf(
                notice("a-first", timestamp = 400L, priority = 0, packageName = "app-a"),
                notice("a-selected", timestamp = 300L, priority = 0, packageName = "app-a"),
                notice("b-normal", timestamp = 200L, priority = 0, packageName = "app-b")
            )
        )
        assertTrue(NotificationStore.selectGroup("app-a"))
        NotificationStore.next()
        assertEquals("a-selected", NotificationStore.getCurrent()?.key)

        NotificationStore.replaceAll(
            listOf(
                notice("b-urgent", timestamp = 500L, priority = 5, packageName = "app-b"),
                notice("a-first", timestamp = 400L, priority = 0, packageName = "app-a"),
                notice("a-selected", title = "Synced urgent update", timestamp = 600L, priority = 5, packageName = "app-a")
            )
        )

        assertEquals("app-a", NotificationStore.selectedGroup())
        assertEquals("a-selected", NotificationStore.getCurrent()?.key)
        assertEquals("Synced urgent update", NotificationStore.getCurrent()?.title)
    }

    private fun notice(
        key: String,
        title: String = key,
        timestamp: Long,
        priority: Int = 0,
        packageName: String = key
    ) = NoticeItem(
        key = key,
        appName = "Test",
        title = title,
        text = "Body",
        isCall = false,
        timestamp = timestamp,
        packageName = packageName,
        priority = priority
    )
}
