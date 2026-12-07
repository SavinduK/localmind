package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

data class AttachedImage(
    val id: String = UUID.randomUUID().toString(),
    val localPath: String,
    val displayName: String,
    val width: Int,
    val height: Int
)

class ImageAttachmentManager(private val context: Context) {

    private val attachmentsDir: File
        get() = File(context.filesDir, "attachments").apply { if (!exists()) mkdirs() }

    suspend fun prepareImageAttachment(uri: Uri): Result<AttachedImage> = withContext(Dispatchers.IO) {
        runCatching {
            val maxDim = 1280
            val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, options)
            } ?: throw IllegalStateException("Could not read selected image.")

            val origW = options.outWidth
            val origH = options.outHeight
            if (origW <= 0 || origH <= 0) {
                throw IllegalArgumentException("Selected file is not a valid image.")
            }

            var sampleSize = 1
            while (origW / sampleSize > maxDim * 2 || origH / sampleSize > maxDim * 2) {
                sampleSize *= 2
            }

            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: throw IllegalStateException("Failed to decode selected image.")

            val scaled = scaleDownIfNeeded(decoded, maxDim)
            if (scaled !== decoded) decoded.recycle()

            val id = UUID.randomUUID().toString()
            val outFile = File(attachmentsDir, "img_${id.take(10)}.jpg")
            FileOutputStream(outFile).use { fos ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 90, fos)
                fos.flush()
            }
            val finalW = scaled.width
            val finalH = scaled.height
            scaled.recycle()

            AttachedImage(
                id = id,
                localPath = outFile.absolutePath,
                displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "image.jpg",
                width = finalW,
                height = finalH
            )
        }
    }

    fun deleteAttachmentFile(localPath: String) {
        runCatching {
            val file = File(localPath)
            if (file.exists() && file.parentFile?.absolutePath == attachmentsDir.absolutePath) {
                file.delete()
            }
        }
    }

    private fun scaleDownIfNeeded(bitmap: Bitmap, maxDim: Int): Bitmap {
        val w = bitmap.width
        val h = bitmap.height
        if (w <= maxDim && h <= maxDim) return bitmap
        val ratio = minOf(maxDim.toFloat() / w.toFloat(), maxDim.toFloat() / h.toFloat())
        val targetW = (w * ratio).toInt().coerceAtLeast(1)
        val targetH = (h * ratio).toInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }
}
