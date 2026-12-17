package com.example.sossafe.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.example.sossafe.core.contract.PinVerifyResult
import com.example.sossafe.security.PinConfigState
import com.example.sossafe.security.PinSaveOutcome
import com.example.sossafe.ui.components.GradientScreen
import com.example.sossafe.ui.components.LabeledField
import com.example.sossafe.ui.components.OutlineButton
import com.example.sossafe.ui.components.PrimaryButton
import com.example.sossafe.ui.components.SectionLabel
import com.example.sossafe.ui.components.SosCard
import com.example.sossafe.ui.components.StatusChip
import com.example.sossafe.ui.components.VSpace
import com.example.sossafe.ui.theme.SosColors
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

// =====================================================================
// MÀN HÌNH THIẾT LẬP PIN AN TOÀN & PIN ÉP BUỘC (SD15)
// =====================================================================

@Composable
fun PinSetupScreen(
    pinState: PinConfigState,
    onSavePins: suspend (safePin: String, confirmSafe: String, duressPin: String?, confirmDuress: String?) -> PinSaveOutcome,
    onVerifyPin: suspend (String) -> PinVerifyResult,
    onClearPins: suspend () -> Unit,
    onBack: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var safePin by remember { mutableStateOf("") }
    var confirmSafePin by remember { mutableStateOf("") }
    var duressPin by remember { mutableStateOf("") }
    var confirmDuressPin by remember { mutableStateOf("") }
    var testPin by remember { mutableStateOf("") }

    var isBusy by remember { mutableStateOf(false) }
    var feedbackMessage by remember { mutableStateOf<String?>(null) }
    var feedbackIsError by remember { mutableStateOf(false) }
    var testResultText by remember { mutableStateOf<String?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    GradientScreen {
        VSpace(16)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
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
                Text("BẢO MẬT THIẾT BỊ", color = SosColors.Muted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Text("PIN an toàn & PIN ép buộc", color = SosColors.Ink, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
            }
        }

        VSpace(16)
        SosCard(Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(SosColors.IconBox),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(Icons.Outlined.Shield, contentDescription = null, tint = SosColors.Navy)
                    }
                    Column(Modifier.padding(start = 12.dp)) {
                        Text("Trạng thái hiện tại", color = SosColors.Muted, fontSize = 13.sp)
                        Text(pinState.statusSummary, color = SosColors.Ink, fontSize = 17.sp, fontWeight = FontWeight.Bold)
                    }
                }
                StatusChip(
                    text = if (pinState.hasSafePin) "KEYSTORE" else "CHƯA CÀI",
                    fg = if (pinState.hasSafePin) SosColors.Green else SosColors.Orange,
                    bg = if (pinState.hasSafePin) SosColors.GreenSoft else SosColors.OrangeSoft,
                )
            }
            VSpace(10)
            Text(
                "• PIN được băm bằng PBKDF2-HMAC-SHA256 kèm salt ngẫu nhiên và khóa bằng Android Keystore (AES-256-GCM).\n" +
                    "• Ứng dụng không bao giờ lưu PIN thô và không gửi PIN lên máy chủ.\n" +
                    "• PIN ép buộc (tùy chọn): nếu bị ép hủy SOS, nhập PIN ép buộc sẽ đóng màn hình như đã hủy nhưng cảnh báo và định vị vẫn chạy ngầm.",
                color = SosColors.Muted,
                fontSize = 13.sp,
            )
        }

        VSpace(16)
        SectionLabel("PIN AN TOÀN (BẮT BUỘC)")
        VSpace(8)
        SosCard(Modifier.fillMaxWidth()) {
            LabeledField(
                label = "PIN an toàn (4–6 chữ số)",
                value = safePin,
                onValueChange = { safePin = it.filter { c -> c.isDigit() }.take(6) },
                placeholder = "Nhập 4–6 chữ số",
                password = true,
                keyboardType = KeyboardType.NumberPassword,
            )
            VSpace(12)
            LabeledField(
                label = "Xác nhận PIN an toàn",
                value = confirmSafePin,
                onValueChange = { confirmSafePin = it.filter { c -> c.isDigit() }.take(6) },
                placeholder = "Nhập lại PIN an toàn",
                password = true,
                keyboardType = KeyboardType.NumberPassword,
            )
        }

        VSpace(16)
        SectionLabel("PIN ÉP BUỘC (TÙY CHỌN · SD12 / SD15)")
        VSpace(8)
        SosCard(Modifier.fillMaxWidth()) {
            LabeledField(
                label = "PIN ép buộc (phải khác PIN an toàn)",
                value = duressPin,
                onValueChange = { duressPin = it.filter { c -> c.isDigit() }.take(6) },
                placeholder = "Để trống nếu chỉ dùng PIN an toàn",
                password = true,
                keyboardType = KeyboardType.NumberPassword,
            )
            VSpace(12)
            LabeledField(
                label = "Xác nhận PIN ép buộc",
                value = confirmDuressPin,
                onValueChange = { confirmDuressPin = it.filter { c -> c.isDigit() }.take(6) },
                placeholder = "Nhập lại PIN ép buộc",
                password = true,
                keyboardType = KeyboardType.NumberPassword,
            )
        }

        if (feedbackMessage != null) {
            VSpace(12)
            Text(
                text = feedbackMessage ?: "",
                color = if (feedbackIsError) SosColors.RedText else SosColors.Green,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        VSpace(16)
        PrimaryButton(
            text = if (isBusy) "Đang mã hóa và lưu…" else "Lưu cài đặt PIN",
            onClick = {
                if (isBusy) return@PrimaryButton
                isBusy = true
                feedbackMessage = null
                scope.launch {
                    val outcome = onSavePins(
                        safePin,
                        confirmSafePin,
                        duressPin.takeIf { it.isNotEmpty() },
                        confirmDuressPin.takeIf { it.isNotEmpty() },
                    )
                    isBusy = false
                    when (outcome) {
                        PinSaveOutcome.Saved -> {
                            feedbackIsError = false
                            feedbackMessage = "Đã lưu mã PIN an toàn trong Android Keystore."
                            safePin = ""
                            confirmSafePin = ""
                            duressPin = ""
                            confirmDuressPin = ""
                        }

                        is PinSaveOutcome.ValidationError -> {
                            feedbackIsError = true
                            feedbackMessage = outcome.message
                        }

                        is PinSaveOutcome.StorageError -> {
                            feedbackIsError = true
                            feedbackMessage = outcome.message
                        }
                    }
                }
            },
        )

        if (pinState.hasSafePin) {
            VSpace(20)
            SectionLabel("KIỂM THỬ XÁC THỰC PIN")
            VSpace(8)
            SosCard(Modifier.fillMaxWidth()) {
                LabeledField(
                    label = "Thử nhập PIN để kiểm tra",
                    value = testPin,
                    onValueChange = {
                        testPin = it.filter { c -> c.isDigit() }.take(6)
                        testResultText = null
                    },
                    placeholder = "Nhập PIN đã cài",
                    password = true,
                    keyboardType = KeyboardType.NumberPassword,
                )
                if (testResultText != null) {
                    VSpace(8)
                    Text(testResultText ?: "", color = SosColors.Navy, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                }
                VSpace(12)
                OutlineButton(
                    text = "Kiểm tra PIN",
                    onClick = {
                        scope.launch {
                            testResultText = when (val res = onVerifyPin(testPin)) {
                                PinVerifyResult.Verified -> "✔ Khớp PIN an toàn (sẽ hủy cảnh báo thật)."
                                PinVerifyResult.Duress -> "⚠ Khớp PIN ép buộc (sẽ ẩn màn hình nhưng giữ SOS chạy ngầm)."
                                PinVerifyResult.Invalid -> "✘ Mã PIN không khớp."
                                is PinVerifyResult.LockedOut -> "⏳ Đang tạm khóa thử lại sau ${res.remainingSeconds}s."
                                PinVerifyResult.NotConfigured -> "Chưa cấu hình PIN."
                            }
                            testPin = ""
                        }
                    },
                    borderColor = SosColors.Navy,
                    textColor = SosColors.Navy,
                    height = 46.dp,
                )
            }

            VSpace(12)
            OutlineButton(
                text = "Xóa mã PIN đã lưu",
                onClick = { showClearConfirm = true },
                borderColor = SosColors.Red,
                textColor = SosColors.RedText,
                height = 48.dp,
            )
        }

        VSpace(24)
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Xóa mã PIN bảo vệ?", fontWeight = FontWeight.Bold) },
            text = { Text("Sau khi xóa, việc hủy cảnh báo SOS sẽ không yêu cầu nhập PIN cho tới khi bạn cài lại.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        scope.launch {
                            onClearPins()
                            feedbackIsError = false
                            feedbackMessage = "Đã xóa cấu hình PIN."
                        }
                    },
                ) {
                    Text("Xóa PIN", color = SosColors.RedText, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) {
                    Text("Hủy", color = SosColors.Muted)
                }
            },
        )
    }
}

