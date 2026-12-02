package com.example.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "pdf_documents")
data class PdfDocumentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val fileName: String,
    val filePath: String,
    val fileSizeBytes: Long,
    val pageCount: Int,
    val createdAt: Long = System.currentTimeMillis(),
    val lastOpenedAt: Long = System.currentTimeMillis(),
    val category: String, // "CREATED", "COMPRESSED", "CONVERTED", "SAVED"
    val source: String, // "IMAGES", "CAMERA", "WORD", "COMPRESS", "MERGE", "TOOLS"
    val originalSizeBytes: Long = 0L,
    val thumbnailPath: String? = null
) {
    val formattedSize: String
        get() = formatFileSize(fileSizeBytes)

    val formattedOriginalSize: String
        get() = if (originalSizeBytes > 0) formatFileSize(originalSizeBytes) else ""

    val compressionReductionPercent: Int
        get() {
            if (originalSizeBytes <= 0 || fileSizeBytes >= originalSizeBytes) return 0
            val reduction = (originalSizeBytes - fileSizeBytes).toDouble() / originalSizeBytes.toDouble() * 100.0
            return reduction.toInt()
        }

    companion object {
        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0) return "0 B"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            val gb = mb / 1024.0
            return when {
                gb >= 1.0 -> String.format("%.2f GB", gb)
                mb >= 1.0 -> String.format("%.2f MB", mb)
                kb >= 1.0 -> String.format("%.1f KB", kb)
                else -> "$bytes B"
            }
        }
    }
}
