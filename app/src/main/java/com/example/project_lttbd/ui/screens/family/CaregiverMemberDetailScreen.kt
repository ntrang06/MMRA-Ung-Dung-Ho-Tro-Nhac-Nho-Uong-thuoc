package com.example.project_lttbd.ui.screens.family

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.project_lttbd.R
import com.example.project_lttbd.data.remote.FamilyRepository
import com.example.project_lttbd.data.remote.dto.family.SharedDoseDto
import com.example.project_lttbd.ui.viewmodel.FamilyViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

private val VietnamZone =
    TimeZone.getTimeZone("Asia/Ho_Chi_Minh")

private data class DetailColors(
    val primary: Color,
    val text: Color,
    val secondary: Color,
    val background: Color,
    val surface: Color,
    val border: Color,
    val green: Color,
    val greenLight: Color,
    val red: Color,
    val redLight: Color,
    val amber: Color,
    val amberLight: Color,
    val neutral: Color,
    val blue: Color,
    val blueLight: Color,
    val darkMode: Boolean
)

@Composable
private fun detailColors(): DetailColors {
    val darkMode =
        MaterialTheme.colorScheme.background.luminance() < 0.5f

    return if (darkMode) {
        DetailColors(
            primary = Color(0xFFA7E4D6),
            text = Color(0xFFF0F8F5),
            secondary = Color(0xFFC0D0C9),
            background = Color(0xFF172722),
            surface = Color(0xFF263A34),
            border = Color(0xFF405B52),
            green = Color(0xFFA0DFC0),
            greenLight = Color(0xFF294E3D),
            red = Color(0xFFFFB5AE),
            redLight = Color(0xFF583131),
            amber = Color(0xFFF8CF84),
            amberLight = Color(0xFF51422A),
            neutral = Color(0xFF344740),
            blue = Color(0xFFA4D2F5),
            blueLight = Color(0xFF293F50),
            darkMode = true
        )
    } else {
        DetailColors(
            primary = Color(0xFF116F65),
            text = Color(0xFF102A2A),
            secondary = Color(0xFF526565),
            background = Color(0xFFF7FAF9),
            surface = Color.White,
            border = Color(0xFFDCE7E3),
            green = Color(0xFF287A53),
            greenLight = Color(0xFFE3F3E8),
            red = Color(0xFFA83E39),
            redLight = Color(0xFFFBE8E5),
            amber = Color(0xFFA26716),
            amberLight = Color(0xFFFFF1D7),
            neutral = Color(0xFFE9EEEE),
            blue = Color(0xFF3475A5),
            blueLight = Color(0xFFE9F3FB),
            darkMode = false
        )
    }
}

private data class DetailLoadState(
    val loading: Boolean = true,
    val doses: List<SharedDoseDto> = emptyList(),
    val error: String? = null
)

