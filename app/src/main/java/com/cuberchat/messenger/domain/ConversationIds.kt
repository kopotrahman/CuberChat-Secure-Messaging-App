package com.cuberchat.messenger.domain

/**
 * Deterministic IDs for 1:1 conversations.
 *
 * Both participants compute the same ID (`<lowerUid>_<higherUid>`) without a
 * lookup. Firestore rules rely on this format to authorise access, so it must
 * stay in sync with `firestore.rules`.
 */
object ConversationIds {
    const val SEPARATOR = "_"

    fun forPair(userA: String, userB: String): String {
        require(userA.isNotBlank() && userB.isNotBlank()) { "User IDs must not be blank" }
        require(userA != userB) { "A conversation needs two different users" }
        require(SEPARATOR !in userA && SEPARATOR !in userB) { "User IDs must not contain '$SEPARATOR'" }
        return if (userA < userB) "$userA$SEPARATOR$userB" else "$userB$SEPARATOR$userA"
    }

    /** The two participant UIDs, in canonical (sorted) order. */
    fun participants(conversationId: String): List<String> {
        val parts = conversationId.split(SEPARATOR)
        require(parts.size == 2 && parts[0] < parts[1]) { "Not a canonical conversation ID" }
        return parts
    }
}
