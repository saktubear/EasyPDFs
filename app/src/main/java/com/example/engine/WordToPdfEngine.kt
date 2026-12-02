package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import com.example.data.model.PdfDocumentEntity
import com.example.data.repository.PdfRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

sealed class DocxElement {
    data class Paragraph(
        val runs: List<TextRun>,
        val isHeading: Boolean = false,
        val headingLevel: Int = 0,
        val alignment: Layout.Alignment = Layout.Alignment.ALIGN_NORMAL,
        val isPageBreak: Boolean = false
    ) : DocxElement()

    data class Table(
        val rows: List<List<String>>
    ) : DocxElement()

    data class ImageElement(
        val bitmap: Bitmap
    ) : DocxElement()
}

data class TextRun(
    val text: String,
    val isBold: Boolean = false,
    val isItalic: Boolean = false,
    val isUnderline: Boolean = false,
    val fontSizePt: Float = 11f,
    val colorHex: String? = null
)

object WordToPdfEngine {

    suspend fun convertWordToPdf(
        context: Context,
        repository: PdfRepository,
        inputFile: File,
        customOutputName: String? = null,
        onProgress: (percent: Int) -> Unit = {}
    ): Result<PdfDocumentEntity> = withContext(Dispatchers.IO) {
        if (!inputFile.exists() || inputFile.length() == 0L) {
            return@withContext Result.failure(IllegalArgumentException("Word document does not exist or is empty"))
        }

        try {
            onProgress(15)
            val isDocx = inputFile.name.endsWith(".docx", ignoreCase = true) || isZipArchive(inputFile)
            val elements = if (isDocx) {
                parseDocxArchive(inputFile)
            } else {
                parseLegacyDocOrText(inputFile)
            }

            onProgress(45)
            val docsDir = File(context.filesDir, "documents").apply { mkdirs() }
            val baseName = customOutputName?.trim()?.ifEmpty { null }
                ?: "${inputFile.nameWithoutExtension}.pdf"
            val cleanName = if (baseName.endsWith(".pdf", ignoreCase = true)) baseName else "$baseName.pdf"
            val outputFile = File(docsDir, cleanName)

            renderElementsToPdf(elements, outputFile)
            onProgress(85)

            val pageCount = PdfPreviewEngine.getPageCount(context, outputFile).coerceAtLeast(1)
            val thumbPath = PdfPreviewEngine.generateThumbnail(context, outputFile)

            val entity = PdfDocumentEntity(
                fileName = outputFile.name,
                filePath = outputFile.absolutePath,
                fileSizeBytes = outputFile.length(),
                pageCount = pageCount,
                category = "CONVERTED",
                source = "WORD",
                thumbnailPath = thumbPath
            )
            val id = repository.insertDocument(entity)
            onProgress(100)

            Result.success(entity.copy(id = id))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun isZipArchive(file: File): Boolean {
        return try {
            FileInputStream(file).use { input ->
                val b = ByteArray(4)
                if (input.read(b) == 4) {
                    b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte()
                } else false
            }
        } catch (e: Exception) {
            false
        }
    }

    private fun parseDocxArchive(file: File): List<DocxElement> {
        val elements = mutableListOf<DocxElement>()
        val mediaMap = mutableMapOf<String, Bitmap>()

        // Pass 1: Extract media images
        try {
            ZipInputStream(FileInputStream(file)).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    if (entry.name.startsWith("word/media/")) {
                        val bytes = zip.readBytes()
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.let { bmp ->
                            mediaMap[entry.name.substringAfterLast("/")] = bmp
                        }
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } catch (e: Exception) {
            // Ignore media extraction failure and proceed with text
        }

        // Pass 2: Extract document.xml
        var documentXmlBytes: ByteArray? = null
        try {
            ZipInputStream(FileInputStream(file)).use { zip ->
                var entry: ZipEntry? = zip.nextEntry
                while (entry != null) {
                    if (entry.name == "word/document.xml") {
                        documentXmlBytes = zip.readBytes()
                        break
                    }
                    zip.closeEntry()
                    entry = zip.nextEntry
                }
            }
        } catch (e: Exception) {
            // Ignore
        }

        if (documentXmlBytes != null) {
            parseDocumentXml(ByteArrayInputStream(documentXmlBytes), mediaMap, elements)
        } else {
            // Fallback plain extraction
            elements.addAll(parseLegacyDocOrText(file))
        }

        return elements
    }

    private fun parseDocumentXml(
        inputStream: InputStream,
        mediaMap: Map<String, Bitmap>,
        outList: MutableList<DocxElement>
    ) {
        val factory = XmlPullParserFactory.newInstance()
        factory.isNamespaceAware = true
        val parser = factory.newPullParser()
        parser.setInput(inputStream, "UTF-8")

        var eventType = parser.eventType
        var inParagraph = false
        var inRun = false
        var inTable = false
        var inRow = false
        var inCell = false

        var isBold = false
        var isItalic = false
        var isUnderline = false
        var fontSizePt = 11f
        var colorHex: String? = null
        var alignment = Layout.Alignment.ALIGN_NORMAL
        var isHeading = false
        var headingLevel = 0
        var hasPageBreak = false

        val currentRuns = mutableListOf<TextRun>()
        val currentRows = mutableListOf<MutableList<String>>()
        var currentRow = mutableListOf<String>()
        val currentCellText = StringBuilder()

        while (eventType != XmlPullParser.END_DOCUMENT) {
            val name = parser.name ?: ""

            when (eventType) {
                XmlPullParser.START_TAG -> {
                    when (name) {
                        "p" -> {
                            inParagraph = true
                            currentRuns.clear()
                            alignment = Layout.Alignment.ALIGN_NORMAL
                            isHeading = false
                            headingLevel = 0
                            hasPageBreak = false
                        }
                        "pStyle" -> {
                            val styleVal = parser.getAttributeValue(null, "val") ?: ""
                            if (styleVal.startsWith("Heading", ignoreCase = true) || styleVal.equals("Title", ignoreCase = true)) {
                                isHeading = true
                                headingLevel = styleVal.filter { it.isDigit() }.toIntOrNull() ?: 1
                            }
                        }
                        "jc" -> {
                            val alignVal = parser.getAttributeValue(null, "val") ?: ""
                            alignment = when (alignVal.lowercase()) {
                                "center" -> Layout.Alignment.ALIGN_CENTER
                                "right" -> Layout.Alignment.ALIGN_OPPOSITE
                                else -> Layout.Alignment.ALIGN_NORMAL
                            }
                        }
                        "tbl" -> {
                            inTable = true
                            currentRows.clear()
                        }
                        "tr" -> {
                            inRow = true
                            currentRow = mutableListOf()
                        }
                        "tc" -> {
                            inCell = true
                            currentCellText.clear()
                        }
                        "r" -> {
                            inRun = true
                            isBold = false
                            isItalic = false
                            isUnderline = false
                            fontSizePt = if (isHeading) 16f else 11f
                            colorHex = null
                        }
                        "b" -> isBold = true
                        "i" -> isItalic = true
                        "u" -> isUnderline = true
                        "sz" -> {
                            val szVal = parser.getAttributeValue(null, "val")?.toIntOrNull()
                            if (szVal != null && szVal > 0) {
                                fontSizePt = szVal / 2f
                            }
                        }
                        "color" -> {
                            colorHex = parser.getAttributeValue(null, "val")
                        }
                        "t" -> {
                            val text = parser.nextText()
                            if (text.isNotEmpty()) {
                                if (inCell) {
                                    currentCellText.append(text).append(" ")
                                } else {
                                    currentRuns.add(
                                        TextRun(
                                            text = text,
                                            isBold = isBold || isHeading,
                                            isItalic = isItalic,
                                            isUnderline = isUnderline,
                                            fontSizePt = fontSizePt,
                                            colorHex = colorHex
                                        )
                                    )
                                }
                            }
                        }
                        "br" -> {
                            val type = parser.getAttributeValue(null, "type")
                            if (type == "page") {
                                hasPageBreak = true
                            }
                        }
                        "blip" -> {
                            val embed = parser.getAttributeValue("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "embed")
                                ?: parser.getAttributeValue(null, "embed")
                            if (mediaMap.isNotEmpty()) {
                                val firstImg = mediaMap.values.firstOrNull()
                                if (firstImg != null) {
                                    outList.add(DocxElement.ImageElement(firstImg))
                                }
                            }
                        }
                    }
                }
                XmlPullParser.END_TAG -> {
                    when (name) {
                        "p" -> {
                            if (!inCell && (currentRuns.isNotEmpty() || hasPageBreak)) {
                                outList.add(
                                    DocxElement.Paragraph(
                                        runs = currentRuns.toList(),
                                        isHeading = isHeading,
                                        headingLevel = headingLevel,
                                        alignment = alignment,
                                        isPageBreak = hasPageBreak
                                    )
                                )
                            }
                            inParagraph = false
                        }
                        "tc" -> {
                            currentRow.add(currentCellText.toString().trim())
                            inCell = false
                        }
                        "tr" -> {
                            if (currentRow.isNotEmpty()) {
                                currentRows.add(currentRow)
                            }
                            inRow = false
                        }
                        "tbl" -> {
                            if (currentRows.isNotEmpty()) {
                                outList.add(DocxElement.Table(currentRows.toList()))
                            }
                            inTable = false
                        }
                        "r" -> inRun = false
                    }
                }
            }
            eventType = parser.next()
        }
    }

    private fun parseLegacyDocOrText(file: File): List<DocxElement> {
        val elements = mutableListOf<DocxElement>()
        try {
            val content = file.readText(Charsets.UTF_8).ifEmpty {
                file.readText(Charsets.ISO_8859_1)
            }
            // Filter printable characters and split into paragraphs
            val cleaned = content.replace(Regex("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F]"), " ")
            val lines = cleaned.split("\n", "\r").map { it.trim() }.filter { it.length > 2 }

            for (line in lines) {
                val isHeading = line.length < 50 && (line.all { it.isUpperCase() || it.isWhitespace() } || line.endsWith(":"))
                elements.add(
                    DocxElement.Paragraph(
                        runs = listOf(
                            TextRun(
                                text = line,
                                isBold = isHeading,
                                fontSizePt = if (isHeading) 14f else 11f
                            )
                        ),
                        isHeading = isHeading
                    )
                )
            }
        } catch (e: Exception) {
            elements.add(
                DocxElement.Paragraph(
                    runs = listOf(TextRun(text = "Document converted from ${file.name}"))
                )
            )
        }
        return elements
    }

    private fun renderElementsToPdf(elements: List<DocxElement>, outputFile: File) {
        val pdfDoc = PdfDocument()

        // Standard A4 dimensions in PDF points
        val pageWidth = 595
        val pageHeight = 842
        val margin = 40
        val contentWidth = pageWidth - (margin * 2)

        var pageIndex = 1
        var currentPage = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex).create())
        var canvas = currentPage.canvas
        canvas.drawColor(Color.WHITE)

        var currentY = margin.toFloat()

        fun checkPageBreak(requiredHeight: Float) {
            if (currentY + requiredHeight > pageHeight - margin) {
                pdfDoc.finishPage(currentPage)
                pageIndex++
                currentPage = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex).create())
                canvas = currentPage.canvas
                canvas.drawColor(Color.WHITE)
                currentY = margin.toFloat()
            }
        }

        for (element in elements) {
            when (element) {
                is DocxElement.Paragraph -> {
                    if (element.isPageBreak) {
                        pdfDoc.finishPage(currentPage)
                        pageIndex++
                        currentPage = pdfDoc.startPage(PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageIndex).create())
                        canvas = currentPage.canvas
                        canvas.drawColor(Color.WHITE)
                        currentY = margin.toFloat()
                        continue
                    }

                    val fullText = element.runs.joinToString("") { it.text }
                    if (fullText.isBlank()) {
                        currentY += 10f
                        continue
                    }

                    val primaryRun = element.runs.firstOrNull()
                    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = (primaryRun?.fontSizePt ?: 11f) * 1.33f
                        color = parseColorHex(primaryRun?.colorHex) ?: Color.BLACK
                        typeface = when {
                            primaryRun?.isBold == true && primaryRun.isItalic -> Typeface.create(Typeface.DEFAULT, Typeface.BOLD_ITALIC)
                            primaryRun?.isBold == true -> Typeface.DEFAULT_BOLD
                            primaryRun?.isItalic == true -> Typeface.create(Typeface.DEFAULT, Typeface.ITALIC)
                            else -> Typeface.DEFAULT
                        }
                    }

                    val staticLayout = StaticLayout.Builder.obtain(
                        fullText,
                        0,
                        fullText.length,
                        textPaint,
                        contentWidth
                    ).setAlignment(element.alignment)
                        .setLineSpacing(2f, 1.15f)
                        .build()

                    val blockHeight = staticLayout.height.toFloat()
                    checkPageBreak(blockHeight + 14f)

                    canvas.save()
                    canvas.translate(margin.toFloat(), currentY)
                    staticLayout.draw(canvas)
                    canvas.restore()

                    currentY += blockHeight + (if (element.isHeading) 16f else 8f)
                }

                is DocxElement.Table -> {
                    val rows = element.rows
                    if (rows.isEmpty()) continue

                    val colCount = rows.maxOfOrNull { it.size } ?: 1
                    val colWidth = contentWidth.toFloat() / colCount
                    val cellPadding = 6f

                    val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                        textSize = 10f * 1.33f
                        color = Color.DKGRAY
                    }
                    val borderPaint = Paint().apply {
                        color = Color.LTGRAY
                        strokeWidth = 1f
                        style = Paint.Style.STROKE
                    }

                    for (row in rows) {
                        val maxCellHeight = 24f
                        checkPageBreak(maxCellHeight + 4f)

                        var cellX = margin.toFloat()
                        for (cellText in row) {
                            canvas.drawRect(cellX, currentY, cellX + colWidth, currentY + maxCellHeight, borderPaint)
                            val truncated = if (cellText.length > 25) cellText.take(22) + "..." else cellText
                            canvas.drawText(truncated, cellX + cellPadding, currentY + maxCellHeight - 8f, textPaint)
                            cellX += colWidth
                        }
                        currentY += maxCellHeight
                    }
                    currentY += 12f
                }

                is DocxElement.ImageElement -> {
                    val bmp = element.bitmap
                    val maxImgWidth = contentWidth.toFloat()
                    val scale = minOf(maxImgWidth / bmp.width.toFloat(), 300f / bmp.height.toFloat())
                    val drawW = bmp.width * scale
                    val drawH = bmp.height * scale

                    checkPageBreak(drawH + 12f)
                    val destRect = Rect(
                        margin,
                        currentY.toInt(),
                        (margin + drawW).toInt(),
                        (currentY + drawH).toInt()
                    )
                    canvas.drawBitmap(bmp, null, destRect, Paint(Paint.ANTI_ALIAS_FLAG))
                    currentY += drawH + 14f
                }
            }
        }

        // Draw page footer on last page
        pdfDoc.finishPage(currentPage)

        FileOutputStream(outputFile).use { out ->
            pdfDoc.writeTo(out)
        }
        pdfDoc.close()
    }

    private fun parseColorHex(hex: String?): Int? {
        if (hex == null || hex.length !in 6..8) return null
        return try {
            Color.parseColor("#$hex")
        } catch (e: Exception) {
            null
        }
    }
}
