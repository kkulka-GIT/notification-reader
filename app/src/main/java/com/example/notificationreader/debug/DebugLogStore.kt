package com.example.notificationreader.debug

object DebugLogStore {
    private const val MAX_ENTRIES = 100
    private val entries = mutableListOf<DebugLogEntry>()

    var enabled = false
        @Synchronized set(value) {
            field = value
            if (!value) entries.clear()
        }

    @Synchronized
    fun clear() = entries.clear()

    @Synchronized
    fun add(notificationKey: String?, stage: String, message: String) {
        if (!enabled) return
        entries.add(
            DebugLogEntry(
                timestamp = System.currentTimeMillis(),
                notificationKey = notificationKey,
                stage = stage,
                message = message
            )
        )
        while (entries.size > MAX_ENTRIES) {
            entries.removeAt(0)
        }
    }

    @Synchronized
    fun forNotification(notificationKey: String): List<DebugLogEntry> {
        return entries.filter { it.notificationKey == notificationKey }
    }

    @Synchronized
    fun all(): List<DebugLogEntry> {
        return entries.toList()
    }
}
