package com.example

import com.example.data.ArchiveFormat
import com.example.data.StorageItem
import com.example.data.WrongZipPasswordException
import com.example.data.ZipArchiveHelper
import com.example.data.ZipEncryptionMode
import com.example.data.ZipPasswordRequiredException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import net.lingala.zip4j.io.outputstream.ZipOutputStream as Zip4jOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class PasswordZipTest {

  private lateinit var tempDir: File

  @Before
  fun setUp() {
    tempDir = Files.createTempDirectory("locus_pw_zip_test_").toFile()
  }

  @After
  fun tearDown() {
    tempDir.deleteRecursively()
  }

  private fun toStorageItem(file: File): StorageItem =
    StorageItem(
      path = file.absolutePath,
      parentPath = file.parent.orEmpty(),
      displayName = file.name,
      isDirectory = file.isDirectory,
      sizeBytes = if (file.isDirectory) 0L else file.length(),
      lastModifiedMillis = file.lastModified().takeIf { it > 0L },
      mimeType = if (file.isDirectory) "inode/directory" else "text/plain",
      extension = if (file.isDirectory) null else file.extension.takeIf { it.isNotEmpty() },
    )

  private fun createSampleSources(): List<StorageItem> {
    val subDir = File(tempDir, "書類").apply { mkdirs() }
    val emptyDir = File(tempDir, "空フォルダ").apply { mkdirs() }
    val file1 = File(subDir, "秘密メモ.txt").apply {
      writeText("トップシークレット内容 12345", StandardCharsets.UTF_8)
    }
    val file2 = File(tempDir, "hello.txt").apply {
      writeText("Hello encrypted zip!", StandardCharsets.UTF_8)
    }
    assertTrue(file1.exists())
    return listOf(toStorageItem(subDir), toStorageItem(emptyDir), toStorageItem(file2))
  }

  private fun listChildren(item: StorageItem): List<StorageItem> =
    File(item.path).listFiles()?.sortedBy { it.name }?.map { toStorageItem(it) }.orEmpty()

  private fun openStream(item: StorageItem) = FileInputStream(File(item.path))

  @Test
  fun aes256AndZipCryptoRoundTripPreviewAndExtract() {
    val sources = createSampleSources()
    val modes = listOf(
      Triple(ZipEncryptionMode.AES_256, "AES-256", "秘密Pass!@#"),
      Triple(ZipEncryptionMode.ZIP_CRYPTO, "ZipCrypto", "LegacyPass42"),
    )

    for ((mode, expectedLabel, password) in modes) {
      val zipFile = File(tempDir, "secure_${mode.name}.zip")
      ZipArchiveHelper.createLocalArchive(
        items = sources,
        destFile = zipFile,
        format = ArchiveFormat.ZIP,
        listChildren = ::listChildren,
        openInputStream = ::openStream,
        password = password,
        encryptionMode = mode,
      )
      assertTrue(zipFile.exists() && zipFile.length() > 0L)

      // Index readable without password
      val index = ZipArchiveHelper.loadLocalIndex(zipFile)
      assertTrue("Expected hasEncryptedEntries for $mode", index.hasEncryptedEntries)
      assertEquals(2, index.totalFileCount)
      val memoEntry = index.allEntries.first { it.name == "秘密メモ.txt" }
      assertTrue(memoEntry.isEncrypted)
      assertTrue(
        "Expected method containing $expectedLabel, got ${memoEntry.compressionMethod}",
        memoEntry.compressionMethod?.contains(expectedLabel) == true,
      )

      // Reading without password throws ZipPasswordRequiredException
      try {
        ZipArchiveHelper.readLocalEntryBytes(zipFile, memoEntry.rawEntryName, index.charsetName, 1024, null)
        fail("Expected ZipPasswordRequiredException for $mode")
      } catch (_: ZipPasswordRequiredException) {
        // Expected
      }

      // Reading with wrong password throws WrongZipPasswordException
      try {
        ZipArchiveHelper.readLocalEntryBytes(zipFile, memoEntry.rawEntryName, index.charsetName, 1024, "wrong-pw")
        fail("Expected WrongZipPasswordException for $mode")
      } catch (_: WrongZipPasswordException) {
        // Expected
      }

      // Reading with correct password succeeds
      val read = ZipArchiveHelper.readLocalEntryBytes(zipFile, memoEntry.rawEntryName, index.charsetName, 1024, password)
      assertNotNull(read)
      assertFalse(read!!.second)
      assertEquals("トップシークレット内容 12345", String(read.first, StandardCharsets.UTF_8))

      // Extract without password throws
      val outDir = File(tempDir, "out_${mode.name}")
      try {
        ZipArchiveHelper.extractLocalZipFile(zipFile, outDir, null, index.charsetName, null)
        fail("Expected ZipPasswordRequiredException on extract for $mode")
      } catch (_: ZipPasswordRequiredException) {
        // Expected
      }

      // Extract with wrong password throws and leaves no junk files or empty directories
      try {
        ZipArchiveHelper.extractLocalZipFile(zipFile, outDir, null, index.charsetName, "wrong-pw")
        fail("Expected WrongZipPasswordException on extract for $mode")
      } catch (_: WrongZipPasswordException) {
        val remainingEntries = outDir.walkTopDown().filter { it != outDir }.toList()
        assertTrue("Expected no stray files/dirs, found $remainingEntries", remainingEntries.isEmpty())
      }

      // Extract with correct password succeeds
      val count = ZipArchiveHelper.extractLocalZipFile(zipFile, outDir, null, index.charsetName, password)
      assertEquals(2, count)
      assertEquals(
        "トップシークレット内容 12345",
        File(outDir, "書類/秘密メモ.txt").readText(StandardCharsets.UTF_8),
      )
      assertEquals(
        "Hello encrypted zip!",
        File(outDir, "hello.txt").readText(StandardCharsets.UTF_8),
      )
      assertTrue(File(outDir, "空フォルダ").isDirectory)
    }
  }

  @Test
  fun plainZipReportsUnencryptedAndExtractsNormally() {
    val sources = createSampleSources()
    val zipFile = File(tempDir, "plain.zip")
    ZipArchiveHelper.createLocalArchive(
      items = sources,
      destFile = zipFile,
      format = ArchiveFormat.ZIP,
      listChildren = ::listChildren,
      openInputStream = ::openStream,
    )
    val index = ZipArchiveHelper.loadLocalIndex(zipFile)
    assertFalse(index.hasEncryptedEntries)
    assertEquals(2, index.totalFileCount)
    val outDir = File(tempDir, "plain_out")
    assertEquals(2, ZipArchiveHelper.extractLocalZipFile(zipFile, outDir))
    assertEquals("Hello encrypted zip!", File(outDir, "hello.txt").readText(StandardCharsets.UTF_8))
  }

  @Test
  fun shiftJisZipFilenamesDecodeWithoutReplacementChars() {
    val ms932 = java.nio.charset.Charset.forName("MS932")
    val zipFile = File(tempDir, "windows_sjis.zip")
    java.util.zip.ZipOutputStream(FileOutputStream(zipFile), ms932).use { zos ->
      val entry = java.util.zip.ZipEntry("資料/テスト日本語.txt")
      zos.putNextEntry(entry)
      zos.write("Shift-JIS ZIP content".toByteArray(StandardCharsets.UTF_8))
      zos.closeEntry()
    }
    val index = ZipArchiveHelper.loadLocalIndex(zipFile)
    assertEquals("windows-31j", index.charsetName)
    assertTrue(index.allEntries.none { it.name.contains('\uFFFD') })
    assertTrue(index.allEntries.any { it.fullPath == "資料/テスト日本語.txt" })

    val outDir = File(tempDir, "sjis_out")
    assertEquals(1, ZipArchiveHelper.extractLocalZipFile(zipFile, outDir, charsetName = null))
    assertEquals(
      "Shift-JIS ZIP content",
      File(outDir, "資料/テスト日本語.txt").readText(StandardCharsets.UTF_8),
    )
  }

  @Test
  fun encryptedZipStillRejectsZipSlip() {
    val evilZip = File(tempDir, "evil_enc.zip")
    Zip4jOutputStream(FileOutputStream(evilZip), "pw123".toCharArray(), StandardCharsets.UTF_8).use { zos ->
      val params =
        ZipParameters().apply {
          fileNameInZip = "../escape.txt"
          isEncryptFiles = true
          compressionMethod = CompressionMethod.DEFLATE
          encryptionMethod = EncryptionMethod.AES
          aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
        }
      zos.putNextEntry(params)
      zos.write("evil".toByteArray(StandardCharsets.UTF_8))
      zos.closeEntry()
    }
    try {
      ZipArchiveHelper.extractLocalZipFile(evilZip, File(tempDir, "evil_out"), password = "pw123")
      fail("Expected SecurityException for encrypted Zip Slip")
    } catch (_: SecurityException) {
      // Expected
    }
  }
}
