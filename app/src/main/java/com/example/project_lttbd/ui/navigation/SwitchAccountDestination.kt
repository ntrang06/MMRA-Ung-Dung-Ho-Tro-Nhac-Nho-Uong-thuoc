package com.example.project_lttbd.ui.navigation

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.project_lttbd.data.account.AccountSessionManager
import com.example.project_lttbd.data.account.SavedAccount
import com.example.project_lttbd.ui.screens.account.SwitchAccountScreen
import com.example.project_lttbd.ui.screens.auth.EmailLoginScreen
import com.example.project_lttbd.ui.viewmodel.AuthViewModel

@Composable
fun SwitchAccountDestination(
    onBack: () -> Unit,
    onAccountSwitched: () -> Unit
) {
    val context = LocalContext.current

    val authViewModel: AuthViewModel = viewModel(
        key = "mmra_switch_account"
    )

    var showAdditionalLogin by rememberSaveable {
        mutableStateOf(false)
    }

    var selectedAccountForAction by remember {
        mutableStateOf<SavedAccount?>(null)
    }

    var showRemoveConfirmDialog by remember {
        mutableStateOf<SavedAccount?>(null)
    }

    var savedAccountsState by remember {
        mutableStateOf(AccountSessionManager.getAccounts())
    }

    val activeAppName = AccountSessionManager.getActiveAppName()

    val busy = authViewModel.isLoading ||
            authViewModel.isSuccess

    BackHandler(
        enabled = busy || showAdditionalLogin || selectedAccountForAction != null
    ) {
        if (!busy) {
            if (selectedAccountForAction != null) {
                selectedAccountForAction = null
            } else if (showAdditionalLogin) {
                authViewModel.cancelAdditionalAccount()
                showAdditionalLogin = false
            }
        }
    }

    // Đăng nhập/Chuyển tài khoản thành công
    LaunchedEffect(authViewModel.isSuccess) {
        if (authViewModel.isSuccess) {
            onAccountSwitched()
        }
    }

    if (showAdditionalLogin) {
        EmailLoginScreen(
            onBackClick = {
                if (!busy) {
                    authViewModel.cancelAdditionalAccount()
                    showAdditionalLogin = false
                }
            },
            onLoginClick = { email, password ->
                if (!authViewModel.isLoading) {
                    authViewModel.signInAdditionalAccount(
                        email = email,
                        password = password,
                        context = context
                    ) { success ->
                        if (success) {
                            Toast.makeText(context, "Đã thêm tài khoản thành công", Toast.LENGTH_SHORT).show()
                            savedAccountsState = AccountSessionManager.getAccounts()
                            showAdditionalLogin = false
                        } else {
                            authViewModel.prepareAdditionalAccount()
                        }
                    }
                }
            },
            onOtpLoginClick = {
                Toast.makeText(context, "Đăng nhập bổ sung hiện hỗ trợ email và mật khẩu.", Toast.LENGTH_SHORT).show()
            },
            onGoogleLoginClick = {},
            onForgotPasswordClick = {
                Toast.makeText(context, "Vui lòng sử dụng chức năng quên mật khẩu ở màn hình đăng nhập thông thường.", Toast.LENGTH_LONG).show()
            },
            onRegisterClick = {
                Toast.makeText(context, "Đăng ký tài khoản bổ sung hiện chưa được hỗ trợ.", Toast.LENGTH_SHORT).show()
            },
            isLoading = authViewModel.isLoading,
            externalError = authViewModel.errorMessage,
            showGoogleLogin = false
        )
    } else {
        SwitchAccountScreen(
            savedAccounts = savedAccountsState,
            activeAppName = activeAppName,
            onBackClick = {
                if (!busy) {
                    onBack()
                }
            },
            onCancelClick = {
                if (!busy) {
                    onBack()
                }
            },
            onAddAccountClick = {
                if (!busy) {
                    val prepared = authViewModel.prepareAdditionalAccount()
                    if (prepared) {
                        showAdditionalLogin = true
                    }
                }
            },
            onAccountClick = { account ->
                if (!busy) {
                    selectedAccountForAction = account
                }
            },
            onRemoveAccountClick = { account ->
                if (!busy) {
                    showRemoveConfirmDialog = account
                }
            }
        )
    }

    // Dialog lựa chọn khi click vào tài khoản đã lưu
    selectedAccountForAction?.let { account ->
        AlertDialog(
            onDismissRequest = { selectedAccountForAction = null },
            title = { Text("Tài khoản: ${account.email}") },
            text = { Text("Bạn muốn thao tác với tài khoản này?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        selectedAccountForAction = null
                        if (AccountSessionManager.isSessionValid(account.firebaseAppName)) {
                            authViewModel.switchSavedAccount(account.firebaseAppName, context) { success ->
                                if (success) {
                                    Toast.makeText(context, "Đã chuyển sang tài khoản ${account.email}", Toast.LENGTH_SHORT).show()
                                    onAccountSwitched()
                                }
                            }
                        } else {
                            Toast.makeText(context, "Phiên đăng nhập đã hết hạn. Vui lòng thêm lại tài khoản.", Toast.LENGTH_LONG).show()
                        }
                    }
                ) {
                    Text("Đăng nhập")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        selectedAccountForAction = null
                        showRemoveConfirmDialog = account
                    }
                ) {
                    Text("Xóa tài khoản", color = androidx.compose.ui.graphics.Color(0xFFD32F2F))
                }
            }
        )
    }

    // Dialog xác nhận xóa tài khoản khỏi thiết bị
    showRemoveConfirmDialog?.let { account ->
        AlertDialog(
            onDismissRequest = { showRemoveConfirmDialog = null },
            title = { Text("Xóa tài khoản khỏi thiết bị") },
            text = { Text("Bạn có chắc chắn muốn xóa tài khoản ${account.email} khỏi thiết bị này?\n\nLưu ý: Thao tác này không xóa tài khoản trên hệ thống Firebase.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val removed = authViewModel.removeSavedAccount(account.firebaseAppName)
                        showRemoveConfirmDialog = null
                        if (removed) {
                            savedAccountsState = AccountSessionManager.getAccounts()
                            Toast.makeText(context, "Đã xóa tài khoản khỏi thiết bị", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Không thể xóa tài khoản đang hoạt động.", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Xóa", color = androidx.compose.ui.graphics.Color(0xFFD32F2F))
                }
            },
            dismissButton = {
                TextButton(onClick = { showRemoveConfirmDialog = null }) {
                    Text("Hủy")
                }
            }
        )
    }

    if (busy) {
        AlertDialog(
            onDismissRequest = {},
            properties = DialogProperties(
                dismissOnBackPress = false,
                dismissOnClickOutside = false
            ),
            title = {
                Text("Đang xử lý")
            },
            text = {
                Text(
                    if (authViewModel.isSuccess) {
                        "Đang chuẩn bị dữ liệu tài khoản."
                    } else {
                        "Đang xác thực và tải hồ sơ. Vui lòng chờ."
                    }
                )
            },
            confirmButton = {}
        )
    }

    if (!showAdditionalLogin) {
        authViewModel.errorMessage?.let { message ->
            AlertDialog(
                onDismissRequest = {
                    authViewModel.clearError()
                },
                title = {
                    Text("Thông báo")
                },
                text = {
                    Text(message)
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            authViewModel.clearError()
                        }
                    ) {
                        Text("Đóng")
                    }
                }
            )
        }
    }
}
