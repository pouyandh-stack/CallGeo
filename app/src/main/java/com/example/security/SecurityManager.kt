package com.example.security

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import android.util.Log
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlin.math.pow

object SecurityManager {

    private const val PREFS_FILE = "callgeo_secure_prefs"
    private const val KEY_DB_PASSPHRASE = "db_sqlcipher_passphrase_b64"
    private const val KEY_PIN_HASH = "user_pin_sha256"
    private const val KEY_TOTP_SECRET = "totp_base32_secret"
    private const val KEY_2FA_ENABLED = "is_2fa_enabled"
    private const val KEY_BIOMETRIC_ENABLED = "is_biometric_enabled"
    private const val KEY_LOCK_ON_START = "lock_on_start"
    private const val KEY_MY_PHONE_NUMBER = "my_registered_phone"
    private const val KEY_LIVE_SHARING_ENABLED = "live_peer_sharing_enabled"
    private const val KEY_BG_TRACKER_ENABLED = "bg_tracker_enabled"
    private const val KEY_GEOFENCE_ENABLED = "geofence_enabled"
    private const val KEY_GEOFENCE_NAME = "geofence_name"
    private const val KEY_GEOFENCE_LAT = "geofence_lat"
    private const val KEY_GEOFENCE_LNG = "geofence_lng"
    private const val KEY_GEOFENCE_RADIUS = "geofence_radius_m"
    private const val KEY_EMERGENCY_PHONE = "sos_emergency_phone"
    private const val KEY_EMERGENCY_NAME = "sos_emergency_name"

    private const val BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _isLocked = MutableStateFlow(false)
    val isLocked: StateFlow<Boolean> = _isLocked.asStateFlow()

    private val _is2FAEnabled = MutableStateFlow(true)
    val is2FAEnabled: StateFlow<Boolean> = _is2FAEnabled.asStateFlow()

    private val _isBiometricEnabled = MutableStateFlow(true)
    val isBiometricEnabled: StateFlow<Boolean> = _isBiometricEnabled.asStateFlow()

    private val _lockOnStart = MutableStateFlow(false)
    val lockOnStart: StateFlow<Boolean> = _lockOnStart.asStateFlow()

    private val _myPhoneNumber = MutableStateFlow("")
    val myPhoneNumber: StateFlow<String> = _myPhoneNumber.asStateFlow()

    private val _isLiveSharingEnabled = MutableStateFlow(true)
    val isLiveSharingEnabled: StateFlow<Boolean> = _isLiveSharingEnabled.asStateFlow()

    private val _backgroundTrackerEnabled = MutableStateFlow(true)
    val backgroundTrackerEnabled: StateFlow<Boolean> = _backgroundTrackerEnabled.asStateFlow()

    private val _geofenceConfig = MutableStateFlow(GeofenceConfig())
    val geofenceConfig: StateFlow<GeofenceConfig> = _geofenceConfig.asStateFlow()

    private val _emergencyPhone = MutableStateFlow("")
    val emergencyPhone: StateFlow<String> = _emergencyPhone.asStateFlow()

