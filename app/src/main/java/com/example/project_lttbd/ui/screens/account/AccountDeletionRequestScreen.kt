package com.example.project_lttbd.ui.screens.account

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.project_lttbd.data.remote.ApiConfig
import com.example.project_lttbd.data.remote.BackendSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import java.util.concurrent.TimeUnit

private data class DeletionRequestDto(
    val status: String = "",
    val requestedAt: String? = null
)

private data class DeletionPreviewDto(
    val userDocuments: Int = 0,
    val familyLinks: Int = 0,
    val familyInvitations: Int = 0,
    val passwordResetRecords: Int = 0,
    val deletionExecuted: Boolean = false
)

private data class ConfirmDeletionBody(
    val confirmation: String
)

private data class ConfirmDeletionDto(
    val status: String = "",
    val confirmedAt: String? = null,
    val deletionExecuted: Boolean = false
)

private interface AccountDeletionApi {

    @GET("api/v1/auth/account-deletion/requests/me")
    suspend fun getRequest(
        @Header("Authorization")
        token: String
    ): Response<DeletionRequestDto>

    @POST("api/v1/auth/account-deletion/requests")
    suspend fun createRequest(
        @Header("Authorization")
        token: String
    ): Response<DeletionRequestDto>

    @GET("api/v1/auth/account-deletion/preview")
    suspend fun getPreview(
        @Header("Authorization")
        token: String
    ): Response<DeletionPreviewDto>

    @POST("api/v1/auth/account-deletion/confirm")
    suspend fun confirmRequest(
        @Header("Authorization")
        token: String,
        @Body
        body: ConfirmDeletionBody
    ): Response<ConfirmDeletionDto>
}

private object AccountDeletionClient {

    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(
                ApiConfig.CONNECT_TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )
            .readTimeout(
                ApiConfig.READ_TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )
            .callTimeout(
                ApiConfig.CALL_TIMEOUT_SECONDS,
                TimeUnit.SECONDS
            )
            .retryOnConnectionFailure(false)
            .build()
    }

    val api: AccountDeletionApi by lazy {
        Retrofit.Builder()
            .baseUrl(ApiConfig.BASE_URL)
            .client(client)
            .addConverterFactory(
                GsonConverterFactory.create()
            )
            .build()
            .create(AccountDeletionApi::class.java)
    }
}

private fun deletionStatusLabel(
    status: String?
): String {
    return when (status) {
        "pending" -> "Đã tiếp nhận yêu cầu"
        "confirmed" -> "Đã xác nhận yêu cầu"
        "processing" -> "Đang xử lý"
        "failed" -> "Xử lý chưa thành công"
        "completed" -> "Hệ thống ghi nhận hoàn tất"
        else -> "Chưa có yêu cầu"
    }
}

