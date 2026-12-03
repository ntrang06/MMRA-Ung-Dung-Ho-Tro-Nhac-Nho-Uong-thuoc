
package com.example.project_lttbd.ui.screens.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.example.project_lttbd.R
import com.example.project_lttbd.data.model.AppearancePreferences

enum class HomeDoseStatus {
    TAKEN,
    NEXT,
    UPCOMING,
    SNOOZED,
    SKIPPED,
    MISSED,
    UNCONFIRMED
}

data class HomeDoseUiModel(
    val doseId: String,
    val time: String,
    val medicineName: String,
    val instruction: String,
    val status: HomeDoseStatus
)

@Composable
fun TodayScheduleSection(
    doses: List<HomeDoseUiModel>,
    onViewAllClick: () -> Unit,
    onDoseClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement =
            Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement =
                Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Lịch uống hôm nay",
                modifier = Modifier.weight(1f),
                style = MaterialTheme
                    .typography
                    .titleMedium
                    .copy(
                        fontSize = 17.sp,
                        lineHeight = 22.sp,
                        letterSpacing = 0.sp,
                        fontWeight = FontWeight.Bold
                    ),
                color = colors.onBackground
            )

            Box(
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clickable(onClick = onViewAllClick),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Xem tất cả",
                    style = MaterialTheme
                        .typography
                        .labelMedium
                        .copy(
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            letterSpacing = 0.sp,
                            fontWeight =
                                FontWeight.SemiBold
                        ),
                    color = colors.primary,
                    maxLines = 1,
                    softWrap = false
                )
            }
        }

        if (doses.isEmpty()) {
            Text(
                text =
                    "Bạn chưa có lịch uống thuốc hôm nay.",
                modifier = Modifier.padding(
                    vertical = 12.dp
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant
            )
        } else {
            doses.forEach { dose ->
                key(dose.doseId) {
                    TodayDoseRow(
                        dose = dose,
                        onClick = {
                            onDoseClick(dose.doseId)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TodayDoseRow(
    dose: HomeDoseUiModel,
    onClick: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val isDark = AppearancePreferences.isDarkModeEnabled

    val statusColor = when (dose.status) {
        HomeDoseStatus.TAKEN ->
            if (isDark) {
                Color(0xFF91D8AC)
            } else {
                Color(0xFF287A4D)
            }

        HomeDoseStatus.NEXT ->
            colors.primary

        HomeDoseStatus.UPCOMING,
        HomeDoseStatus.SKIPPED ->
            colors.onSurfaceVariant

        HomeDoseStatus.SNOOZED,
        HomeDoseStatus.UNCONFIRMED ->
            if (isDark) {
                Color(0xFFFFCC80)
            } else {
                Color(0xFFAA5B00)
            }

        HomeDoseStatus.MISSED ->
            if (isDark) {
                Color(0xFFFFB4AB)
            } else {
                Color(0xFFBA3028)
            }
    }

    val statusText = when (dose.status) {
        HomeDoseStatus.TAKEN -> "Đã uống"
        HomeDoseStatus.NEXT -> "Tiếp theo"
        HomeDoseStatus.UPCOMING -> "Sắp tới"
        HomeDoseStatus.SNOOZED -> "Nhắc lại"
        HomeDoseStatus.SKIPPED -> "Đã bỏ qua"
        HomeDoseStatus.MISSED -> "Bỏ lỡ"
        HomeDoseStatus.UNCONFIRMED -> "Chờ xác nhận"
    }

    val iconBackground = when (dose.status) {
        HomeDoseStatus.TAKEN ->
            if (isDark) {
                Color(0xFF294D39)
            } else {
                Color(0xFFE3F4E9)
            }

        HomeDoseStatus.NEXT ->
            if (isDark) {
                Color(0xFF94DCC7)
            } else {
                Color(0xFF126B62)
            }

        HomeDoseStatus.UPCOMING,
        HomeDoseStatus.SKIPPED ->
            colors.surfaceVariant

        HomeDoseStatus.SNOOZED,
        HomeDoseStatus.UNCONFIRMED ->
            if (isDark) {
                Color(0xFF58462A)
            } else {
                Color(0xFFFFF1D6)
            }

        HomeDoseStatus.MISSED ->
            if (isDark) {
                Color(0xFF583630)
            } else {
                Color(0xFFFBE6E3)
            }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(vertical = 8.dp),
        horizontalArrangement =
            Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = dose.time,
            modifier = Modifier.width(68.dp),
            style = MaterialTheme
                .typography
                .labelLarge
                .copy(
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    letterSpacing = 0.sp,
                    fontWeight = FontWeight.Bold
                ),
            color = if (
                dose.status == HomeDoseStatus.NEXT
            ) {
                colors.primary
            } else {
                colors.onSurface
            },
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Clip
        )

        Box(
            modifier = Modifier
                .size(26.dp)
                .background(
                    color = iconBackground,
                    shape = CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            when (dose.status) {
                HomeDoseStatus.TAKEN -> {
                    TakenCheckIcon(
                        modifier = Modifier.size(14.dp),
                        color = statusColor
                    )
                }

                HomeDoseStatus.MISSED -> {
                    Text(
                        text = "!",
                        fontSize = 16.sp,
                        lineHeight = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = statusColor
                    )
                }

                else -> {
                    Icon(
                        painter = painterResource(
                            R.drawable.thuoc
                        ),
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (
                            dose.status == HomeDoseStatus.NEXT
                        ) {
                            if (isDark) {
                                Color(0xFF113C32)
                            } else {
                                Color.White
                            }
                        } else {
                            statusColor
                        }
                    )
                }
            }
        }

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement =
                Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = dose.medicineName,
                style = MaterialTheme
                    .typography
                    .titleSmall
                    .copy(
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        letterSpacing = 0.sp,
                        fontWeight = FontWeight.Bold
                    ),
                color = colors.onSurface,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )

            Text(
                text = dose.instruction,
                style = MaterialTheme
                    .typography
                    .bodySmall
                    .copy(
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        letterSpacing = 0.sp
                    ),
                color = colors.onSurfaceVariant,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis
            )
        }

        Text(
            text = statusText,
            style = MaterialTheme
                .typography
                .labelSmall
                .copy(
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    letterSpacing = 0.sp,
                    fontWeight = FontWeight.Medium
                ),
            color = statusColor,
            maxLines = 2
        )
    }
}

@Composable
private fun TakenCheckIcon(
    modifier: Modifier = Modifier,
    color: Color
) {
    Canvas(modifier = modifier) {
        drawLine(
            color = color,
            start = Offset(
                size.width * 0.2f,
                size.height * 0.5f
            ),
            end = Offset(
                size.width * 0.42f,
                size.height * 0.72f
            ),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )

        drawLine(
            color = color,
            start = Offset(
                size.width * 0.42f,
                size.height * 0.72f
            ),
            end = Offset(
                size.width * 0.8f,
                size.height * 0.28f
            ),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
