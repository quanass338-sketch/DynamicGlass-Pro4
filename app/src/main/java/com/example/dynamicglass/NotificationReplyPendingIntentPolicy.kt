package com.example.dynamicglass

/** RemoteInput results must be delivered through a mutable notification PendingIntent. */
internal object NotificationReplyPendingIntentPolicy {
    fun canSendRemoteInput(pendingIntentIsImmutable: Boolean): Boolean =
        !pendingIntentIsImmutable
}
