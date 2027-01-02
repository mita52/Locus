package com.example.data

import android.content.Context
import android.net.Uri
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.Charset
import java.nio.charset.StandardCharsets
import java.util.Locale
import net.lingala.zip4j.ZipFile as Zip4jFile
import net.lingala.zip4j.exception.ZipException as Zip4jException
import net.lingala.zip4j.io.outputstream.ZipOutputStream as Zip4jOutputStream
import net.lingala.zip4j.model.FileHeader
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.CompressionMethod
import net.lingala.zip4j.model.enums.EncryptionMethod

enum class ZipEncryptionMode {
  AES_256,
  ZIP_CRYPTO,
}

class ZipPasswordRequiredException(
  message: String = "パスワードが必要です",
) : IOException(message)

class WrongZipPasswordException(
  message: String = "パスワードが正しくありません",
) : IOException(message)

internal object EncryptedZipSupport {

  private const val STREAM_BUFFER_BYTES = 64 * 1024

  fun hasEncryptedEntriesLocal(file: File): Boolean {
    if (!file.exists() || !file.canRead()) return false
    return runCatching {
      Zip4jFile(file).use { zip ->
        zip.isEncrypted
      }
    }.getOrDefault(false)
  }

  fun hasEncryptedEntries(context: Context, item: StorageItem): Boolean {
    val kind = ZipArchiveHelper.detectArchiveKind(item.displayName, item.mimeType) ?: ArchiveKind.ZIP
    if (kind != ArchiveKind.ZIP || item.isDirectory) return false
    return if (!item.isSaf) {
      hasEncryptedEntriesLocal(File(item.path))
    } else {
      runCatching {
        val index = ZipArchiveHelper.loadIndex(context, item)
        index.hasEncryptedEntries
      }.getOrDefault(false)
    }
  }

  fun detectPreferredCharset(file: File): Charset {
    val ms932 = runCatching { Charset.forName("MS932") }.getOrNull()
    val utf8HasReplacement =
      try {
        Zip4jFile(file).use { zip ->
          zip.charset = StandardCharsets.UTF_8
          zip.fileHeaders.any { it.fileName.contains('\uFFFD') }
        }
      } catch (_: Throwable) {
        return ms932 ?: StandardCharsets.UTF_8
      }
    if (!utf8HasReplacement || ms932 == null) return StandardCharsets.UTF_8
    val ms932HasReplacement =
      runCatching {
        Zip4jFile(file).use { zip ->
          zip.charset = ms932
          zip.fileHeaders.any { it.fileName.contains('\uFFFD') }
        }
      }.getOrDefault(true)
    return if (!ms932HasReplacement) ms932 else StandardCharsets.UTF_8
  }

  fun loadLocalIndex(file: File): ZipArchiveIndex {
    val charset = detectPreferredCharset(file)
    val rawEntries = mutableListOf<ZipArchiveEntryItem>()
    var hasEncrypted = false
    Zip4jFile(file).use { zip ->
      zip.charset = charset
      val headers = zip.fileHeaders
      for (header in headers) {
        if (header.isEncrypted) hasEncrypted = true
        toEntryItem(header)?.let { rawEntries.add(it) }
      }
    }
    return ZipArchiveHelper.buildArchiveIndex(rawEntries, charset.name(), hasEncrypted)
  }

  fun readLocalEntryBytes(
    file: File,
    rawEntryName: String,
    charsetName: String,
    maxBytes: Int,
    password: String? = null,
  ): Pair<ByteArray, Boolean>? {
    val charset = runCatching { Charset.forName(charsetName) }.getOrDefault(StandardCharsets.UTF_8)
    val passwordChars = password?.takeIf { it.isNotEmpty() }?.toCharArray()
    try {
      Zip4jFile(file).use { zip ->
        zip.charset = charset
        val header =
          zip.getFileHeader(rawEntryName)
            ?: zip.fileHeaders.firstOrNull { it.fileName == rawEntryName }
            ?: return null
        if (header.isEncrypted) {
          if (passwordChars == null) {
            throw ZipPasswordRequiredException()
          }
          zip.setPassword(passwordChars)
        }
        return try {
          zip.getInputStream(header).use { input ->
            ZipArchiveHelper.readBoundedBytes(input, maxBytes)
          }
        } catch (e: Zip4jException) {
          throw mapZip4jException(e, hasPassword = passwordChars != null)
        } catch (e: IOException) {
          throw mapIoExceptionIfPassword(e, hasPassword = passwordChars != null)
        }
      }
    } finally {
      passwordChars?.fill('\u0000')
    }
  }

