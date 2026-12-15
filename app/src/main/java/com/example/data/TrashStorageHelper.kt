package com.example.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import org.json.JSONObject

internal class TrashStorageHelper(
  private val context: Context,
  private val safHelper: SafStorageHelper,
) {
  private val mutex = Mutex()

  private val trashDir: File
    get() {
      val base = context.getExternalFilesDir(null) ?: context.filesDir
      return File(base, "locus_trash").apply { if (!exists()) mkdirs() }
    }

  private val trashIndexFile: File
    get() = File(context.filesDir, "locus_trash_index.json")

  suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult =
    mutex.withLock {
      val currentEntries = readTrashIndexLocked().toMutableList()
      var successCount = 0
      val failures = mutableListOf<String>()
      val targetTrashDir = trashDir

      for (item in items) {
        val id = UUID.randomUUID().toString()
        val trashedDest = File(targetTrashDir, "${id}_${item.displayName}")

        if (item.isSaf) {
          val treeUri = item.safTreeUri
          val moved =
            try {
              if (item.isDirectory) {
                if (treeUri == null || item.safDocumentId == null) {
                  throw IOException("外部ストレージ情報が不足しています")
                }
                copySafDirectoryToLocal(treeUri, item.safDocumentId, trashedDest)
              } else {
                safHelper.openInputStream(item.path).use { input ->
                  FileOutputStream(trashedDest).use { output ->
                    safHelper.copyStreamWithProgress(input, output, item.sizeBytes ?: -1L) {}
                  }
                }
              }
              if (!safHelper.deleteDocument(item.path)) {
                runCatching { trashedDest.deleteRecursively() }
                failures.add("${item.displayName}: 元の項目を削除できませんでした")
                false
              } else {
                true
              }
            } catch (e: Exception) {
              runCatching { trashedDest.deleteRecursively() }
              failures.add("${item.displayName}: ${e.localizedMessage ?: "移動失敗"}")
              false
            }

          if (moved && trashedDest.exists()) {
            val parentDocId = safHelper.parseSafContext(item.parentPath)?.second
            currentEntries.add(
              TrashedEntry(
                id = id,
                originalPath = item.path,
                originalParentPath = item.parentPath,
                originalName = item.displayName,
                trashedPath = trashedDest.absolutePath,
                isDirectory = item.isDirectory,
                mimeType = item.mimeType,
                extension = item.extension,
                sizeBytes = item.sizeBytes,
                trashedAtMillis = System.currentTimeMillis(),
                wasSaf = true,
                originalSafTreeUri = treeUri,
                originalSafParentDocId = parentDocId,
              ),
            )
            successCount++
          }
          continue
        }

        val source = File(item.path)
        if (!source.exists()) {
          failures.add("${item.displayName}: 項目が見つかりません")
          continue
        }

        val moved =
          try {
            if (source.renameTo(trashedDest)) {
              true
            } else {
              if (source.isDirectory) {
                copyLocalDirectoryRecursively(source, trashedDest)
                source.deleteRecursively()
              } else {
                copyLocalFileWithProgress(source, trashedDest) {}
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

  suspend fun listTrashItems(): List<TrashedEntry> =
    mutex.withLock {
      val entries = readTrashIndexLocked()
      val valid = entries.filter { File(it.trashedPath).exists() }
      if (valid.size != entries.size) {
        writeTrashIndexLocked(valid)
      }
      valid.sortedByDescending { it.trashedAtMillis }
    }

  suspend fun countTrashItems(): Int =
    mutex.withLock {
      readTrashIndexLocked().count { File(it.trashedPath).exists() }
    }

  suspend fun getTrashStats(): Pair<Int, Long> =
    mutex.withLock {
      val valid = readTrashIndexLocked().filter { File(it.trashedPath).exists() }
      val totalBytes = valid.sumOf { entry -> computeLocalSizeRecursively(File(entry.trashedPath)) }
      valid.size to totalBytes
    }

  private fun computeLocalSizeRecursively(file: File): Long {
    if (!file.exists()) return 0L
    if (!file.isDirectory) return file.length().coerceAtLeast(0L)
    var sum = 0L
    file.listFiles()?.forEach { child ->
      sum += computeLocalSizeRecursively(child)
    }
    return sum
  }

  suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
    mutex.withLock {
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

        if (entry.wasSaf && entry.originalSafTreeUri != null && entry.originalSafParentDocId != null) {
          val restoredSaf =
            try {
              val existing =
                safHelper.listChildren(
                  entry.originalParentPath,
                  entry.originalSafTreeUri,
                  entry.originalSafParentDocId,
                )
              val existingNames = existing.map { it.displayName }.toSet()
              val restoreName =
                FileFormatUtils.generateUniqueFileName(entry.originalName, existingNames)
              if (trashedFile.isDirectory) {
                copyLocalDirToSaf(
                  localDir = trashedFile,
                  parentUriString = entry.originalParentPath,
                  treeUriString = entry.originalSafTreeUri,
                  parentDocId = entry.originalSafParentDocId,
                  targetName = restoreName,
                )
              } else {
                val created =
                  safHelper.createDocument(
                    parentUriString = entry.originalParentPath,
                    treeUriString = entry.originalSafTreeUri,
                    parentDocId = entry.originalSafParentDocId,
                    name = restoreName,
                    isDirectory = false,
                  )
                FileInputStream(trashedFile).use { input ->
                  safHelper.openOutputStream(created.path, "w").use { output ->
                    safHelper.copyStreamWithProgress(input, output, trashedFile.length()) {}
                  }
                }
              }
              trashedFile.deleteRecursively()
              true
            } catch (e: Exception) {
              failures.add("${entry.originalName}: ${e.localizedMessage ?: "復元に失敗しました"}")
              false
            }
          if (restoredSaf) {
            currentEntries.removeAll { it.id == entry.id }
            successCount++
          }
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
                copyLocalDirectoryRecursively(trashedFile, restoreDest)
                trashedFile.deleteRecursively()
              } else {
                copyLocalFileWithProgress(trashedFile, restoreDest) {}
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

  suspend fun permanentlyDeleteTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
    mutex.withLock {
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

  private fun copySafDirectoryToLocal(treeUriString: String, sourceDocId: String, destDir: File) {
    if (!destDir.exists() && !destDir.mkdirs()) {
      throw IOException("フォルダを作成できませんでした: ${destDir.name}")
    }
    val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(Uri.parse(treeUriString), sourceDocId).toString()
    val children = safHelper.listChildren(parentDocUri, treeUriString, sourceDocId)
    for (child in children) {
      val target = File(destDir, child.displayName)
      if (child.isDirectory && child.safDocumentId != null) {
        copySafDirectoryToLocal(treeUriString, child.safDocumentId, target)
      } else {
        safHelper.openInputStream(child.path).use { input ->
          FileOutputStream(target).use { output ->
            safHelper.copyStreamWithProgress(input, output, child.sizeBytes ?: -1L) {}
          }
        }
      }
    }
  }

  private fun copyLocalDirToSaf(
    localDir: File,
    parentUriString: String,
    treeUriString: String,
    parentDocId: String,
    targetName: String,
  ) {
    val createdFolder =
      safHelper.createDocument(parentUriString, treeUriString, parentDocId, targetName, isDirectory = true)
    val folderDocId = createdFolder.safDocumentId ?: throw IOException("フォルダ作成に失敗しました")
    val children = localDir.listFiles().orEmpty()
    for (child in children) {
      if (child.isDirectory) {
        copyLocalDirToSaf(child, createdFolder.path, treeUriString, folderDocId, child.name)
      } else {
        val createdFile =
          safHelper.createDocument(createdFolder.path, treeUriString, folderDocId, child.name, isDirectory = false)
        FileInputStream(child).use { input ->
          safHelper.openOutputStream(createdFile.path, "w").use { output ->
            safHelper.copyStreamWithProgress(input, output, child.length()) {}
          }
        }
      }
    }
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
              wasSaf = obj.optBoolean("wasSaf", false),
              originalSafTreeUri = obj.optString("originalSafTreeUri", "").ifBlank { null },
              originalSafParentDocId = obj.optString("originalSafParentDocId", "").ifBlank { null },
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
          put("wasSaf", entry.wasSaf)
          put("originalSafTreeUri", entry.originalSafTreeUri ?: "")
          put("originalSafParentDocId", entry.originalSafParentDocId ?: "")
        }
      array.put(obj)
    }
    trashIndexFile.writeText(array.toString())
  }

  companion object {
    fun copyLocalDirectoryRecursively(sourceDir: File, destDir: File) {
      if (!destDir.exists() && !destDir.mkdirs()) {
        throw IOException("コピー先フォルダを作成できませんでした: ${destDir.name}")
      }
      val children =
        sourceDir.listFiles() ?: throw IOException("フォルダ内容を読み取れません: ${sourceDir.name}")
      for (child in children) {
        val childDest = File(destDir, child.name)
        if (child.isDirectory) {
          copyLocalDirectoryRecursively(child, childDest)
        } else {
          copyLocalFileWithProgress(child, childDest) {}
        }
      }
    }

    fun copyLocalFileWithProgress(
      sourceFile: File,
      destFile: File,
      onProgress: (Float?) -> Unit,
    ) {
      val totalBytes = sourceFile.length()
      FileInputStream(sourceFile).use { inStream ->
        FileOutputStream(destFile).use { outStream ->
          val buffer = ByteArray(64 * 1024)
          var copied = 0L
          if (totalBytes <= 0L) onProgress(null) else onProgress(0f)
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
  }
}
