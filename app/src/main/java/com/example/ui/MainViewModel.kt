package com.example.ui

import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.export.ExcelExporter
import com.example.data.export.PdfReportExporter
import com.example.data.local.CallDatabase
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.PeerBeacon
import com.example.data.model.SosAlert
import com.example.data.model.SosDispatchResult
import com.example.data.model.UserRole
import com.example.data.model.WebAdminUser
import com.example.data.model.normalizePhoneForBeacon
import com.example.data.repository.CallRepository
import com.example.device.CallLogReader
import com.example.device.CallStateMonitor
import com.example.device.ContactsReader
import com.example.device.DeviceContact
import com.example.device.GpsReading
import com.example.device.LocationTracker
import com.example.security.GeofenceConfig
import com.example.security.SecurityManager
import com.example.service.CallGeoTrackerService
import com.example.web.LocalWebServer
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class TimeFilter(val titleFa: String) {
    ALL("همه زمان‌ها"),
    TODAY("امروز"),
    THIS_WEEK("۷ روز گذشته"),
    THIS_MONTH("۳۰ روز گذشته")
}

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

data class ActiveCallInfo(
    val callerName: String,
    val phoneNumber: String,
    val callType: CallType,
    val province: String,
    val city: String,
    val operatorName: String,
    val latitude: Double,
    val longitude: Double,
    val isLivePeerGps: Boolean,
    val durationSeconds: Int,
    val isConnected: Boolean,
    val isRinging: Boolean
)

