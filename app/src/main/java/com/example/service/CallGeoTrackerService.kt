package com.example.service

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.local.CallDatabase
import com.example.data.repository.CallRepository
import com.example.data.telecom.TelecomPrefixLookup
import com.example.device.CallLogReader
import com.example.device.CallStateMonitor
import com.example.device.ContactsReader
import com.example.device.LocationTracker
import com.example.security.SecurityManager
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class CallGeoTrackerService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var monitor: CallStateMonitor? = null
    private var heartbeatJob: Job? = null
    private var wasInsideGeofence: Boolean? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        SecurityManager.init(applicationContext)
        createNotificationChannels()
        startForegroundSafely()
        registerCallMonitor()
        startGpsAndGeofenceLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundSafely()
        return START_STICKY
    }

    private fun startForegroundSafely() {
        val notification = buildOngoingNotification(
            "ردیاب زنده تماس و GPS فعال است"
        )
        val hasLocation = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED || ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        val fgsType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            if (hasLocation) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC or ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
            } else {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            }
        } else {
            0
        }

        try {
            ServiceCompat.startForeground(this, FOREGROUND_NOTIFICATION_ID, notification, fgsType)
        } catch (e: Exception) {
            Log.w("CallGeoTrackerService", "Foreground fallback: ${e.message}")
            startForeground(FOREGROUND_NOTIFICATION_ID, notification)
        }
    }

    private fun registerCallMonitor() {
        if (monitor != null) return
        val hasPhone = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_PHONE_STATE
        ) == PackageManager.PERMISSION_GRANTED
        if (!hasPhone) return

        val db = CallDatabase.getDatabase(applicationContext)
        val repo = CallRepository(db.callDao(), applicationContext, Firebase.auth)

        val callMonitor = CallStateMonitor(
            onCallCompleted = { event ->
                scope.launch {
                    delay(800)
                    val latestLog = CallLogReader.readLatestCall(applicationContext)
                    val useLatest = latestLog != null && kotlin.math.abs(event.timestamp - latestLog.timestamp) < 60_000L
                    val num = event.phoneNumber?.takeIf { it.isNotBlank() }
                        ?: (if (useLatest) latestLog?.phoneNumber?.takeIf { it.isNotBlank() } else null)
                        ?: "تماس دستگاه"
                    val duration = if (useLatest && (latestLog?.durationSeconds ?: 0) > 0) {
                        latestLog!!.durationSeconds
                    } else {
                        event.durationSeconds
                    }
                    val gps = LocationTracker.getCurrentLocation(applicationContext)
                    val myPhone = SecurityManager.myPhoneNumber.value
                    if (myPhone.isNotBlank() && gps != null) {
                        repo.publishMyPeerBeacon(myPhone, SecurityManager.isLiveSharingEnabled.value, gps)
                    }
                    val peer = repo.lookupPeerBeacon(num)
                    val contactName = runCatching {
                        ContactsReader.loadContacts(applicationContext)
                            .firstOrNull { it.phoneNumber.filter(Char::isDigit).takeLast(9) == num.filter(Char::isDigit).takeLast(9) }
                            ?.name
                    }.getOrNull()
                    val name = contactName
                        ?: peer?.displayName?.takeIf { it.isNotBlank() }
                        ?: (if (useLatest) latestLog?.cachedName?.takeIf { it.isNotBlank() } else null)
                        ?: "تماس تلفنی ثبت‌شده"

                    repo.addCall(
                        callerName = name,
                        phoneNumber = num,
                        callType = if (useLatest) latestLog!!.callType else event.callType,
                        durationSeconds = duration,
                        deviceGps = gps,
                        matchedPeerBeacon = peer,
                        notes = if (peer != null) "ثبت پس‌زمینه + GPS دوطرفه CallGeo" else "ثبت خودکار در پس‌زمینه"
                    )
                }
            },
            onLiveCallStateChanged = { label, active, phoneNum ->
                if (active && !phoneNum.isNullOrBlank()) {
                    scope.launch {
                        val gps = LocationTracker.getCurrentLocation(applicationContext)
                        val myPhone = SecurityManager.myPhoneNumber.value
                        if (myPhone.isNotBlank() && gps != null) {
                            repo.publishMyPeerBeacon(myPhone, SecurityManager.isLiveSharingEnabled.value, gps)
                        }
                        val peer = repo.lookupPeerBeacon(phoneNum)
                        val telecom = TelecomPrefixLookup.lookupNumber(phoneNum)
                        val contactName = runCatching {
                            ContactsReader.loadContacts(applicationContext)
                                .firstOrNull { it.phoneNumber.filter(Char::isDigit).takeLast(9) == phoneNum.filter(Char::isDigit).takeLast(9) }
                                ?.name
                        }.getOrNull()

                        val title = contactName ?: peer?.displayName ?: phoneNum
                        val locationText = if (peer != null) {
                            val dist = if (gps != null) {
                                " • فاصله: ${LocationTracker.formatDistanceFa(LocationTracker.distanceMeters(gps.latitude, gps.longitude, peer.latitude, peer.longitude))}"
                            } else ""
                            "موقعیت زنده دوطرفه: ${peer.address}$dist"
                        } else {
                            "${telecom.province}، ${telecom.city} (${telecom.operatorName})"
                        }
                        postCallAlertNotification(
                            title = "${label ?: "تماس فعال"}: $title",
                            body = locationText,
                            phoneNumber = phoneNum
                        )
                    }
                }
            }
        )
        callMonitor.register(applicationContext)
        monitor = callMonitor
    }

    private fun startGpsAndGeofenceLoop() {
        if (heartbeatJob != null) return
        val db = CallDatabase.getDatabase(applicationContext)
        val repo = CallRepository(db.callDao(), applicationContext, Firebase.auth)

        heartbeatJob = scope.launch {
            while (isActive) {
                val gps = LocationTracker.getCurrentLocation(applicationContext)
                if (gps != null) {
                    val myPhone = SecurityManager.myPhoneNumber.value
                    if (myPhone.isNotBlank() && SecurityManager.isLiveSharingEnabled.value) {
                        repo.publishMyPeerBeacon(myPhone, true, gps)
                    }

                    val geo = SecurityManager.geofenceConfig.value
                    if (geo.enabled) {
                        val dist = LocationTracker.distanceMeters(gps.latitude, gps.longitude, geo.latitude, geo.longitude)
                        val insideNow = dist <= geo.radiusMeters
                        if (wasInsideGeofence != null && wasInsideGeofence != insideNow) {
                            postGeofenceAlertNotification(
                                title = if (insideNow) "ورود به محدوده امن: ${geo.name}" else "خروج از محدوده امن: ${geo.name}",
                                body = "موقعیت فعلی: ${gps.addressLine} (فاصله از مرکز: ${LocationTracker.formatDistanceFa(dist)})"
                            )
                        }
                        wasInsideGeofence = insideNow
                    }

                    val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                    val speedInfo = if (gps.speedKmh >= 1f) " • سرعت ${gps.speedKmh.toInt()} km/h" else ""
                    mgr.notify(
                        FOREGROUND_NOTIFICATION_ID,
                        buildOngoingNotification("GPS فعال: ${gps.addressLine}$speedInfo")
                    )
                }
                delay(25_000L)
            }
        }
    }

    private fun buildOngoingNotification(contentText: String): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_TRACKER_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("CallGeo — ردیاب تماس و ناوگان")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(pi)
            .build()
    }

    private fun postCallAlertNotification(title: String, body: String, phoneNumber: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val openMapIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "MAP")
            putExtra(EXTRA_TRACK_PHONE, phoneNumber)
        }
        val pi = PendingIntent.getActivity(
            this,
            phoneNumber.hashCode(),
            openMapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ALERTS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(CALL_ALERT_NOTIFICATION_ID, notification)
    }

    private fun postGeofenceAlertNotification(title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val openMapIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "MAP")
        }
        val pi = PendingIntent.getActivity(
            this,
            991,
            openMapIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(this, CHANNEL_ALERTS_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        mgr.notify(GEOFENCE_ALERT_NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            mgr.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_TRACKER_ID,
                    "سرویس ردیابی تماس و GPS",
                    NotificationManager.IMPORTANCE_LOW
                )
            )
            mgr.createNotificationChannel(
                NotificationChannel(
                    CHANNEL_ALERTS_ID,
                    "اعلان فوری موقعیت تماس و محدوده امن",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }
    }

    override fun onDestroy() {
        isRunning = false
        monitor?.unregister(applicationContext)
        monitor = null
        heartbeatJob?.cancel()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        @Volatile
        var isRunning: Boolean = false
            private set

        const val CHANNEL_TRACKER_ID = "callgeo_tracker_channel"
        const val CHANNEL_ALERTS_ID = "callgeo_alerts_channel"
        const val FOREGROUND_NOTIFICATION_ID = 4001
        const val CALL_ALERT_NOTIFICATION_ID = 4002
        const val GEOFENCE_ALERT_NOTIFICATION_ID = 4003
        const val SOS_ALERT_NOTIFICATION_ID = 4004
        const val ACTION_STOP = "com.example.service.STOP_TRACKER"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_TRACK_PHONE = "extra_track_phone"

        fun postSosAlertNotification(
            context: Context,
            senderName: String,
            senderPhone: String,
            address: String
        ) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) {
                return
            }
            val mgr = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                mgr.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ALERTS_ID,
                        "اعلان فوری موقعیت تماس و محدوده امن",
                        NotificationManager.IMPORTANCE_HIGH
                    )
                )
            }
            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra(EXTRA_OPEN_TAB, "SOS_INBOX")
                putExtra(EXTRA_TRACK_PHONE, senderPhone)
            }
            val pi = PendingIntent.getActivity(
                context,
                SOS_ALERT_NOTIFICATION_ID,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ALERTS_ID)
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("🚨 هشدار فوری SOS از $senderName ($senderPhone)")
                .setContentText("موقعیت و تصاویر اضطراری ارسال شد: $address")
                .setStyle(NotificationCompat.BigTextStyle().bigText("موقعیت و تصاویر اضطراری ارسال شد: $address"))
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setAutoCancel(true)
                .setContentIntent(pi)
                .build()
            mgr.notify(SOS_ALERT_NOTIFICATION_ID, notification)
        }

        fun start(context: Context) {
            val intent = Intent(context, CallGeoTrackerService::class.java)
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, CallGeoTrackerService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}
