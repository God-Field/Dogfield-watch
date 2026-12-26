package com.watchfield.wear.ui

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import java.util.concurrent.ConcurrentHashMap

object AssetSpriteCache {
    private val cache = ConcurrentHashMap<String, ImageBitmap>()

    fun load(context: Context, assetPath: String): ImageBitmap? {
        cache[assetPath]?.let { return it }
        return runCatching {
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(stream)?.asImageBitmap()
            }
        }.getOrNull()?.also { bmp ->
            cache.putIfAbsent(assetPath, bmp)
        }
    }
}

@Composable
fun rememberAssetBitmap(assetPath: String?): ImageBitmap? {
    val context = LocalContext.current
    return remember(assetPath) {
        if (assetPath.isNullOrBlank()) null else AssetSpriteCache.load(context, assetPath)
    }
}
