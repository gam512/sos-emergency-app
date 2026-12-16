package com.example.sossafe.location

import android.content.Context
import androidx.activity.result.IntentSenderRequest
import com.google.android.gms.common.api.ResolvableApiException
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.LocationSettingsRequest
import kotlinx.coroutines.tasks.await

sealed interface LocationSettingsCheckResult {
    data object Enabled : LocationSettingsCheckResult
    data class Resolvable(val intentSenderRequest: IntentSenderRequest) : LocationSettingsCheckResult
    data class Unavailable(val message: String) : LocationSettingsCheckResult
}

/**
 * Kiểm tra trạng thái GPS/Location Settings của thiết bị bằng [SettingsClient]
 * và tạo [IntentSenderRequest] để bật GPS trực tiếp bằng hộp thoại hệ thống.
 */
class LocationSettingsHelper(
    private val context: Context,
) {
    suspend fun checkLocationSettings(): LocationSettingsCheckResult {
        val request = LocationTracker.buildLocationRequest()
        val settingsRequest = LocationSettingsRequest.Builder()
            .addLocationRequest(request)
            .setAlwaysShow(true)
            .build()

        val client = LocationServices.getSettingsClient(context.applicationContext)
        return try {
            client.checkLocationSettings(settingsRequest).await()
            LocationSettingsCheckResult.Enabled
        } catch (resolvable: ResolvableApiException) {
            LocationSettingsCheckResult.Resolvable(
                IntentSenderRequest.Builder(resolvable.resolution).build(),
            )
        } catch (e: Exception) {
            LocationSettingsCheckResult.Unavailable(
                "Không thể kiểm tra cài đặt GPS. Hãy bật Vị trí trong Cài đặt thiết bị.",
            )
        }
    }
}
