package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.ExifInterface
import android.os.Build
import android.os.Environment
import android.os.storage.StorageManager
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.core.content.ContextCompat
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

interface FileRepository {
  fun hasAllFilesAccess(): Boolean

  suspend fun getStorageRoots(): List<StorageRoot>

  suspend fun listChildren(directoryPath: String): Result<List<StorageItem>>

  suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>>

  suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo>

  suspend fun moveFile(
    item: StorageItem,
    targetDirectoryPath: String,
    targetFolderName: String,
    resolution: MoveConflictResolution,
    onProgress: (Float?) -> Unit,
  ): MoveResult

  suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult

  suspend fun listTrashItems(): Result<List<TrashedEntry>>

  suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult

  suspend fun permanentlyDeleteTrashItems(entries: List<TrashedEntry>): BatchOperationResult

  suspend fun scanCategorySummary(): Result<Map<ManagementCategory, Int>>

  suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>>
}

class AllFilesRepository(private val context: Context) : FileRepository {

  private val trashMutex = Mutex()

  private val trashDir: File
    get() {
      val base = context.getExternalFilesDir(null) ?: context.filesDir
      return File(base, "locus_trash").apply { if (!exists()) mkdirs() }
    }

  private val trashIndexFile: File
    get() = File(context.filesDir, "locus_trash_index.json")

