
package com.example.project_lttbd.ui.screens.family

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.project_lttbd.ui.viewmodel.FamilyViewModel

private val InviteGreen = Color(0xFF0C756A)
private val InviteDark = Color(0xFF173B36)

@Composable
fun FamilyInviteDetailScreen(
    onAcceptSuccess: (linkId: String) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    initialCode: String = "",
    familyViewModel: FamilyViewModel = viewModel()
) {
    val context = LocalContext.current

    var inviteCode by remember(initialCode) {
        mutableStateOf(initialCode)
    }

    var agreed by remember {
        mutableStateOf(false)
    }

    val isAccepting = familyViewModel.isAcceptingInvitation
    val errorMessage = familyViewModel.acceptInvitationError
    val acceptedLinkId = familyViewModel.acceptedLinkId

    LaunchedEffect(acceptedLinkId) {
        if (acceptedLinkId != null) {
            val id = acceptedLinkId
            familyViewModel.clearAcceptState()

            Toast.makeText(
                context,
                "Đã kết nối với người chăm sóc!",
                Toast.LENGTH_SHORT
            ).show()

            onAcceptSuccess(id)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF6FAF9))
            .imePadding()
    ) {
        TextButton(
            onClick = onBackClick,
            modifier = Modifier.padding(12.dp)
        ) {
            Text(
                text = "← Quay lại",
                color = InviteGreen
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Text(
                text = "Kết nối người chăm sóc",
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                color = InviteDark
            )

            Text(
                text = "Nhập mã do người chăm sóc gửi " +
                        "để họ có thể hỗ trợ theo dõi việc uống thuốc.",
                fontSize = 14.sp,
                color = Color(0xFF667A76)
            )

            Surface(
                color = Color.White,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Mã lời mời",
                        fontWeight = FontWeight.Bold,
                        color = InviteDark
                    )

                    OutlinedTextField(
                        value = inviteCode,
                        onValueChange = { value ->
                            inviteCode = value
                                .trim()
                                .filter { char ->
                                    char in '0'..'9' ||
                                            char in 'a'..'f' ||
                                            char in 'A'..'F'
                                }
                                .take(32)
                                .uppercase()
                        },
                        label = {
                            Text("Nhập mã 32 ký tự")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = {
                            Text("${inviteCode.length}/32 ký tự")
                        }
                    )
                }
            }

            Surface(
                color = Color(0xFFEAF5F2),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Thông tin chia sẻ",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = InviteDark
                    )

                    Text(
                        text = "Khi bạn đồng ý kết nối, " +
                                "người chăm sóc được:",
                        color = InviteDark,
                        fontSize = 14.sp
                    )

                    Text("✓ Xem lịch uống thuốc của bạn")
                    Text("✓ Xem trạng thái các liều uống")
                    Text("✓ Nhận cảnh báo liều bị trễ")

                    HorizontalDivider()

                    Text(
                        text = "Người chăm sóc không được " +
                                "tự chỉnh sửa lịch thuốc hoặc " +
                                "xác nhận đã uống thay bạn.",
                        fontSize = 13.sp,
                        color = Color(0xFF667A76)
                    )

                    Text(
                        text = "Bạn có thể hủy liên kết về sau " +
                                "để ngừng chia sẻ dữ liệu.",
                        fontSize = 13.sp,
                        color = Color(0xFF667A76)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = agreed,
                    onCheckedChange = {
                        agreed = it
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = InviteGreen
                    )
                )

                Text(
                    text = "Tôi đồng ý chia sẻ các thông tin " +
                            "trên với người chăm sóc.",
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    color = InviteDark
                )
            }

            if (errorMessage != null) {
                Surface(
                    color = Color(0xFFFFE8E8),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFB42318),
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        Surface(
            color = Color.White,
            shadowElevation = 4.dp
        ) {
            Button(
                onClick = {
                    familyViewModel.acceptInvitation(
                        inviteCode.trim()
                    )
                },
                enabled = agreed &&
                        inviteCode.length == 32 &&
                        !isAccepting,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = InviteGreen
                )
            ) {
                if (isAccepting) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        "Đồng ý và kết nối",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}