class MainViewModel(
    private val repository: CallRepository,
    private val currentUserId: String
) : ViewModel() {

    val isLocked: StateFlow<Boolean> = SecurityManager.isLocked

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    private val _selectedTypeFilter = MutableStateFlow<CallType?>(null)
    val selectedTypeFilter: StateFlow<CallType?> = _selectedTypeFilter.asStateFlow()

    private val _selectedTimeFilter = MutableStateFlow(TimeFilter.ALL)
    val selectedTimeFilter: StateFlow<TimeFilter> = _selectedTimeFilter.asStateFlow()

    private val _selectedCall = MutableStateFlow<CallRecord?>(null)
    val selectedCall: StateFlow<CallRecord?> = _selectedCall.asStateFlow()

    private val _focusedMapCall = MutableStateFlow<CallRecord?>(null)
    val focusedMapCall: StateFlow<CallRecord?> = _focusedMapCall.asStateFlow()

    private val _currentGps = MutableStateFlow<GpsReading?>(null)
    val currentGps: StateFlow<GpsReading?> = _currentGps.asStateFlow()

    private val _contacts = MutableStateFlow<List<DeviceContact>>(emptyList())
    val contacts: StateFlow<List<DeviceContact>> = _contacts.asStateFlow()

    private val _liveTelephonyBanner = MutableStateFlow<String?>(null)
    val liveTelephonyBanner: StateFlow<String?> = _liveTelephonyBanner.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _activeCall = MutableStateFlow<ActiveCallInfo?>(null)
    val activeCall: StateFlow<ActiveCallInfo?> = _activeCall.asStateFlow()
    private var callTimerJob: Job? = null
    private var beaconHeartbeatJob: Job? = null
    private var liveGpsStreamJob: Job? = null
    private var livePeerObserveJob: Job? = null
    private var lastPublishedBeaconLat: Double = 0.0
    private var lastPublishedBeaconLng: Double = 0.0
    private var lastPublishedBeaconMs: Long = 0L

    private val _resolvedDialerPeer = MutableStateFlow<PeerBeacon?>(null)
    val resolvedDialerPeer: StateFlow<PeerBeacon?> = _resolvedDialerPeer.asStateFlow()

    private val _livePeerBeacons = MutableStateFlow<List<PeerBeacon>>(emptyList())
    val livePeerBeacons: StateFlow<List<PeerBeacon>> = _livePeerBeacons.asStateFlow()

    val myPhoneNumber: StateFlow<String> = SecurityManager.myPhoneNumber
    val isLiveSharingEnabled: StateFlow<Boolean> = SecurityManager.isLiveSharingEnabled
    val backgroundTrackerEnabled: StateFlow<Boolean> = SecurityManager.backgroundTrackerEnabled
    val geofenceConfig: StateFlow<GeofenceConfig> = SecurityManager.geofenceConfig
    val emergencyPhone: StateFlow<String> = SecurityManager.emergencyPhone
    val emergencyName: StateFlow<String> = SecurityManager.emergencyName

    private val _isSendingSos = MutableStateFlow(false)
    val isSendingSos: StateFlow<Boolean> = _isSendingSos.asStateFlow()

    private val _lastSosResult = MutableStateFlow<SosDispatchResult?>(null)
    val lastSosResult: StateFlow<SosDispatchResult?> = _lastSosResult.asStateFlow()

    private var callStateMonitor: CallStateMonitor? = null

    // Real-time Firestore Cloud Calls stream (Two-tier error unwrapping)
    private val cloudCallsState: StateFlow<UiState<List<CallRecord>>> = repository.observeCloudCalls(currentUserId)
        .map<List<CallRecord>, UiState<List<CallRecord>>> { UiState.Success(it) }
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            val rootError = firestoreError ?: error
            Log.w("MainViewModel", "Error observing cloud calls", rootError)
            emit(UiState.Error(rootError.message ?: "خطا در همگام‌سازی تماس‌ها"))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5000L),
            initialValue = UiState.Loading
        )

    // Combined Local SQLCipher DB + Cloud Sync fallback
    val allCalls: StateFlow<List<CallRecord>> = combine(
        repository.localCalls,
        cloudCallsState
    ) { localList, cloudState ->
        when (cloudState) {
            is UiState.Success -> if (cloudState.data.isNotEmpty()) cloudState.data else localList
            else -> localList
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    val filteredCalls: StateFlow<List<CallRecord>> = combine(
        allCalls,
        _searchQuery,
        _selectedTypeFilter,
        _selectedTimeFilter
    ) { calls, query, typeFilter, timeFilter ->
        val now = System.currentTimeMillis()
        val timeLimit = when (timeFilter) {
            TimeFilter.ALL -> 0L
            TimeFilter.TODAY -> now - 24 * 3600 * 1000L
            TimeFilter.THIS_WEEK -> now - 7 * 24 * 3600 * 1000L
            TimeFilter.THIS_MONTH -> now - 30 * 24 * 3600 * 1000L
        }

        calls.filter { call ->
            val matchesQuery = query.isBlank() ||
                call.callerName.contains(query, ignoreCase = true) ||
                call.phoneNumber.contains(query) ||
                call.locationName.contains(query, ignoreCase = true) ||
                call.province.contains(query, ignoreCase = true)
            val matchesType = typeFilter == null || call.callType == typeFilter
            val matchesTime = call.timestamp >= timeLimit
            matchesQuery && matchesType && matchesTime
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // Real-time Firestore RBAC Team Members
    val webUsers: StateFlow<List<WebAdminUser>> = repository.observeTeamMembers(currentUserId)
        .catch { error ->
            val firestoreError = generateSequence(error) { it.cause }
                .filterIsInstance<FirebaseFirestoreException>()
                .firstOrNull()
            if (firestoreError == null && error is CancellationException) throw error
            Log.w("MainViewModel", "Error observing team members", firestoreError ?: error)
            emit(emptyList())
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // Real-time SOS Alerts sent by me + Guardian Inbox Alerts addressed to my phone
    val sentSosAlerts: StateFlow<List<SosAlert>> = repository.observeMySosAlerts(currentUserId)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    @OptIn(ExperimentalCoroutinesApi::class)
    val receivedSosAlerts: StateFlow<List<SosAlert>> = myPhoneNumber
        .flatMapLatest { phone -> repository.observeGuardianInboxAlerts(phone) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000L), emptyList())

    // Embedded Live HTTP Web Admin Server
    private val _webServerRunning = MutableStateFlow(false)
    val webServerRunning: StateFlow<Boolean> = _webServerRunning.asStateFlow()

    private val _webServerUrl = MutableStateFlow("")
    val webServerUrl: StateFlow<String> = _webServerUrl.asStateFlow()

    private val webServer = LocalWebServer(
        getCalls = { filteredCalls.value },
        getUsers = { webUsers.value },
        getLivePeers = { livePeerBeacons.value },
        getSosAlerts = {
            (receivedSosAlerts.value + sentSosAlerts.value)
                .distinctBy { it.id }
                .sortedByDescending { it.timestampMs }
        },
        onToggleUser = { id ->
            val user = webUsers.value.firstOrNull { it.id == id }
            if (user != null) toggleUserStatus(user)
        },
        onCreateUser = { name, username, email, phone, role ->
            addWebUser(name, username, email, phone, role)
        }
    )

    init {
        // Auto-start embedded Web Management Server
        startWebServer()
    }

    fun startWebServer() {
        if (webServer.start(8888)) {
            _webServerRunning.value = true
            _webServerUrl.value = "http://${webServer.getLocalIpAddress()}:${webServer.listeningPort}"
        }
    }

    fun stopWebServer() {
        webServer.stop()
        _webServerRunning.value = false
    }

    fun getLocalhostUrl(): String = "http://127.0.0.1:${webServer.listeningPort}"

    fun syncDeviceSensorsAndProfile(context: Context, hasLocationPerm: Boolean, hasContactsPerm: Boolean, hasPhonePerm: Boolean) {
        viewModelScope.launch {
            val gps = if (hasLocationPerm) LocationTracker.getCurrentLocation(context) else null
            if (gps != null) {
                _currentGps.value = gps
            }
            repository.ensureUserProfile(gps)
            val myPhone = SecurityManager.myPhoneNumber.value
            if (myPhone.isNotBlank()) {
                repository.publishMyPeerBeacon(myPhone, SecurityManager.isLiveSharingEnabled.value, gps)
            }
        }
        startBeaconHeartbeat(context.applicationContext, hasLocationPerm)
        if (hasContactsPerm) {
            viewModelScope.launch {
                _contacts.value = ContactsReader.loadContacts(context)
            }
        }
        if (hasPhonePerm) {
            if (SecurityManager.backgroundTrackerEnabled.value) {
                runCatching { CallGeoTrackerService.start(context.applicationContext) }
            }
            if (callStateMonitor == null) {
                val monitor = CallStateMonitor(
                    onCallCompleted = { event ->
                        if (CallGeoTrackerService.isRunning) return@CallStateMonitor
                        viewModelScope.launch {
                        // Brief wait so Android CallLog provider commits the finished call row
                        delay(700)
                        val latestLog = CallLogReader.readLatestCall(context)
                        val useLatest = latestLog != null && kotlin.math.abs(event.timestamp - latestLog.timestamp) < 60_000L
                        val num: String = event.phoneNumber?.takeIf { it.isNotBlank() }
                            ?: (if (useLatest) latestLog?.phoneNumber?.takeIf { it.isNotBlank() } else null)
                            ?: "تماس دستگاه"
                        val duration = if (useLatest && (latestLog?.durationSeconds ?: 0) > 0) {
                            latestLog!!.durationSeconds
                        } else {
                            event.durationSeconds
                        }
                        val gps = LocationTracker.getCurrentLocation(context) ?: _currentGps.value
                        val myPhone = SecurityManager.myPhoneNumber.value
                        if (myPhone.isNotBlank() && gps != null) {
                            repository.publishMyPeerBeacon(myPhone, SecurityManager.isLiveSharingEnabled.value, gps)
                        }
                        val matchedPeer = repository.lookupPeerBeacon(num)
                        if (matchedPeer != null) recordLivePeerBeacon(matchedPeer)
                        val matchedContact = _contacts.value.firstOrNull { normalizePhone(it.phoneNumber) == normalizePhone(num) }
                        val matchedMember = findTeamMemberByPhone(num)
                        val name = matchedContact?.name
                            ?: matchedPeer?.displayName?.takeIf { it.isNotBlank() }
                            ?: matchedMember?.fullName
                            ?: (if (useLatest) latestLog?.cachedName?.takeIf { it.isNotBlank() } else null)
                            ?: "تماس تلفنی ثبت‌شده"
                        repository.addCall(
                            callerName = name,
                            phoneNumber = num,
                            callType = if (useLatest) latestLog!!.callType else event.callType,
                            durationSeconds = duration,
                            deviceGps = gps,
                            matchedTeamMember = matchedMember,
                            matchedPeerBeacon = matchedPeer,
                            notes = if (matchedPeer != null) "ثبت خودکار + موقعیت زنده دوطرفه CallGeo" else "ثبت خودکار تماس واقعی با گزارش تماس سیستم"
                        )
                    }
                },
                onLiveCallStateChanged = { label, active, phoneNum ->
                    _liveTelephonyBanner.value = label
                    if (active && !phoneNum.isNullOrBlank()) {
                        viewModelScope.launch {
                            val gps = LocationTracker.getCurrentLocation(context) ?: _currentGps.value
                            val myPhone = SecurityManager.myPhoneNumber.value
                            if (myPhone.isNotBlank() && gps != null) {
                                repository.publishMyPeerBeacon(myPhone, SecurityManager.isLiveSharingEnabled.value, gps)
                            }
                            val peer = repository.lookupPeerBeacon(phoneNum)
                            if (peer != null) {
                                recordLivePeerBeacon(peer)
                                _liveTelephonyBanner.value = "$label • موقعیت زنده ${peer.displayName}: ${peer.address}"
                            }
                        }
                    }
                }
            )
                monitor.register(context.applicationContext)
                callStateMonitor = monitor
            }
        }
    }

    private fun startBeaconHeartbeat(appContext: Context, hasLocationPerm: Boolean) {
        if (!hasLocationPerm) return
        if (liveGpsStreamJob == null) {
            liveGpsStreamJob = viewModelScope.launch {
                LocationTracker.observeLiveLocationFlow(appContext)
                    .catch { error ->
                        Log.w("MainViewModel", "Live GPS stream ended: ${error.message}")
                    }
                    .collect { gps ->
                        _currentGps.value = gps
                        val myPhone = SecurityManager.myPhoneNumber.value
                        if (myPhone.isNotBlank() && SecurityManager.isLiveSharingEnabled.value) {
                            val now = System.currentTimeMillis()
                            val movedMeters = if (lastPublishedBeaconLat != 0.0 || lastPublishedBeaconLng != 0.0) {
                                LocationTracker.distanceMeters(
                                    lastPublishedBeaconLat,
                                    lastPublishedBeaconLng,
                                    gps.latitude,
                                    gps.longitude
                                )
                            } else {
                                Double.MAX_VALUE
                            }
                            if (movedMeters >= 8.0 || now - lastPublishedBeaconMs >= 15_000L) {
                                lastPublishedBeaconLat = gps.latitude
                                lastPublishedBeaconLng = gps.longitude
                                lastPublishedBeaconMs = now
                                repository.publishMyPeerBeacon(myPhone, true, gps)
                            }
                        }
                    }
            }
        }
        if (beaconHeartbeatJob == null) {
            beaconHeartbeatJob = viewModelScope.launch {
                while (true) {
                    delay(20_000L)
                    val myPhone = SecurityManager.myPhoneNumber.value
                    if (myPhone.isNotBlank() && SecurityManager.isLiveSharingEnabled.value) {
                        val gps = LocationTracker.getCurrentLocation(appContext)
                        if (gps != null) {
                            _currentGps.value = gps
                            lastPublishedBeaconLat = gps.latitude
                            lastPublishedBeaconLng = gps.longitude
                            lastPublishedBeaconMs = System.currentTimeMillis()
                            repository.publishMyPeerBeacon(myPhone, true, gps)
                        }
                    }
                }
            }
        }
    }

    private fun recordLivePeerBeacon(beacon: PeerBeacon) {
        val current = _livePeerBeacons.value.filterNot { it.phoneNumber == beacon.phoneNumber }
        _livePeerBeacons.value = listOf(beacon) + current
    }

    fun saveMyPhoneAndSyncBeacon(context: Context, phone: String, sharingEnabled: Boolean) {
        val normalized = normalizePhoneForBeacon(phone)
        if (normalized.length < 7) {
            _statusMessage.value = "لطفاً شماره موبایل معتبر (حداقل ۷ رقم، مثلاً 0912...) وارد کنید."
            return
        }
        SecurityManager.setMyPhoneNumber(normalized)
        SecurityManager.toggleLiveSharing(sharingEnabled)
        viewModelScope.launch {
            val gps = LocationTracker.getCurrentLocation(context) ?: _currentGps.value
            if (gps != null) _currentGps.value = gps
            repository.publishMyPeerBeacon(normalized, sharingEnabled, gps)
                .onSuccess {
                    _statusMessage.value = if (sharingEnabled) {
                        "شماره $normalized برای موقعیت‌یابی زنده دوطرفه فعال و همگام شد."
                    } else {
                        "اشتراک‌گذاری موقعیت زنده شما غیرفعال شد."
                    }
                }
                .onFailure {
                    _statusMessage.value = "خطا در ثبت شماره همگام: ${it.localizedMessage}"
                }
        }
    }

    fun lookupPeerForDialer(phoneNumber: String) {
        val norm = normalizePhoneForBeacon(phoneNumber)
        if (norm.length < 7) {
            livePeerObserveJob?.cancel()
            _resolvedDialerPeer.value = null
            return
        }
        startLivePeerTracking(norm)
    }

    fun startLivePeerTracking(phoneNumber: String) {
        val norm = normalizePhoneForBeacon(phoneNumber)
        if (norm.length < 7) return
        livePeerObserveJob?.cancel()
        livePeerObserveJob = viewModelScope.launch {
            repository.observePeerBeacon(norm).collect { peer ->
                _resolvedDialerPeer.value = peer
                if (peer != null) {
                    recordLivePeerBeacon(peer)
                    _activeCall.value = _activeCall.value?.let { current ->
                        if (normalizePhone(current.phoneNumber) == norm) {
                            current.copy(
                                latitude = peer.latitude,
                                longitude = peer.longitude,
                                city = peer.address.ifBlank { current.city },
                                isLivePeerGps = true
                            )
                        } else {
                            current
                        }
                    }
                }
            }
        }
    }

    fun toggleBackgroundTracker(context: Context, enabled: Boolean) {
        SecurityManager.toggleBackgroundTracker(enabled)
        if (enabled) {
            runCatching { CallGeoTrackerService.start(context.applicationContext) }
            _statusMessage.value = "سرویس پایش دائمی تماس و GPS در پس‌زمینه فعال شد."
        } else {
            runCatching { CallGeoTrackerService.stop(context.applicationContext) }
            _statusMessage.value = "سرویس پس‌زمینه متوقف شد."
        }
    }

    fun saveGeofence(name: String, lat: Double, lng: Double, radiusMeters: Int) {
        SecurityManager.setGeofence(name, lat, lng, radiusMeters)
        _statusMessage.value = "محدوده امن «$name» با شعاع $radiusMeters متر روی نقشه ذخیره شد."
    }

    fun clearGeofence() {
        SecurityManager.clearGeofence()
        _statusMessage.value = "محدوده امن غیرفعال شد."
    }

    fun saveEmergencyContact(name: String, phone: String) {
        val norm = normalizePhoneForBeacon(phone)
        if (norm.length < 7) {
            _statusMessage.value = "شماره سرپرست باید حداقل ۷ رقم معتبر باشد."
            return
        }
        SecurityManager.setEmergencyContact(name, norm)
        _statusMessage.value = "شماره سرپرست ($norm) برای دریافت هشدار و تصاویر SOS ذخیره شد."
    }

    fun clearLastSosResult() {
        _lastSosResult.value = null
    }

    fun sendSosWithPhotos(
        context: Context,
        guardianPhone: String,
        note: String,
        photoBase64List: List<String>
    ) {
        if (_isSendingSos.value) return
        _isSendingSos.value = true
        viewModelScope.launch {
            val gps = LocationTracker.getCurrentLocation(context) ?: _currentGps.value
            if (gps != null) _currentGps.value = gps
            val myPhone = SecurityManager.myPhoneNumber.value
            if (myPhone.isNotBlank() && gps != null) {
                repository.publishMyPeerBeacon(myPhone, true, gps)
            }
            repository.sendSosAlert(
                senderPhone = myPhone,
                guardianPhone = guardianPhone,
                gps = gps,
                note = note,
                photoBase64List = photoBase64List
            ).onSuccess { result ->
                _lastSosResult.value = result
                _statusMessage.value = if (result.deliveredToGuardianInbox) {
                    "هشدار SOS + ${result.alert.photoBase64List().size} تصویر به سرپرست ارسال شد."
                } else {
                    "هشدار SOS در حساب شما و پنل وب ذخیره شد."
                }
            }.onFailure { err ->
                _statusMessage.value = "خطا در ارسال SOS: ${err.localizedMessage}"
            }
            _isSendingSos.value = false
        }
    }

    fun dismissGuardianInboxAlert(alert: SosAlert) {
        val myPhone = SecurityManager.myPhoneNumber.value
        if (myPhone.isBlank()) return
        viewModelScope.launch {
            repository.deleteGuardianInboxAlert(myPhone, alert.id)
                .onFailure {
                    _statusMessage.value = "خطا در حذف هشدار: ${it.localizedMessage}"
                }
        }
    }

    fun importSystemCallLogs(context: Context) {
        viewModelScope.launch {
            val recent = CallLogReader.readRecentCalls(context, limit = 20)
            if (recent.isEmpty()) {
                _statusMessage.value = "سابقه تماسی یافت نشد یا مجوز دسترسی به گزارش تماس (READ_CALL_LOG) تایید نشده است."
                return@launch
            }
            val gps = LocationTracker.getCurrentLocation(context) ?: _currentGps.value
            val existingKeys = allCalls.value.map { "${normalizePhone(it.phoneNumber)}_${it.timestamp / 1000L}" }.toSet()
            var importedCount = 0
            recent.forEach { entry ->
                val key = "${normalizePhone(entry.phoneNumber)}_${entry.timestamp / 1000L}"
                if (key !in existingKeys) {
                    val matchedPeer = repository.lookupPeerBeacon(entry.phoneNumber)
                    if (matchedPeer != null) recordLivePeerBeacon(matchedPeer)
                    val matchedContact = _contacts.value.firstOrNull { normalizePhone(it.phoneNumber) == normalizePhone(entry.phoneNumber) }
                    val matchedMember = findTeamMemberByPhone(entry.phoneNumber)
                    val resolvedName = matchedContact?.name
                        ?: matchedPeer?.displayName?.takeIf { it.isNotBlank() }
                        ?: matchedMember?.fullName
                        ?: entry.cachedName?.takeIf { it.isNotBlank() }
                        ?: "شماره ${entry.phoneNumber}"
                    repository.addCall(
                        callerName = resolvedName,
                        phoneNumber = entry.phoneNumber,
                        callType = entry.callType,
                        durationSeconds = entry.durationSeconds,
                        deviceGps = gps,
                        matchedTeamMember = matchedMember,
                        matchedPeerBeacon = matchedPeer,
                        notes = if (matchedPeer != null) "گزارش تماس گوشی + موقعیت زنده CallGeo" else "همگام‌سازی از گزارش تماس گوشی"
                    ).onSuccess {
                        importedCount++
                    }
                }
            }
            _statusMessage.value = if (importedCount > 0) {
                "$importedCount تماس از گزارش تماس گوشی با موقعیت مکانی ثبت شد."
            } else {
                "تمام تماس‌های اخیر گوشی از قبل همگام‌سازی شده‌اند."
            }
        }
    }

    fun refreshGpsLocation(context: Context) {
        viewModelScope.launch {
            val gps = LocationTracker.getCurrentLocation(context)
            if (gps != null) {
                _currentGps.value = gps
                repository.ensureUserProfile(gps)
                val myPhone = SecurityManager.myPhoneNumber.value
                if (myPhone.isNotBlank()) {
                    repository.publishMyPeerBeacon(myPhone, SecurityManager.isLiveSharingEnabled.value, gps)
                }
                _statusMessage.value = "موقعیت زنده GPS بروزرسانی شد: ${gps.addressLine}"
            } else {
                _statusMessage.value = "دسترسی GPS در دسترس نیست؛ لطفاً مکان‌یاب دستگاه را روشن کنید."
            }
        }
    }

    fun loadContacts(context: Context) {
        viewModelScope.launch {
            _contacts.value = ContactsReader.loadContacts(context)
        }
    }

    fun findTeamMemberByPhone(phone: String): WebAdminUser? {
        val target = normalizePhone(phone)
        if (target.length < 7) return null
        return webUsers.value.firstOrNull { normalizePhone(it.phoneNumber) == target }
    }

    private fun normalizePhone(raw: String): String = normalizePhoneForBeacon(raw)

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun setTypeFilter(type: CallType?) {
        _selectedTypeFilter.value = type
    }

    fun setTimeFilter(filter: TimeFilter) {
        _selectedTimeFilter.value = filter
    }

    fun selectCall(call: CallRecord?) {
        _selectedCall.value = call
    }

    fun focusCallOnMap(call: CallRecord?) {
        _focusedMapCall.value = call
    }

    fun clearStatusMessage() {
        _statusMessage.value = null
    }

    fun toggleStarred(call: CallRecord) {
        viewModelScope.launch {
            repository.toggleStarred(call).onFailure {
                _statusMessage.value = "خطا در ثبت نشان ستاره: ${it.localizedMessage}"
            }
        }
    }

    fun updateCallNotes(call: CallRecord, newNotes: String) {
        viewModelScope.launch {
            repository.updateCallNotes(call, newNotes)
                .onSuccess {
                    if (_selectedCall.value?.id == call.id) {
                        _selectedCall.value = call.copy(notes = newNotes.trim().take(500))
                    }
                    _statusMessage.value = "یادداشت و برچسب تماس با موفقیت ذخیره شد."
                }
                .onFailure {
                    _statusMessage.value = "خطا در ذخیره یادداشت: ${it.localizedMessage}"
                }
        }
    }

    fun deleteCall(call: CallRecord) {
        viewModelScope.launch {
            repository.deleteCall(call).onFailure {
                _statusMessage.value = "خطا در حذف رکورد: ${it.localizedMessage}"
            }
            if (_selectedCall.value?.id == call.id) {
                _selectedCall.value = null
            }
        }
    }

    // Record a call initiated via real System Dialer alongside real GPS, Peer Beacon & Telecom info
    fun logSystemDialedCall(context: Context, phoneNumber: String, callerName: String) {
        viewModelScope.launch {
            val gps = LocationTracker.getCurrentLocation(context) ?: _currentGps.value
            val myPhone = SecurityManager.myPhoneNumber.value
            if (myPhone.isNotBlank() && gps != null) {
                repository.publishMyPeerBeacon(myPhone, SecurityManager.isLiveSharingEnabled.value, gps)
            }
            val matchedPeer = repository.lookupPeerBeacon(phoneNumber)
            if (matchedPeer != null) recordLivePeerBeacon(matchedPeer)
            val matchedMember = findTeamMemberByPhone(phoneNumber)
            val resolvedName = callerName.ifBlank {
                _contacts.value.firstOrNull { normalizePhone(it.phoneNumber) == normalizePhone(phoneNumber) }?.name
                    ?: matchedPeer?.displayName?.takeIf { it.isNotBlank() }
                    ?: matchedMember?.fullName
                    ?: "شماره‌گیری خروجی"
            }
            repository.addCall(
                callerName = resolvedName,
                phoneNumber = phoneNumber,
                callType = CallType.OUTGOING,
                durationSeconds = 0,
                deviceGps = gps,
                matchedTeamMember = matchedMember,
                matchedPeerBeacon = matchedPeer,
                notes = when {
                    matchedPeer != null -> "تماس با کاربر CallGeo (موقعیت زنده طرف مقابل ثبت شد)"
                    matchedMember != null -> "تماس با عضو تیم (موقعیت زنده ثبت شد)"
                    else -> "تماس خروجی از شماره‌گیر سیستم"
                }
            ).onSuccess {
                _statusMessage.value = if (matchedPeer != null) {
                    "موقعیت زنده ${matchedPeer.displayName} دریافت و ثبت شد."
                } else {
                    "تماس و موقعیت مکانی در دیتابیس رمزنگاری‌شده و ابر ثبت شد."
                }
            }.onFailure {
                _statusMessage.value = "خطا در ثبت ابری تماس: ${it.localizedMessage}"
            }
        }
    }

    // Interactive Call Test / Live Peer Call Session
    fun startCallSession(context: Context, number: String, name: String, isIncoming: Boolean) {
        viewModelScope.launch {
            val gps = LocationTracker.getCurrentLocation(context) ?: _currentGps.value
            val myPhone = SecurityManager.myPhoneNumber.value
            if (myPhone.isNotBlank() && gps != null) {
                repository.publishMyPeerBeacon(myPhone, SecurityManager.isLiveSharingEnabled.value, gps)
            }
            val matchedPeer = repository.lookupPeerBeacon(number)
            if (matchedPeer != null) recordLivePeerBeacon(matchedPeer)
            val matchedMember = findTeamMemberByPhone(number)
            val telecom = com.example.data.telecom.TelecomPrefixLookup.lookupNumber(number)
            val lat = matchedPeer?.latitude?.takeIf { it != 0.0 }
                ?: matchedMember?.lastLat?.takeIf { it != 0.0 }
                ?: gps?.latitude
                ?: telecom.defaultLat
            val lng = matchedPeer?.longitude?.takeIf { it != 0.0 }
                ?: matchedMember?.lastLng?.takeIf { it != 0.0 }
                ?: gps?.longitude
                ?: telecom.defaultLng
            val city = matchedPeer?.address?.ifBlank { null }
                ?: matchedMember?.lastAddress?.ifBlank { null }
                ?: gps?.addressLine
                ?: telecom.city
            val province = gps?.province ?: telecom.province

            val info = ActiveCallInfo(
                callerName = name.ifBlank { matchedPeer?.displayName ?: matchedMember?.fullName ?: "مخاطب $number" },
                phoneNumber = number,
                callType = if (isIncoming) CallType.INCOMING else CallType.OUTGOING,
                province = province,
                city = city,
                operatorName = telecom.operatorName,
                latitude = lat,
                longitude = lng,
                isLivePeerGps = matchedPeer != null || matchedMember != null,
                durationSeconds = 0,
                isConnected = !isIncoming,
                isRinging = isIncoming
            )
            _activeCall.value = info

            callTimerJob?.cancel()
            callTimerJob = viewModelScope.launch {
                while (_activeCall.value != null) {
                    delay(1000)
                    _activeCall.value = _activeCall.value?.let { current ->
                        if (current.isConnected) current.copy(durationSeconds = current.durationSeconds + 1) else current
                    }
                }
            }
        }
    }

    fun answerIncomingCall() {
        _activeCall.value = _activeCall.value?.copy(isConnected = true, isRinging = false)
    }

    fun endCurrentCall(context: Context) {
        callTimerJob?.cancel()
        val current = _activeCall.value
        _activeCall.value = null
        if (current != null) {
            viewModelScope.launch {
                val gps = LocationTracker.getCurrentLocation(context) ?: _currentGps.value
                val matchedPeer = repository.lookupPeerBeacon(current.phoneNumber)
                val matchedMember = findTeamMemberByPhone(current.phoneNumber)
                repository.addCall(
                    callerName = current.callerName,
                    phoneNumber = current.phoneNumber,
                    callType = current.callType,
                    durationSeconds = current.durationSeconds,
                    deviceGps = gps,
                    matchedTeamMember = matchedMember,
                    matchedPeerBeacon = matchedPeer,
                    notes = if (matchedPeer != null) "همگام‌سازی موقعیت زنده دوطرفه CallGeo" else if (current.isLivePeerGps) "همگام‌سازی موقعیت زنده عضو تیم" else "تماس ثبت شده با GPS واقعی"
                )
            }
        }
    }

    fun rejectIncomingCall(context: Context) {
        callTimerJob?.cancel()
        val current = _activeCall.value
        _activeCall.value = null
        if (current != null) {
            viewModelScope.launch {
                val gps = LocationTracker.getCurrentLocation(context) ?: _currentGps.value
                val matchedPeer = repository.lookupPeerBeacon(current.phoneNumber)
                val matchedMember = findTeamMemberByPhone(current.phoneNumber)
                repository.addCall(
                    callerName = current.callerName,
                    phoneNumber = current.phoneNumber,
                    callType = CallType.REJECTED,
                    durationSeconds = 0,
                    deviceGps = gps,
                    matchedTeamMember = matchedMember,
                    matchedPeerBeacon = matchedPeer,
                    notes = "تماس ورودی رد شد"
                )
            }
        }
    }

    fun exportExcel(context: Context): File {
        val calls = filteredCalls.value
        val file = ExcelExporter.generateExcelXlsxFile(context, calls)
        ExcelExporter.shareExportedFile(context, file)
        return file
    }

    fun exportPdf(context: Context): File {
        val calls = filteredCalls.value
        val file = PdfReportExporter.generatePdfFile(context, calls)
        PdfReportExporter.sharePdfFile(context, file)
        return file
    }

    fun toggleUserStatus(user: WebAdminUser) {
        viewModelScope.launch {
            repository.toggleTeamMemberActive(user).onFailure {
                _statusMessage.value = "خطا در تغییر وضعیت کاربر: ${it.localizedMessage}"
            }
        }
    }

    fun updateUserRole(user: WebAdminUser, newRole: UserRole) {
        viewModelScope.launch {
            repository.updateTeamMemberRole(user, newRole).onFailure {
                _statusMessage.value = "خطا در بروزرسانی نقش: ${it.localizedMessage}"
            }
        }
    }

    fun addWebUser(name: String, username: String, email: String, phone: String, role: UserRole) {
        viewModelScope.launch {
            val gps = _currentGps.value
            repository.addTeamMember(
                fullName = name,
                username = username,
                email = email,
                phoneNumber = phone,
                role = role,
                lat = gps?.latitude ?: 35.6892,
                lng = gps?.longitude ?: 51.3890,
                address = gps?.addressLine ?: "تهران"
            ).onSuccess {
                _statusMessage.value = "کاربر جدید در پنل ابری و وب ثبت شد."
            }.onFailure {
                _statusMessage.value = "خطا در افزودن کاربر: ${it.localizedMessage}"
            }
        }
    }

    fun deleteWebUser(memberId: String) {
        viewModelScope.launch {
            repository.deleteTeamMember(memberId)
        }
    }

    override fun onCleared() {
        super.onCleared()
        webServer.stop()
        callTimerJob?.cancel()
    }

    fun cleanupReceiver(context: Context) {
        callStateMonitor?.unregister(context.applicationContext)
        callStateMonitor = null
    }

    companion object {
        fun createRepository(context: Context, auth: com.google.firebase.auth.FirebaseAuth): CallRepository {
            val database = CallDatabase.getDatabase(context)
            return CallRepository(database.callDao(), context, auth)
        }
    }
}
