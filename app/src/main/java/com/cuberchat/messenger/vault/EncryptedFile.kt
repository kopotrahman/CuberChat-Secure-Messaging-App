package com.cuberchat.messenger.vault

import java.io.File

/** A small file whose contents are always encrypted with [MetaCipher]. Writes are atomic. */
class EncryptedFile(private val file: File, private val cipher: MetaCipher) {

    fun exists(): Boolean = file.exists()

    fun read(): ByteArray? = if (file.exists()) cipher.decrypt(file.readBytes()) else null

    fun write(plaintext: ByteArray) {
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeBytes(cipher.encrypt(plaintext))
        if (!temp.renameTo(file)) {
            file.delete()
            check(temp.renameTo(file)) { "Could not replace ${file.name}" }
        }
    }

    fun delete() {
        file.delete()
    }
}
