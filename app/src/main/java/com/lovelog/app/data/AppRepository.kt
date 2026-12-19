package com.lovelog.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Base64
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import com.lovelog.app.model.AppData
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.max
import kotlin.math.min

/**
 * Owns the app-private data directory. One state file is replaced atomically and the previous
 * valid generation is retained as state.json.bak.
 */
class AppRepository(context: Context) {
    private val appContext = context.applicationContext
    private val dir = File(appContext.filesDir, "lovelog").apply { mkdirs() }
    private val stateFile = File(dir, "state.json")
    private val backupFile = File(dir, "state.json.bak")
    private val tempFile = File(dir, "state.json.tmp")
    private val backgroundFile = File(dir, BACKGROUND_FILE_NAME)
    private val backgroundTemp = File(dir, "background.tmp.jpg")
    private val backgroundSourceTemp = File(dir, "background.source.tmp")

    fun load(): AppData {
        readState(stateFile)?.let { return it }
        readState(backupFile)?.let { return it }
        return AppData()
    }

    @Suppress("SENSELESS_COMPARISON")
    private fun readState(file: File): AppData? {
        if (!file.exists()) return null
        return try {
            val text = file.readText(Charsets.UTF_8)
            val data = GsonHolder.fromJson(text, AppData::class.java) ?: return null
            if (data.sexRecords == null || data.periodRecords == null || data.settings == null) return null
            data
        } catch (_: Exception) {
            null
        }
    }

    @Throws(IOException::class)
    fun save(data: AppData) {
        if (!dir.exists() && !dir.mkdirs()) throw IOException("无法创建数据目录")
        val json = GsonHolder.toJson(data)
        writeFully(tempFile, json.toByteArray(Charsets.UTF_8))
        if (stateFile.exists()) {
            try {
                val bakTemp = File(dir, "state.json.bak.tmp")
                writeFully(bakTemp, stateFile.readBytes())
                atomicMove(bakTemp, backupFile)
            } catch (_: Exception) {
                // The backup is best effort; the primary replacement must still be atomic.
            }
        }
        atomicMove(tempFile, stateFile)
    }

    private fun writeFully(file: File, bytes: ByteArray) {
        FileOutputStream(file).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
    }

    private fun atomicMove(from: File, to: File) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }

    fun hasBackground(): Boolean = backgroundFile.exists() && backgroundFile.length() > 0

    fun backgroundFile(): File? = backgroundFile.takeIf { it.exists() }

    /**
     * Decodes, EXIF-normalises, downsamples to <= 2048 px, strips metadata by re-encoding, and only
     * then replaces the previous background. On any failure the existing background is untouched.
     */
    @Throws(IOException::class)
    fun replaceBackground(uri: Uri) {
        val resolver = appContext.contentResolver
        try {
            // 部分系统相册/安全访问选择器只提供一次性的输入流，或离开选择器后立即回收授权。
            // 因此先原样复制到应用私有缓存，再基于同一个本地文件做边界、EXIF 与像素解码。
            resolver.openInputStream(uri)?.use { source ->
                FileOutputStream(backgroundSourceTemp).use { target -> source.copyTo(target) }
            } ?: throw IOException("无法打开所选图片")
            if (backgroundSourceTemp.length() <= 0L) throw IOException("所选图片为空文件")

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(backgroundSourceTemp.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("无法识别该图片格式")

            val orientation = try {
                ExifInterface(backgroundSourceTemp.absolutePath)
                    .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } catch (_: Exception) {
                ExifInterface.ORIENTATION_NORMAL
            }
            var sample = 1
            while (max(bounds.outWidth, bounds.outHeight) / sample > 4096) sample *= 2
            val decoded = BitmapFactory.decodeFile(backgroundSourceTemp.absolutePath, BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }) ?: throw IOException("图片解码失败")

            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                ExifInterface.ORIENTATION_TRANSPOSE -> {
                    matrix.postRotate(90f); matrix.postScale(-1f, 1f)
                }
                ExifInterface.ORIENTATION_TRANSVERSE -> {
                    matrix.postRotate(270f); matrix.postScale(-1f, 1f)
                }
            }
            val upright = if (matrix.isIdentity) decoded else {
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                    if (it !== decoded) decoded.recycle()
                }
            }
            val longest = max(upright.width, upright.height)
            val finalBitmap = if (longest > 2048) {
                val ratio = 2048f / longest
                Bitmap.createScaledBitmap(
                    upright,
                    (upright.width * ratio).toInt().coerceAtLeast(1),
                    (upright.height * ratio).toInt().coerceAtLeast(1),
                    true
                ).also { if (it !== upright) upright.recycle() }
            } else upright

            FileOutputStream(backgroundTemp).use { out ->
                if (!finalBitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)) throw IOException("图片编码失败")
                out.flush()
                out.fd.sync()
            }
            finalBitmap.recycle()
            atomicMove(backgroundTemp, backgroundFile)
        } finally {
            backgroundSourceTemp.delete()
            backgroundTemp.delete()
        }
    }

    fun clearBackground(): Boolean = !backgroundFile.exists() || backgroundFile.delete()

    /** Reads a gallery image once, EXIF-normalises it, and returns a small Base64 JPEG avatar. */
    @Throws(IOException::class)
    fun extractAvatarBase64(uri: Uri): String {
        val resolver = appContext.contentResolver
        val bytes = resolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                total += read
                if (total > 24 * 1024 * 1024) throw IOException("所选图片过大")
                out.write(buffer, 0, read)
            }
            out.toByteArray()
        } ?: throw IOException("无法打开所选图片")
        if (bytes.isEmpty()) throw IOException("所选图片为空文件")
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) throw IOException("无法识别该图片格式")
        val orientation = try {
            ExifInterface(ByteArrayInputStream(bytes))
                .getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / sample > 2048) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: throw IOException("图片解码失败")
        val matrix = Matrix()
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
            ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
            ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
            ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
            ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
            ExifInterface.ORIENTATION_TRANSPOSE -> { matrix.postRotate(90f); matrix.postScale(-1f, 1f) }
            ExifInterface.ORIENTATION_TRANSVERSE -> { matrix.postRotate(270f); matrix.postScale(-1f, 1f) }
        }
        val upright = if (matrix.isIdentity) decoded else
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true).also {
                if (it !== decoded) decoded.recycle()
            }
        val longest = max(upright.width, upright.height)
        val finalBitmap = if (longest > 512) {
            val ratio = 512f / longest
            Bitmap.createScaledBitmap(
                upright,
                (upright.width * ratio).toInt().coerceAtLeast(1),
                (upright.height * ratio).toInt().coerceAtLeast(1),
                true
            ).also { if (it !== upright) upright.recycle() }
        } else upright
        val out = ByteArrayOutputStream()
        if (!finalBitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)) {
            finalBitmap.recycle()
            throw IOException("头像编码失败")
        }
        finalBitmap.recycle()
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }

    companion object {
        const val BACKGROUND_FILE_NAME = "custom_background.jpg"
    }
}
