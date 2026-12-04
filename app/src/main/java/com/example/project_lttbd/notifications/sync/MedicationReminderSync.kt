package com.example.project_lttbd.notifications.sync

import android.content.Context
import android.util.Log
import com.example.project_lttbd.data.account.AccountSession
import com.example.project_lttbd.data.account.AccountSessionManager
import com.example.project_lttbd.data.remote.DoseRepository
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

    /**
     * Ngăn các lần đồng bộ nền chạy chồng lên nhau.
     */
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

    // -------------------------------------------------------------------------
    // SESSION
    // -------------------------------------------------------------------------

    /**
     * Chỉ cho phép đồng bộ khi:
     * - UID trong session đúng với UID yêu cầu.
     * - Firebase Auth của session vẫn đăng nhập UID đó.
     * - Session vẫn là tài khoản đang hoạt động.
     */
    private fun isSessionActive(
        session: AccountSession,
        uid: String
    ): Boolean {
        if (uid.isBlank() || session.uid != uid) {
            return false
        }

        if (session.auth.currentUser?.uid != uid) {
            return false
        }

        return AccountSessionManager.isActiveSession(
            session.firebaseApp.name,
            uid
        )
    }

    /**
     * Lấy session của UID và xác nhận UID đó đang là tài khoản hoạt động.
     *
     * Không dùng FirebaseProvider.auth vì ứng dụng hỗ trợ nhiều Firebase session.
     */
    private fun getActiveSessionForUid(
        uid: String
    ): AccountSession? {
        if (uid.isBlank()) return null

        val session = AccountSessionManager.getSessionByUid(uid)
            ?: return null

        return session.takeIf {
            isSessionActive(it, uid)
        }
    }

    // -------------------------------------------------------------------------
    // DOSE RULES
    // -------------------------------------------------------------------------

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

    // -------------------------------------------------------------------------
    // DATE PARSING
    // -------------------------------------------------------------------------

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

        val normalized = "$dateTime.$milliseconds$offset"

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

    // -------------------------------------------------------------------------
    // DEMO ALARMS
    // -------------------------------------------------------------------------

    /**
     * Chỉ xóa báo thức mẫu của UID đang hoạt động.
     */
    fun clearDemoAlarms(
        context: Context,
        uid: String
    ): Int {
        val session = getActiveSessionForUid(uid)
            ?: run {
                Log.w(
                    TAG,
                    "Không xóa báo thức mẫu vì session không hoạt động. uid=$uid"
                )
                return 0
            }

        return clearDemoAlarms(
            context = context,
            session = session
        )
    }

    /**
     * Phiên bản nhận session để tránh lấy nhầm tài khoản.
     */
    private fun clearDemoAlarms(
        context: Context,
        session: AccountSession
    ): Int {
        val uid = session.uid

        if (!isSessionActive(session, uid)) {
            return 0
        }

        val demoIds = MedicationAlarmScheduler
            .getScheduledDosesForUid(
                context,
                uid
            )
            .filter {
                isDemoDoseId(it)
            }

        var cancelledCount = 0

        demoIds.forEach { doseId ->

            // Kiểm tra lại trước từng thao tác.
            if (!isSessionActive(session, uid)) {
                Log.w(
                    TAG,
                    "Session thay đổi khi xóa báo thức mẫu. uid=$uid"
                )
                return@forEach
            }

            MedicationAlarmScheduler.cancel(
                context,
                uid,
                doseId
            )

            NotificationHelper.cancelNotification(
                context,
                uid,
                doseId
            )

            cancelledCount++
        }

        if (cancelledCount > 0) {
            Log.d(
                TAG,
                "Đã xóa $cancelledCount báo thức mẫu của UID=$uid."
            )
        }

        return cancelledCount
    }

    // -------------------------------------------------------------------------
    // REMINDER TIME
    // -------------------------------------------------------------------------

    /**
     * Lần đầu:
     * giờ uống - số phút nhắc trước.
     *
     * Nhắc lại:
     * sử dụng nextReminderAt từ Backend.
     */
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

    // -------------------------------------------------------------------------
    // SYNC FROM UID
    // -------------------------------------------------------------------------

    /**
     * Hàm tương thích với các màn hình hiện tại.
     *
     * Chỉ tiếp tục nếu UID truyền vào thuộc session đang hoạt động.
     */
    suspend fun syncDoses(
        context: Context,
        uid: String,
        doses: List<DoseResponseDto>,
        queryStartMillis: Long? = null,
        queryEndMillis: Long? = null
    ) {
        val session = getActiveSessionForUid(uid)
            ?: run {
                Log.w(
                    TAG,
                    "Bỏ qua đồng bộ vì UID không có session hoạt động. uid=$uid"
                )
                return
            }

        syncDoses(
            context = context,
            session = session,
            doses = doses,
            queryStartMillis = queryStartMillis,
            queryEndMillis = queryEndMillis
        )
    }

    // -------------------------------------------------------------------------
    // SYNC WITH EXPLICIT SESSION
    // -------------------------------------------------------------------------

    /**
     * Phiên bản chính: mọi request và thao tác báo thức đều gắn với session cụ thể.
     */
    suspend fun syncDoses(
        context: Context,
        session: AccountSession,
        doses: List<DoseResponseDto>,
        queryStartMillis: Long? = null,
        queryEndMillis: Long? = null
    ) {
        val uid = session.uid

        if (!isSessionActive(session, uid)) {
            Log.w(
                TAG,
                "Bỏ qua đồng bộ vì session không còn hoạt động. uid=$uid"
            )
            return
        }

        val appContext = context.applicationContext

        // Lấy cấu hình nhắc trước của từng lịch bằng đúng session.
        // Không mặc định 0 phút khi API bị lỗi.
        val reminderMinutesBySchedule = try {
            val schedules = ScheduleRepository()
                .listSchedules(session)

            if (!isSessionActive(session, uid)) {
                Log.w(
                    TAG,
                    "Session thay đổi sau khi tải danh sách lịch. uid=$uid"
                )
                return
            }

            schedules.associate {
                it.scheduleId to it.reminderMinutes
            }.also { reminders ->
                Log.d(
                    TAG,
                    "ĐÃ TẢI CẤU HÌNH NHẮC TRƯỚC | " +
                            "uid=$uid | count=${reminders.size}"
                )
            }

        } catch (cancelled: CancellationException) {
            throw cancelled

        } catch (error: Exception) {
            Log.e(
                TAG,
                "Không tải được cấu hình nhắc trước. " +
                        "Giữ nguyên báo thức cũ. uid=$uid",
                error
            )
            return
        }

        if (!isSessionActive(session, uid)) {
            return
        }

        clearDemoAlarms(
            context = appContext,
            session = session
        )

        val now = System.currentTimeMillis()

        var scheduledCount = 0
        var cancelledCount = 0
        var pastPendingCount = 0
        var invalidCount = 0

        val uniqueDoses = doses.distinctBy {
            it.doseId
        }

        for (dose in uniqueDoses) {

            // Không cho một tác vụ cũ tiếp tục thao tác
            // sau khi người dùng chuyển tài khoản.
            if (!isSessionActive(session, uid)) {
                Log.w(
                    TAG,
                    "Session thay đổi khi đồng bộ liều thuốc. uid=$uid"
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
                    uid,
                    dose.doseId
                )

                NotificationHelper.cancelNotification(
                    appContext,
                    uid,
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
                            "uid=$uid | scheduleId=${dose.scheduleId}"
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
                            "$reminderMinutes | uid=$uid"
                )

                invalidCount++
                continue
            }

            val triggerMillis = calculateReminderTime(
                dose,
                reminderMinutes
            )

            if (triggerMillis <= 0L) {
                Log.w(
                    TAG,
                    "Không tính được giờ nhắc | " +
                            "uid=$uid | " +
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
                        "uid=$uid | " +
                        "doseId=${dose.doseId} | " +
                        "scheduledAt=${dose.scheduledAt} | " +
                        "reminderMinutes=$reminderMinutes | " +
                        "isSnooze=$isSnooze | " +
                        "triggerAt=$triggerMillis | " +
                        "remainingSeconds=${(triggerMillis - now) / 1000L}"
            )

            if (triggerMillis <= now) {

                // Nếu giờ nhắc trước đã qua,
                // không tự đặt lại báo thức vào giờ uống ban đầu.
                pastPendingCount++

                Log.d(
                    TAG,
                    "Giờ nhắc đã qua | " +
                            "uid=$uid | " +
                            "doseId=${dose.doseId} | " +
                            "reminderMinutes=$reminderMinutes"
                )

                continue
            }

            val medicineName = medicineLabel(dose)

            val message = listOf(
                "Uống ${quantityLabel(dose)}",
                dose.mealInstruction.trim()
            ).filter {
                it.isNotBlank()
            }.joinToString(". ")

            // Kiểm tra session ngay trước khi đặt báo thức.
            if (!isSessionActive(session, uid)) {
                Log.w(
                    TAG,
                    "Session thay đổi trước khi đặt báo thức. uid=$uid"
                )
                return
            }

            MedicationAlarmScheduler.schedule(
                context = appContext,
                uid = uid,
                doseId = dose.doseId,
                triggerAtMillis = triggerMillis,
                title = "Đến giờ uống thuốc: $medicineName",
                message = message,
                medicineName = medicineName
            )

            scheduledCount++

            Log.d(
                TAG,
                "ĐÃ XỬ LÝ NHẮC THUỐC | " +
                        "uid=$uid | " +
                        "doseId=${dose.doseId} | " +
                        "minutesBefore=$reminderMinutes | " +
                        "isSnooze=$isSnooze"
            )
        }

        // Không xóa báo thức chỉ vì chúng không nằm trong kết quả API hiện tại.
        // Trang chủ và màn Lịch uống có thể chỉ tải dữ liệu của một ngày.
        // Khi Backend xác nhận liều không còn PENDING, báo thức được hủy ở trên.

        Log.d(
            TAG,
            "ĐỒNG BỘ HOÀN TẤT | " +
                    "uid=$uid | " +
                    "fetched=${uniqueDoses.size} | " +
                    "scheduled=$scheduledCount | " +
                    "cancelled=$cancelledCount | " +
                    "pastPending=$pastPendingCount | " +
                    "invalid=$invalidCount | " +
                    "rangeStart=$queryStartMillis | " +
                    "rangeEnd=$queryEndMillis"
        )
    }

    // -------------------------------------------------------------------------
    // BACKGROUND RESYNC
    // -------------------------------------------------------------------------

    /**
     * Hàm tương thích với nơi gọi hiện tại, ví dụ MedicationBootReceiver.
     */
    fun triggerBackgroundResync(
        context: Context,
        uid: String
    ) {
        val session = getActiveSessionForUid(uid)
            ?: run {
                Log.w(
                    TAG,
                    "Bỏ qua đồng bộ nền vì UID không có session hoạt động. uid=$uid"
                )
                return
            }

        triggerBackgroundResync(
            context = context,
            session = session
        )
    }

    /**
     * Phiên bản chính nhận session cụ thể.
     */
    fun triggerBackgroundResync(
        context: Context,
        session: AccountSession
    ) {
        val uid = session.uid

        if (!isSessionActive(session, uid)) {
            Log.w(
                TAG,
                "Không bắt đầu đồng bộ nền vì session không hoạt động. uid=$uid"
            )
            return
        }

        val appContext = context.applicationContext

        scope.launch {
            syncMutex.withLock {

                if (!isSessionActive(session, uid)) {
                    Log.w(
                        TAG,
                        "Session đã thay đổi trước khi đồng bộ nền. uid=$uid"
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
                            "uid=$uid | " +
                            "today=$today | tomorrow=$tomorrow"
                )

                // -------------------------------------------------------------
                // 1. Ưu tiên tải các liều hôm nay.
                // -------------------------------------------------------------

                var todaySynced = false

                for (attempt in 1..3) {

                    if (!isSessionActive(session, uid)) {
                        Log.w(
                            TAG,
                            "Session thay đổi khi tải liều hôm nay. uid=$uid"
                        )
                        return@withLock
                    }

                    try {
                        val todayDoses = repository.listDoses(
                            today,
                            session
                        )

                        if (!isSessionActive(session, uid)) {
                            return@withLock
                        }

                        Log.d(
                            TAG,
                            "TẢI LIỀU HÔM NAY | " +
                                    "uid=$uid | " +
                                    "attempt=$attempt | " +
                                    "count=${todayDoses.size}"
                        )

                        syncDoses(
                            context = appContext,
                            session = session,
                            doses = todayDoses
                        )

                        if (!isSessionActive(session, uid)) {
                            return@withLock
                        }

                        if (todayDoses.isNotEmpty()) {
                            todaySynced = true
                            break
                        }

                        if (attempt == 3) {
                            todaySynced = true
                        }

                    } catch (cancelled: CancellationException) {
                        throw cancelled

                    } catch (error: Exception) {
                        Log.e(
                            TAG,
                            "Đồng bộ hôm nay lỗi | " +
                                    "uid=$uid | attempt=$attempt",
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
                                "Giữ nguyên báo thức. uid=$uid"
                    )
                }

                if (!isSessionActive(session, uid)) {
                    return@withLock
                }

                // -------------------------------------------------------------
                // 2. Đồng bộ ngày mai riêng.
                // -------------------------------------------------------------

                try {
                    val tomorrowDoses = repository.listDoses(
                        tomorrow,
                        session
                    )

                    if (!isSessionActive(session, uid)) {
                        return@withLock
                    }

                    syncDoses(
                        context = appContext,
                        session = session,
                        doses = tomorrowDoses
                    )

                    Log.d(
                        TAG,
                        "ĐỒNG BỘ NGÀY MAI | " +
                                "uid=$uid | count=${tomorrowDoses.size}"
                    )

                } catch (cancelled: CancellationException) {
                    throw cancelled

                } catch (error: Exception) {
                    Log.e(
                        TAG,
                        "Không đồng bộ được ngày mai. " +
                                "Giữ nguyên báo thức. uid=$uid",
                        error
                    )
                }

                Log.d(
                    TAG,
                    "KẾT THÚC ĐỒNG BỘ BÁO THỨC | uid=$uid"
                )
            }
        }
    }

    // -------------------------------------------------------------------------
    // DOSE ACTION
    // -------------------------------------------------------------------------

    /**
     * Phiên bản chính: truyền rõ UID của liều thuốc.
     */
    fun onDoseAction(
        context: Context,
        uid: String,
        doseId: String,
        action: DoseActionDto? = null
    ) {
        if (uid.isBlank() || doseId.isBlank()) return

        val session = getActiveSessionForUid(uid)
            ?: run {
                Log.w(
                    TAG,
                    "Không hủy nhắc thuốc vì session không hoạt động. uid=$uid"
                )
                return
            }

        if (!isSessionActive(session, uid)) {
            return
        }

        MedicationAlarmScheduler.cancel(
            context,
            uid,
            doseId
        )

        NotificationHelper.cancelNotification(
            context,
            uid,
            doseId
        )

        Log.d(
            TAG,
            "Đã hủy nhắc sau thao tác | " +
                    "uid=$uid | doseId=$doseId | action=$action"
        )
    }

    /**
     * Tương thích với nơi gọi cũ chưa truyền UID.
     *
     * Chỉ xử lý theo UID của session đang hoạt động.
     */
    @Deprecated("Use onDoseAction(context, uid, doseId, action)")
    fun onDoseAction(
        context: Context,
        doseId: String,
        action: DoseActionDto? = null
    ) {
        if (doseId.isBlank()) return

        val session = AccountSessionManager.getActiveSession()
        val uid = session.auth.currentUser?.uid
            ?: return

        onDoseAction(
            context = context,
            uid = uid,
            doseId = doseId,
            action = action
        )
    }

    // -------------------------------------------------------------------------
    // RAW DOSE SCHEDULING
    // -------------------------------------------------------------------------

    /**
     * Giữ hàm cũ để không ảnh hưởng các nơi đang gọi trực tiếp.
     *
     * Chỉ đặt báo thức nếu UID vẫn là session đang hoạt động.
     */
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
            scheduledAtMillis <= System.currentTimeMillis()
        ) {
            return
        }

        val session = getActiveSessionForUid(uid)
            ?: run {
                Log.w(
                    TAG,
                    "Không đặt báo thức vì session không hoạt động. uid=$uid"
                )
                return
            }

        if (!isSessionActive(session, uid)) {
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
            triggerAtMillis = scheduledAtMillis,
            title = "Đến giờ uống thuốc: $medicineName",
            message = message,
            medicineName = medicineName
        )
    }

    // -------------------------------------------------------------------------
    // DISPLAY HELPERS
    // -------------------------------------------------------------------------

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

        val strength = if (snapshot.strength.isBlank()) {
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