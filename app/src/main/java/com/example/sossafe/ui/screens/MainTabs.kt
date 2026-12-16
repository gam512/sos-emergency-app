package com.example.sossafe.ui.screens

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
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import com.example.sossafe.AppState
import com.example.sossafe.MockData
import com.example.sossafe.core.contract.LocationPermissionLevel
import com.example.sossafe.location.LiveLocationUiState
import com.example.sossafe.location.LocationSettingsHelper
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
import com.example.sossafe.ui.components.safeDial
import com.example.sossafe.ui.components.maskPhone
import com.example.sossafe.ui.components.sosFieldColors
import com.example.sossafe.ui.theme.SosBrushes
import com.example.sossafe.ui.theme.SosColors
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// =====================================================================
// CỬ CHỈ
// =====================================================================

@Composable
fun GesturesScreen(app: AppState, onTest: () -> Unit) {
    var holdOn by remember { mutableStateOf(true) }
    var shakeOn by remember { mutableStateOf(true) }
    var powerOn by remember { mutableStateOf(false) }

    GradientScreen {
        VSpace(24)
        ScreenTitle("CỬ CHỈ", "Cách kích hoạt SOS", "Chọn thao tác phù hợp với bạn")
        VSpace(16)

        // TODO: lưu các lựa chọn này (DataStore) và bật/tắt foreground service tương ứng
        SettingsGroup {
            SettingRow(Icons.Outlined.RadioButtonUnchecked, "Nhấn giữ nút SOS", "Trong ứng dụng, giữ 2 giây") {
                SosSwitch(holdOn) { holdOn = it }
            }
            SettingRow(Icons.Filled.SwapHoriz, "Lắc điện thoại 3 lần", "Hoạt động khi khóa màn hình") {
                SosSwitch(shakeOn) { shakeOn = it }
            }
            SettingRow(Icons.Filled.PowerSettingsNew, "Nhấn nút nguồn 5 lần", "Tùy thiết bị Android", showDivider = false) {
                SosSwitch(powerOn) { powerOn = it }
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
                        selected = app.countdownSeconds == seconds,
                        modifier = Modifier.weight(1f),
                    ) { app.countdownSeconds = seconds }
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
fun ContactsScreen(app: AppState, onAdd: () -> Unit) {
    val context = LocalContext.current
    var query by remember { mutableStateOf("") }
    var dialWarning by remember { mutableStateOf<String?>(null) }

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
fun SettingsScreen() {
    var alwaysOn by remember { mutableStateOf(true) }
    var precise by remember { mutableStateOf(true) }
    var record by remember { mutableStateOf(true) }
    var saver by remember { mutableStateOf(false) }

    GradientScreen {
        VSpace(24)
        ScreenTitle("TÙY CHỌN BẢO VỆ", "Cài đặt an toàn")
        VSpace(16)

        // Điểm bảo vệ (hiện là số cố định; sau này tính theo số tính năng đã bật)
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
                Text("Cấu hình rất tốt", color = SosColors.Muted, fontSize = 14.sp)
            }
            Text("96", color = SosColors.Green, fontSize = 48.sp, fontWeight = FontWeight.ExtraBold)
        }

        VSpace(20)
        SectionLabel("BẢO VỆ CỐT LÕI")
        VSpace(8)
        SettingsGroup {
            SettingRow(Icons.Outlined.Security, "Bảo vệ luôn bật", "Theo dõi cử chỉ ở chế độ nền") {
                SosSwitch(alwaysOn) { alwaysOn = it }
            }
            SettingRow(Icons.Outlined.GpsFixed, "Vị trí chính xác", "Dùng GPS khi khẩn cấp") {
                SosSwitch(precise) { precise = it }
            }
            SettingRow(Icons.Outlined.Mic, "Ghi âm bằng chứng", "Ghi âm môi trường, mã hóa") {
                SosSwitch(record) { record = it }
            }
            SettingRow(Icons.Outlined.BatteryFull, "Tiết kiệm pin", "Giảm theo dõi khi pin dưới 15%", showDivider = false) {
                SosSwitch(saver) { saver = it }
            }
        }

        VSpace(20)
        SectionLabel("BẢO MẬT")
        VSpace(8)
        // TODO: mỗi dòng mở một màn hình riêng (PIN, kiểm tra gửi tin, giao diện ngụy trang)
        SettingsGroup {
            SettingRow(Icons.Outlined.Lock, "PIN an toàn và PIN ép buộc", "Đã cài đặt cả hai", onClick = {}) {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SosColors.Muted)
            }
            SettingRow(Icons.Outlined.Sms, "Kiểm tra gửi tin", "Thử SMS và thông báo đẩy", onClick = {}) {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SosColors.Muted)
            }
            SettingRow(Icons.Outlined.PhoneAndroid, "Giao diện ngụy trang", "Máy tính khoa học", showDivider = false, onClick = {}) {
                Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = SosColors.Muted)
            }
        }
        VSpace(24)
    }
}
