package com.example.data.repository

import android.content.Context
import com.example.data.local.AppDatabase
import com.example.data.local.PdfDocumentDao
import com.example.data.model.PdfDocumentEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File

class PdfRepository(private val context: Context) {
    private val dao: PdfDocumentDao = AppDatabase.getDatabase(context).pdfDocumentDao()

    val allDocuments: Flow<List<PdfDocumentEntity>> = dao.getAllDocuments()
    val recentDocuments: Flow<List<PdfDocumentEntity>> = dao.getRecentlyCreated(10)
    val recentlyOpened: Flow<List<PdfDocumentEntity>> = dao.getRecentlyOpened(10)

    fun getDocumentsByCategory(category: String): Flow<List<PdfDocumentEntity>> {
        return if (category == "ALL") dao.getAllDocuments() else dao.getDocumentsByCategory(category)
    }

    suspend fun getDocumentById(id: Long): PdfDocumentEntity? = withContext(Dispatchers.IO) {
        dao.getDocumentById(id)
    }

    suspend fun insertDocument(document: PdfDocumentEntity): Long = withContext(Dispatchers.IO) {
        dao.insertDocument(document)
    }

    suspend fun updateLastOpened(id: Long) = withContext(Dispatchers.IO) {
        dao.updateLastOpened(id)
    }

    suspend fun renameDocument(id: Long, newDisplayName: String): Boolean = withContext(Dispatchers.IO) {
        val doc = dao.getDocumentById(id) ?: return@withContext false
        val cleanName = if (newDisplayName.endsWith(".pdf", ignoreCase = true)) {
            newDisplayName
        } else {
            "$newDisplayName.pdf"
        }
        val currentFile = File(doc.filePath)
        if (!currentFile.exists()) {
            dao.renameDocument(id, cleanName, doc.filePath)
            return@withContext true
        }

        val parent = currentFile.parentFile ?: context.filesDir
        val targetFile = File(parent, cleanName)
        val success = if (currentFile.absolutePath != targetFile.absolutePath) {
            currentFile.renameTo(targetFile)
        } else {
            true
        }

        if (success) {
            dao.renameDocument(id, cleanName, targetFile.absolutePath)
        }
        success
    }

    suspend fun deleteDocument(id: Long): Boolean = withContext(Dispatchers.IO) {
        val doc = dao.getDocumentById(id) ?: return@withContext false
        val file = File(doc.filePath)
        if (file.exists()) {
            file.delete()
        }
        doc.thumbnailPath?.let { thumb ->
            val thumbFile = File(thumb)
            if (thumbFile.exists()) thumbFile.delete()
        }
        dao.deleteDocumentById(id)
        true
    }

    suspend fun getStorageStats(): StorageStats = withContext(Dispatchers.IO) {
        val docsDir = File(context.filesDir, "documents")
        val thumbsDir = File(context.cacheDir, "thumbnails")
        val tempDir = File(context.cacheDir, "temp_processing")

        fun dirSize(dir: File): Long {
            if (!dir.exists()) return 0L
            return dir.walkTopDown().filter { it.isFile }.map { it.length() }.sum()
        }

        val docSize = dirSize(docsDir)
        val cacheSize = dirSize(thumbsDir) + dirSize(tempDir)
        val docCount = if (docsDir.exists()) docsDir.listFiles()?.filter { it.isFile }?.size ?: 0 else 0

        StorageStats(
            documentsSizeBytes = docSize,
            cacheSizeBytes = cacheSize,
            totalSizeBytes = docSize + cacheSize,
            documentCount = docCount
        )
    }

    suspend fun clearCache(): Boolean = withContext(Dispatchers.IO) {
        try {
            val thumbsDir = File(context.cacheDir, "thumbnails")
            val tempDir = File(context.cacheDir, "temp_processing")
            if (thumbsDir.exists()) thumbsDir.deleteRecursively()
            if (tempDir.exists()) tempDir.deleteRecursively()
            thumbsDir.mkdirs()
            tempDir.mkdirs()
            true
        } catch (e: Exception) {
            false
        }
    }
}

data class StorageStats(
    val documentsSizeBytes: Long,
    val cacheSizeBytes: Long,
    val totalSizeBytes: Long,
    val documentCount: Int
) {
    val formattedTotal: String
        get() = PdfDocumentEntity.formatFileSize(totalSizeBytes)

    val formattedDocs: String
        get() = PdfDocumentEntity.formatFileSize(documentsSizeBytes)

    val formattedCache: String
        get() = PdfDocumentEntity.formatFileSize(cacheSizeBytes)
}
