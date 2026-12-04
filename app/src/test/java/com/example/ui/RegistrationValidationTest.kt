package com.example.ui

import com.example.data.LocalPrefsStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RegistrationValidationTest {

    @Test
    fun `full name validation requires 2 to 40 trimmed chars`() {
        assertTrue(LocalPrefsStore.isValidFullName("Budi Santoso"))
        assertFalse(LocalPrefsStore.isValidFullName("A"))
        assertFalse(LocalPrefsStore.isValidFullName("   "))
        assertFalse(LocalPrefsStore.isValidFullName("A".repeat(41)))
    }

    @Test
    fun `callsign validation requires 2 to 24 trimmed chars`() {
        assertTrue(LocalPrefsStore.isValidCallsign("Elang-01"))
        assertFalse(LocalPrefsStore.isValidCallsign("X"))
        assertFalse(LocalPrefsStore.isValidCallsign(" ".repeat(4)))
    }

    @Test
    fun `phone number normalization and validation accept 9 to 15 digits`() {
        assertEquals("+6281234567890", LocalPrefsStore.normalizePhoneNumber("+62 812-3456-7890"))
        assertEquals("081234567890", LocalPrefsStore.normalizePhoneNumber("0812 3456 7890"))
        assertTrue(LocalPrefsStore.isValidPhoneNumber("081234567890"))
        assertTrue(LocalPrefsStore.isValidPhoneNumber("+62 812-3456-7890"))
        assertFalse(LocalPrefsStore.isValidPhoneNumber("12345"))
        assertFalse(LocalPrefsStore.isValidPhoneNumber("1234567890123456"))
    }
}