  override fun hasAllFilesAccess(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      Environment.isExternalStorageManager()
    } else {
      val readGranted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) ==
          PackageManager.PERMISSION_GRANTED
      val writeGranted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
          PackageManager.PERMISSION_GRANTED
      readGranted && writeGranted
    }
  }

  override suspend fun getStorageRoots(): List<StorageRoot> =
    withContext(Dispatchers.IO) {
      if (!hasAllFilesAccess()) return@withContext emptyList()

      val roots = mutableListOf<StorageRoot>()
      val seenPaths = mutableSetOf<String>()

      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        val storageManager = context.getSystemService(StorageManager::class.java)
        storageManager?.storageVolumes?.forEach { volume ->
          val dir = volume.directory
          if (dir != null && dir.exists() && dir.canRead()) {
            val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (seenPaths.add(canonical)) {
              val label =
                if (volume.isPrimary) {
                  "内部ストレージ"
                } else {
                  volume.getDescription(context) ?: dir.name.ifBlank { "外部ストレージ" }
                }
              roots.add(StorageRoot(path = canonical, displayName = label))
            }
          }
        }
      }

      if (roots.isEmpty()) {
        val primaryDir = Environment.getExternalStorageDirectory()
        if (primaryDir.exists() && primaryDir.canRead()) {
          val canonical =
            runCatching { primaryDir.canonicalPath }.getOrDefault(primaryDir.absolutePath)
          if (seenPaths.add(canonical)) {
            roots.add(StorageRoot(path = canonical, displayName = "内部ストレージ"))
          }
        }
      }

      roots
    }

  override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> =
    withContext(Dispatchers.IO) {
      runCatching { queryDirectoryInternal(directoryPath) }
    }

  override suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>> =
    withContext(Dispatchers.IO) {
      runCatching { queryDirectoryInternal(directoryPath).filter { it.isDirectory } }
    }

  override suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo> =
    withContext(Dispatchers.IO) {
      runCatching {
        val file = File(item.path)
        val locationPath = file.parent ?: item.parentPath
        val createdMillis = queryCreatedTimestampIfAvailable(file, item.mimeType)
        FileDetailsInfo(
          item = item,
          locationPath = locationPath,
          createdMillis = createdMillis,
          lastModifiedMillis = item.lastModifiedMillis,
        )
      }
    }

  override suspend fun moveFile(
    item: StorageItem,
    targetDirectoryPath: String,
    targetFolderName: String,
    resolution: MoveConflictResolution,
    onProgress: (Float?) -> Unit,
  ): MoveResult =
    withContext(Dispatchers.IO) {
      val sourceFile = File(item.path)
      val targetDir = File(targetDirectoryPath)

      if (!sourceFile.exists()) {
        return@withContext MoveResult.Failure("移動元の項目が見つかりません")
      }
      if (!targetDir.exists() || !targetDir.isDirectory) {
        return@withContext MoveResult.Failure("移動先のフォルダが見つかりません")
      }

      val sourceCanonical = runCatching { sourceFile.canonicalPath }.getOrNull()
      val sourceParentCanonical =
        runCatching { sourceFile.parentFile?.canonicalPath }.getOrNull()
      val targetDirCanonical = runCatching { targetDir.canonicalPath }.getOrNull()

      if (sourceParentCanonical != null && sourceParentCanonical == targetDirCanonical) {
        return@withContext MoveResult.Failure("移動元と移動先が同じフォルダです")
      }
      if (item.isDirectory && sourceCanonical != null && targetDirCanonical != null) {
        if (
          targetDirCanonical == sourceCanonical ||
            targetDirCanonical.startsWith("$sourceCanonical${File.separator}")
        ) {
          return@withContext MoveResult.Failure("フォルダを自分自身や配下のフォルダへ移動することはできません")
        }
      }

      try {
        val existingEntries = targetDir.listFiles().orEmpty()
        val existingNames = existingEntries.map { it.name }.toSet()
        val conflictFile = existingEntries.firstOrNull { it.name == item.displayName }

        val finalName: String
        var isOverwrite = false

        if (conflictFile != null) {
          when (resolution) {
            MoveConflictResolution.ASK -> {
              val suggested =
                FileFormatUtils.generateUniqueFileName(item.displayName, existingNames)
              return@withContext MoveResult.Conflict(
                existingFileName = conflictFile.name,
                suggestedRename = suggested,
              )
            }
            MoveConflictResolution.AUTO_RENAME -> {
              finalName = FileFormatUtils.generateUniqueFileName(item.displayName, existingNames)
            }
            MoveConflictResolution.OVERWRITE -> {
              if (conflictFile.isDirectory || item.isDirectory) {
                return@withContext MoveResult.Failure("フォルダの同名上書きはできません")
              }
              finalName = item.displayName
              isOverwrite = true
            }
          }
        } else {
          finalName = item.displayName
        }

        val destinationFile = File(targetDir, finalName)

        if (!isOverwrite && sourceFile.renameTo(destinationFile)) {
          onProgress(1f)
          return@withContext MoveResult.Success(finalName, targetFolderName)
        }

        if (item.isDirectory) {
          // Cross-volume directory move via recursive copy + delete
          onProgress(null)
          copyDirectoryRecursively(sourceFile, destinationFile)
          if (!sourceFile.deleteRecursively()) {
            return@withContext MoveResult.Failure(
              "フォルダのコピーは完了しましたが、元のフォルダの削除に失敗しました",
            )
          }
          onProgress(1f)
          return@withContext MoveResult.Success(finalName, targetFolderName)
        }

        val writeTargetFile =
          if (isOverwrite) {
            File(targetDir, ".locus_tmp_${System.currentTimeMillis()}_$finalName")
          } else {
            destinationFile
          }

        try {
          copyFileWithProgress(
            sourceFile = sourceFile,
            destFile = writeTargetFile,
            onProgress = onProgress,
          )
        } catch (e: Exception) {
          runCatching { if (writeTargetFile.exists()) writeTargetFile.delete() }
          return@withContext MoveResult.Failure(
            e.localizedMessage ?: "ファイルデータのコピー中にエラーが発生しました",
          )
        }

        if (isOverwrite) {
          if (destinationFile.exists() && !destinationFile.delete()) {
            runCatching { writeTargetFile.delete() }
            return@withContext MoveResult.Failure("既存ファイルの上書き削除に失敗しました")
          }
          if (!writeTargetFile.renameTo(destinationFile)) {
            return@withContext MoveResult.Failure("上書き後のファイル名確定に失敗しました")
          }
        }

        if (!sourceFile.delete()) {
          return@withContext MoveResult.Failure(
            "コピーは完了しましたが、元ファイルの削除に失敗しました（元のファイルは残っています）",
          )
        }

        onProgress(1f)
        MoveResult.Success(finalName, targetFolderName)
      } catch (se: SecurityException) {
        MoveResult.Failure("権限エラー: ${se.localizedMessage ?: "書き込み権限がありません"}")
      } catch (e: Exception) {
        MoveResult.Failure(e.localizedMessage ?: "予期しないエラーが発生しました")
      }
    }

  override suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult =
    withContext(Dispatchers.IO) {
      trashMutex.withLock {
        val currentEntries = readTrashIndexLocked().toMutableList()
        var successCount = 0
        val failures = mutableListOf<String>()
        val targetTrashDir = trashDir

        for (item in items) {
          val source = File(item.path)
          if (!source.exists()) {
            failures.add("${item.displayName}: 項目が見つかりません")
            continue
          }

          val id = UUID.randomUUID().toString()
          val trashedDest = File(targetTrashDir, "${id}_${item.displayName}")

          val moved =
            try {
              if (source.renameTo(trashedDest)) {
                true
              } else {
                if (source.isDirectory) {
                  copyDirectoryRecursively(source, trashedDest)
                  source.deleteRecursively()
                } else {
                  copyFileWithProgress(source, trashedDest) {}
                  source.delete()
                }
              }
            } catch (e: Exception) {
              runCatching { trashedDest.deleteRecursively() }
              failures.add("${item.displayName}: ${e.localizedMessage ?: "移動失敗"}")
              false
            }

          if (moved && trashedDest.exists()) {
            currentEntries.add(
              TrashedEntry(
                id = id,
                originalPath = source.absolutePath,
                originalParentPath = source.parent ?: item.parentPath,
                originalName = item.displayName,
                trashedPath = trashedDest.absolutePath,
                isDirectory = item.isDirectory,
                mimeType = item.mimeType,
                extension = item.extension,
                sizeBytes = item.sizeBytes,
                trashedAtMillis = System.currentTimeMillis(),
              ),
            )
            successCount++
          } else if (failures.none { it.startsWith(item.displayName) }) {
            failures.add("${item.displayName}: ゴミ箱への移動に失敗しました")
          }
        }

        writeTrashIndexLocked(currentEntries)
        BatchOperationResult(succeededCount = successCount, failedReasons = failures)
      }
    }

  override suspend fun listTrashItems(): Result<List<TrashedEntry>> =
    withContext(Dispatchers.IO) {
      runCatching {
        trashMutex.withLock {
          val entries = readTrashIndexLocked()
          val valid = entries.filter { File(it.trashedPath).exists() }
          if (valid.size != entries.size) {
            writeTrashIndexLocked(valid)
          }
          valid.sortedByDescending { it.trashedAtMillis }
        }
      }
    }

  override suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
    withContext(Dispatchers.IO) {
      trashMutex.withLock {
        val currentEntries = readTrashIndexLocked().toMutableList()
        var successCount = 0
        val failures = mutableListOf<String>()

        for (entry in entries) {
          val trashedFile = File(entry.trashedPath)
          if (!trashedFile.exists()) {
            currentEntries.removeAll { it.id == entry.id }
            failures.add("${entry.originalName}: ゴミ箱内の実体が見つかりません")
            continue
          }

          val parentDir = File(entry.originalParentPath)
          if (!parentDir.exists() && !parentDir.mkdirs()) {
            failures.add("${entry.originalName}: 復元先フォルダを作成できませんでした")
            continue
          }

          val existingNames = parentDir.listFiles().orEmpty().map { it.name }.toSet()
          val restoreName =
            FileFormatUtils.generateUniqueFileName(entry.originalName, existingNames)
          val restoreDest = File(parentDir, restoreName)

          val restored =
            try {
              if (trashedFile.renameTo(restoreDest)) {
                true
              } else {
                if (trashedFile.isDirectory) {
                  copyDirectoryRecursively(trashedFile, restoreDest)
                  trashedFile.deleteRecursively()
                } else {
                  copyFileWithProgress(trashedFile, restoreDest) {}
                  trashedFile.delete()
                }
              }
            } catch (e: Exception) {
              runCatching { restoreDest.deleteRecursively() }
              failures.add("${entry.originalName}: ${e.localizedMessage ?: "復元に失敗しました"}")
              false
            }

          if (restored && restoreDest.exists()) {
            currentEntries.removeAll { it.id == entry.id }
            successCount++
          } else if (failures.none { it.startsWith(entry.originalName) }) {
            failures.add("${entry.originalName}: 元の場所への復元に失敗しました")
          }
        }

        writeTrashIndexLocked(currentEntries)
        BatchOperationResult(succeededCount = successCount, failedReasons = failures)
      }
    }

  override suspend fun permanentlyDeleteTrashItems(
    entries: List<TrashedEntry>,
  ): BatchOperationResult =
    withContext(Dispatchers.IO) {
      trashMutex.withLock {
        val currentEntries = readTrashIndexLocked().toMutableList()
        var successCount = 0
        val failures = mutableListOf<String>()

        for (entry in entries) {
          val trashedFile = File(entry.trashedPath)
          val deleted =
            if (!trashedFile.exists()) {
              true
            } else {
              runCatching {
                if (trashedFile.isDirectory) trashedFile.deleteRecursively() else trashedFile.delete()
              }.getOrDefault(false)
            }

          if (deleted && !trashedFile.exists()) {
            currentEntries.removeAll { it.id == entry.id }
            successCount++
          } else {
            failures.add("${entry.originalName}: 完全削除に失敗しました")
          }
        }

        writeTrashIndexLocked(currentEntries)
        BatchOperationResult(succeededCount = successCount, failedReasons = failures)
      }
    }

  override suspend fun scanCategorySummary(): Result<Map<ManagementCategory, Int>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val counts = ManagementCategory.entries.associateWith { 0 }.toMutableMap()
        val trashCount = trashMutex.withLock {
          readTrashIndexLocked().count { File(it.trashedPath).exists() }
        }
        counts[ManagementCategory.TRASH] = trashCount

        if (hasAllFilesAccess()) {
          val allFiles = scanAllAccessibleFiles()
          for (file in allFiles) {
            val cat = FileFormatUtils.mapToManagementCategory(file)
            counts[cat] = (counts[cat] ?: 0) + 1
          }
          counts[ManagementCategory.RECENT] = minOf(allFiles.size, 100)
        }
        counts
      }
    }

  override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!hasAllFilesAccess()) {
          throw SecurityException("全ファイルへのアクセス権限がありません")
        }
        val allFiles = scanAllAccessibleFiles()
        when (category) {
          ManagementCategory.RECENT ->
            allFiles
              .sortedByDescending { it.lastModifiedMillis ?: 0L }
              .take(100)
          ManagementCategory.TRASH -> emptyList()
          else ->
            allFiles
              .filter { FileFormatUtils.mapToManagementCategory(it) == category }
              .sortedByDescending { it.lastModifiedMillis ?: 0L }
        }
      }
    }

  private suspend fun scanAllAccessibleFiles(): List<StorageItem> {
    val roots = getStorageRoots()
    val results = mutableListOf<StorageItem>()
    val visitedCanonical = mutableSetOf<String>()
    val ownPkgAndroidData = "${File.separator}Android${File.separator}data"
    val ownPkgAndroidObb = "${File.separator}Android${File.separator}obb"

    val stack = ArrayDeque<File>()
    roots.forEach { stack.addLast(File(it.path)) }

    while (stack.isNotEmpty()) {
      val dir = stack.removeLast()
      val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: continue
      if (!visitedCanonical.add(canonical)) continue
      if (canonical.contains(ownPkgAndroidData) || canonical.contains(ownPkgAndroidObb)) continue

      val children = dir.listFiles() ?: continue
      for (child in children) {
        if (child.isDirectory) {
          if (child.name == "locus_trash" || child.name == ".Trash") continue
          stack.addLast(child)
        } else {
          results.add(fileToStorageItem(child, dir.absolutePath))
        }
      }
    }
    return results
  }

  private fun readTrashIndexLocked(): List<TrashedEntry> {
    val indexFile = trashIndexFile
    if (!indexFile.exists()) return emptyList()
    return runCatching {
      val text = indexFile.readText()
      if (text.isBlank()) return@runCatching emptyList()
      val array = JSONArray(text)
      buildList {
        for (i in 0 until array.length()) {
          val obj = array.getJSONObject(i)
          add(
            TrashedEntry(
              id = obj.getString("id"),
              originalPath = obj.getString("originalPath"),
              originalParentPath = obj.getString("originalParentPath"),
              originalName = obj.getString("originalName"),
              trashedPath = obj.getString("trashedPath"),
              isDirectory = obj.getBoolean("isDirectory"),
              mimeType = obj.optString("mimeType", "application/octet-stream"),
              extension = obj.optString("extension", "").ifBlank { null },
              sizeBytes = if (obj.has("sizeBytes") && !obj.isNull("sizeBytes")) obj.getLong("sizeBytes") else null,
              trashedAtMillis = obj.getLong("trashedAtMillis"),
            ),
          )
        }
      }
    }.getOrDefault(emptyList())
  }

  private fun writeTrashIndexLocked(entries: List<TrashedEntry>) {
    val array = JSONArray()
    entries.forEach { entry ->
      val obj =
        JSONObject().apply {
          put("id", entry.id)
          put("originalPath", entry.originalPath)
          put("originalParentPath", entry.originalParentPath)
          put("originalName", entry.originalName)
          put("trashedPath", entry.trashedPath)
          put("isDirectory", entry.isDirectory)
          put("mimeType", entry.mimeType)
          put("extension", entry.extension ?: "")
          if (entry.sizeBytes != null) put("sizeBytes", entry.sizeBytes) else put("sizeBytes", JSONObject.NULL)
          put("trashedAtMillis", entry.trashedAtMillis)
        }
      array.put(obj)
    }
    trashIndexFile.writeText(array.toString())
  }

  private fun copyDirectoryRecursively(sourceDir: File, destDir: File) {
    if (!destDir.exists() && !destDir.mkdirs()) {
      throw IOException("コピー先フォルダを作成できませんでした: ${destDir.name}")
    }
    val children = sourceDir.listFiles() ?: throw IOException("フォルダ内容を読み取れません: ${sourceDir.name}")
    for (child in children) {
      val childDest = File(destDir, child.name)
      if (child.isDirectory) {
        copyDirectoryRecursively(child, childDest)
      } else {
        copyFileWithProgress(child, childDest) {}
      }
    }
  }

  private fun copyFileWithProgress(
    sourceFile: File,
    destFile: File,
    onProgress: (Float?) -> Unit,
  ) {
    val totalBytes = sourceFile.length()
    FileInputStream(sourceFile).use { inStream ->
      FileOutputStream(destFile).use { outStream ->
        val buffer = ByteArray(64 * 1024)
        var copied = 0L
        if (totalBytes <= 0L) {
          onProgress(null)
        } else {
          onProgress(0f)
        }
        while (true) {
          val read = inStream.read(buffer)
          if (read == -1) break
          outStream.write(buffer, 0, read)
          copied += read
          if (totalBytes > 0L) {
            onProgress((copied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 0.99f))
          }
        }
        outStream.flush()
        outStream.fd.sync()
      }
    }
    if (destFile.length() != sourceFile.length()) {
      throw IOException("コピー後のファイルサイズが一致しません")
    }
  }

  private fun queryDirectoryInternal(directoryPath: String): List<StorageItem> {
    if (!hasAllFilesAccess()) {
      throw SecurityException("全ファイルへのアクセス権限がありません")
    }

    val dir = File(directoryPath)
    if (!dir.exists() || !dir.isDirectory) {
      throw IllegalStateException("フォルダが存在しません")
    }
    val children =
      dir.listFiles()
        ?: throw SecurityException("Androidのシステム保護によりこのフォルダにはアクセスできません")

    return children
      .map { file -> fileToStorageItem(file, directoryPath) }
      .sortedWith(
        compareBy<StorageItem> { !it.isDirectory }
          .thenBy { it.displayName.lowercase(Locale.ROOT) },
      )
  }

  private fun fileToStorageItem(file: File, parentPath: String): StorageItem {
    val isDir = file.isDirectory
    val ext = FileFormatUtils.extractExtension(file.name, isDir)
    val mime = if (isDir) "inode/directory" else resolveMimeType(ext)
    val modified = file.lastModified().takeIf { it > 0L }
    val size = if (isDir) null else file.length().takeIf { it >= 0L }
    return StorageItem(
      path = file.absolutePath,
      parentPath = parentPath,
      displayName = file.name,
      extension = ext,
      mimeType = mime,
      sizeBytes = size,
      lastModifiedMillis = modified,
      isDirectory = isDir,
    )
  }

  private fun resolveMimeType(extension: String?): String {
    if (extension.isNullOrBlank()) return "application/octet-stream"
    if (extension.equals("apk", ignoreCase = true)) {
      return "application/vnd.android.package-archive"
    }
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
      ?: "application/octet-stream"
  }

  private fun queryCreatedTimestampIfAvailable(file: File, mimeType: String): Long? {
    val mediaDateAdded =
      runCatching {
        val projection = arrayOf(MediaStore.MediaColumns.DATE_ADDED)
        val selection = "${MediaStore.MediaColumns.DATA} = ?"
        val selectionArgs = arrayOf(file.absolutePath)
        context.contentResolver
          .query(
            MediaStore.Files.getContentUri("external"),
            projection,
            selection,
            selectionArgs,
            null,
          )
          ?.use { cursor ->
            if (cursor.moveToFirst()) {
              val idx = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
              if (idx >= 0 && !cursor.isNull(idx)) {
                val seconds = cursor.getLong(idx)
                if (seconds > 0L) seconds * 1000L else null
              } else {
                null
              }
            } else {
              null
            }
          }
      }.getOrNull()
    if (mediaDateAdded != null) return mediaDateAdded

    if (mimeType.startsWith("image/")) {
      val exifTimestamp =
        runCatching {
          val exif = ExifInterface(file.absolutePath)
          val rawDate =
            exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
              ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)
          if (!rawDate.isNullOrBlank()) {
            SimpleDateFormat("yyyy:MM:dd HH:mm:ss", Locale.US).parse(rawDate)?.time
          } else {
            null
          }
        }.getOrNull()
      if (exifTimestamp != null && exifTimestamp > 0L) return exifTimestamp
    }

    return null
  }
}
