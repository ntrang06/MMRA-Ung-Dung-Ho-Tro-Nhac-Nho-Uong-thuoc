package com.example.project_lttbd.ui.screens.family

import android.widget.Toast
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.project_lttbd.R
import com.example.project_lttbd.data.model.UserProfileManager
import com.example.project_lttbd.data.remote.dto.family.FamilyMemberResponseDto
import com.example.project_lttbd.data.remote.dto.family.SharedDoseDto
import com.example.project_lttbd.ui.viewmodel.FamilyViewModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val VietnamZone =
    TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

private data class FamilyColors(
    val primary: Color,
    val text: Color,
    val secondaryText: Color,
    val background: Color,
    val surface: Color,
    val border: Color,
    val greenLight: Color,
    val red: Color,
    val redLight: Color,
    val blue: Color,
    val blueLight: Color,
    val neutral: Color,
    val darkMode: Boolean
)

@Composable
private fun familyColors(): FamilyColors {
    val darkMode =
        MaterialTheme.colorScheme.background.luminance() < 0.5f

    return if (darkMode) {
        FamilyColors(
            primary = Color(0xFFA7E4D6),
            text = Color(0xFFF0F8F5),
            secondaryText = Color(0xFFC0D0C9),
            background = Color(0xFF172722),
            surface = Color(0xFF263A34),
            border = Color(0xFF405B52),
            greenLight = Color(0xFF355A4E),
            red = Color(0xFFFFB5AE),
            redLight = Color(0xFF492C2C),
            blue = Color(0xFFA4D2F5),
            blueLight = Color(0xFF293F50),
            neutral = Color(0xFF30463F),
            darkMode = true
        )
    } else {
        FamilyColors(
            primary = Color(0xFF116F65),
            text = Color(0xFF102A2A),
            secondaryText = Color(0xFF526565),
            background = Color(0xFFF7FAF9),
            surface = Color.White,
            border = Color(0xFFDCE7E3),
            greenLight = Color(0xFFDFF1E9),
            red = Color(0xFFA83E39),
            redLight = Color(0xFFFBE8E5),
            blue = Color(0xFF3475A5),
            blueLight = Color(0xFFE9F3FB),
            neutral = Color(0xFFF0F5F4),
            darkMode = false
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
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
    val colors = familyColors()
    val members = familyViewModel.members

    var selectedLinkId by remember(familyViewModel) {
        mutableStateOf(
            familyViewModel.activeDoseLinkId
                ?: familyViewModel.members.firstOrNull {
                    it.role == "caregiver"
                }?.linkId
                ?: familyViewModel.members.firstOrNull()?.linkId
        )
    }

    var showRevokeDialog by remember {
        mutableStateOf(false)
    }

    var isRefreshing by remember {
        mutableStateOf(false)
    }

    var hasLoadedMembers by remember(familyViewModel) {
        mutableStateOf(
            familyViewModel.hasLoadedMembers
        )
    }

    var verifiedRevision by remember(familyViewModel) {
        mutableIntStateOf(-1)
    }

    var revision by remember {
        mutableIntStateOf(0)
    }

    var now by remember {
        mutableStateOf(System.currentTimeMillis())
    }

    val today = todayDate()

    var selectedDate by remember(familyViewModel) {
        mutableStateOf(today)
    }

    var requestedLinkId by remember(familyViewModel) {
        mutableStateOf(
            familyViewModel.activeDoseLinkId
        )
    }

    var requestedDate by remember(familyViewModel) {
        mutableStateOf(
            familyViewModel.activeDoseDate
        )
    }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    LaunchedEffect(revision, familyViewModel) {
        verifiedRevision = -1

        try {
            familyViewModel.loadMembers(
                forceRefresh = true
            )

            snapshotFlow {
                familyViewModel.isLoadingMembers
            }.first { loading ->
                !loading
            }

            if (familyViewModel.membersError == null) {
                val updatedMembers =
                    familyViewModel.members

                val selected =
                    updatedMembers.firstOrNull {
                        it.linkId == selectedLinkId
                    } ?: updatedMembers.firstOrNull {
                        it.role == "caregiver"
                    } ?: updatedMembers.firstOrNull()

                selectedLinkId = selected?.linkId
                verifiedRevision = revision
            }
        } finally {
            hasLoadedMembers =
                familyViewModel.hasLoadedMembers

            if (verifiedRevision != revision) {
                isRefreshing = false
            }
        }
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

    val canViewDoses =
        isCaregiver &&
                member?.permissions?.viewDoseStatus == true

    val loadingMembers =
        !hasLoadedMembers &&
                !familyViewModel.hasLoadedMembers &&
                (
                        familyViewModel.isLoadingMembers ||
                                verifiedRevision != revision
                        ) &&
                familyViewModel.membersError == null

    LaunchedEffect(
        selectedLinkId,
        selectedDate,
        canViewDoses,
        revision,
        verifiedRevision,
        familyViewModel.isLoadingMembers
    ) {
        val id = selectedLinkId

        if (
            id != null &&
            canViewDoses &&
            !isRefreshing &&
            familyViewModel.membersError == null &&
            familyViewModel.hasCachedSharedDoses(
                id,
                selectedDate
            )
        ) {
            val alreadyDisplayed =
                familyViewModel.hasLoadedSharedDoses &&
                        familyViewModel.activeDoseLinkId == id &&
                        familyViewModel.activeDoseDate == selectedDate

            if (!alreadyDisplayed) {
                familyViewModel.loadSharedDoses(
                    linkId = id,
                    date = selectedDate,
                    forceRefresh = false
                )
            }

            requestedLinkId = id
            requestedDate = selectedDate
        }

        if (
            familyViewModel.isLoadingMembers ||
            verifiedRevision != revision
        ) {
            return@LaunchedEffect
        }

        if (
            id != null &&
            canViewDoses &&
            familyViewModel.membersError == null
        ) {
            requestedLinkId = id
            requestedDate = selectedDate

            familyViewModel.loadSharedDoses(
                linkId = id,
                date = selectedDate,
                forceRefresh = true
            )

            snapshotFlow {
                familyViewModel.isLoadingSharedData
            }.first { loading ->
                !loading
            }
        } else {
            requestedLinkId = null
            requestedDate = null
        }

        isRefreshing = false
    }

    val hasDisplayableDoses =
        canViewDoses &&
                familyViewModel.hasLoadedSharedDoses &&
                familyViewModel.membersError == null &&
                familyViewModel.sharedDataError == null &&
                familyViewModel.activeDoseLinkId == selectedLinkId &&
                familyViewModel.activeDoseDate == selectedDate

    val hasValidCachedDoses =
        selectedLinkId?.let { id ->
            familyViewModel.hasCachedSharedDoses(
                id,
                selectedDate
            )
        } == true

    val ready =
        hasDisplayableDoses &&
                (
                        hasValidCachedDoses ||
                                (
                                        verifiedRevision == revision &&
                                                !familyViewModel.isLoadingMembers &&
                                                !familyViewModel.isLoadingSharedData &&
                                                requestedLinkId == selectedLinkId &&
                                                requestedDate == selectedDate
                                        )
                        )

    val loadingDoses =
        canViewDoses &&
                !ready &&
                familyViewModel.sharedDataError == null &&
                familyViewModel.membersError == null &&
                (
                        verifiedRevision != revision ||
                                familyViewModel.isLoadingMembers ||
                                requestedLinkId != selectedLinkId ||
                                requestedDate != selectedDate ||
                                familyViewModel.isLoadingSharedData
                        )

    val doses = if (ready) {
        familyViewModel.sharedDoses
            .filter {
                !it.status.equals(
                    "CANCELLED",
                    ignoreCase = true
                )
            }
            .sortedBy {
                parseDate(it.scheduledAt)
                    ?.time ?: Long.MAX_VALUE
            }
    } else {
        emptyList()
    }

    val takenCount = doses.count {
        it.status.equals("TAKEN", true)
    }

    val alerts = doses.filter {
        it.status.equals("MISSED", true) ||
                isLate(it, now)
    }

    val recent = doses.filter {
        !it.status.equals("PENDING", true) ||
                isLate(it, now)
    }.sortedByDescending {
        parseDate(it.actionAt ?: it.scheduledAt)
            ?.time ?: 0L
    }

    val refresh: () -> Unit = {
        if (
            !isRefreshing &&
            !familyViewModel.isLoadingMembers &&
            !familyViewModel.isRevokingLink
        ) {
            isRefreshing = true

            verifiedRevision = -1
            requestedLinkId = null
            requestedDate = null

            revision++
        }
    }

    if (showRevokeDialog && member != null) {
        AlertDialog(
            onDismissRequest = {
                showRevokeDialog = false
            },
            containerColor = colors.surface,
            title = {
                Text(
                    text = "Hủy liên kết?",
                    color = colors.text
                )
            },
            text = {
                Text(
                    text = "Hai tài khoản sẽ ngừng chia sẻ dữ liệu thuốc qua liên kết này.",
                    color = colors.secondaryText
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !familyViewModel.isRevokingLink,
                    onClick = {
                        familyViewModel.revokeLink(
                            member.linkId
                        ) {
                            showRevokeDialog = false
                            selectedLinkId = null
                        }
                    }
                ) {
                    Text(
                        text = "Hủy liên kết",
                        color = colors.red
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showRevokeDialog = false
                    }
                ) {
                    Text(
                        text = "Quay lại",
                        color = colors.primary
                    )
                }
            }
        )
    }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = refresh,
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(
                    rememberScrollState()
                )
                .padding(
                    horizontal = 16.dp,
                    vertical = 10.dp
                ),
            verticalArrangement =
                Arrangement.spacedBy(10.dp)
        ) {
            FamilyHeader(
                colors = colors,
                isRefreshing = isRefreshing,
                onInviteClick = onInviteClick,
                onInviteDetailClick = onInviteDetailClick,
                onAlertsClick = onAlertsClick,
                onAccountClick = onAccountClick
            )

            when {
                loadingMembers -> {
                    FamilyLoadingSkeleton(
                        colors = colors,
                        cardCount = 3
                    )
                }

                familyViewModel.membersError != null -> {
                    FamilyErrorCard(
                        message =
                            familyViewModel.membersError.orEmpty(),
                        colors = colors,
                        onRetry = refresh
                    )
                }

                members.isEmpty() -> {
                    DashboardCard(colors = colors) {
                        Text(
                            text = "Chưa có người thân liên kết",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.text
                        )

                        Text(
                            text = "Thêm người thân để chia sẻ và theo dõi lịch uống thuốc.",
                            fontSize = 13.sp,
                            color = colors.secondaryText
                        )

                        if (UserProfileManager.canCreateInvitation) {
                            Button(
                                onClick = onInviteClick,
                                modifier =
                                    Modifier.fillMaxWidth(),
                                shape =
                                    RoundedCornerShape(10.dp),
                                colors =
                                    ButtonDefaults.buttonColors(
                                        containerColor =
                                            colors.primary,
                                        contentColor =
                                            if (colors.darkMode) {
                                                Color(0xFF172722)
                                            } else {
                                                Color.White
                                            }
                                    )
                            ) {
                                Text("Tạo lời mời")
                            }
                        }

                        if (UserProfileManager.canJoinByInvitationCode) {
                            OutlinedButton(
                                onClick =
                                    onInviteDetailClick,
                                modifier =
                                    Modifier.fillMaxWidth(),
                                shape =
                                    RoundedCornerShape(10.dp),
                                border = BorderStroke(
                                    1.dp,
                                    colors.primary
                                )
                            ) {
                                Text(
                                    text = "Nhập mã lời mời",
                                    color = colors.primary
                                )
                            }
                        }
                    }
                }

                member != null -> {
                    FamilyMemberCard(
                        member = member,
                        members = members,
                        colors = colors,
                        enabled = !isRefreshing,
                        onMemberSelected = { id ->
                            selectedLinkId = id
                        },
                        onRevokeClick = {
                            showRevokeDialog = true
                        }
                    )

                    if (isOwner) {
                        DashboardCard(colors = colors) {
                            Text(
                                text = "Bạn là người được chăm sóc",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.text
                            )

                            Text(
                                text = "Người chăm sóc có thể xem dữ liệu thuốc và lịch uống mà bạn đã đồng ý chia sẻ.",
                                fontSize = 13.sp,
                                lineHeight = 19.sp,
                                color = colors.secondaryText
                            )

                            familyViewModel.revokeLinkError?.let { error ->
                                Text(
                                    text = error,
                                    fontSize = 12.sp,
                                    color = colors.red
                                )
                            }
                        }
                    }

                    if (isCaregiver) {
                        if (!canViewDoses) {
                            DashboardCard(colors = colors) {
                                Text(
                                    text = "Chưa được chia sẻ trạng thái liều",
                                    fontWeight = FontWeight.Bold,
                                    color = colors.text
                                )

                                Text(
                                    text = "Người thân chưa cấp quyền xem dữ liệu liều uống.",
                                    fontSize = 13.sp,
                                    color = colors.secondaryText
                                )
                            }
                        } else {
                            FamilyDateSelector(
                                selectedDate = selectedDate,
                                today = today,
                                colors = colors,
                                enabled = !isRefreshing,
                                onPrevious = {
                                    selectedDate = shiftDate(
                                        selectedDate,
                                        -1
                                    )
                                },
                                onNext = {
                                    selectedDate = shiftDate(
                                        selectedDate,
                                        1
                                    )
                                },
                                onToday = {
                                    selectedDate = today
                                }
                            )

                            when {
                                loadingDoses -> {
                                    FamilyLoadingSkeleton(
                                        colors = colors,
                                        cardCount = 3
                                    )
                                }

                                familyViewModel.sharedDataError != null -> {
                                    FamilyErrorCard(
                                        message =
                                            familyViewModel.sharedDataError.orEmpty(),
                                        colors = colors,
                                        onRetry = refresh
                                    )
                                }

                                ready -> {
                                    if (alerts.isNotEmpty()) {
                                        val alert =
                                            alerts.first()

                                        LateDoseCard(
                                            dose = alert,
                                            colors = colors,
                                            now = now,
                                            isSendingReminder =
                                                familyViewModel.isSendingReminder ||
                                                        familyViewModel.isLoadingMembers ||
                                                        familyViewModel.isLoadingSharedData ||
                                                        verifiedRevision != revision,
                                            isReminderSent =
                                                familyViewModel.remindedDoseIds
                                                    .contains(
                                                        alert.doseId
                                                    ),
                                            reminderError =
                                                familyViewModel.reminderError,
                                            onSendReminder = {
                                                familyViewModel.sendCaregiverReminder(
                                                    linkId =
                                                        member.linkId,
                                                    doseId =
                                                        alert.doseId,
                                                    localDate =
                                                        selectedDate
                                                ) {
                                                    Toast.makeText(
                                                        context,
                                                        "Đã gửi lời nhắc đến người thân",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            }
                                        )
                                    }

                                    FamilyProgressCard(
                                        doses = doses,
                                        takenCount =
                                            takenCount,
                                        selectedDate =
                                            selectedDate,
                                        today = today,
                                        now = now,
                                        colors = colors
                                    )

                                    RecentActivities(
                                        recent = recent,
                                        colors = colors,
                                        now = now,
                                        selectedDate =
                                            selectedDate,
                                        today = today,
                                        onViewMore = {
                                            onMemberClick(
                                                member.linkId
                                            )
                                        }
                                    )
                                }

                                else -> {
                                    FamilyLoadingSkeleton(
                                        colors = colors,
                                        cardCount = 3
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(
                Modifier.height(12.dp)
            )
        }
    }
}

@Composable
private fun FamilyHeader(
    colors: FamilyColors,
    isRefreshing: Boolean,
    onInviteClick: () -> Unit,
    onInviteDetailClick: () -> Unit,
    onAlertsClick: () -> Unit,
    onAccountClick: () -> Unit
) {
    var showAddMenu by remember {
        mutableStateOf(false)
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement =
                Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "Theo dõi người thân",
                fontSize = 20.sp,
                lineHeight = 24.sp,
                fontWeight = FontWeight.Bold,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = if (isRefreshing) {
                    "Đang cập nhật dữ liệu..."
                } else {
                    "Cập nhật từ dữ liệu chia sẻ"
                },
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = colors.secondaryText
            )
        }

        IconButton(
            onClick = onAlertsClick,
            modifier = Modifier.size(38.dp)
        ) {
            Icon(
                painter = painterResource(
                    R.drawable.ic_bell
                ),
                contentDescription = "Cảnh báo người thân",
                tint = colors.text,
                modifier = Modifier.size(20.dp)
            )
        }

        Box {
            IconButton(
                onClick = {
                    showAddMenu = true
                },
                modifier = Modifier.size(38.dp)
            ) {
                Icon(
                    painter = painterResource(
                        R.drawable.ic_user_plus
                    ),
                    contentDescription =
                        "Thêm người thân",
                    tint = colors.text,
                    modifier = Modifier.size(21.dp)
                )
            }

            DropdownMenu(
                expanded = showAddMenu,
                onDismissRequest = {
                    showAddMenu = false
                }
            ) {
                if (UserProfileManager.canCreateInvitation) {
                    DropdownMenuItem(
                        text = {
                            Text("Tạo lời mời")
                        },
                        onClick = {
                            showAddMenu = false
                            onInviteClick()
                        }
                    )
                }

                if (UserProfileManager.canJoinByInvitationCode) {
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
        }

        Spacer(
            Modifier.width(4.dp)
        )

        Column(
            modifier = Modifier.clickable {
                onAccountClick()
            },
            horizontalAlignment =
                Alignment.CenterHorizontally,
            verticalArrangement =
                Arrangement.spacedBy(3.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(colors.greenLight),
                contentAlignment = Alignment.Center
            ) {
                val avatar =
                    UserProfileManager.currentAvatarBitmap

                if (avatar != null) {
                    Image(
                        bitmap = avatar.asImageBitmap(),
                        contentDescription =
                            "Ảnh đại diện tài khoản",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text =
                            UserProfileManager.getInitials(),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.primary
                    )
                }
            }

            Text(
                text = "Tài khoản",
                fontSize = 9.sp,
                color = colors.primary
            )
        }
    }
}

@Composable
private fun FamilyMemberCard(
    member: FamilyMemberResponseDto,
    members: List<FamilyMemberResponseDto>,
    colors: FamilyColors,
    enabled: Boolean,
    onMemberSelected: (String) -> Unit,
    onRevokeClick: () -> Unit
) {
    var showMemberMenu by remember {
        mutableStateOf(false)
    }

    DashboardCard(colors = colors) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FamilyMemberAvatar(
                displayName = member.memberDisplayName,
                avatarUrl = member.memberAvatarUrl,
                size = 50.dp,
                backgroundColor = colors.greenLight,
                textColor = colors.primary,
                fontSize = 18.sp
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = resolveMemberDisplayName(member),
                    fontSize = 18.sp,
                    lineHeight = 22.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.text,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = if (member.role == "caregiver") {
                        "Người được chăm sóc"
                    } else {
                        "Người chăm sóc"
                    },
                    fontSize = 12.sp,
                    color = colors.secondaryText
                )
            }

            Surface(
                color = colors.greenLight,
                shape = RoundedCornerShape(100.dp)
            ) {
                Text(
                    text = "ĐÃ LIÊN KẾT",
                    modifier = Modifier.padding(
                        horizontal = 10.dp,
                        vertical = 6.dp
                    ),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.primary,
                    maxLines = 1
                )
            }

            Box {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.neutral,
                    border = BorderStroke(1.dp, colors.border)
                ) {
                    IconButton(
                        onClick = {
                            showMemberMenu = true
                        },
                        enabled = enabled,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            painter = painterResource(
                                R.drawable.ic_chevron_down
                            ),
                            contentDescription = "Tùy chọn người thân",
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }

                DropdownMenu(
                    expanded = showMemberMenu,
                    onDismissRequest = {
                        showMemberMenu = false
                    },
                    shape = RoundedCornerShape(14.dp),
                    containerColor = colors.surface,
                    tonalElevation = 0.dp,
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .widthIn(min = 220.dp)
                        .background(
                            color = colors.surface,
                            shape = RoundedCornerShape(14.dp)
                        )
                ) {
                    Text(
                        text = "Đổi người thân",
                        modifier = Modifier.padding(
                            horizontal = 14.dp,
                            vertical = 10.dp
                        ),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.secondaryText
                    )

                    members.forEach { item ->
                        DropdownMenuItem(
                            text = {
                                Column(
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = resolveMemberDisplayName(item),
                                        fontSize = 15.sp,
                                        fontWeight = if (item.linkId == member.linkId) {
                                            FontWeight.SemiBold
                                        } else {
                                            FontWeight.Medium
                                        },
                                        color = colors.text
                                    )

                                    Text(
                                        text = if (item.role == "caregiver") {
                                            "Người được chăm sóc"
                                        } else {
                                            "Người chăm sóc"
                                        },
                                        fontSize = 11.sp,
                                        color = colors.secondaryText
                                    )
                                }
                            },
                            trailingIcon = {
                                if (item.linkId == member.linkId) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = "Đang được chọn",
                                        tint = colors.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            },
                            colors = MenuDefaults.itemColors(
                                textColor = colors.text
                            ),
                            onClick = {
                                showMemberMenu = false
                                onMemberSelected(item.linkId)
                            }
                        )
                    }

                    HorizontalDivider(
                        color = colors.border
                    )

                    DropdownMenuItem(
                        text = {
                            Text(
                                text = "Hủy liên kết",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.red
                            )
                        },
                        colors = MenuDefaults.itemColors(
                            textColor = colors.red
                        ),
                        onClick = {
                            showMemberMenu = false
                            onRevokeClick()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun FamilyDateSelector(
    selectedDate: String,
    today: String,
    colors: FamilyColors,
    enabled: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(
            1.dp,
            colors.border
        )
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment =
                Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onPrevious,
                enabled = enabled
            ) {
                Icon(
                    painter = painterResource(
                        R.drawable.ic_chevron_left
                    ),
                    contentDescription = "Ngày trước",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        enabled = enabled,
                        onClick = onToday
                    ),
                verticalAlignment =
                    Alignment.CenterVertically,
                horizontalArrangement =
                    Arrangement.Center
            ) {
                Icon(
                    painter = painterResource(
                        R.drawable.ic_calendar
                    ),
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(15.dp)
                )

                Spacer(
                    Modifier.width(6.dp)
                )

                Text(
                    text = if (selectedDate == today) {
                        "Hôm nay · ${displayDate(selectedDate)}"
                    } else {
                        displayDate(selectedDate)
                    },
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onNext,
                enabled = enabled
            ) {
                Icon(
                    painter = painterResource(
                        R.drawable.ic_chevron_right
                    ),
                    contentDescription = "Ngày sau",
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun LateDoseCard(
    dose: SharedDoseDto,
    colors: FamilyColors,
    now: Long,
    isSendingReminder: Boolean,
    isReminderSent: Boolean,
    reminderError: String?,
    onSendReminder: () -> Unit
) {
    val missed =
        dose.status.equals("MISSED", true)

    val scheduled =
        parseDate(dose.scheduledAt)?.time

    val lateMinutes =
        scheduled?.let {
            ((now - it) / 60_000L)
                .coerceAtLeast(0L)
        }

    val medicineName =
        sharedMedicineTitle(dose)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.redLight,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            colors.red
        )
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement =
                Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment =
                    Alignment.CenterVertically,
                horizontalArrangement =
                    Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            Color(0xFFA83E39)
                        ),
                    contentAlignment =
                        Alignment.Center
                ) {
                    Icon(
                        painter = painterResource(
                            R.drawable.ic_triangle_alert
                        ),
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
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

                            lateMinutes != null ->
                                "Đã trễ liều $lateMinutes phút"

                            else ->
                                "Có liều cần kiểm tra"
                        },
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.red
                    )

                    Text(
                        text = buildString {
                            append(
                                "Liều ${displayTime(dose.scheduledAt)}"
                            )

                            if (
                                medicineName.isNotBlank()
                            ) {
                                append(" • ")
                                append(medicineName)
                            }
                        },
                        fontSize = 11.sp,
                        color = colors.secondaryText
                    )
                }
            }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surface,
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = 10.dp,
                        vertical = 8.dp
                    ),
                    verticalAlignment =
                        Alignment.CenterVertically,
                    horizontalArrangement =
                        Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = if (missed) {
                            "Liều uống bị bỏ lỡ"
                        } else {
                            "Liều chưa xác nhận"
                        },
                        modifier = Modifier.weight(1f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                        color = colors.text
                    )

                    Surface(
                        color = colors.redLight,
                        shape =
                            RoundedCornerShape(100.dp)
                    ) {
                        Text(
                            text = if (missed) {
                                "BỎ LỠ"
                            } else {
                                "CHƯA XÁC NHẬN"
                            },
                            modifier =
                                Modifier.padding(
                                    horizontal = 8.dp,
                                    vertical = 5.dp
                                ),
                            fontSize = 9.sp,
                            fontWeight = FontWeight.Bold,
                            color = colors.red
                        )
                    }
                }
            }

            OutlinedButton(
                onClick = onSendReminder,
                enabled =
                    !isSendingReminder &&
                            !isReminderSent,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(
                    1.5.dp,
                    colors.primary
                ),
                colors =
                    ButtonDefaults.outlinedButtonColors(
                        containerColor =
                            colors.surface,
                        contentColor =
                            colors.primary,
                        disabledContainerColor =
                            colors.greenLight,
                        disabledContentColor =
                            colors.primary
                    )
            ) {
                if (isSendingReminder) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        color = colors.primary,
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        painter = painterResource(
                            if (isReminderSent) {
                                R.drawable.ic_check
                            } else {
                                R.drawable.ic_message_circle
                            }
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(17.dp)
                    )
                }

                Spacer(
                    Modifier.width(7.dp)
                )

                Text(
                    text = when {
                        isSendingReminder ->
                            "Đang gửi..."

                        isReminderSent ->
                            "Đã gửi lời nhắc"

                        else ->
                            "Nhắn kiểm tra"
                    },
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            reminderError?.let { error ->
                Text(
                    text = error,
                    fontSize = 12.sp,
                    color = colors.red
                )
            }
        }
    }
}

@Composable
private fun FamilyProgressCard(
    doses: List<SharedDoseDto>,
    takenCount: Int,
    selectedDate: String,
    today: String,
    now: Long,
    colors: FamilyColors
) {
    DashboardCard(
        colors = colors,
        padding = 12,
        gap = 8
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment =
                Alignment.CenterVertically
        ) {
            Text(
                text = if (selectedDate == today) {
                    "Tiến độ hôm nay"
                } else {
                    "Tiến độ ${displayDate(selectedDate)}"
                },
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = colors.text
            )

            Text(
                text = "$takenCount/${doses.size} liều",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = colors.primary
            )
        }

        if (doses.isEmpty()) {
            Text(
                text = "Chưa có liều uống trong ngày.",
                fontSize = 12.sp,
                color = colors.secondaryText
            )
        } else {
            val progress =
                takenCount.toFloat() /
                        doses.size.toFloat()

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(5.dp)
                    .clip(RoundedCornerShape(100.dp))
                    .background(colors.greenLight)
            ) {
                if (progress > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(progress)
                            .fillMaxHeight()
                            .clip(
                                RoundedCornerShape(100.dp)
                            )
                            .background(colors.primary)
                    )
                }
            }

            doses.chunked(3).forEach { group ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement =
                        Arrangement.spacedBy(6.dp)
                ) {
                    group.forEach { dose ->
                        ProgressDoseTile(
                            dose = dose,
                            now = now,
                            colors = colors,
                            modifier =
                                Modifier.weight(1f)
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

@Composable
private fun ProgressDoseTile(
    dose: SharedDoseDto,
    now: Long,
    colors: FamilyColors,
    modifier: Modifier = Modifier
) {
    val status = dose.status.uppercase()

    val late =
        status == "MISSED" ||
                isLate(dose, now)

    val foreground = when {
        status == "TAKEN" ->
            colors.primary

        late ->
            colors.red

        else ->
            colors.secondaryText
    }

    val background = when {
        status == "TAKEN" ->
            colors.greenLight

        late ->
            colors.redLight

        else ->
            colors.neutral
    }

    val iconRes = when {
        status == "TAKEN" ->
            R.drawable.ic_check

        late ->
            R.drawable.ic_triangle_alert

        else ->
            R.drawable.ic_clock
    }

    val label = when {
        status == "TAKEN" -> "Đã uống"
        status == "MISSED" -> "Bỏ lỡ"
        status == "SKIPPED" -> "Bỏ qua"
        status == "SNOOZED" -> "Đã hoãn"
        late -> "Trễ giờ"
        status == "PENDING" -> "Sắp tới"
        else -> "Chưa rõ"
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(background)
            .padding(
                horizontal = 4.dp,
                vertical = 7.dp
            ),
        horizontalAlignment =
            Alignment.CenterHorizontally,
        verticalArrangement =
            Arrangement.spacedBy(2.dp)
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = foreground,
            modifier = Modifier.size(15.dp)
        )

        Text(
            text = displayTime(dose.scheduledAt),
            fontSize = 13.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.Bold,
            color = foreground,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis
        )

        Text(
            text = label,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            color = foreground,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RecentActivities(
    recent: List<SharedDoseDto>,
    colors: FamilyColors,
    now: Long,
    selectedDate: String,
    today: String,
    onViewMore: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 2.dp),
        verticalArrangement =
            Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment =
                Alignment.CenterVertically
        ) {
            Text(
                text = "Hoạt động gần đây",
                modifier = Modifier.weight(1f),
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = colors.text
            )

            TextButton(
                onClick = onViewMore,
                contentPadding =
                    PaddingValues(horizontal = 4.dp)
            ) {
                Text(
                    text = "Xem thêm",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.primary
                )
            }
        }

        if (recent.isEmpty()) {
            Text(
                text = if (selectedDate == today) {
                    "Chưa có hoạt động hôm nay."
                } else {
                    "Chưa có hoạt động trong ngày."
                },
                fontSize = 12.sp,
                color = colors.secondaryText
            )
        } else {
            recent.take(3).forEach { dose ->
                RecentDoseActivity(
                    dose = dose,
                    colors = colors,
                    now = now
                )
            }
        }
    }
}

@Composable
private fun RecentDoseActivity(
    dose: SharedDoseDto,
    colors: FamilyColors,
    now: Long
) {
    val status = dose.status.uppercase()

    val taken = status == "TAKEN"
    val missed = status == "MISSED"
    val skipped = status == "SKIPPED"
    val late = isLate(dose, now)

    val background = when {
        taken -> colors.greenLight
        missed || late -> colors.redLight
        skipped -> colors.neutral
        else -> colors.blueLight
    }

    val foreground = when {
        taken -> colors.primary
        missed || late -> colors.red
        skipped -> colors.secondaryText
        else -> colors.blue
    }

    val iconRes = when {
        taken -> R.drawable.ic_check

        missed || late ->
            R.drawable.ic_triangle_alert

        else -> R.drawable.ic_clock
    }

    val medicineName =
        sharedMedicineTitle(dose)

    val title = when {
        taken -> {
            if (medicineName.isNotBlank()) {
                "Đã uống $medicineName"
            } else {
                "Đã uống thuốc"
            }
        }

        missed -> "Bỏ lỡ liều"

        late -> "Chưa xác nhận liều"

        skipped -> "Đã bỏ qua"

        status == "SNOOZED" ->
            "Đã hoãn liều"

        else ->
            "Trạng thái liều uống"
    }

    val subtitle = buildString {
        append(
            "Liều lúc ${displayTime(dose.scheduledAt)}"
        )

        if (
            !taken &&
            medicineName.isNotBlank()
        ) {
            append(" • ")
            append(medicineName)
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        verticalAlignment =
            Alignment.CenterVertically,
        horizontalArrangement =
            Arrangement.spacedBy(9.dp)
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(background),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = foreground,
                modifier = Modifier.size(15.dp)
            )
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement =
                Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = title,
                fontSize = 13.sp,
                lineHeight = 17.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = subtitle,
                fontSize = 11.sp,
                lineHeight = 15.sp,
                color = colors.secondaryText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            text = displayTime(
                dose.actionAt ?: dose.scheduledAt
            ),
            fontSize = 10.sp,
            color = colors.secondaryText,
            maxLines = 1
        )
    }
}

@Composable
private fun FamilyErrorCard(
    message: String,
    colors: FamilyColors,
    onRetry: () -> Unit
) {
    DashboardCard(colors = colors) {
        Text(
            text = message,
            fontSize = 13.sp,
            color = colors.red
        )

        TextButton(
            onClick = onRetry
        ) {
            Text(
                text = "Thử lại",
                color = colors.primary
            )
        }
    }
}

@Composable
private fun DashboardCard(
    colors: FamilyColors,
    padding: Int = 12,
    gap: Int = 8,
    content: @Composable ColumnScope.() -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            colors.border
        )
    ) {
        Column(
            modifier = Modifier.padding(
                padding.dp
            ),
            verticalArrangement =
                Arrangement.spacedBy(gap.dp),
            content = content
        )
    }
}

@Composable
private fun FamilyLoadingSkeleton(
    colors: FamilyColors,
    cardCount: Int = 3
) {
    val transition =
        rememberInfiniteTransition(
            label = "familyLoading"
        )

    val offset by transition.animateFloat(
        initialValue = -600f,
        targetValue = 1400f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = 1200,
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "familyShimmer"
    )

    val brush = Brush.linearGradient(
        colors = if (colors.darkMode) {
            listOf(
                Color(0xFF344740),
                Color(0xFF496158),
                Color(0xFF344740)
            )
        } else {
            listOf(
                Color(0xFFE1E7E5),
                Color(0xFFF2F5F4),
                Color(0xFFE1E7E5)
            )
        },
        start = Offset(offset, 0f),
        end = Offset(
            offset + 480f,
            240f
        )
    )

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement =
            Arrangement.spacedBy(12.dp)
    ) {
        repeat(cardCount) { index ->
            DashboardCard(
                colors = colors,
                padding = 14,
                gap = 12
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(18.dp)
                        .background(
                            brush,
                            RoundedCornerShape(8.dp)
                        )
                )

                repeat(
                    if (index == 1) 2 else 3
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(
                                if (index == 2) {
                                    38.dp
                                } else {
                                    22.dp
                                }
                            )
                            .background(
                                brush,
                                RoundedCornerShape(8.dp)
                            )
                    )
                }
            }
        }
    }
}

private fun sharedMedicineTitle(
    dose: SharedDoseDto
): String {
    val name =
        dose.medicineName
            ?.trim()
            .orEmpty()

    if (name.isBlank()) {
        return ""
    }

    val strength = listOfNotNull(
        dose.strength
            ?.takeIf { it.isNotBlank() },
        dose.strengthUnit
            ?.takeIf { it.isNotBlank() }
    ).joinToString(" ")

    return if (
        strength.isNotBlank() &&
        !name.contains(
            strength,
            ignoreCase = true
        )
    ) {
        "$name $strength"
    } else {
        name
    }
}

private fun isLate(
    dose: SharedDoseDto,
    now: Long
): Boolean {
    return dose.status.equals(
        "PENDING",
        ignoreCase = true
    ) &&
            (
                    parseDate(dose.scheduledAt)
                        ?.time
                        ?.let { it < now } == true
                    )
}

private fun todayDate(): String {
    return SimpleDateFormat(
        "yyyy-MM-dd",
        Locale.US
    ).apply {
        timeZone = VietnamZone
    }.format(Date())
}

private fun shiftDate(
    date: String,
    offset: Int
): String {
    return try {
        val format = SimpleDateFormat(
            "yyyy-MM-dd",
            Locale.US
        ).apply {
            timeZone = VietnamZone
            isLenient = false
        }

        val parsed =
            format.parse(date) ?: return date

        val calendar =
            Calendar.getInstance(VietnamZone)

        calendar.time = parsed

        calendar.add(
            Calendar.DAY_OF_MONTH,
            offset
        )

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
    if (value.isNullOrBlank()) {
        return null
    }

    val normalized = value.replace(
        Regex("(\\.\\d{3})\\d+"),
        "$1"
    )

    val patterns = listOf(
        "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
        "yyyy-MM-dd'T'HH:mm:ssXXX",
        "yyyy-MM-dd'T'HH:mmXXX",
        "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
        "yyyy-MM-dd'T'HH:mm:ss'Z'",
        "yyyy-MM-dd'T'HH:mm:ss"
    )

    for (pattern in patterns) {
        try {
            val parser = SimpleDateFormat(
                pattern,
                Locale.US
            ).apply {
                timeZone =
                    TimeZone.getTimeZone("UTC")

                isLenient = false
            }

            val result =
                parser.parse(normalized)

            if (result != null) {
                return result
            }

        } catch (_: Exception) {
        }
    }

    return null
}

private fun displayTime(
    value: String?
): String {
    val date =
        parseDate(value) ?: return "--:--"

    return SimpleDateFormat(
        "HH:mm",
        Locale.US
    ).apply {
        timeZone = VietnamZone
    }.format(date)
}