// =====================================================================
// GIAO DIỆN NGỤY TRANG: MÁY TÍNH KHOA HỌC (FR15 — MINH BẠCH & AN TOÀN)
// =====================================================================

@Composable
fun DisguiseCalculatorScreen(
    isPinConfigured: Boolean,
    onVerifyUnlockPin: suspend (String) -> PinVerifyResult,
    onExitDisguise: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    var expression by remember { mutableStateOf("") }
    var display by remember { mutableStateOf("0") }
    var statusHint by remember { mutableStateOf<String?>(null) }

    fun appendChar(ch: String) {
        statusHint = null
        expression += ch
        display = expression
    }

    fun clearAll() {
        expression = ""
        display = "0"
        statusHint = null
    }

    fun backspace() {
        if (expression.isNotEmpty()) {
            expression = expression.dropLast(1)
            display = expression.ifEmpty { "0" }
        }
    }

    fun applyScientific(op: String) {
        val value = display.toDoubleOrNull() ?: return
        val result = when (op) {
            "sin" -> sin(Math.toRadians(value))
            "cos" -> cos(Math.toRadians(value))
            "√" -> if (value >= 0.0) sqrt(value) else Double.NaN
            else -> value
        }
        display = if (result.isNaN() || result.isInfinite()) {
            "Lỗi"
        } else {
            formatCalcNumber(result)
        }
        expression = if (display == "Lỗi") "" else display
    }

    fun evaluateOrUnlock() {
        val raw = expression.trim()
        // Nếu người dùng nhập đúng PIN an toàn rồi bấm '=' → quay lại SOS Safe ngay
        if (isPinConfigured && raw.length in 4..6 && raw.all { it.isDigit() }) {
            scope.launch {
                val res = onVerifyUnlockPin(raw)
                if (res == PinVerifyResult.Verified) {
                    onExitDisguise()
                } else {
                    display = formatCalcNumber(evaluateSimpleExpression(raw))
                    expression = display
                }
            }
            return
        }
        if (raw.isEmpty()) return
        val result = evaluateSimpleExpression(raw)
        display = if (result.isNaN() || result.isInfinite()) "Lỗi" else formatCalcNumber(result)
        expression = if (display == "Lỗi") "" else display
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF10141D))
            .statusBarsPadding()
            .padding(20.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Máy tính", color = Color(0xFF94A3B8), fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            // Luôn có lối thoát minh bạch an toàn để người dùng không bao giờ bị khóa ngoài ứng dụng khẩn cấp
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFF1E293B))
                    .clickable(onClick = onExitDisguise)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = Color(0xFF94A3B8), modifier = Modifier.size(16.dp))
                Text(" Thoát ngụy trang", color = Color(0xFFCBD5E1), fontSize = 12.sp)
            }
        }

        Spacer(Modifier.weight(1f))

        if (statusHint != null) {
            Text(
                text = statusHint ?: "",
                color = Color(0xFF94A3B8),
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.End,
            )
        }
        Text(
            text = expression.ifEmpty { " " },
            color = Color(0xFF94A3B8),
            fontSize = 22.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth(),
            maxLines = 1,
        )
        VSpace(6)
        Text(
            text = display,
            color = Color.White,
            fontSize = 52.sp,
            fontWeight = FontWeight.Light,
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth(),
            maxLines = 1,
        )
        VSpace(8)
        Text(
            text = if (isPinConfigured) {
                "Mẹo: Nhập PIN an toàn rồi bấm = để quay về SOS Safe."
            } else {
                "Bấm “Thoát ngụy trang” ở góc trên phải để quay về SOS Safe."
            },
            color = Color(0xFF64748B),
            fontSize = 12.sp,
            textAlign = TextAlign.End,
            modifier = Modifier.fillMaxWidth(),
        )
        VSpace(20)

        val rows = listOf(
            listOf("sin", "cos", "√", "C"),
            listOf("7", "8", "9", "÷"),
            listOf("4", "5", "6", "×"),
            listOf("1", "2", "3", "-"),
            listOf("0", ".", "⌫", "+"),
        )

        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                row.forEach { label ->
                    val isOp = label in setOf("÷", "×", "-", "+", "C", "sin", "cos", "√")
                    CalcKey(
                        label = label,
                        bg = when (label) {
                            "C" -> Color(0xFF7F1D1D)
                            in setOf("÷", "×", "-", "+") -> Color(0xFF1D4ED8)
                            in setOf("sin", "cos", "√") -> Color(0xFF334155)
                            else -> Color(0xFF1E293B)
                        },
                        fg = if (isOp) Color.White else Color(0xFFF8FAFC),
                        modifier = Modifier.weight(1f),
                        onClick = {
                            when (label) {
                                "C" -> clearAll()
                                "⌫" -> backspace()
                                "sin", "cos", "√" -> applyScientific(label)
                                else -> appendChar(label)
                            }
                        },
                    )
                }
            }
        }

        CalcKey(
            label = "=",
            bg = Color(0xFF10B981),
            fg = Color.White,
            modifier = Modifier.fillMaxWidth(),
            onClick = { evaluateOrUnlock() },
        )
        VSpace(8)
    }
}

