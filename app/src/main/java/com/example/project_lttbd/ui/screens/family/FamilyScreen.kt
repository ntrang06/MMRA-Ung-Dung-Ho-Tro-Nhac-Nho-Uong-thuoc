
package com.example.project_lttbd.ui.screens.family

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.project_lttbd.R
import com.example.project_lttbd.data.model.UserProfileManager
import com.example.project_lttbd.data.remote.dto.family.SharedDoseDto
import com.example.project_lttbd.ui.viewmodel.FamilyViewModel
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val Green = Color(0xFF116F65)
private val Dark = Color(0xFF102A2A)
private val Gray = Color(0xFF526565)
private val Background = Color(0xFFF7FAF9)
private val Border = Color(0xFFDCE7E3)
private val GreenLight = Color(0xFFD9EEEA)
private val Red = Color(0xFFA83E39)
private val RedLight = Color(0xFFFBE8E5)
private val Blue = Color(0xFF3475A5)

private val VietnamZone =
    TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

@Composable
fun FamilyScreen(
    onMemberClick: (linkId: String) -> Unit,
    onInviteClick: () -> Unit,
    onInviteDetailClick: () -> Unit,
    onAlertsClick: () -> Unit,
    onAccountClick: () -> Unit,
    modifier: Modifier = Modifier,
    onPermissionsClick: (linkId: String) -> Unit = {},
    familyViewModel: FamilyViewModel = viewModel()
) {
    val context = LocalContext.current
    val members = familyViewModel.members

    var selectedLinkId by remember {
        mutableStateOf<String?>(null)
    }

    var showAddMenu by remember {
        mutableStateOf(false)
    }

    var showAllDoses by remember {
        mutableStateOf(false)
    }

    var showMemberMenu by remember {
        mutableStateOf(false)
    }

    var showRevokeDialog by remember {
        mutableStateOf(false)
    }

    val today = remember { todayDate() }

    var selectedDate by remember {
        mutableStateOf(today)
    }

    LaunchedEffect(Unit) {
        familyViewModel.loadMembers()
    }

    LaunchedEffect(members) {
        if (members.none { it.linkId == selectedLinkId }) {
            selectedLinkId = members.firstOrNull {
                it.role == "caregiver"
            }?.linkId ?: members.firstOrNull()?.linkId
        }
    }

    val member = members.firstOrNull {
        it.linkId == selectedLinkId
    }

    val isCaregiver = member?.role == "caregiver"
    val isOwner = member?.role == "owner"

    val canViewDoses = isCaregiver &&
            member?.permissions?.viewDoseStatus == true

    var requestedLinkId by remember {
        mutableStateOf<String?>(null)
    }

    LaunchedEffect(selectedLinkId, canViewDoses, selectedDate) {
        requestedLinkId = null

        val id = selectedLinkId

        if (id != null && canViewDoses) {
            requestedLinkId = id

            familyViewModel.loadSharedDoses(
                id,
                selectedDate
            )
        }
    }

    val ready = canViewDoses &&
            requestedLinkId == selectedLinkId &&
            familyViewModel.activeDoseDate == selectedDate &&
            !familyViewModel.isLoadingSharedData &&
            familyViewModel.sharedDataError == null

    val doses = if (ready) {
        familyViewModel.sharedDoses.filter {
            !it.status.equals(
                "CANCELLED",
                ignoreCase = true
            )
        }.sortedBy {
            it.scheduledAt
        }
    } else {
        emptyList()
    }

    val takenCount = doses.count {
        it.status.equals("TAKEN", true)
    }

    val alerts = doses.filter {
        it.status.equals("MISSED", true) ||
                (
                        it.status.equals("PENDING", true) &&
                                parseDate(it.scheduledAt)
                                    ?.before(Date()) == true
                        )
    }

    val recent = doses.sortedByDescending {
        it.actionAt ?: it.scheduledAt
    }

    // DIALOG XEM DANH SÁCH LIỀU THUỐC
    if (showAllDoses && canViewDoses) {
        AlertDialog(
            onDismissRequest = {
                showAllDoses = false
            },
            shape = RoundedCornerShape(18.dp),
            title = {
                Column {
                    Text(
                        "Danh sách liều uống",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Dark
                    )

                    Text(
                        "Người được chăm sóc • ${displayDate(selectedDate)}",
                        fontSize = 12.sp,
                        color = Gray
                    )
                }
            },
            text = {
                if (!ready) {
                    Text(
                        familyViewModel.sharedDataError
                            ?: "Đang tải dữ liệu...",
                        color = Gray
                    )
                } else if (doses.isEmpty()) {
                    Text(
                        if (selectedDate == today) {
                            "Chưa có liều thuốc hôm nay."
                        } else {
                            "Chưa có liều thuốc trong ngày ${displayDate(selectedDate)}."
                        },
                        color = Gray
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 420.dp),
                        verticalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = doses,
                            key = { it.doseId }
                        ) { dose ->
                            DoseDetailRow(dose)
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

    if (showRevokeDialog && selectedLinkId != null) {
        AlertDialog(
            onDismissRequest = {
                showRevokeDialog = false
            },
            title = {
                Text("Hủy liên kết?")
            },
            text = {
                Text(
                    "Hai tài khoản sẽ ngừng chia sẻ " +
                            "dữ liệu thuốc qua liên kết này."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !familyViewModel.isRevokingLink,
                    onClick = {
                        selectedLinkId?.let { id ->
                            familyViewModel.revokeLink(id) {
                                showRevokeDialog = false
                                selectedLinkId = null
                            }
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
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Spacer(Modifier.height(8.dp))

            // HEADER
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 46.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement =
                        Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Theo dõi người thân",
                        fontSize = 20.sp,
                        lineHeight = 24.sp,
                        fontWeight = FontWeight.Bold,
                        color = Dark,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Text(
                        text = "Cập nhật từ dữ liệu chia sẻ",
                        fontSize = 11.sp,
                        color = Gray
                    )
                }

                IconButton(
                    onClick = onAlertsClick,
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        painter = painterResource(
                            R.drawable.ic_bell
                        ),
                        contentDescription = "Cảnh báo người thân",
                        modifier = Modifier.size(20.dp),
                        tint = Dark
                    )
                }

                Box {
                    IconButton(
                        onClick = {
                            showAddMenu = true
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            painter = painterResource(
                                R.drawable.ic_user_plus
                            ),
                            contentDescription = "Thêm người thân",
                            modifier = Modifier.size(22.dp),
                            tint = Dark
                        )
                    }

                    DropdownMenu(
                        expanded = showAddMenu,
                        onDismissRequest = {
                            showAddMenu = false
                        }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text("Tạo lời mời")
                            },
                            onClick = {
                                showAddMenu = false
                                onInviteClick()
                            }
                        )

                        DropdownMenuItem(
                            text = {
                                Text("Nhập mã lời mời")
                            },
                            onClick = {
                                showAddMenu = false
                                onInviteDetailClick()
                            }
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .background(GreenLight)
                            .clickable {
                                onAccountClick()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        val ownAvatar = UserProfileManager.currentAvatarBitmap
                        if (ownAvatar != null) {
                            Image(
                                bitmap = ownAvatar.asImageBitmap(),
                                contentDescription = "Ảnh đại diện tài khoản",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                UserProfileManager.getInitials(),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Bold,
                                color = Green
                            )
                        }
                    }

                    Text(
                        "Tài khoản",
                        fontSize = 10.sp,
                        color = Green
                    )
                }
            }

            if (
                familyViewModel.isLoadingMembers &&
                members.isEmpty()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(100.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Green)
                }
            }

            familyViewModel.membersError?.let {
                DashboardCard {
                    Text(
                        text = it,
                        color = Red
                    )

                    TextButton(
                        onClick = {
                            familyViewModel.loadMembers()
                        }
                    ) {
                        Text("Tải lại", color = Green)
                    }
                }
            }

            // CHƯA CÓ NGƯỜI THÂN
            if (
                members.isEmpty() &&
                !familyViewModel.isLoadingMembers &&
                familyViewModel.membersError == null
            ) {
                DashboardCard {
                    Text(
                        "Chưa có người thân liên kết",
                        fontWeight = FontWeight.Bold,
                        color = Dark
                    )

                    Text(
                        "Nhấn biểu tượng thêm người ở góc " +
                                "trên để tạo lời mời hoặc nhập mã.",
                        fontSize = 13.sp,
                        color = Gray
                    )

                    Button(
                        onClick = {
                            showAddMenu = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Green
                        )
                    ) {
                        Text("Thêm người thân")
                    }
                }
            }

            if (member != null) {
                // HỒ SƠ NGƯỜI THÂN
                DashboardCard(
                    padding = 14,
                    gap = 12
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onMemberClick(member.linkId) }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement =
                            Arrangement.spacedBy(12.dp)
                    ) {
                        FamilyMemberAvatar(
                            displayName = member.memberDisplayName,
                            avatarUrl = member.memberAvatarUrl,
                            size = 54.dp,
                            backgroundColor = GreenLight,
                            textColor = Green,
                            fontSize = 19.sp
                        )

                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement =
                                Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = resolveMemberDisplayName(member),
                                fontSize = 16.sp,
                                lineHeight = 20.sp,
                                fontWeight = FontWeight.Bold,
                                color = Dark,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )

                            Text(
                                text = if (isCaregiver) {
                                    "Người được chăm sóc"
                                } else {
                                    "Người chăm sóc"
                                },
                                fontSize = 12.sp,
                                color = Gray
                            )
                        }

                        Surface(
                            color = Color(0xFFE6F5EC),
                            shape = RoundedCornerShape(100.dp)
                        ) {
                            Text(
                                text = "ĐÃ LIÊN KẾT",
                                modifier = Modifier.padding(
                                    horizontal = 9.dp,
                                    vertical = 5.dp
                                ),
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Green,
                                maxLines = 1
                            )
                        }
                    }

                    HorizontalDivider(color = Border)

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedButton(
                            onClick = { onMemberClick(member.linkId) },
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color(0xFFF2F8F6),
                                contentColor = Green
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_calendar),
                                contentDescription = null,
                                tint = Green,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (isCaregiver) {
                                    "Chi tiết & lịch"
                                } else {
                                    "Chi tiết liên kết"
                                },
                                fontSize = 12.sp,
                                color = Green,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        OutlinedButton(
                            onClick = { onPermissionsClick(member.linkId) },
                            modifier = Modifier
                                .weight(1f)
                                .height(40.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Border),
                            colors = ButtonDefaults.outlinedButtonColors(
                                containerColor = Color(0xFFF2F8F6),
                                contentColor = Green
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_shield_check),
                                contentDescription = null,
                                tint = Green,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(Modifier.width(5.dp))
                            Text(
                                text = if (isOwner) {
                                    "Phân quyền"
                                } else {
                                    "Quyền được cấp"
                                },
                                fontSize = 12.sp,
                                color = Green,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    if (members.size > 1) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    showMemberMenu = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(38.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Border),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    containerColor = Color.White,
                                    contentColor = Green
                                ),
                                contentPadding = PaddingValues(horizontal = 12.dp)
                            ) {
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_users),
                                    contentDescription = null,
                                    tint = Green,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Đổi người thân (${members.size})",
                                    fontSize = 12.sp,
                                    color = Green,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(Modifier.weight(1f))
                                Icon(
                                    painter = painterResource(id = R.drawable.ic_chevron_down),
                                    contentDescription = null,
                                    tint = Green,
                                    modifier = Modifier.size(14.dp)
                                )
                            }

                            DropdownMenu(
                                expanded = showMemberMenu,
                                onDismissRequest = {
                                    showMemberMenu = false
                                }
                            ) {
                                members.forEachIndexed { index, item ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                resolveMemberDisplayName(
                                                    item,
                                                    fallback = "Người thân ${index + 1}"
                                                )
                                            )
                                        },
                                        onClick = {
                                            showMemberMenu = false
                                            showAllDoses = false
                                            selectedLinkId = item.linkId
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                // TÀI KHOẢN ĐƯỢC CHĂM SÓC
                if (isOwner) {
                    DashboardCard {
                        Text(
                            "Bạn là người được chăm sóc",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = Dark
                        )

                        Text(
                            "Người tạo lời mời là người " +
                                    "chăm sóc bạn và có thể xem " +
                                    "dữ liệu đã được chia sẻ.",
                            fontSize = 13.sp,
                            color = Gray
                        )

                        Text(
                            "Bạn tiếp tục quản lý thuốc và " +
                                    "lịch uống tại các tab tương ứng.",
                            fontSize = 13.sp,
                            color = Gray
                        )

                        Button(
                            onClick = {
                                onPermissionsClick(member.linkId)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Green
                            )
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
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
                            Text("Hủy liên kết", color = Red)
                        }

                        familyViewModel.revokeLinkError?.let {
                            Text(it, color = Red, fontSize = 12.sp)
                        }
                    }
                }

                // DASHBOARD NGƯỜI CHĂM SÓC
                if (isCaregiver) {
                    if (!canViewDoses) {
                        DashboardCard {
                            Text(
                                "Chưa được chia sẻ trạng thái liều",
                                fontWeight = FontWeight.Bold,
                                color = Dark
                            )

                            Text(
                                "Chưa thể hiển thị dữ liệu " +
                                        "liều uống từ người thân.",
                                fontSize = 12.sp,
                                color = Gray
                            )
                        }
                    } else {
                        // THANH CHỌN NGÀY
                        DashboardCard(
                            padding = 10,
                            gap = 4
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                IconButton(
                                    onClick = {
                                        selectedDate = shiftDate(selectedDate, -1)
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_chevron_left),
                                        contentDescription = "Ngày trước",
                                        tint = Green,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }

                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(id = R.drawable.ic_calendar),
                                            contentDescription = null,
                                            tint = Green,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Text(
                                            text = displayDate(selectedDate),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp,
                                            color = Dark
                                        )
                                    }

                                    if (selectedDate == today) {
                                        Text(
                                            text = "Hôm nay",
                                            fontSize = 12.sp,
                                            color = Green,
                                            fontWeight = FontWeight.Medium
                                        )
                                    } else {
                                        Text(
                                            text = "Chạm để về hôm nay",
                                            modifier = Modifier.clickable {
                                                selectedDate = today
                                            },
                                            fontSize = 12.sp,
                                            color = Green,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                IconButton(
                                    onClick = {
                                        selectedDate = shiftDate(selectedDate, 1)
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        painter = painterResource(id = R.drawable.ic_chevron_right),
                                        contentDescription = "Ngày sau",
                                        tint = Green,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }

                        if (familyViewModel.isLoadingSharedData) {
                            LinearProgressIndicator(
                                modifier = Modifier.fillMaxWidth(),
                                color = Green
                            )
                        }

                        // CẢNH BÁO TRỄ LIỀU
                        if (alerts.isNotEmpty()) {
                            val alert = alerts.first()

                            val missed = alert.status.equals(
                                "MISSED",
                                ignoreCase = true
                            )

                            val late = lateMinutes(
                                alert.scheduledAt
                            )

                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                color = RedLight,
                                shape = RoundedCornerShape(18.dp),
                                border = BorderStroke(1.dp, Red)
                            ) {
                                Column(
                                    modifier = Modifier.padding(16.dp),
                                    verticalArrangement =
                                        Arrangement.spacedBy(10.dp)
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 42.dp),
                                        horizontalArrangement =
                                            Arrangement.spacedBy(10.dp),
                                        verticalAlignment =
                                            Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(42.dp)
                                                .clip(CircleShape)
                                                .background(Red),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                painter = painterResource(id = R.drawable.ic_triangle_alert),
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(20.dp)
                                            )
                                        }

                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement =
                                                Arrangement.spacedBy(2.dp)
                                        ) {
                                            Text(
                                                text = when {
                                                    missed ->
                                                        "Có liều uống bị bỏ lỡ"
                                                    late != null ->
                                                        "Đã trễ liều $late phút"
                                                    else ->
                                                        "Có liều cần kiểm tra"
                                                },
                                                fontSize = 15.sp,
                                                lineHeight = 18.sp,
                                                fontWeight = FontWeight.Bold,
                                                color = Red,
                                                maxLines = 2
                                            )

                                            Text(
                                                text = "Liều " +
                                                        displayTime(
                                                            alert.scheduledAt
                                                        ),
                                                fontSize = 12.sp,
                                                color = Gray
                                            )
                                        }
                                    }

                                    // DẢI TRẮNG
                                    Surface(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 43.dp),
                                        color = Color.White,
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(
                                                horizontal = 12.dp,
                                                vertical = 9.dp
                                            ),
                                            verticalAlignment =
                                                Alignment.CenterVertically,
                                            horizontalArrangement =
                                                Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = "Liều chưa xác nhận",
                                                modifier = Modifier.weight(1f),
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Dark
                                            )

                                            Surface(
                                                color = RedLight,
                                                shape = RoundedCornerShape(
                                                    100.dp
                                                )
                                            ) {
                                                Text(
                                                    text = if (missed) {
                                                        "BỎ LỠ"
                                                    } else {
                                                        "CHƯA XÁC NHẬN"
                                                    },
                                                    modifier = Modifier.padding(
                                                        horizontal = 10.dp,
                                                        vertical = 6.dp
                                                    ),
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Red,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }

                                    // HAI NÚT HÀNH ĐỘNG (GỌI ĐIỆN DISABLED + GỬI LỜI NHẮC FCM)
                                    val isSendingReminder = familyViewModel.isSendingReminder
                                    val isReminderSent = familyViewModel.remindedDoseIds.contains(alert.doseId)
                                    val canSendReminder = !isSendingReminder && !isReminderSent
                                    val reminderError = familyViewModel.reminderError

                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement =
                                            Arrangement.spacedBy(8.dp)
                                    ) {
                                        Button(
                                            onClick = {},
                                            enabled = false,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            contentPadding = PaddingValues(
                                                horizontal = 8.dp
                                            ),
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
                                                familyViewModel.sendCaregiverReminder(
                                                    linkId = member.linkId,
                                                    doseId = alert.doseId,
                                                    localDate = selectedDate
                                                ) {
                                                    Toast.makeText(
                                                        context,
                                                        "Đã gửi lời nhắc đến người thân",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            },
                                            enabled = canSendReminder,
                                            modifier = Modifier
                                                .weight(1f)
                                                .height(48.dp),
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(
                                                1.5.dp,
                                                when {
                                                    isReminderSent -> Green
                                                    canSendReminder -> Green
                                                    else -> Color(0xFFD1D5DB)
                                                }
                                            ),
                                            contentPadding = PaddingValues(
                                                horizontal = 8.dp
                                            ),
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

                        // TIẾN ĐỘ HÔM NAY
                        DashboardCard(
                            padding = 14,
                            gap = 10
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement =
                                    Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (selectedDate == today) {
                                        "Tiến độ hôm nay"
                                    } else {
                                        "Tiến độ ngày ${displayDate(selectedDate)}"
                                    },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Dark
                                )

                                Text(
                                    text = "$takenCount/${doses.size} liều",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Green
                                )
                            }

                            LinearProgressIndicator(
                                progress = {
                                    if (doses.isEmpty()) 0f else takenCount.toFloat() / doses.size.toFloat()
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(100.dp)),
                                color = Green,
                                trackColor = Color(0xFFE6F0ED)
                            )

                            if (doses.isEmpty()) {
                                Text(
                                    text = if (ready) {
                                        if (selectedDate == today) {
                                            "Chưa có liều uống hôm nay."
                                        } else {
                                            "Chưa có liều uống trong ngày ${displayDate(selectedDate)}."
                                        }
                                    } else {
                                        "Đang tải liều uống..."
                                    },
                                    fontSize = 12.sp,
                                    color = Gray
                                )
                            } else {
                                doses.chunked(3).forEach { group ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement =
                                            Arrangement.spacedBy(8.dp)
                                    ) {
                                        group.forEach { dose ->
                                            ProgressDoseTile(
                                                dose = dose,
                                                modifier = Modifier.weight(1f)
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // HOẠT ĐỘNG & LỊCH TRÌNH LIỀU
                        val hasPastOrRecordedActivity = doses.any { dose ->
                            !dose.status.equals("PENDING", ignoreCase = true) ||
                                parseDate(dose.scheduledAt)?.before(Date()) == true
                        }

                        DashboardCard(
                            padding = 14,
                            gap = 10
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 21.dp),
                                horizontalArrangement =
                                    Arrangement.SpaceBetween,
                                verticalAlignment =
                                    Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (hasPastOrRecordedActivity) {
                                        "Hoạt động trong ngày"
                                    } else {
                                        "Liều uống sắp tới"
                                    },
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Dark
                                )

                                Text(
                                    text = "Xem tất cả",
                                    modifier = Modifier.clickable {
                                        showAllDoses = true
                                    },
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Green
                                )
                            }

                            if (recent.isEmpty()) {
                                Text(
                                    text = if (ready) {
                                        if (selectedDate == today) {
                                            "Chưa có hoạt động hôm nay."
                                        } else {
                                            "Chưa có dữ liệu liều uống trong ngày ${displayDate(selectedDate)}."
                                        }
                                    } else {
                                        "Đang tải hoạt động..."
                                    },
                                    fontSize = 12.sp,
                                    color = Gray
                                )
                            } else {
                                val displayedRecent = recent.take(3)
                                displayedRecent.forEachIndexed { index, dose ->
                                    if (index > 0) {
                                        HorizontalDivider(color = Border)
                                    }
                                    RecentDoseActivity(dose)
                                }
                            }
                        }
                    }

                    familyViewModel.sharedDataError?.let {
                        DashboardCard {
                            Text(
                                it,
                                fontSize = 12.sp,
                                color = Red
                            )

                            TextButton(
                                onClick = {
                                    selectedLinkId?.let { id ->
                                        familyViewModel.loadSharedDoses(
                                            id,
                                            selectedDate
                                        )
                                    }
                                }
                            ) {
                                Text("Thử lại", color = Green)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun DashboardCard(
    padding: Int = 14,
    gap: Int = 12,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        border = BorderStroke(1.dp, Border)
    ) {
        Column(
            modifier = Modifier.padding(padding.dp),
            verticalArrangement = Arrangement.spacedBy(gap.dp),
            content = content
        )
    }
}

@Composable
private fun ProgressDoseTile(
    dose: SharedDoseDto,
    modifier: Modifier = Modifier
) {
    val status = dose.status.uppercase()

    val late = status == "MISSED" ||
            (
                    status == "PENDING" &&
                            parseDate(dose.scheduledAt)
                                ?.before(Date()) == true
                    )

    val background = when {
        status == "TAKEN" -> Color(0xFFE5F5EB)
        late -> Color(0xFFFBE8E6)
        else -> Color(0xFFF0F5F4)
    }

    val foreground = when {
        status == "TAKEN" -> Green
        late -> Red
        else -> Gray
    }

    val iconRes = when {
        status == "TAKEN" -> R.drawable.ic_check
        late -> R.drawable.ic_triangle_alert
        else -> R.drawable.ic_clock
    }

    val statusLabel = when {
        status == "TAKEN" -> "Đã uống"
        status == "MISSED" -> "Bỏ lỡ"
        status == "SKIPPED" -> "Đã bỏ qua"
        status == "SNOOZED" -> "Đã hoãn"
        late -> "Trễ giờ"
        else -> "Sắp tới"
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(background)
            .padding(vertical = 10.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            tint = foreground,
            modifier = Modifier.size(18.dp)
        )

        Text(
            text = displayTime(dose.scheduledAt),
            fontSize = 14.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Bold,
            color = foreground,
            textAlign = TextAlign.Center,
            maxLines = 1
        )

        Text(
            text = statusLabel,
            fontSize = 11.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.Medium,
            color = foreground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RecentDoseActivity(
    dose: SharedDoseDto
) {
    val status = dose.status.uppercase()
    val taken = status == "TAKEN"
    val missed = status == "MISSED"
    val skipped = status == "SKIPPED"
    val late = status == "PENDING" &&
            parseDate(dose.scheduledAt)?.before(Date()) == true
    val isUpcoming = !taken && !missed && !late && !skipped

    val background = when {
        taken -> Color(0xFFE4F5EA)
        missed || late -> RedLight
        skipped -> Color(0xFFF0F4F4)
        else -> Color(0xFFE9F3FB)
    }

    val foreground = when {
        taken -> Green
        missed || late -> Red
        skipped -> Gray
        else -> Blue
    }

    val iconRes = when {
        taken -> R.drawable.ic_check
        missed || late -> R.drawable.ic_triangle_alert
        else -> R.drawable.ic_clock
    }

    val titleText = when {
        taken -> "Đã uống thuốc"
        missed -> "Bỏ lỡ liều"
        late -> "Chưa xác nhận liều"
        skipped -> "Đã bỏ qua"
        status == "SNOOZED" -> "Đã hoãn liều"
        else -> "Liều sắp tới"
    }

    val scheduledTime = displayTime(dose.scheduledAt)
    val subtitleText = when {
        !dose.actionAt.isNullOrBlank() ->
            "Liều $scheduledTime • Ghi nhận lúc ${displayTime(dose.actionAt)}"
        isUpcoming ->
            "Dự kiến uống lúc $scheduledTime"
        else ->
            "Liều lúc $scheduledTime • Chưa xác nhận"
    }

    val chipLabel = when {
        taken -> "Đã uống"
        missed -> "Bỏ lỡ"
        late -> "Quá giờ"
        skipped -> "Bỏ qua"
        status == "SNOOZED" -> "Đã hoãn"
        else -> "Sắp tới"
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .background(background),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(id = iconRes),
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(16.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement =
                Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = titleText,
                fontSize = 13.sp,
                lineHeight = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = Dark,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = subtitleText,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = Gray,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Surface(
            color = background,
            shape = RoundedCornerShape(100.dp)
        ) {
            Text(
                text = chipLabel,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = foreground,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun DoseDetailRow(
    dose: SharedDoseDto
) {
    Surface(
        color = Background,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, Border)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = "Liều " +
                        displayTime(dose.scheduledAt),
                fontWeight = FontWeight.Bold,
                color = Dark,
                fontSize = 13.sp
            )

            Text(
                text = doseStatus(dose),
                fontSize = 12.sp,
                color = Gray
            )

            dose.actionAt?.let {
                Text(
                    text = "Ghi nhận lúc " +
                            displayTime(it),
                    fontSize = 11.sp,
                    color = Gray
                )
            }
        }
    }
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
                parseDate(dose.scheduledAt)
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

private fun todayDate(): String {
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

private fun parseDate(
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
            if (parsed != null) return parsed
        } catch (_: Exception) {
        }
    }

    return null
}

private fun displayTime(
    value: String?
): String {
    val date = parseDate(value) ?: return "--:--"

    val format = SimpleDateFormat(
        "HH:mm",
        Locale.US
    )
    format.timeZone = VietnamZone

    return format.format(date)
}

private fun lateMinutes(
    value: String?
): Long? {
    val scheduled = parseDate(value) ?: return null
    val minutes = (Date().time - scheduled.time) / 60000L

    return minutes.takeIf { it >= 0 }
}
