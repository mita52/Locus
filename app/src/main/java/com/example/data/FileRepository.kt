package com.example.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface FileRepository {
  fun hasAllFilesAccess(): Boolean

  suspend fun getStorageRoots(): List<StorageRoot>

  suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume>

  suspend fun persistSafTree(treeUriString: String): Result<StorageRoot>

  suspend fun releaseSafTree(treeUriString: String): Result<Unit>

  suspend fun listChildren(directoryPath: String): Result<List<StorageItem>>

  suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>>

  suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo>

  suspend fun transferFile(
    item: StorageItem,
    targetNode: BreadcrumbNode,
    mode: TransferMode,
    resolution: MoveConflictResolution,
    onProgress: (Float?) -> Unit,
  ): MoveResult

  suspend fun renameItem(item: StorageItem, newName: String): RenameResult

  suspend fun createEntry(
    parentNode: BreadcrumbNode,
    name: String,
    isDirectory: Boolean,
  ): CreateEntryResult

  suspend fun readFileBytes(item: StorageItem, maxBytes: Int): Result<Pair<ByteArray, Boolean>>

  suspend fun writeFileBytes(item: StorageItem, bytes: ByteArray): Result<Unit>

  suspend fun saveNewImageCopy(
    sourceItem: StorageItem,
    desiredName: String,
    bytes: ByteArray,
  ): Result<StorageItem>

  suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult

  suspend fun listTrashItems(): Result<List<TrashedEntry>>

  suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult

  suspend fun permanentlyDeleteTrashItems(entries: List<TrashedEntry>): BatchOperationResult

  suspend fun scanCategorySummary(includeSystemApps: Boolean): Result<Map<ManagementCategory, Int>>

  suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>>

  suspend fun listInstalledApps(includeSystemApps: Boolean): Result<List<InstalledAppInfo>>

  suspend fun refreshExistingItem(item: StorageItem): StorageItem? = item

  suspend fun saveNewVideoFromFile(
    sourceItem: StorageItem,
    desiredName: String,
    sourceFile: File,
  ): Result<StorageItem> = Result.failure(UnsupportedOperationException("Not implemented"))

  suspend fun overwriteItemFromFile(
    targetItem: StorageItem,
    sourceFile: File,
  ): Result<Unit> = Result.failure(UnsupportedOperationException("Not implemented"))

  suspend fun analyzeStorage(): Result<StorageAnalysisReport> =
    Result.success(StorageAnalysisReport.EMPTY)
}

class AllFilesRepository(private val context: Context) : FileRepository {

  private val safHelper = SafStorageHelper(context)
  private val trashHelper = TrashStorageHelper(context, safHelper)

  override fun hasAllFilesAccess(): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
      runCatching { Environment.isExternalStorageManager() }.getOrDefault(false)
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
      val roots = mutableListOf<StorageRoot>()
      val seenPaths = mutableSetOf<String>()

