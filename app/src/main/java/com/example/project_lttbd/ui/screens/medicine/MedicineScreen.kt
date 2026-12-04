
package com.example.project_lttbd.ui.screens.medicine

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

import com.example.project_lttbd.data.model.AppearancePreferences
import com.example.project_lttbd.data.model.UserProfileManager
import com.example.project_lttbd.ui.components.MedicineListSkeleton
import com.example.project_lttbd.ui.components.MMRASearchField
import com.example.project_lttbd.ui.theme.MMRATheme

@Suppress("UNUSED_PARAMETER")
@Composable
fun MedicineScreen(
    modifier: Modifier = Modifier,
    onMedicineClick: (String) -> Unit = {},
    onAddMedicineClick: () -> Unit = {},
    onAccountClick: () -> Unit = {},
    onScheduleClick: (String) -> Unit = {}
) {
    if (LocalInspectionMode.current) {
        MedicineScreenContent(
            modifier = modifier,
            medicines = previewMedicines(),
            ownerName = "Lan",
            isLoading = false,
            isSignedIn = true,
            errorMessage = null,
            onRetry = {},
            onMedicineClick = onMedicineClick,
            onAddMedicineClick = onAddMedicineClick,
            onAccountClick = onAccountClick
        )
        return
    }

    val state = remember {
        MedicineListState()
    }

    DisposableEffect(state) {
        state.start()

        onDispose {
            state.stop()
        }
    }

    val medicines = state.medicines.map { record ->
        record.toMedicineUiModel(
            schedules = state.schedules,
            schedulesLoading =
                state.isSchedulesLoading &&
                        !state.hasLoadedSchedules,
            schedulesFailed =
                state.scheduleErrorMessage != null &&
                        !state.hasLoadedSchedules
        )
    }

    val busy =
        state.isLoading || state.isSchedulesLoading

    MedicineScreenContent(
        modifier = modifier,
        medicines = medicines,
        ownerName = UserProfileManager.name.ifBlank {
            state.ownerName
        },
        isLoading =
            busy &&
                    (
                            !state.hasFinishedInitialLoad ||
                                    !state.hasLoadedMedicines
                            ),
        isRefreshing =
            busy &&
                    state.hasFinishedInitialLoad &&
                    state.hasLoadedMedicines,
        hasLoadedMedicines = state.hasLoadedMedicines,
        isSignedIn = state.isSignedIn,
        errorMessage = state.errorMessage,
        scheduleErrorMessage =
            state.scheduleErrorMessage,
        onRetry = {
            state.refresh()
        },
        onMedicineClick = onMedicineClick,
        onAddMedicineClick = onAddMedicineClick,
        onAccountClick = onAccountClick
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MedicineScreenContent(
    medicines: List<MedicineUiModel>,
    ownerName: String,
    isLoading: Boolean,
    isSignedIn: Boolean,
    errorMessage: String?,
    onRetry: () -> Unit,
    onMedicineClick: (String) -> Unit,
    onAddMedicineClick: () -> Unit,
    onAccountClick: () -> Unit,
    modifier: Modifier = Modifier,
    scheduleErrorMessage: String? = null,
    isRefreshing: Boolean = false,
    hasLoadedMedicines: Boolean = true
) {
    val colors = MaterialTheme.colorScheme

    var searchQuery by rememberSaveable {
        mutableStateOf("")
    }

    val query = searchQuery.trim()

    val visibleMedicines = medicines.filter {
        it.medicineName.contains(
            query,
            ignoreCase = true
        )
    }

    val initials = ownerName
        .trim()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() }
        .takeLast(2)
        .joinToString("") {
            it.first().toString()
        }
        .uppercase()

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = {
            if (
                isSignedIn &&
                !isLoading &&
                !isRefreshing
            ) {
                onRetry()
            }
        },
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
        ) {
            MedicineHeader(
                ownerName = ownerName,
                initials = initials,
                onAccountClick = onAccountClick
            )

            Column(
                modifier = Modifier.padding(
                    start = 20.dp,
                    top = 6.dp,
                    end = 20.dp,
                    bottom = 20.dp
                ),
                verticalArrangement =
                    Arrangement.spacedBy(12.dp)
            ) {
                when {
                    isLoading -> {
                        MedicineListSkeleton()
                    }

                    !isSignedIn -> {
                        Text(
                            text =
                                "Vui lòng đăng nhập để xem danh sách thuốc.",
                            modifier = Modifier.padding(
                                top = 16.dp
                            ),
                            style = MaterialTheme
                                .typography
                                .bodyMedium,
                            color = colors.onSurfaceVariant
                        )

                        TextButton(
                            onClick = onAccountClick
                        ) {
                            Text(
                                text = "Mở tài khoản",
                                color = colors.primary
                            )
                        }
                    }

                    errorMessage != null &&
                            !hasLoadedMedicines -> {
                        Text(
                            text = errorMessage,
                            modifier = Modifier.padding(
                                top = 16.dp
                            ),
                            style = MaterialTheme
                                .typography
                                .bodyMedium,
                            color = colors.error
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

                    else -> {
                        if (errorMessage != null) {
                            Text(
                                text = errorMessage,
                                style = MaterialTheme
                                    .typography
                                    .bodyMedium,
                                color = colors.error
                            )
                        }

                        if (
                            scheduleErrorMessage != null
                        ) {
                            Text(
                                text = scheduleErrorMessage,
                                style = MaterialTheme
                                    .typography
                                    .bodyMedium,
                                color = colors.error
                            )
                        }

                        MMRASearchField(
                            value = searchQuery,
                            onValueChange = {
                                searchQuery = it
                            },
                            placeholder = "Tìm tên thuốc"
                        )

                        Text(
                            text = if (query.isEmpty()) {
                                "${medicines.size} thuốc"
                            } else {
                                "${visibleMedicines.size} kết quả"
                            },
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

                        if (visibleMedicines.isEmpty()) {
                            Text(
                                text = if (
                                    medicines.isEmpty()
                                ) {
                                    "Bạn chưa thêm thuốc nào."
                                } else {
                                    "Không tìm thấy thuốc phù hợp."
                                },
                                modifier = Modifier.padding(
                                    vertical = 16.dp
                                ),
                                style = MaterialTheme
                                    .typography
                                    .bodyMedium,
                                color = colors.onSurfaceVariant
                            )
                        } else {
                            Column(
                                verticalArrangement =
                                    Arrangement.spacedBy(12.dp)
                            ) {
                                visibleMedicines.forEach {
                                        medicine ->
                                    MedicineCard(
                                        medicine = medicine,
                                        onClick = onMedicineClick
                                    )
                                }
                            }
                        }
                    }
                }

                if (isSignedIn && !isLoading) {
                    AddMedicineButton(
                        onClick = onAddMedicineClick
                    )
                }

                MedicineNotice()
            }
        }
    }
}

@Composable
private fun AddMedicineButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark =
        AppearancePreferences.isDarkModeEnabled

    // Nút tối đồng bộ với nền thẻ,
    // không sử dụng màu bạc hà quá sáng.
    val buttonBackground = if (isDark) {
        Color(0xFF345A4D)
    } else {
        Color(0xFF126B62)
    }

    val buttonTextColor = if (isDark) {
        Color(0xFFE7F3EE)
    } else {
        Color.White
    }

    Button(
        onClick = onClick,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 54.dp),
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = buttonBackground,
            contentColor = buttonTextColor
        ),
        contentPadding = PaddingValues(
            horizontal = 14.dp,
            vertical = 14.dp
        )
    ) {
        Row(
            horizontalArrangement =
                Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Canvas(
                modifier = Modifier.size(18.dp)
            ) {
                val strokeWidth = 1.8.dp.toPx()

                drawLine(
                    color = buttonTextColor,
                    start = Offset(
                        size.width * 0.2f,
                        size.height * 0.5f
                    ),
                    end = Offset(
                        size.width * 0.8f,
                        size.height * 0.5f
                    ),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )

                drawLine(
                    color = buttonTextColor,
                    start = Offset(
                        size.width * 0.5f,
                        size.height * 0.2f
                    ),
                    end = Offset(
                        size.width * 0.5f,
                        size.height * 0.8f
                    ),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            }

            Text(
                text = "Thêm thuốc",
                style = MaterialTheme
                    .typography
                    .labelLarge
                    .copy(
                        fontSize = 15.sp,
                        lineHeight = 19.5.sp,
                        letterSpacing = 0.sp,
                        fontWeight = FontWeight.Bold
                    ),
                color = buttonTextColor
            )
        }
    }
}

