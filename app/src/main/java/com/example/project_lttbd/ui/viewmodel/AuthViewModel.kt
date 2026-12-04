package com.example.project_lttbd.ui.viewmodel

import android.content.Context
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.project_lttbd.data.account.AccountSession
import com.example.project_lttbd.data.account.AccountSessionManager
import com.example.project_lttbd.data.device.DeviceManager
import com.example.project_lttbd.data.model.UserProfileManager
import com.example.project_lttbd.data.remote.AuthRepository
import com.example.project_lttbd.data.remote.SessionDataCache
import com.example.project_lttbd.data.remote.UserProfileRepository
import com.example.project_lttbd.notifications.NotificationHelper
import com.example.project_lttbd.notifications.alarm.MedicationAlarmScheduler
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

class AuthViewModel : ViewModel() {

    var isLoading by mutableStateOf(false)
        private set

    var errorMessage by mutableStateOf<String?>(null)
        private set

    var isSuccess by mutableStateOf(false)
        private set

    private data class PendingRegistration(
        val uid: String,
        val email: String
    )

    private var pendingRegistration: PendingRegistration? = null
    private var additionalAccountSession: AccountSession? = null

    fun prepareAdditionalAccount(): Boolean {
        if (isLoading) return false

        val previousTemporarySession = additionalAccountSession

        if (previousTemporarySession != null) {
            val cleaned = if (previousTemporarySession.uid.isBlank()) {
                AccountSessionManager.discardUnregisteredSession(
                    previousTemporarySession.firebaseApp.name
                )
            } else {
                AccountSessionManager.removeAccount(
                    previousTemporarySession.firebaseApp.name
                )
            }

            if (!cleaned) {
                errorMessage =
                    "Không thể dọn phiên đăng nhập trước đó. Vui lòng thử lại."
                return false
            }

            additionalAccountSession = null
        }

        return try {
            additionalAccountSession =
                AccountSessionManager.createNewAccountSession()

            errorMessage = null
            isSuccess = false

            true
        } catch (error: Exception) {
            errorMessage =
                error.message ?: "Không thể tạo phiên tài khoản mới."

            false
        }
    }

    private fun cleanupAdditionalSession(
        session: AccountSession,
        previousAppName: String,
        registered: Boolean,
        switched: Boolean
    ): Boolean {
        if (switched) {
            val restored = AccountSessionManager.switchAccount(
                previousAppName
            )

            if (!restored) {
                return false
            }
        }

        return if (registered) {
            AccountSessionManager.removeAccount(
                session.firebaseApp.name
            )
        } else {
            AccountSessionManager.discardUnregisteredSession(
                session.firebaseApp.name
            )
        }
    }

    fun cancelAdditionalAccount() {
        if (isLoading) return

        val session = additionalAccountSession
            ?: return

        val cleaned = if (session.uid.isBlank()) {
            AccountSessionManager.discardUnregisteredSession(
                session.firebaseApp.name
            )
        } else {
            AccountSessionManager.removeAccount(
                session.firebaseApp.name
            )
        }

        if (cleaned) {
            additionalAccountSession = null
            errorMessage = null
        } else {
            errorMessage =
                "Không thể hủy phiên tài khoản bổ sung. Vui lòng thử lại."
        }
    }

    private val ACCOUNT_FLOW_TAG = "MMRA_ACCOUNT_FLOW"

