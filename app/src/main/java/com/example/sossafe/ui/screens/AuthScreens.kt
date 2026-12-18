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
import androidx.compose.runtime.rememberCoroutineScope
import com.example.sossafe.data.remote.AuthApiService
import com.example.sossafe.data.remote.RegisterRequestDto
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import com.example.sossafe.data.remote.LoginRequestDto
import com.example.sossafe.core.contract.AuthTokenProvider
import com.example.sossafe.core.contract.AuthTokens
import com.example.sossafe.data.remote.ForgotPasswordRequestDto
import com.example.sossafe.data.remote.ResetPasswordRequestDto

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
fun LoginScreen(
    authApiService: AuthApiService,
    authTokenProvider: AuthTokenProvider,
    onLogin: () -> Unit,
    onGoRegister: () -> Unit,
    onGoForgotPassword: () -> Unit = {}
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    AuthScaffold(
        subtitle = "Chào mừng trở lại – bạn không đơn độc",
        title = "Đăng nhập"
    ) {
        LabeledField(
            "Email",
            email,
            { email = it },
            "ban@email.com",
            keyboardType = KeyboardType.Email
        )

        LabeledField(
            "Mật khẩu",
            password,
            { password = it },
            "Nhập mật khẩu",
            password = true
        )

        Text(
            "Quên mật khẩu?",
            color = SosColors.Navy,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.End)
                .clickable {
                    if (!isLoading) {
                        onGoForgotPassword()
                    }
                }
        )

        if (error != null) {
            Text(
                error ?: "",
                color = SosColors.RedText,
                fontSize = 14.sp
            )
        }

        PrimaryButton(
            if (isLoading) "Đang đăng nhập..." else "Đăng nhập",
            {
                if (!isLoading) {
                    error = when {
                        email.isBlank() ->
                            "Vui lòng nhập email"

                        !Patterns.EMAIL_ADDRESS
                            .matcher(email.trim()).matches() ->
                            "Email không hợp lệ"

                        password.isBlank() ->
                            "Vui lòng nhập mật khẩu"

                        else -> null
                    }

                    if (error == null) {
                        isLoading = true

                        scope.launch {
                            try {
                                val response = authApiService.login(
                                    LoginRequestDto(
                                        email = email.trim(),
                                        password = password
                                    )
                                )

                                val body = response.body()
                                val token = body?.token

                                if (
                                    response.isSuccessful &&
                                    body?.success == true &&
                                    !token.isNullOrBlank()
                                ) {
                                    authTokenProvider.saveTokens(
                                        AuthTokens(
                                            accessToken = token,
                                            refreshToken = ""
                                        )
                                    )

                                    onLogin()
                                } else {
                                    error = when (response.code()) {
                                        400, 401, 403 ->
                                            "Email hoặc mật khẩu không chính xác"

                                        else -> body?.message
                                            ?: "Đăng nhập thất bại"
                                    }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = "Không thể kết nối hoặc xử lý phản hồi từ máy chủ"
                            } finally {
                                isLoading = false
                            }
                        }
                    }
                }
            }
        )

        OrDivider()
        SocialRow()

        BottomLink(
            "Chưa có tài khoản? ",
            "Đăng ký",
            onGoRegister
        )
    }
}


// ---------- Đăng ký ----------


