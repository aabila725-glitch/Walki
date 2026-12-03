package com.example.network

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChannelCryptoTest {
    @Test
    fun encryptAndDecrypt_roundTripsWithMatchingChannelCode() {
        val code = "ALFA01"
        val secretPayload = "Suara walkie-talkie real-time".toByteArray(Charsets.UTF_8)

        val encrypted = ChannelCrypto.encrypt(code, secretPayload)
        val decrypted = ChannelCrypto.decrypt("alfa01", encrypted)

        assertArrayEquals(secretPayload, decrypted)
    }

    @Test
    fun decrypt_failsWithWrongChannelCode() {
        val encrypted = ChannelCrypto.encrypt("ALFA01", "Rahasia".toByteArray(Charsets.UTF_8))
        val wrong = ChannelCrypto.decrypt("BETA99", encrypted)
        assertNull(wrong)
    }

    @Test
    fun topicRoomId_isDeterministicAndCaseInsensitive() {
        assertEquals(ChannelCrypto.topicRoomId("ALFA01"), ChannelCrypto.topicRoomId("alfa01"))
        assertNotEquals(ChannelCrypto.topicRoomId("ALFA01"), ChannelCrypto.topicRoomId("BETA02"))
    }
}
