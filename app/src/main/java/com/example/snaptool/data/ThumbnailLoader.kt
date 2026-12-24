package com.example.snaptool.data

import android.graphics.Bitmap
import android.net.Uri
import android.util.LruCache
import android.util.Size
import android.widget.ImageView
import java.util.concurrent.Executors

object ThumbnailLoader {

    private val executor = Executors.newFixedThreadPool(3)
    private val cache = LruCache<Uri, Bitmap>(32)

    fun load(imageView: ImageView, uri: Uri) {
        imageView.tag = uri
        val cached = cache.get(uri)
        if (cached != null) {
            imageView.setImageBitmap(cached)
            return
        }
        imageView.setImageDrawable(null)
        val resolver = imageView.context.applicationContext.contentResolver
        executor.execute {
            val bitmap = try {
                resolver.loadThumbnail(uri, Size(256, 256), null)
            } catch (e: Exception) {
                null
            } ?: return@execute
            cache.put(uri, bitmap)
            imageView.post {
                if (imageView.tag == uri) {
                    imageView.setImageBitmap(bitmap)
                }
            }
        }
    }
}
