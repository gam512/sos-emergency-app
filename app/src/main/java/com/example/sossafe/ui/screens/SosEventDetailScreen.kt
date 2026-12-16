package com.example.sossafe.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sossafe.MockData
import com.example.sossafe.location.LiveLocationUiState
import com.example.sossafe.sos.SosEventDetailUiState
import com.example.sossafe.sos.chipColors
import com.example.sossafe.ui.components.Avatar
import com.example.sossafe.ui.components.GradientScreen
import com.example.sossafe.ui.components.OutlineButton
import com.example.sossafe.ui.components.PrimaryButton
import com.example.sossafe.ui.components.SectionLabel
import com.example.sossafe.ui.components.SosCard
import com.example.sossafe.ui.components.SosGoogleMap
import com.example.sossafe.ui.components.StatusChip
import com.example.sossafe.ui.components.VSpace
import com.example.sossafe.ui.theme.SosBrushes
import com.example.sossafe.ui.theme.SosColors
import kotlin.math.roundToInt

/**
 * Màn hình Chi tiết sự kiện SOS (phía người gửi, route `sos_detail/{id}`).
 * Tái sử dụng hoàn toàn hệ thống giao diện hiện có (`GradientScreen`, `SosCard`, `StatusChip`, `SosGoogleMap`).
 */
