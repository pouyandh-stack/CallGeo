package com.example.ui.screens.map

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Directions
import androidx.compose.material.icons.filled.Layers
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.model.CallRecord
import com.example.data.model.CallType
import com.example.data.model.PeerBeacon
import com.example.data.model.normalizePhoneForBeacon
import com.example.device.LocationTracker
import com.example.security.GeofenceConfig
import com.example.ui.MainViewModel
import com.example.ui.components.CallTypeBadge
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralRed
import com.example.ui.theme.CyanPrimary
import com.example.ui.theme.EmeraldGreen
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NavyCard
import com.example.ui.theme.NavyCardBorder
import com.example.ui.theme.NeonCyan
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.tilesource.ITileSource
import org.osmdroid.tileprovider.tilesource.OnlineTileSourceBase
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.tileprovider.tilesource.XYTileSource
import org.osmdroid.util.GeoPoint
import org.osmdroid.util.MapTileIndex
import org.osmdroid.views.CustomZoomButtonsController
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polygon
import org.osmdroid.views.overlay.Polyline
import org.osmdroid.views.overlay.mylocation.MyLocationNewOverlay
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

private enum class MapLayerMode(val titleFa: String) {
    OSM_PERSIAN("نقشه فارسی OSM (اصلی)"),
    OSM_HOT("نقشه جزئیات معابر (HD)"),
    OSM_STREETS("نقشه خیابان‌ها و پلاک‌ها (HD)"),
    SATELLITE_HD("نمای ماهواره‌ای (Sentinel-2)"),
    TOPO("نقشه توپوگرافی")
}

private fun createOsmHotTileSource(): ITileSource = XYTileSource(
    "OSMHumanitarianHD",
    0,
    19,
    256,
    ".png",
    arrayOf(
        "https://a.tile.openstreetmap.fr/hot/",
        "https://b.tile.openstreetmap.fr/hot/",
        "https://c.tile.openstreetmap.fr/hot/"
    ),
    "© OpenStreetMap contributors"
)

private fun createOsmDeStreetsTileSource(): ITileSource = XYTileSource(
    "OSMDeutschlandStreetsHD",
    0,
    19,
    256,
    ".png",
    arrayOf("https://tile.openstreetmap.de/"),
    "© OpenStreetMap contributors, FOSSGIS e.V."
)

private fun createEoxSatelliteTileSource(): ITileSource = object : OnlineTileSourceBase(
    "EOXSentinel2Cloudless",
    0,
    17,
    256,
    ".jpg",
    arrayOf("https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless-2023_3857/default/GoogleMapsCompatible/"),
    "© Sentinel-2 cloudless by EOX IT Services GmbH"
) {
    override fun getTileURLString(pMapTileIndex: Long): String {
        return baseUrl +
            MapTileIndex.getZoom(pMapTileIndex) + "/" +
            MapTileIndex.getY(pMapTileIndex) + "/" +
            MapTileIndex.getX(pMapTileIndex) +
            imageFilenameEnding()
    }
}

private fun applyCrispTileConfig(mapView: MapView, source: ITileSource) {
    mapView.tileProvider.clearTileCache()
    mapView.setTileSource(source)
    mapView.minZoomLevel = 3.0
    mapView.maxZoomLevel = source.maximumZoomLevel.toDouble()
    mapView.setTilesScaledToDpi(false)
    // Gentle 1.55x scaling makes street labels crisp and large without 3x DPI pixel blur, and maxZoom prevents over-stretch
    mapView.tilesScaleFactor = 1.55f
    if (mapView.zoomLevelDouble > mapView.maxZoomLevel) {
        mapView.controller.setZoom(mapView.maxZoomLevel)
    }
    mapView.invalidate()
}

