package com.example

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.example.data.model.PdfDocumentEntity
import com.example.ui.AppScreen
import com.example.ui.EasyPdfViewModel
import com.example.ui.NavTab
import com.example.ui.components.ProcessingDialog
import com.example.ui.screens.CompressPdfScreen
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.ImageToPdfScreen
import com.example.ui.screens.MyPdfsScreen
import com.example.ui.screens.PdfViewerScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.ToolActionScreen
import com.example.ui.screens.ToolsScreen
import com.example.ui.theme.EasyPdfTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

class MainActivity : ComponentActivity() {
    private val viewModel: EasyPdfViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        setContent {
            val themeMode by viewModel.themeMode.collectAsState()
            val isDark = when (themeMode) {
                "DARK" -> true
                "LIGHT" -> false
                else -> androidx.compose.foundation.isSystemInDarkTheme()
            }

            EasyPdfTheme(darkTheme = isDark) {
                EasyPdfApp(
                    viewModel = viewModel,
                    onShareDocument = { doc -> sharePdfFile(this, doc) },
                    onOpenWithSystem = { doc -> openPdfWithSystem(this, doc) }
                )
            }
        }
    }

    private fun sharePdfFile(context: Context, doc: PdfDocumentEntity) {
        val file = File(doc.filePath)
        if (!file.exists()) {
            Toast.makeText(context, "File does not exist on disk", Toast.LENGTH_SHORT).show()
            return
        }

        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )

            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                type = "application/pdf"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, doc.fileName)
                clipData = android.content.ClipData.newRawUri("PDF File", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }

            context.startActivity(Intent.createChooser(shareIntent, "Share ${doc.fileName}"))
        } catch (e: Exception) {
            Toast.makeText(context, "Unable to share PDF: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun openPdfWithSystem(context: Context, doc: PdfDocumentEntity) {
        val file = File(doc.filePath)
        if (!file.exists()) return

        try {
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/pdf")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(viewIntent, "Open with"))
        } catch (e: Exception) {
            Toast.makeText(context, "No PDF viewer app installed", Toast.LENGTH_SHORT).show()
        }
    }
}

