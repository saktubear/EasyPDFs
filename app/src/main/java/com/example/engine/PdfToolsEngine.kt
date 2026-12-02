package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.example.data.model.PdfDocumentEntity
import com.example.data.repository.PdfRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

enum class PageNumberPosition(val displayName: String) {
    BOTTOM_CENTER("Bottom Center"),
    BOTTOM_RIGHT("Bottom Right"),
    TOP_RIGHT("Top Right"),
    TOP_CENTER("Top Center")
}

object PdfToolsEngine {

    suspend fun mergePdfs(
        context: Context,
        repository: PdfRepository,
        inputFiles: List<File>,
        outputFileName: String
    ): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        if (inputFiles.size < 2) {
            return@withContext Result.failure(IllegalArgumentException("Please select at least 2 PDFs to merge"))
        }

        try {
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val cleanName = if (outputFileName.endsWith(".pdf", ignoreCase = true)) outputFileName else "$outputFileName.pdf"
            val outputFile = File(docsDir, cleanName)

            val mergedDoc = PdfDocument()
            var globalPageCount = 0

            for (file in inputFiles) {
                if (!file.exists()) continue
                ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                    PdfRenderer(pfd).use { renderer ->
                        for (i in 0 until renderer.pageCount) {
                            val page = renderer.openPage(i)
                            val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            page.close()

                            globalPageCount++
                            val pageInfo = PdfDocument.PageInfo.Builder(page.width, page.height, globalPageCount).create()
                            val newPage = mergedDoc.startPage(pageInfo)
                            val canvas = newPage.canvas

                            canvas.drawBitmap(bitmap, null, Rect(0, 0, page.width, page.height), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                            mergedDoc.finishPage(newPage)
                            bitmap.recycle()
                        }
                    }
                }
            }

            FileOutputStream(outputFile).use { out ->
                mergedDoc.writeTo(out)
            }
            mergedDoc.close()

            val thumbPath = PdfPreviewEngine.generateThumbnail(context, outputFile)
            val entity = PdfDocumentEntity(
                fileName = outputFile.name,
                filePath = outputFile.absolutePath,
                fileSizeBytes = outputFile.length(),
                pageCount = globalPageCount,
                category = "CREATED",
                source = "MERGE",
                thumbnailPath = thumbPath
            )
            val id = repository.insertDocument(entity)
            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun splitOrExtractPages(
        context: Context,
        repository: PdfRepository,
        inputFile: File,
        pageIndicesToKeep: List<Int>, // 0-based
        outputFileName: String,
        isExtract: Boolean = true
    ): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        if (!inputFile.exists()) {
            return@withContext Result.failure(IllegalArgumentException("File does not exist"))
        }
        if (pageIndicesToKeep.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No pages selected"))
        }

        try {
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val cleanName = if (outputFileName.endsWith(".pdf", ignoreCase = true)) outputFileName else "$outputFileName.pdf"
            val outputFile = File(docsDir, cleanName)

            val outputDoc = PdfDocument()
            var pageCounter = 0

            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (pageIdx in pageIndicesToKeep) {
                        if (pageIdx in 0 until renderer.pageCount) {
                            val page = renderer.openPage(pageIdx)
                            val bitmap = Bitmap.createBitmap(page.width * 2, page.height * 2, Bitmap.Config.ARGB_8888)
                            bitmap.eraseColor(Color.WHITE)
                            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                            page.close()

                            pageCounter++
                            val pageInfo = PdfDocument.PageInfo.Builder(page.width, page.height, pageCounter).create()
                            val newPage = outputDoc.startPage(pageInfo)
                            val canvas = newPage.canvas

                            canvas.drawBitmap(bitmap, null, Rect(0, 0, page.width, page.height), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                            outputDoc.finishPage(newPage)
                            bitmap.recycle()
                        }
                    }
                }
            }

            FileOutputStream(outputFile).use { out ->
                outputDoc.writeTo(out)
            }
            outputDoc.close()

            val thumbPath = PdfPreviewEngine.generateThumbnail(context, outputFile)
            val entity = PdfDocumentEntity(
                fileName = outputFile.name,
                filePath = outputFile.absolutePath,
                fileSizeBytes = outputFile.length(),
                pageCount = pageCounter,
                category = "CREATED",
                source = if (isExtract) "EXTRACT" else "SPLIT",
                thumbnailPath = thumbPath
            )
            val id = repository.insertDocument(entity)
            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun rotatePages(
        context: Context,
        repository: PdfRepository,
        inputFile: File,
        rotationDegrees: Int = 90,
        outputFileName: String
    ): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        if (!inputFile.exists()) {
            return@withContext Result.failure(IllegalArgumentException("File does not exist"))
        }

        try {
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val cleanName = if (outputFileName.endsWith(".pdf", ignoreCase = true)) outputFileName else "$outputFileName.pdf"
            val outputFile = File(docsDir, cleanName)

            val rotatedDoc = PdfDocument()

            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        val page = renderer.openPage(i)
                        val origW = page.width
                        val origH = page.height

                        val bitmap = Bitmap.createBitmap(origW * 2, origH * 2, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        page.close()

                        val isQuarterTurn = (rotationDegrees / 90) % 2 != 0
                        val targetW = if (isQuarterTurn) origH else origW
                        val targetH = if (isQuarterTurn) origW else origH

                        val matrix = Matrix().apply {
                            postRotate(rotationDegrees.toFloat())
                        }
                        val rotatedBitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
                        bitmap.recycle()

                        val pageInfo = PdfDocument.PageInfo.Builder(targetW, targetH, i + 1).create()
                        val newPage = rotatedDoc.startPage(pageInfo)
                        val canvas = newPage.canvas

                        canvas.drawBitmap(rotatedBitmap, null, Rect(0, 0, targetW, targetH), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                        rotatedDoc.finishPage(newPage)
                        rotatedBitmap.recycle()
                    }
                }
            }

            FileOutputStream(outputFile).use { out ->
                rotatedDoc.writeTo(out)
            }
            rotatedDoc.close()

            val pageCount = PdfPreviewEngine.getPageCount(context, outputFile)
            val thumbPath = PdfPreviewEngine.generateThumbnail(context, outputFile)

            val entity = PdfDocumentEntity(
                fileName = outputFile.name,
                filePath = outputFile.absolutePath,
                fileSizeBytes = outputFile.length(),
                pageCount = pageCount,
                category = "CREATED",
                source = "TOOLS",
                thumbnailPath = thumbPath
            )
            val id = repository.insertDocument(entity)
            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addPageNumbers(
        context: Context,
        repository: PdfRepository,
        inputFile: File,
        position: PageNumberPosition = PageNumberPosition.BOTTOM_CENTER,
        formatPattern: String = "Page %d of %d",
        outputFileName: String
    ): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        try {
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val cleanName = if (outputFileName.endsWith(".pdf", ignoreCase = true)) outputFileName else "$outputFileName.pdf"
            val outputFile = File(docsDir, cleanName)

            val doc = PdfDocument()

            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val totalPages = renderer.pageCount
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.DKGRAY
                        textSize = 10f * 1.33f
                        typeface = Typeface.DEFAULT
                    }

                    for (i in 0 until totalPages) {
                        val page = renderer.openPage(i)
                        val w = page.width
                        val h = page.height

                        val bitmap = Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        page.close()

                        val pageInfo = PdfDocument.PageInfo.Builder(w, h, i + 1).create()
                        val newPage = doc.startPage(pageInfo)
                        val canvas = newPage.canvas

                        canvas.drawBitmap(bitmap, null, Rect(0, 0, w, h), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                        bitmap.recycle()

                        val pageText = try {
                            String.format(formatPattern, i + 1, totalPages)
                        } catch (e: Exception) {
                            "${i + 1} / $totalPages"
                        }
                        val textWidth = textPaint.measureText(pageText)

                        val (textX, textY) = when (position) {
                            PageNumberPosition.BOTTOM_CENTER -> Pair((w - textWidth) / 2f, h - 24f)
                            PageNumberPosition.BOTTOM_RIGHT -> Pair(w - textWidth - 36f, h - 24f)
                            PageNumberPosition.TOP_RIGHT -> Pair(w - textWidth - 36f, 32f)
                            PageNumberPosition.TOP_CENTER -> Pair((w - textWidth) / 2f, 32f)
                        }

                        canvas.drawText(pageText, textX, textY, textPaint)
                        doc.finishPage(newPage)
                    }
                }
            }

