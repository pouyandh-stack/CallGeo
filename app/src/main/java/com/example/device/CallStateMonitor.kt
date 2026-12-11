package com.example.device

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.provider.CallLog
import android.telephony.TelephonyManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.data.model.CallType
import com.example.data.telecom.TelecomPrefixLookup
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class RealCallEvent(
    val callType: CallType,
    val phoneNumber: String?,
    val durationSeconds: Int,
    val timestamp: Long
)

data class SystemCallLogEntry(
    val phoneNumber: String,
    val cachedName: String?,
    val callType: CallType,
    val timestamp: Long,
    val durationSeconds: Int
)

object CallLogReader {
    suspend fun readRecentCalls(context: Context, limit: Int = 20): List<SystemCallLogEntry> = withContext(Dispatchers.IO) {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return@withContext emptyList()
        }
        val entries = mutableListOf<SystemCallLogEntry>()
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DATE,
            CallLog.Calls.DURATION
        )
        try {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val numIdx = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val nameIdx = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val typeIdx = cursor.getColumnIndex(CallLog.Calls.TYPE)
                val dateIdx = cursor.getColumnIndex(CallLog.Calls.DATE)
                val durIdx = cursor.getColumnIndex(CallLog.Calls.DURATION)

                while (cursor.moveToNext() && entries.size < limit) {
                    val number = if (numIdx >= 0) cursor.getString(numIdx).orEmpty().trim() else ""
                    if (number.isBlank()) continue
                    val cachedName = if (nameIdx >= 0) cursor.getString(nameIdx)?.trim() else null
                    val rawType = if (typeIdx >= 0) cursor.getInt(typeIdx) else CallLog.Calls.OUTGOING_TYPE
                    val dateMs = if (dateIdx >= 0) cursor.getLong(dateIdx) else System.currentTimeMillis()
                    val durSec = if (durIdx >= 0) cursor.getInt(durIdx).coerceAtLeast(0) else 0

                    val callType = when (rawType) {
                        CallLog.Calls.INCOMING_TYPE -> CallType.INCOMING
                        CallLog.Calls.OUTGOING_TYPE -> CallType.OUTGOING
                        CallLog.Calls.MISSED_TYPE -> CallType.MISSED
                        CallLog.Calls.REJECTED_TYPE -> CallType.REJECTED
                        else -> CallType.OUTGOING
                    }
                    entries.add(
                        SystemCallLogEntry(
                            phoneNumber = number,
                            cachedName = cachedName,
                            callType = callType,
                            timestamp = dateMs,
                            durationSeconds = durSec
                        )
                    )
                }
            }
        } catch (e: Exception) {
            Log.w("CallLogReader", "Failed to query CallLog: ${e.message}")
        }
        entries
    }

    suspend fun readLatestCall(context: Context): SystemCallLogEntry? {
        return readRecentCalls(context, limit = 1).firstOrNull()
    }
}

class CallStateMonitor(
    private val onCallCompleted: (RealCallEvent) -> Unit,
    private val onLiveCallStateChanged: (stateLabel: String?, isActive: Boolean, phoneNumber: String?) -> Unit
) {
    private var lastState = TelephonyManager.EXTRA_STATE_IDLE
    private var callStartTimeMs: Long = 0L
    private var isIncomingCall: Boolean = false
    private var lastKnownNumber: String? = null
    private var isRegistered = false

    private val receiver = object : BroadcastReceiver() {
        @Suppress("DEPRECATION")
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action ?: return

            if (action == Intent.ACTION_NEW_OUTGOING_CALL) {
                val outgoingNumber = intent.getStringExtra(Intent.EXTRA_PHONE_NUMBER)
                if (!outgoingNumber.isNullOrBlank()) {
                    lastKnownNumber = outgoingNumber
                    isIncomingCall = false
                    val telecom = TelecomPrefixLookup.lookupNumber(outgoingNumber)
                    onLiveCallStateChanged(
                        "تماس خروجی به $outgoingNumber (${telecom.province} - ${telecom.city})",
                        true,
                        outgoingNumber
                    )
                }
                return
            }

            if (action != TelephonyManager.ACTION_PHONE_STATE_CHANGED) return
            val state = intent.getStringExtra(TelephonyManager.EXTRA_STATE) ?: return
            val incomingNumber = intent.getStringExtra(TelephonyManager.EXTRA_INCOMING_NUMBER)
            if (!incomingNumber.isNullOrBlank()) {
                lastKnownNumber = incomingNumber
            }

            if (state == lastState) {
                if (state == TelephonyManager.EXTRA_STATE_RINGING && !incomingNumber.isNullOrBlank()) {
                    val telecom = TelecomPrefixLookup.lookupNumber(incomingNumber)
                    onLiveCallStateChanged(
                        "تماس ورودی از $incomingNumber (${telecom.province} - ${telecom.city})",
                        true,
                        incomingNumber
                    )
                }
                return
            }

            when (state) {
                TelephonyManager.EXTRA_STATE_RINGING -> {
                    isIncomingCall = true
                    callStartTimeMs = System.currentTimeMillis()
                    val numInfo = lastKnownNumber?.let {
                        val telecom = TelecomPrefixLookup.lookupNumber(it)
                        " از $it (${telecom.province})"
                    } ?: ""
                    onLiveCallStateChanged("تماس ورودی$numInfo در حال زنگ خوردن...", true, lastKnownNumber)
                }
                TelephonyManager.EXTRA_STATE_OFFHOOK -> {
                    if (lastState != TelephonyManager.EXTRA_STATE_RINGING) {
                        isIncomingCall = false
                    }
                    callStartTimeMs = System.currentTimeMillis()
                    val numLabel = lastKnownNumber?.let { " ($it)" } ?: ""
                    onLiveCallStateChanged(
                        if (isIncomingCall) "مکالمه ورودی فعال$numLabel" else "مکالمه خروجی فعال$numLabel",
                        true,
                        lastKnownNumber
                    )
                }
                TelephonyManager.EXTRA_STATE_IDLE -> {
                    val now = System.currentTimeMillis()
                    val durationSec = if (lastState == TelephonyManager.EXTRA_STATE_OFFHOOK && callStartTimeMs > 0L) {
                        ((now - callStartTimeMs) / 1000L).toInt().coerceAtLeast(1)
                    } else {
                        0
                    }

                    val resolvedType = when {
                        lastState == TelephonyManager.EXTRA_STATE_RINGING -> CallType.MISSED
                        isIncomingCall -> CallType.INCOMING
                        else -> CallType.OUTGOING
                    }

                    if (lastState == TelephonyManager.EXTRA_STATE_RINGING || lastState == TelephonyManager.EXTRA_STATE_OFFHOOK) {
                        onCallCompleted(
                            RealCallEvent(
                                callType = resolvedType,
                                phoneNumber = lastKnownNumber,
                                durationSeconds = durationSec,
                                timestamp = now
                            )
                        )
                    }

                    callStartTimeMs = 0L
                    lastKnownNumber = null
                    isIncomingCall = false
                    onLiveCallStateChanged(null, false, null)
                }
            }

            lastState = state
        }
    }

    @Suppress("DEPRECATION")
    fun register(context: Context) {
        if (isRegistered) return
        val filter = IntentFilter().apply {
            addAction(TelephonyManager.ACTION_PHONE_STATE_CHANGED)
            addAction(Intent.ACTION_NEW_OUTGOING_CALL)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        isRegistered = true
    }

    fun unregister(context: Context) {
        if (!isRegistered) return
        try {
            context.unregisterReceiver(receiver)
        } catch (_: Exception) {
        }
        isRegistered = false
    }
}
