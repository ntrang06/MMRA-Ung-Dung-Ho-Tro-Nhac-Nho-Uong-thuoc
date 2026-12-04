package com.example.project_lttbd.ui.screens.account

import android.graphics.Bitmap
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.project_lttbd.R
import com.example.project_lttbd.data.model.UserProfileManager
import com.example.project_lttbd.data.remote.FeedbackRepository
import kotlinx.coroutines.launch
import androidx.compose.ui.draw.alpha

@Composable
fun MyAccountScreen(
    modifier: Modifier = Modifier,
    avatarBitmap: Bitmap? =
        UserProfileManager.currentAvatarBitmap,
    onBackClick: () -> Unit = {},
    onAvatarOptionsClick: () -> Unit = {},
    onEditNameClick: () -> Unit = {},
    onEditEmailClick: () -> Unit = {},
    onEditPhoneClick: () -> Unit = {},
    onChangePasswordClick: () -> Unit = {},
    onNotificationsClick: () -> Unit = {},
    onAccessibilityClick: () -> Unit = {},
    onVoiceGuidanceClick: () -> Unit = {},
    onUsageModeClick: () -> Unit = {},
    onSwitchAccountClick: () -> Unit = {},
    onLogoutClick: () -> Unit = {}
) {
    val primaryColor = Color(0xFF0F5B51)
    val lightBgColor = Color(0xFFE0F0EC)
    val darkTextColor = Color(0xFF0A3C35)
    val subTextColor = Color(0xFF5A6E6A)
    val borderColor = Color(0xFFE2E8E6)
    val logoutRedColor = Color(0xFFD32F2F)
    val logoutBgColor = Color(0xFFFDE8E8)

    var showPrivacyPolicy by rememberSaveable {
        mutableStateOf(false)
    }

    var showDeletionRequest by rememberSaveable {
        mutableStateOf(false)
    }

    var showFeedbackDialog by remember { mutableStateOf(false) }
    var feedbackContent by remember { mutableStateOf("") }
    var isSubmittingFeedback by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    if (showDeletionRequest) {
        AccountDeletionRequestScreen(
            onBackClick = {
                showDeletionRequest = false
            }
        )
        return
    }

    if (showPrivacyPolicy) {
        PrivacyPolicyViewerScreen(
            onBackClick = {
                showPrivacyPolicy = false
            }
        )
        return
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color(0xFFFAFDFB)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = 20.dp,
                    vertical = 16.dp
                )
        ) {

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = lightBgColor,
                    modifier = Modifier
                        .size(44.dp)
                        .clickable(onClick = onBackClick)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        Icon(
                            painter = painterResource(
                                id = R.drawable.ic_back
                            ),
                            contentDescription =
                                stringResource(
                                    id = R.string.cd_back_button
                                ),
                            tint = primaryColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.width(16.dp))

                Column {
                    Text(
                        text = stringResource(
                            id = R.string.account_title
                        ),
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = darkTextColor
                    )

                    Text(
                        text = stringResource(
                            id = R.string.account_subtitle
                        ),
                        fontSize = 13.sp,
                        color = subTextColor
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    horizontalAlignment =
                        Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            vertical = 20.dp,
                            horizontal = 16.dp
                        )
                ) {
                    if (avatarBitmap != null) {
                        Image(
                            bitmap = avatarBitmap
                                .asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(80.dp)
                                .clip(CircleShape)
                        )
                    } else {
                        Surface(
                            shape = CircleShape,
                            color = lightBgColor,
                            modifier = Modifier.size(80.dp)
                        ) {
                            Box(
                                contentAlignment =
                                    Alignment.Center,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Text(
                                    text = UserProfileManager
                                        .getInitials(),
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = primaryColor
                                )
                            }
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = UserProfileManager.name,
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = darkTextColor
                    )

                    Spacer(Modifier.height(4.dp))

                    Text(
                        text = UserProfileManager.role,
                        fontSize = 14.sp,
                        color = subTextColor
                    )

                    Spacer(Modifier.height(8.dp))

                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = lightBgColor
                    ) {
                        Row(
                            verticalAlignment =
                                Alignment.CenterVertically,
                            modifier = Modifier.padding(
                                horizontal = 12.dp,
                                vertical = 6.dp
                            )
                        ) {
                            Icon(
                                painter = painterResource(
                                    id = R.drawable.ic_check_circle
                                ),
                                contentDescription = null,
                                tint = primaryColor,
                                modifier = Modifier.size(14.dp)
                            )

                            Spacer(Modifier.width(6.dp))

                            Text(
                                text = stringResource(
                                    id = R.string.account_verified
                                ),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = primaryColor
                            )
                        }
                    }

                    Spacer(Modifier.height(12.dp))

                    Text(
                        text = UserProfileManager.email,
                        fontSize = 13.sp,
                        color = subTextColor
                    )

                    Spacer(Modifier.height(2.dp))

                    Text(
                        text = UserProfileManager.phone,
                        fontSize = 13.sp,
                        color = subTextColor
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            SectionHeader(
                title = stringResource(
                    id = R.string.account_section_personal
                )
            )

            Spacer(Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    AccountSettingRow(
                        iconRes = R.drawable.ic_camera,
                        title = stringResource(
                            id = R.string.account_change_avatar
                        ),
                        onClick = onAvatarOptionsClick
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_user,
                        title = stringResource(
                            id = R.string.account_edit_name
                        ),
                        subtitle = UserProfileManager.name,
                        onClick = onEditNameClick
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_email,
                        title = stringResource(
                            id = R.string.account_edit_email
                        ),
                        subtitle = UserProfileManager.email,
                        onClick = onEditEmailClick
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_phone,
                        title = stringResource(
                            id = R.string.account_edit_phone
                        ),
                        subtitle = UserProfileManager.phone,
                        enabled = false,
                        onClick = onEditPhoneClick
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            SectionHeader(
                title = stringResource(
                    id = R.string.account_section_security
                )
            )

            Spacer(Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                AccountSettingRow(
                    iconRes = R.drawable.ic_lock,
                    title = stringResource(
                        id = R.string.account_change_password
                    ),
                    subtitle = stringResource(
                        id = R.string.account_change_password_sub
                    ),
                    onClick = onChangePasswordClick
                )
            }

            Spacer(Modifier.height(20.dp))

            SectionHeader(
                title = stringResource(
                    id = R.string.account_section_reminders
                )
            )

            Spacer(Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    AccountSettingRow(
                        iconRes = R.drawable.ic_bell,
                        title = stringResource(
                            id = R.string.account_notifications
                        ),
                        subtitle = stringResource(
                            id = R.string.account_notifications_sub
                        ),
                        onClick = onNotificationsClick
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_text_size,
                        title = stringResource(
                            id = R.string.account_accessibility
                        ),
                        subtitle =
                            if (UserProfileManager
                                    .isLargeTextEnabled
                            ) {
                                stringResource(
                                    id = R.string.account_accessibility_sub
                                )
                            } else {
                                stringResource(
                                    id = R.string.setup_display_status_off
                                )
                            },
                        onClick = onAccessibilityClick
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_speaker,
                        title = stringResource(
                            id = R.string.account_voice_guidance
                        ),
                        subtitle =
                            if (UserProfileManager
                                    .isVoiceGuidanceEnabled
                            ) {
                                stringResource(
                                    id = R.string.account_voice_guidance_sub
                                )
                            } else {
                                stringResource(
                                    id = R.string.setup_display_status_off
                                )
                            },
                        onClick = onVoiceGuidanceClick
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            SectionHeader(
                title = stringResource(
                    id = R.string.account_section_manage
                )
            )

            Spacer(Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column {
                    AccountSettingRow(
                        iconRes = R.drawable.ic_text_size,
                        title = stringResource(
                            id = R.string.account_usage_mode
                        ),
                        subtitle = stringResource(
                            id = R.string.account_usage_mode_sub
                        ),
                        onClick = onUsageModeClick
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_caregiver,
                        title = stringResource(
                            id = R.string.account_switch_account
                        ),
                        onClick = onSwitchAccountClick
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_lock,
                        title = "Chính sách quyền riêng tư",
                        subtitle = "Xem cách MMRA xử lý dữ liệu",
                        onClick = {
                            showPrivacyPolicy = true
                        }
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_trash,
                        title = "Yêu cầu xóa tài khoản",
                        subtitle = "Gửi yêu cầu xóa tài khoản và dữ liệu",
                        titleColor = logoutRedColor,
                        iconBgColor = logoutBgColor,
                        iconTint = logoutRedColor,
                        onClick = {
                            showDeletionRequest = true
                        }
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_bell,
                        title = "Gửi phản hồi hệ thống",
                        subtitle = "Báo lỗi, góp ý hoặc liên hệ hỗ trợ",
                        onClick = { showFeedbackDialog = true }
                    )

                    HorizontalDivider(color = borderColor)

                    AccountSettingRow(
                        iconRes = R.drawable.ic_logout,
                        title = stringResource(
                            id = R.string.account_logout
                        ),
                        titleColor = logoutRedColor,
                        iconBgColor = logoutBgColor,
                        iconTint = logoutRedColor,
                        onClick = onLogoutClick
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            Text(
                text = stringResource(
                    id = R.string.account_footer_note
                ),
                fontSize = 12.sp,
                color = subTextColor,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showFeedbackDialog) {
        AlertDialog(
            onDismissRequest = { showFeedbackDialog = false },
            title = { Text("Gửi phản hồi MMRA", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Nội dung phản hồi hoặc báo lỗi:")
                    OutlinedTextField(
                        value = feedbackContent,
                        onValueChange = { feedbackContent = it },
                        label = { Text("Mô tả chi tiết") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (feedbackContent.isBlank()) {
                            Toast.makeText(context, "Vui lòng nhập nội dung phản hồi.", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        isSubmittingFeedback = true
                        scope.launch {
                            try {
                                FeedbackRepository().submitFeedback("Góp ý/Báo lỗi", feedbackContent)
                                Toast.makeText(context, "Gửi phản hồi thành công! Cảm ơn bạn.", Toast.LENGTH_SHORT).show()
                                feedbackContent = ""
                                showFeedbackDialog = false
                            } catch (e: Exception) {
                                Toast.makeText(context, "Gửi phản hồi thất bại: ${e.message}", Toast.LENGTH_LONG).show()
                            } finally {
                                isSubmittingFeedback = false
                            }
                        }
                    },
                    enabled = !isSubmittingFeedback
                ) {
                    if (isSubmittingFeedback) {
                        CircularProgressIndicator(color = Color.White, modifier = Modifier.size(18.dp))
                    } else {
                        Text("Gửi ngay")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showFeedbackDialog = false }) {
                    Text("Hủy")
                }
            }
        )
    }
}

@Composable
private fun SectionHeader(
    title: String
) {
    Text(
        text = title,
        fontSize = 16.sp,
        fontWeight = FontWeight.Bold,
        color = Color(0xFF0A3C35)
    )
}

@Composable
private fun AccountSettingRow(
    iconRes: Int,
    title: String,
    subtitle: String? = null,
    titleColor: Color = Color(0xFF0A3C35),
    iconBgColor: Color = Color(0xFFEFF7F4),
    iconTint: Color = Color(0xFF0F5B51),
    enabled: Boolean = true,
    onClick: () -> Unit = {}
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.4f)
            .clickable(
                enabled = enabled,
                onClick = onClick
            )
            .padding(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = iconBgColor,
            modifier = Modifier.size(40.dp)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier.fillMaxSize()
            ) {
                Icon(
                    painter = painterResource(
                        id = iconRes
                    ),
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        Spacer(Modifier.width(12.dp))

        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = title,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = titleColor
            )

            if (subtitle != null) {
                Spacer(Modifier.height(2.dp))

                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = Color(0xFF5A6E6A)
                )
            }
        }

        Icon(
            painter = painterResource(
                id = R.drawable.ic_chevron_right
            ),
            contentDescription = null,
            tint = Color(0xFF8FA39E),
            modifier = Modifier.size(18.dp)
        )
    }
}

@Preview(showBackground = true)
@Composable
fun MyAccountScreenPreview() {
    MyAccountScreen()
}