private data class DoseVisualStatus(
    val label: String,
    val icon: Int,
    val foreground: Color,
    val background: Color
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CaregiverMemberDetailScreen(
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    linkId: String = "",
    onViewHistoryClick: () -> Unit = {},
    onPermissionsClick: () -> Unit = {},
    familyViewModel: FamilyViewModel = viewModel()
) {
    val colors = detailColors()

    val repository = remember {
        FamilyRepository()
    }

    var selectedDate by remember(linkId) {
        mutableStateOf(todayDate())
    }

    var revision by remember(linkId) {
        mutableIntStateOf(0)
    }

    var isRefreshing by remember(linkId) {
        mutableStateOf(false)
    }

    var now by remember {
        mutableStateOf(System.currentTimeMillis())
    }

    var state by remember(linkId, selectedDate) {
        mutableStateOf(DetailLoadState())
    }

    val member =
        familyViewModel.members.firstOrNull {
            it.linkId == linkId
        }

    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(30_000L)
        }
    }

    LaunchedEffect(
        linkId,
        selectedDate,
        revision
    ) {
        state = DetailLoadState(
            loading = true
        )

        try {
            if (linkId.isBlank()) {
                state = DetailLoadState(
                    loading = false,
                    error = "Không xác định được người thân."
                )

                return@LaunchedEffect
            }

            familyViewModel.loadMembers()

            snapshotFlow {
                familyViewModel.isLoadingMembers
            }.first { loading ->
                !loading
            }

            val memberError =
                familyViewModel.membersError

            if (memberError != null) {
                state = DetailLoadState(
                    loading = false,
                    error = memberError
                )

                return@LaunchedEffect
            }

            val currentMember =
                familyViewModel.members.firstOrNull {
                    it.linkId == linkId
                }

            if (currentMember == null) {
                state = DetailLoadState(
                    loading = false,
                    error = "Không tìm thấy người thân đã liên kết."
                )

                return@LaunchedEffect
            }

            if (
                currentMember.role != "caregiver" ||
                !currentMember.permissions.viewDoseStatus
            ) {
                state = DetailLoadState(
                    loading = false,
                    error = "Bạn chưa được chia sẻ dữ liệu liều uống."
                )

                return@LaunchedEffect
            }

            val result = repository.getSharedDoses(
                linkId = linkId,
                date = selectedDate
            )

            state = DetailLoadState(
                loading = false,
                doses = result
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
            )

        } catch (cancelled: CancellationException) {
            throw cancelled

        } catch (error: Exception) {
            state = DetailLoadState(
                loading = false,
                error = error.message
                    ?: "Không thể tải lịch uống. Vui lòng thử lại."
            )

        } finally {
            isRefreshing = false
        }
    }

    val doses = state.doses

    val takenCount = doses.count {
        it.status.equals(
            "TAKEN",
            ignoreCase = true
        )
    }

    val today = todayDate()

    val refresh: () -> Unit = {
        if (!state.loading && !isRefreshing) {
            isRefreshing = true

            state = state.copy(
                loading = true,
                error = null
            )

            revision++
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    horizontal = 8.dp,
                    vertical = 8.dp
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = onBackClick
            ) {
                Icon(
                    painter = painterResource(
                        R.drawable.ic_chevron_left
                    ),
                    contentDescription = "Quay lại",
                    tint = colors.text,
                    modifier = Modifier.size(24.dp)
                )
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement =
                    Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "Thuốc và lịch uống",
                    fontSize = 20.sp,
                    lineHeight = 25.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.text
                )

                Text(
                    text = "Theo dõi người thân",
                    fontSize = 12.sp,
                    color = colors.secondary
                )
            }
        }

        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = refresh,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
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
                    Arrangement.spacedBy(12.dp)
            ) {
                if (member != null) {
                    DetailCard(
                        colors = colors
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment =
                                Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.spacedBy(12.dp)
                        ) {
                            FamilyMemberAvatar(
                                displayName =
                                    member.memberDisplayName,
                                avatarUrl =
                                    member.memberAvatarUrl,
                                size = 46.dp,
                                backgroundColor =
                                    colors.greenLight,
                                textColor =
                                    colors.primary,
                                fontSize = 17.sp
                            )

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement =
                                    Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text =
                                        resolveMemberDisplayName(
                                            member
                                        ),
                                    fontSize = 17.sp,
                                    lineHeight = 21.sp,
                                    fontWeight =
                                        FontWeight.Bold,
                                    color = colors.text
                                )

                                Text(
                                    text = "Người được chăm sóc",
                                    fontSize = 12.sp,
                                    color = colors.secondary
                                )
                            }
                        }
                    }
                }

                DateSelector(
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
                    state.loading -> {
                        DetailLoadingSkeleton(
                            colors = colors
                        )
                    }

                    state.error != null -> {
                        DetailCard(colors = colors) {
                            Row(
                                verticalAlignment =
                                    Alignment.CenterVertically,
                                horizontalArrangement =
                                    Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    painter = painterResource(
                                        R.drawable.ic_triangle_alert
                                    ),
                                    contentDescription = null,
                                    tint = colors.red,
                                    modifier = Modifier.size(22.dp)
                                )

                                Text(
                                    text = "Không thể tải dữ liệu",
                                    fontSize = 16.sp,
                                    fontWeight =
                                        FontWeight.Bold,
                                    color = colors.red
                                )
                            }

                            Text(
                                text = state.error.orEmpty(),
                                fontSize = 13.sp,
                                color = colors.secondary
                            )

                            OutlinedButton(
                                onClick = refresh,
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
                                    text = "Thử lại",
                                    color = colors.primary
                                )
                            }
                        }
                    }

                    else -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment =
                                Alignment.CenterVertically,
                            horizontalArrangement =
                                Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Lịch uống trong ngày",
                                modifier =
                                    Modifier.weight(1f),
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = colors.text
                            )

                            Text(
                                text =
                                    "$takenCount/${doses.size} liều",
                                fontSize = 13.sp,
                                fontWeight =
                                    FontWeight.SemiBold,
                                color = colors.primary
                            )
                        }

                        if (doses.isEmpty()) {
                            EmptyDoseCard(
                                colors = colors
                            )
                        } else {
                            if (
                                doses.all {
                                    it.medicineName.isNullOrBlank()
                                }
                            ) {
                                Text(
                                    text = "Thông tin tên thuốc chưa được chia sẻ. Người thân cần xác nhận phạm vi chia sẻ mới để hiển thị đầy đủ.",
                                    fontSize = 12.sp,
                                    lineHeight = 17.sp,
                                    color = colors.secondary
                                )
                            }

                            doses.forEach { dose ->
                                DoseScheduleCard(
                                    dose = dose,
                                    colors = colors,
                                    now = now
                                )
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
}

@Composable
private fun DoseScheduleCard(
    dose: SharedDoseDto,
    colors: DetailColors,
    now: Long
) {
    val status = resolveDoseStatus(
        dose = dose,
        colors = colors,
        now = now
    )

    val medicineName =
        dose.medicineName
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: "Liều thuốc"

    val strength = listOfNotNull(
        dose.strength
            ?.takeIf { it.isNotBlank() },
        dose.strengthUnit
            ?.takeIf { it.isNotBlank() }
    ).joinToString(" ")

    val title =
        if (
            strength.isNotBlank() &&
            !medicineName.contains(
                strength,
                ignoreCase = true
            )
        ) {
            "$medicineName $strength"
        } else {
            medicineName
        }

    val quantity =
        dose.doseQuantity
            ?.takeIf { it.isNotBlank() }
            ?.replace(".", ",")
            .orEmpty()

    val unit = translateDoseUnit(
        dose.doseUnit.orEmpty()
    )

    val doseText = listOf(
        quantity,
        unit
    ).filter {
        it.isNotBlank()
    }.joinToString(" ")

    val mealInstruction =
        translateMealInstruction(
            dose.mealInstruction.orEmpty()
        )

    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = colors.surface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            1.dp,
            colors.border
        )
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement =
                Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                modifier = Modifier
                    .width(66.dp)
                    .heightIn(min = 66.dp),
                color = status.background,
                shape = RoundedCornerShape(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(
                        horizontal = 3.dp,
                        vertical = 10.dp
                    ),
                    horizontalAlignment =
                        Alignment.CenterHorizontally,
                    verticalArrangement =
                        Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        painter = painterResource(
                            status.icon
                        ),
                        contentDescription = null,
                        tint = status.foreground,
                        modifier = Modifier.size(19.dp)
                    )

                    Text(
                        text =
                            displayTime(dose.scheduledAt),
                        fontSize = 15.sp,
                        lineHeight = 19.sp,
                        fontWeight = FontWeight.Bold,
                        color = status.foreground,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement =
                    Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = title,
                    fontSize = 15.sp,
                    lineHeight = 20.sp,
                    fontWeight = FontWeight.Bold,
                    color = colors.text
                )

                if (doseText.isNotBlank()) {
                    Text(
                        text = doseText,
                        fontSize = 13.sp,
                        lineHeight = 17.sp,
                        color = colors.secondary
                    )
                }

                if (mealInstruction.isNotBlank()) {
                    Text(
                        text = mealInstruction,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = colors.secondary
                    )
                }
            }

            Surface(
                color = status.background,
                shape = RoundedCornerShape(100.dp)
            ) {
                Text(
                    text = status.label,
                    modifier = Modifier.padding(
                        horizontal = 8.dp,
                        vertical = 6.dp
                    ),
                    fontSize = 9.sp,
                    lineHeight = 12.sp,
                    fontWeight = FontWeight.Bold,
                    color = status.foreground,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun resolveDoseStatus(
    dose: SharedDoseDto,
    colors: DetailColors,
    now: Long
): DoseVisualStatus {
    val status = dose.status.uppercase()

    val scheduledTime =
        parseDate(dose.scheduledAt)?.time

    val isLate =
        scheduledTime != null &&
                scheduledTime < now

    return when (status) {
        "TAKEN" -> {
            DoseVisualStatus(
                label = "ĐÃ UỐNG",
                icon = R.drawable.ic_check,
                foreground = colors.green,
                background = colors.greenLight
            )
        }

        "MISSED" -> {
            DoseVisualStatus(
                label = "BỎ LỠ",
                icon = R.drawable.ic_triangle_alert,
                foreground = colors.red,
                background = colors.redLight
            )
        }

        "SKIPPED" -> {
            DoseVisualStatus(
                label = "BỎ QUA",
                icon = R.drawable.ic_clock,
                foreground = colors.secondary,
                background = colors.neutral
            )
        }

        "SNOOZED" -> {
            DoseVisualStatus(
                label = "ĐÃ HOÃN",
                icon = R.drawable.ic_clock,
                foreground = colors.blue,
                background = colors.blueLight
            )
        }

        "PENDING" -> {
            if (isLate) {
                DoseVisualStatus(
                    label = "TRỄ GIỜ",
                    icon = R.drawable.ic_triangle_alert,
                    foreground = colors.red,
                    background = colors.redLight
                )
            } else {
                DoseVisualStatus(
                    label = "CHỜ UỐNG",
                    icon = R.drawable.ic_clock,
                    foreground = colors.amber,
                    background = colors.amberLight
                )
            }
        }

        else -> {
            DoseVisualStatus(
                label = "CHƯA RÕ",
                icon = R.drawable.ic_clock,
                foreground = colors.secondary,
                background = colors.neutral
            )
        }
    }
}

@Composable
private fun DateSelector(
    selectedDate: String,
    today: String,
    colors: DetailColors,
    enabled: Boolean,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onToday: () -> Unit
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
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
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
                    modifier = Modifier.size(22.dp)
                )
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(
                        enabled = enabled,
                        onClick = onToday
                    )
                    .padding(vertical = 10.dp),
                horizontalAlignment =
                    Alignment.CenterHorizontally,
                verticalArrangement =
                    Arrangement.spacedBy(3.dp)
            ) {
                Row(
                    verticalAlignment =
                        Alignment.CenterVertically,
                    horizontalArrangement =
                        Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        painter = painterResource(
                            R.drawable.ic_calendar
                        ),
                        contentDescription = null,
                        tint = colors.primary,
                        modifier = Modifier.size(16.dp)
                    )

                    Text(
                        text = displayDate(selectedDate),
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.text
                    )
                }

                Text(
                    text = if (selectedDate == today) {
                        "Hôm nay"
                    } else {
                        "Chạm để về hôm nay"
                    },
                    fontSize = 11.sp,
                    color = colors.primary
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
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

@Composable
private fun DetailCard(
    colors: DetailColors,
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
            modifier = Modifier.padding(12.dp),
            verticalArrangement =
                Arrangement.spacedBy(10.dp),
            content = content
        )
    }
}

