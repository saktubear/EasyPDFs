package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import com.example.data.model.PdfDocumentEntity
import com.example.data.repository.PdfRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class PdfPageSize(val displayName: String, val widthPt: Int, val heightPt: Int) {
    A4("A4 (210 x 297 mm)", 595, 842),
    A3("A3 (297 x 420 mm)", 842, 1191),
    LETTER("US Letter (8.5 x 11 in)", 612, 792),
    ORIGINAL("Original Dimensions", 0, 0)
}

enum class PdfOrientation(val displayName: String) {
    PORTRAIT("Portrait"),
    LANDSCAPE("Landscape")
}

enum class PdfMargin(val displayName: String, val marginPt: Int) {
    NONE("No Margin (0 mm)", 0),
    NARROW("Narrow (6 mm)", 18),
    NORMAL("Normal (12 mm)", 36),
    WIDE("Wide (25 mm)", 72)
}

enum class PdfImageFit(val displayName: String) {
    FIT_TO_PAGE("Fit to Page (No crop)"),
    FILL_PAGE("Fill Page (Crop to fill)")
}

data class ImagePageItem(
    val id: String = java.util.UUID.randomUUID().toString(),
    val uri: Uri? = null,
    val file: File? = null,
    val rotationDegrees: Int = 0,
    val filter: DocumentFilter = DocumentFilter.ORIGINAL
)

data class ImageToPdfOptions(
    val fileName: String,
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val orientation: PdfOrientation = PdfOrientation.PORTRAIT,
    val margin: PdfMargin = PdfMargin.NORMAL,
    val imageFit: PdfImageFit = PdfImageFit.FIT_TO_PAGE,
    val imageQuality: Int = 85
)

object ImageToPdfEngine {

