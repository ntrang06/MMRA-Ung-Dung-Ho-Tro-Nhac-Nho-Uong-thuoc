package com.example.project_lttbd

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController

import com.example.project_lttbd.data.account.AccountSession
import com.example.project_lttbd.data.account.AccountSessionManager
import com.example.project_lttbd.data.device.DeviceManager
import com.example.project_lttbd.data.model.AppearancePreferences
import com.example.project_lttbd.data.model.PrivacyPolicyPreferences
import com.example.project_lttbd.data.model.UserProfileManager
import com.example.project_lttbd.data.remote.BackendSessionCheck
import com.example.project_lttbd.data.remote.FirebaseProvider
import com.example.project_lttbd.data.remote.SessionDataCache
import com.example.project_lttbd.notifications.NotificationHelper
import com.example.project_lttbd.notifications.sync.NetworkSyncManager
import com.example.project_lttbd.ui.components.MMRABottomBar
import com.example.project_lttbd.ui.navigation.MMRADestinations
import com.example.project_lttbd.ui.navigation.MMRANavHost
import com.example.project_lttbd.ui.navigation.mmraBottomNavItems
import com.example.project_lttbd.ui.screens.auth.EmailLoginScreen
import com.example.project_lttbd.ui.screens.auth.PrivacyPolicyScreen
import com.example.project_lttbd.ui.theme.MMRATheme
import com.example.project_lttbd.ui.viewmodel.AuthViewModel

private data class PendingNotification(
    val uid: String?,
    val route: String
)

class MainActivity : ComponentActivity() {

    private val pendingNotification =
        mutableStateOf<PendingNotification?>(null)

    private var networkCallbackRegistered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Khởi tạo quản lý phiên trước khi truy cập FirebaseProvider.
        AccountSessionManager.initialize(applicationContext)

        enableEdgeToEdge()
        AppearancePreferences.init(this)

        extractNotificationRoute(intent)

