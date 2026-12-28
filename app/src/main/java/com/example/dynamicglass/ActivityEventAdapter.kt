package com.example.dynamicglass

/**
 * Converts already-filtered Android accessibility observations into the
 * platform-independent reducer contract. Text collection and allowlist checks
 * remain the service's responsibility.
 */
internal object ActivityEventAdapter {
    enum class Kind { WINDOW_STATE, WINDOW_CONTENT, NOTIFICATION }

    fun adapt(
        kind: Kind,
        packageName: String?,
        category: String?,
        safeText: String?,
        eventTimeUptimeMs: Long,
        receivedAtUptimeMs: Long,
        receivedAtElapsedMs: Long,
        windowId: Int?,
        rootPackageName: String?
    ): ActivityEvent? {
        val sourcePackage = packageName?.takeIf(String::isNotBlank) ?: return null
        if (kind == Kind.WINDOW_CONTENT && rootPackageName != sourcePackage) return null
        if (kind == Kind.WINDOW_STATE &&
            rootPackageName != null && rootPackageName != sourcePackage
        ) return null

        val type = when (kind) {
            Kind.WINDOW_STATE -> ActivityEventType.WINDOW_STATE
            Kind.WINDOW_CONTENT -> ActivityEventType.WINDOW_CONTENT
            Kind.NOTIFICATION -> ActivityEventType.NOTIFICATION
        }
        return ActivityEvent(
            type = type,
            packageName = sourcePackage,
            category = category?.takeIf(String::isNotBlank),
            text = safeText?.trim()?.take(320)?.takeIf(String::isNotEmpty),
            eventTimeUptimeMs = eventTimeUptimeMs,
            receivedAtUptimeMs = receivedAtUptimeMs,
            receivedAtElapsedMs = receivedAtElapsedMs,
            windowId = windowId,
            // Notifications do not describe the current foreground window.
            rootPackageName = if (kind == Kind.NOTIFICATION) null else rootPackageName
        )
    }

    fun lifecycle(
        type: ActivityEventType,
        receivedAtUptimeMs: Long,
        receivedAtElapsedMs: Long,
        packageName: String? = null
    ) = ActivityEvent(
        type = type,
        packageName = packageName,
        receivedAtUptimeMs = receivedAtUptimeMs,
        receivedAtElapsedMs = receivedAtElapsedMs
    )
}
