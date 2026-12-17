package com.example.sossafe.core.contract

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

/**
 * Mức độ quyền vị trí hiện tại của ứng dụng (phân biệt rõ vị trí chính xác vs chỉ gần đúng từ Android 12+).
 */
enum class LocationPermissionLevel {
    NONE,
    APPROXIMATE_ONLY,
    PRECISE,
}

/**
 * Kết quả xác thực PIN hủy SOS (logic băm & lưu PIN trong Android Keystore thuộc phần của Chí Hải).
 */
sealed interface PinVerifyResult {
    data object Verified : PinVerifyResult
    data object Duress : PinVerifyResult
    data object Invalid : PinVerifyResult
    data object NotConfigured : PinVerifyResult
    data class LockedOut(val remainingSeconds: Int) : PinVerifyResult
}

/**
 * Hợp đồng kiểm tra quyền runtime và xác thực PIN giữa phần của Thanh Hải và Chí Hải.
 *
 * - **Ranh giới trách nhiệm**:
 *   + **Chí Hải**: Màn hình onboarding `PermissionScreen`, cảm biến lắc/nguồn, ghi âm có đồng ý,
 *     và xác thực PIN thật (Keystore / PIN ép buộc).
 *   + **Thanh Hải**: Chỉ kiểm tra quyền ngay thời điểm kích hoạt SOS / GPS / FGS / SMS / FCM
 *     thông qua interface này để xử lý fallback (gần đúng, từ chối vĩnh viễn → Settings, gửi SMS via Intent).
 * - **Thread-safety**: Các hàm kiểm tra quyền không chặn main thread; [verifyCancelPin] là `suspend`
 *   để Chí Hải có thể thực hiện băm mật mã trên `Dispatchers.Default`.
 */
interface PermissionGate {
    fun locationPermissionLevel(): LocationPermissionLevel
    fun hasBackgroundLocationPermission(): Boolean
    fun hasNotificationPermission(): Boolean
    fun hasSendSmsPermission(): Boolean
    fun hasRecordAudioPermission(): Boolean = false
    suspend fun verifyCancelPin(inputPin: String): PinVerifyResult
}

/**
 * Bản cài đặt dùng Android [ContextCompat.checkSelfPermission] cho quyền runtime
 * và ủy quyền kiểm tra PIN (tạm mặc định trả [PinVerifyResult.NotConfigured] nếu Chí Hải chưa nối).
 */
class AndroidPermissionGate(
    private val context: Context,
    private val pinVerifier: suspend (String) -> PinVerifyResult = { PinVerifyResult.NotConfigured },
) : PermissionGate {

    override fun locationPermissionLevel(): LocationPermissionLevel {
        val hasFine = isGranted(Manifest.permission.ACCESS_FINE_LOCATION)
        val hasCoarse = isGranted(Manifest.permission.ACCESS_COARSE_LOCATION)
        return when {
            hasFine -> LocationPermissionLevel.PRECISE
            hasCoarse -> LocationPermissionLevel.APPROXIMATE_ONLY
            else -> LocationPermissionLevel.NONE
        }
    }

    override fun hasBackgroundLocationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            isGranted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
        } else {
            locationPermissionLevel() != LocationPermissionLevel.NONE
        }
    }

    override fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            isGranted(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            true
        }
    }

    override fun hasSendSmsPermission(): Boolean = isGranted(Manifest.permission.SEND_SMS)

    override fun hasRecordAudioPermission(): Boolean = isGranted(Manifest.permission.RECORD_AUDIO)

    override suspend fun verifyCancelPin(inputPin: String): PinVerifyResult = pinVerifier(inputPin)

    private fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
}

/**
 * Bản Fake hoàn toàn in-memory phục vụ unit test không cần Android Context.
 */
class FakePermissionGate(
    var locationLevel: LocationPermissionLevel = LocationPermissionLevel.PRECISE,
    var backgroundLocationGranted: Boolean = false,
    var notificationGranted: Boolean = true,
    var sendSmsGranted: Boolean = true,
    var recordAudioGranted: Boolean = false,
    var pinResult: PinVerifyResult = PinVerifyResult.Verified,
) : PermissionGate {
    override fun locationPermissionLevel(): LocationPermissionLevel = locationLevel
    override fun hasBackgroundLocationPermission(): Boolean = backgroundLocationGranted
    override fun hasNotificationPermission(): Boolean = notificationGranted
    override fun hasSendSmsPermission(): Boolean = sendSmsGranted
    override fun hasRecordAudioPermission(): Boolean = recordAudioGranted
    override suspend fun verifyCancelPin(inputPin: String): PinVerifyResult = pinResult
}
