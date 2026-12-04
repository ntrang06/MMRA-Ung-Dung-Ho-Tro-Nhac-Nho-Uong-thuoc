
package com.example.project_lttbd.notifications.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.util.Log
import org.json.JSONObject
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

object MedicationAlarmScheduler {

    private const val TAG = "MedicationAlarmSched"

    private const val PREFS_NAME =
        "mmra_scheduled_doses_prefs"

    private const val PAYLOAD_PREFIX =
        "alarm_payload_"

    private const val DOSES_PREFIX = "doses_"

    const val ACTION_MEDICATION_ALARM =
        "com.example.project_lttbd.ACTION_MEDICATION_ALARM"

    const val EXTRA_UID = "extra_alarm_uid"
    const val EXTRA_DOSE_ID = "extra_alarm_dose_id"
    const val EXTRA_TITLE = "extra_alarm_title"
    const val EXTRA_MESSAGE = "extra_alarm_message"
    const val EXTRA_MEDICINE_NAME = "extra_alarm_medicine_name"

    private val apiDosePattern =
        Regex("^[0-9a-f]{64}$")

    private val demoDosePattern = Regex(
        """^medicine_0[123]\|\d{4}-\d{2}-\d{2}\|\d{1,4}$"""
    )

    private data class SavedAlarm(
        val uid: String,
        val doseId: String,
        val triggerAtMillis: Long,
        val title: String,
        val message: String,
        val medicineName: String
    )

    private val scheduledInProcess =
        ConcurrentHashMap<String, String>()

    private fun sha256(value: String): String {
        return MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    private fun alarmKey(
        uid: String,
        doseId: String
    ): String = "$uid|$doseId"

    private fun payloadKey(
        uid: String,
        doseId: String
    ): String {
        return PAYLOAD_PREFIX +
                sha256(alarmKey(uid, doseId))
    }

    private fun alarmSignature(
        alarm: SavedAlarm,
        exact: Boolean
    ): String {
        return listOf(
            alarm.triggerAtMillis,
            alarm.title,
            alarm.message,
            alarm.medicineName,
            exact
        ).joinToString("|")
    }

    private fun formatTime(
        millis: Long
    ): String {
        return SimpleDateFormat(
            "dd/MM/yyyy HH:mm:ss",
            Locale.getDefault()
        ).format(Date(millis))
    }

    fun canScheduleExactAlarms(
        context: Context
    ): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val manager = context.getSystemService(
                Context.ALARM_SERVICE
            ) as? AlarmManager

            return manager?.canScheduleExactAlarms() == true
        }

