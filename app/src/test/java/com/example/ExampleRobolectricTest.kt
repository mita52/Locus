package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.FileCategory
import com.example.data.FileFormatUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

  @Test
  fun `read app name from context`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val appName = context.getString(R.string.app_name)
    assertEquals("Locus", appName)
  }

  @Test
  fun `extract extension handles files folders and dotfiles`() {
    assertEquals("pdf", FileFormatUtils.extractExtension("Report.PDF", isDirectory = false))
    assertNull(FileFormatUtils.extractExtension("Documents", isDirectory = true))
    assertNull(FileFormatUtils.extractExtension(".gitignore", isDirectory = false))
    assertNull(FileFormatUtils.extractExtension("README", isDirectory = false))
  }

  @Test
  fun `generate unique filename appends incremental suffix`() {
    val existing = setOf("notes.txt", "notes (1).txt", "archive")
    assertEquals("notes (2).txt", FileFormatUtils.generateUniqueFileName("notes.txt", existing))
    assertEquals("archive (1)", FileFormatUtils.generateUniqueFileName("archive", existing))
    assertEquals("fresh.md", FileFormatUtils.generateUniqueFileName("fresh.md", existing))
  }

  @Test
  fun `format file size and categorize`() {
    assertEquals("—", FileFormatUtils.formatFileSize(null))
    assertEquals("512 B", FileFormatUtils.formatFileSize(512))
    assertEquals("1.5 KB", FileFormatUtils.formatFileSize(1536))
    assertEquals(FileCategory.IMAGE, FileFormatUtils.categorizeFile(false, "png", "image/png"))
    assertEquals(FileCategory.FOLDER, FileFormatUtils.categorizeFile(true, null, ""))
  }
}
