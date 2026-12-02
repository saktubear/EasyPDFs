package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.model.PdfDocumentEntity
import com.example.data.repository.PdfRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

enum class CompressionPreset(
    val title: String,
    val subtitle: String,
    val targetBytes: Long
) {
    UNDER_2_MB("Under 2 MB", "Recommended for email & uploads", 2_000_000L),
    UNDER_1_MB("Under 1 MB", "High compression for portal forms", 1_000_000L),
    UNDER_500_KB("Under 500 KB", "Ultra compact for strict size caps", 500_000L),
    UNDER_5_MB("Under 5 MB", "Preserves sharper graphics", 5_000_000L),
    BEST_QUALITY("Best Quality", "Gentle optimization with crisp text", 8_000_000L)
}

data class CompressionResult(
    val outputEntity: PdfDocumentEntity,
    val originalSizeBytes: Long,
    val compressedSizeBytes: Long,
    val reductionPercentage: Int,
    val targetReached: Boolean,
    val qualityLevelName: String,
    val message: String
)

data class CompressionStepInfo(
    val attemptNumber: Int,
    val maxAttempts: Int,
    val currentDpi: Int,
    val jpegQuality: Int,
    val statusMessage: String
)

object PdfCompressorEngine {

    private data class CompressionSetting(
        val dpi: Int,
        val jpegQuality: Int,
        val label: String
    )

    private val COMPRESSION_STEPS = listOf(
        CompressionSetting(dpi = 150, jpegQuality = 85, label = "High Quality"),
        CompressionSetting(dpi = 130, jpegQuality = 72, label = "Balanced Quality"),
        CompressionSetting(dpi = 105, jpegQuality = 60, label = "Standard Optimization"),
        CompressionSetting(dpi = 85, jpegQuality = 45, label = "Strong Compression"),
        CompressionSetting(dpi = 65, jpegQuality = 30, label = "Maximum Compactness")
    )

    suspend fun compressPdf(
        context: Context,
        repository: PdfRepository,
        inputFile: File,
        preset: CompressionPreset = CompressionPreset.UNDER_2_MB,
        onProgress: (stepInfo: CompressionStepInfo) -> Unit = {}
    ): Result<CompressionResult> = withContext(Dispatchers.IO) {
        if (!inputFile.exists() || inputFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("Source PDF does not exist or is empty"))
        }

        val originalSize = inputFile.length()
        val tempDir = File(context.cacheDir, "temp_processing").apply { mkdirs() }
        val docsDir = File(context.filesDir, "documents").apply { mkdirs() }

        var bestCandidateFile: File? = null
        var bestCandidateSize = Long.MAX_VALUE
        var bestLabel = "Optimized"
        var targetReached = false