@Composable
fun SosEventDetailScreen(
    uiState: SosEventDetailUiState,
    liveLocation: LiveLocationUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onConfirmEndSos: () -> Unit,
) {
    var showEndConfirmDialog by remember { mutableStateOf(false) }

    val mapLocation = if (uiState.isActive && liveLocation.currentLocation != null) {
        liveLocation.currentLocation
    } else {
        uiState.latestLocation
    }
    val mapTrail = if (uiState.isActive) liveLocation.trail else emptyList()

    val (statusLabel, statusFg, statusBg) = when {
        uiState.isQueuedOffline -> Triple("CHỜ ĐỒNG BỘ", SosColors.Orange, SosColors.OrangeSoft)
        uiState.isActive -> Triple("ĐANG HOẠT ĐỘNG", SosColors.RedText, SosColors.RedSoft)
        else -> Triple("ĐÃ KẾT THÚC", SosColors.Green, SosColors.GreenSoft)
    }

    GradientScreen {
        VSpace(16)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Quay lại", tint = SosColors.Ink)
                }
                Column(Modifier.padding(start = 12.dp)) {
                    Text("CHI TIẾT SỰ KIỆN SOS", color = SosColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "${uiState.emergencyType.emoji} ${uiState.emergencyType.label}",
                        color = SosColors.Ink,
                        fontSize = 24.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color.White)
                    .clickable(onClick = onRefresh),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Refresh, contentDescription = "Làm mới", tint = SosColors.Navy)
            }
        }

        VSpace(14)

        if (uiState.isLoading) {
            SosCard(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = SosColors.Navy, strokeWidth = 3.dp)
                    Text("  Đang tải chi tiết sự kiện…", color = SosColors.Muted, fontSize = 15.sp)
                }
            }
            VSpace(12)
        }

        // Trạng thái sự kiện + OTP (SD10) + thời gian
        SosCard(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                StatusChip(statusLabel, statusFg, statusBg)
                if (uiState.otpCode != null) {
                    StatusChip("OTP · ${uiState.otpCode}", SosColors.Navy, SosColors.BlueSoft)
                }
            }
            if (uiState.isTestMode) {
                VSpace(8)
                StatusChip("CHẾ ĐỘ THỬ NGHIỆM", SosColors.Orange, SosColors.OrangeSoft)
            }
            if (uiState.message.isNotBlank()) {
                VSpace(10)
                Text(uiState.message, color = SosColors.Ink, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
            VSpace(8)
            Text("Mã sự kiện: ${uiState.eventId}", color = SosColors.Muted, fontSize = 13.sp)
            if (uiState.createdAt.isNotBlank()) {
                Text("Bắt đầu: ${uiState.createdAt}", color = SosColors.Muted, fontSize = 13.sp)
            }
            if (!uiState.endedAt.isNullOrBlank()) {
                Text("Kết thúc: ${uiState.endedAt}", color = SosColors.Green, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        if (uiState.errorMessage != null) {
            VSpace(10)
            Text(uiState.errorMessage, color = SosColors.Orange, fontSize = 14.sp)
        }

        VSpace(14)
        SectionLabel("VỊ TRÍ TRỰC TIẾP")
        VSpace(8)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(220.dp)
                .clip(RoundedCornerShape(26.dp)),
        ) {
            SosGoogleMap(
                currentLocation = mapLocation,
                trail = mapTrail,
                markerTitle = MockData.USER_NAME,
                markerLabel = MockData.USER_NAME.first().toString(),
                followUser = uiState.isActive,
                showTrail = mapTrail.size >= 2,
                modifier = Modifier.fillMaxSize(),
            )
            if (mapLocation != null) {
                StatusChip(
                    text = "GPS ±${mapLocation.accuracyMeters.roundToInt()} m",
                    fg = SosColors.Green,
                    bg = SosColors.GreenSoft,
                    modifier = Modifier.align(Alignment.TopStart).padding(12.dp),
                )
            }
        }

        VSpace(10)
        SosCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier.size(44.dp).clip(RoundedCornerShape(14.dp)).background(SosColors.IconBox),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Filled.LocationOn, contentDescription = null, tint = SosColors.Navy)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        uiState.address ?: if (mapLocation != null) "Đã ghi nhận tọa độ GPS" else "Chưa có vị trí",
                        color = SosColors.Ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    val batteryText = uiState.batteryPercent?.let { "Pin thiết bị: $it%" } ?: "Đang theo dõi"
                    Text(batteryText, color = SosColors.Muted, fontSize = 13.sp)
                }
            }
        }

        VSpace(16)
        SectionLabel("NGƯỜI NHẬN & TRẠNG THÁI (${uiState.recipients.size})")
        VSpace(8)
        SosCard(Modifier.fillMaxWidth()) {
            if (uiState.recipients.isEmpty()) {
                Text("Chưa có dữ liệu người nhận cho sự kiện này.", color = SosColors.Muted, fontSize = 14.sp)
            } else {
                uiState.recipients.forEachIndexed { index, recipient ->
                    val (fg, bg) = recipient.status.chipColors()
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Avatar(recipient.name.firstOrNull()?.toString() ?: "?", index, size = 44.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(recipient.name, color = SosColors.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                            Text(recipient.phoneMasked, color = SosColors.Muted, fontSize = 13.sp)
                            Text(
                                text = if (recipient.hasAccount) {
                                    "Có tài khoản SOS Safe · Hỗ trợ xác nhận"
                                } else {
                                    "Chưa cài SOS Safe · Chỉ gửi SMS (không có ACK)"
                                },
                                color = SosColors.Muted,
                                fontSize = 12.sp,
                            )
                        }
                        StatusChip(recipient.statusLabel, fg, bg)
                    }
                    if (index < uiState.recipients.lastIndex) {
                        HorizontalDivider(color = SosColors.CardBorder)
                    }
                }
            }
            VSpace(8)
            Text(
                "Phân biệt: Đã gửi ≠ Đã chuyển phát (SMS/FCM) ≠ Đã xác nhận (người nhận bấm hỗ trợ).",
                color = SosColors.Muted,
                fontSize = 12.sp,
            )
        }

        VSpace(20)
        if (uiState.isActive) {
            PrimaryButton(
                text = if (uiState.isEnding) "Đang dừng chia sẻ…" else "Dừng chia sẻ / Kết thúc SOS",
                onClick = {
                    if (!uiState.isEnding) showEndConfirmDialog = true
                },
                brush = SosBrushes.RedButton,
            )
            VSpace(12)
        }
        OutlineButton("Quay lại", onBack)
        VSpace(24)
    }

    if (showEndConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showEndConfirmDialog = false },
            title = { Text("Xác nhận kết thúc SOS?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Ứng dụng sẽ dừng ngay việc thu thập/chia sẻ vị trí GPS và báo cho người thân rằng bạn đã an toàn.",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showEndConfirmDialog = false
                        onConfirmEndSos()
                    },
                ) {
                    Text("Kết thúc SOS", color = SosColors.RedText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEndConfirmDialog = false }) {
                    Text("Tiếp tục chia sẻ", color = SosColors.Muted)
                }
            },
        )
    }
}
