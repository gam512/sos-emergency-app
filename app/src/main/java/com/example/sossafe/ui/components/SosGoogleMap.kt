package com.example.sossafe.ui.components

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.sossafe.location.TrackedLocation
import com.example.sossafe.ui.theme.SosColors
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlin.math.roundToInt

private const val PLACEHOLDER_API_KEY = "DEFAULT_EMPTY_MAPS_KEY"
private val DEFAULT_VN_CENTER = LatLng(10.7756587, 106.7004238)

/**
 * Bản đồ Google Maps Compose tích hợp:
 * - Marker vị trí hiện tại
 * - Camera tự bám theo vị trí khi [followUser] = true
 * - [Circle] hiển thị bán kính sai số GPS
 * - [Polyline] tùy chọn vẽ lộ trình di chuyển trong phiên SOS
 * - Tự động fallback về [MapPlaceholder] nếu chưa cấu hình `MAPS_API_KEY` thật hoặc thiết bị thiếu Play Services.
 */
@Composable
fun SosGoogleMap(
    currentLocation: TrackedLocation?,
    modifier: Modifier = Modifier,
    trail: List<TrackedLocation> = emptyList(),
    markerTitle: String = "Vị trí hiện tại",
    markerLabel: String? = null,
    followUser: Boolean = true,
    showTrail: Boolean = true,
    isMyLocationLayerEnabled: Boolean = false,
) {
    val context = LocalContext.current
    val canRenderRealMap = remember(context) { isGoogleMapsReady(context) }

    if (!canRenderRealMap) {
        Box(modifier = modifier) {
            MapPlaceholder(
                modifier = Modifier.fillMaxSize(),
                showPath = showTrail,
                markerLabel = markerLabel,
            )
            StatusChip(
                text = "Bản đồ mẫu · Chưa có Maps API key",
                fg = SosColors.Orange,
                bg = SosColors.OrangeSoft,
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp),
            )
        }
        return
    }

    val targetLatLng = currentLocation?.let { LatLng(it.latitude, it.longitude) } ?: DEFAULT_VN_CENTER
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(targetLatLng, 16f)
    }

    LaunchedEffect(currentLocation?.latitude, currentLocation?.longitude, followUser) {
        val loc = currentLocation ?: return@LaunchedEffect
        if (followUser) {
            cameraPositionState.animate(
                update = CameraUpdateFactory.newLatLngZoom(LatLng(loc.latitude, loc.longitude), 16.5f),
                durationMs = 600,
            )
        }
    }

    val markerState = rememberUpdatedMarkerState(position = targetLatLng)
    val snippet = currentLocation?.let {
        "Độ chính xác ±${it.accuracyMeters.roundToInt()} m"
    } ?: "Đang chờ tín hiệu GPS…"

    GoogleMap(
        modifier = modifier,
        cameraPositionState = cameraPositionState,
        properties = MapProperties(
            isMyLocationEnabled = isMyLocationLayerEnabled,
        ),
        uiSettings = MapUiSettings(
            myLocationButtonEnabled = isMyLocationLayerEnabled,
            zoomControlsEnabled = false,
            compassEnabled = true,
        ),
    ) {
        if (currentLocation != null) {
            Circle(
                center = targetLatLng,
                radius = currentLocation.accuracyMeters.toDouble().coerceIn(5.0, 2000.0),
                fillColor = Color(0x331A4BD6),
                strokeColor = SosColors.Blue,
                strokeWidth = 2f,
            )
            Marker(
                state = markerState,
                title = markerTitle,
                snippet = snippet,
            )
        }

        if (showTrail && trail.size >= 2) {
            Polyline(
                points = trail.map { LatLng(it.latitude, it.longitude) },
                color = SosColors.Red,
                width = 9f,
            )
        }
    }
}

internal fun isGoogleMapsReady(context: Context): Boolean {
    val playServicesOk = GoogleApiAvailability.getInstance()
        .isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS
    if (!playServicesOk) return false

    val apiKey = readManifestMapsApiKey(context)?.trim().orEmpty()
    return apiKey.isNotEmpty() && apiKey != PLACEHOLDER_API_KEY && !apiKey.startsWith("\${")
}

private fun readManifestMapsApiKey(context: Context): String? = runCatching {
    val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.ApplicationInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
        )
    } else {
        @Suppress("DEPRECATION")
        context.packageManager.getApplicationInfo(
            context.packageName,
            PackageManager.GET_META_DATA,
        )
    }
    appInfo.metaData?.getString("com.google.android.geo.API_KEY")
}.getOrNull()