        setContent {
            MMRATheme {

                var privacyAccepted by remember {
                    mutableStateOf(
                        PrivacyPolicyPreferences.hasAccepted(
                            this@MainActivity
                        )
                    )
                }

                if (!privacyAccepted) {
                    PrivacyPolicyScreen(
                        onAccept = {
                            val saved =
                                PrivacyPolicyPreferences.accept(
                                    this@MainActivity
                                )

                            if (saved) {
                                privacyAccepted = true
                            } else {
                                Toast.makeText(
                                    this@MainActivity,
                                    "Chưa lưu được xác nhận. " +
                                            "Vui lòng thử lại.",
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        },
                        onExit = {
                            finish()
                        }
                    )
                } else {

                    LaunchedEffect(Unit) {
                        initializeAppServices()
                    }

                    // Thay đổi khi chuyển FirebaseApp đang hoạt động.
                    var accountSessionVersion by remember {
                        mutableStateOf(0)
                    }

                    // Tài khoản cần xác thực lại khi mở thông báo.
                    var accountToReauthenticate by remember {
                        mutableStateOf<AccountSession?>(null)
                    }

                    val authViewModel: AuthViewModel = viewModel(
                        key = "mmra_notification_reauthentication"
                    )

                    val navController = rememberNavController()

                    val backStackEntry by
                    navController.currentBackStackEntryAsState()

                    val currentRoute =
                        backStackEntry?.destination?.route

                    // Xin quyền gửi thông báo trên Android 13 trở lên.
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        val permissionLauncher =
                            rememberLauncherForActivityResult(
                                contract =
                                    ActivityResultContracts.RequestPermission()
                            ) {
                                syncDeviceIfLoggedIn()
                            }

                        LaunchedEffect(Unit) {
                            val hasPermission =
                                ContextCompat.checkSelfPermission(
                                    this@MainActivity,
                                    Manifest.permission.POST_NOTIFICATIONS
                                ) == PackageManager.PERMISSION_GRANTED

                            if (!hasPermission) {
                                permissionLauncher.launch(
                                    Manifest.permission.POST_NOTIFICATIONS
                                )
                            }
                        }
                    }

                    val targetNotification by pendingNotification

                    /*
                     * Xử lý thông báo:
                     * 1. Kiểm tra UID của thông báo.
                     * 2. Chuyển sang phiên tương ứng nếu phiên còn hợp lệ.
                     * 3. Nếu phiên đã hết hiệu lực, yêu cầu đăng nhập lại.
                     * 4. Chỉ mở route khi UID hiện tại khớp UID thông báo.
                     */
                    LaunchedEffect(
                        targetNotification,
                        currentRoute,
                        accountSessionVersion
                    ) {
                        val notification = targetNotification
                            ?: return@LaunchedEffect

                        if (currentRoute == null) {
                            return@LaunchedEffect
                        }

                        val notificationUid = notification.uid

                        var currentUid =
                            FirebaseProvider.auth.currentUser?.uid

                        // Thông báo thuộc tài khoản khác.
                        if (
                            !notificationUid.isNullOrBlank() &&
                            notificationUid != currentUid
                        ) {
                            // Ưu tiên tìm phiên còn đăng nhập hợp lệ.
                            val validSession =
                                AccountSessionManager.getSessionByUid(
                                    notificationUid
                                )

                            if (validSession != null) {
                                val switched =
                                    AccountSessionManager.switchAccount(
                                        validSession.account.firebaseAppName
                                    )

                                if (!switched) {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Không thể chuyển sang tài khoản " +
                                                "nhận thông báo.",
                                        Toast.LENGTH_LONG
                                    ).show()

                                    pendingNotification.value = null
                                    return@LaunchedEffect
                                }

                                // Xóa cache của tài khoản cũ.
                                SessionDataCache.clearAll()

                                // Nạp lại thông tin theo tài khoản mới.
                                UserProfileManager.init(
                                    this@MainActivity
                                )

                                DeviceManager.syncCurrentDevice(
                                    this@MainActivity,
                                    notificationUid
                                )

                                accountToReauthenticate = null

                                /*
                                 * Yêu cầu NavHost đọc lại FirebaseAuth.
                                 * LaunchedEffect sẽ chạy lại với version mới.
                                 */
                                accountSessionVersion++

                                // Giữ thông báo để lần chạy tiếp theo xử lý.
                                return@LaunchedEffect
                            }

                            // Không có phiên hợp lệ, kiểm tra phiên đã lưu.
                            val savedSession =
                                AccountSessionManager.getSavedSessionByUid(
                                    notificationUid
                                )

                            if (savedSession != null) {
                                // Hiển thị màn hình đăng nhập lại.
                                accountToReauthenticate = savedSession
                                return@LaunchedEffect
                            }

                            // Tài khoản không còn trong danh sách đã lưu.
                            Toast.makeText(
                                this@MainActivity,
                                "Không tìm thấy tài khoản nhận thông báo " +
                                        "đã lưu. Vui lòng thêm lại tài khoản.",
                                Toast.LENGTH_LONG
                            ).show()

                            pendingNotification.value = null
                            return@LaunchedEffect
                        }

                        // Kiểm tra lại UID sau khi xử lý chuyển phiên.
                        currentUid =
                            FirebaseProvider.auth.currentUser?.uid

                        if (currentUid.isNullOrBlank()) {
                            Toast.makeText(
                                this@MainActivity,
                                "Vui lòng đăng nhập để xem thông báo.",
                                Toast.LENGTH_SHORT
                            ).show()

                            pendingNotification.value = null
                            return@LaunchedEffect
                        }

                        // UID thông báo phải trùng với tài khoản hiện tại.
                        if (
                            !notificationUid.isNullOrBlank() &&
                            notificationUid != currentUid
                        ) {
                            Toast.makeText(
                                this@MainActivity,
                                "Tài khoản không khớp với thông báo.",
                                Toast.LENGTH_SHORT
                            ).show()

                            pendingNotification.value = null
                            return@LaunchedEffect
                        }

                        // Chỉ xóa thông báo khi đã xác định đúng tài khoản.
                        pendingNotification.value = null

                        navController.navigate(notification.route) {
                            launchSingleTop = true
                        }
                    }

                    val showBottomBar =
                        mmraBottomNavItems.any {
                            it.route == currentRoute
                        } && currentRoute != MMRADestinations.SCAN

                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {

                        // Nội dung ứng dụng chính.
                        Scaffold(
                            modifier = Modifier.fillMaxSize(),
                            containerColor =
                                MaterialTheme.colorScheme.background,
                            contentColor =
                                MaterialTheme.colorScheme.onBackground,
                            bottomBar = {
                                if (showBottomBar) {
                                    MMRABottomBar(
                                        currentRoute = currentRoute,
                                        onItemClick = { route ->
                                            navController.navigate(route) {
                                                popUpTo(
                                                    navController.graph
                                                        .findStartDestination()
                                                        .id
                                                ) {
                                                    saveState = true
                                                }

                                                launchSingleTop = true
                                                restoreState = true
                                            }
                                        },
                                        modifier = Modifier
                                            .navigationBarsPadding()
                                    )
                                }
                            }
                        ) { innerPadding ->

                            MMRANavHost(
                                navController = navController,
                                accountSessionVersion =
                                    accountSessionVersion,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(innerPadding)
                            )
                        }

                        /*
                         * Màn hình xác thực lại tài khoản nhận thông báo.
                         * Màn hình này nằm phía trên ứng dụng chính.
                         */
                        val reauthSession = accountToReauthenticate

                        if (reauthSession != null) {
                            EmailLoginScreen(
                                onBackClick = {
                                    if (!authViewModel.isLoading) {
                                        accountToReauthenticate = null
                                        pendingNotification.value = null

                                        Toast.makeText(
                                            this@MainActivity,
                                            "Đã hủy xác thực tài khoản.",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    }
                                },
                                onLoginClick = { email, password ->
                                    authViewModel.reauthenticateSavedAccount(
                                        uid = reauthSession.uid,
                                        email = email,
                                        password = password,
                                        context = this@MainActivity
                                    ) { success ->
                                        if (success) {
                                            // Xóa dữ liệu của phiên trước.
                                            SessionDataCache.clearAll()

                                            // Tải lại thông tin tài khoản mới.
                                            UserProfileManager.init(
                                                this@MainActivity
                                            )

                                            // Đồng bộ thiết bị theo UID mới.
                                            DeviceManager.syncCurrentDevice(
                                                this@MainActivity,
                                                reauthSession.uid
                                            )

                                            accountToReauthenticate = null

                                            // Kích hoạt NavHost cập nhật phiên.
                                            accountSessionVersion++
                                        }
                                    }
                                },
                                onOtpLoginClick = {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Chức năng đăng nhập OTP chưa được " +
                                                "tích hợp tại màn hình này.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onGoogleLoginClick = {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Vui lòng đăng nhập bằng email và " +
                                                "mật khẩu để khôi phục phiên này.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onForgotPasswordClick = {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Vui lòng sử dụng chức năng quên mật " +
                                                "khẩu tại màn hình đăng nhập.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                onRegisterClick = {
                                    Toast.makeText(
                                        this@MainActivity,
                                        "Tài khoản này đã được lưu. " +
                                                "Vui lòng đăng nhập lại.",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                },
                                isLoading = authViewModel.isLoading,
                                externalError = authViewModel.errorMessage
                            )
                        }
                    }
                }
            }
        }
    }

    private fun initializeAppServices() {
        NotificationHelper.ensureNotificationChannel(this)

        if (!networkCallbackRegistered) {
            NetworkSyncManager.registerNetworkCallback(this)
            networkCallbackRegistered = true
        }

        if (BuildConfig.DEBUG) {
            BackendSessionCheck.run(this)
        }

        syncDeviceIfLoggedIn()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)

        setIntent(intent)
        extractNotificationRoute(intent)
    }

