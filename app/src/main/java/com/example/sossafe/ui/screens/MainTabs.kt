package com.example.sossafe.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.outlined.BatteryFull
import androidx.compose.material.icons.outlined.GpsFixed
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.outlined.Sms
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import com.example.sossafe.AppState
import com.example.sossafe.MockData
import com.example.sossafe.audio.AudioEvidenceUiState
import com.example.sossafe.core.contract.LocationPermissionLevel
import com.example.sossafe.location.LiveLocationUiState
import com.example.sossafe.location.LocationSettingsHelper
import com.example.sossafe.security.PinConfigState
import com.example.sossafe.security.ProtectionScoreBreakdown
import com.example.sossafe.security.ProtectionSettings
import com.example.sossafe.security.ShakeSensitivity
import com.example.sossafe.sensor.ProtectionRuntimeState
import com.example.sossafe.ui.components.Avatar
import com.example.sossafe.ui.components.GradientScreen
import com.example.sossafe.ui.components.LocationAccessBanner
import com.example.sossafe.ui.components.LocationConsentDialog
import com.example.sossafe.ui.components.OutlineButton
import com.example.sossafe.ui.components.PrimaryButton
import com.example.sossafe.ui.components.ScreenTitle
import com.example.sossafe.ui.components.SectionLabel
import com.example.sossafe.ui.components.SettingRow
import com.example.sossafe.ui.components.SettingsGroup
import com.example.sossafe.ui.components.SosCard
import com.example.sossafe.ui.components.SosGoogleMap
import com.example.sossafe.ui.components.SosSwitch
import com.example.sossafe.ui.components.StatusChip
import com.example.sossafe.ui.components.VSpace
import com.example.sossafe.ui.components.formatRelativeTimeVi
import com.example.sossafe.ui.components.maskPhone
import com.example.sossafe.ui.components.openAppDetailsSettings
import com.example.sossafe.ui.components.safeDial
import com.example.sossafe.ui.components.sosFieldColors
import com.example.sossafe.ui.theme.SosBrushes
import com.example.sossafe.ui.theme.SosColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import com.example.sossafe.data.remote.UserProfileDto
import com.example.sossafe.Contact
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

// =====================================================================
// CỬ CHỈ
// =====================================================================

