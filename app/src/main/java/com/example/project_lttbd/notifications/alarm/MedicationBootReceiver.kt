package com.example.project_lttbd.notifications.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.example.project_lttbd.data.account.AccountSessionManager
import com.example.project_lttbd.notifications.sync.MedicationReminderSync

class MedicationBootReceiver : BroadcastReceiver() {

    companion object {
        private const val TAG = "MedicationBootReceiver"

        const val ACTION_TEST_BOOT =
            "com.example.project_lttbd.ACTION_TEST_BOOT"

        fun shouldRestoreDose(
            isFinished: Boolean,
            scheduledAtMillis: Long,
            nowMillis: Long = System.currentTimeMillis()
        ): Boolean {
            return !isFinished && scheduledAtMillis > nowMillis
        }

        fun restoreAlarms(
            context: Context,
            uid: String,
            nowMillis: Long = System.currentTimeMillis()
        ): Int {
            if (uid.isBlank()) return 0

            val session = AccountSessionManager.getActiveSession()
            val currentUid = session.auth.currentUser?.uid

            // Chỉ khôi phục báo thức của session đang hoạt động.
            if (
                currentUid != uid ||
                !AccountSessionManager.isActiveSession(
                    session.firebaseApp.name,
                    uid
                )
            ) {
                Log.d(
                    TAG,
                    "Không khôi phục báo thức: UID không thuộc session đang hoạt động."
                )
                return 0
            }

            MedicationReminderSync.clearDemoAlarms(
                context = context,
                uid = uid
            )

            // Đọc và khôi phục các báo thức thật đã lưu trên máy.
            return MedicationAlarmScheduler.restoreSavedAlarms(
                context = context,
                uid = uid,
                nowMillis = nowMillis
            )
        }
    }

    override fun onReceive(
        context: Context,
        intent: Intent?
    ) {
        val action = intent?.action ?: return

        val supported =
            action == Intent.ACTION_BOOT_COMPLETED ||
                    action == "android.intent.action.QUICKBOOT_POWERON" ||
                    action == "android.intent.action.TIME_SET" ||
                    action == Intent.ACTION_TIMEZONE_CHANGED ||
                    action == Intent.ACTION_DATE_CHANGED ||
                    action == Intent.ACTION_MY_PACKAGE_REPLACED ||
                    action == ACTION_TEST_BOOT

        if (!supported) return

        Log.d(
            TAG,
            "Nhận sự kiện hệ thống: $action. Tiến hành khôi phục báo thức..."
        )

        val requestedUid = intent
            .getStringExtra("extra_uid")
            ?.takeIf { it.isNotBlank() }

        val appContext = context.applicationContext ?: context
        val pendingResult = goAsync()

        Thread(
            {
                try {
                    val session = AccountSessionManager.getActiveSession()
                    val currentUid = session.auth.currentUser?.uid

                    if (
                        currentUid.isNullOrBlank() ||
                        !AccountSessionManager.isActiveSession(
                            session.firebaseApp.name,
                            currentUid
                        )
                    ) {
                        Log.d(
                            TAG,
                            "Không có session hợp lệ đang hoạt động, bỏ qua khôi phục."
                        )
                    } else if (
                        requestedUid != null &&
                        requestedUid != currentUid
                    ) {
                        Log.d(
                            TAG,
                            "UID được yêu cầu không khớp session đang hoạt động."
                        )
                    } else {
                        val count = restoreAlarms(
                            context = appContext,
                            uid = currentUid
                        )

                        Log.d(
                            TAG,
                            "Đã khôi phục $count báo thức đã lưu cho UID=$currentUid."
                        )

                        // Đồng bộ lại từ Backend nếu có mạng.
                        MedicationReminderSync.triggerBackgroundResync(
                            appContext,
                            currentUid
                        )
                    }
                } catch (error: Exception) {
                    Log.e(
                        TAG,
                        "Chưa khôi phục được báo thức.",
                        error
                    )
                } finally {
                    pendingResult.finish()
                }
            },
            "mmra-restore-alarms"
        ).start()
    }
}