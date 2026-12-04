
package com.example.project_lttbd.notifications

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.project_lttbd.MainActivity
import com.example.project_lttbd.R
import com.example.project_lttbd.ui.navigation.MMRADestinations

object NotificationHelper {

    const val CHANNEL_ID_REMINDERS = "mmra_medication_reminders"
    const val CHANNEL_NAME_REMINDERS = "Nhắc nhở uống thuốc MMRA"
    const val CHANNEL_DESC_REMINDERS =
        "Thông báo giờ uống thuốc và cảnh báo sức khỏe"

    const val NOTIFICATION_TAG_REMINDER = "MMRA_DOSE_REMINDER"

    const val EXTRA_DESTINATION = "extra_destination"
    const val EXTRA_DOSE_ID = "extra_dose_id"
    const val EXTRA_UID = "extra_uid"

    private const val TAG = "NotificationHelper"

    /**
     * ID cố định. Tính duy nhất của thông báo nhắc thuốc
     * được bảo đảm bằng notification tag theo UID và doseId.
     */
    private const val MEDICATION_NOTIFICATION_ID = 0

    /**
     * Tạo tag riêng cho từng cặp UID và doseId.
     *
     * Dùng độ dài UID để phân tách chính xác UID và doseId,
     * không phụ thuộc vào hashCode() nên tránh va chạm hash.
     */
    private fun notificationTagForDose(
        uid: String,
        doseId: String
    ): String {
        return "$NOTIFICATION_TAG_REMINDER:${uid.length}:$uid:$doseId"
    }

    fun resolveDestination(data: Map<String, String>): String {
        val doseId = extractDoseId(data)

        if (!doseId.isNullOrBlank()) {
            return "reminder/$doseId?readOnly=false"
        }

        return data["destination"]?.ifBlank {
            null
        } ?: MMRADestinations.HOME
    }

    fun extractDoseId(data: Map<String, String>): String? {
        return data["doseId"]?.ifBlank {
            null
        }
    }

    /**
     * Giữ lại để tương thích với các nơi gọi cũ.
     *
     * Không sử dụng ID này làm định danh duy nhất.
     * Thông báo nhắc thuốc phải sử dụng notification tag
     * được tạo từ UID và doseId.
     */
    @Deprecated(
        "Use notification tag based on UID and doseId"
    )
    fun notificationIdForDose(
        uid: String,
        doseId: String
    ): Int {
        return MEDICATION_NOTIFICATION_ID
    }

    /**
     * Giữ lại cho các thông báo chung chưa gắn UID.
     */
    @Deprecated(
        "Medication reminders must use UID-scoped notification tags"
    )
    fun notificationIdForDose(doseId: String): Int {
        val hash = doseId.hashCode()
        return if (hash == Int.MIN_VALUE) 0 else kotlin.math.abs(hash)
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE)
                        as NotificationManager

            val existing = notificationManager.getNotificationChannel(
                CHANNEL_ID_REMINDERS
            )