            FileOutputStream(outputFile).use { out ->
                doc.writeTo(out)
            }
            doc.close()

            val thumbPath = PdfPreviewEngine.generateThumbnail(context, outputFile)
            val pageCount = PdfPreviewEngine.getPageCount(context, outputFile)
            val entity = PdfDocumentEntity(
                fileName = outputFile.name,
                filePath = outputFile.absolutePath,
                fileSizeBytes = outputFile.length(),
                pageCount = pageCount,
                category = "CREATED",
                source = "TOOLS",
                thumbnailPath = thumbPath
            )
            val id = repository.insertDocument(entity)
            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addWatermark(
        context: Context,
        repository: PdfRepository,
        inputFile: File,
        watermarkText: String,
        opacityAlpha: Int = 45, // 0-255
        outputFileName: String
    ): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        try {
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val cleanName = if (outputFileName.endsWith(".pdf", ignoreCase = true)) outputFileName else "$outputFileName.pdf"
            val outputFile = File(docsDir, cleanName)

            val doc = PdfDocument()

            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = Color.RED
                        alpha = opacityAlpha.coerceIn(15, 180)
                        textSize = 42f
                        typeface = Typeface.DEFAULT_BOLD
                        textAlign = Paint.Align.CENTER
                    }

                    for (i in 0 until renderer.pageCount) {
                        val page = renderer.openPage(i)
                        val w = page.width
                        val h = page.height

                        val bitmap = Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        page.close()

                        val pageInfo = PdfDocument.PageInfo.Builder(w, h, i + 1).create()
                        val newPage = doc.startPage(pageInfo)
                        val canvas = newPage.canvas

                        canvas.drawBitmap(bitmap, null, Rect(0, 0, w, h), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                        bitmap.recycle()

                        // Draw diagonal watermark centered on page
                        canvas.save()
                        canvas.translate(w / 2f, h / 2f)
                        canvas.rotate(-45f)
                        canvas.drawText(watermarkText.uppercase(), 0f, 0f, textPaint)
                        canvas.restore()

                        doc.finishPage(newPage)
                    }
                }
            }

            FileOutputStream(outputFile).use { out ->
                doc.writeTo(out)
            }
            doc.close()

            val thumbPath = PdfPreviewEngine.generateThumbnail(context, outputFile)
            val pageCount = PdfPreviewEngine.getPageCount(context, outputFile)
            val entity = PdfDocumentEntity(
                fileName = outputFile.name,
                filePath = outputFile.absolutePath,
                fileSizeBytes = outputFile.length(),
                pageCount = pageCount,
                category = "CREATED",
                source = "TOOLS",
                thumbnailPath = thumbPath
            )
            val id = repository.insertDocument(entity)
            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun addSignature(
        context: Context,
        repository: PdfRepository,
        inputFile: File,
        signatureBitmap: Bitmap,
        targetPageIndex: Int = 0,
        outputFileName: String
    ): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        try {
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val cleanName = if (outputFileName.endsWith(".pdf", ignoreCase = true)) outputFileName else "$outputFileName.pdf"
            val outputFile = File(docsDir, cleanName)

            val doc = PdfDocument()

            ParcelFileDescriptor.open(inputFile, ParcelFileDescriptor.MODE_READ_ONLY).use { pfd ->
                PdfRenderer(pfd).use { renderer ->
                    for (i in 0 until renderer.pageCount) {
                        val page = renderer.openPage(i)
                        val w = page.width
                        val h = page.height

                        val bitmap = Bitmap.createBitmap(w * 2, h * 2, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_PRINT)
                        page.close()

                        val pageInfo = PdfDocument.PageInfo.Builder(w, h, i + 1).create()
                        val newPage = doc.startPage(pageInfo)
                        val canvas = newPage.canvas

                        canvas.drawBitmap(bitmap, null, Rect(0, 0, w, h), Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
                        bitmap.recycle()

                        if (i == targetPageIndex) {
                            // Stamp signature in bottom-right signature area
                            val sigWidth = 140
                            val sigHeight = (sigWidth * (signatureBitmap.height.toFloat() / signatureBitmap.width.toFloat())).toInt().coerceIn(40, 100)
                            val sigRect = Rect(w - sigWidth - 40, h - sigHeight - 50, w - 40, h - 50)
                            canvas.drawBitmap(signatureBitmap, null, sigRect, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))

                            val sigLinePaint = Paint().apply {
                                color = Color.GRAY
                                strokeWidth = 1f
                            }
                            canvas.drawLine((w - sigWidth - 40).toFloat(), (h - 45).toFloat(), (w - 40).toFloat(), (h - 45).toFloat(), sigLinePaint)
                            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                                color = Color.DKGRAY
                                textSize = 9f * 1.33f
                            }
                            canvas.drawText("Authorized Signature", (w - sigWidth - 40).toFloat(), (h - 32).toFloat(), textPaint)
                        }

                        doc.finishPage(newPage)
                    }
                }
            }

            FileOutputStream(outputFile).use { out ->
                doc.writeTo(out)
            }
            doc.close()

            val thumbPath = PdfPreviewEngine.generateThumbnail(context, outputFile)
            val pageCount = PdfPreviewEngine.getPageCount(context, outputFile)
            val entity = PdfDocumentEntity(
                fileName = outputFile.name,
                filePath = outputFile.absolutePath,
                fileSizeBytes = outputFile.length(),
                pageCount = pageCount,
                category = "CREATED",
                source = "TOOLS",
                thumbnailPath = thumbPath
            )
            val id = repository.insertDocument(entity)
            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