    private fun extractNotificationRoute(intent: Intent?) {
        if (
            intent == null ||
            intent.getBooleanExtra(
                "mmra_notification_route_consumed",
                false
            )
        ) {
            pendingNotification.value = null
            return
        }

        val explicitDoseId =
            intent.getStringExtra(
                NotificationHelper.EXTRA_DOSE_ID
            )?.trim()

        val notifUid =
            intent.getStringExtra(
                NotificationHelper.EXTRA_UID
            )?.trim()

        val requestedRoute = sequenceOf(
            if (!explicitDoseId.isNullOrEmpty()) {
                "reminder/$explicitDoseId?readOnly=false"
            } else {
                null
            },
            intent.getStringExtra(
                NotificationHelper.EXTRA_DESTINATION
            ),
            intent.getStringExtra("destination")
        )
            .filterNotNull()
            .map { it.trim() }
            .firstOrNull { it.isNotEmpty() }

        val fromFcm =
            intent.hasExtra("gcm.n.analytics_data") ||
                    intent.hasExtra("google.message_id") ||
                    intent.hasExtra("message_id")

        if (requestedRoute == null && !fromFcm) {
            pendingNotification.value = null
            return
        }

        val allowedRoutes = setOf(
            MMRADestinations.HOME,
            MMRADestinations.MEDICINE,
            MMRADestinations.SCHEDULE,
            MMRADestinations.HISTORY,
            MMRADestinations.FAMILY,
            MMRADestinations.ACCOUNT,
            MMRADestinations.MY_ACCOUNT,
            MMRADestinations.NOTIFICATIONS
        )

        val isReminderRoute =
            requestedRoute?.startsWith("reminder/") == true

        val isAllowed =
            requestedRoute != null &&
                    (
                            requestedRoute in allowedRoutes ||
                                    isReminderRoute
                            )

        val finalRoute =
            if (isAllowed) {
                requestedRoute
            } else {
                MMRADestinations.HOME
            }

        pendingNotification.value = PendingNotification(
            uid = notifUid?.takeIf { it.isNotBlank() },
            route = finalRoute
        )

        intent.putExtra(
            "mmra_notification_route_consumed",
            true
        )
    }

    private fun syncDeviceIfLoggedIn() {
        val currentUid =
            FirebaseProvider.auth.currentUser?.uid

        if (!currentUid.isNullOrBlank()) {
            DeviceManager.syncCurrentDevice(
                this,
                currentUid
            )
        }
    }

    override fun onDestroy() {
        if (networkCallbackRegistered) {
            NetworkSyncManager.unregisterNetworkCallback(this)
            networkCallbackRegistered = false
        }

        super.onDestroy()
    }
}
