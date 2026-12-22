package com.cuberchat.messenger.vault

import com.cuberchat.messenger.crypto.HpkeCryptoService
import com.cuberchat.messenger.data.local.AppDatabase
import com.cuberchat.messenger.data.local.ContactEntity
import com.cuberchat.messenger.data.local.ConversationEntity
import com.cuberchat.messenger.data.local.MessageEntity
import com.cuberchat.messenger.domain.Clock
import com.cuberchat.messenger.domain.ConversationIds
import com.cuberchat.messenger.domain.model.MessageKind
import com.cuberchat.messenger.domain.model.MessageStatus
import com.cuberchat.messenger.domain.repository.AuthRepository
import com.google.crypto.tink.TinkProtoKeysetFormat
import java.security.SecureRandom
import java.util.Base64
import java.util.UUID
import javax.inject.Inject

/**
 * Fills the decoy vault with plausible, harmless contacts and history so that
 * it is indistinguishable from a lightly used real account.
 *
 * Contacts get random Firebase-style UIDs and real HPKE public keys, so their
 * safety-number screens look normal.
 */
class DecoySeeder @Inject constructor(
    private val clock: Clock,
    private val authRepository: AuthRepository,
) {

    private val random = SecureRandom()

    private data class Line(val fromMe: Boolean, val minutesAgo: Long, val text: String)

    private data class Script(val name: String, val email: String, val lines: List<Line>)

    suspend fun seed(database: AppDatabase) {
        // Conversation IDs must match what the app derives from the signed-in UID.
        val selfId = authRepository.currentUserIdOrNull() ?: randomUid()
        val now = clock.now()
        for (script in SCRIPTS) {
            val contactId = randomUid()
            database.contactDao().insertIfAbsent(
                ContactEntity(contactId, script.email, script.name, randomPublicKey(), verified = false),
            )
            val conversationId = ConversationIds.forPair(selfId, contactId)
            database.conversationDao().insertIfAbsent(ConversationEntity(conversationId, contactId, timerSeconds = 0))
            script.lines.forEach { line ->
                database.messageDao().insert(
                    MessageEntity(
                        id = UUID.randomUUID().toString(),
                        conversationId = conversationId,
                        senderId = if (line.fromMe) selfId else contactId,
                        outgoing = line.fromMe,
                        kind = MessageKind.TEXT,
                        text = line.text,
                        sentAt = now - line.minutesAgo * 60_000L - random.nextInt(50_000),
                        status = MessageStatus.READ,
                        expiresAt = null,
                        expiresInSeconds = 0,
                    ),
                )
            }
        }
    }

    private fun randomUid(): String = buildString {
        repeat(28) { append(UID_ALPHABET[random.nextInt(UID_ALPHABET.length)]) }
    }

    private fun randomPublicKey(): String = Base64.getEncoder().encodeToString(
        TinkProtoKeysetFormat.serializeKeysetWithoutSecret(HpkeCryptoService.generateKeyset().publicKeysetHandle),
    )

    companion object {
        private const val UID_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789"
        private const val DAY = 24 * 60L

        private val SCRIPTS = listOf(
            Script(
                "Amma", "amma.home.dhaka@gmail.com",
                listOf(
                    Line(false, 3 * DAY + 120, "Did you eat lunch?"),
                    Line(true, 3 * DAY + 110, "Yes, rice and dal at the office canteen"),
                    Line(false, 3 * DAY + 100, "Good. Call me tonight when you are free"),
                    Line(false, 95, "Your uncle is visiting on Friday, come for dinner"),
                    Line(true, 80, "Sure, I'll be there by 8"),
                ),
            ),
            Script(
                "Tanvir Hasan", "tanvir.hasan.work@outlook.com",
                listOf(
                    Line(false, 2 * DAY + 300, "Can you share the slides from yesterday's meeting?"),
                    Line(true, 2 * DAY + 290, "Sent them to your email just now"),
                    Line(false, 2 * DAY + 285, "Got it, thanks!"),
                    Line(false, 400, "Standup moved to 10:30 tomorrow"),
                    Line(true, 390, "Noted"),
                ),
            ),
            Script(
                "Nusrat", "nusrat.j.ahmed@gmail.com",
                listOf(
                    Line(true, 5 * DAY, "Happy birthday!! Have an amazing day"),
                    Line(false, 5 * DAY - 30, "Thank you so much! Cake later?"),
                    Line(true, 5 * DAY - 25, "Obviously"),
                    Line(false, DAY + 60, "Movie on Saturday? The new one at Star Cineplex"),
                    Line(true, DAY + 40, "I'm in, 7pm show?"),
                    Line(false, DAY + 35, "Perfect, I'll book the tickets"),
                ),
            ),
            Script(
                "Farhan (Gym)", "farhan.lifts@yahoo.com",
                listOf(
                    Line(false, 4 * DAY, "Leg day tomorrow 6am, don't skip"),
                    Line(true, 4 * DAY - 10, "I'll try my best 😅"),
                    Line(false, 20, "You coming today?"),
                ),
            ),
        )

        /** Identifies the sample chats, so they can be removed once real ones are shown. */
        val SAMPLE_EMAILS: List<String> = SCRIPTS.map { it.email }
    }
}
