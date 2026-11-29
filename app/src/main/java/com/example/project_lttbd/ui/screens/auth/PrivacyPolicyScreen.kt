
package com.example.project_lttbd.ui.screens.auth

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val MainTextColor = Color(0xFF202124)
private val SecondaryTextColor = Color(0xFF666666)
private val PageBackground = Color(0xFFF5F7FB)
private val SummaryBackground = Color(0xFFEAF2FF)

@Composable
fun PrivacyPolicyScreen(
    onAccept: () -> Unit,
    onExit: () -> Unit
) {
    var checked by rememberSaveable {
        mutableStateOf(false)
    }

    var showFullPolicy by rememberSaveable {
        mutableStateOf(false)
    }

    Scaffold(
        containerColor = PageBackground
    ) { paddingValues ->

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            MainPolicyTitle(
                text = "Medication Management and Reminder Assistant"
            )

            MainPolicyTitle(
                text = "Quyền riêng tư của bạn"
            )

            Text(
                text = "Trước khi sử dụng ứng dụng, " +
                        "vui lòng tìm hiểu cách MMRA xử lý " +
                        "thông tin cá nhân và dữ liệu " +
                        "liên quan đến thuốc.",
                color = MainTextColor,
                fontSize = 14.sp,
                lineHeight = 22.sp
            )

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = SummaryBackground
                )
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {

                    PolicyItem(
                        title = "Thông tin tài khoản",
                        description = "MMRA sử dụng thông tin " +
                                "đăng nhập và hồ sơ để quản lý tài khoản."
                    )

                    PolicyItem(
                        title = "Dữ liệu thuốc và sức khỏe",
                        description = "Tên thuốc, hàm lượng, " +
                                "lịch uống, trạng thái liều và ghi chú " +
                                "được xử lý để hỗ trợ nhắc uống thuốc."
                    )

                    PolicyItem(
                        title = "Người chăm sóc",
                        description = "Khi sử dụng Family, " +
                                "thông tin có thể được chia sẻ " +
                                "theo liên kết và quyền mà bạn thiết lập."
                    )

                    PolicyItem(
                        title = "Dịch vụ kỹ thuật",
                        description = "MMRA tích hợp Firebase, " +
                                "Backend và các dịch vụ lưu trữ " +
                                "để vận hành ứng dụng."
                    )

                    PolicyItem(
                        title = "Quyền kiểm soát",
                        description = "Bạn có thể quản lý quyền " +
                                "truy cập và gửi yêu cầu xóa tài khoản, " +
                                "dữ liệu liên quan."
                    )
                }
            }

            Text(
                text = if (showFullPolicy) {
                    "Thu gọn chính sách"
                } else {
                    "Đọc toàn bộ chính sách quyền riêng tư"
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        showFullPolicy = !showFullPolicy
                    }
                    .padding(vertical = 12.dp),
                color = MaterialTheme.colorScheme.primary,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )

            if (showFullPolicy) {
                FullPrivacyPolicy()
            }

            HorizontalDivider(
                color = Color(0xFFE0E0E0)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        checked = !checked
                    }
            ) {

                Checkbox(
                    checked = checked,
                    onCheckedChange = {
                        checked = it
                    }
                )

                Text(
                    text = "Tôi đã đọc và hiểu " +
                            "chính sách quyền riêng tư của MMRA.",
                    color = MainTextColor,
                    fontSize = 14.sp,
                    lineHeight = 21.sp,
                    modifier = Modifier.padding(start = 4.dp)
                )
            }

            Text(
                text = "MMRA là công cụ hỗ trợ ghi nhớ " +
                        "uống thuốc, không thay thế hướng dẫn " +
                        "của bác sĩ hoặc dược sĩ.",
                color = SecondaryTextColor,
                fontSize = 13.sp,
                lineHeight = 20.sp
            )

            Button(
                onClick = onAccept,
                enabled = checked,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Xác nhận và tiếp tục",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            OutlinedButton(
                onClick = onExit,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Thoát ứng dụng",
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            Spacer(
                modifier = Modifier.height(12.dp)
            )
        }
    }
}

@Composable
private fun MainPolicyTitle(
    text: String
) {
    Text(
        text = text,
        color = MaterialTheme.colorScheme.primary,
        fontSize = 18.sp,
        fontWeight = FontWeight.Bold,
        lineHeight = 25.sp
    )
}