    fun signInAdditionalAccount(
        email: String,
        password: String,
        context: Context,
        onComplete: (Boolean) -> Unit
    ) {
        if (isLoading) return

        val session = additionalAccountSession

        if (session == null) {
            errorMessage = "Chưa khởi tạo phiên tài khoản mới."
            Log.e(ACCOUNT_FLOW_TAG, "STEP: INIT_CHECK | success=false | error=Session is null")
            onComplete(false)
            return
        }

        val address = email.trim()

        if (address.isBlank() || password.isBlank()) {
            errorMessage = "Vui lòng nhập đầy đủ email và mật khẩu."
            Log.e(ACCOUNT_FLOW_TAG, "STEP: VALIDATION | success=false | error=Blank email or password")
            onComplete(false)
            return
        }

        isLoading = true
        isSuccess = false
        errorMessage = null

        val previousAppName =
            AccountSessionManager.getActiveAppName()

        viewModelScope.launch {
            var registered = false
            var switched = false
            var completed = false
            val appName = session.firebaseApp.name

            try {
                val user = withContext(NonCancellable) {
                    try {
                        val res = AuthRepository.signIn(
                            session,
                            address,
                            password
                        )
                        val u = res.user
                        Log.d(ACCOUNT_FLOW_TAG, "STEP: SIGN_IN | appName=$appName | uid=${u?.uid} | success=true")
                        u
                    } catch (e: Exception) {
                        Log.e(ACCOUNT_FLOW_TAG, "STEP: SIGN_IN | appName=$appName | success=false | error=${e.javaClass.simpleName}: ${e.message}", e)
                        throw e
                    }
                } ?: error("Không xác định được tài khoản.")

                check(user.uid.isNotBlank()) {
                    "Firebase không trả về UID hợp lệ."
                }

                val registeredSession = try {
                    AccountSessionManager.registerAuthenticatedAccount(
                        appName,
                        user.displayName.orEmpty(),
                        user.email ?: address
                    ).also {
                        registered = true
                        Log.d(ACCOUNT_FLOW_TAG, "STEP: REGISTER_ACCOUNT | appName=$appName | uid=${user.uid} | success=true")
                    }
                } catch (e: Exception) {
                    Log.e(ACCOUNT_FLOW_TAG, "STEP: REGISTER_ACCOUNT | appName=$appName | uid=${user.uid} | success=false | error=${e.javaClass.simpleName}: ${e.message}", e)
                    throw e
                }

                check(registeredSession.uid == user.uid) {
                    "UID tài khoản không khớp với phiên đăng nhập."
                }

                val profile = try {
                    val p = UserProfileRepository.getProfile(
                        registeredSession,
                        user.uid
                    ) ?: UserProfileRepository.createProfile(
                        registeredSession,
                        user.uid,
                        user.displayName
                            ?.takeIf { it.isNotBlank() }
                            ?: address.substringBefore('@'),
                        address
                    )
                    Log.d(ACCOUNT_FLOW_TAG, "STEP: GET_OR_CREATE_PROFILE | appName=$appName | uid=${user.uid} | success=true")
                    p
                } catch (e: Exception) {
                    Log.e(ACCOUNT_FLOW_TAG, "STEP: GET_OR_CREATE_PROFILE | appName=$appName | uid=${user.uid} | success=false | error=${e.javaClass.simpleName}: ${e.message}", e)
                    throw e
                }

                try {
                    val ok = AccountSessionManager.switchAccount(
                        registeredSession.account.firebaseAppName
                    )
                    check(ok) { "Không thể chuyển sang tài khoản mới." }
                    switched = true
                    Log.d(ACCOUNT_FLOW_TAG, "STEP: SWITCH_ACCOUNT | appName=$appName | uid=${user.uid} | success=true")
                } catch (e: Exception) {
                    Log.e(ACCOUNT_FLOW_TAG, "STEP: SWITCH_ACCOUNT | appName=$appName | uid=${user.uid} | success=false | error=${e.javaClass.simpleName}: ${e.message}", e)
                    throw e
                }

                try {
                    UserProfileManager.applyProfile(
                        context,
                        user.uid,
                        profile
                    )
                    UserProfileManager.setLoggedIn(context, true)
                    Log.d(ACCOUNT_FLOW_TAG, "STEP: APPLY_PROFILE | appName=$appName | uid=${user.uid} | success=true")
                } catch (e: Exception) {
                    Log.e(ACCOUNT_FLOW_TAG, "STEP: APPLY_PROFILE | appName=$appName | uid=${user.uid} | success=false | error=${e.javaClass.simpleName}: ${e.message}", e)
                    throw e
                }

                additionalAccountSession = null
                completed = true
                isSuccess = true
                Log.d(ACCOUNT_FLOW_TAG, "STEP: COMPLETE | appName=$appName | uid=${user.uid} | success=true")

            } catch (cancelled: CancellationException) {
                cleanupAdditionalSession(
                    session = session,
                    previousAppName = previousAppName,
                    registered = registered,
                    switched = switched
                )
                throw cancelled

            } catch (error: Exception) {
                Log.e(ACCOUNT_FLOW_TAG, "STEP: FAILED | appName=$appName | error=${error.javaClass.simpleName}: ${error.message}", error)
                errorMessage = translateFirebaseError(error)

                val cleaned = cleanupAdditionalSession(
                    session = session,
                    previousAppName = previousAppName,
                    registered = registered,
                    switched = switched
                )

                if (cleaned) {
                    additionalAccountSession = null
                } else {
                    errorMessage =
                        (errorMessage ?: "Đăng nhập thất bại.") +
                                "\nKhông thể tự động dọn phiên mới. " +
                                "Tài khoản cũ được giữ nguyên nếu việc khôi phục thành công."
                }

            } finally {
                isLoading = false
            }

            onComplete(completed)
        }
    }