private fun deletionErrorMessage(
    code: Int
): String {
    return when (code) {
        401 -> "Phiên xác thực không hợp lệ hoặc " +
                "bạn chưa đăng nhập lại gần đây. " +
                "Vui lòng đăng nhập lại trước khi xác nhận."

        403 -> "Bạn không có quyền thực hiện thao tác."

        404 -> "Chưa tìm thấy yêu cầu xóa tài khoản."

        409 -> "Yêu cầu không ở trạng thái " +
                "cho phép thao tác."

        422 -> "Thông tin xác nhận không hợp lệ."

        503 -> "Dịch vụ tạm thời không khả dụng."

        else -> "Máy chủ trả về lỗi HTTP $code."
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AccountDeletionRequestScreen(
    onBackClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    val keyboardController =
        LocalSoftwareKeyboardController.current

    val focusManager = LocalFocusManager.current

    val inputRequester = remember {
        BringIntoViewRequester()
    }

    var loading by remember {
        mutableStateOf(true)
    }

    var submitting by remember {
        mutableStateOf(false)
    }

    var requestStatus by remember {
        mutableStateOf<String?>(null)
    }

    var requestChecked by remember {
        mutableStateOf(false)
    }

    var preview by remember {
        mutableStateOf<DeletionPreviewDto?>(null)
    }

    var confirmationInput by remember {
        mutableStateOf("")
    }

    var acknowledged by remember {
        mutableStateOf(false)
    }

    var showConfirmDialog by remember {
        mutableStateOf(false)
    }

    var message by remember {
        mutableStateOf("")
    }

    suspend fun refreshData() {
        loading = true
        preview = null
        requestChecked = false
        message = ""

        try {
            val token =
                BackendSession.authorizationHeader()

            val requestResponse =
                AccountDeletionClient.api
                    .getRequest(token)

            when {
                requestResponse.isSuccessful -> {
                    val result = requestResponse.body()

                    if (result != null) {
                        requestStatus = result.status
                        requestChecked = true
                    } else {
                        message =
                            "Không đọc được trạng thái yêu cầu."
                    }
                }

                requestResponse.code() == 404 -> {
                    requestStatus = null
                    requestChecked = true
                }

                else -> {
                    message = deletionErrorMessage(
                        requestResponse.code()
                    )
                }
            }

            val previewResponse =
                AccountDeletionClient.api
                    .getPreview(token)

            if (previewResponse.isSuccessful) {
                preview = previewResponse.body()
            } else {
                message +=
                    "\nKhông tải được bản kiểm kê dữ liệu: " +
                            deletionErrorMessage(
                                previewResponse.code()
                            )
            }

        } catch (error: CancellationException) {
            throw error

        } catch (error: Exception) {
            message =
                "Không kết nối được Backend. " +
                        "Vui lòng kiểm tra mạng và thử lại."

        } finally {
            loading = false
        }
    }

    BackHandler(
        onBack = onBackClick
    )

    LaunchedEffect(Unit) {
        refreshData()
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!submitting) {
                    showConfirmDialog = false
                }
            },
            title = {
                Text("Xác nhận yêu cầu xóa")
            },
            text = {
                Text(
                    "Sau khi xác nhận, tài khoản có thể " +
                            "bị khóa quyền thêm, sửa hoặc xóa " +
                            "dữ liệu trong ứng dụng.\n\n" +
                            "Dữ liệu chưa bị xóa ngay. " +
                            "Chỉ tiếp tục nếu đây là tài khoản " +
                            "kiểm thử hoặc bạn thực sự muốn " +
                            "xác nhận yêu cầu."
                )
            },
            confirmButton = {
                TextButton(
                    enabled = !submitting,
                    onClick = {
                        showConfirmDialog = false

                        scope.launch {
                            submitting = true
                            message = ""

                            try {
                                val token =
                                    BackendSession
                                        .authorizationHeader()

                                val response =
                                    AccountDeletionClient.api
                                        .confirmRequest(
                                            token,
                                            ConfirmDeletionBody(
                                                confirmation =
                                                    "XOA TAI KHOAN"
                                            )
                                        )

                                if (response.isSuccessful) {
                                    val result = response.body()

                                    if (
                                        result?.status ==
                                        "confirmed" &&
                                        !result.deletionExecuted
                                    ) {
                                        requestStatus = "confirmed"
                                        requestChecked = true

                                        confirmationInput = ""
                                        acknowledged = false

                                        message =
                                            "Đã xác nhận yêu cầu. " +
                                                    "Hệ thống chưa thực hiện " +
                                                    "xóa dữ liệu."
                                    } else {
                                        message =
                                            "Phản hồi cần kiểm tra lại. " +
                                                    "Hãy tải lại trạng thái."
                                    }
                                } else {
                                    message =
                                        deletionErrorMessage(
                                            response.code()
                                        )
                                }

                            } catch (
                                error: CancellationException
                            ) {
                                throw error

                            } catch (error: Exception) {
                                message =
                                    "Không xác định được kết quả. " +
                                            "Hãy kiểm tra lại trạng thái " +
                                            "trước khi thao tác tiếp."

                            } finally {
                                submitting = false
                            }
                        }
                    }
                ) {
                    Text("Xác nhận")
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !submitting,
                    onClick = {
                        showConfirmDialog = false
                    }
                ) {
                    Text("Hủy")
                }
            }
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .imePadding(),
        color = Color(0xFFFAFDFB)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState)
                .padding(
                    horizontal = 20.dp,
                    vertical = 16.dp
                ),
            verticalArrangement =
                Arrangement.spacedBy(16.dp)
        ) {

            TextButton(
                enabled = !submitting,
                onClick = onBackClick
            ) {
                Text("← Quay lại hồ sơ")
            }

            Text(
                text = "Xóa tài khoản MMRA",
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0F5B51)
            )

            Text(
                text = "Kiểm tra dữ liệu, gửi yêu cầu " +
                        "và xác nhận ý định xóa tài khoản.",
                fontSize = 14.sp
            )

            HorizontalDivider()

            if (loading) {

                Row(
                    verticalAlignment =
                        Alignment.CenterVertically,
                    horizontalArrangement =
                        Arrangement.spacedBy(12.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp)
                    )

                    Text("Đang kiểm tra dữ liệu...")
                }

            } else {

                Text(
                    text = "Trạng thái: " +
                            deletionStatusLabel(
                                requestStatus
                            ),
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0F5B51)
                )

                OutlinedButton(
                    enabled = !submitting,
                    onClick = {
                        scope.launch {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            refreshData()
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Kiểm tra lại trạng thái")
                }

                if (preview != null) {

                    val data = preview!!

                    Text(
                        text = "Dữ liệu liên quan",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text =
                            "Tài liệu người dùng: " +
                                    "${data.userDocuments}\n" +
                                    "Liên kết gia đình: " +
                                    "${data.familyLinks}\n" +
                                    "Lời mời gia đình: " +
                                    "${data.familyInvitations}\n" +
                                    "Bản ghi khôi phục mật khẩu: " +
                                    "${data.passwordResetRecords}",
                        fontSize = 14.sp,
                        lineHeight = 24.sp
                    )

                    Text(
                        text = "Các số liệu trên là kết quả " +
                                "kiểm kê tại thời điểm truy vấn, " +
                                "không phải xác nhận dữ liệu " +
                                "đã được xóa.",
                        fontSize = 13.sp,
                        color = Color.Gray
                    )
                }

                if (
                    requestChecked &&
                    requestStatus == null
                ) {
                    Button(
                        enabled = !submitting,
                        onClick = {
                            scope.launch {
                                submitting = true
                                message = ""

                                try {
                                    val token =
                                        BackendSession
                                            .authorizationHeader()

                                    val response =
                                        AccountDeletionClient.api
                                            .createRequest(token)

                                    if (response.isSuccessful) {
                                        val result =
                                            response.body()

                                        if (result != null) {
                                            requestStatus =
                                                result.status

                                            message =
                                                "Yêu cầu đã được " +
                                                        "ghi nhận. " +
                                                        "Chưa xóa dữ liệu."
                                        } else {
                                            message =
                                                "Vui lòng kiểm tra " +
                                                        "lại trạng thái."
                                        }
                                    } else {
                                        message =
                                            deletionErrorMessage(
                                                response.code()
                                            )
                                    }

                                } catch (
                                    error: CancellationException
                                ) {
                                    throw error

                                } catch (error: Exception) {
                                    message =
                                        "Không xác định được kết quả. " +
                                                "Vui lòng kiểm tra lại " +
                                                "trạng thái."

                                } finally {
                                    submitting = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Gửi yêu cầu xóa tài khoản")
                    }
                }

                if (
                    requestChecked &&
                    requestStatus == "pending"
                ) {

                    HorizontalDivider()

                    Text(
                        text = "Xác nhận yêu cầu",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Bold
                    )

                    Text(
                        text = "Để xác nhận, bạn cần đăng nhập " +
                                "lại trong vòng 5 phút gần nhất. " +
                                "Hãy nhập chính xác:",
                        fontSize = 14.sp
                    )

                    Text(
                        text = "XOA TAI KHOAN",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFD32F2F)
                    )

                    OutlinedTextField(
                        value = confirmationInput,
                        onValueChange = {
                            confirmationInput = it
                        },
                        label = {
                            Text("Nhập cụm từ xác nhận")
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                keyboardController?.hide()
                                focusManager.clearFocus()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .bringIntoViewRequester(
                                inputRequester
                            )
                            .onFocusChanged { state ->
                                if (state.isFocused) {
                                    scope.launch {
                                        delay(250)
                                        inputRequester
                                            .bringIntoView()
                                    }
                                }
                            }
                    )

                    Row(
                        verticalAlignment =
                            Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = acknowledged,
                            onCheckedChange = {
                                acknowledged = it
                            }
                        )

                        Text(
                            text = "Tôi hiểu rằng tài khoản " +
                                    "có thể bị khóa chỉnh sửa " +
                                    "sau khi xác nhận.",
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Button(
                        enabled =
                            !submitting &&
                                    preview != null &&
                                    confirmationInput ==
                                    "XOA TAI KHOAN" &&
                                    acknowledged,
                        onClick = {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            showConfirmDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(
                            containerColor =
                                Color(0xFFD32F2F)
                        )
                    ) {
                        Text("Xác nhận yêu cầu xóa")
                    }

                    Text(
                        text = "Bạn có thể vuốt lên hoặc " +
                                "nhấn Xong trên bàn phím để " +
                                "xem nút xác nhận.",
                        fontSize = 12.sp,
                        color = Color.Gray
                    )
                }

                if (requestStatus == "confirmed") {
                    Text(
                        text = "Yêu cầu đã được xác nhận. " +
                                "Dữ liệu chưa bị xóa bởi thao tác " +
                                "xác nhận này. Bạn có thể bị " +
                                "hạn chế chỉnh sửa tài khoản " +
                                "trong thời gian xử lý.",
                        color = Color(0xFF9A5112),
                        fontSize = 14.sp
                    )
                }

                if (message.isNotBlank()) {
                    Text(
                        text = message,
                        fontSize = 14.sp,
                        color = Color(0xFF9A5112)
                    )
                }
            }

            HorizontalDivider()

            Text(
                text = "MMRA không xóa dữ liệu ngay " +
                        "khi bạn gửi hoặc xác nhận yêu cầu. " +
                        "Việc xử lý dữ liệu thực tế cần " +
                        "được hoàn thiện và kiểm thử an toàn.",
                fontSize = 13.sp,
                color = Color.DarkGray
            )

            Spacer(
                modifier = Modifier.height(24.dp)
            )
        }
    }
}
