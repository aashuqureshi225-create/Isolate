package io.github.isolate.ui.components

import android.content.Context
import android.content.pm.LauncherApps
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Process
import android.os.UserManager
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.isolate.ui.theme.GlassBorderSubtle
import io.github.isolate.ui.theme.TextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private object AppIconCache {
    private val cache = LruCache<String, ImageBitmap>(180)

    fun get(key: String): ImageBitmap? = cache.get(key)
    fun put(key: String, bitmap: ImageBitmap) {
        cache.put(key, bitmap)
    }
}

/**
 * Loads app icons asynchronously with an in-memory LRU cache.
 * For Work-only apps viewed from Personal, resolves via LauncherApps without sending
 * bitmaps over Binder. Frozen apps render desaturated and dimmed for clear visual state.
 */
@Composable
fun AppIconImage(
    packageName: String,
    label: String,
    preferWorkBadge: Boolean,
    dimmed: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp
) {
    val context = LocalContext.current
    val cacheKey = "$packageName:$preferWorkBadge"
    var bitmap by remember(cacheKey) { mutableStateOf(AppIconCache.get(cacheKey)) }

    LaunchedEffect(cacheKey) {
        if (bitmap == null) {
            val loaded = withContext(Dispatchers.IO) {
                loadIconBitmap(context, packageName, preferWorkBadge)
            }
            if (loaded != null) {
                AppIconCache.put(cacheKey, loaded)
                bitmap = loaded
            }
        }
    }

    val shape = RoundedCornerShape(12.dp)
    val grayscaleFilter = remember(dimmed) {
        if (dimmed) {
            ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(shape)
            .background(Color.White.copy(alpha = 0.05f))
            .border(0.75.dp, GlassBorderSubtle, shape),
        contentAlignment = Alignment.Center
    ) {
        val current = bitmap
        if (current != null) {
            Image(
                bitmap = current,
                contentDescription = label,
                colorFilter = grayscaleFilter,
                modifier = Modifier
                    .size(size)
                    .alpha(if (dimmed) 0.42f else 0.96f)
            )
        } else {
            Text(
                text = label.take(1).uppercase().ifBlank { "?" },
                color = TextSecondary,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

private fun loadIconBitmap(
    context: Context,
    packageName: String,
    preferWorkBadge: Boolean
): ImageBitmap? {
    val pm = context.packageManager
    val drawable: Drawable? = runCatching {
        if (preferWorkBadge) {
            val um = context.getSystemService(UserManager::class.java)
            val la = context.getSystemService(LauncherApps::class.java)
            val workUser = um?.userProfiles?.firstOrNull { it != Process.myUserHandle() }
            val workIcon = if (workUser != null && la != null) {
                la.getActivityList(packageName, workUser).firstOrNull()?.getBadgedIcon(0)
            } else {
                null
            }
            workIcon ?: pm.getApplicationIcon(packageName)
        } else {
            pm.getApplicationIcon(packageName)
        }
    }.getOrNull()

    return drawable?.toScaledImageBitmap(96)
}

private fun Drawable.toScaledImageBitmap(targetPx: Int): ImageBitmap? {
    return runCatching {
        if (this is BitmapDrawable && bitmap != null && bitmap.width <= targetPx * 2) {
            return@runCatching bitmap.asImageBitmap()
        }
        val bmp = Bitmap.createBitmap(targetPx, targetPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        setBounds(0, 0, targetPx, targetPx)
        draw(canvas)
        bmp.asImageBitmap()
    }.getOrNull()
}
