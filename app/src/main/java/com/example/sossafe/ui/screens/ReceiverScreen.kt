package com.example.sossafe.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sossafe.AppState
import com.example.sossafe.location.TrackedLocation
import com.example.sossafe.sos.ReceiverUiState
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
import com.example.sossafe.ui.components.maskPhone
import com.example.sossafe.ui.components.openMap
import com.example.sossafe.ui.components.safeDial
import com.example.sossafe.ui.theme.SosBrushes
import com.example.sossafe.ui.theme.SosColors
import kotlin.math.roundToInt

/**
 * Màn hình phía người nhận (route `receiver/{id}` + deep link FCM/SMS).
 * Hiển thị người gửi, loại khẩn cấp, thời gian, vị trí mới nhất trên bản đồ,
 * nút "Đã nhận được / Tôi đang hỗ trợ" (POST /sos/{id}/ack), "Chỉ đường" và "Gọi người gửi".
 */
@Composable
fun ReceiverScreen(
    app: AppState,
    uiState: ReceiverUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onAcknowledge: () -> Unit,
) {
    val context = LocalContext.current
    var dialNotice by remember { mutableStateOf<String?>(null) }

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
                    Text(
                        if (uiState.isPreviewMode) "XEM THỬ GÓC NHÌN NGƯỜI THÂN" else "CẢNH BÁO SOS KHẨN CẤP",
                        color = if (uiState.isEventEnded) SosColors.Green else SosColors.RedText,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = if (uiState.senderName.isNotBlank()) {
                            "${uiState.senderName} cần hỗ trợ"
                        } else {
                            "Sự kiện SOS"
                        },
                        color = SosColors.Ink,
                        fontSize = 23.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
            if (!uiState.isPreviewMode) {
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
        }

        VSpace(14)

        if (uiState.isPreviewMode) {
            StatusChip(
                "Chế độ xem thử – không gửi ACK hay cuộc gọi thật",
                SosColors.Orange,
                SosColors.OrangeSoft,
            )
            VSpace(10)
        }

        if (uiState.isEventEnded) {
            SosCard(Modifier.fillMaxWidth()) {
                StatusChip("SỰ KIỆN ĐÃ KẾT THÚC", SosColors.Green, SosColors.GreenSoft)
                VSpace(8)
                Text(
                    "Người gửi đã dừng chia sẻ vị trí và báo an toàn. Không còn cập nhật vị trí mới.",
                    color = SosColors.Ink,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                )
                if (!uiState.endedAt.isNullOrBlank()) {
                    VSpace(4)
                    Text("Kết thúc lúc: ${uiState.endedAt}", color = SosColors.Muted, fontSize = 13.sp)
                }
            }
            VSpace(12)
        }

        if (uiState.isLoading) {
            SosCard(Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(24.dp), color = SosColors.Navy, strokeWidth = 3.dp)
                    Text("  Đang tải thông tin cảnh báo…", color = SosColors.Muted, fontSize = 15.sp)
                }
            }
            VSpace(12)
        }

        // Thẻ thông tin người gửi & loại khẩn cấp
        SosCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(uiState.senderName.firstOrNull()?.toString() ?: "S", 0, size = 50.dp)
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(
                        uiState.senderName.ifBlank { "Người gửi SOS" },
                        color = SosColors.Ink,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                    if (uiState.senderPhone.isNotBlank()) {
                        Text(maskPhone(uiState.senderPhone), color = SosColors.Muted, fontSize = 14.sp)
                    }
                }
                val (fg, bg) = uiState.myDeliveryStatus.chipColors()
                StatusChip(uiState.myDeliveryStatus.label, fg, bg)
            }
            VSpace(12)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(uiState.emergencyType.emoji, fontSize = 26.sp)
                Text(
                    uiState.emergencyType.label,
                    color = SosColors.RedText,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (uiState.message.isNotBlank()) {
                VSpace(6)
                Text(uiState.message, color = SosColors.Ink, fontSize = 16.sp)
            }
            if (uiState.createdAt.isNotBlank()) {
                VSpace(6)
                Text("Thời gian phát SOS: ${uiState.createdAt}", color = SosColors.Muted, fontSize = 13.sp)
            }
        }

        if (uiState.infoMessage != null) {
            VSpace(10)
            Text(uiState.infoMessage, color = SosColors.Green, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        if (uiState.errorMessage != null) {
            VSpace(10)
            Text(uiState.errorMessage, color = SosColors.RedText, fontSize = 14.sp)
        }

        VSpace(14)
        SectionLabel("VỊ TRÍ MỚI NHẤT CỦA NGƯỜI GỬI")
        VSpace(8)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(230.dp)
                .clip(RoundedCornerShape(26.dp)),
        ) {
            SosGoogleMap(
                currentLocation = uiState.latestLocation,
                markerTitle = uiState.senderName.ifBlank { "Người gửi SOS" },
                markerLabel = uiState.senderName.firstOrNull()?.toString() ?: "S",
                followUser = !uiState.isEventEnded,
                showTrail = false,
                modifier = Modifier.fillMaxSize(),
            )
            if (uiState.latestLocation != null) {
                StatusChip(
                    text = "Sai số ±${uiState.latestLocation.accuracyMeters.roundToInt()} m",
                    fg = SosColors.Navy,
                    bg = SosColors.BlueSoft,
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
                        uiState.address ?: if (uiState.latestLocation != null) {
                            "Đã nhận tọa độ GPS mới nhất"
                        } else {
                            "Người gửi không chia sẻ vị trí"
                        },
                        color = SosColors.Ink,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    val subtitle = buildString {
                        uiState.batteryPercent?.let { append("Pin người gửi: $it%") }
                        if (!uiState.lastLocationAt.isNullOrBlank()) {
                            if (isNotEmpty()) append(" · ")
                            append("Cập nhật: ${uiState.lastLocationAt}")
                        }
                    }.ifBlank { "Nhấn Chỉ đường để mở Google Maps" }
                    Text(subtitle, color = SosColors.Muted, fontSize = 13.sp)
                }
            }
        }

        VSpace(16)

        // Nút xác nhận chủ động (POST /sos/{id}/ack) -> chuyển trạng thái thành ACKNOWLEDGED
        if (!uiState.isEventEnded) {
            if (uiState.hasAcknowledged) {
                SosCard(Modifier.fillMaxWidth()) {
                    Text(
                        "✔ Bạn đã xác nhận: Tôi đang hỗ trợ",
                        color = SosColors.Green,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold,
                    )
                    if (!uiState.myAcknowledgedAt.isNullOrBlank()) {
                        Text("Lúc: ${uiState.myAcknowledgedAt}", color = SosColors.Muted, fontSize = 13.sp)
                    }
                }
            } else {
                PrimaryButton(
                    text = when {
                        uiState.isPreviewMode -> "Đã nhận được / Tôi đang hỗ trợ (Xem thử)"
                        uiState.isSubmittingAck -> "Đang gửi xác nhận…"
                        else -> "Đã nhận được / Tôi đang hỗ trợ"
                    },
                    onClick = {
                        if (!uiState.isPreviewMode && !uiState.isSubmittingAck) onAcknowledge()
                    },
                    color = SosColors.Green,
                )
            }
            VSpace(12)
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlineButton(
                text = "Chỉ đường",
                onClick = {
                    context.openDirectionsTo(
                        location = uiState.latestLocation,
                        fallbackAddress = uiState.address,
                    )
                },
                modifier = Modifier.weight(1f),
                borderColor = SosColors.Navy,
                textColor = SosColors.Navy,
                height = 52.dp,
            )
            PrimaryButton(
                text = "Gọi người gửi",
                onClick = {
                    if (uiState.isPreviewMode) {
                        dialNotice = "Chế độ xem thử – không thực hiện cuộc gọi thật."
                    } else if (uiState.senderPhone.isNotBlank()) {
                        context.safeDial(uiState.senderPhone, app.testMode) { dialNotice = it }
                    } else {
                        dialNotice = "Không có số điện thoại của người gửi."
                    }
                },
                modifier = Modifier.weight(1f),
                brush = SosBrushes.RedButton,
            )
        }

        if (dialNotice != null) {
            VSpace(8)
            Text(dialNotice ?: "", color = SosColors.RedText, fontSize = 14.sp)
        }

        VSpace(12)
        OutlineButton("Đóng", onBack)
        VSpace(24)
    }
}

private fun Context.openDirectionsTo(location: TrackedLocation?, fallbackAddress: String?) {
    if (location != null) {
        val navUri = Uri.parse("google.navigation:q=${location.latitude},${location.longitude}")
        val navIntent = Intent(Intent.ACTION_VIEW, navUri).apply {
            setPackage("com.google.android.apps.maps")
        }
        val opened = runCatching {
            startActivity(navIntent)
            true
        }.getOrDefault(false)
        if (!opened) {
            openMap("${location.latitude},${location.longitude}")
        }
    } else if (!fallbackAddress.isNullOrBlank()) {
        openMap(fallbackAddress)
    }
}