  fun extractLocalZipFile(
    zipFile: File,
    destDir: File,
    targetEntry: ZipArchiveEntryItem? = null,
    charsetName: String? = null,
    password: String? = null,
    resolveRelPath: (
      rawEntryName: String,
      targetEntry: ZipArchiveEntryItem?,
      preExistingTopNames: Set<String>,
      takenTopNames: MutableSet<String>,
      topLevelRemap: MutableMap<String, String>,
    ) -> String?,
  ): Int {
    if (!zipFile.exists() || !zipFile.canRead()) {
      throw IOException("ZIPファイルが見つからないか読み取れません")
    }
    if (!destDir.exists() && !destDir.mkdirs()) {
      throw IOException("展開先フォルダを作成できませんでした")
    }
    val destRootCanon = destDir.canonicalPath
    val preExistingTopNames = destDir.list()?.toSet().orEmpty()
    val takenTopNames = preExistingTopNames.toMutableSet()
    val topLevelRemap = LinkedHashMap<String, String>()
    var extractedCount = 0

    val charset =
      if (charsetName.isNullOrBlank()) {
        detectPreferredCharset(zipFile)
      } else {
        runCatching { Charset.forName(charsetName) }.getOrDefault(StandardCharsets.UTF_8)
      }
    val passwordChars = password?.takeIf { it.isNotEmpty() }?.toCharArray()
    try {
      Zip4jFile(zipFile).use { zip ->
        zip.charset = charset
        val headers = zip.fileHeaders
        // Pre-check whether any target entry requires a password and verify it before creating folders
        var firstEncryptedHeader: FileHeader? = null
        for (header in headers) {
          if (header.isEncrypted && !header.isDirectory) {
            val matchesTarget =
              if (targetEntry == null) {
                true
              } else {
                val normalized = ZipArchiveHelper.normalizeZipPath(header.fileName) ?: ""
                if (targetEntry.isDirectory) {
                  normalized == targetEntry.fullPath || normalized.startsWith("${targetEntry.fullPath}/")
                } else {
                  normalized == targetEntry.fullPath
                }
              }
            if (matchesTarget) {
              firstEncryptedHeader = header
              break
            }
          }
        }
        if (firstEncryptedHeader != null) {
          if (passwordChars == null) {
            throw ZipPasswordRequiredException()
          }
          zip.setPassword(passwordChars)
          try {
            zip.getInputStream(firstEncryptedHeader).use { input ->
              input.read()
            }
          } catch (e: Zip4jException) {
            throw mapZip4jException(e, hasPassword = true)
          } catch (e: IOException) {
            throw mapIoExceptionIfPassword(e, hasPassword = true)
          }
        }

        for (header in headers) {
          val relPath =
            resolveRelPath(
              header.fileName,
              targetEntry,
              preExistingTopNames,
              takenTopNames,
              topLevelRemap,
            ) ?: continue

          val targetFile = File(destDir, relPath)
          val targetCanon = targetFile.canonicalPath
          if (targetCanon != destRootCanon && !targetCanon.startsWith("$destRootCanon${File.separator}")) {
            throw SecurityException("Zip Slip が検出されました: ${header.fileName}")
          }

          if (header.isDirectory) {
            if (!targetFile.exists() && !targetFile.mkdirs()) {
              throw IOException("フォルダを作成できませんでした: ${targetFile.name}")
            }
          } else {
            val parent = targetFile.parentFile
            if (parent != null && !parent.exists() && !parent.mkdirs()) {
              throw IOException("フォルダを作成できませんでした: ${parent.name}")
            }
            var wroteComplete = false
            try {
              zip.getInputStream(header).use { input ->
                FileOutputStream(targetFile).use { out ->
                  val buffered = BufferedOutputStream(out, STREAM_BUFFER_BYTES)
                  input.copyTo(buffered, bufferSize = STREAM_BUFFER_BYTES)
                  buffered.flush()
                }
              }
              wroteComplete = true
            } catch (e: Zip4jException) {
              throw mapZip4jException(e, hasPassword = passwordChars != null)
            } catch (e: IOException) {
              throw mapIoExceptionIfPassword(e, hasPassword = passwordChars != null)
            } finally {
              if (!wroteComplete) {
                runCatching { if (targetFile.exists()) targetFile.delete() }
              }
            }
            val modTime = header.lastModifiedTimeEpoch
            if (modTime > 0L) {
              runCatching { targetFile.setLastModified(modTime) }
            }
            extractedCount++
          }
        }
      }
    } finally {
      passwordChars?.fill('\u0000')
    }
    return extractedCount
  }

