package com.example.notificationreader

/** A fresh installation and an upgrade both start silent until a headset is chosen. */
internal enum class Destination { SELECTED, HEADSETS, SYSTEM }
internal enum class OutsideHeadset { SILENT, GENERIC, APP_NAME }

internal data class ListeningPolicy(
    val destination: Destination = Destination.SELECTED,
    val address: String = "",
    val outside: OutsideHeadset = OutsideHeadset.SILENT,
    val pauseOnConversation: Boolean = true,
    val muted: Boolean = false
) {
    fun blocked(conversation: Boolean) = muted || (pauseOnConversation && conversation)

    fun accepts(output: Output): Boolean = when (destination) {
        Destination.SYSTEM -> true
        Destination.HEADSETS -> output.bluetooth && output.headset && validAddress(output.address)
        Destination.SELECTED -> output.bluetooth && validAddress(address) &&
            address.equals(output.address, ignoreCase = true)
    }

    /** Only the chosen rendering can enter the queue. Never promote a public cue after reconnect. */
    fun plan(
        text: String,
        application: String?,
        predicted: List<Output>,
        conversation: Boolean
    ): Announcement? {
        if (blocked(conversation) || text.isBlank()) return null
        val manual = application == null
        if (destination == Destination.SYSTEM) return Announcement(text, manual, null)
        val output = predicted.singleOrNull() ?: return null
        if (accepts(output)) return Announcement(text, manual, output)
        if (manual || !output.phoneSpeaker || output.bluetooth) return null
        val cue = when (outside) {
            OutsideHeadset.SILENT -> return null
            OutsideHeadset.GENERIC -> "Nowa wiadomość"
            OutsideHeadset.APP_NAME -> application?.takeIf { it.isNotBlank() } ?: return null
        }
        return Announcement(cue, false, output)
    }

    companion object {
        private val mac = Regex("([0-9A-Fa-f]{2}:){5}[0-9A-Fa-f]{2}")
        fun validAddress(value: String) = mac.matches(value) && value != "00:00:00:00:00:00" &&
            value != "02:00:00:00:00:00" && !value.equals("FF:FF:FF:FF:FF:FF", true)
    }
}

internal data class Output(
    val id: Int,
    val address: String = "",
    val bluetooth: Boolean = false,
    val headset: Boolean = false,
    val phoneSpeaker: Boolean = false
)

internal data class Announcement(val text: String, val manual: Boolean, val output: Output?) {
    // The port ID also changes on reconnection. Do not follow a route to another device.
    fun matches(actual: List<Output>): Boolean = output == null || actual.singleOrNull() == output
}

internal class SpeechQueue(private val capacity: Int = 8) {
    private val waiting = ArrayDeque<Announcement>()
    fun offer(item: Announcement) {
        if (item.manual) clear()
        if (waiting.size >= capacity) waiting.removeFirst()
        waiting.addLast(item)
    }
    fun next(): Announcement? = waiting.removeFirstOrNull()
    fun clear() = waiting.clear()
}
