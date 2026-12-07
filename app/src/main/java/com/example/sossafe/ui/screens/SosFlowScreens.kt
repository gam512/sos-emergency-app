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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AlertDialog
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
import com.example.sossafe.ui.components.Avatar
import com.example.sossafe.ui.components.GradientScreen
import com.example.sossafe.ui.components.MapPlaceholder
import com.example.sossafe.ui.components.OutlineButton
import com.example.sossafe.ui.components.PrimaryButton
import com.example.sossafe.ui.components.ScreenTitle
import com.example.sossafe.ui.components.SosCard
import com.example.sossafe.ui.components.StatusChip
import com.example.sossafe.ui.components.VSpace
import com.example.sossafe.ui.components.dial
import com.example.sossafe.ui.theme.SosBrushes
import com.example.sossafe.ui.theme.SosColors
import kotlinx.coroutines.delay

// ---------- Bước 1/2: chọn loại khẩn cấp ----------

@Composable
fun EmergencyTypeScreen(app: AppState, onContinue: () -> Unit) {
    GradientScreen(scrollable = false) {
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
                    Text(MockData.ADDRESS, color = SosColors.Muted, fontSize = 15.sp)
                }
            }
        }

        Spacer(Modifier.weight(1f))
        PrimaryButton("Tiếp tục – gửi SOS", onContinue, brush = SosBrushes.RedButton)
        VSpace(16)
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
fun CountdownScreen(app: AppState, onFinished: () -> Unit, onCancelled: () -> Unit) {
    var secondsLeft by remember { mutableIntStateOf(app.countdownSeconds) }
    var showPin by remember { mutableStateOf(false) }
    val currentOnFinished by rememberUpdatedState(onFinished)

    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            delay(1000)
            secondsLeft -= 1
        }
        currentOnFinished()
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
            // TODO: mã OTP do server cấp khi tạo sự kiện SOS (xem SD10)
            Column(horizontalAlignment = Alignment.End) {
                Text("Mã OTP", color = SosColors.Ink.copy(alpha = 0.8f), fontSize = 14.sp)
                Text("8547", color = SosColors.Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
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
                onClick = onFinished,
                modifier = Modifier.weight(1f),
                color = Color(0xFF3B0A14),
            )
        }
        VSpace(16)
    }

    if (showPin) {
        PinDialog(onDismiss = { showPin = false }, onCorrect = onCancelled)
    }
}

@Composable
private fun PinDialog(onDismiss: () -> Unit, onCorrect: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var wrong by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nhập PIN để hủy SOS") },
        text = {
            Column {
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        pin = it.filter { c -> c.isDigit() }.take(6)
                        wrong = false
                    },
                    singleLine = true,
                    isError = wrong,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                )
                if (wrong) {
                    Text("PIN sai, tiếp tục đếm ngược", color = SosColors.RedText, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { if (pin == MockData.DEMO_PIN) onCorrect() else wrong = true }) {
                Text("Xác nhận")
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Đóng") } },
    )
}

// ---------- Đã gửi cảnh báo ----------

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SentScreen(app: AppState, onCancel: () -> Unit) {
    val context = LocalContext.current

    Column(Modifier.fillMaxSize()) {
        MapPlaceholder(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            markerLabel = MockData.USER_NAME.first().toString(),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp))
                .background(Color.White)
                .padding(24.dp),
        ) {
            Box(
                modifier = Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(SosColors.BlueSoft),
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Check, contentDescription = null, tint = SosColors.Navy)
            }
            VSpace(12)
            Text(
                if (app.testMode) "Hoàn tất thử nghiệm" else "Đã báo cho gia đình",
                color = SosColors.Ink,
                fontSize = 30.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            VSpace(12)

            if (app.testMode) {
                Text("✔ Không có cảnh báo thật nào được gửi", color = SosColors.Green, fontSize = 18.sp)
            } else {
                Text("✔ Tin nhắn cảnh báo đã được gửi", color = SosColors.Green, fontSize = 18.sp)
                VSpace(6)
                Text("✔ Vị trí của bạn đã được chia sẻ", color = SosColors.Green, fontSize = 18.sp)
                VSpace(12)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    MockData.deliveries.forEach { (name, status) ->
                        val (fg, bg) = status.colors()
                        StatusChip("$name · ${status.label}", fg, bg)
                    }
                }
                VSpace(12)
                Text(
                    "Chỉ hiện “Đã nhận” khi máy chủ xác nhận. Mất mạng? Gọi 113 hoặc 115 ngay.",
                    color = SosColors.Muted,
                    fontSize = 15.sp,
                )
            }

            VSpace(20)
            PrimaryButton("Gọi 113", { context.dial("113") }, brush = SosBrushes.RedButton)
            VSpace(12)
            OutlineButton("Hủy cảnh báo – Tôi đã an toàn", onCancel)
        }
    }
}

private fun DeliveryStatus.colors(): Pair<Color, Color> = when (this) {
    DeliveryStatus.RECEIVED -> SosColors.Green to SosColors.GreenSoft
    DeliveryStatus.SENDING -> SosColors.Orange to SosColors.OrangeSoft
    DeliveryStatus.FAILED -> SosColors.RedText to SosColors.RedSoft
}