    fun reauthenticateSavedAccount(
        uid: String,
        email: String,
        password: String,
        context: Context,
        onComplete: (Boolean) -> Unit
    ) {
        if (isLoading) return

        val address = email.trim()

        if (uid.isBlank() || address.isBlank() || password.isBlank()) {
            errorMessage = "Vui lòng kiểm tra lại thông tin đăng nhập."
            onComplete(false)
            return
        }

        val session = AccountSessionManager.getSavedSessionByUid(uid)

        if (session == null) {
            errorMessage =
                "Không tìm thấy phiên đã lưu của tài khoản này. " +
                        "Bạn cần thêm lại tài khoản."
            onComplete(false)
            return
        }

        if (session.isActiveUserValid) {
            errorMessage = "Tài khoản này vẫn đang đăng nhập."
            onComplete(false)
            return
        }

        isLoading = true
        isSuccess = false
        errorMessage = null

        viewModelScope.launch {
            var completed = false
            val appName = session.firebaseApp.name

            try {
                val user = withContext(NonCancellable) {
                    AuthRepository.signIn(
                        session,
                        address,
                        password
                    ).user
                } ?: error("Không xác định được tài khoản.")

                check(user.uid == uid) {
                    "Thông tin đăng nhập không khớp với tài khoản đã lưu."
                }

                val restoredSession =
                    AccountSessionManager.registerAuthenticatedAccount(
                        appName,
                        user.displayName.orEmpty(),
                        user.email ?: address
                    )

                check(restoredSession.uid == uid) {
                    "UID tài khoản sau khi đăng nhập không khớp tài khoản đã lưu."
                }

                val profile = UserProfileRepository.getProfile(
                    restoredSession,
                    uid
                ) ?: UserProfileRepository.createProfile(
                    restoredSession,
                    uid,
                    user.displayName
                        ?.takeIf { it.isNotBlank() }
                        ?: address.substringBefore('@'),
                    address
                )

                val ok = AccountSessionManager.switchAccount(
                    restoredSession.account.firebaseAppName
                )
                check(ok) { "Không thể khôi phục tài khoản hoạt động." }

                UserProfileManager.applyProfile(
                    context,
                    uid,
                    profile
                )

                UserProfileManager.setLoggedIn(context, true)

                DeviceManager.syncCurrentDevice(
                    context.applicationContext,
                    uid
                )

                completed = true
                isSuccess = true

            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(ACCOUNT_FLOW_TAG, "STEP: REAUTHENTICATE_FAILED | appName=$appName | error=${error.javaClass.simpleName}: ${error.message}", error)
                errorMessage = translateFirebaseError(error)
            } finally {
                isLoading = false
            }

            onComplete(completed)
        }
    }

    fun clearError() {
        errorMessage = null
    }

    fun signIn(
        email: String,
        pass: String,
        context: Context,
        onComplete: (Boolean) -> Unit
    ) {
        if (isLoading) return

        val address = email.trim()

        if (address.isBlank() || pass.isBlank()) {
            errorMessage = "Vui lòng nhập đầy đủ email và mật khẩu."
            onComplete(false)
            return
        }

        isLoading = true
        isSuccess = false
        errorMessage = null

        viewModelScope.launch {
            var authenticatedUid: String? = null
            var completed = false

            try {
                val user = withContext(NonCancellable) {
                    AuthRepository.signIn(address, pass)
                        .user
                        .also {
                            authenticatedUid = it?.uid
                        }
                } ?: error(
                    "Không thể xác định tài khoản đăng nhập."
                )

                val registeredSession = AccountSessionManager.registerAuthenticatedAccount(
                    AccountSessionManager.getActiveAppName(),
                    user.displayName?.takeIf { it.isNotBlank() } ?: address.substringBefore('@'),
                    user.email ?: address
                )
                AccountSessionManager.switchAccount(registeredSession.account.firebaseAppName)

                val profile = UserProfileRepository
                    .getProfile(registeredSession, user.uid)
                    ?: UserProfileRepository.createProfile(
                        registeredSession,
                        user.uid,
                        user.displayName
                            ?.takeIf { it.isNotBlank() }
                            ?: address.substringBefore('@'),
                        address
                    )

                UserProfileManager.applyProfile(
                    context,
                    user.uid,
                    profile
                )

                UserProfileManager.setLoggedIn(
                    context,
                    true
                )

                DeviceManager.syncCurrentDevice(
                    context.applicationContext,
                    user.uid
                )

                isSuccess = true
                completed = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = translateFirebaseError(error)
            } finally {
                // Chỉ dọn phiên do chính lần đăng nhập này tạo ra.
                if (
                    authenticatedUid != null &&
                    !completed &&
                    AuthRepository.currentUid == authenticatedUid
                ) {
                    AuthRepository.signOut()

                    UserProfileManager.setLoggedIn(
                        context,
                        false
                    )
                }

                isLoading = false
            }

            onComplete(completed)
        }
    }

