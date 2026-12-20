package com.cuberchat.messenger.domain.model

/**
 * Codes stored as the text of [MessageKind.SYSTEM] messages. The UI turns them
 * into localized sentences, so the database never holds UI copy.
 */
object SystemEvents {
    const val KEY_CHANGED = "key_changed"
    const val UNDECRYPTABLE = "undecryptable"
    private const val TIMER_BY_ME = "timer_me:"
    private const val TIMER_BY_PEER = "timer_peer:"
    private const val CALL = "call:"
    private const val NOT_CONNECTED = "-"

    fun timerSetByMe(seconds: Long) = "$TIMER_BY_ME$seconds"

    fun timerSetByPeer(seconds: Long) = "$TIMER_BY_PEER$seconds"

    /**
     * A call record: `call:<v|a>:<o|i>:<seconds|->`.
     * [durationSeconds] is null when the call never connected (missed / not answered).
     */
    fun call(video: Boolean, outgoing: Boolean, durationSeconds: Long?): String =
        "$CALL${if (video) "v" else "a"}:${if (outgoing) "o" else "i"}:${durationSeconds?.coerceAtLeast(0) ?: NOT_CONNECTED}"

    sealed interface Event {
        data object KeyChanged : Event
        data object Undecryptable : Event
        data class TimerChanged(val seconds: Long, val byMe: Boolean) : Event
        data class Call(val video: Boolean, val outgoing: Boolean, val durationSeconds: Long?) : Event
        data object Unknown : Event
    }

    fun parse(code: String): Event = when {
        code == KEY_CHANGED -> Event.KeyChanged
        code == UNDECRYPTABLE -> Event.Undecryptable
        code.startsWith(TIMER_BY_ME) -> code.removePrefix(TIMER_BY_ME).toLongOrNull()
            ?.let { Event.TimerChanged(it, byMe = true) } ?: Event.Unknown
        code.startsWith(TIMER_BY_PEER) -> code.removePrefix(TIMER_BY_PEER).toLongOrNull()
            ?.let { Event.TimerChanged(it, byMe = false) } ?: Event.Unknown
        code.startsWith(CALL) -> parseCall(code.removePrefix(CALL))
        else -> Event.Unknown
    }

    private fun parseCall(body: String): Event {
        val parts = body.split(':')
        if (parts.size != 3 || parts[0] !in setOf("v", "a") || parts[1] !in setOf("o", "i")) return Event.Unknown
        val duration = if (parts[2] == NOT_CONNECTED) null else parts[2].toLongOrNull() ?: return Event.Unknown
        return Event.Call(video = parts[0] == "v", outgoing = parts[1] == "o", durationSeconds = duration)
    }
}
