package com.example.network

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Derives an opaque room topic ID and AES-256-GCM symmetric key from a channel code
 * so voice packets transmitted over public internet brokers stay private to channel holders.
 */
object ChannelCrypto {
    private const val IV_LENGTH = 12
    private const val TAG_BITS = 128
    private val random = SecureRandom()

    fun topicRoomId(channelCode: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("WalkieNetTopic:v1:${channelCode.uppercase()}".toByteArray(Charsets.UTF_8))
        return digest.take(10).joinToString("") { "%02x".format(it) }
    }

    private fun deriveKey(channelCode: String): SecretKeySpec {
        val keyBytes = MessageDigest.getInstance("SHA-256")
            .digest("WalkieNetKey:v1:${channelCode.uppercase()}".toByteArray(Charsets.UTF_8))
        return SecretKeySpec(keyBytes, "AES")
    }

    fun encrypt(channelCode: String, plaintext: ByteArray): ByteArray {
        val iv = ByteArray(IV_LENGTH).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, deriveKey(channelCode), GCMParameterSpec(TAG_BITS, iv))
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(IV_LENGTH + ciphertext.size).apply {
            System.arraycopy(iv, 0, this, 0, IV_LENGTH)
            System.arraycopy(ciphertext, 0, this, IV_LENGTH, ciphertext.size)
        }
    }

    fun decrypt(channelCode: String, packet: ByteArray): ByteArray? {
        if (packet.size <= IV_LENGTH + 16) return null
        return try {
            val iv = packet.copyOfRange(0, IV_LENGTH)
            val ciphertext = packet.copyOfRange(IV_LENGTH, packet.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, deriveKey(channelCode), GCMParameterSpec(TAG_BITS, iv))
            cipher.doFinal(ciphertext)
        } catch (_: Exception) {
            null
        }
    }
}
