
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

    // Chỉ chống đặt lại báo thức trùng trong cùng
    // một tiến trình. Không thay thế dữ liệu lưu.
    private val scheduledInProcess =
        ConcurrentHashMap<String, String>()

    private fun alarmKey(
        uid: String,
        doseId: String
    ): String = "$uid|$doseId"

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
        if (
            Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.S
        ) {
            val manager =
                context.getSystemService(
                    Context.ALARM_SERVICE
                ) as? AlarmManager

            return manager
                ?.canScheduleExactAlarms() == true
        }

        return true
    }

    fun openExactAlarmSettings(
        context: Context
    ) {
        if (
            Build.VERSION.SDK_INT >=
            Build.VERSION_CODES.S
        ) {
            try {
                val intent = Intent(
                    Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                    Uri.parse(
                        "package:${context.packageName}"
                    )
                ).apply {
                    flags =
                        Intent.FLAG_ACTIVITY_NEW_TASK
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

    fun requestCodeForDose(
        doseId: String
    ): Int {
        val hash = doseId.hashCode()

        return if (hash == Int.MIN_VALUE) {
            0
        } else {
            Math.abs(hash)
        }
    }

    fun isValidScheduleTime(
        triggerAtMillis: Long,
        nowMillis: Long =
            System.currentTimeMillis()
    ): Boolean {
        return triggerAtMillis > nowMillis
    }

    fun computeSnoozeTriggerMillis(
        nowMillis: Long,
        snoozeMinutes: Int
    ): Long {
        return nowMillis +
                snoozeMinutes * 60_000L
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
            requestCodeForDose(alarm.doseId),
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
        nowMillis: Long =
            System.currentTimeMillis()
    ) {
        schedule(
            context = context,
            uid = uid,
            doseId = doseId,
            triggerAtMillis =
                computeSnoozeTriggerMillis(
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
                        "doseId=${alarm.doseId}, " +
                        "time=${formatTime(alarm.triggerAtMillis)}"
            )
            return false
        }

        if (
            demoDosePattern.matches(alarm.doseId)
        ) {
            cancel(context, alarm.doseId)
            return false
        }

        val manager =
            context.getSystemService(
                Context.ALARM_SERVICE
            ) as? AlarmManager ?: run {
                Log.e(
                    TAG,
                    "Không tìm thấy AlarmManager."
                )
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

        return try {
            val pendingIntent =
                createPendingIntent(
                    context,
                    alarm
                )

            if (exact) {
                if (
                    Build.VERSION.SDK_INT >=
                    Build.VERSION_CODES.M
                ) {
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
                if (
                    Build.VERSION.SDK_INT >=
                    Build.VERSION_CODES.M
                ) {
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
                        "doseId=${alarm.doseId}",
                error
            )

            false
        }
    }

    @Synchronized
    fun cancel(
        context: Context,
        doseId: String
    ) {
        if (doseId.isBlank()) return

        try {
            val manager =
                context.getSystemService(
                    Context.ALARM_SERVICE
                ) as? AlarmManager

            val intent = Intent(
                context,
                MedicationAlarmReceiver::class.java
            ).apply {
                action = ACTION_MEDICATION_ALARM
            }

            val pendingIntent =
                PendingIntent.getBroadcast(
                    context,
                    requestCodeForDose(doseId),
                    intent,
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
                "Lỗi hủy báo thức: $doseId",
                error
            )
        }

        val prefs = getPrefs(context)

        val editor = prefs.edit()
            .remove(PAYLOAD_PREFIX + doseId)

        prefs.all.keys
            .filter {
                it.startsWith("doses_")
            }
            .forEach { key ->
                val ids = prefs.getStringSet(
                    key,
                    emptySet()
                ).orEmpty()

                if (doseId in ids) {
                    editor.putStringSet(
                        key,
                        ids - doseId
                    )
                }
            }

        editor.apply()

        scheduledInProcess.keys
            .filter {
                it.endsWith("|$doseId")
            }
            .forEach {
                scheduledInProcess.remove(it)
            }

        Log.d(
            TAG,
            "ĐÃ HỦY BÁO THỨC | doseId=$doseId"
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
            cancel(context, doseId)
        }

        getPrefs(context).edit()
            .remove("doses_$uid")
            .apply()
    }

    @Synchronized
    fun getScheduledDosesForUid(
        context: Context,
        uid: String
    ): Set<String> {
        if (uid.isBlank()) {
            return emptySet()
        }

        return getPrefs(context)
            .getStringSet(
                "doses_$uid",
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
        nowMillis: Long =
            System.currentTimeMillis()
    ): Int {
        if (uid.isBlank()) return 0

        var restored = 0

        getScheduledDosesForUid(
            context,
            uid
        ).forEach { doseId ->

            if (
                !apiDosePattern.matches(doseId)
            ) {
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
                cancel(context, doseId)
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
            "Đã khôi phục $restored báo thức."
        )

        return restored
    }

    private fun getPrefs(
        context: Context
    ) = context.getSharedPreferences(
        PREFS_NAME,
        Context.MODE_PRIVATE
    )

    private fun saveAlarm(
        context: Context,
        alarm: SavedAlarm
    ) {
        val prefs = getPrefs(context)

        val ids = prefs.getStringSet(
            "doses_${alarm.uid}",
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
            .put(
                "medicineName",
                alarm.medicineName
            )

        prefs.edit()
            .putStringSet(
                "doses_${alarm.uid}",
                ids + alarm.doseId
            )
            .putString(
                PAYLOAD_PREFIX + alarm.doseId,
                payload.toString()
            )
            .apply()
    }

    private fun readAlarm(
        context: Context,
        uid: String,
        doseId: String
    ): SavedAlarm? {
        val text = getPrefs(context)
            .getString(
                PAYLOAD_PREFIX + doseId,
                null
            ) ?: return null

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
