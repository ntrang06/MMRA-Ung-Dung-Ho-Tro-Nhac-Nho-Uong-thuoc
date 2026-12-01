
package com.example.project_lttbd.ui.screens.family

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.project_lttbd.R
import com.example.project_lttbd.data.remote.dto.family.FamilyPermissionsDto
import com.example.project_lttbd.ui.viewmodel.FamilyViewModel

private val PermissionGreen = Color(0xFF0C756A)
private val PermissionBg = Color(0xFFF6FAF9)
private val PermissionText = Color(0xFF173B36)
private val PermissionMuted = Color(0xFF667A76)
private val PermissionBorder = Color(0xFFDCEAE6)

@Composable
fun FamilyPermissionsScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    linkId: String = "",
    memberName: String = "Người thân",
    memberRole: String = "Người chăm sóc",
    familyViewModel: FamilyViewModel = viewModel()
) {
    val context = LocalContext.current

    val member = familyViewModel.members.firstOrNull {
        it.linkId == linkId
    }

    // role là vai trò của người đang đăng nhập.
    val isOwner = member?.role == "owner"
    val isCaregiver = member?.role == "caregiver"

    val initial = member?.permissions ?: FamilyPermissionsDto()

    var viewSchedule by remember(
        linkId, member?.permissions
    ) {
        mutableStateOf(initial.viewSchedule)
    }

    var viewDoseStatus by remember(
        linkId, member?.permissions
    ) {
        mutableStateOf(initial.viewDoseStatus)
    }

    var receiveAlerts by remember(
        linkId, member?.permissions
    ) {
        mutableStateOf(initial.receiveMissedDoseAlerts)
    }

    var showRevokeDialog by remember {
        mutableStateOf(false)
    }

    val isLoading = familyViewModel.isLoadingMembers
    val isUpdating = familyViewModel.isUpdatingPermissions
    val isRevoking = familyViewModel.isRevokingLink

    val updateError = familyViewModel.updatePermissionsError
    val revokeError = familyViewModel.revokeLinkError
    val membersError = familyViewModel.membersError

    val activeCount = listOf(
        viewSchedule,
        viewDoseStatus,
        receiveAlerts
    ).count { it }

    val linkedRole = when {
        isOwner -> "Người chăm sóc"
        isCaregiver -> "Chủ sở hữu lịch uống thuốc"
        else -> memberRole
    }

    val title = if (isOwner) {
        "Quản lý quyền chia sẻ"
    } else {
        "Quyền truy cập được cấp"
    }

    LaunchedEffect(linkId) {
        if (
            linkId.isNotBlank() &&
            familyViewModel.members.none { it.linkId == linkId }
        ) {
            familyViewModel.loadMembers()
        }
    }

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!isRevoking) showRevokeDialog = false
            },
            title = {
                Text("Hủy liên kết gia đình?")
            },
            text = {
                Text(
                    "Sau khi hủy, hai tài khoản sẽ không còn " +
                            "truy cập dữ liệu Family qua liên kết này. " +
                            "Bạn có chắc chắn muốn tiếp tục?"
                )
            },
            confirmButton = {
                Button(
                    enabled = !isRevoking,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFDC2626)
                    ),
                    onClick = {
                        familyViewModel.revokeLink(linkId) {
                            showRevokeDialog = false
                            Toast.makeText(
                                context,
                                "Đã hủy liên kết",
                                Toast.LENGTH_SHORT
                            ).show()
                            onBackClick()
                        }
                    }
                ) {
                    Text("Hủy liên kết")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isRevoking,
                    onClick = { showRevokeDialog = false }
                ) {
                    Text("Quay lại")
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PermissionBg)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE8F2F0))
                    .clickable { onBackClick() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(
                        R.drawable.ic_arrow_back
                    ),
                    contentDescription = "Quay lại",
                    tint = PermissionText,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(Modifier.width(12.dp))

            Text(
                text = title,
                fontSize = 21.sp,
                fontWeight = FontWeight.Bold,
                color = PermissionText,
                modifier = Modifier.weight(1f)
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (isLoading && member == null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(100.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        color = PermissionGreen
                    )
                }
            } else if (member == null) {
                PermissionNotice(
                    title = "Chưa tải được liên kết",
                    description = membersError
                        ?: "Không tìm thấy thông tin người thân.",
                    warning = true
                )

                Button(
                    onClick = {
                        familyViewModel.loadMembers()
                    }
                ) {
                    Text("Tải lại")
                }
            } else {
                PermissionNotice(
                    title = if (isOwner) {
                        "Bạn quyết định quyền chia sẻ"
                    } else {
                        "Quyền do người uống thuốc cấp"
                    },
                    description = if (isOwner) {
                        "Bạn có thể cấp hoặc thu hồi quyền " +
                                "xem thông tin thuốc của mình."
                    } else {
                        "Bạn chỉ xem được những thông tin " +
                                "mà chủ sở hữu lịch cho phép."
                    },
                    warning = false
                )

                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White,
                    border = BorderStroke(
                        1.dp, PermissionBorder
                    )
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = "NGƯỜI LIÊN KẾT",
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = PermissionMuted
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Color(0xFFDDF2EE)
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    painter = painterResource(
                                        R.drawable.ic_users
                                    ),
                                    contentDescription = null,
                                    tint = PermissionGreen
                                )
                            }

                            Spacer(Modifier.width(12.dp))

                            Column {
                                // API chưa cung cấp tên hồ sơ.
                                Text(
                                    text = "Người thân đã liên kết",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 17.sp,
                                    color = PermissionText
                                )

                                Text(
                                    text = linkedRole,
                                    color = PermissionMuted,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(
                                8.dp
                            )
                        ) {
                            PermissionBadge(
                                text = "Đã liên kết",
                                color = Color(0xFFE6F7EF),
                                textColor = PermissionGreen
                            )

                            PermissionBadge(
                                text = if (isOwner) {
                                    "Đã cấp $activeCount/3 quyền"
                                } else {
                                    "Được cấp $activeCount/3 quyền"
                                },
                                color = Color(0xFFEEF5FF),
                                textColor = Color(0xFF1D4ED8)
                            )
                        }
                    }
                }

                Text(
                    text = if (isOwner) {
                        "Quyền chia sẻ với người chăm sóc"
                    } else {
                        "Những quyền bạn được sử dụng"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    color = PermissionText
                )

                FamilyPermissionItem(
                    icon = R.drawable.ic_calendar,
                    title = "Xem lịch uống thuốc",
                    description = "Cho phép xem thời gian " +
                            "và lịch uống thuốc đã thiết lập.",
                    checked = viewSchedule,
                    enabled = isOwner && !isUpdating,
                    onCheckedChange = { viewSchedule = it }
                )

                FamilyPermissionItem(
                    icon = R.drawable.ic_clock,
                    title = "Xem trạng thái liều",
                    description = "Cho phép xem liều đã uống, " +
                            "bỏ qua hoặc chưa xác nhận.",
                    checked = viewDoseStatus,
                    enabled = isOwner && !isUpdating,
                    onCheckedChange = { viewDoseStatus = it }
                )

                FamilyPermissionItem(
                    icon = R.drawable.ic_bell,
                    title = "Nhận cảnh báo trễ liều",
                    description = "Cho phép người chăm sóc " +
                            "nhận cảnh báo khi có liều trễ.",
                    checked = receiveAlerts,
                    enabled = isOwner && !isUpdating,
                    onCheckedChange = { receiveAlerts = it }
                )

                PermissionNotice(
                    title = if (isOwner) {
                        "Không bao gồm quyền chỉnh sửa"
                    } else {
                        "Chỉ có quyền xem"
                    },
                    description = if (isOwner) {
                        "Người chăm sóc không thể tự sửa " +
                                "lịch uống hoặc xác nhận đã uống thay bạn."
                    } else {
                        "Bạn không thể chỉnh sửa lịch thuốc " +
                                "hoặc tự thay đổi quyền đã được cấp."
                    },
                    warning = false
                )

                if (updateError != null) {
                    PermissionNotice(
                        title = "Không thể lưu phân quyền",
                        description = updateError,
                        warning = true
                    )
                }

                if (revokeError != null) {
                    PermissionNotice(
                        title = "Không thể hủy liên kết",
                        description = revokeError,
                        warning = true
                    )
                }

                OutlinedButton(
                    onClick = {
                        showRevokeDialog = true
                    },
                    enabled = !isRevoking && !isUpdating,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    border = BorderStroke(
                        1.dp, Color(0xFFDC2626)
                    ),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(
                        contentColor = Color(0xFFDC2626)
                    )
                ) {
                    Text(
                        if (isRevoking) {
                            "Đang xử lý..."
                        } else {
                            "Hủy liên kết tài khoản này"
                        }
                    )
                }

                Spacer(Modifier.height(20.dp))
            }
        }

        if (member != null && isOwner) {
            Surface(
                color = Color.White,
                shadowElevation = 6.dp
            ) {
                Button(
                    onClick = {
                        val permissions = FamilyPermissionsDto(
                            viewSchedule = viewSchedule,
                            viewDoseStatus = viewDoseStatus,
                            receiveMissedDoseAlerts = receiveAlerts
                        )

                        familyViewModel.updatePermissions(
                            linkId,
                            permissions
                        ) {
                            Toast.makeText(
                                context,
                                "Đã lưu quyền chia sẻ",
                                Toast.LENGTH_SHORT
                            ).show()
                            onBackClick()
                        }
                    },
                    enabled = !isUpdating && !isRevoking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp)
                        .height(52.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = PermissionGreen
                    )
                ) {
                    if (isUpdating) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(22.dp),
                            strokeWidth = 2.dp,
                            color = Color.White
                        )
                    } else {
                        Text(
                            "Lưu cài đặt phân quyền",
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FamilyPermissionItem(
    icon: Int,
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = Color.White,
        border = BorderStroke(1.dp, PermissionBorder)
    ) {
        Row(
            modifier = Modifier.padding(15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                painter = painterResource(icon),
                contentDescription = null,
                tint = if (checked) {
                    PermissionGreen
                } else {
                    Color(0xFF9CA3AF)
                },
                modifier = Modifier.size(24.dp)
            )

            Spacer(Modifier.width(14.dp))

            Column(Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 15.sp,
                    color = PermissionText
                )

                Spacer(Modifier.height(4.dp))

                Text(
                    text = description,
                    fontSize = 12.sp,
                    color = PermissionMuted
                )
            }

            Spacer(Modifier.width(8.dp))

            Switch(
                checked = checked,
                enabled = enabled,
                onCheckedChange = onCheckedChange,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = PermissionGreen,
                    checkedThumbColor = Color.White
                )
            )
        }
    }
}

@Composable
private fun PermissionNotice(
    title: String,
    description: String,
    warning: Boolean
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = if (warning) {
            Color(0xFFFFF2E8)
        } else {
            Color(0xFFEAF5F2)
        }
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = title,
                fontWeight = FontWeight.Bold,
                color = if (warning) {
                    Color(0xFFB45309)
                } else {
                    PermissionGreen
                }
            )

            Text(
                text = description,
                fontSize = 13.sp,
                color = PermissionText
            )
        }
    }
}

@Composable
private fun PermissionBadge(
    text: String,
    color: Color,
    textColor: Color
) {
    Surface(
        color = color,
        shape = RoundedCornerShape(8.dp)
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor,
            modifier = Modifier.padding(
                horizontal = 10.dp,
                vertical = 7.dp
            )
        )
    }
}