@Composable
internal fun MedicineNotice(
    modifier: Modifier = Modifier
) {
    val isDark =
        AppearancePreferences.isDarkModeEnabled

    // Nền cảnh báo dịu, không quá chói
    // so với các thẻ màu xanh than.
    val noticeBackground = if (isDark) {
        Color(0xFF3C4334)
    } else {
        Color(0xFFFFF1D6)
    }

    val noticeText = if (isDark) {
        Color(0xFFE9DDB9)
    } else {
        Color(0xFF526565)
    }

    val noticeIconColor = if (isDark) {
        Color(0xFFF0CD8E)
    } else {
        Color(0xFF126B62)
    }

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = noticeBackground
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            horizontalArrangement =
                Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top
        ) {
            Canvas(
                modifier = Modifier.size(16.dp)
            ) {
                val strokeWidth = 1.5.dp.toPx()

                drawCircle(
                    color = noticeIconColor,
                    radius = size.minDimension * 0.4f,
                    center = center,
                    style = Stroke(
                        width = strokeWidth
                    )
                )

                drawCircle(
                    color = noticeIconColor,
                    radius = size.minDimension * 0.045f,
                    center = Offset(
                        size.width * 0.5f,
                        size.height * 0.32f
                    )
                )

                drawLine(
                    color = noticeIconColor,
                    start = Offset(
                        size.width * 0.5f,
                        size.height * 0.48f
                    ),
                    end = Offset(
                        size.width * 0.5f,
                        size.height * 0.7f
                    ),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round
                )
            }

            Text(
                text =
                    "MMRA chỉ hỗ trợ nhắc lịch. " +
                            "Hãy dùng thuốc theo đơn của bác sĩ.",
                modifier = Modifier.weight(1f),
                style = MaterialTheme
                    .typography
                    .bodySmall
                    .copy(
                        fontSize = 13.sp,
                        lineHeight = 19.5.sp,
                        letterSpacing = 0.sp,
                        fontWeight = FontWeight.Normal
                    ),
                color = noticeText
            )
        }
    }
}

private fun previewMedicines(): List<MedicineUiModel> {
    return listOf(
        MedicineUiModel(
            medicineId = "preview_medicine",
            medicineName = "Thuốc mẫu",
            medicineCode = "",
            quantityText = "",
            scheduleText = "",
            hasSchedule = false
        )
    )
}

@Preview(
    showBackground = true,
    widthDp = 390,
    heightDp = 844
)
@Composable
private fun MedicineScreenPreview() {
    MMRATheme {
        MedicineScreen()
    }
}