@Composable
fun CallMapScreen(viewModel: MainViewModel) {
    val calls by viewModel.filteredCalls.collectAsStateWithLifecycle()
    val webUsers by viewModel.webUsers.collectAsStateWithLifecycle()
    val livePeerBeacons by viewModel.livePeerBeacons.collectAsStateWithLifecycle()
    val currentGps by viewModel.currentGps.collectAsStateWithLifecycle()
    val focusedMapCall by viewModel.focusedMapCall.collectAsStateWithLifecycle()
    val geofenceConfig by viewModel.geofenceConfig.collectAsStateWithLifecycle()

    var selectedPinCall by remember { mutableStateOf<CallRecord?>(null) }
    var selectedLivePeer by remember { mutableStateOf<PeerBeacon?>(null) }
    var typeFilter by remember { mutableStateOf<CallType?>(null) }
    var layerMode by remember { mutableStateOf(MapLayerMode.OSM_PERSIAN) }
    var showLayerMenu by remember { mutableStateOf(false) }
    var showContactHistoryPath by remember { mutableStateOf(true) }
    var showGeofenceDialog by remember { mutableStateOf(false) }

    val osmHotSource = remember { createOsmHotTileSource() }
    val osmDeStreetsSource = remember { createOsmDeStreetsTileSource() }
    val satelliteSource = remember { createEoxSatelliteTileSource() }

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        )
    }

    val locationLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        hasLocationPermission = perms.values.any { it }
        if (hasLocationPermission) {
            viewModel.refreshGpsLocation(context)
        }
    }

    val displayedCalls = remember(calls, typeFilter) {
        if (typeFilter == null) calls else calls.filter { it.callType == typeFilter }
    }

    // Configure OSMDroid with parallel tile threads, ample cache, and crisp pixel scaling
    val mapView = remember(context) {
        val osmConfig = Configuration.getInstance()
        osmConfig.userAgentValue = "CallGeoAndroid/2.0 (${context.packageName})"
        osmConfig.tileDownloadThreads = 6.toShort()
        osmConfig.tileFileSystemThreads = 4.toShort()
        osmConfig.cacheMapTileCount = 450.toShort()
        osmConfig.cacheMapTileOvershoot = 64.toShort()
        osmConfig.tileFileSystemCacheMaxBytes = 250L * 1024L * 1024L
        osmConfig.tileFileSystemCacheTrimBytes = 200L * 1024L * 1024L
        val baseDir = File(context.cacheDir, "osmdroid").apply { mkdirs() }
        val tilesDir = File(baseDir, "tiles").apply { mkdirs() }
        // Purge any previously cached Carto or unavailable Esri tiles if present
        runCatching { File(tilesDir, "CartoVoyagerRetina2x").deleteRecursively() }
        runCatching { File(tilesDir, "EsriWorldStreetMap").deleteRecursively() }
        runCatching { File(tilesDir, "EsriWorldImageryHD").deleteRecursively() }
        osmConfig.osmdroidBasePath = baseDir
        osmConfig.osmdroidTileCache = tilesDir

        MapView(context).apply {
            setMultiTouchControls(true)
            setUseDataConnection(true)
            isFlingEnabled = true
            zoomController.setVisibility(CustomZoomButtonsController.Visibility.NEVER)
            applyCrispTileConfig(this, TileSourceFactory.MAPNIK)
            controller.setZoom(6.0)
            controller.setCenter(GeoPoint(35.6892, 51.3890))
        }
    }

    val fusedLocationProvider = remember(context) {
        LocationTracker.createOsmMyLocationProvider(context)
    }

    val myLocationOverlay = remember(mapView, fusedLocationProvider) {
        MyLocationNewOverlay(fusedLocationProvider, mapView).apply {
            setDrawAccuracyEnabled(true)
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            myLocationOverlay.disableMyLocation()
            fusedLocationProvider.destroy()
            mapView.onDetach()
        }
    }

    LaunchedEffect(layerMode) {
        val src = when (layerMode) {
            MapLayerMode.OSM_PERSIAN -> TileSourceFactory.MAPNIK
            MapLayerMode.OSM_HOT -> osmHotSource
            MapLayerMode.OSM_STREETS -> osmDeStreetsSource
            MapLayerMode.SATELLITE_HD -> satelliteSource
            MapLayerMode.TOPO -> TileSourceFactory.OpenTopo
        }
        applyCrispTileConfig(mapView, src)
    }

    LaunchedEffect(focusedMapCall) {
        focusedMapCall?.let { call ->
            selectedPinCall = call
            mapView.controller.animateTo(GeoPoint(call.latitude, call.longitude), 16.0, 700L)
            viewModel.focusCallOnMap(null)
        }
    }

    // Sync real OSM markers, GPS accuracy circle, Geofence circle, Contact History Path, and Live Distance Polyline
    LaunchedEffect(
        displayedCalls,
        webUsers,
        livePeerBeacons,
        hasLocationPermission,
        currentGps,
        geofenceConfig,
        selectedPinCall,
        selectedLivePeer,
        showContactHistoryPath
    ) {
        mapView.overlays.clear()

        if (hasLocationPermission) {
            if (!myLocationOverlay.isMyLocationEnabled) {
                myLocationOverlay.enableMyLocation(fusedLocationProvider)
            }
            // Real-time visual GPS accuracy halo around high-precision device coordinates
            currentGps?.let { gps ->
                if (gps.accuracyMeters > 0f) {
                    val accuracyRing = Polygon(mapView).apply {
                        points = Polygon.pointsAsCircle(
                            GeoPoint(gps.latitude, gps.longitude),
                            gps.accuracyMeters.coerceAtLeast(3f).toDouble()
                        )
                        fillPaint.color = 0x1F00E5FF
                        outlinePaint.color = 0xAA00E5FF.toInt()
                        outlinePaint.strokeWidth = 2.5f
                        title = "شعاع خطای لحظه‌ای GPS: ±${gps.accuracyMeters.roundToInt()} متر"
                    }
                    mapView.overlays.add(accuracyRing)
                }
            }
            mapView.overlays.add(myLocationOverlay)
        }

        // Geofence Circular Zone
        if (geofenceConfig.enabled) {
            val circle = Polygon(mapView).apply {
                points = Polygon.pointsAsCircle(
                    GeoPoint(geofenceConfig.latitude, geofenceConfig.longitude),
                    geofenceConfig.radiusMeters.toDouble()
                )
                fillPaint.color = 0x2410B981
                outlinePaint.color = 0xFF10B981.toInt()
                outlinePaint.strokeWidth = 4f
                title = "محدوده امن: ${geofenceConfig.name} (${geofenceConfig.radiusMeters} متر)"
            }
            mapView.overlays.add(circle)
        }

        // Contact Movement History Polyline for selected phone number
        val targetPhoneNorm = selectedLivePeer?.phoneNumber?.let { normalizePhoneForBeacon(it) }
            ?: selectedPinCall?.phoneNumber?.let { normalizePhoneForBeacon(it) }
        if (showContactHistoryPath && !targetPhoneNorm.isNullOrBlank() && targetPhoneNorm.length >= 7) {
            val historyPts = calls
                .filter { normalizePhoneForBeacon(it.phoneNumber) == targetPhoneNorm && (it.latitude != 0.0 || it.longitude != 0.0) }
                .sortedBy { it.timestamp }
                .map { GeoPoint(it.latitude, it.longitude) }
            if (historyPts.size >= 2) {
                val pathLine = Polyline(mapView).apply {
                    setPoints(historyPts)
                    outlinePaint.color = 0xFFF59E0B.toInt()
                    outlinePaint.strokeWidth = 6f
                }
                mapView.overlays.add(pathLine)
            }
        }

        // Direct Line (Polyline) from My GPS to Selected Call or Live Peer
        val destPoint = selectedLivePeer?.let { GeoPoint(it.latitude, it.longitude) }
            ?: selectedPinCall?.takeIf { it.latitude != 0.0 || it.longitude != 0.0 }?.let { GeoPoint(it.latitude, it.longitude) }
        if (currentGps != null && destPoint != null) {
            val directLine = Polyline(mapView).apply {
                setPoints(listOf(GeoPoint(currentGps!!.latitude, currentGps!!.longitude), destPoint))
                outlinePaint.color = 0xFF00E5FF.toInt()
                outlinePaint.strokeWidth = 5f
            }
            mapView.overlays.add(directLine)
        }

        // Two-way live CallGeo peer beacons (cross-account caller/receiver live GPS)
        livePeerBeacons.filter { it.latitude != 0.0 || it.longitude != 0.0 }.forEach { peer ->
            val m = Marker(mapView).apply {
                position = GeoPoint(peer.latitude, peer.longitude)
                title = "موقعیت زنده دوطرفه: ${peer.displayName.ifBlank { peer.phoneNumber }}"
                snippet = "${peer.phoneNumber} • ${peer.address}"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                setOnMarkerClickListener { _, _ ->
                    selectedLivePeer = peer
                    selectedPinCall = null
                    viewModel.startLivePeerTracking(peer.phoneNumber)
                    mapView.controller.animateTo(GeoPoint(peer.latitude, peer.longitude), 14.5, 650L)
                    true
                }
            }
            mapView.overlays.add(m)
        }

        // Team member live markers
        webUsers.filter { it.active && it.lastLat != 0.0 && it.lastLng != 0.0 }.forEach { member ->
            val m = Marker(mapView).apply {
                position = GeoPoint(member.lastLat, member.lastLng)
                title = "${member.fullName} (${member.userRole.titleFa})"
                snippet = "${member.phoneNumber} • ${member.lastAddress}"
                setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
            }
            mapView.overlays.add(m)
        }

        // Call history markers
        displayedCalls.forEach { call ->
            if (call.latitude != 0.0 || call.longitude != 0.0) {
                val marker = Marker(mapView).apply {
                    position = GeoPoint(call.latitude, call.longitude)
                    title = "${call.callerName} (${call.callType.titleFa})"
                    snippet = "${call.phoneNumber} • ${call.locationName}"
                    setAnchor(Marker.ANCHOR_CENTER, Marker.ANCHOR_BOTTOM)
                    setOnMarkerClickListener { _, _ ->
                        selectedPinCall = call
                        selectedLivePeer = null
                        viewModel.startLivePeerTracking(call.phoneNumber)
                        mapView.controller.animateTo(GeoPoint(call.latitude, call.longitude))
                        true
                    }
                }
                mapView.overlays.add(marker)
            }
        }

        mapView.invalidate()
    }

    if (showGeofenceDialog) {
        val defaultLat = selectedPinCall?.latitude?.takeIf { it != 0.0 } ?: currentGps?.latitude ?: geofenceConfig.latitude
        val defaultLng = selectedPinCall?.longitude?.takeIf { it != 0.0 } ?: currentGps?.longitude ?: geofenceConfig.longitude
        GeofenceSetupDialog(
            initialConfig = geofenceConfig,
            targetLat = defaultLat,
            targetLng = defaultLng,
            onDismiss = { showGeofenceDialog = false },
            onSave = { name, lat, lng, radius ->
                viewModel.saveGeofence(name, lat, lng, radius)
                mapView.controller.animateTo(GeoPoint(lat, lng), 14.0, 650L)
                showGeofenceDialog = false
            },
            onClear = {
                viewModel.clearGeofence()
                showGeofenceDialog = false
            }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MidnightNavy)
            .testTag("call_map_container")
    ) {
        // Real OpenStreetMap Interactive MapView
        AndroidView(
            factory = { mapView },
            modifier = Modifier
                .fillMaxSize()
                .testTag("osmdroid_map_view")
        )

        // Top Filter Bar & Stats
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xEB131D3B))
                    .border(1.dp, NavyCardBorder, RoundedCornerShape(14.dp))
                    .padding(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(
                            imageVector = Icons.Default.Map,
                            contentDescription = null,
                            tint = NeonCyan,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column {
                            Text(
                                text = layerMode.titleFa,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${displayedCalls.size} تماس • ${livePeerBeacons.size} موقعیت زنده دوطرفه • ${webUsers.count { it.active }} همکار",
                                style = MaterialTheme.typography.labelSmall,
                                color = EmeraldGreen
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        IconButton(
                            onClick = { showGeofenceDialog = true },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (geofenceConfig.enabled) EmeraldGreen else NavyCard)
                                .testTag("map_geofence_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Radar,
                                contentDescription = "محدوده امن جغرافیایی",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = { showContactHistoryPath = !showContactHistoryPath },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(if (showContactHistoryPath) AmberWarning else NavyCard)
                                .testTag("map_history_path_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Route,
                                contentDescription = "مسیر تردد مخاطب",
                                tint = if (showContactHistoryPath) Color.Black else Color.White,
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        Box {
                            IconButton(
                                onClick = { showLayerMenu = true },
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(if (layerMode != MapLayerMode.OSM_PERSIAN) CyanPrimary else NavyCard)
                                    .testTag("map_layer_toggle")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Layers,
                                    contentDescription = "انتخاب نوع و کیفیت نقشه",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showLayerMenu,
                                onDismissRequest = { showLayerMenu = false },
                                modifier = Modifier.background(Color(0xFF1E293B))
                            ) {
                                MapLayerMode.entries.forEach { mode ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = mode.titleFa,
                                                color = if (layerMode == mode) NeonCyan else Color.White,
                                                fontWeight = if (layerMode == mode) FontWeight.Bold else FontWeight.Normal,
                                                fontSize = 12.sp
                                            )
                                        },
                                        onClick = {
                                            layerMode = mode
                                            showLayerMenu = false
                                        }
                                    )
                                }
                            }
                        }

                        IconButton(
                            onClick = {
                                if (!hasLocationPermission) {
                                    locationLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                } else {
                                    viewModel.refreshGpsLocation(context)
                                    val target = currentGps?.let { GeoPoint(it.latitude, it.longitude) }
                                        ?: myLocationOverlay.myLocation
                                        ?: GeoPoint(35.6892, 51.3890)
                                    mapView.controller.animateTo(target, 16.5, 650L)
                                }
                            },
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(NavyCard)
                                .testTag("map_my_location_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.MyLocation,
                                contentDescription = "موقعیت GPS من",
                                tint = NeonCyan,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))

            // Vehicle-Grade GPS Telemetry Strip (Speed, True Precision Radius, Geofence Status)
            val insideGeofence = remember(currentGps, geofenceConfig) {
                if (currentGps != null && geofenceConfig.enabled) {
                    LocationTracker.distanceMeters(
                        currentGps!!.latitude,
                        currentGps!!.longitude,
                        geofenceConfig.latitude,
                        geofenceConfig.longitude
                    ) <= geofenceConfig.radiusMeters
                } else null
            }
            if (currentGps != null || geofenceConfig.enabled) {
                val accMeters = currentGps?.accuracyMeters ?: 0f
                val accColor = when {
                    accMeters in 0.1f..15f -> EmeraldGreen
                    accMeters <= 50f -> AmberWarning
                    else -> CoralRed
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xEB0F172A))
                        .border(1.dp, NavyCardBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Speed, contentDescription = null, tint = accColor, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = currentGps?.let {
                                "سرعت: ${it.speedKmh.toInt()} km/h • خطای GPS: ±${String.format(Locale.US, "%.1f", it.accuracyMeters)} متر"
                            } ?: "در انتظار قفل ماهواره‌ای GPS...",
                            style = MaterialTheme.typography.labelSmall,
                            color = accColor,
                            fontSize = 10.5.sp
                        )
                    }
                    if (geofenceConfig.enabled) {
                        Text(
                            text = when (insideGeofence) {
                                true -> "داخل ${geofenceConfig.name}"
                                false -> "خارج از ${geofenceConfig.name}"
                                null -> "${geofenceConfig.name} (${geofenceConfig.radiusMeters}m)"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (insideGeofence == false) CoralRed else EmeraldGreen,
                            fontSize = 10.5.sp
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = typeFilter == null,
                    onClick = { typeFilter = null },
                    label = { Text("همه", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanPrimary,
                        selectedLabelColor = Color.White,
                        containerColor = Color(0xEB131D3B)
                    )
                )
                FilterChip(
                    selected = typeFilter == CallType.INCOMING,
                    onClick = { typeFilter = CallType.INCOMING },
                    label = { Text("ورودی", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = EmeraldGreen,
                        selectedLabelColor = Color.White,
                        containerColor = Color(0xEB131D3B)
                    )
                )
                FilterChip(
                    selected = typeFilter == CallType.OUTGOING,
                    onClick = { typeFilter = CallType.OUTGOING },
                    label = { Text("خروجی", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CyanPrimary,
                        selectedLabelColor = Color.White,
                        containerColor = Color(0xEB131D3B)
                    )
                )
                FilterChip(
                    selected = typeFilter == CallType.MISSED,
                    onClick = { typeFilter = CallType.MISSED },
                    label = { Text("بی‌پاسخ", fontSize = 11.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = CoralRed,
                        selectedLabelColor = Color.White,
                        containerColor = Color(0xEB131D3B)
                    )
                )
            }
        }

        // Floating Real Map Zoom Controls (clamped to native crisp zoom levels)
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            IconButton(
                onClick = {
                    val nextZoom = (mapView.zoomLevelDouble + 1.0).coerceAtMost(mapView.maxZoomLevel)
                    mapView.controller.animateTo(mapView.mapCenter, nextZoom, 350L)
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xEB131D3B))
                    .border(1.dp, NavyCardBorder, CircleShape)
                    .testTag("map_zoom_in")
            ) {
                Icon(imageVector = Icons.Default.Add, contentDescription = "بزرگنمایی", tint = Color.White)
            }

            IconButton(
                onClick = {
                    val nextZoom = (mapView.zoomLevelDouble - 1.0).coerceAtLeast(mapView.minZoomLevel)
                    mapView.controller.animateTo(mapView.mapCenter, nextZoom, 350L)
                },
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xEB131D3B))
                    .border(1.dp, NavyCardBorder, CircleShape)
                    .testTag("map_zoom_out")
            ) {
                Icon(imageVector = Icons.Default.Remove, contentDescription = "کوچک‌نمایی", tint = Color.White)
            }
        }

        // Bottom Selected Call or Live Peer Detail Strip
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp)
        ) {
            AnimatedVisibility(
                visible = selectedLivePeer != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                selectedLivePeer?.let { peer ->
                    val peerDist = remember(currentGps, peer) {
                        currentGps?.let { gps ->
                            val d = LocationTracker.distanceMeters(gps.latitude, gps.longitude, peer.latitude, peer.longitude)
                            val dir = LocationTracker.bearingLabelFa(
                                LocationTracker.bearingDegrees(gps.latitude, gps.longitude, peer.latitude, peer.longitude)
                            )
                            val margin = if (gps.accuracyMeters > 0f) " (±${gps.accuracyMeters.roundToInt()} متر)" else ""
                            "${LocationTracker.formatDistanceFa(d)} به سمت $dir$margin"
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xF5064E3B))
                            .border(1.dp, EmeraldGreen, RoundedCornerShape(18.dp))
                            .padding(16.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "موقعیت زنده دوطرفه: ${peer.displayName.ifBlank { peer.phoneNumber }}",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                    Text(
                                        text = peer.phoneNumber,
                                        style = TextStyle(fontSize = 12.sp, textDirection = TextDirection.Ltr),
                                        color = NeonCyan
                                    )
                                }
                                IconButton(
                                    onClick = { selectedLivePeer = null },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Close, contentDescription = "بستن", tint = Color.White)
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "نشانی: ${peer.address.ifBlank { "در حال بروزرسانی..." }}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Text(
                                text = "مختصات دقیق: ${String.format(Locale.US, "%.6f", peer.latitude)}, ${String.format(Locale.US, "%.6f", peer.longitude)}" +
                                    (peerDist?.let { " • فاصله واقعی: $it" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarning
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${peer.phoneNumber}"))
                                        context.startActivity(dialIntent)
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("تماس", fontSize = 12.sp)
                                }
                                OutlinedButton(
                                    onClick = {
                                        val geoUri = Uri.parse(
                                            "geo:${peer.latitude},${peer.longitude}?q=${peer.latitude},${peer.longitude}(${Uri.encode(peer.displayName)})"
                                        )
                                        runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, geoUri)) }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Directions, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("مسیریابی", color = EmeraldGreen, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = selectedPinCall != null,
                enter = slideInVertically(initialOffsetY = { it }),
                exit = slideOutVertically(targetOffsetY = { it })
            ) {
                selectedPinCall?.let { call ->
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xF5131D3B))
                            .border(1.dp, NeonCyan.copy(alpha = 0.5f), RoundedCornerShape(18.dp))
                            .padding(16.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    CallTypeBadge(callType = call.callType)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = call.callerName,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = Color.White
                                    )
                                }

                                IconButton(
                                    onClick = { selectedPinCall = null },
                                    modifier = Modifier.size(28.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = "بستن",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            Text(
                                text = "${call.phoneNumber} • ${call.operatorName}",
                                style = TextStyle(fontSize = 12.sp, textDirection = TextDirection.Ltr),
                                color = NeonCyan
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            val distanceFromMe = remember(currentGps, call) {
                                currentGps?.let { gps ->
                                    if (call.latitude != 0.0 || call.longitude != 0.0) {
                                        val d = LocationTracker.distanceMeters(gps.latitude, gps.longitude, call.latitude, call.longitude)
                                        val dir = LocationTracker.bearingLabelFa(
                                            LocationTracker.bearingDegrees(gps.latitude, gps.longitude, call.latitude, call.longitude)
                                        )
                                        val err = if (gps.accuracyMeters > 0f) " (±${gps.accuracyMeters.roundToInt()}m)" else ""
                                        "${LocationTracker.formatDistanceFa(d)} ($dir)$err"
                                    } else null
                                }
                            }
                            Text(
                                text = "موقعیت: ${call.locationName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "مختصات دقیق: ${String.format(Locale.US, "%.6f", call.latitude)}, ${String.format(Locale.US, "%.6f", call.longitude)}" +
                                    (distanceFromMe?.let { " • فاصله از شما: $it" } ?: ""),
                                style = MaterialTheme.typography.labelSmall,
                                color = AmberWarning
                            )

                            Spacer(modifier = Modifier.height(10.dp))

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Button(
                                    onClick = {
                                        val dialIntent = Intent(Intent.ACTION_DIAL).apply {
                                            data = Uri.parse("tel:${call.phoneNumber}")
                                        }
                                        context.startActivity(dialIntent)
                                    },
                                    modifier = Modifier.weight(1f),
                                    colors = ButtonDefaults.buttonColors(containerColor = CyanPrimary),
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(imageVector = Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("تماس", fontSize = 12.sp)
                                }

                                OutlinedButton(
                                    onClick = {
                                        val geoUri = Uri.parse(
                                            "geo:${call.latitude},${call.longitude}?q=${call.latitude},${call.longitude}(${Uri.encode(call.callerName)})"
                                        )
                                        val mapIntent = Intent(Intent.ACTION_VIEW, geoUri)
                                        runCatching { context.startActivity(mapIntent) }
                                    },
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(10.dp),
                                    border = ButtonDefaults.outlinedButtonBorder.copy(
                                        brush = androidx.compose.ui.graphics.SolidColor(EmeraldGreen)
                                    )
                                ) {
                                    Icon(imageVector = Icons.Default.Directions, contentDescription = null, tint = EmeraldGreen, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("مسیریابی", color = EmeraldGreen, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            if (livePeerBeacons.isNotEmpty() || displayedCalls.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(livePeerBeacons.size) { idx ->
                        val peer = livePeerBeacons[idx]
                        val isPeerSelected = selectedLivePeer?.phoneNumber == peer.phoneNumber
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isPeerSelected) EmeraldGreen else Color(0xEB064E3B))
                                .border(1.dp, EmeraldGreen, RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedLivePeer = peer
                                    selectedPinCall = null
                                    viewModel.startLivePeerTracking(peer.phoneNumber)
                                    mapView.controller.animateTo(GeoPoint(peer.latitude, peer.longitude), 15.0, 650L)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "زنده: ${peer.displayName.ifBlank { peer.phoneNumber }}",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    items(displayedCalls.size) { index ->
                        val call = displayedCalls[index]
                        val isSelected = selectedPinCall?.id == call.id && selectedPinCall?.timestamp == call.timestamp
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isSelected) NeonCyan else Color(0xEB1E293B))
                                .border(1.dp, if (isSelected) NeonCyan else NavyCardBorder, RoundedCornerShape(10.dp))
                                .clickable {
                                    selectedPinCall = call
                                    selectedLivePeer = null
                                    viewModel.startLivePeerTracking(call.phoneNumber)
                                    mapView.controller.animateTo(GeoPoint(call.latitude, call.longitude), 14.5, 650L)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        ) {
                            Text(
                                text = "${call.province} (${call.callerName.take(12)})",
                                color = if (isSelected) Color(0xFF00363D) else Color.White,
                                fontSize = 11.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GeofenceSetupDialog(
    initialConfig: GeofenceConfig,
    targetLat: Double,
    targetLng: Double,
    onDismiss: () -> Unit,
    onSave: (name: String, lat: Double, lng: Double, radiusMeters: Int) -> Unit,
    onClear: () -> Unit
) {
    var name by remember { mutableStateOf(initialConfig.name) }
    var radius by remember { mutableIntStateOf(initialConfig.radiusMeters) }
    val radii = listOf(200, 500, 1000, 3000)

    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            Button(
                onClick = { onSave(name, targetLat, targetLng, radius) },
                colors = ButtonDefaults.buttonColors(containerColor = EmeraldGreen)
            ) {
                Text("فعال‌سازی محدوده امن", color = Color.White)
            }
        },
        dismissButton = {
            Row {
                if (initialConfig.enabled) {
                    TextButton(onClick = onClear) {
                        Text("حذف محدوده", color = CoralRed)
                    }
                }
                TextButton(onClick = onDismiss) { Text("بستن") }
            }
        },
        title = { Text("تنظیم محدوده جغرافیایی (Geofence)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "با ورود یا خروج از این دایره روی نقشه، اعلان فوری دریافت می‌کنید.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام محدوده (مثلاً دفتر مرکزی / پارکینگ)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "شعاع دایره: $radius متر",
                    style = MaterialTheme.typography.labelMedium,
                    color = NeonCyan
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    radii.forEach { r ->
                        FilterChip(
                            selected = radius == r,
                            onClick = { radius = r },
                            label = { Text(if (r >= 1000) "${r / 1000} km" else "${r}m", fontSize = 11.sp) }
                        )
                    }
                }
                Text(
                    text = "مرکز انتخابی: ${String.format("%.4f", targetLat)}, ${String.format("%.4f", targetLng)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberWarning
                )
            }
        },
        containerColor = NavyCard
    )
}
