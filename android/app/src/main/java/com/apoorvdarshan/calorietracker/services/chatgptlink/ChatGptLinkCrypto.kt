package com.apoorvdarshan.calorietracker.services.chatgptlink

import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The encryption of what the phone keeps on Fud AI's server. shared/chatgpt-link/README.md
 * describes it, and shared/chatgpt-link/examples.json is the example every side must match.
 */
internal object ChatGptLinkCrypto {
    const val KEY_LENGTH = 32
    private const val NONCE_LENGTH = 12
    private const val TAG_BITS = 128

    fun randomBytes(count: Int): ByteArray = ByteArray(count).also { SecureRandom().nextBytes(it) }

    fun seal(text: String, key: ByteArray, link: String, kind: String, nonce: ByteArray = randomBytes(NONCE_LENGTH)): String =
        Base64.getEncoder().encodeToString(nonce + cipher(Cipher.ENCRYPT_MODE, key, nonce, link, kind).doFinal(text.toByteArray()))

    /** Throws when the blob was changed, or is for another link or kind. */
    fun open(blob: String, key: ByteArray, link: String, kind: String): String {
        val bytes = Base64.getDecoder().decode(blob)
        if (bytes.size <= NONCE_LENGTH) throw GeneralSecurityException("Bad blob")
        val nonce = bytes.copyOf(NONCE_LENGTH)
        return String(cipher(Cipher.DECRYPT_MODE, key, nonce, link, kind).doFinal(bytes, NONCE_LENGTH, bytes.size - NONCE_LENGTH))
    }

    private fun cipher(mode: Int, key: ByteArray, nonce: ByteArray, link: String, kind: String): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            updateAAD("fudai-link|v1|$link|$kind".toByteArray())
        }
}
