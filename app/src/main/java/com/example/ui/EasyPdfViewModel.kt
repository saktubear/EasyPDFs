package com.example.ui

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.model.PdfDocumentEntity
import com.example.data.repository.PdfRepository
import com.example.data.repository.StorageStats
import com.example.engine.CompressionPreset
import com.example.engine.CompressionResult
import com.example.engine.CompressionStepInfo
import com.example.engine.DocumentFilter
import com.example.engine.ImagePageItem
import com.example.engine.ImageToPdfEngine
import com.example.engine.ImageToPdfOptions
import com.example.engine.PageNumberPosition
import com.example.engine.PdfCompressorEngine
import com.example.engine.PdfImageFit
import com.example.engine.PdfMargin
import com.example.engine.PdfOrientation
import com.example.engine.PdfPageSize
import com.example.engine.PdfPreviewEngine
import com.example.engine.PdfToolsEngine
import com.example.engine.WordToPdfEngine
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

enum class NavTab(val title: String) {
    HOME("Home"),
    MY_PDFS("My PDFs"),
    TOOLS("Tools"),
    SETTINGS("Settings")
}

sealed class AppScreen {
    object Main : AppScreen()
    object ImageToPdf : AppScreen()
    data class CompressPdf(val initialFile: File? = null) : AppScreen()
    object WordToPdf : AppScreen()
    data class PdfViewer(val documentId: Long) : AppScreen()
    data class ToolAction(val toolType: ToolType) : AppScreen()
    object WebCompanion : AppScreen()
}

enum class ToolType(val title: String, val description: String) {
    MERGE("Merge PDFs", "Combine multiple PDF documents into one single file"),
    SPLIT("Split & Extract", "Extract specific pages or split document"),
    ROTATE("Rotate Pages", "Rotate pages clockwise by 90°, 180°, or 270°"),
    PAGE_NUMBERS("Add Page Numbers", "Stamp clean headers/footers with page numbers"),
    WATERMARK("Add Watermark", "Protect documents with diagonal text watermarks"),
    SIGNATURE("Sign Document", "Draw or apply digital signatures directly on pages")
}

data class ProcessingState(
    val isProcessing: Boolean = false,
    val progressMessage: String = "",
    val progressPercent: Int = 0,
    val errorMessage: String? = null,
    val successMessage: String? = null,
    val resultDocument: PdfDocumentEntity? = null
)

class EasyPdfViewModel(application: Application) : AndroidViewModel(application) {
    val repository = PdfRepository(application)

    // Navigation
    private val _currentTab = MutableStateFlow(NavTab.HOME)
    val currentTab: StateFlow<NavTab> = _currentTab.asStateFlow()

    private val _screenStack = MutableStateFlow<List<AppScreen>>(listOf(AppScreen.Main))
    val currentScreen: StateFlow<AppScreen> = MutableStateFlow<AppScreen>(AppScreen.Main).apply {
        viewModelScope.launch {
            _screenStack.collect { stack ->
                value = stack.lastOrNull() ?: AppScreen.Main
            }
        }
    }

    // Database Flows
    val allDocuments: StateFlow<List<PdfDocumentEntity>> = repository.allDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentDocuments: StateFlow<List<PdfDocumentEntity>> = repository.recentDocuments
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val recentlyOpened: StateFlow<List<PdfDocumentEntity>> = repository.recentlyOpened
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // Settings
    val themeMode = MutableStateFlow("SYSTEM") // LIGHT, DARK, SYSTEM
    val defaultPreset = MutableStateFlow(CompressionPreset.UNDER_2_MB)
    val defaultPageSize = MutableStateFlow(PdfPageSize.A4)
    val defaultMargin = MutableStateFlow(PdfMargin.NORMAL)
    val defaultFit = MutableStateFlow(PdfImageFit.FIT_TO_PAGE)

    // Storage stats
    private val _storageStats = MutableStateFlow<StorageStats?>(null)
    val storageStats: StateFlow<StorageStats?> = _storageStats.asStateFlow()

    // Processing State
    private val _processingState = MutableStateFlow(ProcessingState())
    val processingState: StateFlow<ProcessingState> = _processingState.asStateFlow()

    // Compression State
    private val _compressionResult = MutableStateFlow<CompressionResult?>(null)
    val compressionResult: StateFlow<CompressionResult?> = _compressionResult.asStateFlow()

    private val _compressionStep = MutableStateFlow<CompressionStepInfo?>(null)
    val compressionStep: StateFlow<CompressionStepInfo?> = _compressionStep.asStateFlow()

    // Image-to-PDF State
    val imageItems = MutableStateFlow<List<ImagePageItem>>(emptyList())
    val imagePdfFileName = MutableStateFlow("EasyPDF_${System.currentTimeMillis() % 10000}")
    val selectedPageSize = MutableStateFlow(PdfPageSize.A4)
    val selectedOrientation = MutableStateFlow(PdfOrientation.PORTRAIT)
    val selectedMargin = MutableStateFlow(PdfMargin.NORMAL)
    val selectedFit = MutableStateFlow(PdfImageFit.FIT_TO_PAGE)

    init {
        refreshStorageStats()
    }

    fun selectTab(tab: NavTab) {
        _currentTab.value = tab
        _screenStack.value = listOf(AppScreen.Main)
    }

    fun navigateTo(screen: AppScreen) {
        _screenStack.value = _screenStack.value + screen
    }

    fun navigateBack(): Boolean {
        if (_screenStack.value.size > 1) {
            _screenStack.value = _screenStack.value.dropLast(1)
            return true
        }
        return false
    }

