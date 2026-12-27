package com.example.data

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.annotation.RequiresApi
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.Locale
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal object FileConversionCoordinator {

  fun resolveStorageItemsFromUris(
    context: Context,
    uris: List<Uri>,
  ): List<StorageItem> {
    return uris.mapNotNull { uri ->
      var displayName: String? = null
      var sizeBytes: Long? = null
      var lastModified: Long? = null

      runCatching {
        context.contentResolver
          .query(
            uri,
            arrayOf(
              OpenableColumns.DISPLAY_NAME,
              OpenableColumns.SIZE,
              DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null,
            null,
            null,
          )
          ?.use { cursor ->
            if (cursor.moveToFirst()) {
              val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
              if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                displayName = cursor.getString(nameIdx)
              }
              val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
              if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                sizeBytes = cursor.getLong(sizeIdx).takeIf { it >= 0L }
              }
              val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
              if (modIdx >= 0 && !cursor.isNull(modIdx)) {
                lastModified = cursor.getLong(modIdx).takeIf { it > 0L }
              }
            }
          }
      }

      val resolvedName =
        displayName?.takeIf { it.isNotBlank() }
          ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
          ?: "file_${System.currentTimeMillis()}"
      val ext = FileFormatUtils.extractExtension(resolvedName, false)
      val mimeFromResolver = runCatching { context.contentResolver.getType(uri) }.getOrNull()
      val mime =
        mimeFromResolver?.takeIf { it.isNotBlank() && it != "application/octet-stream" }
          ?: SafStorageHelper.resolveMimeType(ext)

      StorageItem(
        path = uri.toString(),
        parentPath = "",
        displayName = resolvedName,
        extension = ext,
        mimeType = mime,
        sizeBytes = sizeBytes,
        lastModifiedMillis = lastModified,
        isDirectory = false,
        isSaf = true,
        safTreeUri = null,
        safDocumentId = null,
      )
    }
  }

  suspend fun convertFiles(
    context: Context,
    safHelper: SafStorageHelper,
    hasAllFilesAccess: Boolean,
    listSafDirectoryNames: (parentUri: String) -> Set<String>,
    items: List<StorageItem>,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
    onProgress: (ConversionProgress) -> Unit,
  ): ConversionBatchResult {
    if (items.isEmpty()) throw IllegalArgumentException("変換するファイルが選択されていません")
    val allowed = ConversionCapabilityAnalyzer.availableTargetsFor(items)
    if (targetFormat !in allowed) {
      throw IllegalArgumentException("選択されたファイルは「${targetFormat.shortLabel}」への変換に対応していません")
    }

    val first = items.first()
    val sourceCategory =
      ConversionCapabilityAnalyzer.detectSourceCategory(first)
        ?: throw IllegalArgumentException("未対応のファイル形式です")

    val estimatedBytes = estimateRequiredWorkspaceBytes(items, sourceCategory, targetFormat)
    MediaConverterEngine.checkStorageHeadroom(context.cacheDir, estimatedBytes)

    val saver =
      createOutputSaver(
        context = context,
        safHelper = safHelper,
        hasAllFilesAccess = hasAllFilesAccess,
        listSafDirectoryNames = listSafDirectoryNames,
        anchorItem = first,
      )

    val createdItems = mutableListOf<StorageItem>()
    val failedReasons = mutableListOf<String>()

    // Special batch flow: multiple images -> single multi-page PDF
    if (sourceCategory == ConversionSourceCategory.IMAGE &&
      targetFormat == ConversionTargetFormat.PDF &&
      options.mergeImagesIntoSinglePdf &&
      items.size > 1
    ) {
      val baseName =
        resolveCustomBaseName(options.outputBaseName, defaultBase = "${FileFormatUtils.splitStemAndExtension(first.displayName, false).first}_merged")
      val desiredFileName = "$baseName.pdf"
      val tempPdf = File.createTempFile("locus_conv_pdf_", ".pdf", context.cacheDir)
      try {
        onProgress(ConversionProgress(1, 1, desiredFileName, 0))
        DocumentAndImageConverter.convertImagesToPdfFile(
          context = context,
          sourceItems = items,
          options = options,
          destFile = tempPdf,
          onProgress = { pct ->
            onProgress(ConversionProgress(1, 1, desiredFileName, pct))
          },
        )
        createdItems.add(saver.saveSingleFile(tempPdf, desiredFileName, targetFormat.mimeType))
      } finally {
        runCatching { if (tempPdf.exists()) tempPdf.delete() }
      }
      return ConversionBatchResult(
        createdItems = createdItems,
        destinationFolderLabel = saver.folderLabel,
      )
    }

    val total = items.size
    items.forEachIndexed { index, item ->
      currentCoroutineContext().ensureActive()
      val customBase = if (total == 1) options.outputBaseName else ""
      val sourceStem =
        FileFormatUtils.splitStemAndExtension(item.displayName, item.isDirectory)
          .first
          .ifBlank { "converted" }
      val isSameExt = ConversionCapabilityAnalyzer.isSameExtension(item, targetFormat)
      val defaultStem = if (isSameExt) "${sourceStem}_converted" else sourceStem
      val baseName = resolveCustomBaseName(customBase, defaultBase = defaultStem)
      val desiredSingleName = "${baseName}.${targetFormat.extension}"

      onProgress(ConversionProgress(index + 1, total, item.displayName, 0))
      val itemWorkDir =
        File(context.cacheDir, "locus_conv_work_${System.currentTimeMillis()}_$index").apply {
          mkdirs()
        }
      try {
        when (sourceCategory) {
          ConversionSourceCategory.IMAGE -> {
            val outTemp = File(itemWorkDir, desiredSingleName)
            if (targetFormat == ConversionTargetFormat.PDF) {
              DocumentAndImageConverter.convertImagesToPdfFile(
                context = context,
                sourceItems = listOf(item),
                options = options,
                destFile = outTemp,
                onProgress = { pct ->
                  onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                },
              )
            } else {
              onProgress(ConversionProgress(index + 1, total, item.displayName, 30))
              DocumentAndImageConverter.convertImageToImageFile(
                context = context,
                sourceItem = item,
                targetFormat = targetFormat,
                options = options,
                destFile = outTemp,
              )
              onProgress(ConversionProgress(index + 1, total, item.displayName, 95))
            }
            createdItems.add(saver.saveSingleFile(outTemp, desiredSingleName, targetFormat.mimeType))
          }

          ConversionSourceCategory.PDF -> {
            val singleOut = File(itemWorkDir, desiredSingleName)
            val multiOutDir = File(itemWorkDir, "pages")
            val files =
              DocumentAndImageConverter.convertPdfToImageFiles(
                context = context,
                pdfItem = item,
                targetFormat = targetFormat,
                options = options,
                outputDir = multiOutDir,
                singleFileDest = singleOut,
                onProgress = { pct ->
                  onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                },
              )
            if (files.size == 1 && files.first() == singleOut) {
              createdItems.add(saver.saveSingleFile(singleOut, desiredSingleName, targetFormat.mimeType))
            } else {
              val subfolderName = "${baseName}_${targetFormat.extension}"
              createdItems.addAll(
                saver.saveMultiFilesInSubfolder(subfolderName, files, targetFormat.mimeType),
              )
            }
          }

          ConversionSourceCategory.TEXT -> {
            val outTemp = File(itemWorkDir, desiredSingleName)
            DocumentAndImageConverter.convertTextDocumentFile(
              context = context,
              sourceItem = item,
              targetFormat = targetFormat,
              options = options,
              destFile = outTemp,
              onProgress = { pct ->
                onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
              },
            )
            createdItems.add(saver.saveSingleFile(outTemp, desiredSingleName, targetFormat.mimeType))
          }

          ConversionSourceCategory.AUDIO -> {
            val outTemp = File(itemWorkDir, desiredSingleName)
            when (targetFormat) {
              ConversionTargetFormat.M4A -> {
                MediaConverterEngine.convertToM4a(
                  context = context,
                  sourceItem = item,
                  isVideoSource = false,
                  options = options,
                  destFile = outTemp,
                  onProgress = { pct ->
                    onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                  },
                )
              }
              ConversionTargetFormat.OPUS, ConversionTargetFormat.OGG -> {
                MediaConverterEngine.convertToOggOpus(
                  context = context,
                  sourceItem = item,
                  options = options,
                  destFile = outTemp,
                  onProgress = { pct ->
                    onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                  },
                )
              }
              ConversionTargetFormat.FLAC -> {
                MediaConverterEngine.convertToFlac(
                  context = context,
                  sourceItem = item,
                  destFile = outTemp,
                  onProgress = { pct ->
                    onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                  },
                )
              }
              ConversionTargetFormat.WAV -> {
                MediaConverterEngine.convertToWav(
                  context = context,
                  sourceItem = item,
                  destFile = outTemp,
                  onProgress = { pct ->
                    onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                  },
                )
              }
              else -> throw IllegalArgumentException("未対応の音声変換形式です")
            }
            createdItems.add(saver.saveSingleFile(outTemp, desiredSingleName, targetFormat.mimeType))
          }

          ConversionSourceCategory.VIDEO -> {
            when (targetFormat) {
              ConversionTargetFormat.MP4 -> {
                val outTemp = File(itemWorkDir, desiredSingleName)
                MediaConverterEngine.convertVideoToMp4(
                  context = context,
                  sourceItem = item,
                  options = options,
                  destFile = outTemp,
                  onProgress = { pct ->
                    onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                  },
                )
                createdItems.add(saver.saveSingleFile(outTemp, desiredSingleName, targetFormat.mimeType))
              }
              ConversionTargetFormat.M4A -> {
                val outTemp = File(itemWorkDir, desiredSingleName)
                MediaConverterEngine.convertToM4a(
                  context = context,
                  sourceItem = item,
                  isVideoSource = true,
                  options = options,
                  destFile = outTemp,
                  onProgress = { pct ->
                    onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                  },
                )
                createdItems.add(saver.saveSingleFile(outTemp, desiredSingleName, targetFormat.mimeType))
              }
              ConversionTargetFormat.OPUS, ConversionTargetFormat.OGG -> {
                val outTemp = File(itemWorkDir, desiredSingleName)
                MediaConverterEngine.convertToOggOpus(
                  context = context,
                  sourceItem = item,
                  options = options,
                  destFile = outTemp,
                  onProgress = { pct ->
                    onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                  },
                )
                createdItems.add(saver.saveSingleFile(outTemp, desiredSingleName, targetFormat.mimeType))
              }
              ConversionTargetFormat.FLAC -> {
                val outTemp = File(itemWorkDir, desiredSingleName)
                MediaConverterEngine.convertToFlac(
                  context = context,
                  sourceItem = item,
                  destFile = outTemp,
                  onProgress = { pct ->
                    onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                  },
                )
                createdItems.add(saver.saveSingleFile(outTemp, desiredSingleName, targetFormat.mimeType))
              }
              ConversionTargetFormat.WAV -> {
                val outTemp = File(itemWorkDir, desiredSingleName)
                MediaConverterEngine.convertToWav(
                  context = context,
                  sourceItem = item,
                  destFile = outTemp,
                  onProgress = { pct ->
                    onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                  },
                )
                createdItems.add(saver.saveSingleFile(outTemp, desiredSingleName, targetFormat.mimeType))
              }
              ConversionTargetFormat.JPG, ConversionTargetFormat.PNG -> {
                val singleOut = File(itemWorkDir, desiredSingleName)
                val multiOutDir = File(itemWorkDir, "frames")
                val files =
                  MediaConverterEngine.extractVideoFrames(
                    context = context,
                    videoItem = item,
                    targetFormat = targetFormat,
                    options = options,
                    outputDir = multiOutDir,
                    singleFileDest = singleOut,
                    onProgress = { pct ->
                      onProgress(ConversionProgress(index + 1, total, item.displayName, pct))
                    },
                  )
                if (files.size == 1 && files.first() == singleOut) {
                  createdItems.add(saver.saveSingleFile(singleOut, desiredSingleName, targetFormat.mimeType))
                } else {
                  val subfolderName = "${baseName}_frames"
                  createdItems.addAll(
                    saver.saveMultiFilesInSubfolder(subfolderName, files, targetFormat.mimeType),
                  )
                }
              }
              else -> throw IllegalArgumentException("未対応の動画変換形式です")
            }
          }
        }
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        if (total == 1) throw e
        failedReasons.add("${item.displayName}: ${e.localizedMessage ?: "変換エラー"}")
      } finally {
        runCatching { itemWorkDir.deleteRecursively() }
      }
    }

    if (createdItems.isEmpty() && failedReasons.isNotEmpty()) {
      throw IOException(failedReasons.first())
    }

    return ConversionBatchResult(
      createdItems = createdItems,
      destinationFolderLabel = saver.folderLabel,
      failedReasons = failedReasons,
    )
  }

  private fun resolveCustomBaseName(rawInput: String, defaultBase: String): String {
    val clean = rawInput.trim().replace('/', '_').replace('\\', '_')
    if (clean.isEmpty()) return defaultBase
    val validation = FileFormatUtils.validateEntryName(clean)
    return if (validation == null) clean else defaultBase
  }

  private fun estimateRequiredWorkspaceBytes(
    items: List<StorageItem>,
    sourceCategory: ConversionSourceCategory,
    targetFormat: ConversionTargetFormat,
  ): Long {
    val totalInput = items.sumOf { (it.sizeBytes ?: 0L).coerceAtLeast(0L) }
    return when {
      sourceCategory == ConversionSourceCategory.VIDEO && targetFormat == ConversionTargetFormat.MP4 ->
        totalInput * 2L
      targetFormat == ConversionTargetFormat.WAV ->
        max(totalInput * 6L, 32L * 1024L * 1024L)
      targetFormat == ConversionTargetFormat.FLAC ->
        max(totalInput * 3L, 24L * 1024L * 1024L)
      else -> totalInput
    }
  }

  private interface OutputSaver {
    val folderLabel: String

    fun saveSingleFile(tempFile: File, desiredName: String, mimeType: String): StorageItem

    fun saveMultiFilesInSubfolder(
      desiredFolderName: String,
      tempFiles: List<File>,
      mimeType: String,
    ): List<StorageItem>
  }

  private fun createOutputSaver(
    context: Context,
    safHelper: SafStorageHelper,
    hasAllFilesAccess: Boolean,
    listSafDirectoryNames: (String) -> Set<String>,
    anchorItem: StorageItem,
  ): OutputSaver {
    // Case A: SAF Tree Item inside Locus
    if (anchorItem.isSaf && !anchorItem.safTreeUri.isNullOrBlank() && anchorItem.parentPath.startsWith("content://")) {
      val treeUri = anchorItem.safTreeUri
      val parentDocId =
        safHelper.parseSafContext(anchorItem.parentPath)?.second
          ?: throw IOException("外部ストレージの保存先IDを取得できませんでした")
      val label = FileFormatUtils.formatLocationHint(anchorItem.parentPath) ?: "外部ストレージ"
      return object : OutputSaver {
        override val folderLabel: String = label

        override fun saveSingleFile(tempFile: File, desiredName: String, mimeType: String): StorageItem {
          val existing = listSafDirectoryNames(anchorItem.parentPath)
          val uniqueName = FileFormatUtils.generateUniqueFileName(desiredName, existing)
          val created =
            safHelper.createDocument(
              parentUriString = anchorItem.parentPath,
              treeUriString = treeUri,
              parentDocId = parentDocId,
              name = uniqueName,
              isDirectory = false,
            )
          FileInputStream(tempFile).use { input ->
            safHelper.openOutputStream(created.path, "w").use { out ->
              safHelper.copyStreamWithProgress(input, out, tempFile.length()) {}
            }
          }
          return created.copy(sizeBytes = tempFile.length(), lastModifiedMillis = System.currentTimeMillis())
        }

        override fun saveMultiFilesInSubfolder(
          desiredFolderName: String,
          tempFiles: List<File>,
          mimeType: String,
        ): List<StorageItem> {
          val existing = listSafDirectoryNames(anchorItem.parentPath)
          val uniqueFolder = FileFormatUtils.generateUniqueFileName(desiredFolderName, existing)
          val createdDir =
            safHelper.createDocument(
              parentUriString = anchorItem.parentPath,
              treeUriString = treeUri,
              parentDocId = parentDocId,
              name = uniqueFolder,
              isDirectory = true,
            )
          val dirDocId =
            createdDir.safDocumentId ?: throw IOException("保存先フォルダを作成できませんでした")
          return tempFiles.map { src ->
            val created =
              safHelper.createDocument(
                parentUriString = createdDir.path,
                treeUriString = treeUri,
                parentDocId = dirDocId,
                name = src.name,
                isDirectory = false,
              )
            FileInputStream(src).use { input ->
              safHelper.openOutputStream(created.path, "w").use { out ->
                safHelper.copyStreamWithProgress(input, out, src.length()) {}
              }
            }
            created.copy(sizeBytes = src.length(), lastModifiedMillis = System.currentTimeMillis())
          }
        }
      }
    }

    // Case B: Local File inside Locus
    if (!anchorItem.isSaf && anchorItem.parentPath.isNotBlank()) {
      val parentDir = File(anchorItem.parentPath)
      if (parentDir.exists() && parentDir.isDirectory && (hasAllFilesAccess || parentDir.canWrite())) {
        val label = FileFormatUtils.formatLocationHint(anchorItem.parentPath) ?: parentDir.name
        return localDirectoryOutputSaver(parentDir, label)
      }
    }

    // Case C: DocumentPicker URI (or no All-Files permission) -> Download / Locus Converted
    if (hasAllFilesAccess) {
      @Suppress("DEPRECATION")
      val downloadsDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
      if (downloadsDir != null) {
        val targetDir = File(downloadsDir, "Locus Converted").apply { mkdirs() }
        if (targetDir.exists() && targetDir.isDirectory) {
          return localDirectoryOutputSaver(targetDir, "Download / Locus Converted")
        }
      }
    }

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
      return object : OutputSaver {
        override val folderLabel: String = "Download / Locus Converted"

        override fun saveSingleFile(tempFile: File, desiredName: String, mimeType: String): StorageItem {
          return writeToMediaStoreDownloads(context, tempFile, desiredName, mimeType, subfolder = null)
        }

        override fun saveMultiFilesInSubfolder(
          desiredFolderName: String,
          tempFiles: List<File>,
          mimeType: String,
        ): List<StorageItem> {
          return tempFiles.map { file ->
            writeToMediaStoreDownloads(context, file, file.name, mimeType, subfolder = desiredFolderName)
          }
        }
      }
    }

    val appDownloads =
      File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) ?: context.filesDir, "Locus Converted")
        .apply { mkdirs() }
    return localDirectoryOutputSaver(appDownloads, "Locus Converted")
  }

  private fun localDirectoryOutputSaver(parentDir: File, label: String): OutputSaver {
    return object : OutputSaver {
      override val folderLabel: String = label

      override fun saveSingleFile(tempFile: File, desiredName: String, mimeType: String): StorageItem {
        val existing = parentDir.list()?.toSet().orEmpty()
        val uniqueName = FileFormatUtils.generateUniqueFileName(desiredName, existing)
        val destFile = File(parentDir, uniqueName)
        TrashStorageHelper.copyLocalFileWithProgress(tempFile, destFile) {}
        return localFileToStorageItem(destFile, parentDir.absolutePath)
      }

      override fun saveMultiFilesInSubfolder(
        desiredFolderName: String,
        tempFiles: List<File>,
        mimeType: String,
      ): List<StorageItem> {
        val existing = parentDir.list()?.toSet().orEmpty()
        val uniqueFolder = FileFormatUtils.generateUniqueFileName(desiredFolderName, existing)
        val subDir = File(parentDir, uniqueFolder).apply { mkdirs() }
        return tempFiles.map { src ->
          val destFile = File(subDir, src.name)
          TrashStorageHelper.copyLocalFileWithProgress(src, destFile) {}
          localFileToStorageItem(destFile, subDir.absolutePath)
        }
      }
    }
  }

  @RequiresApi(Build.VERSION_CODES.Q)
  private fun writeToMediaStoreDownloads(
    context: Context,
    tempFile: File,
    desiredName: String,
    mimeType: String,
    subfolder: String?,
  ): StorageItem {
    val relPath =
      if (subfolder.isNullOrBlank()) "${Environment.DIRECTORY_DOWNLOADS}/Locus Converted"
      else "${Environment.DIRECTORY_DOWNLOADS}/Locus Converted/$subfolder"
    val values =
      ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, desiredName)
        put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
        put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
      }
    val resolver = context.contentResolver
    val uri =
      resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: throw IOException("ダウンロードフォルダへ保存できませんでした")
    try {
      resolver.openOutputStream(uri)?.use { out ->
        FileInputStream(tempFile).use { input ->
          input.copyTo(out, bufferSize = 64 * 1024)
        }
      } ?: throw IOException("出力ストリームを開けませんでした")
      values.clear()
      values.put(MediaStore.MediaColumns.IS_PENDING, 0)
      resolver.update(uri, values, null, null)
    } catch (e: Exception) {
      runCatching { resolver.delete(uri, null, null) }
      throw e
    }
    val ext = FileFormatUtils.extractExtension(desiredName, false)
    return StorageItem(
      path = uri.toString(),
      parentPath = "",
      displayName = desiredName,
      extension = ext,
      mimeType = mimeType,
      sizeBytes = tempFile.length(),
      lastModifiedMillis = System.currentTimeMillis(),
      isDirectory = false,
      isSaf = true,
    )
  }

  private fun localFileToStorageItem(file: File, parentPath: String): StorageItem {
    val ext = FileFormatUtils.extractExtension(file.name, false)
    val mime = SafStorageHelper.resolveMimeType(ext)
    return StorageItem(
      path = file.absolutePath,
      parentPath = parentPath,
      displayName = file.name,
      extension = ext,
      mimeType = mime,
      sizeBytes = file.length(),
      lastModifiedMillis = file.lastModified().takeIf { it > 0L },
      isDirectory = false,
    )
  }
}
