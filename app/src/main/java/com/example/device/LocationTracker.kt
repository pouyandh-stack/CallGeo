package com.example.device

import android.annotation.SuppressLint
import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.os.Build
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.google.android.gms.location.Granularity
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.osmdroid.views.overlay.mylocation.IMyLocationConsumer
import org.osmdroid.views.overlay.mylocation.IMyLocationProvider
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class GpsReading(
    val latitude: Double,
    val longitude: Double,
    val addressLine: String,
    val city: String,
    val province: String,
    val isLiveGps: Boolean,
    val speedKmh: Float = 0f,
    val accuracyMeters: Float = 0f,
    val bearingDegrees: Float = 0f
)

object LocationTracker {

    @Volatile
    private var cachedGeocodeLat: Double = 0.0

    @Volatile
    private var cachedGeocodeLng: Double = 0.0

    @Volatile
    private var cachedGeocodeTriple: Triple<String, String, String>? = null

    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(context: Context): GpsReading? = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        val fusedClient = LocationServices.getFusedLocationProviderClient(appCtx)

        // 1. Check if lastLocation is already fresh (< 8s old) and high accuracy (<= 12m)
        val cachedLoc: Location? = try {
            withTimeoutOrNull(1200L) {
                suspendCancellableCoroutine { cont ->
                    fusedClient.lastLocation
                        .addOnSuccessListener { loc -> if (cont.isActive) cont.resume(loc) }
                        .addOnFailureListener { if (cont.isActive) cont.resume(null) }
                }
            }
        } catch (_: Exception) {
            null
        }

        val nowElapsedNanos = SystemClock.elapsedRealtimeNanos()
        if (cachedLoc != null && cachedLoc.hasAccuracy()) {
            val ageMs = (nowElapsedNanos - cachedLoc.elapsedRealtimeNanos) / 1_000_000L
            if (ageMs in 0..8_000L && cachedLoc.accuracy <= 12f) {
                return@withContext locationToReading(appCtx, cachedLoc)
            }
        }