        return true
    }

    fun openExactAlarmSettings(
        context: Context
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val intent = Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse("package:${context.packageName}")
                ).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }

                context.startActivity(intent)
            } catch (error: Exception) {
                Log.e(
                    TAG,
                    "Không mở được cài đặt báo thức.",
                    error
                )
            }
        }
    }

    /**
     * Giữ hàm cũ để tương thích với các nơi đang sử dụng.
     * Không dùng hàm này cho luồng mới vì doseId có thể trùng
     * giữa các tài khoản.
     */
    fun requestCodeForDose(
        doseId: String
    ): Int {
        return safeRequestCode(doseId)
    }

    /**
     * RequestCode được tạo từ cả UID và doseId.
     */
    fun requestCodeForDose(
        uid: String,
        doseId: String
    ): Int {
        return safeRequestCode(alarmKey(uid, doseId))
    }

    private fun safeRequestCode(
        value: String
    ): Int {
        val hash = value.hashCode()

        return if (hash == Int.MIN_VALUE) {
            0
        } else {
            kotlin.math.abs(hash)
        }
    }

    fun isValidScheduleTime(
        triggerAtMillis: Long,
        nowMillis: Long = System.currentTimeMillis()
    ): Boolean {
        return triggerAtMillis > nowMillis
    }

    fun computeSnoozeTriggerMillis(
        nowMillis: Long,
        snoozeMinutes: Int
    ): Long {
        return nowMillis + snoozeMinutes * 60_000L
    }

    private fun createAlarmIntent(
        context: Context,
        alarm: SavedAlarm
    ): Intent {
        return Intent(
            context,
            MedicationAlarmReceiver::class.java
        ).apply {
            action = ACTION_MEDICATION_ALARM

            // Phân biệt PendingIntent giữa các tài khoản.
            data = Uri.parse(
                "mmra://alarm/${Uri.encode(alarm.uid)}/" +
                        Uri.encode(alarm.doseId)
            )

            putExtra(EXTRA_UID, alarm.uid)
            putExtra(EXTRA_DOSE_ID, alarm.doseId)
            putExtra(EXTRA_TITLE, alarm.title)
            putExtra(EXTRA_MESSAGE, alarm.message)
            putExtra(
                EXTRA_MEDICINE_NAME,
                alarm.medicineName
            )
        }
    }

    private fun createPendingIntent(
        context: Context,
        alarm: SavedAlarm
    ): PendingIntent {
        return PendingIntent.getBroadcast(
            context,
            requestCodeForDose(
                alarm.uid,
                alarm.doseId
            ),
            createAlarmIntent(context, alarm),
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )
    }

    @Synchronized
    fun scheduleSnooze(
        context: Context,
        uid: String,
        doseId: String,
        snoozeMinutes: Int,
        title: String,
        message: String,
        medicineName: String = "",
        nowMillis: Long = System.currentTimeMillis()
    ) {
        require(snoozeMinutes in setOf(5, 10, 15, 30)) {
            "Thời gian nhắc lại không hợp lệ."
        }

        schedule(
            context = context,
            uid = uid,
            doseId = doseId,
            triggerAtMillis = computeSnoozeTriggerMillis(
                nowMillis,
                snoozeMinutes
            ),
            title = title,
            message = message,
            medicineName = medicineName
        )
    }

    @Synchronized
    fun schedule(
        context: Context,
        uid: String,
        doseId: String,
        triggerAtMillis: Long,
        title: String,
        message: String,
        medicineName: String = ""
    ) {
        scheduleSavedAlarm(
            context = context,
            alarm = SavedAlarm(
                uid = uid,
                doseId = doseId,
                triggerAtMillis = triggerAtMillis,
                title = title,
                message = message,
                medicineName = medicineName
            ),
            force = false
        )
    }

    private fun scheduleSavedAlarm(
        context: Context,
        alarm: SavedAlarm,
        force: Boolean
    ): Boolean {
        if (
            alarm.uid.isBlank() ||
            alarm.doseId.isBlank()
        ) {
            Log.w(
                TAG,
                "Không đặt báo thức: UID hoặc doseId rỗng."
            )
            return false
        }

        val now = System.currentTimeMillis()

        if (
            !isValidScheduleTime(
                alarm.triggerAtMillis,
                now
            )
        ) {
            Log.d(
                TAG,
                "Bỏ qua báo thức quá hạn: " +
                        "uid=${alarm.uid}, " +
                        "doseId=${alarm.doseId}, " +
                        "time=${formatTime(alarm.triggerAtMillis)}"
            )
            return false
        }

        if (demoDosePattern.matches(alarm.doseId)) {
            cancel(
                context,
                alarm.uid,
                alarm.doseId
            )
            return false
        }

        val manager = context.getSystemService(
            Context.ALARM_SERVICE
        ) as? AlarmManager ?: run {
            Log.e(TAG, "Không tìm thấy AlarmManager.")
            return false
        }

        val exact = canScheduleExactAlarms(context)

        val key = alarmKey(
            alarm.uid,
            alarm.doseId
        )

        val signature = alarmSignature(
            alarm,
            exact
        )

        if (!force && scheduledInProcess[key] == signature) {
            Log.d(
                TAG,
                "Bỏ qua báo thức trùng trong tiến trình: " +
                        "uid=${alarm.uid}, doseId=${alarm.doseId}"
            )
            return true
        }

        return try {
            val pendingIntent = createPendingIntent(
                context,
                alarm
            )

            if (exact) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    manager.setExactAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        alarm.triggerAtMillis,
                        pendingIntent
                    )
                } else {
                    manager.setExact(
                        AlarmManager.RTC_WAKEUP,
                        alarm.triggerAtMillis,
                        pendingIntent
                    )
                }
            } else {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    manager.setAndAllowWhileIdle(
                        AlarmManager.RTC_WAKEUP,
                        alarm.triggerAtMillis,
                        pendingIntent
                    )
                } else {
                    manager.set(
                        AlarmManager.RTC_WAKEUP,
                        alarm.triggerAtMillis,
                        pendingIntent
                    )
                }

                Log.w(
                    TAG,
                    "EXACT_ALARM chưa được cấp. " +
                            "Báo thức có thể đến muộn: " +
                            "doseId=${alarm.doseId}"
                )
            }

            saveAlarm(context, alarm)

            scheduledInProcess[key] = signature

            Log.d(
                TAG,
                "ĐẶT BÁO THỨC THÀNH CÔNG | " +
                        "uid=${alarm.uid} | " +
                        "doseId=${alarm.doseId} | " +
                        "time=${formatTime(alarm.triggerAtMillis)} | " +
                        "exact=$exact | " +
                        "remainingSeconds=" +
                        ((alarm.triggerAtMillis - now) / 1000L)
            )

            true
        } catch (error: Exception) {
            scheduledInProcess.remove(key)

            Log.e(
                TAG,
                "ĐẶT BÁO THỨC THẤT BẠI: " +
                        "uid=${alarm.uid}, doseId=${alarm.doseId}",
                error
            )

            false
        }
    }

    /**
     * Hủy đúng báo thức của một tài khoản.
     */
    @Synchronized
    fun cancel(
        context: Context,
        uid: String,
        doseId: String
    ) {
        if (uid.isBlank() || doseId.isBlank()) return

        try {
            val manager = context.getSystemService(
                Context.ALARM_SERVICE
            ) as? AlarmManager

            val identityIntent = Intent(
                context,
                MedicationAlarmReceiver::class.java
            ).apply {
                action = ACTION_MEDICATION_ALARM
                data = Uri.parse(
                    "mmra://alarm/${Uri.encode(uid)}/" +
                            Uri.encode(doseId)
                )
            }

            val pendingIntent = PendingIntent.getBroadcast(
                context,
                requestCodeForDose(uid, doseId),
                identityIntent,
                PendingIntent.FLAG_NO_CREATE or
                        PendingIntent.FLAG_IMMUTABLE
            )

            pendingIntent?.let {
                manager?.cancel(it)
                it.cancel()
            }
        } catch (error: Exception) {
            Log.e(
                TAG,
                "Lỗi hủy báo thức: uid=$uid, doseId=$doseId",
                error
            )
        }

        val prefs = getPrefs(context)

        val ids = prefs.getStringSet(
            DOSES_PREFIX + uid,
            emptySet()
        ).orEmpty().toSet()

        prefs.edit()
            .remove(payloadKey(uid, doseId))
            .putStringSet(
                DOSES_PREFIX + uid,
                ids - doseId
            )
            .apply()

        scheduledInProcess.remove(
            alarmKey(uid, doseId)
        )

        Log.d(
            TAG,
            "ĐÃ HỦY BÁO THỨC | uid=$uid | doseId=$doseId"
        )
    }

    /**
     * Tương thích tạm thời với code cũ.
     *
     * Nếu cùng doseId thuộc nhiều tài khoản thì không hủy,
     * tránh vô tình hủy báo thức của tài khoản khác.
     */
    @Deprecated(
        message = "Hãy sử dụng cancel(context, uid, doseId)."
    )
    @Synchronized
    fun cancel(
        context: Context,
        doseId: String
    ) {
        if (doseId.isBlank()) return

        val prefs = getPrefs(context)

        val owners = prefs.all.keys
            .filter { it.startsWith(DOSES_PREFIX) }
            .flatMap { key ->
                val uid = key.removePrefix(DOSES_PREFIX)

                prefs.getStringSet(
                    key,
                    emptySet()
                ).orEmpty()
                    .filter { it == doseId }
                    .map { uid }
            }
            .distinct()

        if (owners.size != 1) {
            Log.w(
                TAG,
                "Không hủy báo thức không có UID hoặc " +
                        "có nhiều tài khoản cùng doseId=$doseId"
            )
            return
        }

        cancel(
            context,
            owners.single(),
            doseId
        )
    }

    @Synchronized
    fun cancelAll(
        context: Context,
        uid: String
    ) {
        if (uid.isBlank()) return

        getScheduledDosesForUid(
            context,
            uid
        ).forEach { doseId ->
            cancel(
                context,
                uid,
                doseId
            )
        }

        getPrefs(context).edit()
            .remove(DOSES_PREFIX + uid)
            .apply()
    }

    @Synchronized
    fun getScheduledDosesForUid(
        context: Context,
        uid: String
    ): Set<String> {
        if (uid.isBlank()) return emptySet()

        return getPrefs(context)
            .getStringSet(
                DOSES_PREFIX + uid,
                emptySet()
            )
            .orEmpty()
            .toSet()
    }

    @Synchronized
    fun getSavedAlarmTriggerMillis(
        context: Context,
        uid: String,
        doseId: String
    ): Long {
        return readAlarm(
            context,
            uid,
            doseId
        )?.triggerAtMillis ?: 0L
    }

    @Synchronized
    fun restoreSavedAlarms(
        context: Context,
        uid: String,
        nowMillis: Long = System.currentTimeMillis()
    ): Int {
        if (uid.isBlank()) return 0

        var restored = 0

        getScheduledDosesForUid(
            context,
            uid
        ).forEach { doseId ->

            if (!apiDosePattern.matches(doseId)) {
                return@forEach
            }

            val alarm = readAlarm(
                context,
                uid,
                doseId
            ) ?: return@forEach

            if (
                !isValidScheduleTime(
                    alarm.triggerAtMillis,
                    nowMillis
                )
            ) {
                cancel(
                    context,
                    uid,
                    doseId
                )
                return@forEach
            }

            if (
                scheduleSavedAlarm(
                    context,
                    alarm,
                    force = true
                )
            ) {
                restored++
            }
        }

        Log.d(
            TAG,
            "Đã khôi phục $restored báo thức | uid=$uid"
        )

        return restored
    }

    private fun getPrefs(context: Context) =
        context.getSharedPreferences(
            PREFS_NAME,
            Context.MODE_PRIVATE
        )

    private fun saveAlarm(
        context: Context,
        alarm: SavedAlarm
    ) {
        val prefs = getPrefs(context)

        val ids = prefs.getStringSet(
            DOSES_PREFIX + alarm.uid,
            emptySet()
        ).orEmpty().toSet()

        val payload = JSONObject()
            .put("uid", alarm.uid)
            .put("doseId", alarm.doseId)
            .put(
                "triggerAtMillis",
                alarm.triggerAtMillis
            )
            .put("title", alarm.title)
            .put("message", alarm.message)
            .put("medicineName", alarm.medicineName)

        prefs.edit()
            .putStringSet(
                DOSES_PREFIX + alarm.uid,
                ids + alarm.doseId
            )
            .putString(
                payloadKey(alarm.uid, alarm.doseId),
                payload.toString()
            )
            .apply()
    }

    private fun readAlarm(
        context: Context,
        uid: String,
        doseId: String
    ): SavedAlarm? {
        val prefs = getPrefs(context)

        // Đọc định dạng mới trước.
        val newText = prefs.getString(
            payloadKey(uid, doseId),
            null
        )

        // Đọc định dạng cũ để không làm mất báo thức
        // đã lưu từ phiên bản ứng dụng trước.
        val legacyText = prefs.getString(
            PAYLOAD_PREFIX + doseId,
            null
        )

        val text = newText ?: legacyText ?: return null

        return runCatching {
            val json = JSONObject(text)

            if (
                json.optString("uid") != uid ||
                json.optString("doseId") != doseId
            ) {
                return@runCatching null
            }

            SavedAlarm(
                uid = uid,
                doseId = doseId,
                triggerAtMillis = json.optLong(
                    "triggerAtMillis",
                    0L
                ),
                title = json.optString(
                    "title",
                    "Nhắc uống thuốc"
                ),
                message = json.optString(
                    "message",
                    ""
                ),
                medicineName = json.optString(
                    "medicineName",
                    ""
                )
            )
        }.getOrNull()
    }
}