        try {
            val totalSteps = COMPRESSION_STEPS.size

            for (i in COMPRESSION_STEPS.indices) {
                val setting = COMPRESSION_STEPS[i]

                onProgress(
                    CompressionStepInfo(
                        attemptNumber = i + 1,
                        maxAttempts = totalSteps,
                        currentDpi = setting.dpi,
                        jpegQuality = setting.jpegQuality,
                        statusMessage = "Analyzing & compressing: ${setting.label} (${setting.dpi} DPI, ${setting.jpegQuality}% quality)..."
                    )
                )

                val attemptFile = File(tempDir, "attempt_${i}_${System.currentTimeMillis()}.pdf")
                val success = renderAndCompressPdf(
                    inputFile = inputFile,
                    outputFile = attemptFile,
                    dpi = setting.dpi,
                    jpegQuality = setting.jpegQuality
                )

                if (success && attemptFile.exists()) {
                    val attemptSize = attemptFile.length()

                    if (attemptSize < bestCandidateSize) {
                        bestCandidateFile?.delete()
                        bestCandidateFile = attemptFile
                        bestCandidateSize = attemptSize
                        bestLabel = setting.label
                    } else {
                        attemptFile.delete()
                    }

                    // Check if we hit the target size!
                    if (bestCandidateSize <= preset.targetBytes) {
                        targetReached = true
                        break
                    }
                }
            }

            val finalFileToUse = bestCandidateFile ?: inputFile
            val finalSize = finalFileToUse.length()

            // Prepare permanent destination
            val baseName = inputFile.nameWithoutExtension.replace("_compressed", "")
            val finalName = "${baseName}_compressed.pdf"
            val permanentFile = File(docsDir, finalName)

            if (finalFileToUse != permanentFile) {
                finalFileToUse.copyTo(permanentFile, overwrite = true)
                if (finalFileToUse != inputFile) {
                    finalFileToUse.delete()
                }
            }

            val reduction = if (originalSize > 0 && finalSize < originalSize) {
                (((originalSize - finalSize).toDouble() / originalSize.toDouble()) * 100).toInt()
            } else {
                0
            }

            val targetHit = finalSize <= preset.targetBytes
            val pageCount = PdfPreviewEngine.getPageCount(context, permanentFile)
            val thumbPath = PdfPreviewEngine.generateThumbnail(context, permanentFile)

            val entity = PdfDocumentEntity(
                fileName = permanentFile.name,
                filePath = permanentFile.absolutePath,
                fileSizeBytes = finalSize,
                pageCount = pageCount,
                category = "COMPRESSED",
                source = "COMPRESS",
                originalSizeBytes = originalSize,
                thumbnailPath = thumbPath
            )
            val docId = repository.insertDocument(entity)

            val message = when {
                targetHit -> "Successfully compressed below ${PdfDocumentEntity.formatFileSize(preset.targetBytes)}!"
                reduction > 0 -> "Reduced by $reduction% (smallest safe version achieved)."
                else -> "Document already optimized to minimal stream size."
            }

            Result.success(
                CompressionResult(
                    outputEntity = entity.copy(id = docId),
                    originalSizeBytes = originalSize,
                    compressedSizeBytes = finalSize,
                    reductionPercentage = reduction,
                    targetReached = targetHit,
                    qualityLevelName = bestLabel,
                    message = message
                )
            )
        } catch (e: Exception) {
            bestCandidateFile?.delete()
            Result.failure(e)
        }
    }

    private fun renderAndCompressPdf(
        inputFile: File,
        outputFile: File,
        dpi: Int,
        jpegQuality: Int
    ): Boolean {
        return try {
            val pfd = ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY) ?: return false
            val renderer = PdfRenderer(pfd)
            val pdfDoc = PdfDocument()

            // Base PDF points standard is 72 pt per inch
            val scale = dpi.toFloat() / 72f

            for (pageIndex in 0 until renderer.pageCount) {
                val page = renderer.openPage(pageIndex)
                val targetW = (page.width * scale).toInt().coerceAtLeast(100)
                val targetH = (page.height * scale).toInt().coerceAtLeast(100)

                val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                page.close()

                // Compress bitmap to JPEG stream
                val stream = ByteArrayOutputStream()
                bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, stream)
                val compressedBytes = stream.toByteArray()
                bitmap.recycle()

                // Decode compressed JPEG stream
                val compressedBitmap = BitmapFactory.decodeByteArray(compressedBytes, 0, compressedBytes.size)

                // Draw into new clean PDF page with original point dimensions
                val pageInfo = PdfDocument.PageInfo.Builder(page.width, page.height, pageIndex + 1).create()
                val newPage = pdfDoc.startPage(pageInfo)
                val canvas = newPage.canvas

                val destRect = android.graphics.Rect(0, 0, page.width, page.height)
                val srcRect = android.graphics.Rect(0, 0, compressedBitmap.width, compressedBitmap.height)
                val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
                canvas.drawBitmap(compressedBitmap, srcRect, destRect, paint)

                pdfDoc.finishPage(newPage)
                compressedBitmap.recycle()
            }

            renderer.close()
            pfd.close()

            FileOutputStream(outputFile).use { out ->
                pdfDoc.writeTo(out)
            }
            pdfDoc.close()
            true
        } catch (e: Exception) {
            false
        }
    }
}