@Composable
fun GesturesScreen(
    app: AppState,
    onTest: () -> Unit,
    protectionSettings: ProtectionSettings = ProtectionSettings(),
    runtimeState: ProtectionRuntimeState = ProtectionRuntimeState(),
    onUpdateSettings: ((ProtectionSettings) -> ProtectionSettings) -> Unit = {},
) {
    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        // Dù được cấp hay không, cập nhật cấu hình bảo vệ nền an toàn
        onUpdateSettings { it.copy(alwaysOnProtectionEnabled = true) }
    }

    GradientScreen {
        VSpace(24)
        ScreenTitle("CỬ CHỈ", "Cách kích hoạt SOS", "Chọn thao tác phù hợp và chống kích hoạt nhầm")
        VSpace(16)

        // Trạng thái dịch vụ bảo vệ nền (cảm biến lắc & nút SOS thông báo)
        SosCard(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f).padding(end = 10.dp)) {
                    Text("Bảo vệ cử chỉ ở chế độ nền", color = SosColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (runtimeState.isServiceRunning) {
                            "Đang trực · Lắc 3 lần & nút SOS nhanh trên thông báo"
                        } else {
                            "Bật để dùng lắc 3 lần khi tắt/khóa màn hình"
                        },
                        color = SosColors.Muted,
                        fontSize = 13.sp,
                    )
                }
                SosSwitch(protectionSettings.alwaysOnProtectionEnabled) { enable ->
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onUpdateSettings { it.copy(alwaysOnProtectionEnabled = enable) }
                    }
                }
            }
            if (runtimeState.isServiceRunning && runtimeState.recentShakeCount > 0) {
                VSpace(8)
                StatusChip(
                    text = "Phát hiện lắc: ${runtimeState.recentShakeCount}/3 lần",
                    fg = SosColors.Orange,
                    bg = SosColors.OrangeSoft,
                )
            }
            if (!runtimeState.hasAccelerometer) {
                VSpace(8)
                Text(
                    "Thiết bị không có cảm biến gia tốc. Hãy dùng nút SOS nhanh trên thông báo.",
                    color = SosColors.Orange,
                    fontSize = 13.sp,
                )
            }
            if (runtimeState.statusNotice != null) {
                VSpace(8)
                Text(runtimeState.statusNotice, color = SosColors.Muted, fontSize = 13.sp)
            }
        }

        VSpace(14)
        SettingsGroup {
            SettingRow(Icons.Outlined.RadioButtonUnchecked, "Nhấn giữ nút SOS", "Trong ứng dụng, giữ 2 giây") {
                SosSwitch(protectionSettings.holdSosEnabled) { enabled ->
                    onUpdateSettings { it.copy(holdSosEnabled = enabled) }
                }
            }
            SettingRow(
                Icons.Filled.SwapHoriz,
                "Lắc điện thoại 3 lần",
                "Lọc trọng lực & chống kích hoạt nhầm",
            ) {
                SosSwitch(protectionSettings.shakeToSosEnabled) { enabled ->
                    onUpdateSettings { it.copy(shakeToSosEnabled = enabled) }
                }
            }
            SettingRow(
                Icons.Filled.NotificationsActive,
                "Nút SOS nhanh trên thông báo",
                "Thay thế ổn định cho nút nguồn trên mọi máy",
            ) {
                SosSwitch(protectionSettings.quickNotificationSosEnabled) { enabled ->
                    onUpdateSettings { it.copy(quickNotificationSosEnabled = enabled) }
                }
            }
            SettingRow(
                Icons.Filled.PowerSettingsNew,
                "Nhấn nút nguồn 5 lần (thử nghiệm)",
                "Android 12+ ưu tiên SOS hệ thống; không đảm bảo mọi máy",
                showDivider = false,
            ) {
                SosSwitch(protectionSettings.powerButtonBestEffortEnabled) { enabled ->
                    onUpdateSettings { it.copy(powerButtonBestEffortEnabled = enabled) }
                }
            }
        }

        if (protectionSettings.shakeToSosEnabled) {
            VSpace(14)
            SosCard(Modifier.fillMaxWidth()) {
                Text("Độ nhạy phát hiện lắc", color = SosColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(
                    protectionSettings.shakeSensitivity.description,
                    color = SosColors.Muted,
                    fontSize = 13.sp,
                )
                VSpace(10)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShakeSensitivity.values().forEach { level ->
                        DurationOption(
                            label = when (level) {
                                ShakeSensitivity.LOW -> "Thấp"
                                ShakeSensitivity.MEDIUM -> "Chuẩn"
                                ShakeSensitivity.HIGH -> "Nhạy"
                            },
                            selected = protectionSettings.shakeSensitivity == level,
                            modifier = Modifier.weight(1f),
                        ) {
                            onUpdateSettings { it.copy(shakeSensitivity = level) }
                        }
                    }
                }
            }
        }

        VSpace(16)
        SosCard(Modifier.fillMaxWidth()) {
            Text("Đếm ngược trước khi gửi", color = SosColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
            VSpace(12)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                listOf(3, 5, 10).forEach { seconds ->
                    DurationOption(
                        label = "$seconds giây",
                        selected = protectionSettings.countdownSeconds == seconds,
                        modifier = Modifier.weight(1f),
                    ) {
                        app.countdownSeconds = seconds
                        onUpdateSettings { it.copy(countdownSeconds = seconds) }
                    }
                }
            }
        }

        VSpace(16)
        OutlineButton("Thử nghiệm kích hoạt (không gửi thật)", onTest)
        VSpace(24)
    }
}

@Composable
private fun DurationOption(label: String, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .height(52.dp)
            .clip(shape)
            .background(if (selected) SosColors.RedSoft else Color.White)
            .border(1.dp, if (selected) SosColors.Red else SosColors.Border, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = SosColors.Ink, fontSize = 16.sp)
    }
}

// =====================================================================
// BẢN ĐỒ
// =====================================================================

