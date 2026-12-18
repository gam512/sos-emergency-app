package com.example.sossafe.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.sossafe.Contact
import com.example.sossafe.MockData
import com.example.sossafe.SosRecord
import com.example.sossafe.ui.components.AuthHeader
import com.example.sossafe.ui.components.GradientScreen
import com.example.sossafe.ui.components.LabeledField
import com.example.sossafe.ui.components.OutlineButton
import com.example.sossafe.ui.components.PrimaryButton
import com.example.sossafe.ui.components.ScreenTitle
import com.example.sossafe.ui.components.SosCard
import com.example.sossafe.ui.components.SosSwitch
import com.example.sossafe.ui.components.StatusChip
import com.example.sossafe.ui.components.VSpace
import com.example.sossafe.ui.components.openMap
import com.example.sossafe.ui.theme.SosBrushes
import com.example.sossafe.ui.theme.SosColors
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException

// =====================================================================
// LỊCH SỬ SOS
// =====================================================================

@Composable
fun HistoryScreen(
    onOpenDetail: (String) -> Unit = {},
) {
    val context = LocalContext.current
    var filter by remember { mutableIntStateOf(0) } // 0 = tất cả, 1 = đã gửi, 2 = đã nhận

    val all = MockData.history
    val sent = all.filter { it.sentByMe }
    val received = all.filterNot { it.sentByMe }
    val shown = when (filter) {
        1 -> sent
        2 -> received
        else -> all
    }

    GradientScreen {
        VSpace(24)
        ScreenTitle("NHẬT KÝ AN TOÀN", "Lịch sử SOS")
        VSpace(16)

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(
                "Tất cả (${all.size})",
                "Đã gửi (${sent.size})",
                "Đã nhận (${received.size})",
            ).forEachIndexed { index, label ->
                FilterPill(label, selected = filter == index) { filter = index }
            }
        }

        VSpace(16)
        shown.forEach { record ->
            HistoryCard(
                record = record,
                onRoute = { context.openMap(record.address) },
                onDetail = { onOpenDetail(record.id) },
            )
            VSpace(16)
        }
    }
}

@Composable
private fun FilterPill(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Text(
        label,
        color = if (selected) Color.White else SosColors.Ink,
        fontSize = 16.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clip(shape)
            .background(if (selected) SosColors.Navy else Color.White)
            .border(1.dp, if (selected) SosColors.Navy else SosColors.CardBorder, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    )
}

@Composable
private fun HistoryCard(
    record: SosRecord,
    onRoute: () -> Unit,
    onDetail: () -> Unit,
) {
    val done = record.received == record.total
    val statusColor = if (done) SosColors.Green else SosColors.Orange
    val statusBg = if (done) SosColors.GreenSoft else SosColors.OrangeSoft

    SosCard(Modifier.fillMaxWidth()) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            StatusChip(if (done) "ĐÃ NHẬN" else "ĐANG GỬI", statusColor, statusBg)
            Box(Modifier.weight(1f))
            Text(record.time, color = SosColors.Muted, fontSize = 16.sp)
        }
        VSpace(12)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(record.type.emoji, fontSize = 30.sp)
            Text(
                record.type.label,
                color = SosColors.Ink,
                fontSize = 26.sp,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        Text(record.message, color = SosColors.Muted, fontSize = 16.sp)
        VSpace(8)
        Text("📍 ${record.address} · ${record.total} người nhận", color = SosColors.Muted, fontSize = 15.sp)
        VSpace(8)
        Row(verticalAlignment = Alignment.CenterVertically) {
            LinearProgressIndicator(
                progress = { record.received.toFloat() / record.total },
                color = statusColor,
                trackColor = Color(0xFFD9DEE8),
                modifier = Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(50)),
            )
            Text(
                "${record.received}/${record.total}",
                color = SosColors.Muted,
                fontSize = 15.sp,
                modifier = Modifier.padding(start = 10.dp),
            )
        }
        VSpace(12)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlineButton(
                "Chỉ đường",
                onClick = onRoute,
                modifier = Modifier.weight(1f),
                borderColor = SosColors.Navy,
                textColor = SosColors.Navy,
                height = 48.dp,
            )
            OutlineButton("Xem chi tiết", onClick = onDetail, modifier = Modifier.weight(1f), height = 48.dp)
        }
    }
}

// =====================================================================
// THÊM LIÊN HỆ KHẨN CẤP
// =====================================================================

@Composable
fun AddContactScreen(
    onSave: suspend (Contact, Boolean) -> String?,
    onClose: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var relation by remember { mutableStateOf("") }
    var isDefault by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    var isSaving by remember {
        mutableStateOf(false)
    }

    var savedWithWarning by remember {
        mutableStateOf(false)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(SosBrushes.Background)
            .verticalScroll(rememberScrollState()),
    ) {
        AuthHeader(
            subtitle = "Người thân sẽ nhận cảnh báo của bạn",
            subtitleStrong = true,
            icon = {
                Icon(Icons.Filled.ChatBubble, contentDescription = null, tint = Color.White, modifier = Modifier.size(56.dp))
            },
        )

        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Thêm liên hệ khẩn cấp", color = SosColors.Ink, fontSize = 30.sp, fontWeight = FontWeight.ExtraBold)
            LabeledField("Họ và tên", name, { name = it }, "Nguyễn Văn A")
            LabeledField("Số điện thoại", phone, { phone = it }, "+84 9•• ••• •••", keyboardType = KeyboardType.Phone)
            LabeledField("Email (không bắt buộc)", email, { email = it }, "email@gmail.com", keyboardType = KeyboardType.Email)
            LabeledField("Quan hệ", relation, { relation = it }, "VD: Mẹ, Chị gái, Bạn thân")

            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Đặt làm liên hệ mặc định",
                    color = SosColors.Ink,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                SosSwitch(isDefault) { isDefault = it }
            }

            if (error != null) {
                Text(error ?: "", color = SosColors.RedText, fontSize = 14.sp)
            }

            VSpace(8)
            PrimaryButton(
                text = when {
                    isSaving -> "Đang lưu..."
                    savedWithWarning -> "Đóng"
                    else -> "Lưu liên hệ"
                },
                onClick = saveClick@{

                    if (isSaving) return@saveClick

                    if (savedWithWarning) {
                        onClose()
                        return@saveClick
                    }

                    if (name.isBlank() || phone.isBlank()) {
                        error = "Vui lòng nhập tên và số điện thoại"
                        return@saveClick
                    }

                    error = null
                    isSaving = true

                    scope.launch {
                        try {

                            val result = onSave(
                                Contact(
                                    name = name.trim(),
                                    phone = phone.trim(),
                                    priority = 0,
                                    email = email.trim(),
                                    relation = relation.trim()
                                ),
                                isDefault
                            )

                            if (result == null) {
                                onClose()
                            } else {
                                error = result

                                savedWithWarning = result ==
                                        "Đã lưu trên thiết bị nhưng chưa đồng bộ máy chủ"
                            }

                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = "Không thể hoàn tất lưu liên hệ"
                        } finally {
                            isSaving = false
                        }
                    }
                }
            )
            OutlineButton("Bỏ qua", onClose)
        }
    }
}
