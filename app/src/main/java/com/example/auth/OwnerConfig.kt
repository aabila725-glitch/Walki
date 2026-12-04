package com.example.auth

/**
 * Owner authorization configuration for WalkieNet.
 *
 * Access to Owner Dashboard requires BOTH:
 * 1) Verified Google email matching [OWNER_EMAIL] (with email_verified == true), AND
 * 2) Exact Firebase Authentication UID matching [OWNER_UID].
 *
 * Display name alone (e.g. "Kubra Raja") is NEVER sufficient.
 * These exact values must also match `ownerEmail()` and `ownerUid()` in `firestore.rules`.
 */
object OwnerConfig {
    const val OWNER_DISPLAY_NAME = "Kubra Raja"
    const val OWNER_EMAIL = "duniayangpana1@gmail.com"
    const val OWNER_UID = "ISI_FIREBASE_UID_KUBRA_RAJA"

    fun isConfigured(): Boolean =
        OWNER_EMAIL.isNotBlank() &&
            OWNER_UID.isNotBlank() &&
            !OWNER_UID.startsWith("ISI_")

    fun isVerifiedOwner(
        uid: String?,
        email: String?,
        isEmailVerified: Boolean
    ): Boolean {
        if (!isConfigured()) return false
        if (!isEmailVerified) return false
        val normalizedEmail = email?.trim()?.lowercase() ?: return false
        val expectedEmail = OWNER_EMAIL.trim().lowercase()
        return normalizedEmail == expectedEmail && !uid.isNullOrBlank() && uid == OWNER_UID
    }
}