        // 2. Multi-sample active high-accuracy GNSS acquisition up to 3.8s to get tightest accuracy
        val sampledLoc: Location? = try {
            withTimeoutOrNull(3800L) {
                suspendCancellableCoroutine { cont ->
                    var bestFix: Location? = cachedLoc?.takeIf {
                        val ageMs = (SystemClock.elapsedRealtimeNanos() - it.elapsedRealtimeNanos) / 1_000_000L
                        ageMs in 0..30_000L && it.accuracy <= 65f
                    }
                    val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 450L)
                        .setMinUpdateIntervalMillis(250L)
                        .setMaxUpdateAgeMillis(2000L)
                        .setGranularity(Granularity.GRANULARITY_FINE)
                        .setWaitForAccurateLocation(true)
                        .build()

                    val callback = object : LocationCallback() {
                        override fun onLocationResult(result: LocationResult) {
                            for (loc in result.locations) {
                                if (bestFix == null || loc.accuracy <= bestFix!!.accuracy + 2f) {
                                    bestFix = loc
                                }
                                if (loc.hasAccuracy() && loc.accuracy <= 10f) {
                                    fusedClient.removeLocationUpdates(this)
                                    if (cont.isActive) cont.resume(loc)
                                    return
                                }
                            }
                        }
                    }

                    fusedClient.requestLocationUpdates(req, callback, Looper.getMainLooper())
                        .addOnFailureListener {
                            fusedClient.removeLocationUpdates(callback)
                            if (cont.isActive) cont.resume(bestFix)
                        }

                    cont.invokeOnCancellation {
                        fusedClient.removeLocationUpdates(callback)
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.w("LocationTracker", "Location permission missing: ${e.message}")
            null
        } catch (e: Exception) {
            Log.w("LocationTracker", "High-accuracy sample error: ${e.message}")
            null
        }

        val finalLoc = sampledLoc ?: cachedLoc ?: return@withContext null
        locationToReading(appCtx, finalLoc)
    }

    @SuppressLint("MissingPermission")
    fun observeLiveLocationFlow(context: Context): Flow<GpsReading> = callbackFlow {
        val appCtx = context.applicationContext
        val fusedClient = LocationServices.getFusedLocationProviderClient(appCtx)
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        var lastAcceptedLoc: Location? = null

        val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1500L)
            .setMinUpdateIntervalMillis(750L)
            .setMinUpdateDistanceMeters(0.8f)
            .setMaxUpdateAgeMillis(3000L)
            .setGranularity(Granularity.GRANULARITY_FINE)
            .setWaitForAccurateLocation(true)
            .build()

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val loc = result.lastLocation ?: return
                val prev = lastAcceptedLoc
                // Filter out sudden coarse cell-tower jumps when a recent precise fix is active
                if (prev != null && prev.hasAccuracy() && loc.hasAccuracy()) {
                    val prevAgeMs = (loc.elapsedRealtimeNanos - prev.elapsedRealtimeNanos) / 1_000_000L
                    if (prevAgeMs < 15_000L && prev.accuracy <= 25f && loc.accuracy > 100f) {
                        return
                    }
                }
                lastAcceptedLoc = loc
                scope.launch {
                    val reading = locationToReading(appCtx, loc)
                    trySend(reading)
                }
            }
        }

        try {
            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    val ageMs = (SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos) / 1_000_000L
                    if (ageMs in 0..120_000L) {
                        lastAcceptedLoc = loc
                        scope.launch { trySend(locationToReading(appCtx, loc)) }
                    }
                }
            }
            fusedClient.requestLocationUpdates(req, callback, Looper.getMainLooper())
        } catch (e: SecurityException) {
            Log.w("LocationTracker", "Live location flow permission denied: ${e.message}")
            close(e)
        }

        awaitClose {
            fusedClient.removeLocationUpdates(callback)
        }
    }

    fun createOsmMyLocationProvider(context: Context): IMyLocationProvider {
        return FusedOsmLocationProvider(context.applicationContext)
    }

    private suspend fun locationToReading(context: Context, location: Location): GpsReading {
        val cached = cachedGeocodeTriple
        val distFromCached = if (cached != null) {
            distanceMeters(cachedGeocodeLat, cachedGeocodeLng, location.latitude, location.longitude)
        } else {
            Double.MAX_VALUE
        }
        val geocoded = if (cached != null && distFromCached <= 25.0) {
            cached
        } else {
            reverseGeocode(context, location.latitude, location.longitude).also {
                cachedGeocodeLat = location.latitude
                cachedGeocodeLng = location.longitude
                cachedGeocodeTriple = it
            }
        }
        val speedKmh = if (location.hasSpeed()) (location.speed * 3.6f).coerceAtLeast(0f) else 0f
        val accuracy = if (location.hasAccuracy()) location.accuracy.coerceAtLeast(0f) else 0f
        val bearing = if (location.hasBearing()) location.bearing else 0f
        return GpsReading(
            latitude = location.latitude,
            longitude = location.longitude,
            addressLine = geocoded.first,
            city = geocoded.second,
            province = geocoded.third,
            isLiveGps = true,
            speedKmh = speedKmh,
            accuracyMeters = accuracy,
            bearingDegrees = bearing
        )
    }

    /**
     * Exact WGS-84 Ellipsoid geodesic distance (Vincenty's inverse formula, < 0.5mm accuracy).
     */
    fun distanceMeters(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        if (lat1 == lat2 && lng1 == lng2) return 0.0
        val a = 6378137.0
        val f = 1.0 / 298.257223563
        val b = (1.0 - f) * a

        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val l = Math.toRadians(lng2 - lng1)

        val u1 = kotlin.math.atan((1.0 - f) * kotlin.math.tan(phi1))
        val u2 = kotlin.math.atan((1.0 - f) * kotlin.math.tan(phi2))
        val sinU1 = sin(u1)
        val cosU1 = cos(u1)
        val sinU2 = sin(u2)
        val cosU2 = cos(u2)

        var lambda = l
        var lambdaP: Double
        var iterLimit = 100
        var sinSigma = 0.0
        var cosSigma = 0.0
        var sigma = 0.0
        var cosSqAlpha = 0.0
        var cos2SigmaM = 0.0

        do {
            val sinLambda = sin(lambda)
            val cosLambda = cos(lambda)
            sinSigma = sqrt(
                (cosU2 * sinLambda) * (cosU2 * sinLambda) +
                    (cosU1 * sinU2 - sinU1 * cosU2 * cosLambda) *
                    (cosU1 * sinU2 - sinU1 * cosU2 * cosLambda)
            )
            if (sinSigma == 0.0) return 0.0
            cosSigma = sinU1 * sinU2 + cosU1 * cosU2 * cosLambda
            sigma = atan2(sinSigma, cosSigma)
            val sinAlpha = cosU1 * cosU2 * sinLambda / sinSigma
            cosSqAlpha = 1.0 - sinAlpha * sinAlpha
            cos2SigmaM = if (cosSqAlpha != 0.0) cosSigma - 2.0 * sinU1 * sinU2 / cosSqAlpha else 0.0
            val c = f / 16.0 * cosSqAlpha * (4.0 + f * (4.0 - 3.0 * cosSqAlpha))
            lambdaP = lambda
            lambda = l + (1.0 - c) * f * sinAlpha *
                (sigma + c * sinSigma * (cos2SigmaM + c * cosSigma * (-1.0 + 2.0 * cos2SigmaM * cos2SigmaM)))
        } while (abs(lambda - lambdaP) > 1e-12 && --iterLimit > 0)

        if (iterLimit == 0) {
            // Antipodal fallback
            val r = 6371008.8
            val dLat = phi2 - phi1
            val h = sin(dLat / 2) * sin(dLat / 2) + cos(phi1) * cos(phi2) * sin(l / 2) * sin(l / 2)
            return 2 * r * atan2(sqrt(h), sqrt(1 - h))
        }

        val uSq = cosSqAlpha * (a * a - b * b) / (b * b)
        val bigA = 1.0 + uSq / 16384.0 * (4096.0 + uSq * (-768.0 + uSq * (320.0 - 175.0 * uSq)))
        val bigB = uSq / 1024.0 * (256.0 + uSq * (-128.0 + uSq * (74.0 - 47.0 * uSq)))
        val deltaSigma = bigB * sinSigma * (cos2SigmaM + bigB / 4.0 *
            (cosSigma * (-1.0 + 2.0 * cos2SigmaM * cos2SigmaM) -
                bigB / 6.0 * cos2SigmaM * (-3.0 + 4.0 * sinSigma * sinSigma) *
                (-3.0 + 4.0 * cos2SigmaM * cos2SigmaM)))

        return b * bigA * (sigma - deltaSigma)
    }

    fun bearingDegrees(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val phi1 = Math.toRadians(lat1)
        val phi2 = Math.toRadians(lat2)
        val dLng = Math.toRadians(lng2 - lng1)
        val y = sin(dLng) * cos(phi2)
        val x = cos(phi1) * sin(phi2) - sin(phi1) * cos(phi2) * cos(dLng)
        return (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
    }

    fun bearingLabelFa(degrees: Double): String {
        val norm = ((degrees % 360.0) + 360.0) % 360.0
        return when {
            norm < 22.5 || norm >= 337.5 -> "شمال"
            norm < 67.5 -> "شمال شرقی"
            norm < 112.5 -> "شرق"
            norm < 157.5 -> "جنوب شرقی"
            norm < 202.5 -> "جنوب"
            norm < 247.5 -> "جنوب غربی"
            norm < 292.5 -> "غرب"
            else -> "شمال غربی"
        }
    }

    fun formatDistanceFa(meters: Double): String {
        return when {
            meters < 10.0 -> "${String.format(Locale.US, "%.1f", meters)} متر"
            meters < 1000.0 -> "${meters.roundToInt()} متر"
            else -> String.format(Locale.US, "%.2f کیلومتر", meters / 1000.0)
        }
    }

    suspend fun reverseGeocode(
        context: Context,
        latitude: Double,
        longitude: Double
    ): Triple<String, String, String> = withContext(Dispatchers.IO) {
        try {
            if (!Geocoder.isPresent()) {
                return@withContext Triple(
                    String.format(Locale.US, "%.5f, %.5f", latitude, longitude),
                    "موقعیت GPS",
                    "ثبت زنده"
                )
            }
            val geocoder = Geocoder(context.applicationContext, Locale("fa", "IR"))
            val addresses: List<Address> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                withTimeoutOrNull(2500L) {
                    suspendCancellableCoroutine { cont ->
                        geocoder.getFromLocation(latitude, longitude, 1) { list ->
                            if (cont.isActive) cont.resume(list)
                        }
                    }
                } ?: emptyList()
            } else {
                @Suppress("DEPRECATION")
                geocoder.getFromLocation(latitude, longitude, 1) ?: emptyList()
            }

            val addr = addresses.firstOrNull()
            if (addr != null) {
                val city = addr.locality ?: addr.subAdminArea ?: "نامشخص"
                val province = addr.adminArea ?: addr.countryName ?: "موقعیت زنده"
                val street = listOfNotNull(addr.thoroughfare, addr.subLocality, addr.locality)
                    .distinct()
                    .joinToString("، ")
                    .ifBlank { addr.getAddressLine(0) ?: "$province، $city" }
                Triple(street, city, province)
            } else {
                Triple(String.format(Locale.US, "%.5f, %.5f", latitude, longitude), "موقعیت GPS", "ثبت زنده")
            }
        } catch (e: Exception) {
            Log.w("LocationTracker", "Geocoder failed: ${e.message}")
            Triple(String.format(Locale.US, "%.5f, %.5f", latitude, longitude), "موقعیت GPS", "ثبت زنده")
        }
    }
}