      if (hasAllFilesAccess()) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
          val storageManager = context.getSystemService(StorageManager::class.java)
          storageManager?.storageVolumes?.forEach { volume ->
            val dir = volume.directory
            if (dir != null && dir.exists() && dir.canRead()) {
              val canonical = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
              if (seenPaths.add(canonical)) {
                val (totalBytes, availableBytes) = queryStatFs(canonical)
                val label =
                  if (volume.isPrimary) {
                    "内部ストレージ"
                  } else {
                    volume.getDescription(context) ?: dir.name.ifBlank { "外部ストレージ" }
                  }
                roots.add(
                  StorageRoot(
                    path = canonical,
                    displayName = label,
                    kind =
                      if (volume.isPrimary) StorageKind.INTERNAL else StorageKind.EXTERNAL_VOLUME,
                    totalBytes = totalBytes,
                    availableBytes = availableBytes,
                  ),
                )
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
              val (totalBytes, availableBytes) = queryStatFs(canonical)
              roots.add(
                StorageRoot(
                  path = canonical,
                  displayName = "内部ストレージ",
                  kind = StorageKind.INTERNAL,
                  totalBytes = totalBytes,
                  availableBytes = availableBytes,
                ),
              )
            }
          }
        }
      }

      // Append persisted SAF external trees (SD cards / USB OTG)
      roots.addAll(safHelper.listPersistedSafRoots())
      roots
    }

  override suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume> =
    withContext(Dispatchers.IO) {
      val storageManager = context.getSystemService(StorageManager::class.java) ?: return@withContext emptyList()
      val persistedNames = safHelper.listPersistedSafRoots().map { it.displayName }.toSet()
      val list = mutableListOf<UnmountedExternalVolume>()

      storageManager.storageVolumes.forEachIndexed { idx, volume ->
        if (volume.isPrimary) return@forEachIndexed
        val isAccessibleDirectly =
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val dir = volume.directory
            hasAllFilesAccess() && dir != null && dir.exists() && dir.canRead()
          } else {
            false
          }
        if (!isAccessibleDirectly) {
          val desc = volume.getDescription(context)?.takeIf { it.isNotBlank() } ?: "外部ストレージ"
          val uuid = volume.uuid ?: "vol_$idx"
          if (persistedNames.none { it.contains(desc) }) {
            list.add(
              UnmountedExternalVolume(
                id = uuid,
                displayName = desc,
                isRemovable = volume.isRemovable,
                isUsb = desc.contains("USB", ignoreCase = true),
              ),
            )
          }
        }
      }
      list
    }

  override suspend fun persistSafTree(treeUriString: String): Result<StorageRoot> =
    withContext(Dispatchers.IO) {
      runCatching { safHelper.persistTreePermission(Uri.parse(treeUriString)) }
    }

  override suspend fun releaseSafTree(treeUriString: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching { safHelper.releaseTreePermission(treeUriString) }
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
        if (item.isSaf) {
          val createdMillis = safHelper.queryExifCreatedMillis(item.path, item.mimeType)
          val extra = FileMetadataExtractor.extractForSaf(context, item, safHelper)
          FileDetailsInfo(
            item = item,
            locationPath = item.parentPath,
            createdMillis = createdMillis,
            lastModifiedMillis = item.lastModifiedMillis,
            extraMetadata = extra,
          )
        } else {
          val file = File(item.path)
          val locationPath = file.parent ?: item.parentPath
          val createdMillis = queryCreatedTimestampIfAvailable(file, item.mimeType)
          val extra = FileMetadataExtractor.extractForLocal(context, item, file)
          FileDetailsInfo(
            item = item,
            locationPath = locationPath,
            createdMillis = createdMillis,
            lastModifiedMillis = item.lastModifiedMillis,
            extraMetadata = extra,
          )
        }
      }
    }

  override suspend fun transferFile(
    item: StorageItem,
    targetNode: BreadcrumbNode,
    mode: TransferMode,
    resolution: MoveConflictResolution,
    onProgress: (Float?) -> Unit,
  ): MoveResult =
    withContext(Dispatchers.IO) {
      try {
        val isSameParent = item.parentPath == targetNode.path
        if (mode == TransferMode.MOVE && isSameParent) {
          return@withContext MoveResult.Failure("移動元と移動先が同じフォルダです")
        }
        if (item.isDirectory && isIntoSelfOrDescendant(item, targetNode)) {
          return@withContext MoveResult.Failure("フォルダを自分自身や配下のフォルダへ処理することはできません")
        }

        val existingChildren = queryDirectoryInternal(targetNode.path)
        val existingNames = existingChildren.map { it.displayName }.toSet()
        val conflictItem = existingChildren.firstOrNull { it.displayName == item.displayName }

        val finalName: String
        var isOverwrite = false
        if (conflictItem != null) {
          when (resolution) {
            MoveConflictResolution.ASK -> {
              val suggested =
                FileFormatUtils.generateUniqueFileName(item.displayName, existingNames)
              return@withContext MoveResult.Conflict(conflictItem.displayName, suggested)
            }
            MoveConflictResolution.AUTO_RENAME -> {
              finalName = FileFormatUtils.generateUniqueFileName(item.displayName, existingNames)
            }
            MoveConflictResolution.OVERWRITE -> {
              if (conflictItem.isDirectory || item.isDirectory) {
                return@withContext MoveResult.Failure("フォルダの同名上書きはできません")
              }
              finalName = item.displayName
              isOverwrite = true
            }
          }
        } else {
          finalName = item.displayName
        }

        // Fast path: same-tree SAF move
        if (
          mode == TransferMode.MOVE &&
            !isOverwrite &&
            item.isSaf &&
            targetNode.isSaf &&
            item.safTreeUri != null &&
            item.safTreeUri == targetNode.safTreeUri
        ) {
          val moved = safHelper.tryMoveWithinSameTree(item, targetNode.path)
          if (moved != null) {
            onProgress(1f)
            return@withContext MoveResult.Success(finalName, targetNode.displayName)
          }
        }

        // Fast path: Direct -> Direct
        if (!item.isSaf && !targetNode.isSaf) {
          return@withContext transferLocalToLocal(
            sourceItem = item,
            targetDir = File(targetNode.path),
            targetFolderName = targetNode.displayName,
            finalName = finalName,
            isOverwrite = isOverwrite,
            mode = mode,
            onProgress = onProgress,
          )
        }

        // Cross-storage or SAF transfer
        if (targetNode.isSaf) {
          val treeUri = targetNode.safTreeUri
            ?: return@withContext MoveResult.Failure("コピー先のSAFストレージ情報が不足しています")
          val targetDocId = targetNode.safDocumentId
            ?: safHelper.parseSafContext(targetNode.path)?.second
            ?: return@withContext MoveResult.Failure("コピー先フォルダIDを取得できませんでした")

          if (isOverwrite && conflictItem != null) {
            if (!safHelper.deleteDocument(conflictItem.path)) {
              return@withContext MoveResult.Failure("既存ファイルの上書き削除に失敗しました")
            }
          }

          copyAnyToSaf(
            sourceItem = item,
            targetParentUri = targetNode.path,
            targetTreeUri = treeUri,
            targetParentDocId = targetDocId,
            finalName = finalName,
            onProgress = onProgress,
          )
        } else {
          val targetDir = File(targetNode.path)
          val destFile = File(targetDir, finalName)
          if (isOverwrite && destFile.exists() && !destFile.delete()) {
            return@withContext MoveResult.Failure("既存ファイルの上書き削除に失敗しました")
          }
          copySafToLocal(
            sourceItem = item,
            destFile = destFile,
            onProgress = onProgress,
          )
        }

        if (mode == TransferMode.MOVE) {
          val deleted =
            if (item.isSaf) {
              safHelper.deleteDocument(item.path)
            } else {
              val srcFile = File(item.path)
              if (srcFile.isDirectory) srcFile.deleteRecursively() else srcFile.delete()
            }
          if (!deleted) {
            return@withContext MoveResult.Failure(
              "コピーは完了しましたが、元の項目の削除に失敗しました",
            )
          }
        }

        onProgress(1f)
        MoveResult.Success(finalName, targetNode.displayName)
      } catch (se: SecurityException) {
        MoveResult.Failure("権限エラー: ${se.localizedMessage ?: "アクセス権限がありません"}")
      } catch (e: Exception) {
        MoveResult.Failure(e.localizedMessage ?: "予期しないエラーが発生しました")
      }
    }

  override suspend fun renameItem(item: StorageItem, newName: String): RenameResult =
    withContext(Dispatchers.IO) {
      val trimmed = newName.trim()
      val validationError = FileFormatUtils.validateEntryName(trimmed)
      if (validationError != null) {
        return@withContext RenameResult.Failure(validationError)
      }
      if (trimmed == item.displayName) {
        return@withContext RenameResult.Failure("変更前と同じ名前です")
      }

      try {
        val siblings = queryDirectoryInternal(item.parentPath)
        if (siblings.any { it.path != item.path && it.displayName == trimmed }) {
          return@withContext RenameResult.Failure("同じフォルダ内に「$trimmed」がすでに存在します")
        }

        if (item.isSaf) {
          val updated = safHelper.renameDocument(item, trimmed)
          val verify = queryDirectoryInternal(item.parentPath).firstOrNull { it.displayName == trimmed }
            ?: return@withContext RenameResult.Failure("変更後のファイルを確認できませんでした")
          return@withContext RenameResult.Success(verify.copy(path = updated.path))
        }

        val source = File(item.path)
        val parent = source.parentFile ?: File(item.parentPath)
        if (!source.exists()) {
          return@withContext RenameResult.Failure("対象の項目が見つかりません")
        }
        val dest = File(parent, trimmed)
        if (dest.exists()) {
          return@withContext RenameResult.Failure("同じフォルダ内に「$trimmed」がすでに存在します")
        }
        if (!source.renameTo(dest) || !dest.exists() || dest.name != trimmed) {
          return@withContext RenameResult.Failure("名前の変更に失敗しました（権限または文字種を確認してください）")
        }
        RenameResult.Success(fileToStorageItem(dest, item.parentPath))
      } catch (e: Exception) {
        RenameResult.Failure(e.localizedMessage ?: "名前の変更に失敗しました")
      }
    }

  override suspend fun createEntry(
    parentNode: BreadcrumbNode,
    name: String,
    isDirectory: Boolean,
  ): CreateEntryResult =
    withContext(Dispatchers.IO) {
      val trimmed = name.trim()
      val validationError = FileFormatUtils.validateEntryName(trimmed)
      if (validationError != null) {
        return@withContext CreateEntryResult.Failure(validationError)
      }

      try {
        val siblings = queryDirectoryInternal(parentNode.path)
        if (siblings.any { it.displayName == trimmed }) {
          return@withContext CreateEntryResult.Failure("同じフォルダ内に「$trimmed」がすでに存在します")
        }

        if (parentNode.isSaf) {
          val treeUri = parentNode.safTreeUri
            ?: return@withContext CreateEntryResult.Failure("外部ストレージ情報が不足しています")
          val parentDocId = parentNode.safDocumentId
            ?: safHelper.parseSafContext(parentNode.path)?.second
            ?: return@withContext CreateEntryResult.Failure("フォルダIDを取得できませんでした")
          val created =
            safHelper.createDocument(parentNode.path, treeUri, parentDocId, trimmed, isDirectory)
          return@withContext CreateEntryResult.Success(created)
        }

        val parentDir = File(parentNode.path)
        if (!parentDir.exists() || !parentDir.isDirectory) {
          return@withContext CreateEntryResult.Failure("作成先フォルダが見つかりません")
        }
        val target = File(parentDir, trimmed)
        if (target.exists()) {
          return@withContext CreateEntryResult.Failure("同じ名前の項目がすでに存在します")
        }
        val ok = if (isDirectory) target.mkdir() else target.createNewFile()
        if (!ok || !target.exists()) {
          return@withContext CreateEntryResult.Failure("作成に失敗しました（書き込み権限を確認してください）")
        }
        CreateEntryResult.Success(fileToStorageItem(target, parentNode.path))
      } catch (e: Exception) {
        CreateEntryResult.Failure(e.localizedMessage ?: "作成中にエラーが発生しました")
      }
    }

  override suspend fun readFileBytes(
    item: StorageItem,
    maxBytes: Int,
  ): Result<Pair<ByteArray, Boolean>> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (item.isSaf) {
          safHelper.readBytes(item.path, maxBytes)
        } else {
          val file = File(item.path)
          if (!file.exists() || !file.canRead()) {
            throw IOException("ファイルを読み込めません")
          }
          FileInputStream(file).use { input ->
            val buffer = ByteArray(16 * 1024)
            val out = ByteArrayOutputStream()
            var total = 0
            var truncated = false
            while (true) {
              val toRead = minOf(buffer.size, maxBytes - total)
              if (toRead <= 0) {
                if (input.read() != -1) truncated = true
                break
              }
              val read = input.read(buffer, 0, toRead)
              if (read == -1) break
              out.write(buffer, 0, read)
              total += read
            }
            out.toByteArray() to truncated
          }
        }
      }
    }

  override suspend fun writeFileBytes(item: StorageItem, bytes: ByteArray): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (item.isSaf) {
          safHelper.writeBytes(item.path, bytes)
        } else {
          val file = File(item.path)
          FileOutputStream(file, false).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
          }
        }
      }
    }

  override suspend fun saveNewImageCopy(
    sourceItem: StorageItem,
    desiredName: String,
    bytes: ByteArray,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (sourceItem.isSaf) {
          val siblings = queryDirectoryInternal(sourceItem.parentPath)
          val uniqueName =
            FileFormatUtils.generateUniqueFileName(
              desiredName,
              siblings.map { it.displayName }.toSet(),
            )
          val treeUri = sourceItem.safTreeUri
            ?: throw IOException("外部ストレージ情報が不足しています")
          val parentCtx = safHelper.parseSafContext(sourceItem.parentPath)
          val parentDocId = parentCtx?.second
            ?: throw IOException("保存先フォルダIDを取得できませんでした")
          val created =
            safHelper.createDocument(
              parentUriString = sourceItem.parentPath,
              treeUriString = treeUri,
              parentDocId = parentDocId,
              name = uniqueName,
              isDirectory = false,
            )
          safHelper.writeBytes(created.path, bytes)
          created.copy(sizeBytes = bytes.size.toLong(), lastModifiedMillis = System.currentTimeMillis())
        } else {
          val parentDir = File(sourceItem.parentPath)
          if (!parentDir.exists() || !parentDir.isDirectory) {
            throw IOException("保存先フォルダが見つかりません")
          }
          val existingNames = parentDir.list()?.toSet().orEmpty()
          val uniqueName = FileFormatUtils.generateUniqueFileName(desiredName, existingNames)
          val targetFile = File(parentDir, uniqueName)
          FileOutputStream(targetFile, false).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
          }
          fileToStorageItem(targetFile, sourceItem.parentPath)
        }
      }
    }

  override suspend fun saveNewVideoFromFile(
    sourceItem: StorageItem,
    desiredName: String,
    sourceFile: File,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
          throw IOException("書き出し後の動画ファイルが見つかりません")
        }
        if (sourceItem.isSaf) {
          val siblings = queryDirectoryInternal(sourceItem.parentPath)
          val uniqueName =
            FileFormatUtils.generateUniqueFileName(
              desiredName,
              siblings.map { it.displayName }.toSet(),
            )
          val treeUri = sourceItem.safTreeUri
            ?: throw IOException("外部ストレージ情報が不足しています")
          val parentCtx = safHelper.parseSafContext(sourceItem.parentPath)
          val parentDocId = parentCtx?.second
            ?: throw IOException("保存先フォルダIDを取得できませんでした")
          val created =
            safHelper.createDocument(
              parentUriString = sourceItem.parentPath,
              treeUriString = treeUri,
              parentDocId = parentDocId,
              name = uniqueName,
              isDirectory = false,
            )
          FileInputStream(sourceFile).use { input ->
            safHelper.openOutputStream(created.path, "w").use { out ->
              safHelper.copyStreamWithProgress(input, out, sourceFile.length()) {}
            }
          }
          created.copy(
            sizeBytes = sourceFile.length(),
            lastModifiedMillis = System.currentTimeMillis(),
          )
        } else {
          val parentDir = File(sourceItem.parentPath)
          if (!parentDir.exists() || !parentDir.isDirectory) {
            throw IOException("保存先フォルダが見つかりません")
          }
          val existingNames = parentDir.list()?.toSet().orEmpty()
          val uniqueName = FileFormatUtils.generateUniqueFileName(desiredName, existingNames)
          val targetFile = File(parentDir, uniqueName)
          TrashStorageHelper.copyLocalFileWithProgress(sourceFile, targetFile) {}
          fileToStorageItem(targetFile, sourceItem.parentPath)
        }
      }
    }

  override suspend fun overwriteItemFromFile(
    targetItem: StorageItem,
    sourceFile: File,
  ): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!sourceFile.exists() || sourceFile.length() <= 0L) {
          throw IOException("書き出し後の動画ファイルが見つかりません")
        }
        if (targetItem.isSaf) {
          val outStream =
            runCatching { safHelper.openOutputStream(targetItem.path, "wt") }.getOrNull()
              ?: safHelper.openOutputStream(targetItem.path, "w")
          FileInputStream(sourceFile).use { input ->
            outStream.use { out ->
              safHelper.copyStreamWithProgress(input, out, sourceFile.length()) {}
            }
          }
        } else {
          val destFile = File(targetItem.path)
          val parentDir = destFile.parentFile ?: File(targetItem.parentPath)
          val tempTarget = File(parentDir, ".locus_edit_tmp_${System.currentTimeMillis()}_${destFile.name}")
          try {
            TrashStorageHelper.copyLocalFileWithProgress(sourceFile, tempTarget) {}
            if (destFile.exists() && !destFile.delete()) {
              // Fallback direct stream overwrite if delete fails due to file lock
              FileInputStream(tempTarget).use { input ->
                FileOutputStream(destFile, false).use { out ->
                  val buf = ByteArray(64 * 1024)
                  while (true) {
                    val read = input.read(buf)
                    if (read == -1) break
                    out.write(buf, 0, read)
                  }
                  out.flush()
                  out.fd.sync()
                }
              }
              tempTarget.delete()
            } else if (!tempTarget.renameTo(destFile)) {
              TrashStorageHelper.copyLocalFileWithProgress(tempTarget, destFile) {}
              tempTarget.delete()
            }
          } catch (e: Exception) {
            runCatching { if (tempTarget.exists()) tempTarget.delete() }
            throw e
          }
        }
        Unit
      }
    }

  override suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult =
    withContext(Dispatchers.IO) { trashHelper.moveToTrash(items) }

  override suspend fun listTrashItems(): Result<List<TrashedEntry>> =
    withContext(Dispatchers.IO) { runCatching { trashHelper.listTrashItems() } }

  override suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
    withContext(Dispatchers.IO) { trashHelper.restoreTrashItems(entries) }

  override suspend fun permanentlyDeleteTrashItems(
    entries: List<TrashedEntry>,
  ): BatchOperationResult =
    withContext(Dispatchers.IO) { trashHelper.permanentlyDeleteTrashItems(entries) }

  override suspend fun scanCategorySummary(
    includeSystemApps: Boolean,
  ): Result<Map<ManagementCategory, Int>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val counts = ManagementCategory.entries.associateWith { 0 }.toMutableMap()
        counts[ManagementCategory.TRASH] = trashHelper.countTrashItems()
        counts[ManagementCategory.APPS] =
          InstalledAppsHelper.countInstalledApps(context, includeSystemApps)

        if (hasAllFilesAccess()) {
          val allFiles = scanAllAccessibleFiles()
          val downloadRoots = resolveDownloadRootPaths()
          for (file in allFiles) {
            val cat = FileFormatUtils.mapToManagementCategory(file)
            counts[cat] = (counts[cat] ?: 0) + 1
            if (FileFormatUtils.isInDownloadFolder(file.parentPath, downloadRoots)) {
              counts[ManagementCategory.DOWNLOADS] = (counts[ManagementCategory.DOWNLOADS] ?: 0) + 1
            }
          }
          counts[ManagementCategory.RECENT] = minOf(allFiles.size, 100)
        }
        counts
      }
    }

  override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (category == ManagementCategory.APPS || category == ManagementCategory.TRASH) {
          return@runCatching emptyList()
        }
        if (!hasAllFilesAccess()) {
          throw SecurityException("全ファイルへのアクセス権限がありません")
        }
        val allFiles = scanAllAccessibleFiles()
        when (category) {
          ManagementCategory.RECENT ->
            allFiles.sortedByDescending { it.lastModifiedMillis ?: 0L }.take(100)
          ManagementCategory.DOWNLOADS -> {
            val downloadRoots = resolveDownloadRootPaths()
            allFiles
              .filter { FileFormatUtils.isInDownloadFolder(it.parentPath, downloadRoots) }
              .sortedByDescending { it.lastModifiedMillis ?: 0L }
          }
          else ->
            allFiles
              .filter { FileFormatUtils.mapToManagementCategory(it) == category }
              .sortedByDescending { it.lastModifiedMillis ?: 0L }
        }
      }
    }

  private fun resolveDownloadRootPaths(): Set<String> {
    val roots = linkedSetOf<String>()
    runCatching {
      @Suppress("DEPRECATION")
      val publicDownloads = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
      if (publicDownloads != null) {
        roots.add(publicDownloads.absolutePath)
        roots.add(publicDownloads.canonicalPath)
      }
    }
    return roots
  }

  override suspend fun listInstalledApps(
    includeSystemApps: Boolean,
  ): Result<List<InstalledAppInfo>> =
    withContext(Dispatchers.IO) {
      runCatching { InstalledAppsHelper.listInstalledApps(context, includeSystemApps) }
    }

  override suspend fun analyzeStorage(): Result<StorageAnalysisReport> =
    withContext(Dispatchers.IO) {
      runCatching {
        val localRoots = getStorageRoots().filter { !it.isSaf }
        val totalBytes = localRoots.sumOf { (it.totalBytes ?: 0L).coerceAtLeast(0L) }
        val availableBytes = localRoots.sumOf { (it.availableBytes ?: 0L).coerceAtLeast(0L) }
        val allFiles = if (hasAllFilesAccess()) scanAllAccessibleFiles() else emptyList()
        val installedApps = InstalledAppsHelper.listInstalledApps(context, includeSystemApps = true)
        StorageAnalyzer.buildReport(
          totalBytes = totalBytes,
          availableBytes = availableBytes,
          files = allFiles,
          installedApps = installedApps,
        )
      }
    }

  private fun transferLocalToLocal(
    sourceItem: StorageItem,
    targetDir: File,
    targetFolderName: String,
    finalName: String,
    isOverwrite: Boolean,
    mode: TransferMode,
    onProgress: (Float?) -> Unit,
  ): MoveResult {
    val sourceFile = File(sourceItem.path)
    if (!sourceFile.exists()) return MoveResult.Failure("対象の項目が見つかりません")
    if (!targetDir.exists() || !targetDir.isDirectory) {
      return MoveResult.Failure("対象フォルダが見つかりません")
    }
    val destinationFile = File(targetDir, finalName)

    if (mode == TransferMode.MOVE && !isOverwrite && sourceFile.renameTo(destinationFile)) {
      onProgress(1f)
      return MoveResult.Success(finalName, targetFolderName)
    }

    if (sourceItem.isDirectory) {
      onProgress(null)
      TrashStorageHelper.copyLocalDirectoryRecursively(sourceFile, destinationFile)
      if (mode == TransferMode.MOVE && !sourceFile.deleteRecursively()) {
        return MoveResult.Failure("フォルダのコピーは完了しましたが、元のフォルダの削除に失敗しました")
      }
      onProgress(1f)
      return MoveResult.Success(finalName, targetFolderName)
    }

    val writeTargetFile =
      if (isOverwrite) {
        File(targetDir, ".locus_tmp_${System.currentTimeMillis()}_$finalName")
      } else {
        destinationFile
      }

    try {
      TrashStorageHelper.copyLocalFileWithProgress(sourceFile, writeTargetFile, onProgress)
    } catch (e: Exception) {
      runCatching { if (writeTargetFile.exists()) writeTargetFile.delete() }
      return MoveResult.Failure(e.localizedMessage ?: "ファイルデータのコピー中にエラーが発生しました")
    }

    if (isOverwrite) {
      if (destinationFile.exists() && !destinationFile.delete()) {
        runCatching { writeTargetFile.delete() }
        return MoveResult.Failure("既存ファイルの上書き削除に失敗しました")
      }
      if (!writeTargetFile.renameTo(destinationFile)) {
        return MoveResult.Failure("上書き後のファイル名確定に失敗しました")
      }
    }

    if (mode == TransferMode.MOVE && !sourceFile.delete()) {
      return MoveResult.Failure("コピーは完了しましたが、元ファイルの削除に失敗しました")
    }

    onProgress(1f)
    return MoveResult.Success(finalName, targetFolderName)
  }

  private fun copyAnyToSaf(
    sourceItem: StorageItem,
    targetParentUri: String,
    targetTreeUri: String,
    targetParentDocId: String,
    finalName: String,
    onProgress: (Float?) -> Unit,
  ) {
    if (sourceItem.isDirectory) {
      onProgress(null)
      val createdFolder =
        safHelper.createDocument(
          targetParentUri,
          targetTreeUri,
          targetParentDocId,
          finalName,
          isDirectory = true,
        )
      val folderDocId = createdFolder.safDocumentId
        ?: throw IOException("コピー先フォルダIDを取得できませんでした")
      val children = queryDirectoryInternal(sourceItem.path)
      for (child in children) {
        copyAnyToSaf(child, createdFolder.path, targetTreeUri, folderDocId, child.displayName) {}
      }
      return
    }

    val createdFile =
      safHelper.createDocument(
        targetParentUri,
        targetTreeUri,
        targetParentDocId,
        finalName,
        isDirectory = false,
      )
    val input =
      if (sourceItem.isSaf) {
        safHelper.openInputStream(sourceItem.path)
      } else {
        FileInputStream(File(sourceItem.path))
      }
    input.use { inStream ->
      safHelper.openOutputStream(createdFile.path, "w").use { outStream ->
        safHelper.copyStreamWithProgress(
          inStream,
          outStream,
          sourceItem.sizeBytes ?: -1L,
          onProgress,
        )
      }
    }
  }

  private fun copySafToLocal(
    sourceItem: StorageItem,
    destFile: File,
    onProgress: (Float?) -> Unit,
  ) {
    if (sourceItem.isDirectory) {
      onProgress(null)
      if (!destFile.exists() && !destFile.mkdirs()) {
        throw IOException("コピー先フォルダを作成できませんでした: ${destFile.name}")
      }
      val children = queryDirectoryInternal(sourceItem.path)
      for (child in children) {
        copySafToLocal(child, File(destFile, child.displayName)) {}
      }
      return
    }

    safHelper.openInputStream(sourceItem.path).use { inStream ->
      FileOutputStream(destFile).use { outStream ->
        safHelper.copyStreamWithProgress(
          inStream,
          outStream,
          sourceItem.sizeBytes ?: -1L,
          onProgress,
        )
      }
    }
  }

  private fun isIntoSelfOrDescendant(sourceDir: StorageItem, targetNode: BreadcrumbNode): Boolean {
    if (sourceDir.path == targetNode.path) return true
    if (!sourceDir.isSaf && !targetNode.isSaf) {
      val srcCanon = runCatching { File(sourceDir.path).canonicalPath }.getOrDefault(sourceDir.path)
      val dstCanon = runCatching { File(targetNode.path).canonicalPath }.getOrDefault(targetNode.path)
      return dstCanon == srcCanon || dstCanon.startsWith("$srcCanon${File.separator}")
    }
    return false
  }

  private fun queryDirectoryInternal(directoryPath: String): List<StorageItem> {
    if (directoryPath.startsWith("content://")) {
      val (treeUri, docId) = safHelper.parseSafContext(directoryPath)
        ?: throw IllegalStateException("外部ストレージのURIを解析できませんでした")
      return safHelper.listChildren(directoryPath, treeUri, docId)
    }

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

  private suspend fun scanAllAccessibleFiles(): List<StorageItem> {
    val roots = getStorageRoots().filter { !it.isSaf }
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

  override suspend fun refreshExistingItem(item: StorageItem): StorageItem? =
    withContext(Dispatchers.IO) {
      if (item.isSaf) {
        val uri = runCatching { Uri.parse(item.path) }.getOrNull() ?: return@withContext null
        val exists =
          runCatching {
            context.contentResolver
              .query(
                uri,
                arrayOf(android.provider.DocumentsContract.Document.COLUMN_DOCUMENT_ID),
                null,
                null,
                null,
              )
              ?.use { it.moveToFirst() }
              ?: false
          }.getOrDefault(false)
        if (exists) item else null
      } else {
        val file = File(item.path)
        if (!file.exists()) {
          null
        } else {
          fileToStorageItem(file, file.parent ?: item.parentPath)
        }
      }
    }

  private fun fileToStorageItem(file: File, parentPath: String): StorageItem {
    val isDir = file.isDirectory
    val ext = FileFormatUtils.extractExtension(file.name, isDir)
    val mime = if (isDir) "inode/directory" else SafStorageHelper.resolveMimeType(ext)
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

  private fun queryStatFs(path: String): Pair<Long?, Long?> {
    return runCatching {
      val stat = StatFs(path)
      val total = stat.totalBytes.takeIf { it > 0L }
      val avail = stat.availableBytes.takeIf { it >= 0L }
      total to avail
    }.getOrDefault(null to null)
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
