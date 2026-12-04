package com.example.project_lttbd.data.remote

import com.example.project_lttbd.data.account.AccountSession
import com.example.project_lttbd.data.account.AccountSessionManager
import kotlinx.coroutines.tasks.await

object BackendSession {

    /**
     * Tương thích với các repository cũ.
     * Lấy token từ tài khoản đang hoạt động.
     */
    suspend fun authorizationHeader(): String {
        return authorizationHeader(
            AccountSessionManager.getActiveSession()
        )
    }

    /**
     * Lấy token từ phiên được chỉ định.
     */
    suspend fun authorizationHeader(
        session: AccountSession
    ): String {
        val auth = session.auth

        val user = auth.currentUser
            ?: error("Vui lòng đăng nhập lại.")

        check(user.uid == session.uid) {
            "Phiên tài khoản không còn hợp lệ."
        }

        val uid = user.uid

        val token = user
            .getIdToken(false)
            .await()
            .token
            ?.takeIf { it.isNotBlank() }
            ?: error("Chưa lấy được phiên đăng nhập.")

        check(
            auth.currentUser?.uid == uid &&
                    uid == session.uid
        ) {
            "Tài khoản đã thay đổi. Vui lòng thử lại."
        }

        return "Bearer $token"
    }
}