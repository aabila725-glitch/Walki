package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.Exclude
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class UserAccount(
    @DocumentId val id: String = "",
    val uid: String = "",
    val displayName: String = "",
    val email: String = "",
    val photoUrl: String? = null,
    val callsign: String? = null,
    @ServerTimestamp val firstLoginAt: Timestamp? = null,
    @ServerTimestamp val lastLoginAt: Timestamp? = null,
    val status: String = "active"
) {
    @get:Exclude
    val isActiveStatus: Boolean
        get() = status.equals("active", ignoreCase = true)
}
