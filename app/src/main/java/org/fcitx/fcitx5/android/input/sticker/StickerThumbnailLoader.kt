/*
 * SPDX-License-Identifier: LGPL-2.1-or-later
 * SPDX-FileCopyrightText: Copyright 2026 Fcitx5 for Android Contributors
 */

package org.fcitx.fcitx5.android.input.sticker

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.drawable.AnimatedImageDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.widget.ImageView
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

class StickerThumbnailLoader(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("StickerThumbLoader"))
    private val cache = LruCache<String, Drawable>(CACHE_CAPACITY)

    fun load(imageView: ImageView, entry: StickerEntry) {
        (imageView.tag as? Job)?.cancel()
        imageView.tag = null

        val cached = cache.get(entry.path)
        if (cached != null) {
            applyDrawable(imageView, cached)
            return
        }

        imageView.setImageDrawable(null)
        val uri = StickerRepository.resolveUri(entry.path) ?: return

        val job = scope.launch {
            val drawable = decodeThumbnail(uri)
            if (!isActive || drawable == null) return@launch
            cache.put(entry.path, drawable)
            withContext(Dispatchers.Main) {
                if (isActive) {
                    applyDrawable(imageView, drawable)
                }
            }
        }
        imageView.tag = job
    }

    private fun applyDrawable(imageView: ImageView, drawable: Drawable) {
        imageView.setImageDrawable(drawable)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && drawable is AnimatedImageDrawable) {
            drawable.start()
        }
    }

    private fun decodeThumbnail(uri: Uri): Drawable? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = ImageDecoder.createSource(context.contentResolver, uri)
                ImageDecoder.decodeDrawable(source) { decoder, info, _ ->
                    val size = info.size
                    if (size.width > TARGET_PX || size.height > TARGET_PX) {
                        val scale = TARGET_PX.toFloat() / maxOf(size.width, size.height)
                        decoder.setTargetSize(
                            (size.width * scale).toInt().coerceAtLeast(1),
                            (size.height * scale).toInt().coerceAtLeast(1)
                        )
                    }
                    decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                }
            } else {
                val opts = BitmapFactory.Options().apply {
                    inSampleSize = 4 // 512px -> 128px
                }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, opts)?.let { bmp ->
                        BitmapDrawable(context.resources, bmp)
                    }
                }
            }
        } catch (e: Exception) {
            Timber.w(e, "Failed to decode sticker thumbnail: %s", uri)
            null
        }
    }

    fun clear() {
        scope.cancel()
        cache.evictAll()
    }

    companion object {
        private const val TARGET_PX = 96
        private const val CACHE_CAPACITY = 64
    }
}