@Composable
private fun CalcKey(
    label: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(60.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(bg)
            .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = fg, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
    }
}

internal fun evaluateSimpleExpression(expr: String): Double {
    val clean = expr.replace("×", "*").replace("÷", "/").trim()
    val tokens = Regex("([0-9]+\\.?[0-9]*|[+\\-*/])").findAll(clean).map { it.value }.toList()
    if (tokens.isEmpty()) return 0.0
    val numbers = mutableListOf<Double>()
    val ops = mutableListOf<String>()

    var idx = 0
    val first = tokens[0].toDoubleOrNull() ?: return Double.NaN
    numbers.add(first)
    idx = 1
    while (idx + 1 < tokens.size) {
        val op = tokens[idx]
        val next = tokens[idx + 1].toDoubleOrNull() ?: return Double.NaN
        if (op == "*" || op == "/") {
            val prev = numbers.removeAt(numbers.lastIndex)
            val computed = if (op == "*") prev * next else if (next == 0.0) Double.NaN else prev / next
            numbers.add(computed)
        } else {
            ops.add(op)
            numbers.add(next)
        }
        idx += 2
    }
    var acc = numbers.first()
    for (i in ops.indices) {
        acc = when (ops[i]) {
            "+" -> acc + numbers[i + 1]
            "-" -> acc - numbers[i + 1]
            else -> acc
        }
    }
    return acc
}

private fun formatCalcNumber(value: Double): String {
    if (value.isNaN() || value.isInfinite()) return "Lỗi"
    val longVal = value.toLong()
    return if (value == longVal.toDouble()) longVal.toString() else "%.6f".format(value).trimEnd('0').trimEnd('.')
}