@Composable
fun MapScreen(
    app: AppState,
    liveLocation: LiveLocationUiState = LiveLocationUiState(),
    locationSettingsHelper: LocationSettingsHelper? = null,
    onRefreshLocation: suspend () -> Unit = {},
    onToggleSharing: (enable: Boolean, consentJustGranted: Boolean) -> Unit = { _, _ -> },
    onPreviewAsRelative: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsHelper = remember(context, locationSettingsHelper) {
        locationSettingsHelper ?: LocationSettingsHelper(context)
    }
    var showConsentDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        onRefreshLocation()
    }

    val accuracyChipText = when {
        liveLocation.currentLocation != null -> {
            val prefix = if (liveLocation.currentLocation.isApproximate) "Gần đúng ±" else "GPS ±"
            "$prefix${liveLocation.currentLocation.accuracyMeters.roundToInt()} m"
        }
        liveLocation.permissionLevel == LocationPermissionLevel.NONE -> "Chưa cấp quyền"
        !liveLocation.isGpsEnabled -> "GPS đang tắt"
        else -> "Đang định vị…"
    }

    val accuracyChipColor = when {
        liveLocation.currentLocation != null && !liveLocation.currentLocation.isApproximate ->
            SosColors.Green to SosColors.GreenSoft
        else -> SosColors.Orange to SosColors.OrangeSoft
    }

    GradientScreen {
        VSpace(24)
        ScreenTitle("AN TOÀN VỊ TRÍ", "Theo dõi trực tiếp")
        VSpace(16)

        Box(Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(28.dp))) {
            SosGoogleMap(
                currentLocation = liveLocation.currentLocation,
                trail = liveLocation.trail,
                markerTitle = MockData.USER_NAME,
                markerLabel = MockData.USER_NAME.first().toString(),
                followUser = true,
                showTrail = true,
                isMyLocationLayerEnabled = liveLocation.permissionLevel != LocationPermissionLevel.NONE,
                modifier = Modifier.fillMaxSize(),
            )
            StatusChip(
                text = accuracyChipText,
                fg = accuracyChipColor.first,
                bg = accuracyChipColor.second,
                modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
            )
        }

        VSpace(12)
        LocationAccessBanner(
            permissionLevel = liveLocation.permissionLevel,
            isGpsEnabled = liveLocation.isGpsEnabled,
            settingsHelper = settingsHelper,
            onPermissionOrGpsUpdated = {
                scope.launch { onRefreshLocation() }
            },
        )

        if (liveLocation.statusNotice != null) {
            VSpace(8)
            Text(liveLocation.statusNotice, color = SosColors.Orange, fontSize = 14.sp)
        }

        VSpace(12)
        SosCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(SosColors.IconBox),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = SosColors.Navy)
                }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(
                        text = liveLocation.address ?: if (liveLocation.currentLocation != null) {
                            "Đã lấy tọa độ GPS"
                        } else {
                            "Chưa xác định vị trí"
                        },
                        color = SosColors.Ink,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = "Cập nhật: ${formatRelativeTimeVi(liveLocation.lastUpdatedEpochMs)}",
                        color = SosColors.Muted,
                        fontSize = 14.sp,
                    )
                }
                StatusChip(
                    text = if (liveLocation.isSharingActive) "ĐANG CHIA SẺ" else "AN TOÀN",
                    fg = if (liveLocation.isSharingActive) SosColors.RedText else SosColors.Green,
                    bg = if (liveLocation.isSharingActive) SosColors.RedSoft else SosColors.GreenSoft,
                )
            }
        }

        VSpace(16)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            SectionLabel("CHIA SẺ VỊ TRÍ")
            SectionLabel(if (liveLocation.consent.granted) "ĐÃ ĐỒNG Ý" else "CHƯA BẬT")
        }
        VSpace(8)
        SosCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Chia sẻ với vòng tròn an toàn", color = SosColors.Ink, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = if (liveLocation.isSharingActive) {
                            "Đang phát vị trí trực tiếp (${app.contacts.joinToString(", ") { it.name }})"
                        } else {
                            "Chỉ chia sẻ khi bạn bật hoặc kích hoạt SOS"
                        },
                        color = SosColors.Muted,
                        fontSize = 14.sp,
                    )
                }
                SosSwitch(liveLocation.isSharingActive) { wantEnable ->
                    if (wantEnable) {
                        showConsentDialog = true
                    } else {
                        onToggleSharing(false, false)
                    }
                }
            }
        }

        VSpace(12)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatCard(
                value = liveLocation.batteryPercent?.let { "$it%" } ?: "--",
                label = "Pin",
                modifier = Modifier.weight(1f),
            )
            StatCard(
                value = liveLocation.currentLocation?.let { "±${it.accuracyMeters.roundToInt()} m" } ?: "--",
                label = "Độ chính xác",
                modifier = Modifier.weight(1f),
            )
            StatCard(
                value = formatRelativeTimeVi(liveLocation.lastUpdatedEpochMs),
                label = "Cập nhật",
                modifier = Modifier.weight(1f),
            )
        }

        VSpace(16)
        PrimaryButton("Xem như người thân", onPreviewAsRelative)
        VSpace(24)
    }

    if (showConsentDialog) {
        LocationConsentDialog(
            onConsent = {
                showConsentDialog = false
                onToggleSharing(true, true)
            },
            onDecline = {
                showConsentDialog = false
            },
            declineLabel = "Hủy",
        )
    }
}

