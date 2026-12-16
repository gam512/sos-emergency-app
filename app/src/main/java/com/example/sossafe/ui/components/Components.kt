package com.example.sossafe.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sossafe.core.safety.EmergencyNumberGuard
import com.example.sossafe.core.safety.PhoneGuardDecision
import com.example.sossafe.ui.theme.SosBrushes
import com.example.sossafe.ui.theme.SosColors

// ---------- Tiện ích ----------

fun Context.dial(number: String) {
    try {
        startActivity(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")))
    } catch (e: Exception) {
        // Thiết bị không có ứng dụng gọi điện (ví dụ máy ảo)
    }
}

/**
 * Gọi điện có bảo vệ [EmergencyNumberGuard]: khi [isTestMode] = true sẽ chặn tuyệt đối
 * việc quay số khẩn cấp thật (113/114/115) và số người thân thật.
 */
fun Context.safeDial(
    number: String,
    isTestMode: Boolean,
    onBlocked: (String) -> Unit = {},
) {
    when (val decision = EmergencyNumberGuard.evaluateDialTarget(number, isTestMode)) {
        is PhoneGuardDecision.Allowed -> dial(decision.normalizedNumber)
        is PhoneGuardDecision.Blocked -> onBlocked(decision.reason.userMessage)
    }
}

fun Context.openMap(address: String) {
    try {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=" + Uri.encode(address))))
    } catch (e: Exception) {
        // Chưa cài ứng dụng bản đồ
    }
}

fun maskPhone(phone: String): String =
    if (phone.length < 6) phone else "${phone.take(2)}•• ••• ${phone.takeLast(3)}"

@Composable
fun VSpace(dp: Int) = Spacer(Modifier.height(dp.dp))

// ---------- Khung màn hình ----------

@Composable
fun GradientScreen(
    modifier: Modifier = Modifier,
    brush: Brush = SosBrushes.Background,
    horizontalPadding: Dp = 20.dp,
    scrollable: Boolean = true,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scroll = rememberScrollState()
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(brush)
            .statusBarsPadding()
            .then(if (scrollable) Modifier.verticalScroll(scroll) else Modifier)
            .padding(horizontal = horizontalPadding),
        content = content,
    )
}

@Composable
fun ScreenTitle(overline: String, title: String, subtitle: String? = null) {
    Column {
        Text(
            overline,
            color = SosColors.Muted,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
        )
        Text(title, color = SosColors.Ink, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold)
        if (subtitle != null) {
            Text(subtitle, color = SosColors.Muted, fontSize = 17.sp)
        }
    }
}

@Composable
fun SectionLabel(text: String) {
    Text(
        text,
        color = SosColors.Muted,
        fontSize = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.5.sp,
    )
}

// ---------- Card, nút, chip ----------

@Composable
fun SosCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(Color.White)
            .border(1.dp, SosColors.CardBorder, shape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(16.dp),
        content = content,
    )
}

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    brush: Brush? = null,
    color: Color = SosColors.Navy,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(22.dp))
            .then(if (brush != null) Modifier.background(brush) else Modifier.background(color))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun OutlineButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    borderColor: Color = SosColors.Border,
    textColor: Color = SosColors.Ink,
    height: Dp = 56.dp,
) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(shape)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = textColor, fontSize = 16.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun StatusChip(text: String, fg: Color, bg: Color, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(50)
    Text(
        text,
        color = fg,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        modifier = modifier
            .clip(shape)
            .background(bg)
            .border(1.dp, fg.copy(alpha = 0.35f), shape)
            .padding(horizontal = 14.dp, vertical = 8.dp),
    )
}

@Composable
fun SosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Color.White,
            checkedTrackColor = SosColors.Toggle,
            checkedBorderColor = SosColors.Toggle,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = SosColors.ToggleOff,
            uncheckedBorderColor = SosColors.ToggleOff,
        ),
    )
}

// ---------- Avatar ----------

private val avatarStyles = listOf(
    SosColors.Green to SosColors.GreenSoft,
    Color(0xFF2563EB) to SosColors.BlueSoft,
    SosColors.Orange to SosColors.OrangeSoft,
)

@Composable
fun Avatar(initial: String, index: Int, size: Dp = 52.dp) {
    val (fg, bg) = avatarStyles[index % avatarStyles.size]
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .background(bg)
            .border(2.dp, fg, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            initial,
            color = fg,
            fontWeight = FontWeight.ExtraBold,
            fontSize = (size.value * 0.36f).sp,
        )
    }
}

@Composable
fun AddAvatar(onClick: () -> Unit, size: Dp = 52.dp) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .drawBehind {
                drawCircle(
                    color = SosColors.ToggleOff,
                    radius = this.size.minDimension / 2 - 2f,
                    style = Stroke(width = 3f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 10f))),
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Text("+", color = SosColors.Muted, fontSize = 20.sp)
    }
}

// ---------- Logo khiên ----------

