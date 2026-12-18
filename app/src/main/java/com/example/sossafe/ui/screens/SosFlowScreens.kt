package com.example.sossafe.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sossafe.AppState
import com.example.sossafe.DeliveryStatus
import com.example.sossafe.EmergencyType
import com.example.sossafe.MockData
import com.example.sossafe.audio.AudioEvidenceUiState
import com.example.sossafe.core.contract.LocationPermissionLevel
import com.example.sossafe.core.contract.PinVerifyResult
import com.example.sossafe.location.LiveLocationUiState
import com.example.sossafe.location.LocationSettingsHelper
import com.example.sossafe.sos.SosEventPhase
import com.example.sossafe.sos.SosSessionUiState
import com.example.sossafe.sos.chipColors
import com.example.sossafe.ui.components.Avatar
import com.example.sossafe.ui.components.GradientScreen
import com.example.sossafe.ui.components.LocationAccessBanner
import com.example.sossafe.ui.components.LocationConsentDialog
import com.example.sossafe.ui.components.OutlineButton
import com.example.sossafe.ui.components.PinVerifyDialog
import com.example.sossafe.ui.components.PrimaryButton
import com.example.sossafe.ui.components.ScreenTitle
import com.example.sossafe.ui.components.SosCard
import com.example.sossafe.ui.components.SosGoogleMap
import com.example.sossafe.ui.components.StatusChip
import com.example.sossafe.ui.components.VSpace
import com.example.sossafe.ui.components.safeDial
import com.example.sossafe.ui.theme.SosBrushes
import com.example.sossafe.ui.theme.SosColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ---------- Bước 1/2: chọn loại khẩn cấp ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EmergencyTypeScreen(
    app: AppState,
    onContinue: () -> Unit,
    liveLocation: LiveLocationUiState = LiveLocationUiState(),
    locationSettingsHelper: LocationSettingsHelper? = null,
    onRefreshLocation: suspend () -> Unit = {},
    onGrantLocationConsent: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsHelper = remember(context, locationSettingsHelper) {
        locationSettingsHelper ?: LocationSettingsHelper(context)
    }
    var showConsentDialog by remember { mutableStateOf(false) }
    val selectedContacts = app.selectedContacts()

    LaunchedEffect(Unit) {
        onRefreshLocation()
    }

    GradientScreen(scrollable = true) {
        VSpace(24)
        ScreenTitle("BƯỚC 1/2", "Chọn loại khẩn cấp", "Giúp người thân hiểu tình huống nhanh hơn")
        VSpace(16)

        EmergencyType.values().toList().chunked(3).forEach { rowItems ->
            Row(
                Modifier.fillMaxWidth().padding(bottom = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                rowItems.forEach { type ->
                    TypeTile(
                        type = type,
                        selected = app.selectedType == type,
                        modifier = Modifier.weight(1f),
                    ) { app.selectedType = type }
                }
            }
        }

        val selected = app.selectedType
        if (selected != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(SosBrushes.RedButton)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(selected.emoji, fontSize = 26.sp)
                Text(
                    "Đã chọn: ${selected.label}",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    modifier = Modifier.weight(1f).padding(start = 12.dp),
                )
                Text(
                    "Bỏ chọn",
                    color = SosColors.RedDark,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .clickable { app.selectedType = null }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            VSpace(12)
        }

        SosCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(MockData.USER_NAME.first().toString(), 0)
                Column(Modifier.padding(start = 14.dp)) {
                    Text("Vị trí hiện tại", color = SosColors.Ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = liveLocation.address ?: when {
                            liveLocation.currentLocation != null -> "Đã xác định tọa độ GPS"
                            liveLocation.permissionLevel == LocationPermissionLevel.NONE -> "Chưa cấp quyền vị trí"
                            else -> "Đang lấy vị trí hiện tại…"
                        },
                        color = SosColors.Muted,
                        fontSize = 15.sp,
                    )
                }
            }
        }

        VSpace(10)
        LocationAccessBanner(
            permissionLevel = liveLocation.permissionLevel,
            isGpsEnabled = liveLocation.isGpsEnabled,
            settingsHelper = settingsHelper,
            onPermissionOrGpsUpdated = {
                scope.launch { onRefreshLocation() }
            },
        )

        VSpace(12)
        SosCard(Modifier.fillMaxWidth()) {
            Text(
                "Người nhận cảnh báo (${selectedContacts.size}/${app.contacts.size})",
                color = SosColors.Ink,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
            )
            VSpace(8)
            if (app.contacts.isEmpty()) {
                Text(
                    "Chưa có liên hệ khẩn cấp nào. Vẫn có thể gửi sự kiện hoặc gọi khẩn cấp.",
                    color = SosColors.Muted,
                    fontSize = 14.sp,
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    app.contacts.sortedBy { it.priority }.forEach { contact ->
                        val picked = app.isRecipientSelected(contact.id)
                        val chipShape = RoundedCornerShape(50)
                        Text(
                            text = if (picked) "✓ ${contact.name}" else contact.name,
                            color = if (picked) SosColors.Navy else SosColors.Muted,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .clip(chipShape)
                                .background(if (picked) SosColors.BlueSoft else Color.White)
                                .border(
                                    1.dp,
                                    if (picked) SosColors.Navy else SosColors.CardBorder,
                                    chipShape,
                                )
                                .clickable { app.toggleRecipient(contact.id) }
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        VSpace(20)
        PrimaryButton(
            text = "Tiếp tục – gửi SOS",
            onClick = {
                if (!liveLocation.consent.granted) {
                    showConsentDialog = true
                } else {
                    onContinue()
                }
            },
            brush = SosBrushes.RedButton,
        )
        VSpace(16)
    }

    if (showConsentDialog) {
        LocationConsentDialog(
            onConsent = {
                showConsentDialog = false
                onGrantLocationConsent()
                onContinue()
            },
            onDecline = {
                showConsentDialog = false
                onContinue()
            },
            declineLabel = "Gửi SOS không kèm vị trí",
        )
    }
}

@Composable
private fun TypeTile(type: EmergencyType, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .height(104.dp)
            .clip(shape)
            .background(if (selected) SosColors.RedSoft else Color.White)
            .border(
                if (selected) 2.dp else 1.dp,
                if (selected) SosColors.Red else SosColors.CardBorder,
                shape,
            )
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(type.emoji, fontSize = 30.sp)
        VSpace(6)
        Text(type.label, color = SosColors.Ink, fontSize = 16.sp)
    }
}

// ---------- Đếm ngược ----------

@Composable
fun CountdownScreen(
    app: AppState,
    onFinished: () -> Unit,
    onCancelled: () -> Unit,
    sosState: SosSessionUiState = SosSessionUiState(),
    isPinConfigured: Boolean = false,
    verifyPin: suspend (String) -> PinVerifyResult = { PinVerifyResult.NotConfigured },
    onDuressCancel: () -> Unit = onFinished,
) {
    var secondsLeft by remember { mutableIntStateOf(app.countdownSeconds) }
    var showPin by remember { mutableStateOf(false) }
    var hasTriggered by remember { mutableStateOf(false) }
    val currentOnFinished by rememberUpdatedState(onFinished)

    fun triggerFinishedOnce() {
        if (!hasTriggered) {
            hasTriggered = true
            currentOnFinished()
        }
    }

    LaunchedEffect(Unit) {
        while (secondsLeft > 0 && !hasTriggered) {
            delay(1000)
            secondsLeft -= 1
        }
        triggerFinishedOnce()
    }

    GradientScreen(brush = SosBrushes.Countdown, scrollable = false) {
        VSpace(32)
        Row(Modifier.align(Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = Color.White.copy(alpha = 0.85f))
            Text(
                "TÔI AN TOÀN",
                color = SosColors.Ink,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Text(
            if (app.testMode) "Chế độ thử nghiệm – không gửi cảnh báo thật" else "Sẽ báo cho liên hệ SOS sau",
            color = SosColors.Ink.copy(alpha = 0.8f),
            fontSize = 16.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )

        VSpace(28)
        Box(Modifier.align(Alignment.CenterHorizontally).size(260.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.fillMaxSize().clip(CircleShape).background(Color.White.copy(alpha = 0.14f)))
            Box(Modifier.size(208.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.22f)))
            Box(
                modifier = Modifier.size(156.dp).clip(CircleShape).background(Color.White),
                contentAlignment = Alignment.Center,
            ) {
                Text("$secondsLeft", color = SosColors.RedDark, fontSize = 80.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        VSpace(24)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(Color.White.copy(alpha = 0.18f))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(52.dp).clip(CircleShape).border(2.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(MockData.USER_NAME.first().toString(), color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            }
            Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                Text("Người thân sẽ thấy", color = SosColors.Ink.copy(alpha = 0.8f), fontSize = 15.sp)
                Text("${MockData.USER_NAME} cần giúp đỡ", color = SosColors.Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Text("Chạm để xem chi tiết", color = SosColors.Ink.copy(alpha = 0.8f), fontSize = 15.sp)
            }
            // Mã OTP lấy từ phản hồi server khi tạo sự kiện SOS (liên quan SD10); không hiển thị mã giả
            Column(horizontalAlignment = Alignment.End) {
                Text("Mã OTP", color = SosColors.Ink.copy(alpha = 0.8f), fontSize = 14.sp)
                Text(
                    text = sosState.otpCode ?: "Đang lấy…",
                    color = SosColors.Ink,
                    fontSize = if (sosState.otpCode != null) 28.sp else 16.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }

        Spacer(Modifier.weight(1f))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlineButton(
                "Hủy SOS (cần PIN)",
                onClick = { showPin = true },
                modifier = Modifier.weight(1f),
                borderColor = Color.White,
                textColor = Color.White,
            )
            PrimaryButton(
                "Bỏ qua đếm ngược",
                onClick = { triggerFinishedOnce() },
                modifier = Modifier.weight(1f),
                color = Color(0xFF3B0A14),
            )
        }
        VSpace(16)
    }

    if (showPin) {
        PinVerifyDialog(
            title = "Nhập PIN để hủy SOS",
            subtitle = "Nhập PIN an toàn để dừng đếm ngược. Nếu sai PIN, đồng hồ vẫn tiếp tục đếm.",
            isPinConfigured = isPinConfigured,
            verifyPin = verifyPin,
            onDismiss = { showPin = false },
            onSafeVerified = {
                hasTriggered = true
                showPin = false
                onCancelled()
            },
            onDuressVerified = {
                hasTriggered = true
                showPin = false
                onDuressCancel()
            },
        )
    }
}

// ---------- Đã gửi cảnh báo ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SentScreen(
    app: AppState,
    onCancel: () -> Unit,
    sosState: SosSessionUiState = SosSessionUiState(),
    onRetrySos: () -> Unit = {},
    liveLocation: LiveLocationUiState = LiveLocationUiState(),
    locationSettingsHelper: LocationSettingsHelper? = null,
    onRefreshLocation: suspend () -> Unit = {},
    onOpenDetail: ((String) -> Unit)? = null,
    audioState: AudioEvidenceUiState = AudioEvidenceUiState(),
    isPinConfigured: Boolean = false,
    verifyPin: suspend (String) -> PinVerifyResult = { PinVerifyResult.NotConfigured },
    onDuressCancel: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsHelper = remember(context, locationSettingsHelper) {
        locationSettingsHelper ?: LocationSettingsHelper(context)
    }
    var dialWarning by remember { mutableStateOf<String?>(null) }
    var showCancelPinDialog by remember { mutableStateOf(false) }

    val heading = when {
        sosState.phase == SosEventPhase.CREATING -> "Đang gửi cảnh báo…"
        sosState.phase == SosEventPhase.ENDING -> "Đang kết thúc cảnh báo…"
        sosState.phase == SosEventPhase.QUEUED_OFFLINE -> "Đã lưu vào hàng đợi"
        sosState.phase == SosEventPhase.FAILED -> "Chưa gửi được SOS"
        app.testMode -> "Hoàn tất thử nghiệm"
        else -> "Đã báo cho gia đình"
    }

    Column(Modifier.fillMaxSize()) {
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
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
            if (liveLocation.isSharingActive) {
                StatusChip(
                    text = "● Đang chia sẻ vị trí trực tiếp",
                    fg = SosColors.RedText,
                    bg = SosColors.RedSoft,
                    modifier = Modifier.align(Alignment.TopStart).padding(16.dp),
                )
            }
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
                .background(Color.White)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(SosColors.BlueSoft),
                    contentAlignment = Alignment.Center,
                ) {
                    if (sosState.isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            color = SosColors.Navy,
                            strokeWidth = 3.dp,
                        )
                    } else {
                        Icon(Icons.Filled.Check, contentDescription = null, tint = SosColors.Navy)
                    }
                }
                val otpDisplay = when {
                    sosState.otpCode != null -> "OTP · ${sosState.otpCode}"
                    sosState.phase == SosEventPhase.QUEUED_OFFLINE -> "OTP · Chờ đồng bộ"
                    sosState.phase == SosEventPhase.CREATING -> "OTP · Đang lấy mã…"
                    else -> "OTP · Chưa cấp"
                }
                StatusChip(
                    text = otpDisplay,
                    fg = if (sosState.otpCode != null) SosColors.Navy else SosColors.Muted,
                    bg = SosColors.BlueSoft,
                )
            }
            VSpace(12)
            Text(
                heading,
                color = SosColors.Ink,
                fontSize = 28.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            VSpace(12)

            if (app.testMode) {
                Text(
                    "✔ Chế độ thử nghiệm – không gửi cảnh báo thật",
                    color = SosColors.Green,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }

            when (sosState.phase) {
                SosEventPhase.CREATING -> {
                    Text("Đang kết nối máy chủ SOS và xác nhận người nhận…", color = SosColors.Muted, fontSize = 16.sp)
                }

                SosEventPhase.QUEUED_OFFLINE -> {
                    StatusChip(
                        "NGOẠI TUYẾN · ${sosState.pendingOutboxCount} yêu cầu chờ đồng bộ",
                        SosColors.Orange,
                        SosColors.OrangeSoft,
                    )
                    VSpace(8)
                    Text(
                        sosState.errorMessage
                            ?: "Mất mạng – yêu cầu SOS đã lưu vào hàng đợi và sẽ tự gửi khi có mạng.",
                        color = SosColors.Orange,
                        fontSize = 15.sp,
                    )
                }

                SosEventPhase.FAILED -> {
                    Text(
                        sosState.errorMessage ?: "Không thể tạo sự kiện SOS. Vui lòng thử lại.",
                        color = SosColors.RedText,
                        fontSize = 15.sp,
                    )
                    VSpace(10)
                    PrimaryButton("Thử gửi lại", onRetrySos, brush = SosBrushes.RedButton)
                }

                else -> {
                    if (!app.testMode) {
                        Text("✔ Yêu cầu cảnh báo đã được ghi nhận", color = SosColors.Green, fontSize = 17.sp)
                        VSpace(6)
                        Text("✔ Đang theo dõi trạng thái người nhận", color = SosColors.Green, fontSize = 17.sp)
                    }
                }
            }

            if (sosState.recipients.isNotEmpty()) {
                VSpace(12)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    sosState.recipients.forEach { recipient ->
                        val (fg, bg) = recipient.status.colors()
                        StatusChip("${recipient.name} · ${recipient.statusLabel}", fg, bg)
                    }
                }
            }

            if (sosState.smsNotice != null) {
                VSpace(10)
                Text(sosState.smsNotice, color = SosColors.Muted, fontSize = 14.sp)
            }
            val fallbackSmsIntent = sosState.smsFallbackIntent
            if (fallbackSmsIntent != null && !app.testMode) {
                VSpace(8)
                OutlineButton(
                    text = "Mở ứng dụng Tin nhắn để gửi SMS thủ công",
                    onClick = { runCatching { context.startActivity(fallbackSmsIntent) } },
                    borderColor = SosColors.Navy,
                    textColor = SosColors.Navy,
                    height = 46.dp,
                )
            }

            if (audioState.isRecording) {
                VSpace(10)
                StatusChip(
                    text = "🎙 Đang ghi âm bằng chứng (mã hóa) · ${audioState.elapsedSeconds}s",
                    fg = SosColors.RedText,
                    bg = SosColors.RedSoft,
                )
            } else if (audioState.lastNotice != null) {
                VSpace(8)
                Text(audioState.lastNotice, color = SosColors.Muted, fontSize = 13.sp)
            }

            if (liveLocation.consent.granted) {
                VSpace(10)
                LocationAccessBanner(
                    permissionLevel = liveLocation.permissionLevel,
                    isGpsEnabled = liveLocation.isGpsEnabled,
                    settingsHelper = settingsHelper,
                    onPermissionOrGpsUpdated = {
                        scope.launch { onRefreshLocation() }
                    },
                )
            }

            VSpace(12)
            Text(
                "Đã gửi ≠ Đã chuyển phát ≠ Đã xác nhận. Chỉ hiện “Đã xác nhận” khi người nhận bấm hỗ trợ. Mất mạng? Gọi 113 hoặc 115 ngay.",
                color = SosColors.Muted,
                fontSize = 14.sp,
            )

            if (dialWarning != null) {
                VSpace(8)
                Text(dialWarning ?: "", color = SosColors.RedText, fontSize = 14.sp)
            }

            VSpace(16)
            val activeId = sosState.activeEventId
            if (activeId != null && onOpenDetail != null) {
                OutlineButton(
                    text = "Xem chi tiết sự kiện",
                    onClick = { onOpenDetail(activeId) },
                    borderColor = SosColors.Navy,
                    textColor = SosColors.Navy,
                    height = 48.dp,
                )
                VSpace(10)
            }
            PrimaryButton(
                text = if (app.testMode) "Gọi 113 (bị chặn ở chế độ thử)" else "Gọi 113",
                onClick = {
                    context.safeDial("113", app.testMode) { dialWarning = it }
                },
                brush = SosBrushes.RedButton,
            )
            VSpace(12)
            OutlineButton(
                text = if (sosState.phase == SosEventPhase.ENDING) "Đang hủy cảnh báo…" else "Hủy cảnh báo – Tôi đã an toàn",
                onClick = {
                    if (sosState.phase != SosEventPhase.ENDING) {
                        showCancelPinDialog = true
                    }
                },
            )
        }
    }

    if (showCancelPinDialog) {
        PinVerifyDialog(
            title = "Xác thực hủy cảnh báo SOS",
            subtitle = "Nhập PIN an toàn để kết thúc sự kiện SOS và báo với người thân rằng bạn đã an toàn.",
            isPinConfigured = isPinConfigured,
            verifyPin = verifyPin,
            onDismiss = { showCancelPinDialog = false },
            onSafeVerified = {
                showCancelPinDialog = false
                onCancel()
            },
            onDuressVerified = {
                showCancelPinDialog = false
                onDuressCancel()
            },
        )
    }
}

private fun DeliveryStatus.colors(): Pair<Color, Color> = chipColors()
