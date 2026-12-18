package com.example.sossafe.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sossafe.core.contract.PinVerifyResult
import com.example.sossafe.ui.theme.SosColors
import kotlinx.coroutines.launch

/**
 * Hộp thoại xác thực PIN an toàn / PIN ép buộc dùng chung cho CountdownScreen (SD08),
 * SentScreen (SD12) và SosEventDetailScreen.
 *
 * - Không bao giờ so sánh với hằng số PIN thô; luôn gọi [verifyPin] (PBKDF2 + Android Keystore).
 * - Khi chưa cài PIN ([PinVerifyResult.NotConfigured]): cảnh báo minh bạch và cho phép người dùng
 *   chủ động xác nhận hủy để tránh kẹt trong tình huống khẩn cấp.
 * - Khi nhập PIN ép buộc ([PinVerifyResult.Duress]): gọi [onDuressVerified] để UI đóng lại như đã
 *   hủy trong khi cảnh báo SOS vẫn tiếp tục chạy ngầm (SD12).
 */
@Composable
fun PinVerifyDialog(
    title: String,
    subtitle: String,
    isPinConfigured: Boolean,
    verifyPin: suspend (String) -> PinVerifyResult,
    onDismiss: () -> Unit,
    onSafeVerified: () -> Unit,
    onDuressVerified: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var pin by remember { mutableStateOf("") }
    var isVerifying by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    if (!isPinConfigured) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title, fontWeight = FontWeight.Bold, color = SosColors.Ink) },
            text = {
                Column {
                    Text(
                        "Bạn chưa thiết lập PIN an toàn trong Cài đặt. Khuyến nghị cài PIN (4–6 chữ số) để tránh bị người khác hủy cảnh báo trái phép.",
                        color = SosColors.Muted,
                        fontSize = 14.sp,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Bạn có chắc chắn muốn hủy cảnh báo SOS ngay bây giờ không?",
                        color = SosColors.Ink,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = onSafeVerified) {
                    Text("Xác nhận hủy SOS", color = SosColors.RedText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) {
                    Text("Quay lại", color = SosColors.Muted)
                }
            },
        )
        return
    }

    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        title = { Text(title, fontWeight = FontWeight.Bold, color = SosColors.Ink) },
        text = {
            Column {
                Text(subtitle, color = SosColors.Muted, fontSize = 14.sp)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = pin,
                    onValueChange = {
                        pin = it.filter { c -> c.isDigit() }.take(6)
                        errorMessage = null
                    },
                    placeholder = { Text("Nhập 4–6 chữ số") },
                    singleLine = true,
                    enabled = !isVerifying,
                    isError = errorMessage != null,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errorMessage != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(errorMessage ?: "", color = SosColors.RedText, fontSize = 13.sp)
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !isVerifying && pin.length >= 4,
                onClick = {
                    isVerifying = true
                    errorMessage = null
                    scope.launch {
                        when (val result = verifyPin(pin)) {
                            PinVerifyResult.Verified -> {
                                isVerifying = false
                                onSafeVerified()
                            }

                            PinVerifyResult.Duress -> {
                                isVerifying = false
                                onDuressVerified()
                            }

                            PinVerifyResult.Invalid -> {
                                isVerifying = false
                                pin = ""
                                errorMessage = "Mã PIN không đúng. Vui lòng thử lại."
                            }

                            is PinVerifyResult.LockedOut -> {
                                isVerifying = false
                                pin = ""
                                errorMessage = "Nhập sai quá nhiều lần. Thử lại sau ${result.remainingSeconds} giây."
                            }

                            PinVerifyResult.NotConfigured -> {
                                isVerifying = false
                                onSafeVerified()
                            }
                        }
                    }
                },
            ) {
                if (isVerifying) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                } else {
                    Text("Xác nhận", color = SosColors.Navy, fontWeight = FontWeight.Bold)
                }
            }
        },
        dismissButton = {
            TextButton(enabled = !isVerifying, onClick = onDismiss) {
                Text("Đóng", color = SosColors.Muted)
            }
        },
    )
}