@Composable
fun RegisterScreen(
    authApiService: AuthApiService,
    onRegistered: () -> Unit,
    onGoLogin: () -> Unit
) {
    var fullName by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var isLoading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    AuthScaffold(
        subtitle = "Tạo vòng tròn an toàn của bạn",
        title = "Đăng ký"
    ) {
        LabeledField(
            "Họ và tên",
            fullName,
            { fullName = it },
            "Nhập họ và tên"
        )

        LabeledField(
            "Email",
            email,
            { email = it },
            "ban@email.com",
            keyboardType = KeyboardType.Email
        )

        LabeledField(
            "Mật khẩu",
            password,
            { password = it },
            "Tối thiểu 8 ký tự",
            password = true
        )

        LabeledField(
            "Nhập lại mật khẩu",
            confirm,
            { confirm = it },
            "Nhập lại mật khẩu",
            password = true
        )

        if (error != null) {
            Text(
                error ?: "",
                color = SosColors.RedText,
                fontSize = 14.sp
            )
        }

        PrimaryButton(
            if (isLoading) "Đang đăng ký..." else "Tạo tài khoản",
            {
                if (!isLoading) {
                    error = when {
                        fullName.isBlank() ->
                            "Vui lòng nhập họ và tên"

                        !Patterns.EMAIL_ADDRESS
                            .matcher(email.trim()).matches() ->
                            "Email không hợp lệ"

                        password.length < 8 ->
                            "Mật khẩu tối thiểu 8 ký tự"

                        password != confirm ->
                            "Mật khẩu nhập lại không khớp"

                        else -> null
                    }

                    if (error == null) {
                        isLoading = true

                        scope.launch {
                            try {
                                val response = authApiService.register(
                                    RegisterRequestDto(
                                        fullName = fullName.trim(),
                                        email = email.trim(),
                                        password = password
                                    )
                                )

                                val body = response.body()

                                if (
                                    response.isSuccessful &&
                                    body?.success == true
                                ) {
                                    onRegistered()
                                } else {
                                    error = body?.message
                                        ?: when (response.code()) {
                                            409 -> "Email đã tồn tại"
                                            400 -> "Thông tin đăng ký không hợp lệ"
                                            else -> "Đăng ký thất bại (${response.code()})"
                                        }
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = "Không thể kết nối hoặc xử lý phản hồi từ máy chủ"
                            } finally {
                                isLoading = false
                            }
                        }
                    }
                }
            }
        )

        OrDivider()
        SocialRow()

        BottomLink(
            "Đã có tài khoản? ",
            "Đăng nhập",
            onGoLogin
        )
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

@Composable
fun ForgotPasswordScreen(
    authApiService: AuthApiService,
    onGoLogin: () -> Unit,
    onGoResetPassword: () -> Unit
) {
    var email by remember { mutableStateOf("") }
    var error by remember {
        mutableStateOf<String?>(null)
    }
    var success by remember { mutableStateOf(false) }
    var isLoading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    AuthScaffold(
        subtitle = "Khôi phục quyền truy cập tài khoản",
        title = "Quên mật khẩu"
    ) {
        Text(
            "Nhập email đã đăng ký tài khoản SOS Safe.",
            color = SosColors.Muted,
            fontSize = 16.sp
        )

        LabeledField(
            "Email",
            email,
            { email = it },
            "Nhập địa chỉ email",
            keyboardType = KeyboardType.Email
        )

        error?.let {
            Text(
                it,
                color = SosColors.RedText,
                fontSize = 14.sp
            )
        }

        if (success) {
            Text(
                "Nếu tài khoản tồn tại, yêu cầu khôi phục đã được tạo. Vui lòng kiểm tra email.",
                color = SosColors.Green,
                fontSize = 15.sp
            )
        }

        PrimaryButton(
            if (isLoading) "Đang gửi..." else "Gửi yêu cầu",
            {
                if (!isLoading) {
                    error = null
                    success = false

                    if (!Patterns.EMAIL_ADDRESS
                            .matcher(email.trim()).matches()
                    ) {
                        error = "Email không hợp lệ"
                    } else {
                        isLoading = true

                        scope.launch {
                            try {
                                val response =
                                    authApiService.forgotPassword(
                                        ForgotPasswordRequestDto(
                                            email = email.trim()
                                        )
                                    )

                                if (response.isSuccessful) {
                                    success = true
                                } else {
                                    error = "Không thể gửi yêu cầu"
                                }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                error = "Không thể kết nối máy chủ"
                            } finally {
                                isLoading = false
                            }
                        }
                    }
                }
            }
        )

        OutlineButton(
            "Tôi đã có mã khôi phục",
            {
                if (!isLoading) {
                    onGoResetPassword()
                }
            }
        )

        BottomLink(
            "Quay lại ",
            "Đăng nhập",
            onGoLogin
        )
    }
}

@Composable
fun ResetPasswordScreen(
    authApiService: AuthApiService,
    onGoLogin: () -> Unit,
    onGoBack: () -> Unit
) {
    var token by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var error by remember {
        mutableStateOf<String?>(null)
    }
    var isLoading by remember { mutableStateOf(false) }
    var success by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    AuthScaffold(
        subtitle = "Khôi phục tài khoản SOS Safe",
        title = "Đặt lại mật khẩu"
    ) {
        if (success) {
            Text(
                "Đặt lại mật khẩu thành công!",
                color = SosColors.Green,
                fontSize = 18.sp
            )

            PrimaryButton("Quay lại đăng nhập", onGoLogin)
        } else {
            LabeledField(
                "Mã khôi phục",
                token,
                { token = it },
                "Nhập mã nhận được qua email",
                password = true
            )

            LabeledField(
                "Mật khẩu mới",
                password,
                { password = it },
                "Tối thiểu 8 ký tự",
                password = true
            )

            LabeledField(
                "Xác nhận mật khẩu",
                confirm,
                { confirm = it },
                "Nhập lại mật khẩu mới",
                password = true
            )

            error?.let {
                Text(
                    it,
                    color = SosColors.RedText,
                    fontSize = 14.sp
                )
            }

            PrimaryButton(
                if (isLoading) "Đang xử lý..."
                else "Đặt lại mật khẩu",
                {
                    if (!isLoading) {
                        error = when {
                            token.isBlank() ->
                                "Vui lòng nhập mã khôi phục"

                            password.length < 8 ->
                                "Mật khẩu tối thiểu 8 ký tự"

                            password != confirm ->
                                "Mật khẩu không khớp"

                            else -> null
                        }

                        if (error == null) {
                            isLoading = true

                            scope.launch {
                                try {
                                    val response =
                                        authApiService.resetPassword(
                                            ResetPasswordRequestDto(
                                                token = token.trim(),
                                                password = password
                                            )
                                        )

                                    if (response.isSuccessful) {
                                        success = true
                                        token = ""
                                        password = ""
                                        confirm = ""
                                    } else {
                                        error = when (response.code()) {
                                            400, 401 ->
                                                "Mã không hợp lệ, đã hết hạn hoặc mật khẩu không hợp lệ"

                                            else ->
                                                "Đặt lại mật khẩu thất bại"
                                        }
                                    }
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    error =
                                        "Không thể kết nối máy chủ"
                                } finally {
                                    isLoading = false
                                }
                            }
                        }
                    }
                }
            )

            OutlineButton(
                "Quay lại",
                {
                    if (!isLoading) {
                        onGoBack()
                    }
                }
            )
        }
    }
}
