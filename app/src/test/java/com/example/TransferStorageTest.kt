package com.example

import com.example.transfer.storage.FAT32_MAX_FILE_SIZE_BYTES
import com.example.transfer.storage.LocalFileSink
import com.example.transfer.storage.LocalFileSource
import com.example.transfer.storage.PathSafetyValidator
import com.example.transfer.storage.ProgressThrottler
import com.example.transfer.storage.StorageSpaceInfo
import com.example.transfer.storage.TransferFileDescriptor
import com.example.transfer.storage.TransferStorageException
import com.example.transfer.storage.TransferWriteTarget
import java.io.ByteArrayInputStream
import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class TransferStorageTest {

  @Test
  fun pathValidatorRejectsTraversalAndUnsafeNames() {
    val badPaths = listOf(
      "",
      "/",
      "/etc/passwd",
      "../secret.txt",
      "a/../../secret.txt",
      "folder\\file.txt",
      "C:/Windows/System32/a.dll",
      "a/./b.txt",
      "a//b.txt",
      "trailing.",
      "trailing ",
      "bad\u0000name.txt",
      "bad\nname.txt",
      "bad\u0085name.txt",
      "spoof\u202Etxt.exe",
      "bad\u2066name.txt",
      "file:stream.txt",
      "wild*card?.txt",
      "pipe|name.txt",
      "quote\"name.txt",
      "angle<name>.txt",
    )
    for (bad in badPaths) {
      val result = PathSafetyValidator.validateRelativePath(bad)
      assertTrue("Expected failure for '$bad'", result.isFailure)
    }

    assertEquals(
      "photos/2026/sample.jpg",
      PathSafetyValidator.validateRelativePath("photos/2026/sample.jpg").getOrThrow(),
    )
  }

  @Test
  fun resolveSafeChildEnforcesDirectoryBoundary() {
    val root = Files.createTempDirectory("locus_safe_root").toFile()
    val sibling = File(root.parentFile, root.name + "2")
    sibling.mkdirs()
    try {
      val safe = PathSafetyValidator.resolveSafeChild(root, "sub/file.txt")
      assertTrue(safe.canonicalPath.startsWith(root.canonicalPath + File.separator))

      try {
        PathSafetyValidator.resolveSafeChild(root, "../${sibling.name}/evil.txt")
        fail("Expected InvalidPath for sibling escape")
      } catch (_: TransferStorageException.InvalidPath) {
        // expected
      }
    } finally {
      root.deleteRecursively()
      sibling.deleteRecursively()
    }
  }

  @Test
  fun resolveUniqueNameAvoidsOverwrites() {
    val existing = setOf("report.pdf", "report (1).pdf", "README", "Photo.JPG")
    assertEquals("report (2).pdf", PathSafetyValidator.resolveUniqueName(existing, "report.pdf"))
    assertEquals("README (1)", PathSafetyValidator.resolveUniqueName(existing, "README"))
    assertEquals("photo (1).jpg", PathSafetyValidator.resolveUniqueName(existing, "photo.jpg"))
    assertEquals("fresh.pdf", PathSafetyValidator.resolveUniqueName(existing, "fresh.pdf"))
  }

  @Test
  fun localSinkStreamsResumesCommitsAndNeverOverwrites() {
    val baseDir = Files.createTempDirectory("locus_sink_test").toFile()
    try {
      // Pre-create an existing file with the same name to verify non-overwrite behavior.
      File(baseDir, "hello.txt").writeText("ORIGINAL")

      val payload = "Hello, Locus LAN Transfer! 0123456789".toByteArray(Charsets.UTF_8)
      val splitAt = 12
      val sink = LocalFileSink(baseDir)
      val target = TransferWriteTarget(
        fileId = "file-1",
        relativePath = "hello.txt",
        expectedSizeBytes = payload.size.toLong(),
        mimeType = "text/plain",
      )

      // Write first chunk into .part
      val session1 = sink.openPartSession("tx-1", target)
      val firstWritten = session1.writeFrom(
        input = ByteArrayInputStream(payload.copyOfRange(0, splitAt)),
        startOffset = 0L,
        onProgress = {},
        isCancelled = { false },
        nowMillis = { 100L },
      )
      assertEquals(splitAt.toLong(), firstWritten)
      assertEquals(splitAt.toLong(), sink.getReceivedBytes("tx-1", "file-1", "hello.txt"))

      // Resume from offset
      val session2 = sink.openPartSession("tx-1", target)
      val totalWritten = session2.writeFrom(
        input = ByteArrayInputStream(payload.copyOfRange(splitAt, payload.size)),
        startOffset = firstWritten,
        onProgress = {},
        isCancelled = { false },
        nowMillis = { 500L },
      )
      assertEquals(payload.size.toLong(), totalWritten)

      val committed = session2.commit()
      assertEquals("hello (1).txt", committed.displayName)
      assertEquals("ORIGINAL", File(baseDir, "hello.txt").readText())
      assertArrayEquals(payload, File(committed.path).readBytes())

      // Verify LocalFileSource range streaming from offset
      val source = LocalFileSource(
        File(committed.path),
        TransferFileDescriptor("id", "hello (1).txt", "hello (1).txt", payload.size.toLong(), "text/plain"),
      )
      val ranged = source.openStream(splitAt.toLong()).use { it.readBytes() }
      assertArrayEquals(payload.copyOfRange(splitAt, payload.size), ranged)
    } finally {
      baseDir.deleteRecursively()
    }
  }

  @Test
  fun localSinkRejectsOversizedPayloadAndFat32Limit() {
    val baseDir = Files.createTempDirectory("locus_sink_limit").toFile()
    try {
      val sink = LocalFileSink(baseDir)
      val target = TransferWriteTarget("f2", "tiny.bin", expectedSizeBytes = 5L, mimeType = "application/octet-stream")
      val session = sink.openPartSession("tx-2", target)
      try {
        session.writeFrom(
          input = ByteArrayInputStream(ByteArray(10)),
          startOffset = 0L,
          onProgress = {},
          isCancelled = { false },
          nowMillis = { 100L },
        )
        fail("Expected SizeMismatch when client exceeds declared size")
      } catch (_: TransferStorageException.SizeMismatch) {
        // expected
      } finally {
        session.abort()
      }

      val fat32Sink = object : com.example.transfer.storage.TransferFileSink {
        override fun destinationSpace() = StorageSpaceInfo(
          totalBytes = 16L * 1024L * 1024L * 1024L,
          availableBytes = 10L * 1024L * 1024L * 1024L,
          isLikelyFat32 = true,
        )

        override fun getReceivedBytes(transferId: String, fileId: String, relativePath: String) = 0L
        override fun openPartSession(transferId: String, target: TransferWriteTarget) =
          throw UnsupportedOperationException()
      }
      val check = fat32Sink.validatePreflight(
        listOf(
          TransferWriteTarget(
            fileId = "big",
            relativePath = "movie.mp4",
            expectedSizeBytes = FAT32_MAX_FILE_SIZE_BYTES + 1L,
            mimeType = "video/mp4",
          ),
        ),
      )
      assertTrue(check is TransferStorageException.Fat32LimitExceeded)
    } finally {
      baseDir.deleteRecursively()
    }
  }

  @Test
  fun progressThrottlerRespectsIntervalAndForce() {
    var now = 0L
    val throttler = ProgressThrottler(intervalMs = 300L, nowMillis = { now })
    assertTrue(throttler.shouldEmit(0L, force = true))
    now = 100L
    assertFalse(throttler.shouldEmit(100L))
    now = 299L
    assertFalse(throttler.shouldEmit(200L))
    now = 300L
    assertTrue(throttler.shouldEmit(300L))
    now = 350L
    assertTrue(throttler.shouldEmit(400L, force = true))
    // Duplicate forced value is suppressed
    assertFalse(throttler.shouldEmit(400L, force = true))
  }
}