  fun createEncryptedZipArchive(
    items: List<StorageItem>,
    outputStream: OutputStream,
    password: String,
    encryptionMode: ZipEncryptionMode = ZipEncryptionMode.AES_256,
    excludeCanonicalPath: String? = null,
    listChildren: (StorageItem) -> List<StorageItem>,
    openInputStream: (StorageItem) -> InputStream,
  ) {
    require(password.isNotEmpty()) { "パスワードを入力してください" }
    val seenEntryPaths = HashSet<String>()
    val passwordChars = password.toCharArray()
    val bufferedOut = BufferedOutputStream(outputStream, STREAM_BUFFER_BYTES)
    try {
      Zip4jOutputStream(bufferedOut, passwordChars, StandardCharsets.UTF_8).use { zos ->
        for (item in items) {
          writeItemToEncryptedZip(
            zos = zos,
            item = item,
            parentZipPath = "",
            encryptionMode = encryptionMode,
            excludeCanonicalPath = excludeCanonicalPath,
            seenEntryPaths = seenEntryPaths,
            listChildren = listChildren,
            openInputStream = openInputStream,
          )
        }
      }
    } finally {
      passwordChars.fill('\u0000')
    }
  }

  fun <T> withTempSafZipFile(
    context: Context,
    uri: Uri,
    block: (File) -> T,
  ): T {
    val tempFile = File.createTempFile("locus_saf_zip_", ".zip", context.cacheDir)
    try {
      val input =
        context.contentResolver.openInputStream(uri)
          ?: throw IOException("ZIPファイルを開けませんでした")
      input.use { raw ->
        FileOutputStream(tempFile).use { fos ->
          val buffered = BufferedOutputStream(fos, STREAM_BUFFER_BYTES)
          raw.copyTo(buffered, bufferSize = STREAM_BUFFER_BYTES)
          buffered.flush()
        }
      }
      return block(tempFile)
    } finally {
      runCatching { if (tempFile.exists()) tempFile.delete() }
    }
  }

  private fun writeItemToEncryptedZip(
    zos: Zip4jOutputStream,
    item: StorageItem,
    parentZipPath: String,
    encryptionMode: ZipEncryptionMode,
    excludeCanonicalPath: String?,
    seenEntryPaths: MutableSet<String>,
    listChildren: (StorageItem) -> List<StorageItem>,
    openInputStream: (StorageItem) -> InputStream,
  ) {
    if (!item.isSaf && excludeCanonicalPath != null) {
      val itemCanon = runCatching { File(item.path).canonicalPath }.getOrNull()
      if (itemCanon != null && itemCanon == excludeCanonicalPath) return
    }
    val safeName = item.displayName.replace('/', '_').replace('\\', '_').ifBlank { "item" }
    val rawCandidatePath = if (parentZipPath.isEmpty()) safeName else "$parentZipPath/$safeName"

    if (item.isDirectory) {
      val uniqueDirPath =
        ZipArchiveHelper.makeUniqueEntryPath(rawCandidatePath, isDirectory = true, seen = seenEntryPaths)
      val dirParams =
        ZipParameters().apply {
          fileNameInZip = "$uniqueDirPath/"
          isEncryptFiles = false
          compressionMethod = CompressionMethod.STORE
          item.lastModifiedMillis?.takeIf { it > 0L }?.let { lastModifiedFileTime = it }
        }
      zos.putNextEntry(dirParams)
      zos.closeEntry()

      for (child in listChildren(item)) {
        writeItemToEncryptedZip(
          zos = zos,
          item = child,
          parentZipPath = uniqueDirPath,
          encryptionMode = encryptionMode,
          excludeCanonicalPath = excludeCanonicalPath,
          seenEntryPaths = seenEntryPaths,
          listChildren = listChildren,
          openInputStream = openInputStream,
        )
      }
    } else {
      val uniqueFilePath =
        ZipArchiveHelper.makeUniqueEntryPath(rawCandidatePath, isDirectory = false, seen = seenEntryPaths)
      val fileParams =
        ZipParameters().apply {
          fileNameInZip = uniqueFilePath
          compressionMethod = CompressionMethod.DEFLATE
          isEncryptFiles = true
          when (encryptionMode) {
            ZipEncryptionMode.AES_256 -> {
              encryptionMethod = EncryptionMethod.AES
              aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
            }
            ZipEncryptionMode.ZIP_CRYPTO -> {
              encryptionMethod = EncryptionMethod.ZIP_STANDARD
            }
          }
          item.lastModifiedMillis?.takeIf { it > 0L }?.let { lastModifiedFileTime = it }
        }
      zos.putNextEntry(fileParams)
      openInputStream(item).use { input ->
        input.copyTo(zos, bufferSize = STREAM_BUFFER_BYTES)
      }
      zos.closeEntry()
    }
  }