private class FusedOsmLocationProvider(
    private val appContext: Context
) : IMyLocationProvider {
    private val fusedClient = LocationServices.getFusedLocationProviderClient(appContext)
    private var consumer: IMyLocationConsumer? = null
    private var lastLoc: Location? = null

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val loc = result.lastLocation ?: return
            lastLoc = loc
            consumer?.onLocationChanged(loc, this@FusedOsmLocationProvider)
        }
    }

    @SuppressLint("MissingPermission")
    override fun startLocationProvider(myLocationConsumer: IMyLocationConsumer?): Boolean {
        consumer = myLocationConsumer
        return try {
            val req = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 1000L)
                .setMinUpdateIntervalMillis(500L)
                .setMinUpdateDistanceMeters(0.5f)
                .setMaxUpdateAgeMillis(2000L)
                .setGranularity(Granularity.GRANULARITY_FINE)
                .setWaitForAccurateLocation(true)
                .build()

            fusedClient.lastLocation.addOnSuccessListener { loc ->
                if (loc != null) {
                    val ageMs = (SystemClock.elapsedRealtimeNanos() - loc.elapsedRealtimeNanos) / 1_000_000L
                    if (ageMs in 0..30_000L) {
                        lastLoc = loc
                        consumer?.onLocationChanged(loc, this)
                    }
                }
            }
            fusedClient.requestLocationUpdates(req, callback, Looper.getMainLooper())
            true
        } catch (e: SecurityException) {
            Log.w("FusedOsmProvider", "Permission denied: ${e.message}")
            false
        } catch (e: Exception) {
            Log.w("FusedOsmProvider", "Start error: ${e.message}")
            false
        }
    }

    override fun stopLocationProvider() {
        runCatching { fusedClient.removeLocationUpdates(callback) }
        consumer = null
    }

    override fun getLastKnownLocation(): Location? = lastLoc

    override fun destroy() {
        stopLocationProvider()
    }
}