@Composable
private fun StatCard(value: String, label: String, modifier: Modifier) {
    SosCard(modifier) {
        Text(
            value,
            color = SosColors.Ink,
            fontSize = 20.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Text(
            label,
            color = SosColors.Muted,
            fontSize = 13.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// =====================================================================
// LIÊN HỆ
// =====================================================================

@Composable
fun ContactsScreen(
    app: AppState,
    onAdd: () -> Unit,
    onUpdate: suspend (Contact) -> String?,
    onDelete: suspend (String) -> String?,
    onMakeDefault: suspend (String) -> String?
) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var dialWarning by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    var editingContact by remember {
        mutableStateOf<Contact?>(null)
    }

    var deletingContact by remember {
        mutableStateOf<Contact?>(null)
    }
    var priorityContact by remember {
        mutableStateOf<Contact?>(null)
    }

    var editName by remember { mutableStateOf("") }
    var editPhone by remember { mutableStateOf("") }
    var editEmail by remember { mutableStateOf("") }
    var editRelation by remember { mutableStateOf("") }

    var isProcessing by remember {
        mutableStateOf(false)
    }

    var contactError by remember {
        mutableStateOf<String?>(null)
    }

    GradientScreen {
        VSpace(24)
        ScreenTitle("VÒNG TRÒN AN TOÀN", "Liên hệ khẩn cấp")
        VSpace(16)

        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Tìm liên hệ…") },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            colors = sosFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
        VSpace(16)

        app.contacts
            .filter { it.name.contains(query, ignoreCase = true) }
            .sortedBy { it.priority }
            .forEach { contact ->
                SosCard(Modifier.fillMaxWidth()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(contact.name.first().toString(), app.contacts.indexOf(contact))
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            Text(
                                "${contact.name} · Ưu tiên ${contact.priority}",
                                color = SosColors.Ink,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.Bold,
                            )
                            Text(maskPhone(contact.phone), color = SosColors.Muted, fontSize = 15.sp)
                        }
                        Text(
                            "Gọi",
                            color = SosColors.Navy,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable {
                                context.safeDial(contact.phone, app.testMode) { dialWarning = it }
                            },
                        )
                    }
                    VSpace(8)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {

                        TextButton(
                            enabled = !isProcessing,
                            onClick = {
                                contactError = null
                                priorityContact = contact
                            }
                        ) {
                            Text(
                                "Đặt ưu tiên",
                                color = SosColors.Navy
                            )
                        }

                        TextButton(
                            enabled = !isProcessing,
                            onClick = {
                                contactError = null

                                editName = contact.name
                                editPhone = contact.phone
                                editEmail = contact.email
                                editRelation = contact.relation

                                editingContact = contact
                            }
                        ) {
                            Text("Sửa", color = SosColors.Navy)
                        }

                        TextButton(
                            enabled = !isProcessing,
                            onClick = {
                                contactError = null
                                deletingContact = contact
                            }
                        ) {
                            Text("Xóa", color = SosColors.RedText)
                        }
                    }
                }
                VSpace(12)
            }

        VSpace(4)
        SectionLabel("SỐ KHẨN CẤP")
        VSpace(8)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            EmergencyNumber("Công an", "113", Modifier.weight(1f)) {
                context.safeDial("113", app.testMode) { dialWarning = it }
            }
            EmergencyNumber("Cứu thương", "115", Modifier.weight(1f)) {
                context.safeDial("115", app.testMode) { dialWarning = it }
            }
            EmergencyNumber("Cứu hỏa", "114", Modifier.weight(1f)) {
                context.safeDial("114", app.testMode) { dialWarning = it }
            }
        }
        if (dialWarning != null) {
            VSpace(8)
            Text(dialWarning ?: "", color = SosColors.RedText, fontSize = 14.sp)
        }

        VSpace(16)
        PrimaryButton("+ Thêm liên hệ", onAdd)
        VSpace(24)
    }
    editingContact?.let { contact ->

        AlertDialog(

            onDismissRequest = {
                if (!isProcessing) {
                    editingContact = null
                }
            },

            title = {
                Text("Sửa liên hệ")
            },

            text = {
                Column {

                    OutlinedTextField(
                        value = editName,
                        onValueChange = { editName = it },
                        label = { Text("Họ và tên") },
                        enabled = !isProcessing,
                        singleLine = true
                    )

                    VSpace(8)

                    OutlinedTextField(
                        value = editPhone,
                        onValueChange = { editPhone = it },
                        label = { Text("Số điện thoại") },
                        enabled = !isProcessing,
                        singleLine = true
                    )

                    VSpace(8)

                    OutlinedTextField(
                        value = editEmail,
                        onValueChange = { editEmail = it },
                        label = { Text("Email") },
                        enabled = !isProcessing,
                        singleLine = true
                    )

                    VSpace(8)

                    OutlinedTextField(
                        value = editRelation,
                        onValueChange = { editRelation = it },
                        label = { Text("Mối quan hệ") },
                        enabled = !isProcessing,
                        singleLine = true
                    )

                    contactError?.let {
                        VSpace(8)
                        Text(it, color = SosColors.RedText)
                    }
                }
            },

            confirmButton = {
                TextButton(
                    enabled = !isProcessing,
                    onClick = {

                        if (editName.isBlank() ||
                            editPhone.isBlank()
                        ) {
                            contactError =
                                "Vui lòng nhập tên và số điện thoại"
                        } else {

                            isProcessing = true
                            contactError = null

                            scope.launch {
                                try {
                                    val result = onUpdate(
                                        contact.copy(
                                            name = editName.trim(),
                                            phone = editPhone.trim(),
                                            email = editEmail.trim(),
                                            relation = editRelation.trim()
                                        )
                                    )

                                    if (result == null) {
                                        editingContact = null
                                    } else {
                                        contactError = result
                                    }

                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    contactError =
                                        "Không thể cập nhật liên hệ"
                                } finally {
                                    isProcessing = false
                                }
                            }
                        }
                    }
                ) {
                    Text(
                        if (isProcessing) "Đang lưu..."
                        else "Lưu"
                    )
                }
            },

            dismissButton = {
                TextButton(
                    enabled = !isProcessing,
                    onClick = {
                        editingContact = null
                    }
                ) {
                    Text("Hủy")
                }
            }
        )
    }
    deletingContact?.let { contact ->

        AlertDialog(

            onDismissRequest = {
                if (!isProcessing) {
                    deletingContact = null
                }
            },

            title = {
                Text("Xóa liên hệ")
            },

            text = {
                Column {
                    Text(
                        "Bạn có chắc muốn xóa ${contact.name}?"
                    )

                    contactError?.let {
                        VSpace(8)
                        Text(it, color = SosColors.RedText)
                    }
                }
            },

            confirmButton = {
                TextButton(
                    enabled = !isProcessing,
                    onClick = {

                        isProcessing = true
                        contactError = null

                        scope.launch {
                            try {

                                val result = onDelete(contact.id)

                                if (result == null) {
                                    deletingContact = null
                                } else {
                                    contactError = result
                                }

                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                contactError =
                                    "Không thể xóa liên hệ"
                            } finally {
                                isProcessing = false
                            }
                        }
                    }
                ) {
                    Text(
                        if (isProcessing) "Đang xóa..."
                        else "Xóa",
                        color = SosColors.RedText
                    )
                }
            },

            dismissButton = {
                TextButton(
                    enabled = !isProcessing,
                    onClick = {
                        deletingContact = null
                    }
                ) {
                    Text("Hủy")
                }
            }
        )
    }
    priorityContact?.let { contact ->

        AlertDialog(

            onDismissRequest = {
                if (!isProcessing) {
                    priorityContact = null
                }
            },

            title = {
                Text("Đặt liên hệ ưu tiên")
            },

            text = {
                Column {

                    Text(
                        "Đặt ${contact.name} làm liên hệ ưu tiên số 1?"
                    )

                    contactError?.let {
                        VSpace(8)
                        Text(
                            it,
                            color = SosColors.RedText
                        )
                    }
                }
            },

            confirmButton = {

                TextButton(
                    enabled = !isProcessing,
                    onClick = {

                        isProcessing = true
                        contactError = null

                        scope.launch {
                            try {

                                val result =
                                    onMakeDefault(contact.id)

                                if (result == null) {
                                    priorityContact = null
                                } else {
                                    contactError = result
                                }

                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                contactError =
                                    "Không thể thay đổi ưu tiên"
                            } finally {
                                isProcessing = false
                            }
                        }
                    }
                ) {
                    Text(
                        if (isProcessing) "Đang xử lý..."
                        else "Xác nhận"
                    )
                }
            },

            dismissButton = {
                TextButton(
                    enabled = !isProcessing,
                    onClick = {
                        priorityContact = null
                    }
                ) {
                    Text("Hủy")
                }
            }
        )
    }
}