  private fun toEntryItem(header: FileHeader): ZipArchiveEntryItem? {
    val normalized = ZipArchiveHelper.normalizeZipPath(header.fileName) ?: return null
    val lastSlash = normalized.lastIndexOf('/')
    val parentPath = if (lastSlash > 0) normalized.substring(0, lastSlash) else ""
    val name = if (lastSlash >= 0) normalized.substring(lastSlash + 1) else normalized

    val actualMethod =
      if (header.compressionMethod == CompressionMethod.AES_INTERNAL_ONLY) {
        header.aesExtraDataRecord?.compressionMethod
      } else {
        header.compressionMethod
      }
    val methodName =
      when (actualMethod) {
        CompressionMethod.DEFLATE -> "DEFLATE"
        CompressionMethod.STORE -> "STORE"
        else -> null
      }
    val encryptionLabel =
      if (header.isEncrypted) {
        when (header.encryptionMethod) {
          EncryptionMethod.AES -> {
            val bits =
              when (header.aesExtraDataRecord?.aesKeyStrength) {
                AesKeyStrength.KEY_STRENGTH_128 -> "128"
                AesKeyStrength.KEY_STRENGTH_192 -> "192"
                else -> "256"
              }
            "AES-$bits"
          }
          EncryptionMethod.ZIP_STANDARD,
          EncryptionMethod.ZIP_STANDARD_VARIANT_STRONG -> "ZipCrypto"
          else -> "暗号化"
        }
      } else {
        null
      }
    val combinedMethod =
      listOfNotNull(methodName, encryptionLabel).joinToString(" / ").ifEmpty { null }

    return ZipArchiveEntryItem(
      fullPath = normalized,
      parentPath = parentPath,
      name = name,
      isDirectory = header.isDirectory,
      uncompressedSize = header.uncompressedSize.takeIf { it >= 0L } ?: -1L,
      compressedSize = header.compressedSize.takeIf { it >= 0L } ?: -1L,
      lastModifiedMillis = header.lastModifiedTimeEpoch.takeIf { it > 0L },
      compressionMethod = combinedMethod,
      rawEntryName = header.fileName,
      isEncrypted = header.isEncrypted,
    )
  }

  private fun mapZip4jException(e: Zip4jException, hasPassword: Boolean): IOException {
    if (e.type == Zip4jException.Type.WRONG_PASSWORD) {
      return if (hasPassword) WrongZipPasswordException() else ZipPasswordRequiredException()
    }
    val msg = e.message?.lowercase(Locale.ROOT).orEmpty()
    if (msg.contains("wrong password") || msg.contains("invalid password") || msg.contains("password")) {
      return if (hasPassword) WrongZipPasswordException() else ZipPasswordRequiredException()
    }
    return e
  }

  private fun mapIoExceptionIfPassword(e: IOException, hasPassword: Boolean): IOException {
    if (e is ZipPasswordRequiredException || e is WrongZipPasswordException) return e
    val cause = e.cause
    if (cause is Zip4jException) return mapZip4jException(cause, hasPassword)
    val msg = e.message?.lowercase(Locale.ROOT).orEmpty()
    if (hasPassword && (msg.contains("wrong password") || msg.contains("invalid password") || msg.contains("incorrect crc") || msg.contains("invalid stored block") || msg.contains("invalid distance"))) {
      return WrongZipPasswordException()
    }
    return e
  }
}
