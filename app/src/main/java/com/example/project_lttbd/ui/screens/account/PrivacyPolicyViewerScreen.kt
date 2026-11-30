
package com.example.project_lttbd.ui.screens.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.project_lttbd.R
import androidx.compose.foundation.layout.WindowInsets

private val PolicyTextColor = Color(0xFF202124)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PrivacyPolicyViewerScreen(
    onBackClick: () -> Unit
) {
    BackHandler(
        onBack = onBackClick
    )

    Scaffold(
        containerColor = Color(0xFFF5F7FB),
        topBar = {

            TopAppBar(
                modifier = Modifier,
                windowInsets = WindowInsets(0, 0, 0, 0),
                title = {
                    Text(
                        text = "Quyền riêng tư",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBackClick
                    ) {
                        Icon(
                            painter = painterResource(
                                id = R.drawable.ic_back
                            ),
                            contentDescription = "Quay lại",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            )
        }
    ) { innerPadding ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {

            Text(
                text = "Chính sách quyền riêng tư MMRA",
                color = MaterialTheme.colorScheme.primary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 25.sp
            )

            Text(
                text = "Phiên bản: 29/11/2026",
                fontSize = 13.sp,
                color = Color(0xFF666666)
            )

            HorizontalDivider()

            PolicyParagraph(
                title = "1. Dữ liệu được xử lý",
                content = "MMRA có thể xử lý thông tin " +
                        "tài khoản, hồ sơ người dùng, tên thuốc, " +
                        "hàm lượng, hình ảnh thuốc, lịch uống, " +
                        "lịch sử liều, thông báo và thông tin " +
                        "liên kết người chăm sóc."
            )

            PolicyParagraph(
                title = "2. Mục đích",
                content = "Dữ liệu được sử dụng để xác thực " +
                        "tài khoản, lưu thuốc, tạo lịch uống, " +
                        "nhắc nhở, tra cứu thông tin thuốc " +
                        "và cung cấp chức năng Family."
            )

            PolicyParagraph(
                title = "3. Camera và thông báo",
                content = "Ứng dụng có thể xin quyền camera " +
                        "để nhận diện bao bì thuốc, quyền " +
                        "thông báo và báo thức để nhắc uống " +
                        "thuốc theo lịch được tạo."
            )

            PolicyParagraph(
                title = "4. Chia sẻ và dịch vụ bên ngoài",
                content = "MMRA sử dụng Firebase, Render " +
                        "và Neon để hỗ trợ xác thực, vận hành " +
                        "Backend và lưu trữ dữ liệu. " +
                        "Thông tin thuốc có thể được tra cứu " +
                        "từ nguồn dữ liệu bên ngoài. " +
                        "Người chăm sóc chỉ được truy cập " +
                        "dữ liệu theo liên kết và quyền hợp lệ."
            )

            PolicyParagraph(
                title = "5. Bảo mật",
                content = "MMRA sử dụng xác thực và kiểm " +
                        "tra quyền truy cập. Kết nối Backend " +
                        "được cấu hình sử dụng HTTPS. " +
                        "Không có hệ thống điện tử nào " +
                        "bảo đảm an toàn tuyệt đối."
            )

            PolicyParagraph(
                title = "6. Lưu giữ dữ liệu",
                content = "Dữ liệu được lưu khi cần thiết " +
                        "để vận hành tài khoản và các chức năng " +
                        "ứng dụng. Việc xóa phải được xác minh " +
                        "và xử lý trước khi xác nhận hoàn tất."
            )

            PolicyParagraph(
                title = "7. Quyền người dùng",
                content = "Người dùng có thể xem hoặc cập " +
                        "nhật hồ sơ theo chức năng hỗ trợ, " +
                        "quản lý quyền chia sẻ, quyền thiết bị " +
                        "và gửi yêu cầu xóa tài khoản cùng " +
                        "dữ liệu liên quan."
            )

            PolicyParagraph(
                title = "8. Lưu ý y tế",
                content = "MMRA chỉ hỗ trợ quản lý và nhắc " +
                        "uống thuốc. Kết quả nhận diện thuốc " +
                        "cần được kiểm tra lại. Ứng dụng " +
                        "không thay thế tư vấn của nhân viên y tế."
            )

            PolicyParagraph(
                title = "9. Thay đổi chính sách",
                content = "Chính sách có thể thay đổi khi " +
                        "ứng dụng bổ sung chức năng hoặc " +
                        "thay đổi việc xử lý dữ liệu."
            )

            PolicyParagraph(
                title = "10. Liên hệ",
                content = "Thông tin email hỗ trợ chính thức " +
                        "sẽ được công khai trên website MMRA " +
                        "trước khi phát hành."
            )
        }
    }
}

@Composable
private fun PolicyParagraph(
    title: String,
    content: String
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth()
    ) {

        Text(
            text = title,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            color = PolicyTextColor
        )

        Text(
            text = content,
            fontSize = 14.sp,
            lineHeight = 22.sp,
            color = PolicyTextColor
        )
    }
}
