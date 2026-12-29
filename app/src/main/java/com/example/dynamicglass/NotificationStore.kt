package com.example.dynamicglass

import android.app.PendingIntent
import android.graphics.Bitmap
import android.app.RemoteInput
import android.content.Context
import android.os.Handler
import android.os.Looper
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.CopyOnWriteArrayList

data class NoticeAction(
    val label: String,
    val pendingIntent: PendingIntent,
    val requiresReply: Boolean = false,
    val remoteInputs: List<RemoteInput> = emptyList()
)

data class NoticeItem(
    val key: String,
    val appName: String,
    val title: String,
    val text: String,
    val isCall: Boolean,
    val timestamp: Long,
    val otpCode: String? = OtpDetector.extract("$title $text"),
    val actions: List<NoticeAction> = emptyList(),
    val appIcon: Bitmap? = null,
    val packageName: String = "",
    val contentIntent: PendingIntent? = null,
    val priority: Int = 0
) {
    fun queuePriority(): Int = if (isCall) 100 else priority
    fun formattedTime(): String {
        return try {
            SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(timestamp))
        } catch (_: Exception) {
            ""
        }
    }
}

data class NoticeQueueSnapshot(
    val current: NoticeItem?,
    val currentIndex: Int,
    val totalCount: Int,
    val groupPosition: Int,
    val groupSize: Int
)

data class NoticePageSnapshot(
    val first: NoticeItem?,
    val second: NoticeItem?,
    val pageIndex: Int,
    val pageCount: Int,
    val selectedIndex: Int
)

data class NoticeAppGroup(
    val packageName: String,
    val appName: String,
    val count: Int,
    val unreadCount: Int
)

object NotificationStore {
    private const val MAX_NOTICES = 15
    private const val STATE_PREFS = "dynamic_glass_notification_state"
    private const val READ_KEYS_PREF = "read_notification_keys"
    private val lock = Any()
    private val items = mutableListOf<NoticeItem>()
    private val readKeys = mutableSetOf<String>()
    private var appContext: Context? = null

    /** Loads locally persisted read markers before the notification listener syncs. */
    fun initialize(context: Context) {
        synchronized(lock) {
            appContext = context.applicationContext
            readKeys.clear()
            readKeys.addAll(
                appContext?.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
                    ?.getStringSet(READ_KEYS_PREF, emptySet())
                    .orEmpty()
            )
        }
    }

    private fun persistReadKeysLocked() {
        appContext?.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
            ?.edit()
            ?.putStringSet(READ_KEYS_PREF, readKeys.toSet())
            ?.apply()
    }
    private var recentlyDismissed: NoticeItem? = null
    private var selectedGroupPackage: String? = null
    private val listeners = CopyOnWriteArrayList<() -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    var currentIndex: Int = 0
        private set

