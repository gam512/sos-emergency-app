package com.example.sossafe.location

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.Address
import android.location.Geocoder
import android.os.BatteryManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import kotlin.coroutines.resume

/**
 * Tiện ích đọc mức pin thật từ [BatteryManager] và dịch ngược địa chỉ qua [Geocoder]
 * an toàn (xử lý offline/lỗi, không ghi log tọa độ thô).
 */
object DeviceTelemetry {

    fun readBatteryPercent(context: Context): Int? {
        val manager = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
        val direct = manager?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        if (direct != null && direct in 0..100) {
            return direct
        }
        val sticky = runCatching {
            context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        }.getOrNull() ?: return null
        val level = sticky.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = sticky.getIntExtra(BatteryManager.EXTRA_SCALE, -1)
        if (level < 0 || scale <= 0) return null
        return ((level * 100f) / scale).toInt().coerceIn(0, 100)
    }

    suspend fun reverseGeocode(
        context: Context,
        latitude: Double,
        longitude: Double,
    ): String? {
        if (!Geocoder.isPresent()) return null
        val geocoder = Geocoder(context.applicationContext, Locale.getDefault())
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                reverseGeocodeApi33(geocoder, latitude, longitude)
            } else {
                withContext(Dispatchers.IO) {
                    @Suppress("DEPRECATION")
                    val list = geocoder.getFromLocation(latitude, longitude, 1)
                    list?.firstOrNull()?.formatShortAddress()
                }
            }
        }.getOrNull()
    }

    private suspend fun reverseGeocodeApi33(
        geocoder: Geocoder,
        latitude: Double,
        longitude: Double,
    ): String? = suspendCancellableCoroutine { cont ->
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            cont.resume(null)
            return@suspendCancellableCoroutine
        }
        geocoder.getFromLocation(
            latitude,
            longitude,
            1,
            object : Geocoder.GeocodeListener {
                override fun onGeocode(addresses: MutableList<Address>) {
                    if (cont.isActive) {
                        cont.resume(addresses.firstOrNull()?.formatShortAddress())
                    }
                }

                override fun onError(errorMessage: String?) {
                    if (cont.isActive) cont.resume(null)
                }
            },
        )
    }

    private fun Address.formatShortAddress(): String? {
        val full = getAddressLine(0)?.takeIf { it.isNotBlank() }
        if (full != null) return full
        val parts = listOfNotNull(
            thoroughfare,
            subAdminArea,
            adminArea,
        ).filter { it.isNotBlank() }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
    }
}