    suspend fun createPdfFromImages(
        context: Context,
        repository: PdfRepository,
        pages: List<ImagePageItem>,
        options: ImageToPdfOptions,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        if (pages.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No images selected to create PDF"))
        }

        try {
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val cleanName = if (options.fileName.endsWith(".pdf", ignoreCase = true)) {
                options.fileName
            } else {
                "${options.fileName.trim().ifEmpty { "EasyPDF_" + System.currentTimeMillis() }}.pdf"
            }
            val outputFile = File(docsDir, cleanName)

            val pdfDocument = PdfDocument()
            val totalPages = pages.size

            for (i in pages.indices) {
                onProgress(i + 1, totalPages)
                val item = pages[i]
                var rawBitmap = loadBitmap(context, item) ?: continue

                // Apply rotation
                if (item.rotationDegrees % 360 != 0) {
                    val matrix = Matrix().apply { postRotate(item.rotationDegrees.toFloat()) }
                    val rotated = Bitmap.createBitmap(rawBitmap, 0, 0, rawBitmap.width, rawBitmap.height, matrix, true)
                    rawBitmap = rotated
                }

                // Apply enhancement filter
                val filteredBitmap = BitmapFilterUtils.applyFilter(rawBitmap, item.filter)

                // Compute page dimensions
                val (pageWidth, pageHeight) = computePageDimensions(
                    options.pageSize,
                    options.orientation,
                    filteredBitmap.width,
                    filteredBitmap.height
                )

                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, i + 1).create()
                val page = pdfDocument.startPage(pageInfo)
                val canvas = page.canvas

                // Clear background to crisp white
                canvas.drawColor(Color.WHITE)

                val margin = options.margin.marginPt
                val availLeft = margin.toFloat()
                val availTop = margin.toFloat()
                val availRight = (pageWidth - margin).toFloat()
                val availBottom = (pageHeight - margin).toFloat()
                val availWidth = availRight - availLeft
                val availHeight = availBottom - availTop

                if (availWidth > 0 && availHeight > 0) {
                    val destRect = computeDestinationRect(
                        filteredBitmap.width.toFloat(),
                        filteredBitmap.height.toFloat(),
                        availLeft,
                        availTop,
                        availWidth,
                        availHeight,
                        options.imageFit
                    )

                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
                    val srcRect = if (options.imageFit == PdfImageFit.FILL_PAGE) {
                        computeSourceCropRect(
                            filteredBitmap.width.toFloat(),
                            filteredBitmap.height.toFloat(),
                            availWidth,
                            availHeight
                        )
                    } else {
                        Rect(0, 0, filteredBitmap.width, filteredBitmap.height)
                    }

                    canvas.drawBitmap(filteredBitmap, srcRect, destRect, paint)
                }

                pdfDocument.finishPage(page)
            }

            FileOutputStream(outputFile).use { out ->
                pdfDocument.writeTo(out)
            }
            pdfDocument.close()

            // Generate thumbnail
            val thumbPath = PdfPreviewEngine.generateThumbnail(context, outputFile)

            // Register in database
            val entity = PdfDocumentEntity(
                fileName = outputFile.name,
                filePath = outputFile.absolutePath,
                fileSizeBytes = outputFile.length(),
                pageCount = totalPages,
                category = "CREATED",
                source = "IMAGES",
                thumbnailPath = thumbPath
            )
            val id = repository.insertDocument(entity)
            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun loadBitmap(context: Context, item: ImagePageItem): Bitmap? {
        return try {
            val options = BitmapFactory.Options().apply {
                inJustDecodeBounds = true
            }

            if (item.file != null && item.file.exists()) {
                BitmapFactory.decodeFile(item.file.absolutePath, options)
            } else if (item.uri != null) {
                context.contentResolver.openInputStream(item.uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, options)
                }
            } else {
                return null
            }

            // Downscale if image is gigantic (> 3000px) to prevent OOM
            var inSampleSize = 1
            val maxDimension = 3000
            while (options.outWidth / inSampleSize > maxDimension || options.outHeight / inSampleSize > maxDimension) {
                inSampleSize *= 2
            }

            val decodeOptions = BitmapFactory.Options().apply {
                this.inSampleSize = inSampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }

            if (item.file != null && item.file.exists()) {
                BitmapFactory.decodeFile(item.file.absolutePath, decodeOptions)
            } else if (item.uri != null) {
                context.contentResolver.openInputStream(item.uri)?.use { stream ->
                    BitmapFactory.decodeStream(stream, null, decodeOptions)
                }
            } else {
                null
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun computePageDimensions(
        pageSize: PdfPageSize,
        orientation: PdfOrientation,
        bitmapW: Int,
        bitmapH: Int
    ): Pair<Int, Int> {
        if (pageSize == PdfPageSize.ORIGINAL) {
            // Convert pixels to 72pt points
            val scale = 72f / 150f
            val w = (bitmapW * scale).toInt().coerceIn(200, 2400)
            val h = (bitmapH * scale).toInt().coerceIn(200, 2400)
            return Pair(w, h)
        }

        var w = pageSize.widthPt
        var h = pageSize.heightPt

        if (orientation == PdfOrientation.LANDSCAPE) {
            if (w < h) {
                val temp = w
                w = h
                h = temp
            }
        } else {
            if (w > h) {
                val temp = w
                w = h
                h = temp
            }
        }
        return Pair(w, h)
    }

    private fun computeDestinationRect(
        imgW: Float,
        imgH: Float,
        availX: Float,
        availY: Float,
        availW: Float,
        availH: Float,
        fit: PdfImageFit
    ): RectF {
        if (fit == PdfImageFit.FILL_PAGE) {
            return RectF(availX, availY, availX + availW, availY + availH)
        }

        val scale = minOf(availW / imgW, availH / imgH)
        val drawnW = imgW * scale
        val drawnH = imgH * scale
        val left = availX + (availW - drawnW) / 2f
        val top = availY + (availH - drawnH) / 2f
        return RectF(left, top, left + drawnW, top + drawnH)
    }

    private fun computeSourceCropRect(
        imgW: Float,
        imgH: Float,
        availW: Float,
        availH: Float
    ): Rect {
        val targetRatio = availW / availH
        val imgRatio = imgW / imgH

        return if (imgRatio > targetRatio) {
            // Image is wider than container; crop horizontally
            val cropW = imgH * targetRatio
            val left = ((imgW - cropW) / 2f).toInt()
            Rect(left, 0, (left + cropW).toInt(), imgH.toInt())
        } else {
            // Image is taller than container; crop vertically
            val cropH = imgW / targetRatio
            val top = ((imgH - cropH) / 2f).toInt()
            Rect(0, top, imgW.toInt(), (top + cropH).toInt())
        }
    }
}
