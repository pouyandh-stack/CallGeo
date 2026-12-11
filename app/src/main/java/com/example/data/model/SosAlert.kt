package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties

@Keep
@IgnoreExtraProperties
data class SosAlert(
    @DocumentId val id: String = "",
    val senderUid: String = "",
    val senderName: String = "",
    val senderPhone: String = "",
    val guardianPhone: String = "",
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val address: String = "",
    val speedKmh: Double = 0.0,
    val note: String = "",
    val photo1B64: String = "",
    val photo2B64: String = "",
    val photo3B64: String = "",
    val timestampMs: Long = 0L,
    val createdAt: Timestamp? = null
) {
    fun photoBase64List(): List<String> =
        listOf(photo1B64, photo2B64, photo3B64).filter { it.isNotBlank() }

    fun googleMapsUrl(): String =
        if (latitude != 0.0 || longitude != 0.0) {
            "https://maps.google.com/?q=$latitude,$longitude"
        } else {
            ""
        }
}

data class SosDispatchResult(
    val alert: SosAlert,
    val deliveredToGuardianInbox: Boolean,
    val guardianRegisteredInApp: Boolean
)
