package com.example.sossafe.ui.components

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import com.example.sossafe.core.contract.LocationPermissionLevel
import com.example.sossafe.location.LocationSettingsCheckResult
import com.example.sossafe.location.LocationSettingsHelper
import com.example.sossafe.ui.theme.SosColors
import kotlinx.coroutines.launch

/**
 * Hộp thoại xin đồng ý rõ ràng trước khi thu thập và chia sẻ vị trí liên tục.
 * Ghi nhận thời điểm đồng ý (consentAtIso) và luôn cho phép người dùng từ chối hoặc dừng bất kỳ lúc nào.
 */
@Composable
fun LocationConsentDialog(
    onConsent: () -> Unit,
    onDecline: () -> Unit,
    declineLabel: String = "Không chia sẻ vị trí",
) {
    AlertDialog(
        onDismissRequest = onDecline,
        title = {
            Text(
                "Đồng ý chia sẻ vị trí trực tiếp",
                color = SosColors.Ink,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "• Vị trí GPS chỉ được thu thập và gửi cho người nhận trong phiên SOS khi bạn đồng ý.",
                    color = SosColors.Ink,
                    fontSize = 15.sp,
                )
                Text(
                    "• Khi đang chia sẻ, thông báo cố định sẽ luôn hiển thị trên thanh trạng thái.",
                    color = SosColors.Ink,
                    fontSize = 15.sp,
                )
                Text(
                    "• Bạn có thể dừng chia sẻ bất kỳ lúc nào trong ứng dụng hoặc bấm “Dừng chia sẻ” trên thông báo; ngay khi dừng, ứng dụng ngừng lấy và ngừng gửi vị trí.",
                    color = SosColors.Muted,
                    fontSize = 14.sp,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onConsent) {
                Text("Đồng ý chia sẻ", color = SosColors.Navy, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDecline) {
                Text(declineLabel, color = SosColors.Muted)
            }
        },
    )
}

/**
 * Thanh cảnh báo & xử lý quyền vị trí (chưa cấp / chỉ gần đúng / từ chối vĩnh viễn → Cài đặt)
 * và trạng thái GPS đang tắt (qua [LocationSettingsHelper] / SettingsClient).
 * Phối hợp với ranh giới của Chí Hải: chỉ kiểm tra/xin quyền ngay lúc dùng GPS/SOS.
 */
@Composable
fun LocationAccessBanner(
    permissionLevel: LocationPermissionLevel,
    isGpsEnabled: Boolean,
    settingsHelper: LocationSettingsHelper,
    onPermissionOrGpsUpdated: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()

    var hasAskedPermissionOnce by remember { mutableStateOf(false) }
    var permanentlyDenied by remember { mutableStateOf(false) }
    var gpsCheckError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { result ->
        hasAskedPermissionOnce = true
        val fineGranted = result[Manifest.permission.ACCESS_FINE_LOCATION] == true
        val coarseGranted = result[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (!fineGranted && !coarseGranted && activity != null) {
            val canShowFine = ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.ACCESS_FINE_LOCATION,
            )
            val canShowCoarse = ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.ACCESS_COARSE_LOCATION,
            )
            permanentlyDenied = !canShowFine && !canShowCoarse
        } else {
            permanentlyDenied = false
        }
        onPermissionOrGpsUpdated()
    }

    val gpsResolutionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult(),
    ) {
        onPermissionOrGpsUpdated()
    }

    fun requestPermissions() {
        val toRequest = buildList {
            add(Manifest.permission.ACCESS_FINE_LOCATION)
            add(Manifest.permission.ACCESS_COARSE_LOCATION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
        permissionLauncher.launch(toRequest.toTypedArray())
    }

    fun requestEnableGps() {
        scope.launch {
            gpsCheckError = null
            when (val res = settingsHelper.checkLocationSettings()) {
                is LocationSettingsCheckResult.Enabled -> onPermissionOrGpsUpdated()
                is LocationSettingsCheckResult.Resolvable -> {
                    gpsResolutionLauncher.launch(res.intentSenderRequest)
                }
                is LocationSettingsCheckResult.Unavailable -> {
                    gpsCheckError = res.message
                }
            }
        }
    }

    val showPermissionWarning = permissionLevel != LocationPermissionLevel.PRECISE
    val showGpsWarning = !isGpsEnabled && permissionLevel != LocationPermissionLevel.NONE

    if (!showPermissionWarning && !showGpsWarning && gpsCheckError == null) return

    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(SosColors.OrangeSoft)
            .border(1.dp, SosColors.Orange.copy(alpha = 0.35f), shape)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (permissionLevel == LocationPermissionLevel.NONE) {
            Text(
                text = if (permanentlyDenied) {
                    "Quyền vị trí đang bị từ chối vĩnh viễn. Hãy mở Cài đặt ứng dụng để cấp quyền Vị trí."
                } else {
                    "Chưa cấp quyền vị trí. SOS Safe cần quyền vị trí để định vị và gửi tọa độ khi khẩn cấp."
                },
                color = SosColors.Orange,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (permanentlyDenied) {
                    OutlineButton(
                        text = "Mở Cài đặt",
                        onClick = { context.openAppDetailsSettings() },
                        borderColor = SosColors.Orange,
                        textColor = SosColors.Orange,
                        height = 42.dp,
                    )
                } else {
                    OutlineButton(
                        text = "Cấp quyền vị trí",
                        onClick = { requestPermissions() },
                        borderColor = SosColors.Orange,
                        textColor = SosColors.Orange,
                        height = 42.dp,
                    )
                }
            }
        } else if (permissionLevel == LocationPermissionLevel.APPROXIMATE_ONLY) {
            Text(
                "Bạn mới cấp Vị trí gần đúng. Bật Vị trí chính xác để người thân định vị chuẩn hơn trong tình huống SOS.",
                color = SosColors.Orange,
                fontSize = 14.sp,
                fontWeight = FontWeight.Medium,
            )
            OutlineButton(
                text = if (hasAskedPermissionOnce) "Mở Cài đặt bật chính xác" else "Nâng lên Vị trí chính xác",
                onClick = {
                    if (hasAskedPermissionOnce) {
                        context.openAppDetailsSettings()
                    } else {
                        requestPermissions()
                    }
                },
                borderColor = SosColors.Orange,
                textColor = SosColors.Orange,
                height = 42.dp,
            )
        }

        if (showGpsWarning) {
            Text(
                "GPS đang tắt. Bật Dịch vụ vị trí để cập nhật tọa độ chính xác.",
                color = SosColors.RedText,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
            OutlineButton(
                text = "Bật GPS ngay",
                onClick = { requestEnableGps() },
                borderColor = SosColors.RedText,
                textColor = SosColors.RedText,
                height = 42.dp,
            )
        }

        if (gpsCheckError != null) {
            Text(gpsCheckError ?: "", color = SosColors.RedText, fontSize = 13.sp)
        }
    }
}

fun Context.openAppDetailsSettings() {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null),
    ).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { startActivity(intent) }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

fun formatRelativeTimeVi(epochMs: Long?, nowMs: Long = System.currentTimeMillis()): String {
    if (epochMs == null) return "Chưa có"
    val diffSec = ((nowMs - epochMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 10 -> "Vừa xong"
        diffSec < 60 -> "${diffSec}s trước"
        diffSec < 3600 -> "${diffSec / 60} phút trước"
        else -> "${diffSec / 3600} giờ trước"
    }
}
