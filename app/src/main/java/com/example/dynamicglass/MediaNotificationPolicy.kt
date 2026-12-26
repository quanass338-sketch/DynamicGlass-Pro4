package com.example.dynamicglass

data class ActiveMediaNotification(
    val packageName: String,
    val category: String?,
    val template: String?
)

object MediaNotificationPolicy {
    fun hasMatchingSourceNotification(
        sessionPackage: String?,
        notifications: Iterable<ActiveMediaNotification>
    ): Boolean {
        val targetPackage = sessionPackage?.takeIf { it.isNotBlank() } ?: return false
        return notifications.any { notification ->
            notification.packageName == targetPackage &&
                (notification.category == "transport" ||
                    notification.template?.contains("MediaStyle", ignoreCase = true) == true)
        }
    }
}
