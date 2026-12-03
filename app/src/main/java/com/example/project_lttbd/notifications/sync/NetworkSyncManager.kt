package com.example.project_lttbd.notifications.sync

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.SystemClock
import android.util.Log
import com.example.project_lttbd.data.remote.FirebaseProvider
import com.google.firebase.auth.FirebaseAuth
import java.util.concurrent.atomic.AtomicBoolean

object NetworkSyncManager {

    private const val TAG = "NetworkSyncManager"

    private const val MIN_SYNC_INTERVAL_MILLIS = 10_000L

    private val isRegistered = AtomicBoolean(false)
    private val syncLock = Any()

    private var networkCallback:
            ConnectivityManager.NetworkCallback? = null

    private var authListener:
            FirebaseAuth.AuthStateListener? = null

    private var lastSyncMillis = 0L
    private var lastSyncUid: String? = null

    private fun hasInternetConnection(
        context: Context
    ): Boolean {
        val manager = context.getSystemService(
            Context.CONNECTIVITY_SERVICE
        ) as? ConnectivityManager ?: return false

        val network = manager.activeNetwork
            ?: return false

        val capabilities =
            manager.getNetworkCapabilities(network)
                ?: return false

        return capabilities.hasCapability(
            NetworkCapabilities.NET_CAPABILITY_INTERNET
        )
    }

    private fun requestReminderSync(
        context: Context,
        reason: String
    ) {
        val appContext = context.applicationContext

        val uid = FirebaseProvider.auth
            .currentUser
            ?.uid
            ?.takeIf { it.isNotBlank() }
            ?: run {
                Log.d(
                    TAG,
                    "Chưa có tài khoản đăng nhập, " +
                            "bỏ qua đồng bộ: $reason"
                )
                return
            }

        if (!hasInternetConnection(appContext)) {
            Log.d(
                TAG,
                "Chưa có kết nối mạng, " +
                        "bỏ qua đồng bộ: $reason"
            )
            return
        }

        val now = SystemClock.elapsedRealtime()

        synchronized(syncLock) {
            if (
                lastSyncUid == uid &&
                now - lastSyncMillis <
                MIN_SYNC_INTERVAL_MILLIS
            ) {
                Log.d(
                    TAG,
                    "Vừa đồng bộ gần đây, " +
                            "bỏ qua: $reason"
                )
                return
            }

            lastSyncUid = uid
            lastSyncMillis = now
        }

        Log.d(
            TAG,
            "Bắt đầu đồng bộ lịch nhắc thuốc. " +
                    "Lý do: $reason"
        )

        MedicationReminderSync.triggerBackgroundResync(
            context = appContext,
            uid = uid
        )
    }

    fun registerNetworkCallback(
        context: Context
    ) {
        if (!isRegistered.compareAndSet(false, true)) {
            return
        }

        val appContext = context.applicationContext

        val manager = appContext.getSystemService(
            Context.CONNECTIVITY_SERVICE
        ) as? ConnectivityManager

        if (manager == null) {
            isRegistered.set(false)

            Log.e(
                TAG,
                "Không tìm thấy ConnectivityManager."
            )
            return
        }

        val callback =
            object : ConnectivityManager.NetworkCallback() {

                override fun onAvailable(network: Network) {
                    requestReminderSync(
                        appContext,
                        "Kết nối mạng khả dụng"
                    )
                }

                override fun onCapabilitiesChanged(
                    network: Network,
                    networkCapabilities: NetworkCapabilities
                ) {
                    if (
                        networkCapabilities.hasCapability(
                            NetworkCapabilities.NET_CAPABILITY_INTERNET
                        )
                    ) {
                        requestReminderSync(
                            appContext,
                            "Trạng thái mạng thay đổi"
                        )
                    }
                }
            }

        try {
            val request = NetworkRequest.Builder()
                .addCapability(
                    NetworkCapabilities.NET_CAPABILITY_INTERNET
                )
                .build()

            manager.registerNetworkCallback(
                request,
                callback
            )

            networkCallback = callback

            val listener =
                FirebaseAuth.AuthStateListener { auth ->

                    if (auth.currentUser != null) {
                        requestReminderSync(
                            appContext,
                            "Tài khoản đã đăng nhập"
                        )
                    } else {
                        synchronized(syncLock) {
                            lastSyncUid = null
                            lastSyncMillis = 0L
                        }
                    }
                }

            authListener = listener

            FirebaseProvider.auth.addAuthStateListener(
                listener
            )

            requestReminderSync(
                appContext,
                "Khởi động ứng dụng"
            )

            Log.d(
                TAG,
                "Đã đăng ký đồng bộ mạng " +
                        "và theo dõi đăng nhập."
            )

        } catch (error: Exception) {
            Log.e(
                TAG,
                "Không thể đăng ký đồng bộ lịch thuốc.",
                error
            )

            try {
                manager.unregisterNetworkCallback(
                    callback
                )
            } catch (_: Exception) {
            }

            authListener?.let { listener ->
                FirebaseProvider.auth
                    .removeAuthStateListener(listener)
            }

            authListener = null
            networkCallback = null
            isRegistered.set(false)
        }
    }

    fun unregisterNetworkCallback(
        context: Context
    ) {
        if (!isRegistered.compareAndSet(true, false)) {
            return
        }

        val manager =
            context.applicationContext.getSystemService(
                Context.CONNECTIVITY_SERVICE
            ) as? ConnectivityManager

        networkCallback?.let { callback ->
            try {
                manager?.unregisterNetworkCallback(
                    callback
                )
            } catch (error: Exception) {
                Log.w(
                    TAG,
                    "Không thể hủy NetworkCallback.",
                    error
                )
            }
        }

        authListener?.let { listener ->
            FirebaseProvider.auth.removeAuthStateListener(
                listener
            )
        }

        networkCallback = null
        authListener = null

        synchronized(syncLock) {
            lastSyncMillis = 0L
            lastSyncUid = null
        }

        Log.d(
            TAG,
            "Đã ngừng theo dõi đồng bộ mạng."
        )
    }
}
