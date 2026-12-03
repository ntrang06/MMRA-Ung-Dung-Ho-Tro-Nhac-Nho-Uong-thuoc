
package com.example.project_lttbd.ui.screens.account

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.example.project_lttbd.R
import com.example.project_lttbd.data.model.AppearancePreferences
import com.example.project_lttbd.data.model.UserProfileManager

@Composable
fun AccessibilitySettingsScreen(
    modifier: Modifier = Modifier,
    onBackClick: () -> Unit = {},
    onSaveSuccess: () -> Unit = {},
    onResetClick: () -> Unit = {}
) {
    val context = LocalContext.current

    var isLargeText by remember {
        mutableStateOf(
            UserProfileManager.isLargeTextEnabled
        )
    }

    var isDarkMode by remember {
        mutableStateOf(
            AppearancePreferences.isDarkModeEnabled
        )
    }

    val primaryColor = Color(0xFF0F5B51)

    // Màu của màn cài đặt đi theo chế độ
    // đã lưu của ứng dụng.
    val darkTheme = AppearancePreferences.isDarkModeEnabled

    val background = if (darkTheme) {
        Color(0xFF101513)
    } else {
        Color(0xFFFAFDFB)
    }

    val cardBackground = if (darkTheme) {
        Color(0xFF202925)
    } else {
        Color.White
    }

    val titleColor = if (darkTheme) {
        Color(0xFFE3F4ED)
    } else {
        Color(0xFF0A3C35)
    }

    val secondaryColor = if (darkTheme) {
        Color(0xFFB6C8C1)
    } else {
        Color(0xFF5A6E6A)
    }

    val outlineColor = if (darkTheme) {
        Color(0xFF45554E)
    } else {
        Color(0xFFE2E8E6)
    }

    val iconBackground = if (darkTheme) {
        Color(0xFF30483E)
    } else {
        Color(0xFFEFF7F4)
    }

    val accentColor = if (darkTheme) {
        Color(0xFF85D5C7)
    } else {
        primaryColor
    }

    val infoBackground = if (darkTheme) {
        Color(0xFF263830)
    } else {
        Color(0xFFEFF6F4)
    }

    val switchColors = SwitchDefaults.colors(
        checkedThumbColor = Color.White,
        checkedTrackColor = primaryColor,
        uncheckedThumbColor = Color.White,
        uncheckedTrackColor = Color(0xFF81958D),
        uncheckedBorderColor = Color.Transparent
    )

    Surface(
        modifier = modifier.fillMaxSize(),
        color = background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(
                    horizontal = 24.dp,
                    vertical = 16.dp
                )
        ) {

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = iconBackground,
                    modifier = Modifier
                        .size(44.dp)
                        .clickable {
                            onBackClick()
                        }
                ) {
                    Box(
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(
                                R.drawable.ic_back
                            ),
                            contentDescription = "Quay lại",
                            tint = accentColor,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.width(16.dp))

                Column {
                    Text(
                        text = "Cài đặt trợ năng",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor
                    )

                    Text(
                        text = "Tùy chỉnh bất cứ lúc nào",
                        fontSize = 13.sp,
                        color = secondaryColor
                    )
                }
            }

            Spacer(Modifier.height(20.dp))

            Text(
                text = "Chọn cỡ chữ và giao diện " +
                        "phù hợp với bạn.",
                fontSize = 14.sp,
                lineHeight = 20.sp,
                color = secondaryColor
            )

            Spacer(Modifier.height(20.dp))

            // 1. Chữ lớn
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cardBackground,
                border = BorderStroke(
                    1.dp,
                    outlineColor
                )
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = iconBackground
                    ) {
                        Box(
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painter = painterResource(
                                    R.drawable.ic_text_size
                                ),
                                contentDescription = null,
                                tint = accentColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement =
                            Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Chữ lớn, dễ đọc",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = titleColor
                        )

                        Text(
                            text = "Tăng cỡ chữ " +
                                    "để nội dung dễ đọc hơn.",
                            fontSize = 13.sp,
                            color = secondaryColor,
                            lineHeight = 19.sp
                        )

                        Text(
                            text = if (isLargeText) {
                                "Đang bật"
                            } else {
                                "Đang tắt"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Switch(
                        checked = isLargeText,
                        onCheckedChange = {
                            isLargeText = it
                        },
                        colors = switchColors
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // 2. Chế độ tối, không còn trùng
            // với màn Hướng dẫn giọng nói.
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cardBackground,
                border = BorderStroke(
                    1.dp,
                    outlineColor
                )
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        modifier = Modifier.size(48.dp),
                        shape = RoundedCornerShape(12.dp),
                        color = iconBackground
                    ) {
                        Box(
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "☾",
                                fontSize = 28.sp,
                                color = accentColor
                            )
                        }
                    }

                    Spacer(Modifier.width(14.dp))

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement =
                            Arrangement.spacedBy(5.dp)
                    ) {
                        Text(
                            text = "Chế độ tối",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = titleColor
                        )

                        Text(
                            text = "Sử dụng nền tối, " +
                                    "dịu mắt khi dùng ban đêm.",
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = secondaryColor
                        )

                        Text(
                            text = if (isDarkMode) {
                                "Đang bật"
                            } else {
                                "Đang tắt"
                            },
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }

                    Spacer(Modifier.width(8.dp))

                    Switch(
                        checked = isDarkMode,
                        onCheckedChange = {
                            isDarkMode = it
                        },
                        colors = switchColors
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            // Xem trước lựa chọn chưa lưu
            val previewBackground =
                if (isDarkMode) {
                    Color(0xFF202925)
                } else {
                    Color.White
                }

            val previewTextColor =
                if (isDarkMode) {
                    Color(0xFFE3F4ED)
                } else {
                    Color(0xFF0A3C35)
                }

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = previewBackground,
                border = BorderStroke(
                    1.dp,
                    if (isDarkMode) {
                        Color(0xFF45554E)
                    } else {
                        Color(0xFFE2E8E6)
                    }
                )
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Xem trước giao diện",
                        fontSize = 13.sp,
                        color = if (isDarkMode) {
                            Color(0xFFB6C8C1)
                        } else {
                            Color(0xFF5A6E6A)
                        }
                    )

                    Text(
                        text = "Chào bạn, chữ lớn " +
                                "giúp đọc dễ hơn.",
                        fontSize = if (isLargeText) {
                            20.sp
                        } else {
                            15.sp
                        },
                        lineHeight = if (isLargeText) {
                            28.sp
                        } else {
                            22.sp
                        },
                        fontWeight = FontWeight.Bold,
                        color = previewTextColor
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = {
                    try {
                        // Lưu cỡ chữ như trước.
                        UserProfileManager
                            .isLargeTextEnabled = isLargeText

                        UserProfileManager.saveProfileInfo(
                            context
                        )

                        // Lưu chế độ sáng/tối.
                        AppearancePreferences.setDarkMode(
                            context = context,
                            enabled = isDarkMode
                        )

                        Toast.makeText(
                            context,
                            "Đã lưu cài đặt trợ năng.",
                            Toast.LENGTH_SHORT
                        ).show()

                        onSaveSuccess()

                    } catch (exception: Exception) {
                        Toast.makeText(
                            context,
                            "Chưa lưu được cài đặt. " +
                                    "Vui lòng thử lại.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = primaryColor
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Text(
                    text = "Lưu cài đặt",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }

            Spacer(Modifier.height(24.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                color = cardBackground,
                border = BorderStroke(
                    1.dp,
                    outlineColor
                )
            ) {
                Column(
                    modifier = Modifier.padding(18.dp)
                ) {
                    Text(
                        text = "Muốn thiết lập lại từ đầu?",
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = titleColor
                    )

                    Spacer(Modifier.height(6.dp))

                    Text(
                        text = "Đặt lại lựa chọn trợ năng " +
                                "và xem lại hướng dẫn lần đầu. " +
                                "Không xóa lịch uống thuốc.",
                        fontSize = 13.sp,
                        color = secondaryColor,
                        lineHeight = 19.sp
                    )

                    Spacer(Modifier.height(16.dp))

                    OutlinedButton(
                        onClick = onResetClick,
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.5.dp,
                            accentColor
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Text(
                            text = "Đặt lại thiết lập ban đầu",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Bold,
                            color = accentColor
                        )
                    }
                }
            }

            Spacer(Modifier.height(20.dp))

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                color = infoBackground
            ) {
                Text(
                    text = "Cài đặt được lưu trên thiết bị. " +
                            "Bạn có thể thay đổi lại bất cứ lúc nào.",
                    modifier = Modifier.padding(14.dp),
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = secondaryColor
                )
            }

            Spacer(Modifier.height(16.dp))
        }
    }
}
