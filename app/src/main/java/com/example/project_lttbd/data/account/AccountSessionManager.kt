
package com.example.project_lttbd.data.account

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object AccountSessionManager {

    private const val DEFAULT_APP_NAME = "[DEFAULT]"

    private val sessions =
        ConcurrentHashMap<String, AccountSession>()

    @Volatile
    private var initialized = false

    @Volatile
    private var activeAppName: String = DEFAULT_APP_NAME

    private lateinit var appContext: Context

    /**
     * Khởi tạo nền tảng quản lý phiên.
     *
     * Không đăng xuất tài khoản hiện tại.
     * Không xóa FirebaseApp mặc định.
     */
    @Synchronized
    fun initialize(context: Context) {
        if (initialized) return

        appContext = context.applicationContext

        val defaultApp = FirebaseApp.getInstance()
        val defaultAuth = FirebaseAuth.getInstance(defaultApp)
        val defaultFirestore =
            FirebaseFirestore.getInstance(defaultApp)

        val savedAccounts =
            AccountStore.getAccounts(appContext).toMutableList()

        val currentUser = defaultAuth.currentUser

        if (currentUser != null) {
            val defaultAccount = SavedAccount(
                uid = currentUser.uid,
                email = currentUser.email.orEmpty(),
                displayName = currentUser.displayName.orEmpty(),
                firebaseAppName = DEFAULT_APP_NAME,
                isDefaultApp = true
            )

            savedAccounts.removeAll {
                it.firebaseAppName == DEFAULT_APP_NAME
            }

            savedAccounts.add(0, defaultAccount)
        }

        check(
            AccountStore.saveAccounts(
                appContext,
                savedAccounts
            )
        ) {
            "Không thể lưu danh sách tài khoản."
        }

        sessions[DEFAULT_APP_NAME] = AccountSession(
            account = savedAccounts.firstOrNull {
                it.firebaseAppName == DEFAULT_APP_NAME
            } ?: SavedAccount(
                uid = currentUser?.uid.orEmpty(),
                email = currentUser?.email.orEmpty(),
                displayName = currentUser?.displayName.orEmpty(),
                firebaseAppName = DEFAULT_APP_NAME,
                isDefaultApp = true
            ),
            firebaseApp = defaultApp,
            auth = defaultAuth,
            firestore = defaultFirestore
        )

        // Khôi phục các phiên FirebaseApp có tên.
        savedAccounts
            .filterNot { it.isDefaultApp }
            .forEach { account ->
                restoreNamedSession(account)
            }

        val savedActiveName =
            AccountStore.getActiveAppName(appContext)

        activeAppName = savedActiveName
            ?.takeIf { sessions.containsKey(it) }
            ?: DEFAULT_APP_NAME

        // Nếu phiên đã lưu không còn đúng UID thì quay về mặc định.
        val activeSession = sessions[activeAppName]

        if (
            activeSession != null &&
            activeSession.uid.isNotBlank() &&
            !activeSession.isActiveUserValid
        ) {
            activeAppName = DEFAULT_APP_NAME
        }

        check(
            AccountStore.saveActiveAppName(
                appContext,
                activeAppName
            )
        ) {
            "Không thể lưu tài khoản đang hoạt động."
        }

        initialized = true
    }

    private fun restoreNamedSession(
        account: SavedAccount
    ) {
        try {
            val firebaseApp = try {
                FirebaseApp.getInstance(account.firebaseAppName)
            } catch (_: IllegalStateException) {
                FirebaseApp.initializeApp(
                    appContext,
                    FirebaseApp.getInstance().options,
                    account.firebaseAppName
                )
            } ?: return

            val auth = FirebaseAuth.getInstance(firebaseApp)
            val firestore = FirebaseFirestore.getInstance(firebaseApp)

            sessions[account.firebaseAppName] =
                AccountSession(
                    account = account,
                    firebaseApp = firebaseApp,
                    auth = auth,
                    firestore = firestore
                )
        } catch (_: Exception) {
            // Giữ thông tin đã lưu.
            // Phiên không khôi phục được sẽ được xử lý khi người dùng chọn.
        }
    }

    fun isInitialized(): Boolean = initialized

    fun getActiveSession(): AccountSession {
        check(initialized) {
            "AccountSessionManager chưa được khởi tạo."
        }

        return sessions[activeAppName]
            ?: error("Không tìm thấy phiên tài khoản đang hoạt động.")
    }

    fun getSession(
        firebaseAppName: String
    ): AccountSession? {
        check(initialized) {
            "AccountSessionManager chưa được khởi tạo."
        }

        return sessions[firebaseAppName]
    }

    fun getAccounts(): List<SavedAccount> {
        check(initialized) {
            "AccountSessionManager chưa được khởi tạo."
        }

        return AccountStore.getAccounts(appContext)
    }

    fun getActiveAppName(): String {
        check(initialized) {
            "AccountSessionManager chưa được khởi tạo."
        }

        return activeAppName
    }

    /**
     * Tạo FirebaseApp riêng cho một tài khoản mới.
     *
     * Chưa đăng nhập tài khoản tại đây.
     */
    @Synchronized
    fun createNewAccountSession(): AccountSession {
        check(initialized) {
            "AccountSessionManager chưa được khởi tạo."
        }

        val appName = "MMRA_ACCOUNT_${UUID.randomUUID()}"

        return createSession(appName)
    }

    /**
     * Tạo FirebaseApp riêng.
     */
    @Synchronized
    fun createSession(
        firebaseAppName: String
    ): AccountSession {
        check(initialized) {
            "AccountSessionManager chưa được khởi tạo."
        }

        require(firebaseAppName.isNotBlank())
        require(firebaseAppName != DEFAULT_APP_NAME)

        require(!sessions.containsKey(firebaseAppName)) {
            "Phiên FirebaseApp đã tồn tại."
        }

        val firebaseApp = try {
            FirebaseApp.getInstance(firebaseAppName)
        } catch (_: IllegalStateException) {
            FirebaseApp.initializeApp(
                appContext,
                FirebaseApp.getInstance().options,
                firebaseAppName
            )
        } ?: error("Không thể khởi tạo FirebaseApp.")

        val session = AccountSession(
            account = SavedAccount(
                uid = "",
                email = "",
                displayName = "",
                firebaseAppName = firebaseAppName,
                isDefaultApp = false
            ),
            firebaseApp = firebaseApp,
            auth = FirebaseAuth.getInstance(firebaseApp),
            firestore = FirebaseFirestore.getInstance(firebaseApp)
        )

        sessions[firebaseAppName] = session

        return session
    }

    /**
     * Xóa một session tạm chưa đăng ký thành tài khoản chính thức.
     *
     * Chỉ được dùng cho FirebaseApp bổ sung.
     * Không xóa session mặc định, session đang hoạt động
     * hoặc session đã được lưu trong AccountStore.
     */
    @Synchronized
    fun discardUnregisteredSession(
        firebaseAppName: String
    ): Boolean {
        check(initialized)

        if (
            firebaseAppName.isBlank() ||
            firebaseAppName == DEFAULT_APP_NAME ||
            firebaseAppName == activeAppName
        ) {
            return false
        }

        val session = sessions[firebaseAppName]
            ?: return false

        // Không cho xóa tài khoản đã đăng ký chính thức.
        if (session.uid.isNotBlank()) {
            return false
        }

        val isPersisted = AccountStore.getAccounts(appContext)
            .any {
                it.firebaseAppName == firebaseAppName
            }

        if (isPersisted) {
            return false
        }

        return try {
            session.auth.signOut()

            session.firebaseApp.delete()

            sessions.remove(firebaseAppName)

            true
        } catch (_: Exception) {
            // Giữ lại thông tin session trong bộ nhớ để có thể
            // tiếp tục xử lý nếu FirebaseApp chưa được xóa thành công.
            false
        }
    }

    /**
     * Lưu thông tin tài khoản.
     *
     * Không cho phép một UID thuộc hai FirebaseApp khác nhau.
     */
    @Synchronized
    fun saveAccount(
        account: SavedAccount
    ): Boolean {
        check(initialized)

        if (account.uid.isBlank() || account.firebaseAppName.isBlank()) {
            return false
        }

        val session = sessions[account.firebaseAppName]
            ?: return false

        if (session.auth.currentUser?.uid != account.uid) {
            return false
        }

        val duplicatedUid = AccountStore.getAccounts(appContext)
            .any {
                it.uid == account.uid &&
                        it.firebaseAppName != account.firebaseAppName
            }

        if (duplicatedUid) {
            return false
        }

        val updatedSession = session.copy(account = account)

        val accounts = AccountStore.getAccounts(appContext)
            .filterNot {
                it.firebaseAppName == account.firebaseAppName
            }
            .toMutableList()

        accounts.add(account)

        if (!AccountStore.saveAccounts(appContext, accounts)) {
            return false
        }

        sessions[account.firebaseAppName] = updatedSession

        return true
    }

    /**
     * Chọn tài khoản đang hoạt động.
     *
     * Không đăng xuất các tài khoản còn lại.
     */
    @Synchronized
    fun switchAccount(
        firebaseAppName: String
    ): Boolean {
        check(initialized)

        val session = sessions[firebaseAppName]
            ?: return false

        if (!session.isActiveUserValid) {
            return false
        }

        if (
            !AccountStore.saveActiveAppName(
                appContext,
                firebaseAppName
            )
        ) {
            return false
        }

        activeAppName = firebaseAppName

        return true
    }

    /**
     * Kiểm tra phiên còn đăng nhập đúng UID đã lưu không.
     */
    fun isSessionValid(
        firebaseAppName: String
    ): Boolean {
        if (!initialized) return false

        val session = sessions[firebaseAppName]
            ?: return false

        return session.isActiveUserValid
    }

    /**
     * Đăng ký tài khoản sau khi xác thực Firebase thành công.
     *
     * Nếu UID đã thuộc một FirebaseApp khác thì từ chối,
     * không tự động xóa session cũ.
     */
    @Synchronized
    fun registerAuthenticatedAccount(
        firebaseAppName: String,
        displayName: String,
        email: String
    ): AccountSession {
        check(initialized)

        val session = sessions[firebaseAppName]
            ?: error("Không tìm thấy phiên tài khoản.")

        val user = session.auth.currentUser
            ?: error("Đăng nhập chưa thành công.")

        val duplicatedAccount = AccountStore.getAccounts(appContext)
            .firstOrNull {
                it.uid == user.uid &&
                        it.firebaseAppName != firebaseAppName
            }

        check(duplicatedAccount == null) {
            "Tài khoản này đã được thêm vào ứng dụng."
        }

        val account = SavedAccount(
            uid = user.uid,
            email = user.email ?: email,
            displayName = user.displayName
                ?.takeIf { it.isNotBlank() }
                ?: displayName,
            firebaseAppName = firebaseAppName,
            isDefaultApp = session.account.isDefaultApp
        )

        val updatedSession = session.copy(
            account = account
        )

        val accounts = AccountStore.getAccounts(appContext)
            .filterNot {
                it.firebaseAppName == firebaseAppName
            }
            .toMutableList()

        accounts.add(account)

        check(
            AccountStore.saveAccounts(
                appContext,
                accounts
            )
        ) {
            "Không lưu được danh sách tài khoản."
        }

        // Chỉ cập nhật bộ nhớ sau khi lưu thành công.
        sessions[firebaseAppName] = updatedSession

        return updatedSession
    }

    /**
     * Xóa một tài khoản không hoạt động.
     *
     * Không cho phép xóa FirebaseApp mặc định.
     * Không cho phép xóa tài khoản đang hoạt động.
     */
    @Synchronized
    fun removeAccount(
        firebaseAppName: String
    ): Boolean {
        check(initialized)

        if (
            firebaseAppName == DEFAULT_APP_NAME ||
            firebaseAppName == activeAppName
        ) {
            return false
        }

        val session = sessions[firebaseAppName]
            ?: return false

        val oldAccounts = AccountStore.getAccounts(appContext)

        val newAccounts = oldAccounts.filterNot {
            it.firebaseAppName == firebaseAppName
        }

        if (newAccounts.size == oldAccounts.size) {
            return false
        }

        // Lưu danh sách mới trước khi thay đổi session trong bộ nhớ.
        if (!AccountStore.saveAccounts(appContext, newAccounts)) {
            return false
        }

        return try {
            session.auth.signOut()

            session.firebaseApp.delete()

            sessions.remove(firebaseAppName)

            true
        } catch (_: Exception) {
            // Nếu xóa FirebaseApp thất bại, khôi phục danh sách.
            AccountStore.saveAccounts(
                appContext,
                oldAccounts
            )

            false
        }
    }

    /**
     * Tìm session hợp lệ theo UID.
     *
     * Ưu tiên session đang hoạt động nếu UID trùng.
     */
    fun getSessionByUid(uid: String): AccountSession? {
        if (!initialized || uid.isBlank()) return null

        val activeSession = sessions[activeAppName]

        if (
            activeSession != null &&
            activeSession.uid == uid &&
            activeSession.isActiveUserValid
        ) {
            return activeSession
        }

        return sessions.values.firstOrNull {
            it.uid == uid && it.isActiveUserValid
        }
    }
    /**
     * Tìm session đã lưu theo UID, kể cả khi FirebaseAuth
     * hiện không còn đăng nhập đúng tài khoản đó.
     *
     * Chỉ dùng để khôi phục/đăng nhập lại tài khoản.
     */
    fun getSavedSessionByUid(uid: String): AccountSession? {
        if (!initialized || uid.isBlank()) return null

        return sessions.values.firstOrNull {
            it.uid == uid
        }
    }

    fun isActiveSession(
        firebaseAppName: String,
        uid: String
    ): Boolean {
        if (!initialized) return false

        return synchronized(this) {
            activeAppName == firebaseAppName &&
                    sessions[firebaseAppName]?.let {
                        it.uid == uid && it.isActiveUserValid
                    } == true
        }
    }

    fun getActiveAccountUid(): String? {
        if (!initialized) return null

        return getActiveSession()
            .auth.currentUser?.uid
    }
}
