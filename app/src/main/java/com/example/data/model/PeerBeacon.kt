package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class PeerBeacon(
    @DocumentId val id: String = "",
    val ownerUid: String = "",
    val phoneNumber: String = "",
    val displayName: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val address: String = "",
    val sharingEnabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun normalizePhoneForBeacon(raw: String): String {
    val digits = raw.filter { it.isDigit() }
    return when {
        digits.startsWith("0098") -> "0" + digits.drop(4)
        digits.startsWith("98") && digits.length >= 11 -> "0" + digits.drop(2)
        else -> digits
    }
}
