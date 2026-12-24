package com.apoorvdarshan.calorietracker.services.computerlink

import java.math.BigInteger
import java.nio.ByteBuffer
import java.security.AlgorithmParameters
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECFieldFp
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The encryption between this phone and a computer. shared/computer-link/README.md describes
 * it, and shared/computer-link/examples.json is the example every platform must match.
 */
internal object ComputerLinkCrypto {
    const val VERSION = 1
    const val NONCE_LENGTH = 32
    const val KEY_LENGTH = 65
    private const val COORDINATE_LENGTH = 32

    class Keys(val fromComputer: ByteArray, val toComputer: ByteArray)

    private val curve: ECParameterSpec by lazy {
        AlgorithmParameters.getInstance("EC").run {
            init(ECGenParameterSpec("secp256r1"))
            getParameterSpec(ECParameterSpec::class.java)
        }
    }

    fun randomBytes(count: Int = NONCE_LENGTH): ByteArray = ByteArray(count).also { SecureRandom().nextBytes(it) }

    fun newKeyPair(): KeyPair = KeyPairGenerator.getInstance("EC").run {
        initialize(ECGenParameterSpec("secp256r1"))
        generateKeyPair()
    }

    /** 65 bytes: 4, then x and y. */
    fun encode(key: ECPublicKey): ByteArray =
        byteArrayOf(4) + coordinate(key.w.affineX) + coordinate(key.w.affineY)

    /** The phone's promise about its nonce, sent before it sees the computer's. */
    fun commitment(phoneKey: ByteArray, computerKey: ByteArray, phoneNonce: ByteArray): ByteArray =
        sha256("fudai commit".toByteArray(), phoneKey, computerKey, phoneNonce)

    /** The six digits both screens show. */
    fun code(computerKey: ByteArray, phoneKey: ByteArray, computerNonce: ByteArray, phoneNonce: ByteArray): String {
        val hash = sha256("fudai code".toByteArray(), computerKey, phoneKey, computerNonce, phoneNonce)
        val number = ByteBuffer.wrap(hash).int.toLong() and 0xffffffffL
        return String.format(Locale.ROOT, "%06d", number % 1_000_000)
    }

    fun sharedSecret(key: PrivateKey, computerKey: ByteArray): ByteArray = KeyAgreement.getInstance("ECDH").run {
        init(key)
        doPhase(decode(computerKey), true)
        generateSecret()
    }

    fun keys(input: ByteArray, plainMessages: List<ByteArray>, info: String): Keys {
        val bytes = hkdf(input, salt = sha256(*plainMessages.toTypedArray()), info = info.toByteArray(), length = 64)
        return Keys(fromComputer = bytes.copyOfRange(0, 32), toComputer = bytes.copyOfRange(32, 64))
    }

    fun seal(plain: ByteArray, key: ByteArray, counter: Long): ByteArray = cipher(Cipher.ENCRYPT_MODE, key, counter).doFinal(plain)

    fun open(sealed: ByteArray, key: ByteArray, counter: Long): ByteArray = cipher(Cipher.DECRYPT_MODE, key, counter).doFinal(sealed)

    private fun cipher(mode: Int, key: ByteArray, counter: Long): Cipher = Cipher.getInstance("AES/GCM/NoPadding").apply {
        val nonce = ByteBuffer.allocate(12).putInt(0).putLong(counter).array()
        init(mode, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
    }

    /** Refuses a point that isn't on the curve; not every Android version checks that itself. */
    private fun decode(bytes: ByteArray): ECPublicKey {
        if (bytes.size != KEY_LENGTH || bytes[0].toInt() != 4) throw GeneralSecurityException("Bad key")
        val x = BigInteger(1, bytes.copyOfRange(1, 1 + COORDINATE_LENGTH))
        val y = BigInteger(1, bytes.copyOfRange(1 + COORDINATE_LENGTH, KEY_LENGTH))
        val p = (curve.curve.field as ECFieldFp).p
        val isOnCurve = x < p && y < p &&
            y.multiply(y).mod(p) == x.multiply(x).add(curve.curve.a).multiply(x).add(curve.curve.b).mod(p)
        if (!isOnCurve) throw GeneralSecurityException("Bad key")
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), curve)) as ECPublicKey
    }

    private fun coordinate(value: BigInteger): ByteArray {
        val bytes = value.toByteArray().dropWhile { it.toInt() == 0 }.toByteArray()
        return ByteArray(COORDINATE_LENGTH - bytes.size) + bytes
    }

    private fun sha256(vararg parts: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").run {
            parts.forEach(::update)
            digest()
        }

    private fun hkdf(input: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            parts.forEach(::update)
            doFinal()
        }
        val extracted = hmac(salt, input)
        var block = ByteArray(0)
        var output = ByteArray(0)
        var index = 1
        while (output.size < length) {
            block = hmac(extracted, block, info, byteArrayOf(index.toByte()))
            output += block
            index += 1
        }
        return output.copyOf(length)
    }
}
