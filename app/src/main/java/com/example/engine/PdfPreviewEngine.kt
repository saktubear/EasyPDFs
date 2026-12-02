package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

object PdfPreviewEngine {

    suspend fun getPageCount(context: Context, pdfFile: File): Int = withContext(Dispatchers.IO) {
        if (!pdfFile.exists()) return@withContext 0
        try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    return@withContext renderer.pageCount
                }
            }
        } catch (e: Exception) {
            0
        }
    }

    suspend fun renderPageToBitmap(
        context: Context,
        pdfFile: File,
        pageIndex: Int,
        targetWidth: Int = 800
    ): Bitmap? = withContext(Dispatchers.IO) {
        if (!pdfFile.exists()) return@withContext null
        try {
            ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    if (pageIndex < 0 || pageIndex >= renderer.pageCount) return@withContext null
                    renderer.openPage(pageIndex).use { page ->
                        val aspectRatio = page.height.toFloat() / page.width.toFloat()
                        val height = (targetWidth * aspectRatio).toInt().coerceAtLeast(100)
                        val bitmap = Bitmap.createBitmap(targetWidth, height, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        return@withContext bitmap
                    }
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    suspend fun generateThumbnail(
        context: Context,
        pdfFile: File,
        thumbnailName: String = "thumb_${pdfFile.nameWithoutExtension}.jpg"
    ): String? = withContext(Dispatchers.IO) {
        try {
            val bitmap = renderPageToBitmap(context, pdfFile, 0, targetWidth = 400) ?: return@withContext null
            val thumbsDir = File(context.cacheDir, "thumbnails").apply { mkdirs() }
            val thumbFile = File(thumbsDir, thumbnailName)
            FileOutputStream(thumbFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
            }
            thumbFile.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    suspend fun copyUriToTempFile(context: Context, uri: Uri, prefix: String = "input_"): File? = withContext(Dispatchers.IO) {
        try {
            val tempDir = File(context.cacheDir, "temp_processing").apply { mkdirs() }
            val tempFile = File.createTempFile(prefix, ".pdf", tempDir)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(tempFile).use { output ->
                    input.copyTo(output)
                }
            }
            tempFile
        } catch (e: Exception) {
            null
        }
    }
}
