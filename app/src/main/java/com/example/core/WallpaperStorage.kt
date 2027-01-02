package com.example.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

/**
 * Copies user-selected Photo Picker images into app-private internal storage so
 * custom wallpapers persist across app restarts on all Android versions (API 24+).
 * Handles EXIF orientation correction and low-RAM RGB_565 decoding fallback.
 */
object WallpaperStorage {

    private const val FILE_NAME = "aiyara_wallpaper.jpg"
    private const val MAX_DIMENSION_PX = 2560

    suspend fun saveFromUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            } ?: return@withContext Result.failure(IllegalStateException("Could not open selected image."))

            val largest = max(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (largest / (sampleSize * 2) >= MAX_DIMENSION_PX) {
                sampleSize *= 2
            }

            // Read EXIF orientation safely (supported on API 24+ InputStream constructor)
            val rotationDegrees = try {
                resolver.openInputStream(uri)?.use { stream ->
                    when (ExifInterface(stream).getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } ?: 0f
            } catch (_: Exception) {
                0f
            }

            val rawBitmap = try {
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            } catch (_: OutOfMemoryError) {
                val safeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize * 2
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, safeOpts) }
            } ?: return@withContext Result.failure(IllegalStateException("Could not decode selected image."))

            val transformed = transformBitmap(rawBitmap, MAX_DIMENSION_PX, rotationDegrees)
            val targetFile = File(context.filesDir, FILE_NAME)
            FileOutputStream(targetFile).use { out ->
                transformed.compress(Bitmap.CompressFormat.JPEG, 95, out)
            }
            if (transformed !== rawBitmap) rawBitmap.recycle()
            transformed.recycle()

            Result.success(targetFile.absolutePath)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun loadBitmap(path: String): Bitmap? = withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext null
        val file = File(path)
        if (!file.exists()) return@withContext null
        try {
            BitmapFactory.decodeFile(file.absolutePath)
        } catch (_: OutOfMemoryError) {
            try {
                val lowRamOpts = BitmapFactory.Options().apply {
                    inSampleSize = 2
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(file.absolutePath, lowRamOpts)
            } catch (_: Exception) {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun clear(context: Context) = withContext(Dispatchers.IO) {
        try {
            val file = File(context.filesDir, FILE_NAME)
            if (file.exists()) file.delete()
        } catch (_: Exception) {
            // Ignore
        }
    }

    private fun transformBitmap(bitmap: Bitmap, maxDim: Int, rotationDegrees: Float): Bitmap {
        val largest = max(bitmap.width, bitmap.height)
        val scale = if (largest > maxDim) maxDim.toFloat() / largest.toFloat() else 1f
        if (scale == 1f && rotationDegrees == 0f) return bitmap

        val matrix = Matrix().apply {
            if (scale < 1f) postScale(scale, scale)
            if (rotationDegrees != 0f) postRotate(rotationDegrees)
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }
}
