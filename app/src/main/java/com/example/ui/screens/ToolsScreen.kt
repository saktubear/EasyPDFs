package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.CallMerge
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FormatPaint
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Straighten
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.AppScreen
import com.example.ui.EasyPdfViewModel
import com.example.ui.ToolType
import com.example.ui.theme.PdfRed
import com.example.ui.theme.SuccessGreen
import com.example.ui.theme.WordBlue

data class ToolItemData(
    val title: String,
    val description: String,
    val icon: ImageVector,
    val iconTint: Color,
    val bgTint: Color,
    val onClick: () -> Unit
)

@Composable
fun ToolsScreen(
    viewModel: EasyPdfViewModel,
    modifier: Modifier = Modifier
) {
    val toolItems = listOf(
        ToolItemData(
            title = "Compress PDF",
            description = "Iteratively shrink file size under 2 MB with smart stream optimization",
            icon = Icons.Default.Compress,
            iconTint = SuccessGreen,
            bgTint = Color(0xFFE8F5E9),
            onClick = { viewModel.navigateTo(AppScreen.CompressPdf()) }
        ),
        ToolItemData(
            title = "Images to PDF",
            description = "Convert JPG, PNG photos with cropping, rotation & margin control",
            icon = Icons.Default.Image,
            iconTint = Color(0xFF7B1FA2),
            bgTint = Color(0xFFF3E5F5),
            onClick = { viewModel.navigateTo(AppScreen.ImageToPdf) }
        ),
        ToolItemData(
            title = "Word to PDF",
            description = "Convert DOC and DOCX Word documents into standard PDF pages",
            icon = Icons.Default.Description,
            iconTint = WordBlue,
            bgTint = Color(0xFFE3F2FD),
            onClick = { viewModel.navigateTo(AppScreen.WordToPdf) }
        ),
        ToolItemData(
            title = "Merge PDFs",
            description = "Combine two or more separate PDF documents into a single file",
            icon = Icons.Default.CallMerge,
            iconTint = Color(0xFFE65100),
            bgTint = Color(0xFFFFF3E0),
            onClick = { viewModel.navigateTo(AppScreen.ToolAction(ToolType.MERGE)) }
        ),
        ToolItemData(
            title = "Split & Extract Pages",
            description = "Extract individual pages or remove unwanted pages from a document",
            icon = Icons.Default.Straighten,
            iconTint = Color(0xFF00897B),
            bgTint = Color(0xFFE0F2F1),
            onClick = { viewModel.navigateTo(AppScreen.ToolAction(ToolType.SPLIT)) }
        ),
        ToolItemData(
            title = "Rotate Pages",
            description = "Fix upside-down or sideways pages by rotating 90°, 180° or 270°",
            icon = Icons.Default.RotateRight,
            iconTint = Color(0xFF1976D2),
            bgTint = Color(0xFFE3F2FD),
            onClick = { viewModel.navigateTo(AppScreen.ToolAction(ToolType.ROTATE)) }
        ),
        ToolItemData(
            title = "Add Page Numbers",
            description = "Stamp clean sequential page numbering on headers or footers",
            icon = Icons.Default.FormatPaint,
            iconTint = Color(0xFF5D4037),
            bgTint = Color(0xFFEFEBE9),
            onClick = { viewModel.navigateTo(AppScreen.ToolAction(ToolType.PAGE_NUMBERS)) }
        ),
        ToolItemData(
            title = "Add Watermark",
            description = "Overlay diagonal text watermarks (e.g. Confidential or Draft)",
            icon = Icons.Default.Security,
            iconTint = PdfRed,
            bgTint = Color(0xFFFFEBEE),
            onClick = { viewModel.navigateTo(AppScreen.ToolAction(ToolType.WATERMARK)) }
        ),
        ToolItemData(
            title = "Digital Signature",
            description = "Draw handwritten signature on canvas and stamp directly onto pages",
            icon = Icons.Default.Draw,
            iconTint = Color(0xFF0288D1),
            bgTint = Color(0xFFE1F5FE),
            onClick = { viewModel.navigateTo(AppScreen.ToolAction(ToolType.SIGNATURE)) }
        )
    )

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("tools_screen"),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text(
                text = "All PDF Tools",
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Fast, secure, 100% on-device document utilities.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(8.dp))
        }

        items(toolItems) { tool ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = tool.onClick),
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surface
                ),
                elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(46.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(tool.bgTint),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tool.icon,
                            contentDescription = null,
                            tint = tool.iconTint,
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(16.dp))

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tool.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = tool.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
    }
}
