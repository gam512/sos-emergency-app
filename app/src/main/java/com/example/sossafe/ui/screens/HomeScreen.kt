package com.example.sossafe.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sossafe.AppState
import com.example.sossafe.Contact
import com.example.sossafe.ui.components.AddAvatar
import com.example.sossafe.ui.components.Avatar
import com.example.sossafe.ui.components.GradientScreen
import com.example.sossafe.ui.components.SosCard
import com.example.sossafe.ui.components.SosSwitch
import com.example.sossafe.ui.components.VSpace
import com.example.sossafe.ui.theme.SosColors
import kotlinx.coroutines.launch

private const val HOLD_MS = 2000

@Composable
fun HomeScreen(
    app: AppState,
    contacts: List<Contact>,
    onSosActivated: () -> Unit,
    onOpenHistory: () -> Unit,
    onSeeAllContacts: () -> Unit,
    onAddContact: () -> Unit,
) {
    val userName = app.userProfile?.fullName
        ?.takeIf { it.isNotBlank() }
        ?: "Người dùng"

    val avatarLetter = userName.firstOrNull()
        ?.uppercaseChar()?.toString() ?: "?"
    GradientScreen(scrollable = false) {
        VSpace(16)

        // Lời chào + chuông thông báo
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(CircleShape)
                    .background(SosColors.BlueSoft)
                    .border(2.dp, SosColors.Navy, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    avatarLetter,
                    color = SosColors.Navy,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                )
            }
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(
                    buildAnnotatedString {
                        append("Chào ")
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
                            append(userName)
                        }
                    },
                    color = SosColors.Ink,
                    fontSize = 26.sp,
                )
                Text("● Bạn đang trực tuyến", color = SosColors.Green, fontSize = 15.sp)
            }
            BellButton(count = 2, onClick = onOpenHistory)
        }

        VSpace(16)

        // Chế độ thử nghiệm
        SosCard(Modifier.fillMaxWidth()) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Chế độ thử nghiệm", color = SosColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                SosSwitch(app.testMode) { app.testMode = it }
            }
        }

        VSpace(12)

        // Liên hệ khẩn cấp
        SosCard(Modifier.fillMaxWidth()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = SosColors.Ink, fontSize = 20.sp)) {
                            append("Liên hệ khẩn cấp")
                        }
                        withStyle(SpanStyle(color = SosColors.Muted, fontSize = 15.sp)) {
                            append(" · ${contacts.size} người")
                        }
                    },
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Xem tất cả",
                    color = SosColors.Navy,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(onClick = onSeeAllContacts),
                )
            }
            VSpace(12)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                contacts.take(3).forEachIndexed { index, contact ->
                    Avatar(contact.name.first().toString(), index)
                }
                AddAvatar(onClick = onAddContact)
            }
        }

        // Nút SOS ở giữa
        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
            SosButton(onActivated = onSosActivated)
        }

        Text(
            "Nhấn giữ 2 giây · Chúng tôi luôn ở bên bạn",
            color = SosColors.Ink,
            fontSize = 16.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        VSpace(12)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            SosCard(Modifier.weight(1f)) {
                Text("Vòng tròn gia đình", color = SosColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Đang chia sẻ vị trí", color = SosColors.Green, fontSize = 14.sp)
            }
            SosCard(Modifier.weight(1f)) {
                Text("Pin 85%", color = SosColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Bảo vệ luôn bật", color = SosColors.Green, fontSize = 14.sp)
            }
        }
        VSpace(16)
    }
}

@Composable
private fun BellButton(count: Int, onClick: () -> Unit) {
    Box {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(CircleShape)
                .background(Color.White)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Outlined.Notifications, contentDescription = "Thông báo", tint = SosColors.Ink)
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(22.dp)
                .clip(CircleShape)
                .background(SosColors.Red),
            contentAlignment = Alignment.Center,
        ) {
            Text("$count", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
    }
}

/** Nút SOS: phải nhấn giữ đủ 2 giây mới kích hoạt, có vòng tiến trình chạy quanh nút. */
@Composable
private fun SosButton(onActivated: () -> Unit) {
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val currentOnActivated by rememberUpdatedState(onActivated)

    Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxSize().clip(CircleShape).background(SosColors.Red.copy(alpha = 0.12f)))
        Box(Modifier.size(196.dp).clip(CircleShape).background(SosColors.Red.copy(alpha = 0.22f)))
        Box(
            modifier = Modifier
                .size(150.dp)
                .clip(CircleShape)
                .background(Brush.radialGradient(listOf(Color(0xFFF87171), Color(0xFFC81E4B))))
                .pointerInput(Unit) {
                    detectTapGestures(onPress = {
                        val job = scope.launch {
                            progress.snapTo(0f)
                            progress.animateTo(1f, tween(HOLD_MS, easing = LinearEasing))
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnActivated()
                        }
                        tryAwaitRelease()
                        job.cancel()
                        scope.launch { progress.snapTo(0f) }
                    })
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("SOS", color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.ExtraBold)
        }
        Canvas(Modifier.size(162.dp)) {
            val stroke = 8.dp.toPx()
            drawArc(
                color = Color.White,
                startAngle = -90f,
                sweepAngle = 360f * progress.value,
                useCenter = false,
                topLeft = Offset(stroke / 2, stroke / 2),
                size = Size(this.size.width - stroke, this.size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round),
            )
        }
    }
}
