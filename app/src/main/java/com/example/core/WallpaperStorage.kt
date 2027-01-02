package com.example.core

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.ExifInterface
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

enum class WallpaperPreset(
    val id: String,
    val label: String,
    val topColor: Int,
    val midColor: Int,
    val bottomColor: Int,
    val glowA: Int,
    val glowB: Int
) {
    MIDNIGHT_PRISM(
        id = "midnight_prism",
        label = "Prism",
        topColor = Color.parseColor("#0B1026"),
        midColor = Color.parseColor("#121D42"),
        bottomColor = Color.parseColor("#090C1C"),
        glowA = Color.parseColor("#8800D4FF"),
        glowB = Color.parseColor("#888B5CF6")
    ),
    SUNSET_AURA(
        id = "sunset_aura",
        label = "Sunset",
        topColor = Color.parseColor("#2A103D"),
        midColor = Color.parseColor("#7C2D56"),
        bottomColor = Color.parseColor("#F59E0B"),
        glowA = Color.parseColor("#99FB7185"),
        glowB = Color.parseColor("#88FDE047")
    ),
    EMERALD_MIST(
        id = "emerald_mist",
        label = "Emerald",
        topColor = Color.parseColor("#052028"),
        midColor = Color.parseColor("#064E4A"),
        bottomColor = Color.parseColor("#02161E"),
        glowA = Color.parseColor("#882DD4BF"),
        glowB = Color.parseColor("#8834D399")
    ),
    ROSE_QUARTZ(
        id = "rose_quartz",
        label = "Rose",
        topColor = Color.parseColor("#1E122C"),
        midColor = Color.parseColor("#4C1D4B"),
        bottomColor = Color.parseColor("#140D20"),
        glowA = Color.parseColor("#99F472B6"),
        glowB = Color.parseColor("#88818CF8")
    )
}

/**
 * Copies user-selected Gallery Photo Picker or Camera photos (or rendered built-in
 * liquid-glass presets) into app-private internal storage atomically so wallpapers
 * persist cleanly across app restarts on Android 7–17+.
 */
object WallpaperStorage {

    private const val FILE_PREFIX = "aiyara_wallpaper_"
    private const val MAX_DIMENSION_PX = 2560

    fun createCameraCaptureFile(context: Context): File {
        val dir = File(context.cacheDir, "wallpaper_camera").apply { mkdirs() }
        // Clean old temp captures
        dir.listFiles()?.forEach { runCatching { it.delete() } }
        return File(dir, "capture_${System.currentTimeMillis()}.jpg")
    }

    suspend fun saveFromUri(context: Context, uri: Uri): Result<String> = withContext(Dispatchers.IO) {
        val tempInput = File(context.cacheDir, "wallpaper_import_${System.currentTimeMillis()}.tmp")
        try {
            // Read the content:// URI stream ONCE into a local cache file so transient
            // Gallery / Photo Picker / Google Photos providers never fail on re-open.
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempInput).use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext Result.failure(IllegalStateException("Could not open selected image from gallery."))

            if (!tempInput.exists() || tempInput.length() == 0L) {
                return@withContext Result.failure(IllegalStateException("Selected image file was empty."))
            }

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(tempInput.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                return@withContext Result.failure(IllegalStateException("Unsupported or unreadable image format."))
            }

            val largest = max(bounds.outWidth, bounds.outHeight)
            var sampleSize = 1
            while (largest / (sampleSize * 2) >= MAX_DIMENSION_PX) {
                sampleSize *= 2
            }

            val rotationDegrees = try {
                when (ExifInterface(tempInput.absolutePath).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                    else -> 0f
                }
            } catch (_: Exception) {
                0f
            }

            val rawBitmap = try {
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                BitmapFactory.decodeFile(tempInput.absolutePath, opts)
            } catch (_: OutOfMemoryError) {
                val safeOpts = BitmapFactory.Options().apply {
                    inSampleSize = sampleSize * 2
                    inPreferredConfig = Bitmap.Config.RGB_565
                }
                BitmapFactory.decodeFile(tempInput.absolutePath, safeOpts)
            } ?: return@withContext Result.failure(IllegalStateException("Could not decode selected gallery image."))

            val transformed = transformBitmap(rawBitmap, MAX_DIMENSION_PX, rotationDegrees)
            val targetFile = saveAtomically(context, transformed)
            if (transformed !== rawBitmap) rawBitmap.recycle()
            transformed.recycle()

            Result.success(targetFile.absolutePath)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching { if (tempInput.exists()) tempInput.delete() }
        }
    }

    suspend fun applyToDeviceWallpaper(context: Context, bitmap: Bitmap): Result<Unit> =
        withContext(Dispatchers.IO) {
            try {
                val manager = WallpaperManager.getInstance(context)
                manager.setBitmap(bitmap)
                Result.success(Unit)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    suspend fun saveFromPreset(context: Context, preset: WallpaperPreset): Result<String> =
        withContext(Dispatchers.IO) {
            try {
                val width = 1080
                val height = 2400
                val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bmp)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)

                paint.shader = LinearGradient(
                    0f,
                    0f,
                    width.toFloat() * 0.4f,
                    height.toFloat(),
                    intArrayOf(preset.topColor, preset.midColor, preset.bottomColor),
                    floatArrayOf(0f, 0.52f, 1f),
                    Shader.TileMode.CLAMP
                )
                canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)

                // Soft glowing liquid orbs for depth behind frosted glass cards
                paint.shader = RadialGradient(
                    width * 0.22f,
                    height * 0.24f,
                    width * 0.72f,
                    preset.glowA,
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(width * 0.22f, height * 0.24f, width * 0.72f, paint)

                paint.shader = RadialGradient(
                    width * 0.82f,
                    height * 0.68f,
                    width * 0.78f,
                    preset.glowB,
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(width * 0.82f, height * 0.68f, width * 0.78f, paint)

                paint.shader = RadialGradient(
                    width * 0.50f,
                    height * 0.44f,
                    width * 0.50f,
                    Color.argb(46, 255, 255, 255),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
                canvas.drawCircle(width * 0.50f, height * 0.44f, width * 0.50f, paint)

                val targetFile = saveAtomically(context, bmp)
                bmp.recycle()
                Result.success(targetFile.absolutePath)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }

    private fun saveAtomically(context: Context, bitmap: Bitmap): File {
        val newFile = File(context.filesDir, "${FILE_PREFIX}${System.currentTimeMillis()}.jpg")
        FileOutputStream(newFile).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 95, out)
        }
        // Delete previous wallpaper files only after the new file is safely written
        context.filesDir.listFiles()?.forEach { file ->
            if (file.name.startsWith(FILE_PREFIX) && file.name != newFile.name) {
                runCatching { file.delete() }
            }
            if (file.name == "aiyara_wallpaper.jpg") {
                runCatching { file.delete() }
            }
        }
        return newFile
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
            context.filesDir.listFiles()?.forEach { file ->
                if (file.name.startsWith(FILE_PREFIX) || file.name == "aiyara_wallpaper.jpg") {
                    runCatching { file.delete() }
                }
            }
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