@Composable
private fun PolicyItem(
    title: String,
    description: String
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {

        Text(
            text = title,
            color = MainTextColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 22.sp
        )

        Text(
            text = description,
            color = MainTextColor,
            fontSize = 14.sp,
            lineHeight = 22.sp
        )
    }
}

@Composable
private fun FullPrivacyPolicy() {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = Color.White
        )
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {

            MainPolicyTitle(
                text = "Chính sách quyền riêng tư MMRA"
            )

            Text(
                text = "Phiên bản: 29/11/2026",
                color = SecondaryTextColor,
                fontSize = 13.sp
            )

            PolicySection(
                heading = "1. Dữ liệu được xử lý",
                content = "MMRA có thể xử lý thông tin " +
                        "tài khoản, hồ sơ người dùng, " +
                        "tên thuốc, hàm lượng, hình ảnh thuốc, " +
                        "lịch uống, lịch sử liều, thông báo " +
                        "và thông tin liên kết người chăm sóc."
            )

            PolicySection(
                heading = "2. Mục đích",
                content = "Dữ liệu được sử dụng để " +
                        "xác thực tài khoản, lưu thuốc, " +
                        "tạo lịch uống, nhắc nhở, tra cứu " +
                        "thông tin thuốc và cung cấp " +
                        "chức năng Family."
            )

            PolicySection(
                heading = "3. Camera và thông báo",
                content = "Ứng dụng có thể xin quyền " +
                        "camera để nhận diện bao bì thuốc, " +
                        "quyền thông báo và báo thức " +
                        "để nhắc uống thuốc theo lịch được tạo."
            )

            PolicySection(
                heading = "4. Chia sẻ và dịch vụ bên ngoài",
                content = "MMRA sử dụng Firebase, Render " +
                        "và Neon để hỗ trợ xác thực, " +
                        "vận hành Backend và lưu trữ dữ liệu. " +
                        "Thông tin thuốc có thể được tra cứu " +
                        "từ nguồn dữ liệu bên ngoài. " +
                        "Người chăm sóc chỉ được truy cập " +
                        "dữ liệu theo liên kết và quyền hợp lệ."
            )

            PolicySection(
                heading = "5. Bảo mật",
                content = "MMRA sử dụng xác thực và " +
                        "kiểm tra quyền truy cập. " +
                        "Kết nối Backend được cấu hình " +
                        "sử dụng HTTPS. Không có hệ thống " +
                        "điện tử nào bảo đảm an toàn tuyệt đối."
            )

            PolicySection(
                heading = "6. Lưu giữ dữ liệu",
                content = "Dữ liệu được lưu khi cần thiết " +
                        "để vận hành tài khoản và các " +
                        "chức năng ứng dụng. " +
                        "Việc xóa phải được xác minh " +
                        "và xử lý trước khi xác nhận hoàn tất."
            )

            PolicySection(
                heading = "7. Quyền người dùng",
                content = "Người dùng có thể xem hoặc " +
                        "cập nhật hồ sơ theo chức năng hỗ trợ, " +
                        "quản lý quyền chia sẻ, quyền thiết bị " +
                        "và gửi yêu cầu xóa tài khoản " +
                        "cùng dữ liệu liên quan."
            )

            PolicySection(
                heading = "8. Lưu ý y tế",
                content = "MMRA chỉ hỗ trợ quản lý và " +
                        "nhắc uống thuốc. " +
                        "Kết quả nhận diện thuốc cần được " +
                        "kiểm tra lại. Ứng dụng không thay thế " +
                        "tư vấn của nhân viên y tế."
            )

            PolicySection(
                heading = "9. Thay đổi chính sách",
                content = "Chính sách có thể thay đổi " +
                        "khi ứng dụng bổ sung chức năng " +
                        "hoặc thay đổi việc xử lý dữ liệu."
            )

            PolicySection(
                heading = "10. Liên hệ",
                content = "Thông tin email hỗ trợ " +
                        "chính thức sẽ được công khai " +
                        "trên website MMRA trước khi phát hành."
            )
        }
    }
}

@Composable
private fun PolicySection(
    heading: String,
    content: String
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {

        Text(
            text = heading,
            color = MainTextColor,
            fontSize = 15.sp,
            fontWeight = FontWeight.Bold,
            lineHeight = 22.sp
        )

        Text(
            text = content,
            color = MainTextColor,
            fontSize = 14.sp,
            lineHeight = 22.sp
        )
    }
}