@Composable
private fun EmptyDoseCard(
    colors: DetailColors
) {
    DetailCard(colors = colors) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 20.dp),
            horizontalAlignment =
                Alignment.CenterHorizontally,
            verticalArrangement =
                Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                painter = painterResource(
                    R.drawable.ic_pill
                ),
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(38.dp)
            )

            Text(
                text = "Chưa có liều uống",
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                color = colors.text
            )

            Text(
                text = "Người thân chưa có dữ liệu liều uống được ghi nhận trong ngày này.",
                fontSize = 13.sp,
                color = colors.secondary,
                textAlign = TextAlign.Center
            )
        }
    }
}

@Composable
private fun DetailLoadingSkeleton(
    colors: DetailColors
) {
    val transition = rememberInfiniteTransition(
        label = "familyDetailLoading"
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
        label = "familyDetailShimmer"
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
        start = Offset(
            offset,
            0f
        ),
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
        repeat(5) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = colors.surface,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(
                    1.dp,
                    colors.border
                )
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment =
                        Alignment.CenterVertically,
                    horizontalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .background(
                                brush,
                                RoundedCornerShape(12.dp)
                            )
                    )

                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement =
                            Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.85f)
                                .height(18.dp)
                                .background(
                                    brush,
                                    RoundedCornerShape(6.dp)
                                )
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.45f)
                                .height(13.dp)
                                .background(
                                    brush,
                                    RoundedCornerShape(6.dp)
                                )
                        )

                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.65f)
                                .height(12.dp)
                                .background(
                                    brush,
                                    RoundedCornerShape(6.dp)
                                )
                        )
                    }

                    Box(
                        modifier = Modifier
                            .width(58.dp)
                            .height(22.dp)
                            .background(
                                brush,
                                RoundedCornerShape(100.dp)
                            )
                    )
                }
            }
        }
    }
}

private fun translateDoseUnit(
    unit: String
): String {
    return when (unit.trim().uppercase()) {
        "TABLET" -> "viên"
        "CAPSULE" -> "viên nang"
        "SACHET" -> "gói"
        "ML" -> "ml"
        "DROP" -> "giọt"
        "DOSE" -> "liều"
        else -> unit
    }
}

private fun translateMealInstruction(
    value: String
): String {
    return when (value.trim().uppercase()) {
        "BEFORE_MEAL",
        "BEFORE_FOOD" -> "Trước bữa ăn"

        "AFTER_MEAL",
        "AFTER_FOOD" -> "Sau bữa ăn"

        "WITH_MEAL",
        "WITH_FOOD" -> "Cùng bữa ăn"

        "ANYTIME",
        "ANY_TIME" -> "Không phụ thuộc bữa ăn"

        else -> value
    }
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

            val parsed = parser.parse(normalized)

            if (parsed != null) {
                return parsed
            }
        } catch (_: Exception) {
        }
    }

    return null
}

private fun displayTime(
    value: String?
): String {
    val date = parseDate(value)
        ?: return "--:--"

    return SimpleDateFormat(
        "HH:mm",
        Locale.US
    ).apply {
        timeZone = VietnamZone
    }.format(date)
}