    private val _emergencyName = MutableStateFlow("سرپرست / فرد امین")
    val emergencyName: StateFlow<String> = _emergencyName.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val appCtx = context.applicationContext
            val securePrefs = try {
                val masterKey = MasterKey.Builder(appCtx)
                    .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                    .build()
                EncryptedSharedPreferences.create(
                    appCtx,
                    PREFS_FILE,
                    masterKey,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                )
            } catch (e: Exception) {
                Log.w("SecurityManager", "Fallback to standard private prefs: ${e.message}")
                appCtx.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)
            }
            prefs = securePrefs

            // Ensure cryptographic random DB passphrase exists
            if (!securePrefs.contains(KEY_DB_PASSPHRASE)) {
                val randomBytes = ByteArray(32)
                SecureRandom().nextBytes(randomBytes)
                securePrefs.edit().putString(KEY_DB_PASSPHRASE, Base64.encodeToString(randomBytes, Base64.NO_WRAP)).apply()
            }

            // Ensure default PIN hash exists ("1234" salted)
            if (!securePrefs.contains(KEY_PIN_HASH)) {
                securePrefs.edit().putString(KEY_PIN_HASH, hashPin("1234")).apply()
            }

            // Ensure RFC 6238 Base32 TOTP secret exists
            if (!securePrefs.contains(KEY_TOTP_SECRET)) {
                securePrefs.edit().putString(KEY_TOTP_SECRET, generateRandomBase32Secret()).apply()
            }

            _is2FAEnabled.value = securePrefs.getBoolean(KEY_2FA_ENABLED, true)
            _isBiometricEnabled.value = securePrefs.getBoolean(KEY_BIOMETRIC_ENABLED, true)
            _lockOnStart.value = securePrefs.getBoolean(KEY_LOCK_ON_START, false)
            _myPhoneNumber.value = securePrefs.getString(KEY_MY_PHONE_NUMBER, "") ?: ""
            _isLiveSharingEnabled.value = securePrefs.getBoolean(KEY_LIVE_SHARING_ENABLED, true)
            _backgroundTrackerEnabled.value = securePrefs.getBoolean(KEY_BG_TRACKER_ENABLED, true)
            val geoEnabled = securePrefs.getBoolean(KEY_GEOFENCE_ENABLED, false)
            val geoName = securePrefs.getString(KEY_GEOFENCE_NAME, "محدوده امن") ?: "محدوده امن"
            val geoLat = Double.fromBits(securePrefs.getLong(KEY_GEOFENCE_LAT, 35.6892.toBits()))
            val geoLng = Double.fromBits(securePrefs.getLong(KEY_GEOFENCE_LNG, 51.3890.toBits()))
            val geoRadius = securePrefs.getInt(KEY_GEOFENCE_RADIUS, 500)
            _geofenceConfig.value = GeofenceConfig(geoEnabled, geoName, geoLat, geoLng, geoRadius)
            _emergencyPhone.value = securePrefs.getString(KEY_EMERGENCY_PHONE, "") ?: ""
            _emergencyName.value = securePrefs.getString(KEY_EMERGENCY_NAME, "سرپرست / فرد امین") ?: "سرپرست / فرد امین"
            _isLocked.value = _is2FAEnabled.value && _lockOnStart.value
        }
    }

    fun getDatabasePassphrase(context: Context): ByteArray {
        init(context)
        val b64 = prefs?.getString(KEY_DB_PASSPHRASE, null)
        return if (b64 != null) {
            Base64.decode(b64, Base64.NO_WRAP)
        } else {
            "CallGeoSecureFallbackKey2026".toByteArray()
        }
    }

    fun getTotpSecretBase32(): String {
        return prefs?.getString(KEY_TOTP_SECRET, "JBSWY3DPEHPK3PXP") ?: "JBSWY3DPEHPK3PXP"
    }

    fun getOtpAuthUri(accountEmail: String): String {
        val secret = getTotpSecretBase32()
        return "otpauth://totp/CallGeo:$accountEmail?secret=$secret&issuer=CallGeo&algorithm=SHA1&digits=6&period=30"
    }

    fun getActiveTwoFactorCode(timeMillis: Long = System.currentTimeMillis()): String {
        val secretBytes = decodeBase32(getTotpSecretBase32())
        val timeStep = timeMillis / 30000L
        return generateTotpForStep(secretBytes, timeStep)
    }

    fun getRemainingTotpSeconds(timeMillis: Long = System.currentTimeMillis()): Int {
        return 30 - ((timeMillis / 1000L) % 30L).toInt()
    }

    fun verifyTwoFactorCode(enteredCode: String): Boolean {
        val clean = enteredCode.trim()
        if (clean.length != 6 || !clean.all { it.isDigit() }) return false
        val secretBytes = decodeBase32(getTotpSecretBase32())
        val currentStep = System.currentTimeMillis() / 30000L
        // Allow -1, 0, +1 window for minor clock skew
        for (offset in -1L..1L) {
            if (generateTotpForStep(secretBytes, currentStep + offset) == clean) {
                return true
            }
        }
        return false
    }

    fun verifyPin(enteredPin: String): Boolean {
        val savedHash = prefs?.getString(KEY_PIN_HASH, null) ?: return enteredPin == "1234"
        return hashPin(enteredPin) == savedHash
    }

    fun updatePin(newPin: String) {
        if (newPin.length == 4 && newPin.all { it.isDigit() }) {
            prefs?.edit()?.putString(KEY_PIN_HASH, hashPin(newPin))?.apply()
        }
    }

    fun unlockApp() {
        _isLocked.value = false
    }

    fun lockApp() {
        _isLocked.value = true
    }

    fun toggle2FA(enabled: Boolean) {
        _is2FAEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_2FA_ENABLED, enabled)?.apply()
        if (!enabled) {
            _isLocked.value = false
        }
    }

    fun toggleLockOnStart(enabled: Boolean) {
        _lockOnStart.value = enabled
        prefs?.edit()?.putBoolean(KEY_LOCK_ON_START, enabled)?.apply()
    }

    fun toggleBiometric(enabled: Boolean) {
        _isBiometricEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_BIOMETRIC_ENABLED, enabled)?.apply()
    }

    fun setMyPhoneNumber(phone: String) {
        val clean = phone.trim()
        _myPhoneNumber.value = clean
        prefs?.edit()?.putString(KEY_MY_PHONE_NUMBER, clean)?.apply()
    }

    fun toggleLiveSharing(enabled: Boolean) {
        _isLiveSharingEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_LIVE_SHARING_ENABLED, enabled)?.apply()
    }

    fun toggleBackgroundTracker(enabled: Boolean) {
        _backgroundTrackerEnabled.value = enabled
        prefs?.edit()?.putBoolean(KEY_BG_TRACKER_ENABLED, enabled)?.apply()
    }

    fun setGeofence(name: String, lat: Double, lng: Double, radiusMeters: Int) {
        val cfg = GeofenceConfig(
            enabled = true,
            name = name.trim().ifBlank { "محدوده امن" },
            latitude = lat,
            longitude = lng,
            radiusMeters = radiusMeters.coerceIn(100, 50000)
        )
        _geofenceConfig.value = cfg
        prefs?.edit()
            ?.putBoolean(KEY_GEOFENCE_ENABLED, true)
            ?.putString(KEY_GEOFENCE_NAME, cfg.name)
            ?.putLong(KEY_GEOFENCE_LAT, cfg.latitude.toBits())
            ?.putLong(KEY_GEOFENCE_LNG, cfg.longitude.toBits())
            ?.putInt(KEY_GEOFENCE_RADIUS, cfg.radiusMeters)
            ?.apply()
    }

    fun clearGeofence() {
        val cfg = _geofenceConfig.value.copy(enabled = false)
        _geofenceConfig.value = cfg
        prefs?.edit()?.putBoolean(KEY_GEOFENCE_ENABLED, false)?.apply()
    }

    fun setEmergencyContact(name: String, phone: String) {
        val cleanPhone = phone.trim()
        val cleanName = name.trim().ifBlank { "سرپرست / فرد امین" }
        _emergencyName.value = cleanName
        _emergencyPhone.value = cleanPhone
        prefs?.edit()
            ?.putString(KEY_EMERGENCY_NAME, cleanName)
            ?.putString(KEY_EMERGENCY_PHONE, cleanPhone)
            ?.apply()
    }

    fun canUseBiometrics(context: Context): Boolean {
        val manager = BiometricManager.from(context)
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun promptBiometricUnlock(
        activity: FragmentActivity,
        onSuccess: () -> Unit,
        onError: (String) -> Unit
    ) {
        val executor = ContextCompat.getMainExecutor(activity)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    super.onAuthenticationSucceeded(result)
                    unlockApp()
                    onSuccess()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    super.onAuthenticationError(errorCode, errString)
                    onError(errString.toString())
                }

                override fun onAuthenticationFailed() {
                    super.onAuthenticationFailed()
                    onError("اثر انگشت یا چهره تایید نشد")
                }
            }
        )

        val promptInfo = BiometricPrompt.PromptInfo.Builder()
            .setTitle("احراز هویت امنیتی CallGeo")
            .setSubtitle("برای ورود و رمزگشایی پایگاه داده تماس‌ها تایید کنید")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL)
            .build()

        prompt.authenticate(promptInfo)
    }

    private fun hashPin(pin: String): String {
        val bytes = MessageDigest.getInstance("SHA-256")
            .digest("CallGeoPinSalt2026:$pin".toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun generateRandomBase32Secret(): String {
        val random = SecureRandom()
        return buildString {
            repeat(16) {
                append(BASE32_ALPHABET[random.nextInt(BASE32_ALPHABET.length)])
            }
        }
    }

    private fun decodeBase32(base32: String): ByteArray {
        val clean = base32.uppercase().filter { it in BASE32_ALPHABET }
        val output = ArrayList<Byte>()
        var buffer = 0
        var bitsLeft = 0
        for (c in clean) {
            val val5 = BASE32_ALPHABET.indexOf(c)
            buffer = (buffer shl 5) or val5
            bitsLeft += 5
            if (bitsLeft >= 8) {
                output.add(((buffer shr (bitsLeft - 8)) and 0xFF).toByte())
                bitsLeft -= 8
            }
        }
        return output.toByteArray()
    }

    private fun generateTotpForStep(key: ByteArray, step: Long): String {
        val data = ByteBuffer.allocate(8).putLong(step).array()
        val mac = Mac.getInstance("HmacSHA1")
        mac.init(SecretKeySpec(key, "HmacSHA1"))
        val hash = mac.doFinal(data)
        val offset = hash[hash.size - 1].toInt() and 0x0F
        val binary = ((hash[offset].toInt() and 0x7F) shl 24) or
            ((hash[offset + 1].toInt() and 0xFF) shl 16) or
            ((hash[offset + 2].toInt() and 0xFF) shl 8) or
            (hash[offset + 3].toInt() and 0xFF)
        val otp = binary % 10.0.pow(6).toInt()
        return String.format("%06d", otp)
    }
}

data class GeofenceConfig(
    val enabled: Boolean = false,
    val name: String = "محدوده امن",
    val latitude: Double = 35.6892,
    val longitude: Double = 51.3890,
    val radiusMeters: Int = 500
)
