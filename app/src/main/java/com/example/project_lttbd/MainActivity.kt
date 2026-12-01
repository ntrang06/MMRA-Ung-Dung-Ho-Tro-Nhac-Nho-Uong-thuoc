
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.project_lttbd.data.debug.FirebaseAuthDebug
import com.example.project_lttbd.data.device.DeviceManager
import com.example.project_lttbd.data.model.PrivacyPolicyPreferences
import com.example.project_lttbd.data.remote.BackendSessionCheck
import com.example.project_lttbd.data.remote.FirebaseProvider
import com.example.project_lttbd.notifications.NotificationHelper
import com.example.project_lttbd.notifications.sync.NetworkSyncManager
import com.example.project_lttbd.ui.components.MMRABottomBar
import com.example.project_lttbd.ui.navigation.MMRADestinations
import com.example.project_lttbd.ui.navigation.MMRANavHost
import com.example.project_lttbd.ui.navigation.mmraBottomNavItems
import com.example.project_lttbd.ui.screens.auth.PrivacyPolicyScreen
import com.example.project_lttbd.ui.theme.MMRATheme

class MainActivity : ComponentActivity() {

    private val pendingDestination =
        mutableStateOf<String?>(null)

    private var networkCallbackRegistered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()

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

                    val navController =
                        rememberNavController()

                    val backStackEntry by
                    navController
                        .currentBackStackEntryAsState()

                    val currentRoute =
                        backStackEntry?.destination?.route

                    if (
                        Build.VERSION.SDK_INT >=
                        Build.VERSION_CODES.TIRAMISU
                    ) {
                        val permissionLauncher =
                            rememberLauncherForActivityResult(
                                contract =
                                    ActivityResultContracts
                                        .RequestPermission()
                            ) { _ ->
                                syncDeviceIfLoggedIn()
                            }

                        LaunchedEffect(Unit) {
                            val hasPermission =
                                ContextCompat.checkSelfPermission(
                                    this@MainActivity,
                                    Manifest.permission
                                        .POST_NOTIFICATIONS
                                ) == PackageManager
                                    .PERMISSION_GRANTED

                            if (!hasPermission) {
                                permissionLauncher.launch(
                                    Manifest.permission
                                        .POST_NOTIFICATIONS
                                )
                            }
                        }
                    }

                    val targetRoute by pendingDestination

                    LaunchedEffect(
                        targetRoute,
                        currentRoute
                    ) {
                        val route = targetRoute
                            ?.takeIf { it.isNotBlank() }
                            ?: return@LaunchedEffect

                        if (currentRoute == null) {
                            return@LaunchedEffect
                        }

                        pendingDestination.value = null

                        if (
                            FirebaseProvider.auth
                                .currentUser == null
                        ) {
                            Toast.makeText(
                                this@MainActivity,
                                "Vui lòng đăng nhập " +
                                        "để xem thông báo.",
                                Toast.LENGTH_SHORT
                            ).show()

                            navController.navigate(
                                MMRADestinations.LOGIN
                            ) {
                                popUpTo(0) {
                                    inclusive = true
                                }
                                launchSingleTop = true
                            }

                        } else {
                            navController.navigate(route) {
                                launchSingleTop = true
                            }
                        }
                    }

                    val showBottomBar =
                        mmraBottomNavItems.any {
                            it.route == currentRoute
                        } &&
                                currentRoute !=
                                MMRADestinations.SCAN

                    Scaffold(
                        modifier = Modifier.fillMaxSize(),
                        bottomBar = {
                            if (showBottomBar) {
                                MMRABottomBar(
                                    currentRoute = currentRoute,
                                    onItemClick = { route ->
                                        navController.navigate(
                                            route
                                        ) {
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
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                        )
                    }
                }
            }
        }
    }

    private fun initializeAppServices() {
        NotificationHelper.ensureNotificationChannel(
            this
        )

        if (!networkCallbackRegistered) {
            NetworkSyncManager.registerNetworkCallback(
                this
            )
            networkCallbackRegistered = true
        }

        // Chi chay cac cong cu debug
        // trong ban phat trien.
        if (BuildConfig.DEBUG) {
            BackendSessionCheck.run(this)
            FirebaseAuthDebug.copyIdTokenForLocalTesting(
                this
            )
        }

        // Khong ghi FCM token ra Logcat
        // trong ban phat hanh.
        syncDeviceIfLoggedIn()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        extractNotificationRoute(intent)
    }

    private fun extractNotificationRoute(
        intent: Intent?
    ) {
        if (
            intent == null ||
            intent.getBooleanExtra(
                "mmra_notification_route_consumed",
                false
            )
        ) {
            pendingDestination.value = null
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

        val currentUid =
            FirebaseProvider.auth.currentUser?.uid

        if (
            !notifUid.isNullOrEmpty() &&
            !currentUid.isNullOrEmpty() &&
            notifUid != currentUid
        ) {
            pendingDestination.value = null
            return
        }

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
            pendingDestination.value = null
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
            requestedRoute?.startsWith(
                "reminder/"
            ) == true

        val isAllowed =
            requestedRoute != null &&
                    (
                            requestedRoute in allowedRoutes ||
                                    isReminderRoute
                            )

        pendingDestination.value =
            if (isAllowed) {
                requestedRoute
            } else {
                MMRADestinations.HOME
            }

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
            NetworkSyncManager.unregisterNetworkCallback(
                this
            )
            networkCallbackRegistered = false
        }

        super.onDestroy()
    }
}
