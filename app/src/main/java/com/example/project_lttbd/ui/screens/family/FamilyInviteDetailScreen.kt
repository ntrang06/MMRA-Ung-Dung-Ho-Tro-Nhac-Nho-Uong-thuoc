package com.example.project_lttbd.ui.screens.family

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.project_lttbd.R
import com.example.project_lttbd.ui.viewmodel.FamilyViewModel
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.LuminanceSource
import com.google.zxing.MultiFormatReader
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

private val InviteGreen = Color(0xFF0C756A)
private val InviteDark = Color(0xFF173B36)
private val InviteMuted = Color(0xFF667A76)

@Composable
fun FamilyInviteDetailScreen(
    onAcceptSuccess: (linkId: String) -> Unit,
    onBackClick: () -> Unit,
    modifier: Modifier = Modifier,
    initialCode: String = "",
    familyViewModel: FamilyViewModel = viewModel()
) {
    val context = LocalContext.current

    var inviteCode by remember(initialCode) {
        mutableStateOf(
            initialCode
                .trim()
                .filter { char ->
                    char in '0'..'9' ||
                        char in 'a'..'f' ||
                        char in 'A'..'F'
                }
                .take(32)
                .uppercase()
        )
    }

    var agreed by remember {
        mutableStateOf(false)
    }

    var isScanningQr by remember {
        mutableStateOf(false)
    }

    var qrScanMessage by remember {
        mutableStateOf<String?>(null)
    }

    var qrScanIsError by remember {
        mutableStateOf(false)
    }

    val isAccepting = familyViewModel.isAcceptingInvitation
    val errorMessage = familyViewModel.acceptInvitationError
    val acceptedLinkId = familyViewModel.acceptedLinkId

    fun onQrDecoded(rawText: String) {
        val code = extractInvitationCode(rawText)
        isScanningQr = false
        if (code == null) {
            qrScanIsError = true
            qrScanMessage = "Mã QR không chứa mã lời mời hợp lệ (32 ký tự)."
            return
        }

        inviteCode = code
        qrScanIsError = false
        qrScanMessage = "Đã quét mã QR thành công. Tick đồng ý chia sẻ và nhấn \"Đồng ý và kết nối\"."
        familyViewModel.clearErrors()
        Toast.makeText(
            context,
            "Đã quét được mã lời mời!",
            Toast.LENGTH_SHORT
        ).show()
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            isScanningQr = true
            qrScanIsError = false
            qrScanMessage = null
        } else {
            isScanningQr = false
            qrScanIsError = true
            qrScanMessage = "Chưa có quyền Camera. Vui lòng cấp quyền Camera hoặc chọn ảnh QR từ thư viện."
        }
    }

    val galleryQrLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            val decodedText = decodeQrFromImageUri(context, uri)
            if (!decodedText.isNullOrBlank()) {
                onQrDecoded(decodedText)
            } else {
                qrScanIsError = true
                qrScanMessage = "Không tìm thấy mã QR hợp lệ trong ảnh đã chọn."
            }
        }
    }

    LaunchedEffect(acceptedLinkId) {
        if (acceptedLinkId != null) {
            val id = acceptedLinkId
            familyViewModel.clearAcceptState()

            Toast.makeText(
                context,
                "Đã kết nối với người chăm sóc!",
                Toast.LENGTH_SHORT
            ).show()

            onAcceptSuccess(id)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFFF6FAF9))
            .imePadding()
    ) {
        TextButton(
            onClick = onBackClick,
            modifier = Modifier.padding(12.dp)
        ) {
            Icon(
                painter = painterResource(id = R.drawable.ic_arrow_back),
                contentDescription = null,
                tint = InviteGreen,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(6.dp))
            Text(
                text = "Quay lại",
                color = InviteGreen,
                fontWeight = FontWeight.Medium
            )
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            if (!com.example.project_lttbd.data.model.UserProfileManager.canJoinByInvitationCode) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFFFF3CD),
                    border = BorderStroke(1.dp, Color(0xFFFFEEBA)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Chế độ sử dụng hiện tại (Chỉ người chăm sóc) không hỗ trợ tham gia liên kết bằng mã lời mời. Vui lòng chuyển sang Chế độ Người uống thuốc hoặc Kết hợp trong Cài đặt tài khoản nếu bạn muốn tham gia liên kết.",
                        fontSize = 13.sp,
                        color = Color(0xFF856404),
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
            Text(
                text = "Kết nối người chăm sóc",
                fontSize = 25.sp,
                fontWeight = FontWeight.Bold,
                color = InviteDark
            )

            Text(
                text = "Quét mã QR hoặc nhập mã 32 ký tự do người chăm sóc gửi " +
                    "để họ có thể hỗ trợ theo dõi việc uống thuốc.",
                fontSize = 14.sp,
                color = InviteMuted
            )

            Surface(
                color = Color.White,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, Color(0xFFDCEAE6)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            painter = painterResource(id = R.drawable.ic_qr_code),
                            contentDescription = null,
                            tint = InviteGreen,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Quét mã QR kết nối",
                            fontWeight = FontWeight.Bold,
                            color = InviteDark
                        )
                    }

                    Text(
                        text = "Quét trực tiếp mã QR trên màn hình của người chăm sóc hoặc chọn ảnh chụp mã QR trong máy.",
                        fontSize = 13.sp,
                        color = InviteMuted
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = {
                                if (isScanningQr) {
                                    isScanningQr = false
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        isScanningQr = true
                                        qrScanIsError = false
                                        qrScanMessage = null
                                    } else {
                                        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                    }
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = InviteGreen
                            )
                        ) {
                            Icon(
                                painter = painterResource(
                                    id = if (isScanningQr) R.drawable.ic_close else R.drawable.ic_camera
                                ),
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (isScanningQr) "Đóng camera" else "Quét mã QR",
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }

                        OutlinedButton(
                            onClick = {
                                galleryQrLauncher.launch("image/*")
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp),
                            border = BorderStroke(1.5.dp, InviteGreen)
                        ) {
                            Icon(
                                painter = painterResource(id = R.drawable.ic_image),
                                contentDescription = null,
                                tint = InviteGreen,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Chọn ảnh QR",
                                color = InviteGreen,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
                        }
                    }

                    if (isScanningQr) {
                        QrCameraPreviewBox(
                            onQrCodeDetected = { raw -> onQrDecoded(raw) },
                            onClose = { isScanningQr = false }
                        )
                    }

                    if (qrScanMessage != null) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            color = if (qrScanIsError) Color(0xFFFFE8E8) else Color(0xFFEAF5F2)
                        ) {
                            Text(
                                text = qrScanMessage.orEmpty(),
                                color = if (qrScanIsError) Color(0xFFB42318) else InviteGreen,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
            }

            Surface(
                color = Color.White,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, Color(0xFFDCEAE6)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Mã lời mời",
                        fontWeight = FontWeight.Bold,
                        color = InviteDark
                    )

                    OutlinedTextField(
                        value = inviteCode,
                        onValueChange = { value ->
                            inviteCode = value
                                .trim()
                                .filter { char ->
                                    char in '0'..'9' ||
                                        char in 'a'..'f' ||
                                        char in 'A'..'F'
                                }
                                .take(32)
                                .uppercase()
                        },
                        label = {
                            Text("Nhập mã 32 ký tự")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        supportingText = {
                            Text("${inviteCode.length}/32 ký tự")
                        }
                    )
                }
            }

            Surface(
                color = Color(0xFFEAF5F2),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Thông tin chia sẻ",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        color = InviteDark
                    )

                    Text(
                        text = "Khi bạn đồng ý kết nối, " +
                            "người chăm sóc được:",
                        color = InviteDark,
                        fontSize = 14.sp
                    )

                    SharedPermissionRow("Xem tên thuốc, hàm lượng, liều lượng và lịch uống thuốc của bạn")
                    SharedPermissionRow("Xem trạng thái các liều uống")
                    SharedPermissionRow("Nhận cảnh báo liều bị trễ")

                    HorizontalDivider()

                    Text(
                        text = "Người chăm sóc không được " +
                            "tự chỉnh sửa lịch thuốc hoặc " +
                            "xác nhận đã uống thay bạn.",
                        fontSize = 13.sp,
                        color = InviteMuted
                    )

                    Text(
                        text = "Bạn có thể hủy liên kết về sau " +
                            "để ngừng chia sẻ dữ liệu.",
                        fontSize = 13.sp,
                        color = InviteMuted
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = agreed,
                    onCheckedChange = {
                        agreed = it
                    },
                    colors = CheckboxDefaults.colors(
                        checkedColor = InviteGreen
                    )
                )

                Text(
                    text = "Tôi đồng ý chia sẻ các thông tin " +
                        "trên với người chăm sóc.",
                    modifier = Modifier.weight(1f),
                    fontSize = 13.sp,
                    color = InviteDark
                )
            }

            if (errorMessage != null) {
                Surface(
                    color = Color(0xFFFFE8E8),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = errorMessage,
                        color = Color(0xFFB42318),
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
        }

        Surface(
            color = Color.White,
            shadowElevation = 4.dp
        ) {
            Button(
                onClick = {
                    if (agreed) {
                        familyViewModel.acceptInvitation(
                            code = inviteCode.trim(),
                            shareMedicineDetails = true
                        )
                    }
                },
                enabled = agreed &&
                    inviteCode.length == 32 &&
                    !isAccepting &&
                    com.example.project_lttbd.data.model.UserProfileManager.canJoinByInvitationCode,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
                    .height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = InviteGreen
                )
            ) {
                if (isAccepting) {
                    CircularProgressIndicator(
                        color = Color.White,
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Text(
                        "Đồng ý và kết nối",
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun SharedPermissionRow(text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            painter = painterResource(id = R.drawable.ic_check),
            contentDescription = null,
            tint = InviteGreen,
            modifier = Modifier.size(16.dp)
        )
        Text(
            text = text,
            color = InviteDark,
            fontSize = 14.sp
        )
    }
}

@Composable
private fun QrCameraPreviewBox(
    onQrCodeDetected: (String) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentOnDetected by rememberUpdatedState(onQrCodeDetected)
    val previewView = remember { PreviewView(context) }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    val handled = remember { AtomicBoolean(false) }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        var boundProvider: ProcessCameraProvider? = null

        val listener = Runnable {
            runCatching {
                val provider = cameraProviderFuture.get()
                boundProvider = provider
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()

                analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                    try {
                        if (!handled.get()) {
                            val decoded = decodeQrFromImageProxy(imageProxy)
                            if (!decoded.isNullOrBlank() && handled.compareAndSet(false, true)) {
                                mainExecutor.execute { currentOnDetected(decoded) }
                            }
                        }
                    } finally {
                        imageProxy.close()
                    }
                }

                provider.unbindAll()
                provider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
            }
        }

        cameraProviderFuture.addListener(listener, mainExecutor)

        onDispose {
            runCatching { boundProvider?.unbindAll() }
            analyzerExecutor.shutdown()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(240.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            AndroidView(
                factory = { previewView },
                modifier = Modifier.fillMaxSize()
            )

            Box(
                modifier = Modifier
                    .size(170.dp)
                    .border(2.5.dp, Color(0xFF34D399), RoundedCornerShape(16.dp))
            )

            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(Color(0x99000000))
                    .clickable { onClose() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(id = R.drawable.ic_close),
                    contentDescription = "Đóng camera",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }

        Text(
            text = "Đưa mã QR lời mời vào khung để tự động nhận diện",
            fontSize = 12.sp,
            color = InviteMuted
        )
    }
}

private fun extractInvitationCode(rawText: String): String? {
    val trimmed = rawText.trim()
    return Regex("[0-9a-fA-F]{32}").find(trimmed)?.value?.uppercase()
}

private fun decodeQrFromLuminanceSource(source: LuminanceSource): String? {
    val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true
            )
        )
    }

    return runCatching {
        reader.decode(BinaryBitmap(HybridBinarizer(source))).text
    }.getOrElse {
        reader.reset()
        runCatching {
            reader.decode(BinaryBitmap(GlobalHistogramBinarizer(source))).text
        }.getOrNull()
    }
}

private fun decodeQrFromImageProxy(imageProxy: ImageProxy): String? {
    val yPlane = imageProxy.planes.firstOrNull() ?: return null
    val buffer = yPlane.buffer
    val data = ByteArray(buffer.remaining())
    buffer.get(data)
    val rowStride = yPlane.rowStride.coerceAtLeast(imageProxy.width)
    val source = PlanarYUVLuminanceSource(
        data,
        rowStride,
        imageProxy.height,
        0,
        0,
        imageProxy.width,
        imageProxy.height,
        false
    )
    return decodeQrFromLuminanceSource(source)
}

private fun decodeQrFromImageUri(context: Context, uri: Uri): String? {
    return runCatching {
        val boundsOptions = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOptions)
        }

        var sampleSize = 1
        val maxSide = maxOf(boundsOptions.outWidth, boundsOptions.outHeight)
        while (maxSide / sampleSize > 1600) {
            sampleSize *= 2
        }

        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOptions)
        } ?: return@runCatching null

        try {
            val width = bitmap.width
            val height = bitmap.height
            val pixels = IntArray(width * height)
            bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
            decodeQrFromLuminanceSource(RGBLuminanceSource(width, height, pixels))
        } finally {
            bitmap.recycle()
        }
    }.getOrNull()
}