    fun signUp(
        name: String,
        email: String,
        pass: String,
        context: Context,
        onComplete: (Boolean) -> Unit
    ) {
        if (isLoading) return

        val address = email.trim()
        val displayName = name.trim()

        if (
            displayName.isBlank() ||
            address.isBlank() ||
            pass.isBlank()
        ) {
            errorMessage = "Vui lòng nhập đầy đủ thông tin đăng ký."
            onComplete(false)
            return
        }

        val pending = pendingRegistration
        val currentUid = AuthRepository.currentUid

        if (pending != null) {
            if (!address.equals(pending.email, ignoreCase = true)) {
                errorMessage =
                    "Tài khoản đã được tạo bằng email ${pending.email}. " +
                            "Vui lòng giữ nguyên email này để thử lưu lại hồ sơ."

                onComplete(false)
                return
            }

            if (
                currentUid != null &&
                currentUid != pending.uid
            ) {
                errorMessage =
                    "Tài khoản đang đăng nhập đã thay đổi. " +
                            "Vui lòng đăng xuất trước khi thử lại."

                onComplete(false)
                return
            }
        } else if (currentUid != null) {
            errorMessage =
                "Bạn đang đăng nhập một tài khoản. " +
                        "Vui lòng đăng xuất trước khi tạo tài khoản mới."

            onComplete(false)
            return
        }

        isLoading = true
        isSuccess = false
        errorMessage = null

        viewModelScope.launch {
            try {
                val uid = if (pending != null) {
                    // Nếu mất phiên thì đăng nhập lại tài khoản đã tạo.
                    if (AuthRepository.currentUid == null) {
                        AuthRepository.signIn(
                            address,
                            pass
                        )
                    }

                    check(
                        AuthRepository.currentUid == pending.uid
                    )

                    pending.uid
                } else {
                    // Ghi nhớ UID ngay khi Firebase tạo tài khoản thành công.
                    withContext(NonCancellable) {
                        val user = AuthRepository
                            .signUp(address, pass)
                            .user
                            ?: error(
                                "Không thể xác định tài khoản vừa tạo."
                            )

                        pendingRegistration = PendingRegistration(
                            uid = user.uid,
                            email = address
                        )

                        user.uid
                    }
                }

                if (AuthRepository.currentUid != uid) {
                    errorMessage =
                        "Phiên đăng nhập đã thay đổi. Vui lòng thử lại."

                    onComplete(false)
                    return@launch
                }

                val registeredSession = AccountSessionManager.registerAuthenticatedAccount(
                    AccountSessionManager.getActiveAppName(),
                    displayName,
                    address
                )
                AccountSessionManager.switchAccount(registeredSession.account.firebaseAppName)

                val profile = try {
                    // Repository chỉ tạo hồ sơ nếu chưa tồn tại.
                    UserProfileRepository.getProfile(registeredSession, uid)
                        ?: UserProfileRepository.createProfile(
                            registeredSession,
                            uid,
                            displayName,
                            address
                        )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    errorMessage =
                        "Tài khoản đã được tạo nhưng chưa lưu được hồ sơ. " +
                                "Vui lòng kiểm tra kết nối, giữ nguyên email " +
                                "và bấm Đăng ký để thử lại."

                    onComplete(false)
                    return@launch
                }

                if (AuthRepository.currentUid != uid) {
                    errorMessage =
                        "Phiên đăng nhập đã thay đổi. Vui lòng thử lại."

                    onComplete(false)
                    return@launch
                }

                UserProfileManager.applyProfile(
                    context,
                    uid,
                    profile
                )

                UserProfileManager.setLoggedIn(
                    context,
                    true
                )

                DeviceManager.syncCurrentDevice(
                    context.applicationContext,
                    uid
                )

                pendingRegistration = null
                isSuccess = true

                onComplete(true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = translateFirebaseError(error)
                onComplete(false)
            } finally {
                isLoading = false
            }
        }
    }

    fun sendPasswordReset(
        email: String,
        onComplete: (Boolean) -> Unit
    ) {
        if (isLoading) return

        if (email.isBlank()) {
            errorMessage = "Vui lòng nhập email."
            onComplete(false)
            return
        }

        isLoading = true
        isSuccess = false
        errorMessage = null

        viewModelScope.launch {
            try {
                AuthRepository.sendPasswordResetEmail(
                    email
                )

                isSuccess = true
                onComplete(true)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                errorMessage = translateFirebaseError(error)
                onComplete(false)
            } finally {
                isLoading = false
            }
        }
    }

    fun signOut(
        context: Context,
        onComplete: () -> Unit
    ) {
        if (isLoading) return

        isLoading = true
        isSuccess = false
        errorMessage = null

        val appContext = context.applicationContext

        viewModelScope.launch {
            var completed = false

            try {
                val uid = AuthRepository.currentUid

                if (uid != null) {
                    val removed = withTimeoutOrNull(15_000L) {
                        suspendCancellableCoroutine<Boolean> { continuation ->
                            DeviceManager.removeDevice(
                                appContext,
                                uid
                            ) { success ->
                                if (continuation.isActive) {
                                    continuation.resume(success)
                                }
                            }
                        }
                    }

                    if (removed != true) {
                        errorMessage =
                            "Chưa gỡ được liên kết thiết bị. " +
                                    "Bạn vẫn đang đăng nhập. " +
                                    "Vui lòng kiểm tra Internet và thử lại."

                        return@launch
                    }
                }

                if (AuthRepository.currentUid != uid) {
                    errorMessage =
                        "Tài khoản đã thay đổi. " +
                                "Vui lòng quay lại và mở lại màn Đăng xuất."

                    return@launch
                }

                // Chỉ kết thúc phiên sau khi đã gỡ thiết bị.
                AuthRepository.signOut()

                UserProfileManager.setLoggedIn(
                    appContext,
                    false
                )

                UserProfileManager.setSetupCompleted(
                    appContext,
                    false
                )

                pendingRegistration = null

                if (!uid.isNullOrBlank()) {
                    MedicationAlarmScheduler.cancelAll(appContext, uid)
                }
                NotificationHelper.cancelAllNotifications(appContext)

                isSuccess = true
                completed = true
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                errorMessage =
                    "Chưa đăng xuất được. " +
                            "Vui lòng kiểm tra kết nối và thử lại."
            } finally {
                isLoading = false
            }

            if (completed) {
                onComplete()
            }
        }
    }

    @Suppress("DiscouragedApi")
    fun signInWithGoogle(
        context: Context,
        onComplete: (Boolean) -> Unit
    ) {
        if (isLoading) return

        if (AuthRepository.currentUser != null) {
            errorMessage =
                "Hãy đăng xuất tài khoản hiện tại trước khi đăng nhập Google."

            onComplete(false)
            return
        }

        isLoading = true
        isSuccess = false
        errorMessage = null

        viewModelScope.launch {
            var authenticatedUid: String? = null
            var completed = false

            try {
                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: GOOGLE_SIGN_IN_START")

                // Lấy Web Client ID từ google-services.json.
                val clientIdRes = context.resources.getIdentifier(
                    "default_web_client_id",
                    "string",
                    context.packageName
                )

                check(clientIdRes != 0) {
                    "Chưa có cấu hình đăng nhập Google."
                }

                val serverClientId = context.getString(clientIdRes)
                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: CREDENTIAL_MANAGER_REQUEST | clientIdPresent=${serverClientId.isNotBlank()}")

                val googleOption = GetGoogleIdOption.Builder()
                    .setServerClientId(serverClientId)
                    .setFilterByAuthorizedAccounts(false)
                    .setAutoSelectEnabled(false)
                    .build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleOption)
                    .build()

                // Mở giao diện chọn tài khoản Google.
                val credential = CredentialManager.create(context)
                    .getCredential(context, request)
                    .credential

                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: GOOGLE_CREDENTIAL_RECEIVED | type=${credential.type}")

                check(
                    credential is CustomCredential &&
                            credential.type ==
                            GoogleIdTokenCredential
                                .TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    "Không nhận được thông tin đăng nhập Google hợp lệ."
                }

                val idToken = GoogleIdTokenCredential
                    .createFrom(credential.data)
                    .idToken

                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: ID_TOKEN_RECEIVED")

                // Firebase xác thực token và tạo phiên đăng nhập.
                val user = withContext(NonCancellable) {
                    try {
                        Log.d(GOOGLE_SIGN_IN_TAG, "STEP: FIREBASE_AUTH_START")
                        val res = AuthRepository.signInWithGoogle(idToken)
                        val u = res.user
                        authenticatedUid = u?.uid
                        Log.d(GOOGLE_SIGN_IN_TAG, "STEP: FIREBASE_AUTH_SUCCESS | uid=$authenticatedUid")
                        Log.d(ACCOUNT_FLOW_TAG, "STEP: GOOGLE_FIREBASE_AUTH_SUCCESS | firebaseAppName=${AccountSessionManager.getActiveAppName()} | actualUid=$authenticatedUid")
                        u
                    } catch (e: Exception) {
                        val errorCode = (e as? FirebaseAuthException)?.errorCode ?: "NONE"
                        Log.e(GOOGLE_SIGN_IN_TAG, "STEP: FIREBASE_AUTH_FAILED | errorCode=$errorCode | error=${e.javaClass.simpleName}: ${e.message}", e)
                        throw e
                    }
                } ?: error(
                    "Chưa xác nhận được tài khoản Google."
                )

                val userEmail = user.email.orEmpty()

                val userName = user.displayName
                    ?.takeIf { it.isNotBlank() }
                    ?: userEmail.substringBefore('@')
                        .ifBlank { "Người dùng" }

                Log.d(ACCOUNT_FLOW_TAG, "STEP: INITIAL_SESSION_RESOLVE_START | activeAppName=${AccountSessionManager.getActiveAppName()} | actualUid=${user.uid}")

                val registeredSession = AccountSessionManager.registerAuthenticatedAccount(
                    AccountSessionManager.getActiveAppName(),
                    userName,
                    userEmail
                )
                Log.d(ACCOUNT_FLOW_TAG, "STEP: REGISTER_AUTHENTICATED_ACCOUNT_SUCCESS | firebaseAppName=${registeredSession.account.firebaseAppName} | sessionUid=${registeredSession.uid} | actualUid=${user.uid}")

                val ok = AccountSessionManager.switchAccount(registeredSession.account.firebaseAppName)
                check(ok) { "Không thể chuyển sang phiên tài khoản vừa đăng nhập." }
                Log.d(ACCOUNT_FLOW_TAG, "STEP: ACTIVE_SESSION_SWITCH_SUCCESS | activeAppName=${registeredSession.account.firebaseAppName} | actualUid=${user.uid}")

                Log.d(ACCOUNT_FLOW_TAG, "STEP: PROFILE_LOAD_START | uid=${user.uid}")
                val profile = UserProfileRepository
                    .getProfile(registeredSession, user.uid)
                    ?: UserProfileRepository.createProfile(
                        registeredSession,
                        user.uid,
                        userName,
                        userEmail
                    )
                Log.d(ACCOUNT_FLOW_TAG, "STEP: PROFILE_LOAD_SUCCESS | uid=${user.uid}")

                UserProfileManager.applyProfile(
                    context,
                    user.uid,
                    profile
                )

                UserProfileManager.setLoggedIn(
                    context,
                    true
                )

                DeviceManager.syncCurrentDevice(
                    context.applicationContext,
                    user.uid
                )

                isSuccess = true
                completed = true
                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: LOGIN_NAVIGATION_SUCCESS | uid=${user.uid} | success=true")
            } catch (cancelled: GetCredentialCancellationException) {
                Log.w(GOOGLE_SIGN_IN_TAG, "STEP: GOOGLE_CANCELLED", cancelled)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (noCred: NoCredentialException) {
                Log.w(GOOGLE_SIGN_IN_TAG, "STEP: NO_CREDENTIAL", noCred)
                errorMessage =
                    "Chưa lấy được tài khoản Google. " +
                            "Vui lòng kiểm tra tài khoản trên điện thoại " +
                            "và thử lại."
            } catch (error: Exception) {
                Log.e(GOOGLE_SIGN_IN_TAG, "STEP: FAILED_GOOGLE_LOGIN | error=${error.javaClass.simpleName}: ${error.message}", error)
                errorMessage = translateFirebaseError(error)
            } finally {
                // Chỉ dọn phiên do lần đăng nhập Google này tạo ra.
                if (
                    authenticatedUid != null &&
                    !completed &&
                    AuthRepository.currentUid == authenticatedUid
                ) {
                    AuthRepository.signOut()

                    UserProfileManager.setLoggedIn(
                        context,
                        false
                    )

                    UserProfileManager.setSetupCompleted(
                        context,
                        false
                    )
                }

                isLoading = false
            }

            onComplete(completed)
        }
    }

    private fun translateFirebaseError(
        error: Throwable
    ): String {
        return when (error) {
            is FirebaseNetworkException ->
                "Không kết nối được máy chủ. " +
                        "Vui lòng kiểm tra Internet và thử lại."

            is FirebaseTooManyRequestsException ->
                "Bạn đã thử quá nhiều lần. " +
                        "Vui lòng đợi một lúc rồi thử lại."

            is FirebaseAuthException -> {
                when (error.errorCode) {
                    "ERROR_INVALID_EMAIL" ->
                        "Vui lòng nhập địa chỉ email hợp lệ."

                    "ERROR_WRONG_PASSWORD",
                    "ERROR_INVALID_CREDENTIAL",
                    "ERROR_INVALID_LOGIN_CREDENTIALS",
                    "ERROR_USER_NOT_FOUND" ->
                        "Email hoặc mật khẩu không đúng. " +
                                "Vui lòng kiểm tra lại."

                    "ERROR_EMAIL_ALREADY_IN_USE" ->
                        "Email này đã được đăng ký. " +
                                "Hãy đăng nhập hoặc chọn Quên mật khẩu."

                    "ERROR_WEAK_PASSWORD" ->
                        "Mật khẩu chưa đáp ứng yêu cầu. " +
                                "Hãy dùng ít nhất 8 ký tự, gồm chữ và số."

                    "ERROR_USER_DISABLED" ->
                        "Tài khoản đã bị vô hiệu hóa."

                    "ERROR_REQUIRES_RECENT_LOGIN",
                    "ERROR_USER_TOKEN_EXPIRED",
                    "ERROR_INVALID_USER_TOKEN" ->
                        "Phiên đăng nhập đã hết hạn. " +
                                "Vui lòng đăng nhập lại."

                    "ERROR_OPERATION_NOT_ALLOWED" ->
                        "Cách đăng nhập này chưa được bật. " +
                                "Vui lòng chọn cách khác."

                    else ->
                        "Chưa thực hiện được yêu cầu. " +
                                "Vui lòng thử lại."
                }
            }

            is NoCredentialException ->
                "Không tìm thấy tài khoản Google nào trên thiết bị. " +
                        "Vui lòng thêm tài khoản Google trong Cài đặt của thiết bị."

            is GetCredentialException ->
                "Lỗi Credential Manager: ${error.localizedMessage ?: error.message ?: "Không rõ nguyên nhân"}"

            else ->
                error.localizedMessage?.takeIf { it.isNotBlank() }
                    ?: error.message?.takeIf { it.isNotBlank() }
                    ?: "Chưa thực hiện được yêu cầu. Vui lòng kiểm tra kết nối và thử lại."
        }
    }

    private val GOOGLE_SIGN_IN_TAG = "MMRA_GOOGLE_SIGN_IN"

    fun switchSavedAccount(
        firebaseAppName: String,
        context: Context,
        onComplete: (Boolean) -> Unit
    ) {
        if (isLoading) return

        isLoading = true
        isSuccess = false
        errorMessage = null

        viewModelScope.launch {
            var completed = false
            try {
                val session = AccountSessionManager.getSession(firebaseAppName)
                    ?: error("Không tìm thấy phiên tài khoản.")

                check(session.isActiveUserValid) {
                    "Phiên đăng nhập đã hết hạn. Vui lòng đăng nhập lại."
                }

                val ok = AccountSessionManager.switchAccount(firebaseAppName)
                check(ok) { "Không thể chuyển tài khoản." }

                SessionDataCache.clearAll()

                val profile = UserProfileRepository.getProfile(
                    session,
                    session.uid
                ) ?: UserProfileRepository.createProfile(
                    session,
                    session.uid,
                    session.account.displayName,
                    session.account.email
                )

                UserProfileManager.applyProfile(
                    context,
                    session.uid,
                    profile
                )

                UserProfileManager.setLoggedIn(context, true)

                DeviceManager.syncCurrentDevice(
                    context.applicationContext,
                    session.uid
                )

                completed = true
                isSuccess = true
            } catch (error: Exception) {
                Log.e(GOOGLE_SIGN_IN_TAG, "STEP: SWITCH_SAVED_ACCOUNT | error=${error.javaClass.simpleName}: ${error.message}", error)
                errorMessage = translateFirebaseError(error)
            } finally {
                isLoading = false
            }
            onComplete(completed)
        }
    }

    fun removeSavedAccount(firebaseAppName: String): Boolean {
        return AccountSessionManager.removeAccount(firebaseAppName)
    }

    @Suppress("DiscouragedApi")
    fun signInAdditionalAccountWithGoogle(
        context: Context,
        onComplete: (Boolean) -> Unit
    ) {
        if (isLoading) return

        val session = additionalAccountSession

        if (session == null) {
            errorMessage = "Chưa khởi tạo phiên tài khoản mới."
            Log.e(GOOGLE_SIGN_IN_TAG, "STEP: INIT_CHECK_GOOGLE | success=false | error=Session is null")
            onComplete(false)
            return
        }

        isLoading = true
        isSuccess = false
        errorMessage = null

        val previousAppName =
            AccountSessionManager.getActiveAppName()

        viewModelScope.launch {
            var authenticated = false
            var registered = false
            var switched = false
            var completed = false
            val appName = session.firebaseApp.name

            try {
                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: GOOGLE_SIGN_IN_START | appName=$appName")

                val clientIdRes = context.resources.getIdentifier(
                    "default_web_client_id",
                    "string",
                    context.packageName
                )

                check(clientIdRes != 0) {
                    "Chưa có cấu hình đăng nhập Google."
                }

                val googleOption = GetSignInWithGoogleOption.Builder(
                    context.getString(clientIdRes)
                ).build()

                val request = GetCredentialRequest.Builder()
                    .addCredentialOption(googleOption)
                    .build()

                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: CREDENTIAL_MANAGER_REQUEST | appName=$appName")

                val credential = CredentialManager.create(context)
                    .getCredential(context, request)
                    .credential

                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: GOOGLE_CREDENTIAL_RECEIVED | appName=$appName | type=${credential.type}")

                check(
                    credential is CustomCredential &&
                            credential.type ==
                            GoogleIdTokenCredential
                                .TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    "Không nhận được thông tin đăng nhập Google hợp lệ."
                }

                val idToken = GoogleIdTokenCredential
                    .createFrom(credential.data)
                    .idToken

                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: ID_TOKEN_RECEIVED | appName=$appName")

                val user = withContext(NonCancellable) {
                    try {
                        Log.d(GOOGLE_SIGN_IN_TAG, "STEP: FIREBASE_AUTH_START | appName=$appName")
                        val res = AuthRepository.signInWithGoogle(session, idToken)
                        val u = res.user
                        authenticated = u != null
                        Log.d(GOOGLE_SIGN_IN_TAG, "STEP: FIREBASE_AUTH_SUCCESS | appName=$appName | uid=${u?.uid}")
                        u
                    } catch (e: Exception) {
                        val errorCode = (e as? FirebaseAuthException)?.errorCode ?: "NONE"
                        Log.e(GOOGLE_SIGN_IN_TAG, "STEP: FIREBASE_AUTH_FAILED | appName=$appName | errorCode=$errorCode | error=${e.javaClass.simpleName}: ${e.message}", e)
                        throw e
                    }
                } ?: error("Không xác định được tài khoản Google.")

                check(user.uid.isNotBlank()) {
                    "Firebase không trả về UID hợp lệ."
                }

                val userEmail = user.email.orEmpty()
                val userName = user.displayName
                    ?.takeIf { it.isNotBlank() }
                    ?: userEmail.substringBefore('@')
                        .ifBlank { "Người dùng" }

                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: ACCOUNT_REGISTER_START | appName=$appName | uid=${user.uid}")
                val registeredSession = try {
                    AccountSessionManager.registerAuthenticatedAccount(
                        appName,
                        userName,
                        userEmail
                    ).also {
                        registered = true
                        Log.d(GOOGLE_SIGN_IN_TAG, "STEP: ACCOUNT_REGISTER_SUCCESS | appName=$appName | uid=${user.uid}")
                    }
                } catch (e: Exception) {
                    Log.e(GOOGLE_SIGN_IN_TAG, "STEP: ACCOUNT_REGISTER_FAILED | appName=$appName | uid=${user.uid} | error=${e.javaClass.simpleName}: ${e.message}", e)
                    throw e
                }

                check(registeredSession.uid == user.uid) {
                    "UID tài khoản không khớp với phiên đăng nhập."
                }

                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: PROFILE_LOAD_START | appName=$appName | uid=${user.uid}")
                val profile = try {
                    val p = UserProfileRepository.getProfile(
                        registeredSession,
                        user.uid
                    ) ?: UserProfileRepository.createProfile(
                        registeredSession,
                        user.uid,
                        userName,
                        userEmail
                    )
                    Log.d(GOOGLE_SIGN_IN_TAG, "STEP: PROFILE_LOAD_SUCCESS | appName=$appName | uid=${user.uid}")
                    p
                } catch (e: Exception) {
                    Log.e(GOOGLE_SIGN_IN_TAG, "STEP: PROFILE_LOAD_FAILED | appName=$appName | uid=${user.uid} | error=${e.javaClass.simpleName}: ${e.message}", e)
                    throw e
                }

                try {
                    val ok = AccountSessionManager.switchAccount(
                        registeredSession.account.firebaseAppName
                    )
                    check(ok) { "Không thể chuyển sang tài khoản mới." }
                    switched = true
                    Log.d(GOOGLE_SIGN_IN_TAG, "STEP: ACCOUNT_SWITCH_SUCCESS | appName=$appName | uid=${user.uid}")
                } catch (e: Exception) {
                    Log.e(GOOGLE_SIGN_IN_TAG, "STEP: ACCOUNT_SWITCH_FAILED | appName=$appName | uid=${user.uid} | error=${e.javaClass.simpleName}: ${e.message}", e)
                    throw e
                }

                try {
                    UserProfileManager.applyProfile(
                        context,
                        user.uid,
                        profile
                    )
                    UserProfileManager.setLoggedIn(context, true)
                    Log.d(GOOGLE_SIGN_IN_TAG, "STEP: APPLY_PROFILE_SUCCESS | appName=$appName | uid=${user.uid}")
                } catch (e: Exception) {
                    Log.e(GOOGLE_SIGN_IN_TAG, "STEP: APPLY_PROFILE_FAILED | appName=$appName | uid=${user.uid} | error=${e.javaClass.simpleName}: ${e.message}", e)
                    throw e
                }

                additionalAccountSession = null
                completed = true
                isSuccess = true
                Log.d(GOOGLE_SIGN_IN_TAG, "STEP: COMPLETE_GOOGLE_FLOW | appName=$appName | uid=${user.uid} | success=true")

            } catch (cancelled: GetCredentialCancellationException) {
                Log.w(GOOGLE_SIGN_IN_TAG, "STEP: GOOGLE_CANCELLED | appName=$appName", cancelled)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Log.e(GOOGLE_SIGN_IN_TAG, "STEP: FAILED_GOOGLE_FLOW | appName=$appName | error=${error.javaClass.simpleName}: ${error.message}", error)
                errorMessage = translateFirebaseError(error)

                val cleaned = cleanupAdditionalSession(
                    session = session,
                    previousAppName = previousAppName,
                    registered = registered,
                    switched = switched
                )

                if (cleaned) {
                    additionalAccountSession = null
                } else {
                    errorMessage =
                        (errorMessage ?: "Đăng nhập Google thất bại.") +
                                "\nKhông thể tự động dọn phiên mới. " +
                                "Tài khoản cũ được giữ nguyên nếu việc khôi phục thành công."
                }
            } finally {
                isLoading = false
            }

            onComplete(completed)
        }
    }
}