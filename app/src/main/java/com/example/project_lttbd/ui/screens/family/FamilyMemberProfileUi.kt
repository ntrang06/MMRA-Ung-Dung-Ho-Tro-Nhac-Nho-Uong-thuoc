package com.example.project_lttbd.ui.screens.family

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.project_lttbd.data.model.UserProfileManager
import com.example.project_lttbd.data.remote.dto.family.FamilyMemberResponseDto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object FamilyAvatarCache {
    private val cache = object : LruCache<String, Bitmap>(24) {}

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }
}

internal fun resolveMemberDisplayName(
    member: FamilyMemberResponseDto?,
    fallback: String = "Người thân đã liên kết"
): String {
    return member?.memberDisplayName
        ?.trim()
        ?.takeIf { it.isNotBlank() }
        ?: fallback
}

internal fun resolveMemberInitials(displayName: String?): String {
    val cleaned = displayName?.trim().orEmpty()
    if (cleaned.isBlank()) return "NT"

    val parts = cleaned
        .split("\\s+".toRegex())
        .filter { it.isNotBlank() }

    return when {
        parts.size >= 2 ->
            "${parts.first().first()}${parts.last().first()}".uppercase()
        parts.size == 1 ->
            parts[0].take(2).uppercase()
        else -> "NT"
    }
}

@Composable
internal fun FamilyMemberAvatar(
    displayName: String?,
    avatarUrl: String?,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    backgroundColor: Color = Color(0xFFD9EEEA),
    textColor: Color = Color(0xFF116F65),
    fontSize: TextUnit = 19.sp
) {
    val normalizedUrl = avatarUrl?.trim()?.takeIf { it.isNotBlank() }
    var bitmap by remember(normalizedUrl) {
        mutableStateOf(
            normalizedUrl?.let { FamilyAvatarCache.get(it) }
        )
    }

    LaunchedEffect(normalizedUrl) {
        if (normalizedUrl == null) {
            bitmap = null
            return@LaunchedEffect
        }
        val cached = FamilyAvatarCache.get(normalizedUrl)
        if (cached != null) {
            bitmap = cached
            return@LaunchedEffect
        }
        val loaded = withContext(Dispatchers.IO) {
            UserProfileManager.loadAvatarBitmapFromString(normalizedUrl)
        }
        if (loaded != null) {
            FamilyAvatarCache.put(normalizedUrl, loaded)
            bitmap = loaded
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(backgroundColor),
        contentAlignment = Alignment.Center
    ) {
        val loadedBitmap = bitmap
        if (loadedBitmap != null) {
            Image(
                bitmap = loadedBitmap.asImageBitmap(),
                contentDescription = displayName ?: "Ảnh đại diện người thân",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Text(
                text = resolveMemberInitials(displayName),
                fontSize = fontSize,
                fontWeight = FontWeight.Bold,
                color = textColor
            )
        }
    }
}
