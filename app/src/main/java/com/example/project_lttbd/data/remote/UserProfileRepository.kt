package com.example.project_lttbd.data.remote

import com.example.project_lttbd.data.account.AccountSession
import com.example.project_lttbd.data.account.AccountSessionManager
import com.example.project_lttbd.data.remote.dto.UserProfileDto
import com.google.firebase.firestore.FieldValue
import kotlinx.coroutines.tasks.await

object UserProfileRepository {

    /**
     * Các hàm tương thích với luồng một tài khoản hiện tại.
     */

    suspend fun createProfile(
        uid: String,
        displayName: String,
        email: String
    ): UserProfileDto {
        return createProfile(
            AccountSessionManager.getActiveSession(),
            uid,
            displayName,
            email
        )
    }

    suspend fun getProfile(
        uid: String
    ): UserProfileDto? {
        return getProfile(
            AccountSessionManager.getActiveSession(),
            uid
        )
    }

    suspend fun updateProfile(
        uid: String,
        updates: Map<String, Any?>
    ) {
        updateProfile(
            AccountSessionManager.getActiveSession(),
            uid,
            updates
        )
    }

    /**
     * Các hàm làm việc với phiên cụ thể.
     */

    suspend fun createProfile(
        session: AccountSession,
        uid: String,
        displayName: String,
        email: String
    ): UserProfileDto {
        requireSessionOwner(session, uid)

        val document = FirebaseProvider.userDocument(
            session,
            uid
        )

        session.firestore.runTransaction { transaction ->
            val snapshot = transaction.get(document)

            if (!snapshot.exists()) {
                val fields = mapOf<String, Any?>(
                    "displayName" to displayName.trim(),
                    "email" to email.trim(),
                    "usageMode" to null,
                    "avatarUrl" to null,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )

                transaction.set(document, fields)
            }

            Unit
        }.await()

        return getProfile(session, uid)
            ?: error(
                "Chưa đọc được hồ sơ tài khoản. Vui lòng thử lại."
            )
    }

    suspend fun getProfile(
        session: AccountSession,
        uid: String
    ): UserProfileDto? {
        requireSessionOwner(session, uid)

        val snapshot = FirebaseProvider
            .userDocument(session, uid)
            .get()
            .await()

        // Kiểm tra lại phiên sau khi hoàn thành request.
        requireSessionOwner(session, uid)

        return snapshot.toObject(
            UserProfileDto::class.java
        )
    }

    suspend fun updateProfile(
        session: AccountSession,
        uid: String,
        updates: Map<String, Any?>
    ) {
        requireSessionOwner(session, uid)

        val fields = updates.toMutableMap()

        // Giữ nguyên thời điểm tạo hồ sơ.
        fields.remove("createdAt")
        fields["updatedAt"] = FieldValue.serverTimestamp()

        FirebaseProvider
            .userDocument(session, uid)
            .update(fields)
            .await()

        // Không cho phép tiếp tục xem kết quả như thuộc phiên khác.
        requireSessionOwner(session, uid)
    }

    private fun requireSessionOwner(
        session: AccountSession,
        uid: String
    ) {
        require(uid.isNotBlank()) {
            "UID không được để trống."
        }

        check(uid == session.uid) {
            "UID không thuộc phiên tài khoản được chỉ định."
        }

        check(session.isActiveUserValid) {
            "Phiên đăng nhập đã thay đổi hoặc hết hạn."
        }
    }
}