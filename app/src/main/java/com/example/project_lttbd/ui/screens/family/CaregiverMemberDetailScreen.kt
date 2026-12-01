
package com.example.project_lttbd.ui.screens.family

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.project_lttbd.R
import com.example.project_lttbd.data.remote.dto.family.SharedDoseDto
import com.example.project_lttbd.ui.viewmodel.FamilyViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val Green = Color(0xFF0C756A)
private val Dark = Color(0xFF173B36)
private val Muted = Color(0xFF667A76)
private val Background = Color(0xFFF6FAF9)
private val BorderColor = Color(0xFFDCEAE6)
private val Red = Color(0xFFAD3832)
private val RedBg = Color(0xFFFFEAE8)
private val Amber = Color(0xFFAD690C)
private val AmberBg = Color(0xFFFFF3DC)

private val VietnamZone =
    TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

@Composable
fun CaregiverMemberDetailScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    linkId: String = "",
    onViewHistoryClick: () -> Unit = {},
    onPermissionsClick: () -> Unit = {},
    familyViewModel: FamilyViewModel = viewModel()
) {
    val context = LocalContext.current

    val member = familyViewModel.members.firstOrNull {
        it.linkId == linkId
    }

    val isCaregiver = member?.role == "caregiver"
    val isOwner = member?.role == "owner"

    val canViewDoses =
        member?.permissions?.viewDoseStatus == true

    val canViewSchedule =
        member?.permissions?.viewSchedule == true

    var selectedDate by remember(linkId) {
        mutableStateOf(todayString())
    }

    var showAllDoses by remember(linkId) {
        mutableStateOf(false)
    }

    var showRevokeDialog by remember(linkId) {
        mutableStateOf(false)
    }

    val sharedDoses = familyViewModel.sharedDoses
    val sharedSchedules = familyViewModel.sharedSchedules
    val loading = familyViewModel.isLoadingSharedData
    val sharedError = familyViewModel.sharedDataError

    LaunchedEffect(linkId) {
        if (
            linkId.isNotBlank() &&
            familyViewModel.members.none {
                it.linkId == linkId
            }
        ) {
            familyViewModel.loadMembers()
        }
    }

    LaunchedEffect(
        linkId,
        selectedDate,
        member?.role,
        canViewDoses,
        canViewSchedule
    ) {
        if (isCaregiver && linkId.isNotBlank()) {
            if (canViewSchedule) {
                familyViewModel.loadSharedSchedules(linkId)
            }

            if (canViewDoses) {
                familyViewModel.loadSharedDoses(
                    linkId,
                    selectedDate
                )
            }
        }
    }

    val doses = sharedDoses
        .filter {
            !it.status.equals(
                "CANCELLED",
                ignoreCase = true
            )
        }
        .sortedBy { it.scheduledAt }

    val totalCount = doses.size

    val takenCount = doses.count {
        it.status.equals("TAKEN", ignoreCase = true)
    }

    val missedDoses = doses.filter {
        it.status.equals("MISSED", ignoreCase = true)
    }

    val pendingOverdue = doses.filter {
        it.status.equals("PENDING", ignoreCase = true) &&
                parseTime(it.scheduledAt)?.before(Date()) == true
    }

    val recentActivities = doses
        .sortedByDescending {
            it.actionAt ?: it.scheduledAt
        }

    val hasAlerts = missedDoses.isNotEmpty() ||
            pendingOverdue.isNotEmpty()

    // XEM TẤT CẢ - CHỈ XEM DỮ LIỆU NGƯỜI ĐƯỢC CHĂM SÓC
    if (showAllDoses && isCaregiver && canViewDoses) {
        AlertDialog(
            onDismissRequest = {
                showAllDoses = false
            },
            title = {
                Column(
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "Danh sách liều uống",
                        fontWeight = FontWeight.Bold,
                        color = Dark
                    )

                    Text(
                        text = "Người được chăm sóc · " +
                                displayDate(selectedDate),
                        fontSize = 12.sp,
                        color = Muted
                    )
                }
            },
            text = {
                when {
                    loading -> {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(100.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = Green)
                        }
                    }

                    sharedError != null -> {
                        Text(
                            text = sharedError,
                            color = Red
                        )
                    }

                    doses.isEmpty() -> {
                        Text(
                            text = "Không có liều uống nào " +
                                    "trong ngày đã chọn.",
                            color = Muted
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 440.dp),
                            verticalArrangement =
                                Arrangement.spacedBy(10.dp)
                        ) {
                            items(doses) { dose ->
                                DoseListCard(dose)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showAllDoses = false
                    }
                ) {
                    Text("Đóng", color = Green)
                }
            }
        )
    }

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!familyViewModel.isRevokingLink) {
                    showRevokeDialog = false
                }
            },
            title = {
                Text("Hủy liên kết người thân?")
            },
            text = {
                Text(
                    "Sau khi hủy liên kết, dữ liệu thuốc " +
                            "sẽ không còn được chia sẻ " +
                            "qua liên kết này."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !familyViewModel.isRevokingLink,
                    onClick = {
                        familyViewModel.revokeLink(linkId) {
                            showRevokeDialog = false
                            onBackClick()
                        }
                    }
                ) {
                    Text("Hủy liên kết", color = Red)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRevokeDialog = false
                    }
                ) {
                    Text("Quay lại")
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Background)
    ) {
        // HEADER
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 12.dp,
                    end = 20.dp,
                    top = 12.dp,
                    bottom = 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TextButton(onClick = onBackClick) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_chevron_left),
                    contentDescription = "Quay lại",
                    tint = Green,
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = if (isOwner) {
                        "Người chăm sóc của tôi"
                    } else {
                        "Theo dõi người thân"
                    },
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = Dark
                )

                Text(
                    text = "Thông tin liên kết gia đình",
                    fontSize = 12.sp,
                    color = Muted
                )
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (member == null) {
                FamilyCard {
                    if (familyViewModel.isLoadingMembers) {
                        CircularProgressIndicator(color = Green)
                    } else {
                        Text(
                            text = familyViewModel.membersError
                                ?: "Không tìm thấy liên kết.",
                            color = Dark
                        )

                        TextButton(
                            onClick = {
                                familyViewModel.loadMembers()
                            }
                        ) {
                            Text("Tải lại")
                        }
                    }
                }
            } else {
                // HỒ SƠ NGƯỜI THÂN
                FamilyCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FamilyMemberAvatar(
                            displayName = member.memberDisplayName,
                            avatarUrl = member.memberAvatarUrl,
                            size = 54.dp,
                            backgroundColor = Color(0xFFDDF2EE),
                            textColor = Green,
                            fontSize = 19.sp
                        )

                        Spacer(Modifier.width(12.dp))

                        Column(
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(
                                text = resolveMemberDisplayName(member),
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                color = Dark
                            )

                            Text(
                                text = if (isCaregiver) {
                                    "Người được chăm sóc"
                                } else {
                                    "Người chăm sóc"
                                },
                                fontSize = 13.sp,
                                color = Muted
                            )
                        }

                        Text(
                            text = "Đã liên kết",
                            fontSize = 11.sp,
                            color = Green
                        )
                    }
                }

                // MÀN CỦA NGƯỜI ĐƯỢC CHĂM SÓC
                if (isOwner) {
                    FamilyCard {
                        Text(
                            text = "Bạn là người được chăm sóc",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = Dark
                        )

                        Text(
                            text = "Người tạo lời mời là người " +
                                    "chăm sóc bạn. Họ có thể xem " +
                                    "thông tin thuốc mà bạn đã " +
                                    "đồng ý chia sẻ.",
                            color = Muted,
                            fontSize = 13.sp
                        )

                        Text(
                            text = "Bạn tiếp tục quản lý thuốc " +
                                    "và lịch uống của mình ở " +
                                    "các tab Thuốc và Lịch uống.",
                            color = Muted,
                            fontSize = 13.sp
                        )
                    }

                    FamilyCard {
                        Text(
                            text = "Quản lý liên kết",
                            fontWeight = FontWeight.Bold,
                            color = Dark,
                            fontSize = 17.sp
                        )

                        Text(
                            text = "Bạn có thể ngừng chia sẻ " +
                                    "dữ liệu bất kỳ lúc nào.",
                            color = Muted,
                            fontSize = 13.sp
                        )

                        Button(
                            onClick = onPermissionsClick,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Green
                            )
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_settings),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("Quản lý quyền chia sẻ")
                        }

                        OutlinedButton(
                            onClick = {
                                showRevokeDialog = true
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Hủy liên kết",
                                color = Red
                            )
                        }

                        familyViewModel.revokeLinkError?.let {
                            Text(
                                text = it,
                                color = Red,
                                fontSize = 12.sp
                            )
                        }
                    }
                }

                // DASHBOARD NGƯỜI CHĂM SÓC
                if (isCaregiver) {
                    if (!canViewDoses || !canViewSchedule) {
                        FamilyCard {
                            Text(
                                text = "Chưa có đủ quyền theo dõi",
                                fontWeight = FontWeight.Bold,
                                color = Dark
                            )

                            Text(
                                text = "Liên kết này chưa được " +
                                        "chia sẻ đầy đủ dữ liệu " +
                                        "lịch và liều uống.",
                                color = Muted,
                                fontSize = 13.sp
                            )

                            TextButton(onClick = onPermissionsClick) {
                                Text("Xem chi tiết quyền chia sẻ", color = Green)
                            }
                        }
                    }

                    if (canViewDoses && loading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(
                                color = Green,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    }

                    // CẢNH BÁO TRỄ LIỀU / BỎ LỠ
                    if (canViewDoses && !loading && hasAlerts) {
                        val alertDoses = (missedDoses + pendingOverdue)
                            .distinctBy { it.doseId }
                        val primaryAlertDose = alertDoses.firstOrNull()
                        val isSendingReminder = familyViewModel.isSendingReminder
                        val isReminderSent = primaryAlertDose != null &&
                            familyViewModel.remindedDoseIds.contains(primaryAlertDose.doseId)
                        val canSendReminder = primaryAlertDose != null &&
                            !isSendingReminder &&
                            !isReminderSent
                        val reminderError = familyViewModel.reminderError

                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            color = RedBg,
                            border = BorderStroke(1.dp, Red)
                        ) {
                            Column(
                                modifier = Modifier.padding(16.dp),
                                verticalArrangement =
                                    Arrangement.spacedBy(10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            id = R.drawable.ic_triangle_alert
                                        ),
                                        contentDescription = null,
                                        tint = Red,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = if (
                                            missedDoses.isNotEmpty()
                                        ) {
                                            "Có ${missedDoses.size} liều bỏ lỡ"
                                        } else {
                                            "Có ${pendingOverdue.size} " +
                                                "liều cần kiểm tra"
                                        },
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 18.sp,
                                        color = Red
                                    )
                                }

                                Text(
                                    text = if (
                                        missedDoses.isNotEmpty()
                                    ) {
                                        "Người thân có liều đã " +
                                                "được ghi nhận là bỏ lỡ."
                                    } else {
                                        "Đã đến giờ uống nhưng " +
                                                "chưa có xác nhận."
                                    },
                                    fontSize = 13.sp,
                                    color = Dark
                                )

                                alertDoses
                                    .take(2)
                                    .forEach { dose ->
                                        Surface(
                                            color = Color.White,
                                            shape = RoundedCornerShape(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .padding(10.dp),
                                                horizontalArrangement =
                                                    Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    "Liều ${formatTime(dose.scheduledAt)}",
                                                    fontWeight = FontWeight.Medium,
                                                    color = Dark,
                                                    fontSize = 13.sp
                                                )

                                                Text(
                                                    doseStatus(dose),
                                                    color = Red,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                    }

                                Text(
                                    text = "Bạn có thể gửi lời nhắc trực tiếp đến điện thoại của người thân (chức năng gọi điện tạm khóa).",
                                    fontSize = 12.sp,
                                    color = Muted
                                )

                                Row(
                                    horizontalArrangement =
                                        Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = {},
                                        enabled = false,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = Green,
                                            disabledContainerColor = Color(0xFFE2E8E6),
                                            disabledContentColor = Color(0xFF8A9A96)
                                        )
                                    ) {
                                        Icon(
                                            painter = painterResource(
                                                id = R.drawable.ic_phone
                                            ),
                                            contentDescription = null,
                                            tint = Color(0xFF8A9A96),
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "Gọi điện",
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                    }

                                    OutlinedButton(
                                        onClick = {
                                            val dose = primaryAlertDose
                                            if (dose != null && canSendReminder) {
                                                familyViewModel.sendCaregiverReminder(
                                                    linkId = linkId,
                                                    doseId = dose.doseId,
                                                    localDate = selectedDate
                                                ) {
                                                    Toast.makeText(
                                                        context,
                                                        "Đã gửi lời nhắc đến người thân",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        },
                                        enabled = canSendReminder,
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(46.dp),
                                        shape = RoundedCornerShape(12.dp),
                                        border = BorderStroke(
                                            1.5.dp,
                                            when {
                                                isReminderSent -> Green
                                                canSendReminder -> Green
                                                else -> Color(0xFFD1D5DB)
                                            }
                                        ),
                                        contentPadding = PaddingValues(horizontal = 8.dp),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            containerColor = if (isReminderSent) {
                                                Color(0xFFE8F7F2)
                                            } else {
                                                Color.White
                                            },
                                            contentColor = Green,
                                            disabledContainerColor = if (isReminderSent) {
                                                Color(0xFFE8F7F2)
                                            } else {
                                                Color(0xFFF3F6F5)
                                            },
                                            disabledContentColor = if (isReminderSent) {
                                                Green
                                            } else {
                                                Color(0xFF8A9A96)
                                            }
                                        )
                                    ) {
                                        if (isSendingReminder) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(15.dp),
                                                color = Green,
                                                strokeWidth = 2.dp
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = "Đang gửi...",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        } else {
                                            Icon(
                                                painter = painterResource(
                                                    id = if (isReminderSent) {
                                                        R.drawable.ic_check
                                                    } else {
                                                        R.drawable.ic_message_circle
                                                    }
                                                ),
                                                contentDescription = null,
                                                tint = if (isReminderSent || canSendReminder) {
                                                    Green
                                                } else {
                                                    Color(0xFF8A9A96)
                                                },
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = if (isReminderSent) {
                                                    "Đã gửi nhắc"
                                                } else {
                                                    "Gửi lời nhắc"
                                                },
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }

                                if (reminderError != null) {
                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(10.dp),
                                        color = Color.White,
                                        border = BorderStroke(1.dp, Red)
                                    ) {
                                        Text(
                                            text = reminderError,
                                            color = Red,
                                            fontSize = 12.sp,
                                            modifier = Modifier.padding(
                                                horizontal = 10.dp,
                                                vertical = 8.dp
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // TIẾN ĐỘ HÔM NAY - 3 Ô THEO FIGMA
                    if (canViewDoses) {
                        FamilyCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (
                                        selectedDate == todayString()
                                    ) {
                                        "Tiến độ hôm nay"
                                    } else {
                                        "Tiến độ ngày đã chọn"
                                    },
                                    fontWeight = FontWeight.Bold,
                                    color = Dark,
                                    fontSize = 17.sp
                                )

                                Text(
                                    text = "$takenCount/$totalCount liều",
                                    fontWeight = FontWeight.Bold,
                                    color = Green,
                                    fontSize = 15.sp
                                )
                            }

                            if (doses.isEmpty()) {
                                Text(
                                    text = if (loading) {
                                        "Đang tải liều uống..."
                                    } else {
                                        "Chưa có liều uống trong ngày này."
                                    },
                                    fontSize = 13.sp,
                                    color = Muted
                                )
                            } else {
                                doses.chunked(3).forEach { group ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement =
                                            Arrangement.spacedBy(6.dp)
                                    ) {
                                        group.forEach { dose ->
                                            DoseProgressTile(
                                                dose = dose,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }

                                        repeat(3 - group.size) {
                                            Spacer(
                                                Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // HOẠT ĐỘNG GẦN ĐÂY
                    if (canViewDoses) {
                        Column(
                            verticalArrangement =
                                Arrangement.spacedBy(10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Hoạt động gần đây",
                                    fontSize = 18.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Dark
                                )

                                TextButton(
                                    onClick = {
                                        showAllDoses = true
                                    },
                                    enabled = !loading
                                ) {
                                    Text(
                                        text = "Xem tất cả",
                                        color = Green,
                                        fontSize = 12.sp
                                    )
                                }
                            }

                            if (recentActivities.isEmpty()) {
                                Text(
                                    text = "Chưa có dữ liệu liều uống " +
                                            "trong ngày được chọn.",
                                    color = Muted,
                                    fontSize = 13.sp
                                )
                            } else {
                                recentActivities.take(3).forEach { dose ->
                                    RecentActivityRow(dose)
                                }
                            }
                        }
                    }

                    // ĐỔI NGÀY
                    if (canViewDoses) {
                        FamilyCard {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.SpaceBetween
                            ) {
                                TextButton(
                                    onClick = {
                                        selectedDate = shiftDate(
                                            selectedDate,
                                            -1
                                        )
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            id = R.drawable.ic_chevron_left
                                        ),
                                        contentDescription = "Ngày trước",
                                        tint = Green,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }

                                Column(
                                    horizontalAlignment =
                                        Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = displayDate(selectedDate),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 17.sp,
                                        color = Dark
                                    )

                                    if (selectedDate == todayString()) {
                                        Text(
                                            "Hôm nay",
                                            color = Green,
                                            fontSize = 12.sp
                                        )
                                    }
                                }

                                TextButton(
                                    onClick = {
                                        selectedDate = shiftDate(
                                            selectedDate,
                                            1
                                        )
                                    }
                                ) {
                                    Icon(
                                        painter = painterResource(
                                            id = R.drawable.ic_chevron_right
                                        ),
                                        contentDescription = "Ngày sau",
                                        tint = Green,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    }

                    // LỊCH THUỐC - DỊCH ĐƠN VỊ TIẾNG VIỆT
                    if (canViewSchedule) {
                        FamilyCard {
                            Text(
                                text = "Lịch uống thuốc được chia sẻ",
                                fontWeight = FontWeight.Bold,
                                fontSize = 17.sp,
                                color = Dark
                            )

                            if (sharedSchedules.isEmpty()) {
                                Text(
                                    text = "Chưa có lịch uống thuốc " +
                                            "được máy chủ trả về.",
                                    color = Muted,
                                    fontSize = 13.sp
                                )
                            } else {
                                sharedSchedules.forEach { schedule ->
                                    HorizontalDivider(
                                        color = BorderColor
                                    )

                                    Text(
                                        text = "Giờ uống: " +
                                                schedule.times.joinToString(
                                                    ", "
                                                ) { minutes ->
                                                    String.format(
                                                        Locale.US,
                                                        "%02d:%02d",
                                                        minutes / 60,
                                                        minutes % 60
                                                    )
                                                },
                                        color = Green,
                                        fontWeight = FontWeight.Bold
                                    )

                                    Text(
                                        text = "Liều lượng: " +
                                                "${schedule.doseQuantity} " +
                                                translateDoseUnit(
                                                    schedule.doseUnit.toString()
                                                ),
                                        color = Dark,
                                        fontSize = 14.sp
                                    )
                                }
                            }
                        }
                    }

                    if (sharedError != null) {
                        FamilyCard {
                            Text(
                                text = sharedError,
                                color = Red,
                                fontSize = 13.sp
                            )

                            TextButton(
                                onClick = {
                                    if (canViewSchedule) {
                                        familyViewModel.loadSharedSchedules(
                                            linkId
                                        )
                                    }
                                    if (canViewDoses) {
                                        familyViewModel.loadSharedDoses(
                                            linkId,
                                            selectedDate
                                        )
                                    }
                                }
                            ) {
                                Text("Tải lại")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun FamilyCard(
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = Color.White,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            1.dp,
            BorderColor
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}

@Composable
private fun DoseProgressTile(
    dose: SharedDoseDto,
    modifier: Modifier = Modifier
) {
    val status = dose.status.uppercase()

    val isMissed = status == "MISSED" ||
            (
                    status == "PENDING" &&
                            parseTime(dose.scheduledAt)?.before(Date()) == true
                    )

    val bgColor = when {
        status == "TAKEN" -> Color(0xFFE4F5EA)
        isMissed -> Color(0xFFFFEAE8)
        else -> Color(0xFFF0F4F4)
    }

    val textColor = when {
        status == "TAKEN" -> Green
        isMissed -> Red
        else -> Muted
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .padding(
                horizontal = 5.dp,
                vertical = 12.dp
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Text(
            text = when {
                status == "TAKEN" -> "✓"
                isMissed -> "!"
                else -> "◷"
            },
            fontSize = 17.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )

        Text(
            text = formatTime(dose.scheduledAt),
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = textColor
        )

        Text(
            text = when {
                status == "TAKEN" -> "Đã uống"
                status == "MISSED" -> "Bỏ lỡ"
                isMissed -> "Cần kiểm tra"
                else -> doseStatus(dose)
            },
            fontSize = 10.sp,
            color = textColor,
            textAlign = TextAlign.Center,
            lineHeight = 13.sp
        )
    }
}

@Composable
private fun RecentActivityRow(
    dose: SharedDoseDto
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    when (dose.status.uppercase()) {
                        "TAKEN" -> Color(0xFFE4F5EA)
                        "MISSED" -> RedBg
                        else -> Color(0xFFEAF3FF)
                    }
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = when (dose.status.uppercase()) {
                    "TAKEN" -> "✓"
                    "MISSED" -> "!"
                    else -> "◷"
                },
                color = statusColor(dose.status),
                fontWeight = FontWeight.Bold
            )
        }

        Spacer(Modifier.width(10.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = doseStatus(dose),
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = Dark
            )

            Text(
                text = "Liều lúc ${formatTime(dose.scheduledAt)}",
                fontSize = 12.sp,
                color = Muted
            )
        }

        Text(
            text = formatTime(
                dose.actionAt ?: dose.scheduledAt
            ),
            color = Muted,
            fontSize = 11.sp
        )
    }
}

@Composable
private fun DoseListCard(
    dose: SharedDoseDto
) {
    Surface(
        color = Background,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            BorderColor
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Text(
                text = "Liều lúc ${formatTime(dose.scheduledAt)}",
                color = Dark,
                fontWeight = FontWeight.Bold
            )

            Text(
                text = doseStatus(dose),
                color = statusColor(dose.status),
                fontSize = 13.sp
            )

            if (dose.actionAt != null) {
                Text(
                    text = "Thời điểm ghi nhận: " +
                            formatTime(dose.actionAt),
                    color = Muted,
                    fontSize = 12.sp
                )
            }
        }
    }
}

private fun translateDoseUnit(
    unit: String
): String {
    return when (unit.trim().uppercase()) {
        "TABLET", "TABLETS", "TAB" -> "viên"
        "CAPSULE", "CAPSULES", "CAP" -> "viên nang"
        "ML", "MILLILITER", "MILLILITERS" -> "ml"
        "MG", "MILLIGRAM" -> "mg"
        "DROP", "DROPS" -> "giọt"
        "SACHET", "SACHETS" -> "gói"
        "PUFF", "PUFFS" -> "nhát xịt"
        "PATCH", "PATCHES" -> "miếng dán"
        "UNIT", "UNITS" -> "đơn vị"
        else -> unit.lowercase(Locale.ROOT)
    }
}

private fun todayString(): String {
    val format = SimpleDateFormat(
        "yyyy-MM-dd",
        Locale.US
    )
    format.timeZone = VietnamZone
    return format.format(Date())
}

private fun shiftDate(
    date: String,
    offset: Int
): String {
    return try {
        val format = SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.US
        )
        format.timeZone = VietnamZone
        format.isLenient = false

        val parsed = format.parse(date) ?: return date

        val calendar = Calendar.getInstance(VietnamZone)
        calendar.time = parsed
        calendar.add(Calendar.DAY_OF_MONTH, offset)

        format.format(calendar.time)
    } catch (_: Exception) {
        date
    }
}

private fun displayDate(
    date: String
): String {
    val parts = date.split("-")
    return if (parts.size == 3) {
        "${parts[2]}/${parts[1]}/${parts[0]}"
    } else {
        date
    }
}

private fun parseTime(
    value: String?
): Date? {
    if (value.isNullOrBlank()) return null

    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSSXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mmXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSSSSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss"
    )

    for (pattern in patterns) {
        try {
            val parser = SimpleDateFormat(
                pattern,
                Locale.US
            )

            parser.timeZone = TimeZone.getTimeZone("UTC")
            parser.isLenient = false

            val parsed = parser.parse(value)

            if (parsed != null) {
                return parsed
            }
        } catch (_: Exception) {
        }
    }

    return null
}

private fun formatTime(
    value: String?
): String {
    val parsed = parseTime(value)
        ?: return "--:--"

    val format = SimpleDateFormat(
        "HH:mm",
        Locale.US
    )

    format.timeZone = VietnamZone
    return format.format(parsed)
}

private fun doseStatus(
    dose: SharedDoseDto
): String {
    return when (dose.status.uppercase()) {
        "TAKEN" -> "Đã uống thuốc"
        "MISSED" -> "Bỏ lỡ liều"
        "SKIPPED" -> "Đã bỏ qua"
        "SNOOZED" -> "Đã hoãn"
        "PENDING" -> {
            if (
                parseTime(dose.scheduledAt)
                    ?.before(Date()) == true
            ) {
                "Chưa xác nhận liều"
            } else {
                "Chờ uống"
            }
        }
        "CANCELLED" -> "Đã hủy"
        else -> "Chưa xác định"
    }
}

private fun statusColor(
    status: String
): Color {
    return when (status.uppercase()) {
        "TAKEN" -> Green
        "MISSED" -> Red
        "SKIPPED" -> Muted
        else -> Amber
    }
}
