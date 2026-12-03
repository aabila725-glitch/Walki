package com.example.ui

import com.example.data.BuiltInChannels
import com.example.data.SavedGroup
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GroupCodeValidationTest {

    @Test
    fun normalizeChannelCode_stripsSymbolsAndUppercases() {
        assertEquals("ALPHA77", WalkieViewModel.normalizeChannelCode("  alpha-77! "))
        assertEquals("TIM123456789", WalkieViewModel.normalizeChannelCode("tim_123456789000"))
        assertEquals("", WalkieViewModel.normalizeChannelCode("---"))
    }

    @Test
    fun isValidChannelCode_enforcesLengthAndAlphanumeric() {
        assertTrue(WalkieViewModel.isValidChannelCode("ABCD"))
        assertTrue(WalkieViewModel.isValidChannelCode("TIMSAR2026"))
        assertTrue(WalkieViewModel.isValidChannelCode("123456789012"))

        assertFalse(WalkieViewModel.isValidChannelCode("ABC"))
        assertFalse(WalkieViewModel.isValidChannelCode("1234567890123"))
        assertFalse(WalkieViewModel.isValidChannelCode("abc123"))
        assertFalse(WalkieViewModel.isValidChannelCode("AB-12"))
    }

    @Test
    fun generateChannelCode_createsValidSixCharReadableCode() {
        repeat(25) {
            val code = WalkieViewModel.generateChannelCode()
            assertEquals(6, code.length)
            assertTrue(WalkieViewModel.isValidChannelCode(code))
            assertFalse(code.contains('O'))
            assertFalse(code.contains('I'))
            assertFalse(code.contains('0'))
            assertFalse(code.contains('1'))
        }
    }

    @Test
    fun builtInChannels_containsTenReadyToUseChannels() {
        assertEquals(10, BuiltInChannels.ALL.size)
        assertEquals("CH01", BuiltInChannels.DEFAULT_CODE)
        assertTrue(BuiltInChannels.isBuiltIn("CH01"))
        assertTrue(BuiltInChannels.isBuiltIn("ch10"))
        assertFalse(BuiltInChannels.isBuiltIn("CUSTOM1"))
        BuiltInChannels.ALL.forEach { ch ->
            assertTrue(ch.builtInChannel)
            assertTrue(ch.publicGroup)
            assertTrue(WalkieViewModel.isValidChannelCode(ch.channelCode))
        }
    }

    @Test
    fun savedGroup_preservesMetadataFields() {
        val group = SavedGroup(
            channelCode = "SAR77",
            name = "Tim SAR Gunung",
            creatorId = "client_1",
            creatorCallsign = "Komandan",
            publicGroup = true,
            createdAtMs = 1_700_000_000_000L
        )
        assertEquals("SAR77", group.channelCode)
        assertEquals("Tim SAR Gunung", group.name)
        assertTrue(group.publicGroup)
        assertEquals("client_1", group.creatorId)
    }
}
