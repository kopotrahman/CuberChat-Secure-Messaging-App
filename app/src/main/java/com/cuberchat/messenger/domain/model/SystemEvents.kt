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

    fun timerSetByMe(seconds: Long) = "$TIMER_BY_ME$seconds"

    fun timerSetByPeer(seconds: Long) = "$TIMER_BY_PEER$seconds"

    sealed interface Event {
        data object KeyChanged : Event
        data object Undecryptable : Event
        data class TimerChanged(val seconds: Long, val byMe: Boolean) : Event
        data object Unknown : Event
    }

    fun parse(code: String): Event = when {
        code == KEY_CHANGED -> Event.KeyChanged
        code == UNDECRYPTABLE -> Event.Undecryptable
        code.startsWith(TIMER_BY_ME) -> code.removePrefix(TIMER_BY_ME).toLongOrNull()
            ?.let { Event.TimerChanged(it, byMe = true) } ?: Event.Unknown
        code.startsWith(TIMER_BY_PEER) -> code.removePrefix(TIMER_BY_PEER).toLongOrNull()
            ?.let { Event.TimerChanged(it, byMe = false) } ?: Event.Unknown
        else -> Event.Unknown
    }
}
