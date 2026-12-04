package com.example.project_lttbd.data.remote

import android.util.Log
import com.example.project_lttbd.data.account.AccountSession
import com.google.firebase.auth.AuthResult
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.tasks.await

object AuthRepository {

    private const val TAG = "MMRA_ACCOUNT_CHECK"

    private val auth: FirebaseAuth
        get() = FirebaseProvider.auth

    val currentUser
        get() = auth.currentUser

    val currentUid: String?
        get() = auth.currentUser?.uid

    val hasPasswordProvider: Boolean
        get() = currentUser?.providerData?.any {
            it.providerId == EmailAuthProvider.PROVIDER_ID
        } == true

    // Các thuộc tính theo phiên cụ thể.
    fun currentUser(session: AccountSession) =
        session.auth.currentUser

    fun currentUid(session: AccountSession): String? =
        session.auth.currentUser?.uid

    fun hasPasswordProvider(session: AccountSession): Boolean {
        return currentUser(session)?.providerData?.any {
            it.providerId == EmailAuthProvider.PROVIDER_ID
        } == true
    }

    private fun logAccount(
        loginMethod: String,
        auth: FirebaseAuth
    ) {
        val user = auth.currentUser

        if (user == null) {
            Log.w(
                TAG,
                "Không tìm thấy tài khoản đang đăng nhập."
            )
            return
        }

        val providers = user.providerData
            .map { it.providerId }
            .distinct()
            .joinToString(", ")

        Log.d(
            TAG,
            "ĐĂNG NHẬP THÀNH CÔNG | " +
                    "method=$loginMethod | " +
                    "uid=${user.uid} | " +
                    "providers=$providers"
        )
    }

    // --------------------------------------------------
    // EMAIL SIGN UP
    // --------------------------------------------------

    suspend fun signUp(
        email: String,
        pass: String
    ): AuthResult = signUp(auth, email, pass)

    suspend fun signUp(
        session: AccountSession,
        email: String,
        pass: String
    ): AuthResult = signUp(session.auth, email, pass)

    private suspend fun signUp(
        auth: FirebaseAuth,
        email: String,
        pass: String
    ): AuthResult {
        val result = auth
            .createUserWithEmailAndPassword(
                email.trim(),
                pass
            )
            .await()

        result.user?.getIdToken(true)?.await()

        logAccount("EMAIL_REGISTER", auth)

        return result
    }

    // --------------------------------------------------
    // EMAIL SIGN IN
    // --------------------------------------------------

    suspend fun signIn(
        email: String,
        pass: String
    ): AuthResult = signIn(auth, email, pass)

    suspend fun signIn(
        session: AccountSession,
        email: String,
        pass: String
    ): AuthResult = signIn(session.auth, email, pass)

    private suspend fun signIn(
        auth: FirebaseAuth,
        email: String,
        pass: String
    ): AuthResult {
        val result = auth
            .signInWithEmailAndPassword(
                email.trim(),
                pass
            )
            .await()

        result.user?.getIdToken(true)?.await()

        logAccount("EMAIL_LOGIN", auth)

        return result
    }

    // --------------------------------------------------
    // GOOGLE SIGN IN
    // --------------------------------------------------

    suspend fun signInWithGoogle(
        idToken: String
    ): AuthResult = signInWithGoogle(auth, idToken)

    suspend fun signInWithGoogle(
        session: AccountSession,
        idToken: String
    ): AuthResult = signInWithGoogle(session.auth, idToken)

    private suspend fun signInWithGoogle(
        auth: FirebaseAuth,
        idToken: String
    ): AuthResult {
        require(idToken.isNotBlank()) {
            "Chưa nhận được thông tin xác thực Google."
        }

        val credential = GoogleAuthProvider.getCredential(
            idToken,
            null
        )

        val result = auth
            .signInWithCredential(credential)
            .await()

        result.user?.getIdToken(true)?.await()

        logAccount("GOOGLE_LOGIN", auth)

        return result
    }

    // --------------------------------------------------
    // SET ACCOUNT PASSWORD
    // --------------------------------------------------

    suspend fun setAccountPassword(
        currentPassword: String,
        newPassword: String
    ) {
        setAccountPassword(
            auth,
            currentPassword,
            newPassword
        )
    }

    suspend fun setAccountPassword(
        session: AccountSession,
        currentPassword: String,
        newPassword: String
    ) {
        setAccountPassword(
            session.auth,
            currentPassword,
            newPassword
        )
    }

    private suspend fun setAccountPassword(
        auth: FirebaseAuth,
        currentPassword: String,
        newPassword: String
    ) {
        require(
            newPassword.length >= 8 &&
                    newPassword.any { it.isLetter() } &&
                    newPassword.any { it.isDigit() }
        ) {
            "Mật khẩu mới cần ít nhất 8 ký tự, gồm chữ và số."
        }

        val originalUser = auth.currentUser
            ?: error(
                "Vui lòng đăng nhập trước khi đặt mật khẩu."
            )

        val uid = originalUser.uid

        originalUser.reload().await()

        val user = auth.currentUser
            ?: error("Phiên đăng nhập đã kết thúc.")

        check(user.uid == uid) {
            "Tài khoản đã thay đổi. Vui lòng mở lại màn hình."
        }

        val email = user.email
            ?.takeIf { it.isNotBlank() }
            ?: error("Tài khoản này chưa có email.")

        val passwordLinked = user.providerData.any {
            it.providerId == EmailAuthProvider.PROVIDER_ID
        }

        if (passwordLinked) {
            require(currentPassword.isNotBlank()) {
                "Vui lòng nhập mật khẩu hiện tại."
            }

            val credential = EmailAuthProvider.getCredential(
                email,
                currentPassword
            )

            user.reauthenticate(credential).await()

            check(auth.currentUser?.uid == uid) {
                "Tài khoản đã thay đổi. Vui lòng thử lại."
            }

            user.updatePassword(newPassword).await()

            check(auth.currentUser?.uid == uid) {
                "Tài khoản đã thay đổi. Vui lòng thử lại."
            }
        } else {
            val credential = EmailAuthProvider.getCredential(
                email,
                newPassword
            )

            user.linkWithCredential(credential).await()

            check(auth.currentUser?.uid == uid) {
                "Tài khoản đã thay đổi. Vui lòng thử lại."
            }
        }
    }

    // --------------------------------------------------
    // SIGN OUT
    // --------------------------------------------------

    fun signOut() {
        signOut(auth)
    }

    fun signOut(session: AccountSession) {
        signOut(session.auth)
    }

    private fun signOut(auth: FirebaseAuth) {
        Log.d(
            TAG,
            "ĐĂNG XUẤT | uid=${auth.currentUser?.uid}"
        )

        auth.signOut()
    }

    // --------------------------------------------------
    // PASSWORD RESET
    // --------------------------------------------------

    suspend fun sendPasswordResetEmail(
        email: String
    ) {
        sendPasswordResetEmail(auth, email)
    }

    suspend fun sendPasswordResetEmail(
        session: AccountSession,
        email: String
    ) {
        sendPasswordResetEmail(session.auth, email)
    }

    private suspend fun sendPasswordResetEmail(
        auth: FirebaseAuth,
        email: String
    ) {
        val address = email.trim()

        require(address.isNotBlank()) {
            "Vui lòng nhập email đã đăng ký."
        }

        auth.setLanguageCode("vi")

        auth.sendPasswordResetEmail(address).await()
    }
}