
package com.example.project_lttbd.ui.screens.account

import android.util.Patterns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

import com.example.project_lttbd.R
import com.example.project_lttbd.data.model.UserProfileManager
import com.example.project_lttbd.data.remote.FirebaseProvider
import com.example.project_lttbd.data.remote.UserProfileRepository

import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseTooManyRequestsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthRecentLoginRequiredException
import com.google.firebase.auth.FirebaseAuthUserCollisionException

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import android.util.Log

@Composable
fun EditEmailScreen(
    modifier: Modifier = Modifier,
    onBackClick: () -> Unit = {},
    onContinueVerify: () -> Unit = {},
    onCancelClick: () -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val auth = FirebaseProvider.auth

    val primary = Color(0xFF0F5B51)
    val darkText = Color(0xFF0A3C35)
    val secondary = Color(0xFF5A6E6A)
    val light = Color(0xFFE0F0EC)
    val border = Color(0xFFE2E8E6)

    val currentEmail =
        auth.currentUser?.email.orEmpty()
            .ifBlank {
                UserProfileManager.email
            }

    var newEmail by rememberSaveable {
        mutableStateOf("")
    }

    var pendingEmail by rememberSaveable {
        mutableStateOf("")
    }

    var step by rememberSaveable {
        mutableIntStateOf(1)
    }

    var loading by remember {
        mutableStateOf(false)
    }

    var finished by remember {
        mutableStateOf(false)
    }

    var leftApp by remember {
        mutableStateOf(false)
    }

    var errorMessage by remember {
        mutableStateOf<String?>(null)
    }

    var infoMessage by remember {
        mutableStateOf<String?>(null)
    }

    fun errorText(exception: Exception): String {
        return when (exception) {
            is FirebaseAuthRecentLoginRequiredException ->
                "Để bảo vệ tài khoản, vui lòng " +
                        "đăng nhập lại trước khi đổi email."

            is FirebaseAuthUserCollisionException ->
                "Email này đã được sử dụng. " +
                        "Vui lòng chọn email khác."

            is FirebaseAuthInvalidUserException ->
                "Phiên đăng nhập không còn hợp lệ. " +
                        "Vui lòng đăng nhập lại."

            is FirebaseTooManyRequestsException ->
                "Bạn đã thực hiện quá nhiều yêu cầu. " +
                        "Vui lòng thử lại sau."

            is FirebaseNetworkException ->
                "Không thể kết nối mạng. " +
                        "Vui lòng kiểm tra Internet."

            else ->
                "Chưa thực hiện được yêu cầu. " +
                        "Vui lòng thử lại sau."
        }
    }

    fun goBack() {
        if (loading || finished) return

        if (step == 2) {
            step = 1
            errorMessage = null
            infoMessage = null
        } else {
            onBackClick()
        }
    }
    fun sendVerification(email: String) {
        if (loading || finished) return

        loading = true
        errorMessage = null
        infoMessage = null

        scope.launch {
            try {
                val user = auth.currentUser
                    ?: throw IllegalStateException(
                        "Phiên đăng nhập đã kết thúc."
                    )

                val originalUid = user.uid

                auth.setLanguageCode("vi")

                user.verifyBeforeUpdateEmail(
                    email
                ).await()

                check(
                    auth.currentUser?.uid == originalUid
                )

                pendingEmail = email
                step = 2

                infoMessage =
                    "Đã gửi liên kết xác minh. " +
                            "Vui lòng kiểm tra email mới."

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (exception: Exception) {
                errorMessage = errorText(exception)

            } finally {
                loading = false
            }
        }
    }
    fun checkVerification() {
        if (
            step != 2 ||
            pendingEmail.isBlank() ||
            loading ||
            finished
        ) {
            return
        }

        loading = true
        errorMessage = null
        infoMessage = null

        scope.launch {
            try {
                val user = auth.currentUser
                    ?: throw IllegalStateException(
                        "Phiên đăng nhập đã kết thúc."
                    )

                val originalUid = user.uid

                user.reload().await()

                val updatedUser = auth.currentUser
                    ?: throw IllegalStateException(
                        "Phiên đăng nhập đã kết thúc."
                    )

                check(updatedUser.uid == originalUid) {
                    "Tài khoản đã thay đổi."
                }

                val verifiedEmail =
                    updatedUser.email.orEmpty()

                if (
                    !verifiedEmail.equals(
                        pendingEmail,
                        ignoreCase = true
                    )
                ) {
                    infoMessage =
                        "Email mới chưa được xác minh. " +
                                "Vui lòng bấm liên kết trong " +
                                "thư rồi kiểm tra lại."

                    return@launch
                }
                try {
                    UserProfileRepository.updateProfile(
                        originalUid,
                        mapOf(
                            "email" to verifiedEmail
                        )
                    )
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (exception: Exception) {
                    Log.w(
                        "MMRA_EMAIL_CHANGE",
                        "Chưa đồng bộ được hồ sơ sau khi đổi email.",
                        exception
                    )
                }

                check(
                    auth.currentUser?.uid == originalUid
                ) {
                    "Tài khoản đã thay đổi."
                }

                UserProfileManager.email =
                    verifiedEmail

                UserProfileManager.saveProfileInfo(
                    context
                )

                finished = true

                Toast.makeText(
                    context,
                    "Đổi email thành công. " +
                            "Vui lòng đăng nhập bằng email mới.",
                    Toast.LENGTH_LONG
                ).show()
                onContinueVerify()

            } catch (cancelled: CancellationException) {
                throw cancelled

            } catch (exception: FirebaseAuthInvalidUserException) {
                finished = true

                Toast.makeText(
                    context,
                    "Phiên đăng nhập đã thay đổi. " +
                            "Vui lòng đăng nhập bằng email mới.",
                    Toast.LENGTH_LONG
                ).show()

                onContinueVerify()

            } catch (exception: Exception) {
                errorMessage = errorText(exception)

            } finally {
                loading = false
            }
        }
    }
    DisposableEffect(
        lifecycleOwner,
        step,
        pendingEmail
    ) {
        val observer = LifecycleEventObserver {
                _, event ->

            when (event) {
                Lifecycle.Event.ON_STOP -> {
                    if (step == 2) {
                        leftApp = true
                    }
                }

                Lifecycle.Event.ON_RESUME -> {
                    if (
                        leftApp &&
                        step == 2 &&
                        pendingEmail.isNotBlank()
                    ) {
                        leftApp = false
                        checkVerification()
                    }
                }

                else -> Unit
            }
        }

        lifecycleOwner.lifecycle.addObserver(
            observer
        )

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(
                observer
            )
        }
    }

    BackHandler(
        enabled = !finished
    ) {
        goBack()
    }

    Surface(
        modifier = modifier.fillMaxSize(),
        color = Color(0xFFFAFDFB)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .verticalScroll(
                    rememberScrollState()
                )
                .padding(
                    horizontal = 24.dp,
                    vertical = 16.dp
                )
        ) {

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    modifier = Modifier
                        .size(44.dp)
                        .clickable(
                            enabled = !loading && !finished
                        ) {
                            goBack()
                        },
                    color = light,
                    shape = CircleShape
                ) {
                    Box(
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            painter = painterResource(
                                R.drawable.ic_back
                            ),
                            contentDescription = "Quay lại",
                            tint = primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(Modifier.width(16.dp))

                Column {
                    Text(
                        text = "Sửa email",
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        color = darkText
                    )

                    Text(
                        text = "Thông tin cá nhân • Bước $step / 2",
                        fontSize = 13.sp,
                        color = secondary
                    )
                }
            }

            Spacer(Modifier.height(28.dp))

            Text(
                text = if (step == 1) {
                    "Đổi email liên kết"
                } else {
                    "Xác minh email mới"
                },
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                color = darkText
            )

            Spacer(Modifier.height(12.dp))

            Text(
                text = if (step == 1) {
                    "Email mới sẽ được dùng để " +
                            "đăng nhập và khôi phục mật khẩu."
                } else {
                    "Hãy mở email mới và bấm " +
                            "liên kết xác minh. Sau khi " +
                            "xác minh thành công, MMRA " +
                            "sẽ đưa bạn về màn Đăng nhập."
                },
                fontSize = 14.sp,
                lineHeight = 21.sp,
                color = secondary
            )

            Spacer(Modifier.height(24.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                border = BorderStroke(
                    1.dp,
                    border
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement =
                        Arrangement.spacedBy(14.dp)
                ) {

                    if (step == 1) {
                        Text(
                            text = "Email hiện tại",
                            fontSize = 13.sp,
                            color = secondary
                        )

                        Text(
                            text = currentEmail,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = darkText
                        )

                        Spacer(Modifier.height(6.dp))

                        Text(
                            text = "Email mới",
                            fontWeight = FontWeight.Bold,
                            color = darkText
                        )

                        OutlinedTextField(
                            value = newEmail,
                            onValueChange = {
                                newEmail = it
                                errorMessage = null
                            },
                            placeholder = {
                                Text("Nhập email mới")
                            },
                            keyboardOptions =
                                KeyboardOptions(
                                    keyboardType =
                                        KeyboardType.Email
                                ),
                            enabled = !loading,
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            colors =
                                OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = primary,
                                    unfocusedBorderColor = border
                                ),
                            modifier = Modifier.fillMaxWidth()
                        )

                    } else {
                        Text(
                            text = "Email cần xác minh",
                            fontSize = 13.sp,
                            color = secondary
                        )

                        Text(
                            text = pendingEmail,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold,
                            color = primary
                        )

                        HorizontalDivider(color = border)

                        Text(
                            text = "Cách xác minh",
                            fontWeight = FontWeight.Bold,
                            color = darkText
                        )

                        Text(
                            text =
                                "1. Mở hộp thư email mới.\n" +
                                        "2. Bấm liên kết xác minh.\n" +
                                        "3. Quay lại MMRA.\n" +
                                        "4. Đăng nhập bằng email mới " +
                                        "sau khi thay đổi thành công.",
                            fontSize = 14.sp,
                            lineHeight = 23.sp,
                            color = secondary
                        )

                        Text(
                            text = "Nếu chưa thấy thư, hãy " +
                                    "kiểm tra cả mục Thư rác.",
                            fontSize = 13.sp,
                            color = secondary
                        )
                    }

                    infoMessage?.let { message ->
                        Text(
                            text = message,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = primary
                        )
                    }

                    errorMessage?.let { message ->
                        Text(
                            text = message,
                            fontSize = 13.sp,
                            lineHeight = 19.sp,
                            color = Color(0xFFB3261E)
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            Button(
                enabled = !loading && !finished,
                onClick = {
                    if (step == 1) {
                        val email = newEmail.trim()

                        if (
                            !Patterns.EMAIL_ADDRESS
                                .matcher(email)
                                .matches()
                        ) {
                            errorMessage =
                                "Vui lòng nhập email hợp lệ."

                        } else if (
                            email.equals(
                                currentEmail,
                                ignoreCase = true
                            )
                        ) {
                            errorMessage =
                                "Email mới phải khác " +
                                        "email hiện tại."

                        } else {
                            sendVerification(email)
                        }

                    } else {
                        checkVerification()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = primary
                )
            ) {
                if (loading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        color = Color.White,
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        text = if (step == 1) {
                            "Tiếp tục xác minh email"
                        } else {
                            "Kiểm tra xác minh"
                        },
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color.White
                    )
                }
            }

            if (step == 2) {
                Spacer(Modifier.height(12.dp))

                TextButton(
                    enabled = !loading && !finished,
                    onClick = {
                        sendVerification(
                            pendingEmail
                        )
                    },
                    modifier = Modifier.align(
                        Alignment.CenterHorizontally
                    )
                ) {
                    Text(
                        text = "Gửi lại email xác minh",
                        color = primary
                    )
                }

                OutlinedButton(
                    enabled = !loading && !finished,
                    onClick = {
                        goBack()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Thay đổi email mới")
                }
            }

            Spacer(Modifier.height(20.dp))

            Surface(
                color = Color(0xFFEFF6F4),
                shape = RoundedCornerShape(12.dp)
            ) {
                Text(
                    text = "Sau khi xác minh thành công, " +
                            "bạn cần đăng nhập lại bằng email mới. " +
                            "Thuốc và lịch uống đã lưu " +
                            "vẫn thuộc tài khoản cũ.",
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                    color = secondary,
                    modifier = Modifier.padding(16.dp)
                )
            }

            Spacer(Modifier.height(24.dp))

            Text(
                text = "Hủy",
                fontSize = 14.sp,
                fontWeight = FontWeight.Bold,
                color = secondary,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .clickable(
                        enabled = !loading && !finished
                    ) {
                        onCancelClick()
                    }
                    .padding(12.dp)
            )
        }
    }
}
