package com.cuberchat.messenger.data.push

import java.security.MessageDigest

/**
 * Remembers which waiting messages were already notified about, so the
 * periodic inbox check does not repeat a notification every 15 minutes.
 *
 * Only truncated SHA-256 hashes of random message IDs are kept (in plain
 * preferences, because the vault may be locked): they reveal nothing about
 * contacts or content. The set only ever holds what is currently waiting.
 */
object InboxFingerprints {
    private const val HEX_CHARS = 16

    fun of(messageId: String): String =
        MessageDigest.getInstance("SHA-256").digest(messageId.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
            .take(HEX_CHARS)

    data class Update(val remembered: Set<String>, val newIds: Set<String>)

    /**
     * @param remembered fingerprints stored after the previous check.
     * @param pendingIds message IDs waiting on the server now.
     * @return what to store next, and which pending IDs have not been seen before.
     */
    fun update(remembered: Set<String>, pendingIds: Collection<String>): Update {
        val current = pendingIds.associateBy(::of)
        val newIds = current.filterKeys { it !in remembered }.values.toSet()
        return Update(remembered = current.keys, newIds = newIds)
    }
}
