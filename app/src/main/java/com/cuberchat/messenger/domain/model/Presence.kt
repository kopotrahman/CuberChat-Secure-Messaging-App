package com.cuberchat.messenger.domain.model

/** What a contact last reported about being in the app. Times are epoch millis. */
data class Presence(val online: Boolean, val lastSeenAt: Long)

/** What the chat header shows. */
sealed interface ActiveStatus {
    data object Online : ActiveStatus
    data class LastSeen(val at: Long) : ActiveStatus
}

object PresencePolicy {
    /** An open app repeats "online" this often. */
    const val HEARTBEAT_MS = 60_000L

    /** Without a heartbeat for this long the phone lost its connection or the app was killed. */
    const val STALE_AFTER_MS = 150_000L

    /** @return null when there is nothing to show (status hidden or never shared). */
    fun statusOf(presence: Presence?, nowMs: Long): ActiveStatus? = when {
        presence == null -> null
        presence.online && nowMs - presence.lastSeenAt < STALE_AFTER_MS -> ActiveStatus.Online
        else -> ActiveStatus.LastSeen(presence.lastSeenAt)
    }
}
