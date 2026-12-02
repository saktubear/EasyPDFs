package com.example.ui.screens

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.PdfDocumentEntity
import com.example.engine.PageNumberPosition
import com.example.engine.PdfPreviewEngine
import com.example.engine.PdfToolsEngine
import com.example.ui.EasyPdfViewModel
import com.example.ui.ToolType
import com.example.ui.components.SignaturePadDialog
import com.example.ui.theme.PdfRed
import com.example.ui.theme.SuccessGreen
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ToolActionScreen(
    toolType: ToolType,
    viewModel: EasyPdfViewModel,
    onBack: () -> Unit,
    onViewPdf: (Long) -> Unit,
    onSharePdf: (PdfDocumentEntity) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFile by remember { mutableStateOf<File?>(null) }
    val mergeFiles = remember { mutableStateListOf<File>() }
    var outputName by remember { mutableStateOf("EasyPDF_${toolType.name.lowercase()}_${System.currentTimeMillis() % 1000}") }
    var isProcessing by remember { mutableStateOf(false) }
    var resultDoc by remember { mutableStateOf<PdfDocumentEntity?>(null) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    // Tool-specific options
    var rotationAngle by remember { mutableStateOf(90) }
    var pageNumberPos by remember { mutableStateOf(PageNumberPosition.BOTTOM_CENTER) }
    var watermarkText by remember { mutableStateOf("CONFIDENTIAL") }
    var watermarkOpacity by remember { mutableStateOf(45f) }
    var signatureBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showSignaturePad by remember { mutableStateOf(false) }
    var splitPageInput by remember { mutableStateOf("1") }

    // File pickers
    val singlePdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val temp = PdfPreviewEngine.copyUriToTempFile(context, uri, "tool_src_")
                if (temp != null) selectedFile = temp
            }
        }
    }

    val mergePdfPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        scope.launch {
            for (uri in uris) {
                val temp = PdfPreviewEngine.copyUriToTempFile(context, uri, "merge_src_")
                if (temp != null) mergeFiles.add(temp)
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(toolType.title) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .testTag("tool_action_screen"),
            contentPadding = PaddingValues(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Header card
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = toolType.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = toolType.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Input File Selection
            if (toolType == ToolType.MERGE) {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "PDF Files to Merge (${mergeFiles.size})",
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                                )
                                OutlinedButton(
                                    onClick = { mergePdfPicker.launch(arrayOf("application/pdf")) },
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Add PDFs")
                                }
                            }
                            if (mergeFiles.isEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    text = "Select 2 or more PDF documents to merge into one.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                itemsIndexed(mergeFiles) { idx, file ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Description, contentDescription = null, tint = PdfRed)
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "${idx + 1}. ${file.name}", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text(text = PdfDocumentEntity.formatFileSize(file.length()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { mergeFiles.removeAt(idx) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            } else {
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = "Source PDF",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold)
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            if (selectedFile != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.Description, contentDescription = null, tint = PdfRed)
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(text = selectedFile!!.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                        Text(text = PdfDocumentEntity.formatFileSize(selectedFile!!.length()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                    OutlinedButton(onClick = { singlePdfPicker.launch(arrayOf("application/pdf")) }) {
                                        Text("Change")
                                    }
                                }
                            } else {
                                Button(
                                    onClick = { singlePdfPicker.launch(arrayOf("application/pdf")) },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Select PDF from Device")
                                }
                            }
                        }
                    }
                }
            }

            // Tool-Specific Parameter Controls
            when (toolType) {
                ToolType.ROTATE -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Rotation Angle", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(90, 180, 270).forEach { angle ->
                                        FilterChip(
                                            selected = rotationAngle == angle,
                                            onClick = { rotationAngle = angle },
                                            label = { Text("$angle° Clockwise") }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                ToolType.PAGE_NUMBERS -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Page Number Position", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PageNumberPosition.values().forEach { pos ->
                                        FilterChip(
                                            selected = pageNumberPos == pos,
                                            onClick = { pageNumberPos = pos },
                                            label = { Text(pos.displayName) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
                ToolType.WATERMARK -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Watermark Text", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = watermarkText,
                                    onValueChange = { watermarkText = it },
                                    label = { Text("Text (e.g. CONFIDENTIAL)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Opacity: ${watermarkOpacity.toInt()}", style = MaterialTheme.typography.labelMedium)
                                Slider(
                                    value = watermarkOpacity,
                                    onValueChange = { watermarkOpacity = it },
                                    valueRange = 20f..150f
                                )
                            }
                        }
                    }
                }
                ToolType.SIGNATURE -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Digital Signature", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Spacer(modifier = Modifier.height(10.dp))
                                if (signatureBitmap != null) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(120.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(androidx.compose.ui.graphics.Color.White)
                                            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Image(
                                            bitmap = signatureBitmap!!.asImageBitmap(),
                                            contentDescription = "Signature Preview",
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    OutlinedButton(onClick = { showSignaturePad = true }) {
                                        Text("Re-draw Signature")
                                    }
                                } else {
                                    Button(
                                        onClick = { showSignaturePad = true },
                                        shape = RoundedCornerShape(12.dp)
                                    ) {
                                        Icon(Icons.Default.Draw, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Draw Signature")
                                    }
                                }
                            }
                        }
                    }
                }
                ToolType.SPLIT -> {
                    item {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text("Extract Pages", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                                Spacer(modifier = Modifier.height(8.dp))
                                OutlinedTextField(
                                    value = splitPageInput,
                                    onValueChange = { splitPageInput = it },
                                    label = { Text("Page numbers (e.g. 1, 2, 3)") },
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp)
                                )
                            }
                        }
                    }
                }
                else -> {}
            }

            // Output Filename
            item {
                OutlinedTextField(
                    value = outputName,
                    onValueChange = { outputName = it },
                    label = { Text("Output PDF Filename") },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp)
                )
            }

            // Execute Button
            item {
                val canExecute = when (toolType) {
                    ToolType.MERGE -> mergeFiles.size >= 2
                    ToolType.SIGNATURE -> selectedFile != null && signatureBitmap != null
                    else -> selectedFile != null
                }

                Button(
                    onClick = {
                        isProcessing = true
                        errorMessage = null
                        scope.launch {
                            try {
                                val result = when (toolType) {
                                    ToolType.MERGE -> PdfToolsEngine.mergePdfs(context, viewModel.repository, mergeFiles, outputName)
                                    ToolType.ROTATE -> PdfToolsEngine.rotatePages(context, viewModel.repository, selectedFile!!, rotationAngle, outputName)
                                    ToolType.PAGE_NUMBERS -> PdfToolsEngine.addPageNumbers(context, viewModel.repository, selectedFile!!, pageNumberPos, "Page %d of %d", outputName)
                                    ToolType.WATERMARK -> PdfToolsEngine.addWatermark(context, viewModel.repository, selectedFile!!, watermarkText, watermarkOpacity.toInt(), outputName)
                                    ToolType.SIGNATURE -> PdfToolsEngine.addSignature(context, viewModel.repository, selectedFile!!, signatureBitmap!!, 0, outputName)
                                    ToolType.SPLIT -> {
                                        val indices = splitPageInput.split(",").mapNotNull { it.trim().toIntOrNull()?.minus(1) }.filter { it >= 0 }
                                        PdfToolsEngine.splitOrExtractPages(context, viewModel.repository, selectedFile!!, indices.ifEmpty { listOf(0) }, outputName)
                                    }
                                }
                                result.onSuccess { doc ->
                                    resultDoc = doc
                                    viewModel.refreshStorageStats()
                                }.onFailure { e ->
                                    errorMessage = e.message ?: "Operation failed"
                                }
                            } catch (e: Exception) {
                                errorMessage = e.message ?: "Error processing document"
                            } finally {
                                isProcessing = false
                            }
                        }
                    },
                    enabled = canExecute && !isProcessing,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("execute_tool_btn"),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    if (isProcessing) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), color = androidx.compose.ui.graphics.Color.White)
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Applying Tool...")
                    } else {
                        Icon(Icons.Default.PictureAsPdf, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Execute ${toolType.title}", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                    }
                }
            }

            // Results Card
            if (resultDoc != null) {
                val doc = resultDoc!!
                item {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.CheckCircle, contentDescription = null, tint = SuccessGreen, modifier = Modifier.size(28.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Success! Output Ready", style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold))
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(text = doc.fileName, style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold))
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(text = "${doc.pageCount} pages • ${doc.formattedSize}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(modifier = Modifier.height(16.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(onClick = { onViewPdf(doc.id) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                    Icon(Icons.Default.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("View PDF")
                                }
                                OutlinedButton(onClick = { onSharePdf(doc) }, modifier = Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                                    Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Share")
                                }
                            }
                        }
                    }
                }
            }

            if (errorMessage != null) {
                item {
                    Text(text = errorMessage!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
    }

    if (showSignaturePad) {
        SignaturePadDialog(
            onDismiss = { showSignaturePad = false },
            onSignatureConfirmed = { bmp ->
                signatureBitmap = bmp
                showSignaturePad = false
            }
        )
    }
}
