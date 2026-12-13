package com.cuberchat.messenger.vault

/**
 * The secret inside a slot. Whether a vault is the decoy, and which database
 * file it uses, exist only inside this encrypted payload, never on disk in
 * the clear.
 */
class SlotPayload(
    val isDecoy: Boolean,
    /** 0 -> vault_a.db, 1 -> vault_b.db. */
    val fileIndex: Int,
    val dbKey: ByteArray,
) {
    init {
        require(fileIndex == 0 || fileIndex == 1) { "fileIndex must be 0 or 1" }
        require(dbKey.size == DB_KEY_BYTES) { "dbKey must be $DB_KEY_BYTES bytes" }
    }

    fun encode(): ByteArray = byteArrayOf(VERSION, if (isDecoy) 1 else 0, fileIndex.toByte()) + dbKey

    fun wipe() = dbKey.fill(0)

    companion object {
        const val DB_KEY_BYTES = 32
        const val ENCODED_BYTES = 3 + DB_KEY_BYTES
        private const val VERSION: Byte = 1

        fun decode(bytes: ByteArray): SlotPayload {
            require(bytes.size == ENCODED_BYTES && bytes[0] == VERSION) { "Unknown slot payload" }
            require(bytes[1] == 0.toByte() || bytes[1] == 1.toByte()) { "Bad vault kind" }
            return SlotPayload(
                isDecoy = bytes[1] == 1.toByte(),
                fileIndex = bytes[2].toInt(),
                dbKey = bytes.copyOfRange(3, ENCODED_BYTES),
            )
        }
    }
}

/** One wrapped DB key: PBKDF2 salt + AES-GCM(iv || ciphertext || tag). */
class VaultSlot(val salt: ByteArray, val sealed: ByteArray) {
    init {
        require(salt.size == SlotCrypto.SALT_BYTES) { "Bad salt size" }
        require(sealed.size == SEALED_BYTES) { "Bad sealed size" }
    }

    companion object {
        const val SEALED_BYTES = 12 + SlotPayload.ENCODED_BYTES + 16
        const val ENCODED_BYTES = SlotCrypto.SALT_BYTES + SEALED_BYTES
    }
}

/** Both slots, in random order. Nothing here says which one is real. */
class VaultMetadata(val slots: List<VaultSlot>) {
    init {
        require(slots.size == 2) { "A vault has exactly two slots" }
    }

    fun encode(): ByteArray = byteArrayOf(VERSION) + slots.flatMap { (it.salt + it.sealed).asList() }

    fun withSlot(index: Int, slot: VaultSlot) =
        VaultMetadata(slots.mapIndexed { i, existing -> if (i == index) slot else existing })

    companion object {
        private const val VERSION: Byte = 1

        fun decode(bytes: ByteArray): VaultMetadata {
            require(bytes.size == 1 + 2 * VaultSlot.ENCODED_BYTES && bytes[0] == VERSION) { "Unknown vault metadata" }
            return VaultMetadata(
                List(2) { i ->
                    val start = 1 + i * VaultSlot.ENCODED_BYTES
                    val saltEnd = start + SlotCrypto.SALT_BYTES
                    VaultSlot(
                        salt = bytes.copyOfRange(start, saltEnd),
                        sealed = bytes.copyOfRange(saltEnd, start + VaultSlot.ENCODED_BYTES),
                    )
                },
            )
        }
    }
}
