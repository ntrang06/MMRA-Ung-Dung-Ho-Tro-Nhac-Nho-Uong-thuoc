
package com.example.project_lttbd.notifications.sync

import android.content.Context
import android.util.Log
import com.example.project_lttbd.data.remote.DoseRepository
import com.example.project_lttbd.data.remote.FirebaseProvider
import com.example.project_lttbd.data.remote.ScheduleRepository
import com.example.project_lttbd.data.remote.dto.DoseActionDto
import com.example.project_lttbd.data.remote.dto.DoseResponseDto
import com.example.project_lttbd.data.remote.dto.DoseStatusDto
import com.example.project_lttbd.data.remote.dto.DoseUnitDto
import com.example.project_lttbd.notifications.NotificationHelper
import com.example.project_lttbd.notifications.alarm.MedicationAlarmScheduler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.text.ParsePosition
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

object MedicationReminderSync {

    private const val TAG = "MedicationReminderSync"

    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.IO
    )

    private val syncMutex = Mutex()

    private val demoDosePattern = Regex(
        """^medicine_0[123]\|\d{4}-\d{2}-\d{2}-\d{2}\|\d{1,4}$"""
    )

    private val oldDemoPattern = Regex(
        """^medicine_0[123]\|\d{4}-\d{2}-\d{2}\|\d{1,4}$"""
    )

    private val isoPattern = Regex(
        """^(\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2})(?:\.(\d{1,9}))?(Z|[+-]\d{2}:\d{2})?$"""
    )

    fun shouldScheduleDose(
        dose: DoseResponseDto
    ): Boolean {
        return dose.status == DoseStatusDto.PENDING
    }

    fun shouldCancelDose(
        dose: DoseResponseDto
    ): Boolean {
        return dose.status != DoseStatusDto.PENDING
    }

    fun isDemoDoseId(
        doseId: String
    ): Boolean {
        return demoDosePattern.matches(doseId) ||
                oldDemoPattern.matches(doseId)
    }

    fun parseIsoToMillis(
        isoString: String
    ): Long {
        val match = isoPattern.matchEntire(
            isoString.trim()
        ) ?: return 0L

        val dateTime = match.groupValues[1]

        val milliseconds = match.groupValues[2]
            .take(3)
            .padEnd(3, '0')

        val offset = match.groupValues[3]

        val normalized =
            "$dateTime.$milliseconds$offset"

        val format = SimpleDateFormat(
            if (offset.isEmpty()) {
                "yyyy-MM-dd'T'HH:mm:ss.SSS"
            } else {
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX"
            },
            Locale.ROOT
        ).apply {
            isLenient = false
            timeZone = TimeZone.getDefault()
        }

        val position = ParsePosition(0)

        val parsed = format.parse(
            normalized,
            position
        )

        return if (
            parsed != null &&
            position.index == normalized.length
        ) {
            parsed.time
        } else {
            0L
        }
    }

    fun clearDemoAlarms(
        context: Context,
        uid: String
    ): Int {
        if (uid.isBlank()) return 0

        val demoIds = MedicationAlarmScheduler
            .getScheduledDosesForUid(
                context,
                uid
            )
            .filter {
                isDemoDoseId(it)
            }

        demoIds.forEach { doseId ->
            MedicationAlarmScheduler.cancel(
                context,
                doseId
            )

            NotificationHelper.cancelNotification(
                context,
                doseId
            )
        }

        if (demoIds.isNotEmpty()) {
            Log.d(
                TAG,
                "Đã xóa ${demoIds.size} báo thức mẫu."
            )
        }

        return demoIds.size
    }

    // Tính thời điểm gửi thông báo.
    //
    // Lần đầu: giờ uống - số phút nhắc trước.
    // Nhắc lại: sử dụng nextReminderAt từ Backend.
    private fun calculateReminderTime(
        dose: DoseResponseDto,
        reminderMinutes: Int
    ): Long {
        val nextReminder = dose.nextReminderAt
            ?.takeIf { it.isNotBlank() }

        if (nextReminder != null) {
            return parseIsoToMillis(nextReminder)
        }

        val scheduledMillis = parseIsoToMillis(
            dose.scheduledAt
        )

        if (scheduledMillis <= 0L) {
            return 0L
        }

        return scheduledMillis -
                reminderMinutes.toLong() * 60_000L
    }

    // Được gọi từ Trang chủ, Lịch uống,
    // màn nhắc thuốc và đồng bộ nền.
    suspend fun syncDoses(
        context: Context,
        uid: String,
        doses: List<DoseResponseDto>,
        queryStartMillis: Long? = null,
        queryEndMillis: Long? = null
    ) {
        if (uid.isBlank()) return

        val appContext = context.applicationContext

        // Lấy cấu hình nhắc trước của từng lịch.
        // Không mặc định 0 phút khi API bị lỗi.
        val reminderMinutesBySchedule = try {
            val schedules = ScheduleRepository()
                .listSchedules()

            if (
                FirebaseProvider.auth.currentUser?.uid
                != uid
            ) {
                Log.w(
                    TAG,
                    "Tài khoản thay đổi, hủy đồng bộ."
                )
                return
            }

            schedules.associate {
                it.scheduleId to it.reminderMinutes
            }.also { reminders ->
                Log.d(
                    TAG,
                    "ĐÃ TẢI CẤU HÌNH NHẮC TRƯỚC | " +
                            "count=${reminders.size}"
                )
            }

        } catch (cancelled: CancellationException) {
            throw cancelled

        } catch (error: Exception) {
            Log.e(
                TAG,
                "Không tải được cấu hình nhắc trước. " +
                        "Giữ nguyên báo thức cũ.",
                error
            )
            return
        }

        clearDemoAlarms(appContext, uid)

        val now = System.currentTimeMillis()

        var scheduledCount = 0
        var cancelledCount = 0
        var pastPendingCount = 0
        var invalidCount = 0

        val uniqueDoses = doses.distinctBy {
            it.doseId
        }

        for (dose in uniqueDoses) {

            if (
                FirebaseProvider.auth.currentUser?.uid
                != uid
            ) {
                Log.w(
                    TAG,
                    "Tài khoản thay đổi khi đặt báo thức."
                )
                return
            }

            if (isDemoDoseId(dose.doseId)) {
                continue
            }

            // Liều đã uống, bỏ qua hoặc bị hủy:
            // không cần thông báo nữa.
            if (shouldCancelDose(dose)) {

                MedicationAlarmScheduler.cancel(
                    appContext,
                    dose.doseId
                )

                NotificationHelper.cancelNotification(
                    appContext,
                    dose.doseId
                )

                cancelledCount++
                continue
            }

            if (!shouldScheduleDose(dose)) {
                continue
            }

            val reminderMinutes =
                reminderMinutesBySchedule[dose.scheduleId]

            if (reminderMinutes == null) {
                Log.w(
                    TAG,
                    "Không tìm thấy cấu hình lịch | " +
                            "scheduleId=${dose.scheduleId}"
                )

                invalidCount++
                continue
            }

            if (
                reminderMinutes !in listOf(
                    0, 5, 10, 15, 30
                )
            ) {
                Log.w(
                    TAG,
                    "Số phút nhắc trước không hợp lệ: " +
                            reminderMinutes
                )

                invalidCount++
                continue
            }

            val triggerMillis =
                calculateReminderTime(
                    dose,
                    reminderMinutes
                )

            if (triggerMillis <= 0L) {
                Log.w(
                    TAG,
                    "Không tính được giờ nhắc | " +
                            "doseId=${dose.doseId} | " +
                            "scheduledAt=${dose.scheduledAt}"
                )

                invalidCount++
                continue
            }

            val isSnooze =
                !dose.nextReminderAt.isNullOrBlank()

            Log.d(
                TAG,
                "TÍNH GIỜ NHẮC | " +
                        "doseId=${dose.doseId} | " +
                        "scheduledAt=${dose.scheduledAt} | " +
                        "reminderMinutes=$reminderMinutes | " +
                        "isSnooze=$isSnooze | " +
                        "triggerAt=$triggerMillis | " +
                        "remainingSeconds=" +
                        ((triggerMillis - now) / 1000L)
            )

            if (triggerMillis <= now) {

                // Nếu giờ nhắc trước đã qua,
                // không tự đặt lại báo thức
                // vào giờ uống ban đầu.
                pastPendingCount++

                Log.d(
                    TAG,
                    "Giờ nhắc đã qua | " +
                            "doseId=${dose.doseId} | " +
                            "reminderMinutes=$reminderMinutes"
                )

                continue
            }

            val medicineName =
                medicineLabel(dose)

            val message = listOf(
                "Uống ${quantityLabel(dose)}",
                dose.mealInstruction.trim()
            ).filter {
                it.isNotBlank()
            }.joinToString(". ")

            MedicationAlarmScheduler.schedule(
                context = appContext,
                uid = uid,
                doseId = dose.doseId,
                triggerAtMillis = triggerMillis,
                title =
                    "Đến giờ uống thuốc: $medicineName",
                message = message,
                medicineName = medicineName
            )

            scheduledCount++

            Log.d(
                TAG,
                "ĐÃ XỬ LÝ NHẮC THUỐC | " +
                        "doseId=${dose.doseId} | " +
                        "minutesBefore=$reminderMinutes | " +
                        "isSnooze=$isSnooze"
            )
        }

        // Không xóa báo thức chỉ vì chúng
        // không nằm trong kết quả API hiện tại.
        //
        // Trang chủ và màn Lịch uống có thể
        // chỉ tải dữ liệu của một ngày.
        //
        // Khi Backend xác nhận liều không còn
        // PENDING, báo thức được hủy ở trên.

        Log.d(
            TAG,
            "ĐỒNG BỘ HOÀN TẤT | " +
                    "fetched=${uniqueDoses.size} | " +
                    "scheduled=$scheduledCount | " +
                    "cancelled=$cancelledCount | " +
                    "pastPending=$pastPendingCount | " +
                    "invalid=$invalidCount | " +
                    "rangeStart=$queryStartMillis | " +
                    "rangeEnd=$queryEndMillis"
        )
    }

    fun triggerBackgroundResync(
        context: Context,
        uid: String
    ) {
        if (uid.isBlank()) return

        val appContext = context.applicationContext

        scope.launch {
            syncMutex.withLock {

                val currentUid =
                    FirebaseProvider.auth.currentUser?.uid

                if (currentUid != uid) {
                    Log.w(
                        TAG,
                        "Tài khoản đã thay đổi, bỏ qua."
                    )
                    return@withLock
                }

                val repository = DoseRepository()

                val formatter = SimpleDateFormat(
                    "yyyy-MM-dd",
                    Locale.ROOT
                )

                val calendar = Calendar.getInstance()

                val today = formatter.format(
                    calendar.time
                )

                calendar.add(
                    Calendar.DAY_OF_YEAR,
                    1
                )

                val tomorrow = formatter.format(
                    calendar.time
                )

                Log.d(
                    TAG,
                    "BẮT ĐẦU ĐỒNG BỘ BÁO THỨC | " +
                            "today=$today | " +
                            "tomorrow=$tomorrow"
                )

                // Ưu tiên tải các liều hôm nay.
                // Thử lại khi API lỗi hoặc trả về rỗng.

                var todaySynced = false

                for (attempt in 1..3) {

                    if (
                        FirebaseProvider.auth.currentUser?.uid
                        != uid
                    ) {
                        return@withLock
                    }

                    try {
                        val todayDoses =
                            repository.listDoses(today)

                        Log.d(
                            TAG,
                            "TẢI LIỀU HÔM NAY | " +
                                    "attempt=$attempt | " +
                                    "count=${todayDoses.size}"
                        )

                        syncDoses(
                            context = appContext,
                            uid = uid,
                            doses = todayDoses
                        )

                        if (todayDoses.isNotEmpty()) {
                            todaySynced = true
                            break
                        }

                        if (attempt == 3) {
                            todaySynced = true
                        }

                    } catch (
                        cancelled: CancellationException
                    ) {
                        throw cancelled

                    } catch (error: Exception) {
                        Log.e(
                            TAG,
                            "Đồng bộ hôm nay lỗi | " +
                                    "attempt=$attempt",
                            error
                        )
                    }

                    if (attempt < 3) {
                        delay(1500L)
                    }
                }

                if (!todaySynced) {
                    Log.w(
                        TAG,
                        "Không tải được liều hôm nay. " +
                                "Giữ nguyên báo thức."
                    )
                }

                if (
                    FirebaseProvider.auth.currentUser?.uid
                    != uid
                ) {
                    return@withLock
                }

                // Đồng bộ ngày mai riêng.
                // Lỗi ngày mai không làm mất
                // báo thức của ngày hôm nay.

                try {
                    val tomorrowDoses =
                        repository.listDoses(tomorrow)

                    syncDoses(
                        context = appContext,
                        uid = uid,
                        doses = tomorrowDoses
                    )

                    Log.d(
                        TAG,
                        "ĐỒNG BỘ NGÀY MAI | " +
                                "count=${tomorrowDoses.size}"
                    )

                } catch (
                    cancelled: CancellationException
                ) {
                    throw cancelled

                } catch (error: Exception) {
                    Log.e(
                        TAG,
                        "Không đồng bộ được ngày mai. " +
                                "Giữ nguyên báo thức.",
                        error
                    )
                }

                Log.d(
                    TAG,
                    "KẾT THÚC ĐỒNG BỘ BÁO THỨC"
                )
            }
        }
    }

    fun onDoseAction(
        context: Context,
        doseId: String,
        action: DoseActionDto? = null
    ) {
        if (doseId.isBlank()) return

        MedicationAlarmScheduler.cancel(
            context,
            doseId
        )

        NotificationHelper.cancelNotification(
            context,
            doseId
        )

        Log.d(
            TAG,
            "Đã hủy nhắc sau thao tác: " +
                    "doseId=$doseId, action=$action"
        )
    }

    // Giữ hàm cũ để không ảnh hưởng
    // những nơi đang gọi trực tiếp.
    fun scheduleRawDose(
        context: Context,
        uid: String,
        doseId: String,
        scheduledAtMillis: Long,
        medicineName: String,
        quantityText: String,
        mealInstruction: String
    ) {
        if (
            uid.isBlank() ||
            doseId.isBlank() ||
            isDemoDoseId(doseId) ||
            scheduledAtMillis <=
            System.currentTimeMillis()
        ) {
            return
        }

        val message = listOf(
            quantityText.trim(),
            mealInstruction.trim()
        ).filter {
            it.isNotBlank()
        }.joinToString(". ")

        MedicationAlarmScheduler.schedule(
            context = context,
            uid = uid,
            doseId = doseId,
            triggerAtMillis =
                scheduledAtMillis,
            title =
                "Đến giờ uống thuốc: $medicineName",
            message = message,
            medicineName = medicineName
        )
    }

    private fun quantityLabel(
        dose: DoseResponseDto
    ): String {
        val quantity = dose.doseQuantity
            .trim()
            .replace(',', '.')
            .toBigDecimalOrNull()
            ?.stripTrailingZeros()
            ?.toPlainString()
            ?.replace('.', ',')
            ?: dose.doseQuantity.trim()

        val unit = when (dose.doseUnit) {
            DoseUnitDto.TABLET -> "viên"
            DoseUnitDto.SACHET -> "gói"
            DoseUnitDto.ML -> "ml"
            DoseUnitDto.DROP -> "giọt"
            DoseUnitDto.DOSE -> "liều"
        }

        return "$quantity $unit"
    }

    private fun medicineLabel(
        dose: DoseResponseDto
    ): String {
        val snapshot = dose.medicineSnapshot

        val strength = if (
            snapshot.strength.isBlank()
        ) {
            ""
        } else {
            listOf(
                snapshot.strength.trim(),
                snapshot.strengthUnit.trim()
            ).filter {
                it.isNotBlank()
            }.joinToString(" ")
        }

        return listOf(
            snapshot.medicineName.trim(),
            strength
        ).filter {
            it.isNotBlank()
        }.joinToString(" ").ifBlank {
            "Thuốc"
        }
    }
}