package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.PdfDocumentEntity
import com.example.engine.CompressionPreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExampleRobolectricTest {

  @Test
  fun `read string from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("EasyPDF", appName)
  }

  @Test
  fun `test file size formatting`() {
    assertEquals("500 B", PdfDocumentEntity.formatFileSize(500L))
    assertEquals("1.5 KB", PdfDocumentEntity.formatFileSize(1536L))
    assertEquals("2.00 MB", PdfDocumentEntity.formatFileSize(2 * 1024 * 1024L))
  }

  @Test
  fun `test compression reduction percentage calculation`() {
    val doc = PdfDocumentEntity(
      id = 1,
      fileName = "sample_compressed.pdf",
      filePath = "/tmp/sample.pdf",
      fileSizeBytes = 1_500_000L,
      pageCount = 4,
      category = "COMPRESSED",
      source = "COMPRESS",
      originalSizeBytes = 5_000_000L
    )

    // (5,000,000 - 1,500,000) / 5,000,000 = 70%
    assertEquals(70, doc.compressionReductionPercent)
  }

  @Test
  fun `test compression presets have valid targets`() {
    assertTrue(CompressionPreset.UNDER_2_MB.targetBytes == 2_000_000L)
    assertTrue(CompressionPreset.UNDER_1_MB.targetBytes == 1_000_000L)
    assertTrue(CompressionPreset.UNDER_500_KB.targetBytes == 500_000L)
    assertTrue(CompressionPreset.UNDER_500_KB.targetBytes < CompressionPreset.UNDER_1_MB.targetBytes)
  }
}