@Composable
private fun EmergencyNumber(name: String, number: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(SosColors.RedSoft)
            .border(1.dp, SosColors.Red.copy(alpha = 0.3f), shape)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(name, color = SosColors.Ink, fontSize = 16.sp)
        Text(number, color = SosColors.RedText, fontSize = 28.sp, fontWeight = FontWeight.Medium)
    }
}

// =====================================================================
// CÀI ĐẶT
// =====================================================================

@Composable
fun SettingsScreen(
    onLogout: () -> Unit = {},
    onUpdateProfile: suspend (String, String) -> String? =
        { _, _ -> "Chưa kết nối API" },
    profile: UserProfileDto? = null,
    profileLoading: Boolean = false,
    profileError: String? = null,
    protectionSettings: ProtectionSettings = ProtectionSettings(),
    pinState: PinConfigState = PinConfigState(),
    scoreBreakdown: ProtectionScoreBreakdown = ProtectionScoreBreakdown(70, "Mức bảo vệ khá tốt", emptyList()),
    audioState: AudioEvidenceUiState = AudioEvidenceUiState(),
    hasRecordAudioPermission: Boolean = false,
    onUpdateSettings: ((ProtectionSettings) -> ProtectionSettings) -> Unit = {},
    onOpenPinSetup: () -> Unit = {},
    onOpenDisguiseMode: () -> Unit = {},
    onDeleteAudioEvidence: (String) -> Unit = {},
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findHostActivity() }

    var showAudioConsentDialog by remember { mutableStateOf(false) }
    var showLogoutDialog by remember { mutableStateOf(false) }
    val profileScope = rememberCoroutineScope()

    var showEditProfileDialog by remember { mutableStateOf(false) }
    var editFullName by remember { mutableStateOf("") }
    var editPhone by remember { mutableStateOf("") }
    var editProfileError by remember { mutableStateOf<String?>(null) }
    var isSavingProfile by remember { mutableStateOf(false) }
    var audioPermissionDeniedPermanently by remember { mutableStateOf(false) }
    var audioPermissionMessage by remember { mutableStateOf<String?>(null) }
    var showTestMessageDialog by remember { mutableStateOf(false) }
    var showDisguiseConfirmDialog by remember { mutableStateOf(false) }
    var showEvidenceListDialog by remember { mutableStateOf(false) }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            audioPermissionDeniedPermanently = false
            audioPermissionMessage = "Đã cấp quyền Micro. Ghi âm bằng chứng sẽ chỉ chạy khi SOS kích hoạt."
            onUpdateSettings {
                it.copy(recordAudioEnabled = true, audioConsentGranted = true)
            }
        } else {
            val canShowRationale = activity?.let {
                ActivityCompat.shouldShowRequestPermissionRationale(it, Manifest.permission.RECORD_AUDIO)
            } ?: true
            audioPermissionDeniedPermanently = !canShowRationale
            audioPermissionMessage = if (audioPermissionDeniedPermanently) {
                "Quyền Micro đang bị từ chối vĩnh viễn. Mở Cài đặt ứng dụng để cấp quyền nếu muốn dùng ghi âm."
            } else {
                "Bạn đã từ chối quyền Micro — ứng dụng sẽ bỏ qua ghi âm nhưng vẫn gửi SOS bình thường."
            }
            onUpdateSettings { it.copy(recordAudioEnabled = false) }
        }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        onUpdateSettings { it.copy(alwaysOnProtectionEnabled = true) }
    }

    GradientScreen {
        VSpace(24)
        ScreenTitle("TÙY CHỌN BẢO VỆ", "Cài đặt an toàn")
        VSpace(16)

        SectionLabel("TÀI KHOẢN")
        VSpace(8)

        SosCard(Modifier.fillMaxWidth()) {
            when {
                profileLoading -> {
                    Text(
                        "Đang tải thông tin tài khoản...",
                        color = SosColors.Muted
                    )
                }

                profile != null -> {
                    Text(
                        profile.fullName,
                        color = SosColors.Ink,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold
                    )

                    VSpace(6)

                    Text(
                        "Email: ${profile.email}",
                        color = SosColors.Muted,
                        fontSize = 15.sp
                    )

                    VSpace(6)

                    Text(
                        "Số điện thoại: ${
                            profile.phone?.takeIf { it.isNotBlank() }
                                ?: "Chưa cập nhật"
                        }",
                        color = SosColors.Muted,
                        fontSize = 15.sp
                    )

                    VSpace(6)

                    Text(
                        "Mã tài khoản: ${profile.id}",
                        color = SosColors.Muted,
                        fontSize = 14.sp
                    )

                    VSpace(16)
                    PrimaryButton(
                        "Chỉnh sửa hồ sơ",
                        {
                            editFullName = profile.fullName
                            editPhone = profile.phone.orEmpty()
                            editProfileError = null
                            showEditProfileDialog = true
                        }
                    )

                    VSpace(8)

                    OutlineButton(
                        text = "Đăng xuất",
                        onClick = {
                            showLogoutDialog = true
                        },
                        borderColor = SosColors.RedText,
                        textColor = SosColors.RedText
                    )
                }

                else -> {
                    Text(
                        profileError ?: "Chưa có thông tin tài khoản",
                        color = SosColors.Muted
                    )
                }
            }
        }

        VSpace(20)


        // Điểm bảo vệ tính động theo cấu hình & quyền thật (SD14)
        val scoreShape = RoundedCornerShape(24.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(scoreShape)
                .background(SosBrushes.Score)
                .border(1.dp, SosColors.GreenSoft, scoreShape)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(16.dp)).background(SosColors.IconBox),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Outlined.Security, contentDescription = null, tint = SosColors.Navy)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Điểm bảo vệ", color = SosColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(scoreBreakdown.ratingLabel, color = SosColors.Muted, fontSize = 14.sp)
                scoreBreakdown.suggestions.firstOrNull()?.let { hint ->
                    Text("Gợi ý: $hint", color = SosColors.Navy, fontSize = 12.sp)
                }
            }
            Text(
                text = "${scoreBreakdown.score}",
                color = if (scoreBreakdown.score >= 60) SosColors.Green else SosColors.Orange,
                fontSize = 44.sp,
                fontWeight = FontWeight.ExtraBold,
            )
        }

        VSpace(20)
        SectionLabel("BẢO VỆ CỐT LÕI")
        VSpace(8)
        SettingsGroup {
            SettingRow(Icons.Outlined.Security, "Bảo vệ luôn bật", "Theo dõi cử chỉ lắc & nút SOS thông báo") {
                SosSwitch(protectionSettings.alwaysOnProtectionEnabled) { enable ->
                    if (enable && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else {
                        onUpdateSettings { it.copy(alwaysOnProtectionEnabled = enable) }
                    }
                }
            }
            SettingRow(Icons.Outlined.GpsFixed, "Vị trí chính xác", "Ưu tiên GPS chính xác khi khẩn cấp") {
                SosSwitch(protectionSettings.preciseGpsPreferred) { enabled ->
                    onUpdateSettings { it.copy(preciseGpsPreferred = enabled) }
                }
            }
            SettingRow(
                Icons.Outlined.Mic,
                "Ghi âm bằng chứng",
                if (protectionSettings.recordAudioEnabled && hasRecordAudioPermission) {
                    "Đã bật · Thông báo công khai & mã hóa Keystore (${audioState.records.size} tệp)"
                } else {
                    "Chỉ ghi khi có quyền Micro và đang trong phiên SOS"
                },
                onClick = if (audioState.records.isNotEmpty()) {
                    { showEvidenceListDialog = true }
                } else {
                    null
                },
            ) {
                SosSwitch(protectionSettings.recordAudioEnabled && hasRecordAudioPermission) { wantEnable ->
                    audioPermissionMessage = null
                    if (wantEnable) {
                        showAudioConsentDialog = true
                    } else {
                        onUpdateSettings { it.copy(recordAudioEnabled = false) }
                    }
                }
            }
            SettingRow(
                Icons.Outlined.BatteryFull,
                "Tiết kiệm pin",
                "Giảm tần số cảm biến khi pin dưới 15%",
                showDivider = false,
            ) {
                SosSwitch(protectionSettings.batterySaverEnabled) { enabled ->
                    onUpdateSettings { it.copy(batterySaverEnabled = enabled) }
                }
            }
        }

        if (audioPermissionMessage != null) {
            VSpace(10)
            SosCard(Modifier.fillMaxWidth()) {
                Text(audioPermissionMessage ?: "", color = SosColors.Orange, fontSize = 13.sp)
                if (audioPermissionDeniedPermanently) {
                    VSpace(8)
                    OutlineButton(
                        text = "Mở Cài đặt cấp quyền Micro",
                        onClick = { context.openAppDetailsSettings() },
                        borderColor = SosColors.Orange,
                        textColor = SosColors.Orange,
                        height = 42.dp,
                    )
                }
            }
        }

        VSpace(20)
        SectionLabel("BẢO MẬT")
        VSpace(8)
        SettingsGroup {
            SettingRow(
                Icons.Outlined.Lock,
                "PIN an toàn và PIN ép buộc",
                pinState.statusSummary,
                onClick = onOpenPinSetup,
            ) {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SosColors.Muted)
            }
            SettingRow(
                Icons.Outlined.Sms,
                "Kiểm tra gửi tin",
                "Thử kênh SMS & thông báo (không gửi số khẩn cấp thật)",
                onClick = { showTestMessageDialog = true },
            ) {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SosColors.Muted)
            }
            SettingRow(
                Icons.Outlined.PhoneAndroid,
                "Giao diện ngụy trang",
                "Máy tính khoa học (có lối thoát an toàn, minh bạch)",
                showDivider = false,
                onClick = { showDisguiseConfirmDialog = true },
            ) {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SosColors.Muted)
            }
        }
        VSpace(24)
    }

    if (showEditProfileDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isSavingProfile) {
                    showEditProfileDialog = false
                }
            },
            title = {
                Text("Chỉnh sửa hồ sơ")
            },
            text = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = editFullName,
                        onValueChange = {
                            editFullName = it
                            editProfileError = null
                        },
                        label = { Text("Họ và tên") },
                        singleLine = true,
                        enabled = !isSavingProfile,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = profile?.email.orEmpty(),
                        onValueChange = {},
                        label = { Text("Email") },
                        readOnly = true,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    OutlinedTextField(
                        value = editPhone,
                        onValueChange = {
                            editPhone = it
                            editProfileError = null
                        },
                        label = { Text("Số điện thoại") },
                        singleLine = true,
                        enabled = !isSavingProfile,
                        modifier = Modifier.fillMaxWidth()
                    )

                    editProfileError?.let {
                        Text(
                            it,
                            color = SosColors.RedText,
                            fontSize = 14.sp
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isSavingProfile,
                    onClick = {
                        val name = editFullName.trim()
                        val phone = editPhone.trim()

                        if (name.isBlank()) {
                            editProfileError = "Vui lòng nhập họ tên"
                        } else if (
                            phone.isNotEmpty() &&
                            !phone.matches(Regex("^\\+?[0-9]{9,15}$"))
                        ) {
                            editProfileError = "Số điện thoại không hợp lệ"
                        } else {
                            isSavingProfile = true
                            editProfileError = null

                            profileScope.launch {
                                try {
                                    val error = onUpdateProfile(name, phone)

                                    if (error == null) {
                                        showEditProfileDialog = false
                                    } else {
                                        editProfileError = error
                                    }
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    editProfileError = "Không thể lưu thông tin"
                                } finally {
                                    isSavingProfile = false
                                }
                            }
                        }
                    }
                ) {
                    Text(
                        if (isSavingProfile) "Đang lưu..."
                        else "Lưu thay đổi"
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isSavingProfile,
                    onClick = {
                        showEditProfileDialog = false
                    }
                ) {
                    Text("Hủy")
                }
            }
        )
    }

    if (showLogoutDialog) {
        AlertDialog(
            onDismissRequest = {
                showLogoutDialog = false
            },
            title = {
                Text("Đăng xuất")
            },
            text = {
                Text("Bạn có chắc chắn muốn đăng xuất không?")
            },
            confirmButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showLogoutDialog = false
                        onLogout()
                    }
                ) {
                    Text(
                        "Đăng xuất",
                        color = SosColors.RedText
                    )
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(
                    onClick = {
                        showLogoutDialog = false
                    }
                ) {
                    Text("Hủy")
                }
            }
        )
    }

    if (showAudioConsentDialog) {
        AlertDialog(
            onDismissRequest = { showAudioConsentDialog = false },
            title = { Text("Đồng ý ghi âm bằng chứng (SD20)", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "• Ứng dụng CHỈ ghi âm khi sự kiện SOS thật đang hoạt động.\n" +
                        "• Luôn hiển thị thông báo cố định “Đang ghi âm bằng chứng” kèm nút dừng ngay.\n" +
                        "• Tệp âm thanh được mã hóa AES-256-GCM bằng Android Keystore và xóa ngay bản gốc chưa mã hóa.\n" +
                        "• Bạn có thể tắt hoặc xóa bản ghi bất kỳ lúc nào.",
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAudioConsentDialog = false
                        if (hasRecordAudioPermission) {
                            onUpdateSettings { it.copy(recordAudioEnabled = true, audioConsentGranted = true) }
                        } else {
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                ) {
                    Text("Đồng ý & cấp quyền Micro", color = SosColors.Navy, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showAudioConsentDialog = false }) {
                    Text("Để sau", color = SosColors.Muted)
                }
            },
        )
    }

    if (showDisguiseConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showDisguiseConfirmDialog = false },
            title = { Text("Mở giao diện máy tính ngụy trang?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Màn hình sẽ chuyển tạm sang giao diện Máy tính khoa học để bảo vệ quyền riêng tư.\n\n" +
                        "• Ưu tiên an toàn & minh bạch: ứng dụng KHÔNG ẩn biểu tượng khỏi màn hình chính.\n" +
                        "• Cách quay lại: nhập PIN an toàn rồi bấm “=”, hoặc bấm nút “Thoát ngụy trang” ở góc trên phải.",
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDisguiseConfirmDialog = false
                        onUpdateSettings { it.copy(disguiseModeEnabled = true) }
                        onOpenDisguiseMode()
                    },
                ) {
                    Text("Mở máy tính", color = SosColors.Navy, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDisguiseConfirmDialog = false }) {
                    Text("Hủy", color = SosColors.Muted)
                }
            },
        )
    }

    if (showTestMessageDialog) {
        AlertDialog(
            onDismissRequest = { showTestMessageDialog = false },
            title = { Text("Kiểm tra gửi tin (SD17)", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Để kiểm tra an toàn mà không gửi cảnh báo tới số khẩn cấp thật (113/114/115), hãy bật “Chế độ thử nghiệm” ở Trang chủ hoặc bấm “Thử nghiệm kích hoạt” trong tab Cử chỉ.",
                    fontSize = 14.sp,
                )
            },
            confirmButton = {
                TextButton(onClick = { showTestMessageDialog = false }) {
                    Text("Đã hiểu", color = SosColors.Navy, fontWeight = FontWeight.Bold)
                }
            },
        )
    }

    if (showEvidenceListDialog) {
        AlertDialog(
            onDismissRequest = { showEvidenceListDialog = false },
            title = { Text("Bằng chứng ghi âm đã mã hóa (${audioState.records.size})", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (audioState.records.isEmpty()) {
                        Text("Chưa có tệp ghi âm nào.", color = SosColors.Muted, fontSize = 14.sp)
                    } else {
                        audioState.records.forEachIndexed { idx, rec ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text("${rec.id} · ${rec.durationSeconds}s (AES-GCM)", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    Text("${rec.encryptedSizeBytes} bytes · ${rec.createdAtIso}", color = SosColors.Muted, fontSize = 12.sp)
                                }
                                Text(
                                    "Xóa",
                                    color = SosColors.RedText,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.clickable { onDeleteAudioEvidence(rec.id) },
                                )
                            }
                            if (idx < audioState.records.lastIndex) {
                                HorizontalDivider(color = SosColors.CardBorder)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showEvidenceListDialog = false }) {
                    Text("Đóng", color = SosColors.Navy, fontWeight = FontWeight.Bold)
                }
            },
        )
    }
}

private tailrec fun Context.findHostActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findHostActivity()
    else -> null
}
