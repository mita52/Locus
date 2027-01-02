package com.example

import com.example.data.ArchiveFormat
import com.example.data.ArchiveKind
import com.example.data.MultiArchiveSupport
import com.example.data.StorageItem
import com.example.data.ZipArchiveHelper
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import kotlin.io.path.createTempDirectory
import org.apache.commons.compress.archivers.tar.TarArchiveEntry
import org.apache.commons.compress.archivers.tar.TarArchiveOutputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorOutputStream
import org.apache.commons.compress.compressors.gzip.GzipCompressorOutputStream
import org.apache.commons.compress.compressors.xz.XZCompressorOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class MultiArchiveTest {

  private lateinit var tempDir: File

  @Before
  fun setUp() {
    tempDir = createTempDirectory("locus_multi_archive_test_").toFile()
  }

  @After
  fun tearDown() {
    tempDir.deleteRecursively()
  }

  @Test
  fun detectArchiveKindAndStripExtension() {
    assertEquals(ArchiveKind.ZIP, ZipArchiveHelper.detectArchiveKind("a.zip"))
    assertEquals(ArchiveKind.ZIP, ZipArchiveHelper.detectArchiveKind("comic.cbz"))
    assertEquals(ArchiveKind.TAR, ZipArchiveHelper.detectArchiveKind("files.tar"))
    assertEquals(ArchiveKind.TAR_GZ, ZipArchiveHelper.detectArchiveKind("backup.tar.gz"))
    assertEquals(ArchiveKind.TAR_GZ, ZipArchiveHelper.detectArchiveKind("backup.tgz"))
    assertEquals(ArchiveKind.TAR_XZ, ZipArchiveHelper.detectArchiveKind("backup.tar.xz"))
    assertEquals(ArchiveKind.TAR_XZ, ZipArchiveHelper.detectArchiveKind("backup.txz"))
    assertEquals(ArchiveKind.TAR_BZ2, ZipArchiveHelper.detectArchiveKind("backup.tar.bz2"))
    assertEquals(ArchiveKind.TAR_BZ2, ZipArchiveHelper.detectArchiveKind("backup.tbz2"))
    assertEquals(ArchiveKind.GZ, ZipArchiveHelper.detectArchiveKind("notes.txt.gz"))
    assertEquals(ArchiveKind.XZ, ZipArchiveHelper.detectArchiveKind("notes.txt.xz"))
    assertEquals(ArchiveKind.BZ2, ZipArchiveHelper.detectArchiveKind("notes.txt.bz2"))

    // RAR and 7z intentionally excluded
    assertNull(ZipArchiveHelper.detectArchiveKind("archive.rar"))
    assertNull(ZipArchiveHelper.detectArchiveKind("archive.7z"))

    assertEquals("backup", ZipArchiveHelper.stripArchiveExtension("backup.tar.gz"))
    assertEquals("backup", ZipArchiveHelper.stripArchiveExtension("backup.tar.xz"))
    assertEquals("backup", ZipArchiveHelper.stripArchiveExtension("backup.tar.bz2"))
    assertEquals("backup", ZipArchiveHelper.stripArchiveExtension("backup.tgz"))
    assertEquals("notes.txt", ZipArchiveHelper.stripArchiveExtension("notes.txt.gz"))
    assertEquals("files", ZipArchiveHelper.stripArchiveExtension("files.tar"))
  }

  @Test
  fun tarAndTarGzRoundTripWithNestedUtf8Entries() {
    val srcDir = File(tempDir, "書類").apply { mkdirs() }
    val nestedFile = File(srcDir, "メモ.txt").apply {
      writeText("こんにちは、Locus!", StandardCharsets.UTF_8)
    }
    val topFile = File(tempDir, "hello.txt").apply {
      writeText("world", StandardCharsets.UTF_8)
    }

    val dirItem = StorageItem(
      path = srcDir.absolutePath,
      parentPath = tempDir.absolutePath,
      displayName = srcDir.name,
      isDirectory = true,
      mimeType = "inode/directory",
      extension = null,
      sizeBytes = 0L,
      lastModifiedMillis = srcDir.lastModified(),
    )
    val topItem = StorageItem(
      path = topFile.absolutePath,
      parentPath = tempDir.absolutePath,
      displayName = topFile.name,
      isDirectory = false,
      mimeType = "text/plain",
      extension = "txt",
      sizeBytes = topFile.length(),
      lastModifiedMillis = topFile.lastModified(),
    )
    val nestedItem = StorageItem(
      path = nestedFile.absolutePath,
      parentPath = srcDir.absolutePath,
      displayName = nestedFile.name,
      isDirectory = false,
      mimeType = "text/plain",
      extension = "txt",
      sizeBytes = nestedFile.length(),
      lastModifiedMillis = nestedFile.lastModified(),
    )

    for (format in listOf(ArchiveFormat.TAR, ArchiveFormat.TAR_GZ)) {
      val archiveFile = File(tempDir, "out_${format.name}.${format.extension}")
      ZipArchiveHelper.createLocalArchive(
        items = listOf(dirItem, topItem),
        destFile = archiveFile,
        format = format,
        listChildren = { parent -> if (parent.path == srcDir.absolutePath) listOf(nestedItem) else emptyList() },
        openInputStream = { item -> FileInputStream(File(item.path)) },
      )
      assertTrue(archiveFile.exists() && archiveFile.length() > 0L)

      val index = ZipArchiveHelper.loadLocalIndex(archiveFile)
      assertEquals(2, index.totalFileCount)
      assertEquals(1, index.totalFolderCount)

      val preview = ZipArchiveHelper.readLocalEntryBytes(archiveFile, "書類/メモ.txt", "UTF-8", 4096)
      assertNotNull(preview)
      assertEquals("こんにちは、Locus!", String(preview!!.first, StandardCharsets.UTF_8))

      val outDir = File(tempDir, "extract_${format.name}")
      val kind = ZipArchiveHelper.detectArchiveKind(archiveFile.name)!!
      val count = MultiArchiveSupport.extractLocalFile(archiveFile, outDir, kind)
      assertEquals(2, count)
      assertEquals("こんにちは、Locus!", File(outDir, "書類/メモ.txt").readText(StandardCharsets.UTF_8))
      assertEquals("world", File(outDir, "hello.txt").readText(StandardCharsets.UTF_8))
    }
  }

  @Test
  fun singleFileGzBz2XzRoundTripAndTarXzTarBz2Extract() {
    val payload = "Single stream compression check 日本語 12345"
    val specs = listOf(
      Triple("note.txt.gz", ArchiveKind.GZ) { out: java.io.OutputStream -> GzipCompressorOutputStream(out) },
      Triple("note.txt.bz2", ArchiveKind.BZ2) { out: java.io.OutputStream -> BZip2CompressorOutputStream(out) },
      Triple("note.txt.xz", ArchiveKind.XZ) { out: java.io.OutputStream -> XZCompressorOutputStream(out) },
    )
    for ((fileName, kind, wrapper) in specs) {
      val file = File(tempDir, fileName)
      wrapper(FileOutputStream(file)).use { out ->
        out.write(payload.toByteArray(StandardCharsets.UTF_8))
      }
      val idx = ZipArchiveHelper.loadLocalIndex(file)
      assertEquals(1, idx.totalFileCount)
      assertEquals("note.txt", idx.allEntries.first().name)

      val outDir = File(tempDir, "out_${kind.name}")
      val count = MultiArchiveSupport.extractLocalFile(file, outDir, kind)
      assertEquals(1, count)
      assertEquals(payload, File(outDir, "note.txt").readText(StandardCharsets.UTF_8))
    }

    // TAR.XZ and TAR.BZ2
    val tarSpecs = listOf(
      Triple("pack.tar.xz", ArchiveKind.TAR_XZ) { out: java.io.OutputStream -> XZCompressorOutputStream(out) },
      Triple("pack.tar.bz2", ArchiveKind.TAR_BZ2) { out: java.io.OutputStream -> BZip2CompressorOutputStream(out) },
    )
    for ((fileName, kind, wrapper) in tarSpecs) {
      val file = File(tempDir, fileName)
      TarArchiveOutputStream(wrapper(FileOutputStream(file)), "UTF-8").use { tos ->
        val data = "inside $fileName".toByteArray(StandardCharsets.UTF_8)
        val entry = TarArchiveEntry("dir/item.txt").apply { size = data.size.toLong() }
        tos.putArchiveEntry(entry)
        tos.write(data)
        tos.closeArchiveEntry()
        tos.finish()
      }
      val idx = ZipArchiveHelper.loadLocalIndex(file)
      assertEquals(1, idx.totalFileCount)
      val outDir = File(tempDir, "tar_out_${kind.name}")
      assertEquals(1, MultiArchiveSupport.extractLocalFile(file, outDir, kind))
      assertEquals("inside $fileName", File(outDir, "dir/item.txt").readText(StandardCharsets.UTF_8))
    }
  }

  @Test
  fun tarRejectsPathTraversalAndAbsolutePaths() {
    val evilEntries = listOf("../escape.txt", "/etc/passwd")
    for ((idx, badName) in evilEntries.withIndex()) {
      val tarFile = File(tempDir, "evil_$idx.tar")
      TarArchiveOutputStream(FileOutputStream(tarFile), "UTF-8").use { tos ->
        val data = "evil".toByteArray(StandardCharsets.UTF_8)
        val entry = TarArchiveEntry(badName, /* preserveAbsolutePath = */ true).apply { size = data.size.toLong() }
        tos.putArchiveEntry(entry)
        tos.write(data)
        tos.closeArchiveEntry()
        tos.finish()
      }
      try {
        MultiArchiveSupport.extractLocalFile(tarFile, File(tempDir, "evil_out_$idx"), ArchiveKind.TAR)
        fail("Expected SecurityException for $badName")
      } catch (_: SecurityException) {
        // Expected
      }
    }
  }
}