    fun refreshStorageStats() {
        viewModelScope.launch {
            _storageStats.value = repository.getStorageStats()
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            repository.clearCache()
            refreshStorageStats()
        }
    }

    fun deleteDocument(id: Long) {
        viewModelScope.launch {
            repository.deleteDocument(id)
            refreshStorageStats()
        }
    }

    fun renameDocument(id: Long, newName: String) {
        viewModelScope.launch {
            repository.renameDocument(id, newName)
        }
    }

    fun markDocumentOpened(id: Long) {
        viewModelScope.launch {
            repository.updateLastOpened(id)
        }
    }

    // Image to PDF Actions
    fun addImages(uris: List<Uri>) {
        val newItems = uris.map { ImagePageItem(uri = it) }
        imageItems.value = imageItems.value + newItems
    }

    fun addCameraPhoto(file: File) {
        imageItems.value = imageItems.value + ImagePageItem(file = file)
    }

    fun rotateImageItem(id: String) {
        imageItems.value = imageItems.value.map {
            if (it.id == id) it.copy(rotationDegrees = (it.rotationDegrees + 90) % 360) else it
        }
    }

    fun updateImageFilter(id: String, filter: DocumentFilter) {
        imageItems.value = imageItems.value.map {
            if (it.id == id) it.copy(filter = filter) else it
        }
    }

    fun removeImageItem(id: String) {
        imageItems.value = imageItems.value.filterNot { it.id == id }
    }

    fun moveImageItem(fromIndex: Int, toIndex: Int) {
        val list = imageItems.value.toMutableList()
        if (fromIndex in list.indices && toIndex in list.indices) {
            val item = list.removeAt(fromIndex)
            list.add(toIndex, item)
            imageItems.value = list
        }
    }

    fun clearImages() {
        imageItems.value = emptyList()
    }

    fun generatePdfFromImages(onSuccess: (PdfDocumentEntity) -> Unit) {
        val items = imageItems.value
        if (items.isEmpty()) return

        _processingState.value = ProcessingState(isProcessing = true, progressMessage = "Creating PDF...")

        viewModelScope.launch {
            val options = ImageToPdfOptions(
                fileName = imagePdfFileName.value,
                pageSize = selectedPageSize.value,
                orientation = selectedOrientation.value,
                margin = selectedMargin.value,
                imageFit = selectedFit.value
            )

            val result = ImageToPdfEngine.createPdfFromImages(
                context = getApplication(),
                repository = repository,
                pages = items,
                options = options,
                onProgress = { cur, tot ->
                    _processingState.value = ProcessingState(
                        isProcessing = true,
                        progressMessage = "Adding page $cur of $tot...",
                        progressPercent = (cur * 100 / tot)
                    )
                }
            )

            result.onSuccess { doc ->
                _processingState.value = ProcessingState(
                    isProcessing = false,
                    successMessage = "PDF created successfully!",
                    resultDocument = doc
                )
                refreshStorageStats()
                onSuccess(doc)
            }.onFailure { err ->
                _processingState.value = ProcessingState(
                    isProcessing = false,
                    errorMessage = err.message ?: "Failed to generate PDF"
                )
            }
        }
    }

    // Compression Actions
    fun compressPdfFile(
        inputFile: File,
        preset: CompressionPreset = defaultPreset.value,
        onSuccess: (CompressionResult) -> Unit = {}
    ) {
        _processingState.value = ProcessingState(isProcessing = true, progressMessage = "Compressing PDF...")
        _compressionResult.value = null
        _compressionStep.value = null

        viewModelScope.launch {
            val result = PdfCompressorEngine.compressPdf(
                context = getApplication(),
                repository = repository,
                inputFile = inputFile,
                preset = preset,
                onProgress = { step ->
                    _compressionStep.value = step
                    _processingState.value = ProcessingState(
                        isProcessing = true,
                        progressMessage = step.statusMessage,
                        progressPercent = (step.attemptNumber * 100 / step.maxAttempts)
                    )
                }
            )

            result.onSuccess { res ->
                _compressionResult.value = res
                _processingState.value = ProcessingState(
                    isProcessing = false,
                    successMessage = res.message,
                    resultDocument = res.outputEntity
                )
                refreshStorageStats()
                onSuccess(res)
            }.onFailure { err ->
                _processingState.value = ProcessingState(
                    isProcessing = false,
                    errorMessage = err.message ?: "Compression failed"
                )
            }
        }
    }

    // Word to PDF Actions
    fun convertWordFile(
        inputFile: File,
        customName: String? = null,
        onSuccess: (PdfDocumentEntity) -> Unit = {}
    ) {
        _processingState.value = ProcessingState(isProcessing = true, progressMessage = "Converting Word document...")

        viewModelScope.launch {
            val result = WordToPdfEngine.convertWordToPdf(
                context = getApplication(),
                repository = repository,
                inputFile = inputFile,
                customOutputName = customName,
                onProgress = { pct ->
                    _processingState.value = ProcessingState(
                        isProcessing = true,
                        progressMessage = "Formatting document into PDF pages ($pct%)...",
                        progressPercent = pct
                    )
                }
            )

            result.onSuccess { doc ->
                _processingState.value = ProcessingState(
                    isProcessing = false,
                    successMessage = "Word converted to PDF successfully!",
                    resultDocument = doc
                )
                refreshStorageStats()
                onSuccess(doc)
            }.onFailure { err ->
                _processingState.value = ProcessingState(
                    isProcessing = false,
                    errorMessage = err.message ?: "Conversion failed"
                )
            }
        }
    }

    // Reset processing state
    fun resetProcessingState() {
        _processingState.value = ProcessingState()
    }
}
