package com.example.auth

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerConfigTest {

    @Test
    fun `unconfigured placeholder UID always rejects access`() {
        assertFalse(
            OwnerConfig.isVerifiedOwner(
                uid = OwnerConfig.OWNER_UID,
                email = OwnerConfig.OWNER_EMAIL,
                isEmailVerified = true
            )
        )
    }

    @Test
    fun `unverified email or mismatched UID rejects access even with owner email`() {
        assertFalse(
            OwnerConfig.isVerifiedOwner(
                uid = "real_uid_123",
                email = OwnerConfig.OWNER_EMAIL,
                isEmailVerified = false
            )
        )
        assertFalse(
            OwnerConfig.isVerifiedOwner(
                uid = "different_uid",
                email = OwnerConfig.OWNER_EMAIL,
                isEmailVerified = true
            )
        )
        assertFalse(
            OwnerConfig.isVerifiedOwner(
                uid = null,
                email = OwnerConfig.OWNER_EMAIL,
                isEmailVerified = true
            )
        )
    }

    @Test
    fun `isConfigured detects placeholder UID`() {
        assertFalse(OwnerConfig.isConfigured())
        assertTrue(OwnerConfig.OWNER_DISPLAY_NAME == "Kubra Raja")
    }
}
