package com.example.data.model

import androidx.annotation.Keep
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class CallType(val titleFa: String, val titleEn: String) {
    INCOMING("ورودی", "Incoming"),
    OUTGOING("خروجی", "Outgoing"),
    MISSED("از دست رفته", "Missed"),
    REJECTED("رد شده", "Rejected");

    companion object {
        fun fromName(raw: String?): CallType =
            entries.firstOrNull { it.name == raw } ?: OUTGOING
    }
}

@Entity(tableName = "call_records")
data class CallRecord(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val cloudId: String = "",
    val callerName: String,
    val phoneNumber: String,
    val callType: CallType,
    val timestamp: Long,
    val durationSeconds: Int,
    val latitude: Double,
    val longitude: Double,
    val locationName: String,
    val province: String,
    val operatorName: String,
    val notes: String = "",
    val isEncrypted: Boolean = true,
    val securityHash: String = "",
    val isStarred: Boolean = false
) {
    fun formatDuration(): String {
        if (callType == CallType.MISSED || callType == CallType.REJECTED || durationSeconds <= 0) {
            return "00:00"
        }
        val mins = durationSeconds / 60
        val secs = durationSeconds % 60
        return String.format("%02d:%02d", mins, secs)
    }
}

@Keep
@IgnoreExtraProperties
data class CloudCallRecord(
    @DocumentId val id: String = "",
    val userId: String = "",
    val callerName: String = "",
    val phoneNumber: String = "",
    val callType: String = CallType.OUTGOING.name,
    val timestampMs: Long = 0L,
    val durationSeconds: Int = 0,
    val latitude: Double = 0.0,
    val longitude: Double = 0.0,
    val locationName: String = "",
    val province: String = "",
    val operatorName: String = "",
    val notes: String = "",
    val securityHash: String = "",
    val starred: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun toLocalRecord(localId: Long = 0): CallRecord = CallRecord(
        id = localId,
        cloudId = id,
        callerName = callerName,
        phoneNumber = phoneNumber,
        callType = CallType.fromName(callType),
        timestamp = timestampMs,
        durationSeconds = durationSeconds,
        latitude = latitude,
        longitude = longitude,
        locationName = locationName,
        province = province,
        operatorName = operatorName,
        notes = notes,
        isEncrypted = true,
        securityHash = securityHash,
        isStarred = starred
    )
}
