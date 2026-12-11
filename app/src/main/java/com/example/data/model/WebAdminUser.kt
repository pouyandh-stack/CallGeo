package com.example.data.model

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class UserRole(val titleFa: String, val badgeColorHex: Long) {
    SUPER_ADMIN("مدیر کل سیستم", 0xFFEF4444),
    FLEET_MANAGER("مدیر ناوبری و ناوگان", 0xFF00B4D8),
    ANALYST("تحلیل‌گر داده و گزارشات", 0xFF10B981),
    VIEWER("کاربر ناظر (فقط مشاهده)", 0xFF94A3B8);

    companion object {
        fun fromName(raw: String?): UserRole =
            entries.firstOrNull { it.name == raw } ?: VIEWER
    }
}

@Keep
@IgnoreExtraProperties
data class WebAdminUser(
    @DocumentId val id: String = "",
    val userId: String = "",
    val fullName: String = "",
    val username: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val role: String = UserRole.VIEWER.name,
    val active: Boolean = true,
    val canExportExcel: Boolean = true,
    val canViewLiveMap: Boolean = true,
    val canManageUsers: Boolean = false,
    val canDeleteRecords: Boolean = false,
    val lastLat: Double = 35.6892,
    val lastLng: Double = 51.3890,
    val lastAddress: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val userRole: UserRole
        get() = UserRole.fromName(role)
}

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "",
    val email: String = "",
    val phoneNumber: String = "",
    val role: String = UserRole.VIEWER.name,
    val active: Boolean = true,
    val lastLat: Double = 0.0,
    val lastLng: Double = 0.0,
    val lastAddress: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