    @Volatile
    var isPermissionGranted: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                notifyListeners()
            }
        }

    fun addListener(listener: () -> Unit) {
        if (!listeners.contains(listener)) listeners.add(listener)
    }

    fun removeListener(listener: () -> Unit) {
        listeners.remove(listener)
    }

    private fun notifyListeners() {
        mainHandler.post {
            listeners.forEach { listener ->
                try {
                    listener()
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun sanitize(item: NoticeItem): NoticeItem? {
        val safeKey = item.key.trim()
        if (safeKey.isEmpty()) return null
        val safeTitle = item.title.replace("\n", " ").replace("\r", " ").trim().take(120)
        val safeText = item.text.replace("\n", " ").replace("\r", " ").trim().take(240)
        val safeApp = item.appName.replace("\n", " ").replace("\r", " ").trim().take(40)
        return item.copy(key = safeKey, appName = safeApp, title = safeTitle, text = safeText, otpCode = OtpDetector.extract("$safeTitle $safeText"), actions = item.actions.take(2))
    }

    /**
     * Inserts or refreshes a notification. Returns true only when this key was
     * not already present, allowing callers to distinguish a new post from
     * ongoing progress/text updates to the same system notification.
     */
    fun addOrUpdate(item: NoticeItem): Boolean {
        val sanitized = sanitize(item) ?: return false
        val isNew = synchronized(lock) {
            val existed = items.any { it.key == sanitized.key }
            val selectedKey = items.getOrNull(currentIndex)?.key

            // A newly posted update makes an older undo snapshot for this key stale.
            if (recentlyDismissed?.key == sanitized.key) recentlyDismissed = null

            items.removeAll { it.key == sanitized.key }
            // A fresh post/update returns this notification to unread state.
            if (readKeys.remove(sanitized.key)) persistReadKeysLocked()
            items.add(0, sanitized)
            sortGroupedLocked()
            while (items.size > MAX_NOTICES) items.removeAt(items.lastIndex)
            currentIndex = selectedKey?.let { key -> items.indexOfFirst { it.key == key }.takeIf { it >= 0 } }
                ?: 0
            normalizeSelectionLocked()
            val selectedPriority = items.getOrNull(currentIndex)?.queuePriority()
            val highestPriority = items.firstOrNull()?.queuePriority()
            if (NotificationPreemptionPolicy.shouldPreempt(
                    selectedPriority = selectedPriority,
                    highestPriority = highestPriority,
                    isGroupFiltered = selectedGroupPackage != null
                )
            ) {
                currentIndex = 0
            }
            !existed
        }
        notifyListeners()
        return isNew
    }

    /** Hides a notice from the island only; the system notification remains untouched. */
    fun dismissCurrent(): Boolean {
        val removed = synchronized(lock) {
            if (items.isEmpty()) return@synchronized null
            val index = currentIndex.coerceIn(0, items.lastIndex)
            val item = items.removeAt(index)
            recentlyDismissed = item
            normalizeSelectionLocked()
            item
        }
        if (removed != null) notifyListeners()
        return removed != null
    }

    fun undoDismiss(): Boolean {
        val restored = synchronized(lock) {
            val item = recentlyDismissed ?: return@synchronized false
            val selectedKey = items.getOrNull(currentIndex)?.key
            val previousIndex = currentIndex

            recentlyDismissed = null
            items.removeAll { it.key == item.key }
            items.add(item)
            sortGroupedLocked()
            while (items.size > MAX_NOTICES) items.removeAt(items.lastIndex)

            // Undo should restore the hidden item without stealing focus from
            // a different notification the user is currently viewing.
            val selectedIndex = selectedKey?.let { key ->
                items.indexOfFirst { it.key == key }.takeIf { it >= 0 }
            }
            val restoredIndex = items.indexOfFirst { it.key == item.key }.takeIf { it >= 0 }
            currentIndex = selectedIndex ?: restoredIndex ?: previousIndex
            normalizeSelectionLocked()
            true
        }
        if (restored) notifyListeners()
        return restored
    }

    fun hasUndo(): Boolean = synchronized(lock) { recentlyDismissed != null }

    fun removeByKey(key: String) {
        val safeKey = key.trim()
        if (safeKey.isEmpty()) return
        val changed = synchronized(lock) {
            val selectedKey = items.getOrNull(currentIndex)?.key
            val previousIndex = currentIndex
            val removedFromQueue = items.removeAll { it.key == safeKey }
            val clearedUndo = recentlyDismissed?.key == safeKey

            if (clearedUndo) recentlyDismissed = null
            val removedReadMarker = readKeys.remove(safeKey)
            if (removedReadMarker) persistReadKeysLocked()

            if (removedFromQueue) {
                // Preserve the selected notification by identity when another item is removed.
                currentIndex = selectedKey?.let { selected ->
                    items.indexOfFirst { it.key == selected }.takeIf { it >= 0 }
                } ?: previousIndex
                normalizeSelectionLocked()
            }

            removedFromQueue || clearedUndo
        }
        if (changed) notifyListeners()
    }

    fun clearAll() {
        val changed = synchronized(lock) {
            val hadState = items.isNotEmpty() || recentlyDismissed != null

            items.clear()
            // Keep read markers while the listener reconnects. replaceAll() prunes
            // markers for notifications that are no longer active.
            recentlyDismissed = null
            selectedGroupPackage = null
            currentIndex = 0

            hadState
        }
        if (changed) notifyListeners()
    }

    fun getAll(): List<NoticeItem> = synchronized(lock) { items.toList() }
    fun getCount(): Int = synchronized(lock) { visibleItemsLocked().size }

    fun appGroups(): List<NoticeAppGroup> = synchronized(lock) { appGroupsLocked() }

    private fun appGroupsLocked(): List<NoticeAppGroup> =
        items.groupBy { groupKey(it) }
            .values
            .sortedWith(
                compareByDescending<List<NoticeItem>> { group -> group.maxOfOrNull { it.queuePriority() } ?: 0 }
                    .thenByDescending { group -> group.maxOfOrNull { it.timestamp } ?: 0L }
            )
            .map { group ->
                val representative = group.maxWithOrNull(
                    compareBy<NoticeItem> { it.queuePriority() }.thenBy { it.timestamp }
                ) ?: group.first()
                NoticeAppGroup(
                    groupKey(representative),
                    representative.appName,
                    group.size,
                    group.count { it.key !in readKeys }
                )
            }

    fun selectedGroup(): String? = synchronized(lock) { selectedGroupPackage }

    /** Marks a notification read after the user opens its details or launches its app. */
    fun markRead(key: String): Boolean {
        val changed = synchronized(lock) {
            if (items.none { it.key == key }) return@synchronized false
            readKeys.add(key).also { if (it) persistReadKeysLocked() }
        }
        if (changed) notifyListeners()
        return changed
    }

    fun unreadCount(): Int = synchronized(lock) { items.count { it.key !in readKeys } }

    /** Cycles in the same priority order used by the visible app-group list. */
    fun cycleGroupFilter() {
        val changed = synchronized(lock) {
            val groups = appGroupsLocked().map { it.packageName }
            if (groups.isEmpty()) return@synchronized false
            val current = selectedGroupPackage
            val next = if (current == null) groups.first()
                else {
                    val index = groups.indexOf(current)
                    if (index < 0 || index == groups.lastIndex) null else groups[index + 1]
                }
            if (next == current) return@synchronized false
            selectGroupLocked(next)
        }
        if (changed) notifyListeners()
    }

    /** Selects one app group directly; null restores the combined all-apps queue. */
    fun selectGroup(packageName: String?): Boolean {
        val changed = synchronized(lock) {
            if (packageName != null && appGroupsLocked().none { it.packageName == packageName }) {
                return@synchronized false
            }
            if (selectedGroupPackage == packageName) return@synchronized false
            selectGroupLocked(packageName)
        }
        if (changed) notifyListeners()
        return changed
    }

    private fun selectGroupLocked(packageName: String?): Boolean {
        selectedGroupPackage = packageName
        currentIndex = if (packageName == null) 0
            else items.indexOfFirst { groupKey(it) == packageName }.coerceAtLeast(0)
        normalizeSelectionLocked()
        return true
    }

    fun currentAppGroupPosition(): Pair<Int, Int> = synchronized(lock) {
        val current = items.getOrNull(currentIndex) ?: return@synchronized 0 to 0
        val group = items.filter { groupKey(it) == groupKey(current) }
        val position = group.indexOfFirst { it.key == current.key } + 1
        position.coerceAtLeast(1) to group.size
    }

    fun getCurrent(): NoticeItem? = synchronized(lock) {
        val visible = visibleItemsLocked()
        if (visible.isEmpty()) return null
        visible.getOrNull(visibleCurrentIndexLocked(visible))
    }

    /** Returns the next carousel card using the active all-apps or app-group view. */
    fun getNext(): NoticeItem? = synchronized(lock) {
        val visible = visibleItemsLocked()
        if (visible.size < 2) return null
        visible.getOrNull((visibleCurrentIndexLocked(visible) + 1) % visible.size)
    }

    /** Returns the two cards belonging to the current page. */
    fun pageSnapshot(): NoticePageSnapshot = synchronized(lock) {
        val visible = visibleItemsLocked()
        if (visible.isEmpty()) return@synchronized NoticePageSnapshot(null, null, 0, 0, 0)
        val selected = visibleCurrentIndexLocked(visible)
        val pageCount = (visible.size + 1) / 2
        val pageIndex = (selected / 2).coerceIn(0, pageCount - 1)
        val firstIndex = pageIndex * 2
        NoticePageSnapshot(visible.getOrNull(firstIndex), visible.getOrNull(firstIndex + 1), pageIndex, pageCount, selected)
    }

    /** Changes the selected card without leaving the current filtered page. */
    fun selectPageItem(second: Boolean): Pair<NoticeItem?, NoticeItem?> = synchronized(lock) {
        val visible = visibleItemsLocked()
        val selected = visibleCurrentIndexLocked(visible)
        val outgoing = visible.getOrNull(selected)
        if (visible.isNotEmpty()) {
            val pageStart = (selected / 2) * 2
            val target = pageStart + if (second) 1 else 0
            visible.getOrNull(target)?.let { targetItem ->
                currentIndex = items.indexOfFirst { it.key == targetItem.key }.coerceAtLeast(0)
            }
        }
        outgoing to visibleItemsLocked().getOrNull(visibleCurrentIndexLocked(visibleItemsLocked()))
    }

    /** Advances by one two-card page and wraps within the active app group. */
    fun movePage(forward: Boolean): Pair<NoticeItem?, NoticeItem?> = synchronized(lock) {
        val visible = visibleItemsLocked()
        val selected = visibleCurrentIndexLocked(visible)
        val outgoing = visible.getOrNull(selected)
        if (visible.size > 1) {
            val pageCount = (visible.size + 1) / 2
            val currentPage = selected / 2
            val targetPage = if (forward) (currentPage + 1) % pageCount else if (currentPage == 0) pageCount - 1 else currentPage - 1
            val targetItem = visible[(targetPage * 2).coerceAtMost(visible.lastIndex)]
            currentIndex = items.indexOfFirst { it.key == targetItem.key }.coerceAtLeast(0)
        }
        val updated = visibleItemsLocked()
        outgoing to updated.getOrNull(visibleCurrentIndexLocked(updated))
    }

    fun next() {
        val changed = synchronized(lock) {
            val visible = visibleItemsLocked()
            if (visible.size > 1) {
                val target = visible[(visibleCurrentIndexLocked(visible) + 1) % visible.size]
                currentIndex = items.indexOfFirst { it.key == target.key }.coerceAtLeast(0)
                true
            } else false
        }
        if (changed) notifyListeners()
    }

    fun prev() {
        val changed = synchronized(lock) {
            val visible = visibleItemsLocked()
            if (visible.size > 1) {
                val selected = visibleCurrentIndexLocked(visible)
                val target = visible[if (selected == 0) visible.lastIndex else selected - 1]
                currentIndex = items.indexOfFirst { it.key == target.key }.coerceAtLeast(0)
                true
            } else false
        }
        if (changed) notifyListeners()
    }

    /**
     * Moves the selection and returns the outgoing/incoming items under one lock.
     * This prevents a concurrent notification update from splitting a transition
     * across two different queue states.
     */
    fun moveSelection(forward: Boolean): Pair<NoticeItem?, NoticeItem?> {
        val result = synchronized(lock) {
            val visible = visibleItemsLocked()
            val selected = visibleCurrentIndexLocked(visible)
            val outgoing = visible.getOrNull(selected)
            if (visible.size > 1) {
                val target = visible[if (forward) (selected + 1) % visible.size else if (selected == 0) visible.lastIndex else selected - 1]
                currentIndex = items.indexOfFirst { it.key == target.key }.coerceAtLeast(0)
            }
            outgoing to visibleItemsLocked().getOrNull(visibleCurrentIndexLocked(visibleItemsLocked()))
        }
        if (result.first?.key != result.second?.key) notifyListeners()
        return result
    }

    /** Returns all queue fields used by one rendered notification row from one state. */
    fun queueSnapshot(): NoticeQueueSnapshot = synchronized(lock) {
        val visible = visibleItemsLocked()
        val selected = visibleCurrentIndexLocked(visible)
        val current = visible.getOrNull(selected)
        if (current == null) {
            NoticeQueueSnapshot(null, 0, 0, 0, 0)
        } else {
            val group = visible.filter { groupKey(it) == groupKey(current) }
            val position = group.indexOfFirst { it.key == current.key } + 1
            NoticeQueueSnapshot(current, selected, visible.size, position.coerceAtLeast(1), group.size)
        }
    }

    fun replaceAll(newItems: List<NoticeItem>) {
        // Sort and enforce the queue limit with the same priority-aware
        // ordering used by incremental updates. Timestamp-only truncation here
        // could discard an older urgent notice before it gets ranked.
        val cleaned = newItems.mapNotNull { sanitize(it) }
            .distinctBy { it.key }
        synchronized(lock) {
            val selectedKey = items.getOrNull(currentIndex)?.key
            val retainedReadKeys = readKeys.intersect(cleaned.map { it.key }.toSet())
            readKeys.clear()
            readKeys.addAll(retainedReadKeys)
            persistReadKeysLocked()
            recentlyDismissed = null
            items.clear()
            items.addAll(cleaned)
            if (selectedGroupPackage != null && items.none { groupKey(it) == selectedGroupPackage }) selectedGroupPackage = null
            sortGroupedLocked()
            while (items.size > MAX_NOTICES) items.removeAt(items.lastIndex)
            currentIndex = selectedKey?.let { key -> items.indexOfFirst { it.key == key }.takeIf { it >= 0 } }
                ?: 0
            normalizeSelectionLocked()
            val selectedPriority = items.getOrNull(currentIndex)?.queuePriority()
            val highestPriority = items.firstOrNull()?.queuePriority()
            if (NotificationPreemptionPolicy.shouldPreempt(
                    selectedPriority = selectedPriority,
                    highestPriority = highestPriority,
                    isGroupFiltered = selectedGroupPackage != null
                )
            ) {
                currentIndex = 0
            }
        }
        notifyListeners()
    }

    /** Keeps a filtered view attached to a real notification group after queue mutations. */
    private fun normalizeSelectionLocked() {
        val selected = selectedGroupPackage
        if (selected != null) {
            val firstInGroup = items.indexOfFirst { groupKey(it) == selected }
            if (firstInGroup < 0) {
                selectedGroupPackage = null
                currentIndex = 0
            } else if (items.getOrNull(currentIndex)?.let { groupKey(it) } != selected) {
                currentIndex = firstInGroup
            }
        }
        clampIndexLocked()
    }

    private fun visibleItemsLocked(): List<NoticeItem> =
        selectedGroupPackage?.let { selected -> items.filter { groupKey(it) == selected } } ?: items

    private fun visibleCurrentIndexLocked(visible: List<NoticeItem>): Int {
        if (visible.isEmpty()) return 0
        val selectedKey = items.getOrNull(currentIndex)?.key
        return visible.indexOfFirst { it.key == selectedKey }.takeIf { it >= 0 } ?: 0
    }

    private fun groupKey(item: NoticeItem): String =
        item.packageName.ifBlank { item.appName }.ifBlank { item.key }

    private fun sortGroupedLocked() {
        // Keep each app's notifications together. Rank app groups by their
        // strongest notification first, then by the newest item in that group.
        val groups = items.groupBy { groupKey(it) }
            .values
            .sortedWith(
                compareByDescending<List<NoticeItem>> { group -> group.maxOfOrNull { it.queuePriority() } ?: 0 }
                    .thenByDescending { group -> group.maxOfOrNull { it.timestamp } ?: 0L }
            )
        items.clear()
        groups.forEach { group ->
            items.addAll(group.sortedWith(
                compareByDescending<NoticeItem> { it.queuePriority() }
                    .thenByDescending { it.timestamp }
            ))
        }
    }

    private fun clampIndexLocked() {
        currentIndex = if (items.isEmpty()) 0 else currentIndex.coerceIn(0, items.lastIndex)
    }
}
