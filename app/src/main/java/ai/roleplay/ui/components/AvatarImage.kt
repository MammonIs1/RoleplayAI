package ai.roleplay.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 圆形头像（批次2 T-AVATAR）：有 avatarUri 时降采样加载显示；
 * 无 uri 或加载失败回退「强调色圆底 + 首字」。file://、绝对路径、content:// 均支持。
 */
@Composable
fun AvatarImage(
    avatarUri: String?,
    name: String,
    size: Dp = 28.dp,
    fallbackColor: Color = MaterialTheme.colorScheme.primary,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var bitmap by remember(avatarUri) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(avatarUri) {
        bitmap = if (avatarUri.isNullOrBlank()) null else withContext(Dispatchers.IO) {
            runCatching {
                // W0-13：头像 URI 可能来自导入角色卡（半可信）——非 content:// 仅限应用私有沙箱，越界回落首字母
                if (!avatarUri.startsWith("content://") && !UriGuard.isReadable(context, avatarUri)) {
                    return@runCatching null
                }
                val target = (size.value * 3).toInt().coerceIn(48, 256) // ~3x 密度
                val opts0 = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                if (avatarUri.startsWith("content://")) {
                    context.contentResolver.openInputStream(android.net.Uri.parse(avatarUri))?.use {
                        BitmapFactory.decodeStream(it, null, opts0)
                    }
                } else {
                    BitmapFactory.decodeFile(avatarUri.removePrefix("file://"), opts0)
                }
                var sample = 1
                val longest = maxOf(opts0.outWidth, opts0.outHeight)
                while (longest / (sample * 2) >= target) sample *= 2
                if (avatarUri.startsWith("content://")) {
                    context.contentResolver.openInputStream(android.net.Uri.parse(avatarUri))?.use {
                        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
                    }
                } else {
                    BitmapFactory.decodeFile(
                        avatarUri.removePrefix("file://"),
                        BitmapFactory.Options().apply { inSampleSize = sample },
                    )
                }
            }.getOrNull()
        }
    }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(fallbackColor.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bmp.asImageBitmap(),
                contentDescription = name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Text(
                name.trim().take(1).ifEmpty { "?" },
                color = fallbackColor,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.45f).sp,
            )
        }
    }
}