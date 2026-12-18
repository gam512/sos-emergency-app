package com.example.sossafe.location

import android.annotation.SuppressLint
import android.content.Context
import android.location.Location
import android.location.LocationManager
import android.os.Looper
import com.example.sossafe.core.contract.LocationPermissionLevel
import com.example.sossafe.core.contract.PermissionGate
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.android.gms.tasks.CancellationTokenSource
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.tasks.await
import kotlin.coroutines.resume

/**
 * Ảnh chụp vị trí đã chuẩn hóa dùng chung giữa Service, ViewModel và Maps Compose.
 */
data class TrackedLocation(
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Float,
    val speedMps: Float? = null,
    val bearingDegrees: Float? = null,
    val recordedAtEpochMs: Long = System.currentTimeMillis(),
    val isApproximate: Boolean = false,
)

/**
 * Bọc [FusedLocationProviderClient] thành API coroutine + [Flow] (`callbackFlow`).
 * Luôn kiểm tra quyền qua [PermissionGate] trước khi gọi hệ thống và gỡ callback trong `awaitClose`.
 */
class LocationTracker(
    private val context: Context,
    private val permissionGate: PermissionGate,
    private val fusedClient: FusedLocationProviderClient =
        LocationServices.getFusedLocationProviderClient(context.applicationContext),
) {
    /**
     * Lấy vị trí hiện tại một lần (ưu tiên [Priority.PRIORITY_HIGH_ACCURACY] khi có quyền chính xác,
     * tự hạ sang [Priority.PRIORITY_BALANCED_POWER_ACCURACY] khi người dùng chỉ cấp vị trí gần đúng).
     */
    @SuppressLint("MissingPermission")
    suspend fun getCurrentLocation(): Result<TrackedLocation?> {
        val level = permissionGate.locationPermissionLevel()
        if (level == LocationPermissionLevel.NONE) {
            return Result.failure(SecurityException("Chưa có quyền truy cập vị trí."))
        }
        val priority = if (level == LocationPermissionLevel.PRECISE) {
            Priority.PRIORITY_HIGH_ACCURACY
        } else {
            Priority.PRIORITY_BALANCED_POWER_ACCURACY
        }

        return runCatching {
            val fresh = getCurrentLocationSingle(priority)
            val chosen = fresh ?: fusedClient.lastLocation.await()
            chosen?.toTrackedLocation(isApproximate = level == LocationPermissionLevel.APPROXIMATE_ONLY)
        }
    }

    /**
     * Luồng cập nhật vị trí liên tục dùng trong phiên SOS (interval mặc định 6s, minUpdateDistance 5m).
     * Khi coroutine bị hủy hoặc gọi dừng, `awaitClose` tự động gọi `removeLocationUpdates`.
     */
    @SuppressLint("MissingPermission")
    fun observeLocationUpdates(
        intervalMs: Long = DEFAULT_INTERVAL_MS,
        minUpdateIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
        minUpdateDistanceMeters: Float = DEFAULT_MIN_DISTANCE_METERS,
    ): Flow<TrackedLocation> = callbackFlow {
        val level = permissionGate.locationPermissionLevel()
        if (level == LocationPermissionLevel.NONE) {
            close(SecurityException("Chưa được cấp quyền vị trí."))
            return@callbackFlow
        }

        val request = buildLocationRequest(
            level = level,
            intervalMs = intervalMs,
            minUpdateIntervalMs = minUpdateIntervalMs,
            minUpdateDistanceMeters = minUpdateDistanceMeters,
        )

        val callback = object : LocationCallback() {
            override fun onLocationResult(result: LocationResult) {
                val currentLevel = permissionGate.locationPermissionLevel()
                if (currentLevel == LocationPermissionLevel.NONE) {
                    close(SecurityException("Quyền vị trí đã bị thu hồi giữa chừng."))
                    return
                }
                val location = result.lastLocation ?: return
                trySend(
                    location.toTrackedLocation(
                        isApproximate = currentLevel == LocationPermissionLevel.APPROXIMATE_ONLY,
                    ),
                )
            }
        }

        try {
            fusedClient.requestLocationUpdates(request, callback, Looper.getMainLooper())
                .addOnFailureListener { error -> close(error) }
        } catch (se: SecurityException) {
            close(se)
            return@callbackFlow
        }

        awaitClose {
            fusedClient.removeLocationUpdates(callback)
        }
    }

    fun isLocationEnabled(): Boolean {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return false
        return runCatching {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) ||
                lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    private suspend fun getCurrentLocationSingle(priority: Int): Location? =
        suspendCancellableCoroutine { cont ->
            val tokenSource = CancellationTokenSource()
            cont.invokeOnCancellation { tokenSource.cancel() }

            fusedClient.getCurrentLocation(priority, tokenSource.token)
                .addOnSuccessListener { location ->
                    if (cont.isActive) cont.resume(location)
                }
                .addOnFailureListener {
                    if (cont.isActive) cont.resume(null)
                }
        }

    companion object {
        const val DEFAULT_INTERVAL_MS = 6_000L
        const val DEFAULT_MIN_INTERVAL_MS = 5_000L
        const val DEFAULT_MIN_DISTANCE_METERS = 5f

        fun buildLocationRequest(
            level: LocationPermissionLevel = LocationPermissionLevel.PRECISE,
            intervalMs: Long = DEFAULT_INTERVAL_MS,
            minUpdateIntervalMs: Long = DEFAULT_MIN_INTERVAL_MS,
            minUpdateDistanceMeters: Float = DEFAULT_MIN_DISTANCE_METERS,
        ): LocationRequest {
            val priority = if (level == LocationPermissionLevel.PRECISE) {
                Priority.PRIORITY_HIGH_ACCURACY
            } else {
                Priority.PRIORITY_BALANCED_POWER_ACCURACY
            }
            return LocationRequest.Builder(priority, intervalMs)
                .setMinUpdateIntervalMillis(minUpdateIntervalMs)
                .setMinUpdateDistanceMeters(minUpdateDistanceMeters)
                .setWaitForAccurateLocation(false)
                .build()
        }
    }
}

private fun Location.toTrackedLocation(isApproximate: Boolean): TrackedLocation = TrackedLocation(
    latitude = latitude,
    longitude = longitude,
    accuracyMeters = accuracy,
    speedMps = if (hasSpeed()) speed else null,
    bearingDegrees = if (hasBearing()) bearing else null,
    recordedAtEpochMs = if (time > 0L) time else System.currentTimeMillis(),
    isApproximate = isApproximate,
)