            if (existing == null) {
                val soundUri = RingtoneManager.getDefaultUri(
                    RingtoneManager.TYPE_NOTIFICATION
                )

                val audioAttributes = AudioAttributes.Builder()
                    .setContentType(
                        AudioAttributes.CONTENT_TYPE_SONIFICATION
                    )
                    .setUsage(
                        AudioAttributes.USAGE_NOTIFICATION_EVENT
                    )
                    .build()

                val channel = NotificationChannel(
                    CHANNEL_ID_REMINDERS,
                    CHANNEL_NAME_REMINDERS,
                    NotificationManager.IMPORTANCE_HIGH
                ).apply {
                    description = CHANNEL_DESC_REMINDERS
                    enableVibration(true)
                    vibrationPattern = longArrayOf(0, 400, 200, 400)
                    setSound(soundUri, audioAttributes)
                }

                notificationManager.createNotificationChannel(channel)
            }
        }
    }

    /**
     * Hiển thị thông báo nhắc thuốc theo đúng UID và doseId.
     *
     * Hai tài khoản có cùng doseId vẫn có notification tag khác nhau.
     */
    fun showMedicationReminderNotification(
        context: Context,
        uid: String,
        doseId: String,
        title: String,
        message: String
    ) {
        if (uid.isBlank() || doseId.isBlank()) {
            Log.w(
                TAG,
                "Không hiển thị thông báo vì thiếu UID hoặc doseId."
            )
            return
        }

        ensureNotificationChannel(context)

        val destination = "reminder/$doseId?readOnly=false"

        val intent = Intent(
            context,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP

            // PendingIntent riêng cho từng tài khoản và liều thuốc.
            data = Uri.parse(
                "content://com.example.project_lttbd/reminder/$uid/$doseId"
            )

            putExtra(EXTRA_DESTINATION, destination)
            putExtra(EXTRA_DOSE_ID, doseId)
            putExtra(EXTRA_UID, uid)
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            MEDICATION_NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(
            context,
            CHANNEL_ID_REMINDERS
        )
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(title)
            .setContentText(message)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(message)
            )
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .setVibrate(longArrayOf(0, 400, 200, 400))
            .build()

        try {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE)
                        as NotificationManager

            val notificationTag = notificationTagForDose(
                uid = uid,
                doseId = doseId
            )

            notificationManager.notify(
                notificationTag,
                MEDICATION_NOTIFICATION_ID,
                notification
            )

            Log.d(
                TAG,
                "Đã gửi thông báo: uid=$uid, doseId=$doseId"
            )
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Lỗi khi gửi thông báo nhắc thuốc.",
                e
            )
        }
    }

    /**
     * Hủy đúng thông báo của một tài khoản và một liều thuốc.
     */
    fun cancelNotification(
        context: Context,
        uid: String,
        doseId: String
    ) {
        if (uid.isBlank() || doseId.isBlank()) {
            return
        }

        try {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE)
                        as NotificationManager

            val notificationTag = notificationTagForDose(
                uid = uid,
                doseId = doseId
            )

            notificationManager.cancel(
                notificationTag,
                MEDICATION_NOTIFICATION_ID
            )

            Log.d(
                TAG,
                "Đã hủy thông báo: uid=$uid, doseId=$doseId"
            )
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Lỗi khi hủy thông báo: uid=$uid, doseId=$doseId",
                e
            )
        }
    }

    /**
     * Tương thích với các nơi gọi cũ chưa truyền UID.
     *
     * Không hủy vì không thể xác định thông báo thuộc tài khoản nào.
     */
    @Deprecated(
        "Use cancelNotification(context, uid, doseId)"
    )
    fun cancelNotification(
        context: Context,
        doseId: String
    ) {
        Log.w(
            TAG,
            "Bỏ qua hủy thông báo không có UID: doseId=$doseId"
        )
    }

    /**
     * Hủy toàn bộ thông báo của ứng dụng.
     *
     * Chỉ sử dụng khi thực sự muốn xóa tất cả thông báo,
     * không sử dụng khi đăng xuất hoặc xóa riêng một tài khoản.
     */
    fun cancelAllNotifications(context: Context) {
        val notificationManager =
            context.getSystemService(Context.NOTIFICATION_SERVICE)
                    as NotificationManager

        notificationManager.cancelAll()
    }

    /**
     * Hiển thị thông báo chung, không nhất thiết thuộc một tài khoản.
     */
    fun showNotification(
        context: Context,
        title: String,
        body: String,
        data: Map<String, String> = emptyMap()
    ) {
        ensureNotificationChannel(context)

        val destination = resolveDestination(data)
        val doseId = extractDoseId(data)

        val intent = Intent(
            context,
            MainActivity::class.java
        ).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP

            setData(
                Uri.parse(
                    "content://com.example.project_lttbd/reminder/" +
                            (doseId ?: System.currentTimeMillis())
                )
            )

            putExtra(EXTRA_DESTINATION, destination)

            doseId?.let {
                putExtra(EXTRA_DOSE_ID, it)
            }
        }

        val reqCode = if (!doseId.isNullOrBlank()) {
            notificationIdForDose(doseId)
        } else {
            (System.currentTimeMillis() % 100000).toInt()
        }

        val pendingIntent = PendingIntent.getActivity(
            context,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or
                    PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(
            context,
            CHANNEL_ID_REMINDERS
        )
            .setSmallIcon(R.drawable.ic_notification_bell)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(
                NotificationCompat.BigTextStyle().bigText(body)
            )
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            val notificationManager =
                context.getSystemService(Context.NOTIFICATION_SERVICE)
                        as NotificationManager

            notificationManager.notify(reqCode, notification)
        } catch (e: Exception) {
            Log.e(
                TAG,
                "Lỗi khi gửi thông báo chung.",
                e
            )
        }
    }
}
