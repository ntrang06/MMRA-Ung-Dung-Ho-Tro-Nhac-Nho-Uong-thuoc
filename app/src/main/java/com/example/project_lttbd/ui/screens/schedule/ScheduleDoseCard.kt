
package com.example.project_lttbd.ui.screens.schedule

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.example.project_lttbd.data.model.AppearancePreferences
import com.example.project_lttbd.data.remote.dto.DoseResponseDto
import com.example.project_lttbd.data.remote.dto.DoseStatusDto
import com.example.project_lttbd.data.remote.dto.DoseUnitDto
import com.example.project_lttbd.notifications.sync.MedicationReminderSync

enum class ScheduleDoseStatus(
    val label: String,
    val symbol: String,
    val foreground: Color,
    val background: Color
) {
    TAKEN(
        "ĐÃ UỐNG",
        "✓",
        Color(0xFF287A4D),
        Color(0xFFE3F4E9)
    ),
    PENDING(
        "CHỜ UỐNG",
        "◷",
        Color(0xFFAA5B00),
        Color(0xFFFFF1D6)
    ),
    OVERDUE(
        "QUÁ GIỜ",
        "!",
        Color(0xFFBA3028),
        Color(0xFFFBE6E3)
    ),
    UNCONFIRMED(
        "CHỜ XÁC NHẬN",
        "◷",
        Color(0xFFAA5B00),
        Color(0xFFFFF1D6)
    ),
    SNOOZED(
        "NHẮC LẠI",
        "◷",
        Color(0xFFAA5B00),
        Color(0xFFFFF1D6)
    ),
    SKIPPED(
        "ĐÃ BỎ QUA",
        "×",
        Color(0xFFBA3028),
        Color(0xFFFBE6E3)
    ),
    MISSED(
        "BỎ LỠ",
        "!",
        Color(0xFFBA3028),
        Color(0xFFFBE6E3)
    ),
    CANCELLED(
        "ĐÃ HỦY",
        "−",
        Color(0xFF526565),
        Color(0xFFEEF5F3)
    )
}

data class ScheduleDoseUiModel(
    val doseId: String,
    val medicineId: String,
    val time: String,
    val medicineName: String,
    val quantityText: String,
    val instruction: String,
    val status: ScheduleDoseStatus
)

/**
 * Chuyển dữ liệu liều thuốc từ API sang giao diện.
 * Không thay đổi trạng thái đã lưu trên máy chủ.
 */
internal fun DoseResponseDto.toScheduleDoseUiModel(
    nowMillis: Long = System.currentTimeMillis()
): ScheduleDoseUiModel {
    val snapshot = medicineSnapshot

    val strengthText = listOf(
        snapshot.strength.trim(),
        snapshot.strengthUnit.trim()
    )
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .takeIf {
            snapshot.strength.isNotBlank()
        }
        .orEmpty()

    val displayName = listOf(
        snapshot.medicineName.trim(),
        strengthText
    )
        .filter { it.isNotEmpty() }
        .joinToString(" ")
        .ifBlank { "Thuốc" }

    val unitText = when (doseUnit) {
        DoseUnitDto.TABLET -> "viên"
        DoseUnitDto.SACHET -> "gói"
        DoseUnitDto.ML -> "ml"
        DoseUnitDto.DROP -> "giọt"
        DoseUnitDto.DOSE -> "liều"
    }

    val quantity = doseQuantity.trim()

    val displayQuantity = quantity
        .replace(',', '.')
        .toBigDecimalOrNull()
        ?.stripTrailingZeros()
        ?.toPlainString()
        ?.replace('.', ',')
        ?: quantity

    val displayTime = if (minuteOfDay in 0..1439) {
        val hour = (minuteOfDay / 60)
            .toString()
            .padStart(2, '0')

        val minute = (minuteOfDay % 60)
            .toString()
            .padStart(2, '0')

        "$hour:$minute"
    } else {
        "—"
    }

    val displayStatus = when (status) {
        DoseStatusDto.TAKEN ->
            ScheduleDoseStatus.TAKEN

        DoseStatusDto.SKIPPED ->
            ScheduleDoseStatus.SKIPPED

        DoseStatusDto.MISSED ->
            ScheduleDoseStatus.MISSED

        DoseStatusDto.CANCELLED ->
            ScheduleDoseStatus.CANCELLED

        DoseStatusDto.PENDING -> {
            val scheduledMillis =
                MedicationReminderSync.parseIsoToMillis(
                    scheduledAt
                )

            when {
                !nextReminderAt.isNullOrBlank() ->
                    ScheduleDoseStatus.SNOOZED

                scheduledMillis > 0L &&
                        scheduledMillis <= nowMillis ->
                    ScheduleDoseStatus.UNCONFIRMED

                else ->
                    ScheduleDoseStatus.PENDING
            }
        }
    }

    return ScheduleDoseUiModel(
        doseId = doseId,
        medicineId = medicineId,
        time = displayTime,
        medicineName = displayName,
        quantityText = "$displayQuantity $unitText",
        instruction = mealInstruction.trim(),
        status = displayStatus
    )
}