@Composable
fun ShieldLogo(size: Dp = 64.dp) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val path = Path().apply {
            moveTo(w * 0.5f, 0f)
            lineTo(w * 0.95f, h * 0.15f)
            lineTo(w * 0.95f, h * 0.5f)
            cubicTo(w * 0.95f, h * 0.8f, w * 0.7f, h * 0.95f, w * 0.5f, h)
            cubicTo(w * 0.3f, h * 0.95f, w * 0.05f, h * 0.8f, w * 0.05f, h * 0.5f)
            lineTo(w * 0.05f, h * 0.15f)
            close()
        }
        drawPath(path, SosColors.Red)
        drawCircle(Color.White, radius = w * 0.14f, center = Offset(w * 0.5f, h * 0.42f))
    }
}

// ---------- Header màn hình đăng nhập / đăng ký / thêm liên hệ ----------

@Composable
fun AuthHeader(
    subtitle: String,
    title: String? = null,
    subtitleStrong: Boolean = false,
    icon: @Composable () -> Unit = { ShieldLogo() },
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 40.dp, bottomEnd = 40.dp))
            .background(SosBrushes.Header)
            .statusBarsPadding()
            .padding(top = 28.dp, bottom = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        icon()
        VSpace(12)
        Text(
            subtitle,
            color = Color.White.copy(alpha = if (subtitleStrong) 1f else 0.8f),
            fontSize = if (subtitleStrong) 20.sp else 16.sp,
            fontWeight = if (subtitleStrong) FontWeight.Bold else FontWeight.Normal,
        )
        if (title != null) {
            Text(title, color = Color.White, fontSize = 40.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------- Ô nhập liệu ----------

@Composable
fun sosFieldColors() = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = SosColors.Field,
    unfocusedContainerColor = SosColors.Field,
    focusedBorderColor = SosColors.Navy,
    unfocusedBorderColor = SosColors.Border,
)

@Composable
fun LabeledField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
) {
    Column(modifier) {
        Text(label, color = SosColors.Muted, fontWeight = FontWeight.SemiBold, fontSize = 15.sp)
        VSpace(8)
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            placeholder = { Text(placeholder, color = Color(0xFF8A94A6)) },
            singleLine = true,
            shape = RoundedCornerShape(20.dp),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType),
            colors = sosFieldColors(),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

// ---------- Nhóm cài đặt ----------

@Composable
fun SettingsGroup(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(Color.White)
            .border(1.dp, SosColors.CardBorder, shape),
        content = content,
    )
}

@Composable
fun SettingRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    showDivider: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: @Composable () -> Unit,
) {
    Column {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SosColors.IconBox),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = SosColors.Navy)
            }
            Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                Text(title, color = SosColors.Ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text(subtitle, color = SosColors.Muted, fontSize = 14.sp)
            }
            trailing()
        }
        if (showDivider) HorizontalDivider(color = SosColors.CardBorder)
    }
}

// ---------- Bản đồ giả (thay bằng Google Maps / OSM khi làm thật) ----------

@Composable
fun MapPlaceholder(
    modifier: Modifier = Modifier,
    showPath: Boolean = false,
    markerAt: Alignment = Alignment.Center,
    markerLabel: String? = null,
) {
    Box(modifier.background(Color(0xFFDDE5F0))) {
        Canvas(Modifier.fillMaxSize()) {
            val w = this.size.width
            val h = this.size.height
            val road = Color.White
            val stroke = 22f
            drawLine(road, Offset(0f, h * 0.25f), Offset(w, h * 0.30f), stroke)
            drawLine(road, Offset(0f, h * 0.80f), Offset(w, h * 0.78f), stroke)
            drawLine(road, Offset(w * 0.28f, 0f), Offset(w * 0.30f, h), stroke)
            drawLine(road, Offset(w * 0.75f, 0f), Offset(w * 0.72f, h), stroke)
            if (showPath) {
                val path = Path().apply {
                    moveTo(w * 0.18f, h * 0.95f)
                    cubicTo(w * 0.30f, h * 0.60f, w * 0.55f, h * 0.65f, w * 0.78f, h * 0.22f)
                }
                drawPath(
                    path,
                    SosColors.Green,
                    style = Stroke(width = 8f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(22f, 16f))),
                )
            }
        }
        MapMarker(Modifier.align(markerAt), markerLabel)
    }
}

@Composable
private fun BoxScope.MapMarkerHalo() {
    Box(
        Modifier
            .size(110.dp)
            .clip(CircleShape)
            .background(SosColors.Green.copy(alpha = 0.15f))
            .align(Alignment.Center),
    )
}

@Composable
private fun MapMarker(modifier: Modifier, label: String?) {
    Box(modifier, contentAlignment = Alignment.Center) {
        MapMarkerHalo()
        if (label != null) {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(SosColors.Green)
                    .border(3.dp, Color.White, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
            }
        } else {
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE6ECF8))
                    .border(4.dp, Color.White, CircleShape),
            )
        }
    }
}

