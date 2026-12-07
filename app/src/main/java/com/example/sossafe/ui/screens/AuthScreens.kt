package com.example.sossafe.ui.screens

import android.Manifest
import android.os.Build
import android.util.Patterns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sossafe.ui.components.AuthHeader
import com.example.sossafe.ui.components.GradientScreen
import com.example.sossafe.ui.components.LabeledField
import com.example.sossafe.ui.components.OutlineButton
import com.example.sossafe.ui.components.PrimaryButton
import com.example.sossafe.ui.components.SosCard
import com.example.sossafe.ui.components.VSpace
import com.example.sossafe.ui.theme.SosBrushes
import com.example.sossafe.ui.theme.SosColors

// ---------- Khung chung cho Đăng nhập / Đăng ký ----------

@Composable
private fun AuthScaffold(
    subtitle: String,
    title: String,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(SosBrushes.Background)
            .verticalScroll(rememberScrollState()),
    ) {
        AuthHeader(subtitle = subtitle, title = title)
        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@Composable
private fun OrDivider() {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Text("hoặc", color = SosColors.Muted, fontSize = 16.sp)
    }
}

@Composable
private fun SocialButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .height(56.dp)
            .clip(shape)
            .background(Color.White)
            .border(1.dp, SosColors.CardBorder, shape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = SosColors.Ink, fontSize = 17.sp)
    }
}

@Composable
private fun SocialRow() {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        // TODO: tích hợp Google Sign-In (Credential Manager) và Facebook Login
        SocialButton("Google", Modifier.weight(1f)) {}
        SocialButton("Facebook", Modifier.weight(1f)) {}
    }
}

@Composable
private fun BottomLink(prefix: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center) {
        Text(prefix, color = SosColors.Muted, fontSize = 17.sp)
        Text(
            action,
            color = SosColors.Navy,
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable(onClick = onClick),
        )
    }
}

// ---------- Đăng nhập ----------

@Composable
fun LoginScreen(onLogin: () -> Unit, onGoRegister: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }

    AuthScaffold(subtitle = "Chào mừng trở lại – bạn không đơn độc", title = "Đăng nhập") {
        LabeledField("Email", email, { email = it }, "ban@email.com", keyboardType = KeyboardType.Email)
        LabeledField("Mật khẩu", password, { password = it }, "Nhập mật khẩu", password = true)
        Text(
            "Quên mật khẩu?",
            color = SosColors.Navy,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.End)
                .clickable { /* TODO: màn hình khôi phục mật khẩu */ },
        )
        // TODO: gọi API POST /login rồi mới chuyển màn hình
        PrimaryButton("Đăng nhập", onLogin)
        OrDivider()
        SocialRow()
        BottomLink("Chưa có tài khoản? ", "Đăng ký", onGoRegister)
    }
}

// ---------- Đăng ký ----------

@Composable
fun RegisterScreen(onRegistered: () -> Unit, onGoLogin: () -> Unit) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AuthScaffold(subtitle = "Tạo vòng tròn an toàn của bạn", title = "Đăng ký") {
        LabeledField("Email", email, { email = it }, "ban@email.com", keyboardType = KeyboardType.Email)
        LabeledField("Mật khẩu", password, { password = it }, "Tối thiểu 8 ký tự", password = true)
        LabeledField("Nhập lại mật khẩu", confirm, { confirm = it }, "Nhập lại mật khẩu", password = true)
        if (error != null) {
            Text(error ?: "", color = SosColors.RedText, fontSize = 14.sp)
        }
        PrimaryButton("Tạo tài khoản", {
            error = when {
                !Patterns.EMAIL_ADDRESS.matcher(email).matches() -> "Email không hợp lệ"
                password.length < 8 -> "Mật khẩu tối thiểu 8 ký tự"
                password != confirm -> "Mật khẩu nhập lại không khớp"
                else -> null
            }
            // TODO: gọi API POST /register
            if (error == null) onRegistered()
        })
        OrDivider()
        SocialRow()
        BottomLink("Đã có tài khoản? ", "Đăng nhập", onGoLogin)
    }
}

// ---------- Xin quyền vị trí và thông báo ----------

@Composable
fun PermissionScreen(onDone: () -> Unit) {
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { onDone() }

    GradientScreen(horizontalPadding = 24.dp, scrollable = false) {
        VSpace(96)
        Box(
            modifier = Modifier
                .align(Alignment.CenterHorizontally)
                .size(140.dp)
                .clip(CircleShape)
                .background(SosColors.GreenSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.LocationOn, contentDescription = null, tint = SosColors.Green, modifier = Modifier.size(64.dp))
        }
        VSpace(32)
        Text(
            "Cho phép truy cập vị trí",
            color = SosColors.Ink,
            fontSize = 30.sp,
            fontWeight = FontWeight.ExtraBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        VSpace(12)
        Text(
            "SOS Safe chỉ lấy vị trí khi bạn gửi SOS hoặc bật chia sẻ, để người thân biết bạn đang ở đâu.",
            color = SosColors.Muted,
            fontSize = 18.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        VSpace(24)
        SosCard(Modifier.fillMaxWidth()) {
            Text("Bạn cũng cần bật thông báo để nhận trạng thái gửi SOS.", color = SosColors.Muted, fontSize = 17.sp)
        }
        Box(Modifier.weight(1f))
        PrimaryButton("Cho phép", {
            val permissions = buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION)
                add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }
            launcher.launch(permissions.toTypedArray())
        })
        VSpace(12)
        OutlineButton("Để sau", onDone)
        VSpace(12)
        Text(
            "Bạn có thể đổi trong Cài đặt bất cứ lúc nào.",
            color = SosColors.Muted,
            fontSize = 15.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        VSpace(24)
    }
}
