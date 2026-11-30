package com.cuberchat.messenger.crypto

import com.google.crypto.tink.HybridDecrypt
import com.google.crypto.tink.HybridEncrypt
import com.google.crypto.tink.KeysetHandle
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.TinkProtoKeysetFormat
import com.google.crypto.tink.hybrid.HpkeParameters
import com.google.crypto.tink.hybrid.HybridConfig
import javax.inject.Inject
import javax.inject.Singleton

/**
 * HPKE (RFC 9180) via Tink: DHKEM_X25519_HKDF_SHA256 / HKDF_SHA256 / AES_256_GCM.
 *
 * The associated data is passed as HPKE `info` (Tink's `contextInfo`), which is
 * bound into the key schedule: decryption fails unless it matches exactly.
 */
@Singleton
class HpkeCryptoService @Inject constructor(
    private val identity: IdentityKeyProvider,
) : CryptoService {

    override fun ownPublicKey(): ByteArray =
        TinkProtoKeysetFormat.serializeKeysetWithoutSecret(identity.keysetHandle().publicKeysetHandle)

    override fun encrypt(plaintext: ByteArray, recipientPublicKey: ByteArray, associatedData: ByteArray): ByteArray {
        val recipient = TinkProtoKeysetFormat.parseKeysetWithoutSecret(recipientPublicKey)
        return recipient.getPrimitive(RegistryConfiguration.get(), HybridEncrypt::class.java)
            .encrypt(plaintext, associatedData)
    }

    override fun decrypt(ciphertext: ByteArray, associatedData: ByteArray): ByteArray =
        identity.keysetHandle()
            .getPrimitive(RegistryConfiguration.get(), HybridDecrypt::class.java)
            .decrypt(ciphertext, associatedData)

    companion object {
        init {
            HybridConfig.register()
        }

        /** The exact HPKE suite required by the security spec. */
        val PARAMETERS: HpkeParameters = HpkeParameters.builder()
            .setKemId(HpkeParameters.KemId.DHKEM_X25519_HKDF_SHA256)
            .setKdfId(HpkeParameters.KdfId.HKDF_SHA256)
            .setAeadId(HpkeParameters.AeadId.AES_256_GCM)
            .setVariant(HpkeParameters.Variant.NO_PREFIX)
            .build()

        fun generateKeyset(): KeysetHandle = KeysetHandle.generateNew(PARAMETERS)
    }
}
