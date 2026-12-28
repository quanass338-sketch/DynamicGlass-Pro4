package com.example.dynamicglass

/** Prevents an untouched choice-only RemoteInput from submitting its first suggestion. */
internal object NotificationReplyChoicePolicy {
    fun selectedChoice(position: Int, choices: List<String>): String? =
        if (position <= 0) null else choices.getOrNull(position - 1)
}
