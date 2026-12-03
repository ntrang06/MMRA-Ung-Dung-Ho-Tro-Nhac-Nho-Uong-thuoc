
package com.example.project_lttbd.ui.screens.home

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HomeHeader(
    greeting: String,
    dateText: String,
    initials: String,
    onNotificationsClick: () -> Unit,
    onAccountClick: () -> Unit,
    modifier: Modifier = Modifier,
    avatarBitmap: Bitmap? = null,
    hasUnreadNotifications: Boolean = false
) {
    val colors = MaterialTheme.colorScheme

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                horizontal = 20.dp,
                vertical = 10.dp
            ),
        horizontalArrangement =
            Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = greeting,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 22.sp,
                    lineHeight = 26.4.sp,
                    letterSpacing = 0.sp,
                    fontWeight = FontWeight.Bold
                ),
                color = colors.onBackground
            )

            Spacer(Modifier.height(4.dp))

            Text(
                text = dateText,
                style = MaterialTheme.typography.bodySmall.copy(
                    fontSize = 13.sp,
                    lineHeight = 17.55.sp,
                    letterSpacing = 0.sp,
                    fontWeight = FontWeight.Normal
                ),
                color = colors.onSurfaceVariant
            )
        }

        Row(
            horizontalArrangement =
                Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(44.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    onClick = onNotificationsClick,
                    modifier = Modifier.fillMaxSize(),
                    shape = CircleShape,
                    color = colors.surfaceVariant
                ) {
                    NotificationBell(
                        modifier = Modifier.padding(11.dp),
                        color = colors.onSurface
                    )
                }

                if (hasUnreadNotifications) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(
                                top = 9.dp,
                                end = 9.dp
                            )
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFE53935))
                    )
                }
            }

            Surface(
                onClick = onAccountClick,
                color = Color.Transparent
            ) {
                Column(
                    modifier = Modifier
                        .width(52.dp)
                        .heightIn(min = 56.dp),
                    horizontalAlignment =
                        Alignment.CenterHorizontally,
                    verticalArrangement =
                        Arrangement.spacedBy(
                            3.dp,
                            Alignment.CenterVertically
                        )
                ) {
                    Surface(
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        color = colors.primaryContainer
                    ) {
                        if (avatarBitmap != null) {
                            Image(
                                bitmap =
                                    avatarBitmap.asImageBitmap(),
                                contentDescription =
                                    "Ảnh đại diện",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = initials,
                                    style = MaterialTheme
                                        .typography
                                        .titleMedium
                                        .copy(
                                            fontSize = 18.sp,
                                            lineHeight = 22.sp,
                                            letterSpacing = 0.sp,
                                            fontWeight =
                                                FontWeight.Bold
                                        ),
                                    color =
                                        colors.onPrimaryContainer
                                )
                            }
                        }
                    }

                    Text(
                        text = "Tài khoản",
                        style = MaterialTheme
                            .typography
                            .labelSmall
                            .copy(
                                fontSize = 9.sp,
                                lineHeight = 11.sp,
                                letterSpacing = 0.sp,
                                fontWeight =
                                    FontWeight.SemiBold
                            ),
                        color = colors.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationBell(
    modifier: Modifier = Modifier,
    color: Color
) {
    Canvas(modifier = modifier) {
        val scaleX = size.width / 24f
        val scaleY = size.height / 24f

        val outline = Path().apply {
            moveTo(
                18 * scaleX,
                8 * scaleY
            )

            cubicTo(
                18 * scaleX,
                4.7f * scaleY,
                15.3f * scaleX,
                2 * scaleY,
                12 * scaleX,
                2 * scaleY
            )

            cubicTo(
                8.7f * scaleX,
                2 * scaleY,
                6 * scaleX,
                4.7f * scaleY,
                6 * scaleX,
                8 * scaleY
            )

            cubicTo(
                6 * scaleX,
                15 * scaleY,
                3 * scaleX,
                15 * scaleY,
                3 * scaleX,
                17 * scaleY
            )

            lineTo(
                21 * scaleX,
                17 * scaleY
            )

            cubicTo(
                21 * scaleX,
                15 * scaleY,
                18 * scaleX,
                15 * scaleY,
                18 * scaleX,
                8 * scaleY
            )

            close()
        }

        drawPath(
            path = outline,
            color = color,
            style = Stroke(
                width = 1.8.dp.toPx(),
                cap = StrokeCap.Round
            )
        )

        drawLine(
            color = color,
            start = Offset(
                10 * scaleX,
                21 * scaleY
            ),
            end = Offset(
                14 * scaleX,
                21 * scaleY
            ),
            strokeWidth = 1.8.dp.toPx(),
            cap = StrokeCap.Round
        )
    }
}
