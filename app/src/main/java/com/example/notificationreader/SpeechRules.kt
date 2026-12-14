package com.example.notificationreader

data class SpeechRules(
    val pausedUntilMillis: Long = 0,
    val enabled: Boolean = true,
    val mutedPackages: Set<String> = emptySet(),
    val messagesOnly: Boolean = false,
    val skipSummaries: Boolean = true,
    val appNameOnly: Boolean = false
) {
    fun allows(
        packageName: String,
        isGroupSummary: Boolean,
        isMessageOrEmail: Boolean,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean =
        enabled && nowMillis >= pausedUntilMillis && packageName !in mutedPackages &&
            !(skipSummaries && isGroupSummary) && (!messagesOnly || isMessageOrEmail)
}