@Composable
fun ScheduleDoseCard(
    dose: ScheduleDoseUiModel,
    onClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val isDark = AppearancePreferences.isDarkModeEnabled
    val status = dose.status

    val highlighted =
        status == ScheduleDoseStatus.OVERDUE ||
                status == ScheduleDoseStatus.MISSED

    val statusForeground = if (isDark) {
        when (status) {
            ScheduleDoseStatus.TAKEN ->
                Color(0xFF91D8AC)

            ScheduleDoseStatus.PENDING,
            ScheduleDoseStatus.UNCONFIRMED,
            ScheduleDoseStatus.SNOOZED ->
                Color(0xFFFFD18A)

            ScheduleDoseStatus.OVERDUE,
            ScheduleDoseStatus.SKIPPED,
            ScheduleDoseStatus.MISSED ->
                Color(0xFFFFB4AB)

            ScheduleDoseStatus.CANCELLED ->
                colors.onSurfaceVariant
        }
    } else {
        status.foreground
    }

    val statusBackground = if (isDark) {
        when (status) {
            ScheduleDoseStatus.TAKEN ->
                Color(0xFF294D39)

            ScheduleDoseStatus.PENDING,
            ScheduleDoseStatus.UNCONFIRMED,
            ScheduleDoseStatus.SNOOZED ->
                Color(0xFF51432B)

            ScheduleDoseStatus.OVERDUE,
            ScheduleDoseStatus.SKIPPED,
            ScheduleDoseStatus.MISSED ->
                Color(0xFF583630)

            ScheduleDoseStatus.CANCELLED ->
                colors.surfaceVariant
        }
    } else {
        status.background
    }

    Surface(
        onClick = {
            onClick(dose.doseId)
        },
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surface,
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) {
                statusForeground.copy(alpha = 0.8f)
            } else {
                colors.outlineVariant
            }
        )
    ) {
        Row(
            modifier = Modifier
                .heightIn(min = 96.dp)
                .padding(12.dp),
            horizontalArrangement =
                Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = statusBackground
            ) {
                Column(
                    modifier = Modifier
                        .size(60.dp)
                        .padding(4.dp),
                    horizontalAlignment =
                        Alignment.CenterHorizontally,
                    verticalArrangement =
                        Arrangement.spacedBy(
                            2.dp,
                            Alignment.CenterVertically
                        )
                ) {
                    ScheduleStatusIcon(
                        status = status,
                        color = statusForeground,
                        modifier = Modifier.size(18.dp)
                    )

                    Text(
                        text = dose.time,
                        style = MaterialTheme
                            .typography
                            .labelLarge
                            .copy(
                                fontSize = 15.sp,
                                lineHeight = 19.sp,
                                letterSpacing = 0.sp,
                                fontWeight = FontWeight.Bold
                            ),
                        color = statusForeground,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement =
                    Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = dose.medicineName,
                    style = MaterialTheme
                        .typography
                        .titleSmall
                        .copy(
                            fontSize = 14.sp,
                            lineHeight = 18.sp,
                            letterSpacing = 0.sp,
                            fontWeight = FontWeight.Bold
                        ),
                    color = colors.onSurface,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = dose.quantityText,
                    style = MaterialTheme
                        .typography
                        .bodySmall
                        .copy(
                            fontSize = 13.sp,
                            lineHeight = 17.sp,
                            letterSpacing = 0.sp,
                            fontWeight = FontWeight.Medium
                        ),
                    color = colors.onSurfaceVariant
                )

                if (dose.instruction.isNotBlank()) {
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
                        maxLines = 3
                    )
                }
            }

            Surface(
                shape = RoundedCornerShape(999.dp),
                color = statusBackground
            ) {
                Text(
                    text = status.label,
                    modifier = Modifier.padding(
                        horizontal = 7.dp,
                        vertical = 5.dp
                    ),
                    style = MaterialTheme
                        .typography
                        .labelSmall
                        .copy(
                            fontSize = 9.sp,
                            lineHeight = 12.sp,
                            letterSpacing = 0.sp,
                            fontWeight = FontWeight.Bold
                        ),
                    color = statusForeground,
                    maxLines = 3
                )
            }

            Box(
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "›",
                    fontSize = 24.sp,
                    color = colors.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ScheduleStatusIcon(
    status: ScheduleDoseStatus,
    color: Color,
    modifier: Modifier = Modifier
) {
    Canvas(modifier) {
        val stroke = 1.8.dp.toPx()

        fun line(
            x1: Float,
            y1: Float,
            x2: Float,
            y2: Float
        ) {
            drawLine(
                color = color,
                start = Offset(
                    size.width * x1,
                    size.height * y1
                ),
                end = Offset(
                    size.width * x2,
                    size.height * y2
                ),
                strokeWidth = stroke,
                cap = StrokeCap.Round
            )
        }

        when (status) {
            ScheduleDoseStatus.TAKEN -> {
                line(0.2f, 0.52f, 0.42f, 0.73f)
                line(0.42f, 0.73f, 0.8f, 0.28f)
            }

            ScheduleDoseStatus.SKIPPED -> {
                line(0.25f, 0.25f, 0.75f, 0.75f)
                line(0.75f, 0.25f, 0.25f, 0.75f)
            }

            ScheduleDoseStatus.OVERDUE,
            ScheduleDoseStatus.MISSED -> {
                val triangle = Path().apply {
                    moveTo(
                        size.width * 0.5f,
                        size.height * 0.12f
                    )
                    lineTo(
                        size.width * 0.88f,
                        size.height * 0.82f
                    )
                    lineTo(
                        size.width * 0.12f,
                        size.height * 0.82f
                    )
                    close()
                }

                drawPath(
                    path = triangle,
                    color = color,
                    style = Stroke(
                        width = 1.5.dp.toPx()
                    )
                )

                line(0.5f, 0.38f, 0.5f, 0.54f)

                drawCircle(
                    color = color,
                    radius = 0.9.dp.toPx(),
                    center = Offset(
                        size.width * 0.5f,
                        size.height * 0.67f
                    )
                )
            }

            ScheduleDoseStatus.CANCELLED -> {
                line(0.25f, 0.5f, 0.75f, 0.5f)
            }

            ScheduleDoseStatus.PENDING,
            ScheduleDoseStatus.UNCONFIRMED,
            ScheduleDoseStatus.SNOOZED -> {
                drawCircle(
                    color = color,
                    radius = size.minDimension * 0.34f,
                    style = Stroke(width = stroke)
                )

                line(0.5f, 0.5f, 0.5f, 0.28f)
                line(0.5f, 0.5f, 0.68f, 0.54f)
            }
        }
    }
}