@Composable
fun EasyPdfApp(
    viewModel: EasyPdfViewModel,
    onShareDocument: (PdfDocumentEntity) -> Unit,
    onOpenWithSystem: (PdfDocumentEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val currentTab by viewModel.currentTab.collectAsState()
    val currentScreen by viewModel.currentScreen.collectAsState()
    val processingState by viewModel.processingState.collectAsState()

    var cameraPhotoFile by remember { mutableStateOf<File?>(null) }
    var documentToExport by remember { mutableStateOf<PdfDocumentEntity?>(null) }

    // Camera Launcher
    val takePictureLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture()
    ) { success ->
        if (success && cameraPhotoFile != null && cameraPhotoFile!!.exists()) {
            viewModel.addCameraPhoto(cameraPhotoFile!!)
            viewModel.navigateTo(AppScreen.ImageToPdf)
        }
    }

    // Export to SAF Download/Storage
    val exportPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/pdf")
    ) { destinationUri: Uri? ->
        val doc = documentToExport
        if (destinationUri != null && doc != null) {
            scope.launch {
                withContext(Dispatchers.IO) {
                    try {
                        val sourceFile = File(doc.filePath)
                        context.contentResolver.openOutputStream(destinationUri)?.use { out ->
                            FileInputStream(sourceFile).use { input ->
                                input.copyTo(out)
                            }
                        }
                    } catch (e: Exception) {
                        // ignore
                    }
                }
                Toast.makeText(context, "Saved to device storage", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun launchCameraScan() {
        try {
            val tempDir = File(context.cacheDir, "temp_processing").apply { mkdirs() }
            val photoFile = File(tempDir, "scan_${System.currentTimeMillis()}.jpg")
            cameraPhotoFile = photoFile
            val photoUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                photoFile
            )
            takePictureLauncher.launch(photoUri)
        } catch (e: Exception) {
            Toast.makeText(context, "Unable to start camera: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    // Intercept hardware Back button when in sub-screens
    BackHandler(enabled = currentScreen !is AppScreen.Main) {
        viewModel.navigateBack()
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val isWideScreen = maxWidth > 600.dp

        Scaffold(
            bottomBar = {
                if (!isWideScreen && currentScreen is AppScreen.Main) {
                    NavigationBar(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .testTag("bottom_nav_bar")
                    ) {
                        NavigationBarItem(
                            selected = currentTab == NavTab.HOME,
                            onClick = { viewModel.selectTab(NavTab.HOME) },
                            icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                            label = { Text("Home") },
                            modifier = Modifier.testTag("nav_home")
                        )
                        NavigationBarItem(
                            selected = currentTab == NavTab.MY_PDFS,
                            onClick = { viewModel.selectTab(NavTab.MY_PDFS) },
                            icon = { Icon(Icons.Default.Description, contentDescription = "My PDFs") },
                            label = { Text("My PDFs") },
                            modifier = Modifier.testTag("nav_my_pdfs")
                        )
                        NavigationBarItem(
                            selected = currentTab == NavTab.TOOLS,
                            onClick = { viewModel.selectTab(NavTab.TOOLS) },
                            icon = { Icon(Icons.Default.GridView, contentDescription = "Tools") },
                            label = { Text("Tools") },
                            modifier = Modifier.testTag("nav_tools")
                        )
                        NavigationBarItem(
                            selected = currentTab == NavTab.SETTINGS,
                            onClick = { viewModel.selectTab(NavTab.SETTINGS) },
                            icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                            label = { Text("Settings") },
                            modifier = Modifier.testTag("nav_settings")
                        )
                    }
                }
            }
        ) { paddingValues ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(paddingValues)
            ) {
                // Adaptive Navigation Rail for Tablets / Wide Screens (Section 1 requirement)
                if (isWideScreen && currentScreen is AppScreen.Main) {
                    NavigationRail(
                        modifier = Modifier
                            .fillMaxHeight()
                            .width(88.dp)
                            .testTag("sidebar_navigation_rail")
                    ) {
                        NavigationRailItem(
                            selected = currentTab == NavTab.HOME,
                            onClick = { viewModel.selectTab(NavTab.HOME) },
                            icon = { Icon(Icons.Default.Home, contentDescription = "Home") },
                            label = { Text("Home") }
                        )
                        NavigationRailItem(
                            selected = currentTab == NavTab.MY_PDFS,
                            onClick = { viewModel.selectTab(NavTab.MY_PDFS) },
                            icon = { Icon(Icons.Default.Description, contentDescription = "My PDFs") },
                            label = { Text("My PDFs") }
                        )
                        NavigationRailItem(
                            selected = currentTab == NavTab.TOOLS,
                            onClick = { viewModel.selectTab(NavTab.TOOLS) },
                            icon = { Icon(Icons.Default.GridView, contentDescription = "Tools") },
                            label = { Text("Tools") }
                        )
                        NavigationRailItem(
                            selected = currentTab == NavTab.SETTINGS,
                            onClick = { viewModel.selectTab(NavTab.SETTINGS) },
                            icon = { Icon(Icons.Default.Settings, contentDescription = "Settings") },
                            label = { Text("Settings") }
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                ) {
                    when (val screen = currentScreen) {
                        is AppScreen.Main -> {
                            when (currentTab) {
                                NavTab.HOME -> HomeScreen(
                                    viewModel = viewModel,
                                    onOpenDocument = { id -> viewModel.navigateTo(AppScreen.PdfViewer(id)) },
                                    onShareDocument = onShareDocument,
                                    onRenameDocument = { doc -> /* Handled in MyPdfs or quick dialog */ },
                                    onDeleteDocument = { id -> viewModel.deleteDocument(id) },
                                    onLaunchCamera = { launchCameraScan() }
                                )
                                NavTab.MY_PDFS -> MyPdfsScreen(
                                    viewModel = viewModel,
                                    onOpenDocument = { id -> viewModel.navigateTo(AppScreen.PdfViewer(id)) },
                                    onShareDocument = onShareDocument,
                                    onDeleteDocument = { id -> viewModel.deleteDocument(id) }
                                )
                                NavTab.TOOLS -> ToolsScreen(
                                    viewModel = viewModel
                                )
                                NavTab.SETTINGS -> SettingsScreen(
                                    viewModel = viewModel
                                )
                            }
                        }

                        is AppScreen.ImageToPdf -> {
                            ImageToPdfScreen(
                                viewModel = viewModel,
                                onBack = { viewModel.navigateBack() },
                                onSuccess = { id ->
                                    viewModel.navigateBack()
                                    viewModel.navigateTo(AppScreen.PdfViewer(id))
                                },
                                onLaunchCamera = { launchCameraScan() }
                            )
                        }

                        is AppScreen.CompressPdf -> {
                            CompressPdfScreen(
                                viewModel = viewModel,
                                initialFile = screen.initialFile,
                                onBack = { viewModel.navigateBack() },
                                onViewPdf = { id ->
                                    viewModel.navigateBack()
                                    viewModel.navigateTo(AppScreen.PdfViewer(id))
                                },
                                onSharePdf = onShareDocument,
                                onExportPdf = { doc ->
                                    documentToExport = doc
                                    exportPdfLauncher.launch(doc.fileName)
                                }
                            )
                        }

                        is AppScreen.WordToPdf -> {
                            com.example.ui.screens.WordToPdfScreen(
                                viewModel = viewModel,
                                onBack = { viewModel.navigateBack() },
                                onViewPdf = { id ->
                                    viewModel.navigateBack()
                                    viewModel.navigateTo(AppScreen.PdfViewer(id))
                                },
                                onSharePdf = onShareDocument
                            )
                        }

                        is AppScreen.PdfViewer -> {
                            PdfViewerScreen(
                                documentId = screen.documentId,
                                viewModel = viewModel,
                                onBack = { viewModel.navigateBack() },
                                onShare = onShareDocument
                            )
                        }

                        is AppScreen.ToolAction -> {
                            ToolActionScreen(
                                toolType = screen.toolType,
                                viewModel = viewModel,
                                onBack = { viewModel.navigateBack() },
                                onViewPdf = { id ->
                                    viewModel.navigateBack()
                                    viewModel.navigateTo(AppScreen.PdfViewer(id))
                                },
                                onSharePdf = onShareDocument
                            )
                        }

                        is AppScreen.WebCompanion -> {
                            com.example.ui.screens.WebCompanionScreen(
                                onBack = { viewModel.navigateBack() }
                            )
                        }
                    }
                }
            }
        }
    }

    // Global processing modal dialog
    ProcessingDialog(
        state = processingState,
        onDismiss = { viewModel.resetProcessingState() }
    )
}
