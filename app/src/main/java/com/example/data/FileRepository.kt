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
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

  suspend fun scanCategorySummary(
    includeSystemApps: Boolean,
    showHiddenFolders: Boolean,
  ): Result<Map<ManagementCategory, Int>> = scanCategorySummary(includeSystemApps)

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

  fun invalidateCaches(
    filesChanged: Boolean = false,
    trashChanged: Boolean = false,
    appsChanged: Boolean = false,
    analysisChanged: Boolean = false,
    forceAll: Boolean = false,
  ) {}

  suspend fun compressItemsToArchive(
    items: List<StorageItem>,
    targetParentNode: BreadcrumbNode,
    archiveBaseName: String,
    format: ArchiveFormat = ArchiveFormat.ZIP,
    password: String? = null,
    encryptionMode: ZipEncryptionMode = ZipEncryptionMode.AES_256,
  ): Result<StorageItem> = Result.failure(UnsupportedOperationException("Not implemented"))

  suspend fun extractZipArchive(
    archiveItem: StorageItem,
    targetEntry: ZipArchiveEntryItem? = null,
    createSubfolder: Boolean = true,
    customFolderName: String? = null,
    password: String? = null,
  ): Result<Pair<Int, String>> = Result.failure(UnsupportedOperationException("Not implemented"))

  suspend fun canEditZip(archiveItem: StorageItem): Boolean = false

  suspend fun addUrisToZip(
    archiveItem: StorageItem,
    uris: List<Uri>,
    targetZipDir: String,
    charsetName: String,
  ): Result<StorageItem> = Result.failure(UnsupportedOperationException("Not implemented"))

  suspend fun createZipFolder(
    archiveItem: StorageItem,
    parentZipDir: String,
    folderName: String,
    charsetName: String,
  ): Result<StorageItem> = Result.failure(UnsupportedOperationException("Not implemented"))

  suspend fun renameZipEntry(
    archiveItem: StorageItem,
    entry: ZipArchiveEntryItem,
    newName: String,
    charsetName: String,
  ): Result<StorageItem> = Result.failure(UnsupportedOperationException("Not implemented"))

  suspend fun deleteZipEntry(
    archiveItem: StorageItem,
    entry: ZipArchiveEntryItem,
    charsetName: String,
  ): Result<StorageItem> = Result.failure(UnsupportedOperationException("Not implemented"))

  suspend fun resolveItemsFromUris(uris: List<Uri>): List<StorageItem> = emptyList()

  suspend fun convertFiles(
    items: List<StorageItem>,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
    onProgress: (ConversionProgress) -> Unit = {},
  ): Result<ConversionBatchResult> = Result.failure(UnsupportedOperationException("Not implemented"))

  suspend fun searchInDirectory(directoryPath: String, query: String): Result<List<StorageItem>> =
    runCatching {
      val trimmed = query.trim()
      if (trimmed.isEmpty()) return@runCatching emptyList()
      val results = mutableListOf<StorageItem>()

      val roots = runCatching { getStorageRoots() }.getOrElse { emptyList() }
      val isStorageRoot = roots.any { it.path == directoryPath }
      if (!isStorageRoot) {
        val normalizedDir = directoryPath.trimEnd('/')
        val parentGuess = normalizedDir.substringBeforeLast('/', "")
        val fromParent =
          if (parentGuess.isNotEmpty()) {
            runCatching { listChildren(parentGuess).getOrNull() }.getOrNull()
              ?.firstOrNull { it.path == directoryPath }
          } else {
            null
          }
        val selfItem =
          fromParent
            ?: StorageItem(
              path = directoryPath,
              parentPath = parentGuess,
              displayName = normalizedDir.substringAfterLast('/').ifBlank { directoryPath },
              extension = null,
              mimeType = "inode/directory",
              sizeBytes = null,
              lastModifiedMillis = null,
              isDirectory = true,
            )
        if (FileFormatUtils.matchesSearchQuery(selfItem, trimmed)) {
          results.add(selfItem)
        }
      }

      val visited = mutableSetOf<String>()
      val queue = ArrayDeque<String>()
      queue.addLast(directoryPath)
      while (queue.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val dirPath = queue.removeFirst()
        if (!visited.add(dirPath)) continue
        val children = listChildren(dirPath).getOrElse { emptyList() }
        for (child in children) {
          if (FileFormatUtils.matchesSearchQuery(child, trimmed)) {
            results.add(child)
          }
          if (child.isDirectory) {
            queue.addLast(child.path)
          }
        }
      }
      results.distinctBy { it.path }
    }

  suspend fun searchAllStorage(query: String): Result<List<StorageItem>> =
    runCatching {
      val trimmed = query.trim()
      if (trimmed.isEmpty()) return@runCatching emptyList()
      val roots = getStorageRoots()
      val results = mutableListOf<StorageItem>()
      val visited = mutableSetOf<String>()
      val queue = ArrayDeque<String>()
      roots.forEach { queue.addLast(it.path) }
      while (queue.isNotEmpty()) {
        currentCoroutineContext().ensureActive()
        val dirPath = queue.removeFirst()
        if (!visited.add(dirPath)) continue
        val children = listChildren(dirPath).getOrElse { emptyList() }
        for (child in children) {
          if (FileFormatUtils.matchesSearchQuery(child, trimmed)) {
            results.add(child)
          }
          if (child.isDirectory) {
            queue.addLast(child.path)
          }
        }
      }
      results.distinctBy { it.path }
    }
}

class AllFilesRepository(
  private val context: Context,
) : FileRepository {

  private val safHelper = SafStorageHelper(context)
  private val trashHelper = TrashStorageHelper(context, safHelper)
  private val scanCache = StorageScanCache()

  override fun invalidateCaches(
    filesChanged: Boolean,
    trashChanged: Boolean,
    appsChanged: Boolean,
    analysisChanged: Boolean,
    forceAll: Boolean,
  ) {
    scanCache.invalidate(
      filesChanged = filesChanged,
      trashChanged = trashChanged,
      appsChanged = appsChanged,
      analysisChanged = analysisChanged,
      forceAll = forceAll,
    )
  }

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
        .onSuccess { scanCache.invalidate(forceAll = true) }
    }

  override suspend fun releaseSafTree(treeUriString: String): Result<Unit> =
    withContext(Dispatchers.IO) {
      runCatching { safHelper.releaseTreePermission(treeUriString) }
        .onSuccess { scanCache.invalidate(forceAll = true) }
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
        when {
          item.isSaf -> {
            val createdMillis = safHelper.queryExifCreatedMillis(item.path, item.mimeType)
            val extra = FileMetadataExtractor.extractForSaf(context, item, safHelper)
            FileDetailsInfo(
              item = item,
              locationPath = item.parentPath,
              createdMillis = createdMillis,
              lastModifiedMillis = item.lastModifiedMillis,
              extraMetadata = extra,
            )
          }
          else -> {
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
        scanCache.invalidate(filesChanged = true)
        MoveResult.Success(finalName, targetNode.displayName)
      } catch (ce: CancellationException) {
        throw ce
      } catch (se: SecurityException) {
        MoveResult.Failure("権限エラー: ${se.localizedMessage ?: "アクセス権限がありません"}", errorCause = se)
      } catch (e: Exception) {
        MoveResult.Failure(e.localizedMessage ?: "予期しないエラーが発生しました", errorCause = e)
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
          scanCache.invalidate(filesChanged = true)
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
        scanCache.invalidate(filesChanged = true)
        RenameResult.Success(fileToStorageItem(dest, item.parentPath))
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        RenameResult.Failure(e.localizedMessage ?: "名前の変更に失敗しました", errorCause = e)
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
          scanCache.invalidate(filesChanged = true)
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
        scanCache.invalidate(filesChanged = true)
        CreateEntryResult.Success(fileToStorageItem(target, parentNode.path))
      } catch (ce: CancellationException) {
        throw ce
      } catch (e: Exception) {
        CreateEntryResult.Failure(e.localizedMessage ?: "作成中にエラーが発生しました", errorCause = e)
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
          readLocalFileBytes(File(item.path), maxBytes)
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
        Unit
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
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
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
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
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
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
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
    }

  override suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult =
    withContext(Dispatchers.IO) {
      trashHelper.moveToTrash(items).also { res ->
        if (res.succeededCount > 0) {
          scanCache.invalidate(filesChanged = true, trashChanged = true)
        }
      }
    }

  override suspend fun listTrashItems(): Result<List<TrashedEntry>> =
    withContext(Dispatchers.IO) {
      runCatching { scanCache.getOrLoadTrash { trashHelper.listTrashItems() } }
    }

  override suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
    withContext(Dispatchers.IO) {
      trashHelper.restoreTrashItems(entries).also { res ->
        if (res.succeededCount > 0) {
          scanCache.invalidate(filesChanged = true, trashChanged = true)
        }
      }
    }

  override suspend fun permanentlyDeleteTrashItems(
    entries: List<TrashedEntry>,
  ): BatchOperationResult =
    withContext(Dispatchers.IO) {
      trashHelper.permanentlyDeleteTrashItems(entries).also { res ->
        if (res.succeededCount > 0) {
          scanCache.invalidate(trashChanged = true)
        }
      }
    }

  override suspend fun scanCategorySummary(
    includeSystemApps: Boolean,
  ): Result<Map<ManagementCategory, Int>> =
    scanCategorySummary(includeSystemApps = includeSystemApps, showHiddenFolders = false)

  override suspend fun scanCategorySummary(
    includeSystemApps: Boolean,
    showHiddenFolders: Boolean,
  ): Result<Map<ManagementCategory, Int>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val counts = ManagementCategory.entries.associateWith { 0 }.toMutableMap()
        counts[ManagementCategory.TRASH] =
          scanCache.peekTrashCount() ?: trashHelper.countTrashItems()
        counts[ManagementCategory.APPS] =
          scanCache.peekInstalledAppCount(includeSystemApps)
            ?: InstalledAppsHelper.countInstalledApps(context, includeSystemApps)

        if (hasAllFilesAccess()) {
          val allFiles = scanCache.getOrScanAllFiles { scanAllAccessibleFiles() }
          val visibleFiles = FileFormatUtils.filterHiddenFolders(allFiles, showHiddenFolders)
          val downloadRoots = resolveDownloadRootPaths()
          for (file in visibleFiles) {
            val cat = FileFormatUtils.mapToManagementCategory(file)
            counts[cat] = (counts[cat] ?: 0) + 1
            if (FileFormatUtils.isInDownloadFolder(file.parentPath, downloadRoots)) {
              counts[ManagementCategory.DOWNLOADS] = (counts[ManagementCategory.DOWNLOADS] ?: 0) + 1
            }
          }
          counts[ManagementCategory.RECENT] = minOf(visibleFiles.size, 100)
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
        val allFiles = scanCache.getOrScanAllFiles { scanAllAccessibleFiles() }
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
      runCatching {
        scanCache.getOrLoadInstalledApps(includeSystemApps) {
          InstalledAppsHelper.listInstalledApps(context, includeSystemApps)
        }
      }
    }

  override suspend fun analyzeStorage(): Result<StorageAnalysisReport> =
    withContext(Dispatchers.IO) {
      runCatching {
        scanCache.getOrAnalyzeStorage {
          val localRoots = getStorageRoots().filter { !it.isSaf }
          val primaryTotals = InstalledAppsHelper.queryPrimaryVolumeStorageTotals(context)
          var usedPrimaryOverride = false
          val totalBytes =
            localRoots.sumOf { root ->
              val t =
                if (!usedPrimaryOverride && root.kind == StorageKind.INTERNAL && primaryTotals.first != null) {
                  usedPrimaryOverride = true
                  primaryTotals.first
                } else {
                  root.totalBytes
                }
              (t ?: 0L).coerceAtLeast(0L)
            }
          var usedPrimaryAvailOverride = false
          val availableBytes =
            localRoots.sumOf { root ->
              val a =
                if (!usedPrimaryAvailOverride && root.kind == StorageKind.INTERNAL && primaryTotals.second != null) {
                  usedPrimaryAvailOverride = true
                  primaryTotals.second
                } else {
                  root.availableBytes
                }
              (a ?: 0L).coerceAtLeast(0L)
            }
          val allFiles =
            if (hasAllFilesAccess()) {
              scanCache.getOrScanAllFiles { scanAllAccessibleFiles() }
            } else {
              emptyList()
            }
          val installedApps =
            scanCache.getOrLoadInstalledApps(includeSystemApps = true) {
              InstalledAppsHelper.listInstalledApps(context, includeSystemApps = true)
            }
          val (trashCount, trashBytes) = trashHelper.getTrashStats()
          val hasUsageStats = InstalledAppsHelper.hasUsageStatsPermission(context)
          StorageAnalyzer.buildReport(
            totalBytes = totalBytes,
            availableBytes = availableBytes,
            files = allFiles,
            installedApps = installedApps,
            trashBytes = trashBytes,
            trashCount = trashCount,
            hasUsageStatsPermission = hasUsageStats,
          )
        }
      }
    }

  override suspend fun compressItemsToArchive(
    items: List<StorageItem>,
    targetParentNode: BreadcrumbNode,
    archiveBaseName: String,
    format: ArchiveFormat,
    password: String?,
    encryptionMode: ZipEncryptionMode,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (items.isEmpty()) throw IllegalArgumentException("圧縮する項目が選択されていません")
        val cleanBase =
          archiveBaseName
            .trim()
            .let { raw ->
              val suffix = ".${format.extension}"
              if (raw.endsWith(suffix, ignoreCase = true)) {
                raw.dropLast(suffix.length).trim()
              } else {
                raw
              }
            }
        val desiredName = "$cleanBase.${format.extension}"
        val nameErr = FileFormatUtils.validateEntryName(desiredName)
        if (cleanBase.isEmpty() || nameErr != null) {
          throw IllegalArgumentException(nameErr ?: "アーカイブ名を入力してください")
        }

        val listChildrenFn: (StorageItem) -> List<StorageItem> = { dirItem ->
          queryDirectoryInternal(dirItem.path)
        }
        val openStreamFn: (StorageItem) -> java.io.InputStream = { src ->
          if (src.isSaf) safHelper.openInputStream(src.path) else FileInputStream(File(src.path))
        }

        if (targetParentNode.isSaf) {
          val existingNames = queryDirectoryInternal(targetParentNode.path).map { it.displayName }.toSet()
          val uniqueName = FileFormatUtils.generateUniqueFileName(desiredName, existingNames)
          val treeUri = targetParentNode.safTreeUri
            ?: throw IOException("保存先のSAFストレージ情報が不足しています")
          val parentDocId = targetParentNode.safDocumentId
            ?: safHelper.parseSafContext(targetParentNode.path)?.second
            ?: throw IOException("保存先フォルダIDを取得できませんでした")

          val tempArchive =
            File.createTempFile("locus_compress_", ".${format.extension}", context.cacheDir)
          try {
            ZipArchiveHelper.createLocalArchive(
              items = items,
              destFile = tempArchive,
              format = format,
              listChildren = listChildrenFn,
              openInputStream = openStreamFn,
              password = password,
              encryptionMode = encryptionMode,
            )
            val created =
              safHelper.createDocument(
                parentUriString = targetParentNode.path,
                treeUriString = treeUri,
                parentDocId = parentDocId,
                name = uniqueName,
                isDirectory = false,
              )
            FileInputStream(tempArchive).use { input ->
              safHelper.openOutputStream(created.path, "w").use { out ->
                safHelper.copyStreamWithProgress(input, out, tempArchive.length()) {}
              }
            }
            created.copy(
              sizeBytes = tempArchive.length(),
              lastModifiedMillis = System.currentTimeMillis(),
            )
          } finally {
            runCatching { if (tempArchive.exists()) tempArchive.delete() }
          }
        } else {
          val targetDir = File(targetParentNode.path)
          if (!targetDir.exists() || !targetDir.isDirectory) {
            throw IOException("保存先フォルダが見つかりません")
          }
          val existingNames = targetDir.list()?.toSet().orEmpty()
          val uniqueName = FileFormatUtils.generateUniqueFileName(desiredName, existingNames)
          val destFile = File(targetDir, uniqueName)
          ZipArchiveHelper.createLocalArchive(
            items = items,
            destFile = destFile,
            format = format,
            listChildren = listChildrenFn,
            openInputStream = openStreamFn,
            password = password,
            encryptionMode = encryptionMode,
          )
          fileToStorageItem(destFile, targetParentNode.path)
        }
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
    }

  override suspend fun extractZipArchive(
    archiveItem: StorageItem,
    targetEntry: ZipArchiveEntryItem?,
    createSubfolder: Boolean,
    customFolderName: String?,
    password: String?,
  ): Result<Pair<Int, String>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val parentPath =
          archiveItem.parentPath.ifBlank {
            if (!archiveItem.isSaf) {
              File(archiveItem.path).parent.orEmpty()
            } else {
              ""
            }
          }
        if (parentPath.isBlank()) {
          throw IOException("展開先フォルダを特定できませんでした")
        }

        val defaultFolderStem =
          when {
            targetEntry != null && targetEntry.isDirectory -> targetEntry.name
            targetEntry != null -> targetEntry.name.substringBeforeLast('.').ifBlank { targetEntry.name }
            else -> ZipArchiveHelper.stripArchiveExtension(archiveItem.displayName)
          }
        val requestedFolderName =
          customFolderName?.trim()?.takeIf { it.isNotEmpty() } ?: defaultFolderStem
        if (createSubfolder) {
          val err = FileFormatUtils.validateEntryName(requestedFolderName)
          if (err != null) throw IllegalArgumentException(err)
        }

        if (!parentPath.startsWith("content://")) {
          if (!hasAllFilesAccess()) {
            throw SecurityException("全ファイルへのアクセス権限がありません")
          }
          val parentDir = File(parentPath)
          if (!parentDir.exists() || !parentDir.isDirectory) {
            throw IOException("展開先フォルダが見つかりません")
          }
          if (createSubfolder) {
            val existing = parentDir.list()?.toSet().orEmpty()
            val uniqueFolder = FileFormatUtils.generateUniqueFileName(requestedFolderName, existing)
            val destDir = File(parentDir, uniqueFolder)
            val count =
              ZipArchiveHelper.extractZipToLocalDirectory(
                context = context,
                archiveItem = archiveItem,
                destDir = destDir,
                targetEntry = targetEntry,
                charsetName = null,
                password = password,
              )
            count to destDir.name
          } else {
            val count =
              ZipArchiveHelper.extractZipToLocalDirectory(
                context = context,
                archiveItem = archiveItem,
                destDir = parentDir,
                targetEntry = targetEntry,
                charsetName = null,
                password = password,
              )
            count to parentDir.name.ifBlank { parentDir.absolutePath }
          }
        } else {
          val (treeUri, parentDocId) =
            safHelper.parseSafContext(parentPath)
              ?: throw IOException("外部ストレージの展開先URIを解析できませんでした")
          val tempExtractRoot =
            File(context.cacheDir, "locus_extract_${System.currentTimeMillis()}").apply { mkdirs() }
          try {
            val count =
              ZipArchiveHelper.extractZipToLocalDirectory(
                context = context,
                archiveItem = archiveItem,
                destDir = tempExtractRoot,
                targetEntry = targetEntry,
                charsetName = null,
                password = password,
              )
            val existingNames = queryDirectoryInternal(parentPath).map { it.displayName }.toMutableSet()
            if (createSubfolder) {
              val uniqueFolder =
                FileFormatUtils.generateUniqueFileName(requestedFolderName, existingNames)
              val createdRoot =
                safHelper.createDocument(
                  parentUriString = parentPath,
                  treeUriString = treeUri.toString(),
                  parentDocId = parentDocId,
                  name = uniqueFolder,
                  isDirectory = true,
                )
              val rootDocId =
                createdRoot.safDocumentId
                  ?: throw IOException("展開先フォルダIDを取得できませんでした")
              tempExtractRoot.listFiles()?.forEach { child ->
                copyLocalFileOrDirToSaf(child, createdRoot.path, treeUri.toString(), rootDocId, child.name)
              }
              count to uniqueFolder
            } else {
              tempExtractRoot.listFiles()?.forEach { child ->
                val safeName = FileFormatUtils.generateUniqueFileName(child.name, existingNames)
                existingNames.add(safeName)
                copyLocalFileOrDirToSaf(child, parentPath, treeUri.toString(), parentDocId, safeName)
              }
              count to "外部ストレージ"
            }
          } finally {
            runCatching { tempExtractRoot.deleteRecursively() }
          }
        }
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
    }

  override suspend fun canEditZip(archiveItem: StorageItem): Boolean =
    withContext(Dispatchers.IO) { ZipArchiveHelper.canEditZip(context, archiveItem, safHelper) }

  override suspend fun addUrisToZip(
    archiveItem: StorageItem,
    uris: List<Uri>,
    targetZipDir: String,
    charsetName: String,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!ZipArchiveHelper.canEditZip(context, archiveItem, safHelper)) {
          throw SecurityException("このZIPファイルは編集できません")
        }
        val sources =
          uris.mapNotNull { uri ->
            val (displayName, modifiedMillis) = resolveUriNameAndTimestamp(uri)
            ZipEntryStreamSource(
              name = displayName,
              lastModifiedMillis = modifiedMillis,
              openStream = {
                context.contentResolver.openInputStream(uri)
                  ?: throw IOException("選択されたファイルを開けませんでした: $displayName")
              },
            )
          }
        ZipArchiveHelper.addStreamsToZip(
          context = context,
          archiveItem = archiveItem,
          targetZipDir = targetZipDir,
          additions = sources,
          charsetName = charsetName,
          safHelper = safHelper,
        )
        refreshExistingItem(archiveItem) ?: archiveItem
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
    }

  override suspend fun createZipFolder(
    archiveItem: StorageItem,
    parentZipDir: String,
    folderName: String,
    charsetName: String,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!ZipArchiveHelper.canEditZip(context, archiveItem, safHelper)) {
          throw SecurityException("このZIPファイルは編集できません")
        }
        ZipArchiveHelper.createFolderInZip(
          context = context,
          archiveItem = archiveItem,
          parentZipDir = parentZipDir,
          folderName = folderName,
          charsetName = charsetName,
          safHelper = safHelper,
        )
        refreshExistingItem(archiveItem) ?: archiveItem
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
    }

  override suspend fun renameZipEntry(
    archiveItem: StorageItem,
    entry: ZipArchiveEntryItem,
    newName: String,
    charsetName: String,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!ZipArchiveHelper.canEditZip(context, archiveItem, safHelper)) {
          throw SecurityException("このZIPファイルは編集できません")
        }
        ZipArchiveHelper.renameZipEntry(
          context = context,
          archiveItem = archiveItem,
          entry = entry,
          newName = newName,
          charsetName = charsetName,
          safHelper = safHelper,
        )
        refreshExistingItem(archiveItem) ?: archiveItem
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
    }

  override suspend fun deleteZipEntry(
    archiveItem: StorageItem,
    entry: ZipArchiveEntryItem,
    charsetName: String,
  ): Result<StorageItem> =
    withContext(Dispatchers.IO) {
      runCatching {
        if (!ZipArchiveHelper.canEditZip(context, archiveItem, safHelper)) {
          throw SecurityException("このZIPファイルは編集できません")
        }
        ZipArchiveHelper.deleteZipEntry(
          context = context,
          archiveItem = archiveItem,
          entry = entry,
          charsetName = charsetName,
          safHelper = safHelper,
        )
        refreshExistingItem(archiveItem) ?: archiveItem
      }.onSuccess { scanCache.invalidate(filesChanged = true) }
    }

  override suspend fun resolveItemsFromUris(uris: List<Uri>): List<StorageItem> =
    withContext(Dispatchers.IO) {
      FileConversionCoordinator.resolveStorageItemsFromUris(context, uris)
    }

  override suspend fun convertFiles(
    items: List<StorageItem>,
    targetFormat: ConversionTargetFormat,
    options: ConversionOptions,
    onProgress: (ConversionProgress) -> Unit,
  ): Result<ConversionBatchResult> =
    withContext(Dispatchers.IO) {
      runCatching {
        FileConversionCoordinator.convertFiles(
          context = context,
          safHelper = safHelper,
          hasAllFilesAccess = hasAllFilesAccess(),
          listSafDirectoryNames = { parentUri ->
            runCatching {
              queryDirectoryInternal(parentUri).map { it.displayName }.toSet()
            }.getOrDefault(emptySet())
          },
          items = items,
          targetFormat = targetFormat,
          options = options,
          onProgress = onProgress,
        )
      }.onSuccess { res ->
        if (res.succeededCount > 0) {
          scanCache.invalidate(filesChanged = true)
        }
      }
    }

  private fun copyLocalFileOrDirToSaf(
    source: File,
    targetParentUri: String,
    targetTreeUri: String,
    targetParentDocId: String,
    targetName: String,
  ) {
    if (source.isDirectory) {
      val createdDir =
        safHelper.createDocument(
          parentUriString = targetParentUri,
          treeUriString = targetTreeUri,
          parentDocId = targetParentDocId,
          name = targetName,
          isDirectory = true,
        )
      val dirDocId =
        createdDir.safDocumentId
          ?: throw IOException("展開先フォルダIDを取得できませんでした")
      source.listFiles()?.forEach { child ->
        copyLocalFileOrDirToSaf(child, createdDir.path, targetTreeUri, dirDocId, child.name)
      }
    } else {
      val createdFile =
        safHelper.createDocument(
          parentUriString = targetParentUri,
          treeUriString = targetTreeUri,
          parentDocId = targetParentDocId,
          name = targetName,
          isDirectory = false,
        )
      FileInputStream(source).use { inStream ->
        safHelper.openOutputStream(createdFile.path, "w").use { outStream ->
          safHelper.copyStreamWithProgress(inStream, outStream, source.length()) {}
        }
      }
    }
  }

  private fun resolveUriNameAndTimestamp(uri: Uri): Pair<String, Long?> {
    var name: String? = null
    var lastModified: Long? = null
    runCatching {
      context.contentResolver
        .query(
          uri,
          arrayOf(OpenableColumns.DISPLAY_NAME, DocumentsContract.Document.COLUMN_LAST_MODIFIED),
          null,
          null,
          null,
        )
        ?.use { cursor ->
          if (cursor.moveToFirst()) {
            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
              name = cursor.getString(nameIdx)
            }
            val modIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            if (modIdx >= 0 && !cursor.isNull(modIdx)) {
              lastModified = cursor.getLong(modIdx).takeIf { it > 0L }
            }
          }
        }
    }
    val resolvedName =
      name?.takeIf { it.isNotBlank() }
        ?: safHelper.queryDisplayName(uri)
        ?: uri.lastPathSegment?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
        ?: "file_${System.currentTimeMillis()}"
    return resolvedName to lastModified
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
    } catch (ce: CancellationException) {
      runCatching { if (writeTargetFile.exists()) writeTargetFile.delete() }
      throw ce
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

  private suspend fun copyAnyToSaf(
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

  private suspend fun copySafToLocal(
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

  private fun readLocalFileBytes(file: File, maxBytes: Int): Pair<ByteArray, Boolean> {
    if (!file.exists() || !file.canRead()) {
      throw IOException("ファイルを読み込めません")
    }
    return FileInputStream(file).use { input ->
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

  private fun isIntoSelfOrDescendant(
    sourceDir: StorageItem,
    targetNode: BreadcrumbNode,
  ): Boolean {
    if (sourceDir.path == targetNode.path) return true
    if (sourceDir.isSaf && targetNode.isSaf && sourceDir.safTreeUri == targetNode.safTreeUri) {
      val srcDocId = sourceDir.safDocumentId ?: safHelper.parseSafContext(sourceDir.path)?.second
      val dstDocId = targetNode.safDocumentId ?: safHelper.parseSafContext(targetNode.path)?.second
      if (srcDocId != null && dstDocId != null) {
        if (dstDocId == srcDocId || dstDocId.startsWith("$srcDocId/")) return true
      }
      return false
    }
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
    val excludedDirs =
      roots.flatMap { root ->
        val rootCanon =
          runCatching { File(root.path).canonicalPath }.getOrNull()?.trimEnd(File.separatorChar)
        if (rootCanon == null) {
          emptyList()
        } else {
          listOf(
            "$rootCanon${File.separator}Android${File.separator}data",
            "$rootCanon${File.separator}Android${File.separator}obb",
          )
        }
      }

    val stack = ArrayDeque<File>()
    roots.forEach { stack.addLast(File(it.path)) }

    while (stack.isNotEmpty()) {
      currentCoroutineContext().ensureActive()
      val dir = stack.removeLast()
      val canonical = runCatching { dir.canonicalPath }.getOrNull()?.trimEnd(File.separatorChar) ?: continue
      if (!visitedCanonical.add(canonical)) continue
      if (excludedDirs.any { ex -> canonical == ex || canonical.startsWith("$ex${File.separator}") }) {
        continue
      }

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

  override suspend fun searchInDirectory(
    directoryPath: String,
    query: String,
  ): Result<List<StorageItem>> =
    withContext(Dispatchers.IO) {
      runCatching {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@runCatching emptyList()

        val roots = runCatching { getStorageRoots() }.getOrElse { emptyList() }

        if (directoryPath.startsWith("content://")) {
          val isSafRoot = roots.any { it.isSaf && it.path == directoryPath }
          return@runCatching searchSafDirectoryRecursive(
            startUriString = directoryPath,
            query = trimmed,
            throwOnRootFailure = true,
            includeStartFolder = !isSafRoot,
          )
        }

        if (!hasAllFilesAccess()) {
          throw SecurityException("全ファイルへのアクセス権限がありません")
        }

        val baseCanon =
          runCatching { File(directoryPath).canonicalPath }.getOrDefault(directoryPath).trimEnd(File.separatorChar)
        val isLocalRoot =
          roots.any { !it.isSaf && runCatching { File(it.path).canonicalPath }.getOrDefault(it.path).trimEnd(File.separatorChar) == baseCanon }

        val visitedCanonical = mutableSetOf<String>()
        searchLocalDirectoryRecursive(
          directoryPath = directoryPath,
          query = trimmed,
          visitedCanonical = visitedCanonical,
          throwOnRootFailure = true,
          includeStartFolder = !isLocalRoot,
        )
      }
    }

  override suspend fun searchAllStorage(query: String): Result<List<StorageItem>> =
    withContext(Dispatchers.IO) {
      try {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return@withContext Result.success(emptyList())

        val roots = getStorageRoots()
        val results = mutableListOf<StorageItem>()
        val visitedCanonical = mutableSetOf<String>()

        for (root in roots) {
          currentCoroutineContext().ensureActive()
          when {
            root.isSaf -> {
              try {
                results.addAll(
                  searchSafDirectoryRecursive(
                    startUriString = root.path,
                    query = trimmed,
                    throwOnRootFailure = false,
                    includeStartFolder = false,
                  ),
                )
              } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
              } catch (_: Exception) {
                // Skip unreadable root while keeping results from other roots.
              }
            }
            hasAllFilesAccess() -> {
              try {
                results.addAll(
                  searchLocalDirectoryRecursive(
                    directoryPath = root.path,
                    query = trimmed,
                    visitedCanonical = visitedCanonical,
                    throwOnRootFailure = false,
                    includeStartFolder = false,
                  ),
                )
              } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
              } catch (_: Exception) {
                // Skip unreadable root while keeping results from other roots.
              }
            }
          }
        }
        Result.success(results.distinctBy { it.path })
      } catch (ce: kotlinx.coroutines.CancellationException) {
        throw ce
      } catch (e: Exception) {
        Result.failure(e)
      }
    }

  private suspend fun searchLocalDirectoryRecursive(
    directoryPath: String,
    query: String,
    visitedCanonical: MutableSet<String>,
    throwOnRootFailure: Boolean,
    includeStartFolder: Boolean = false,
  ): List<StorageItem> {
    val baseDir = File(directoryPath)
    if (!baseDir.exists() || !baseDir.isDirectory) {
      if (throwOnRootFailure) throw IllegalStateException("フォルダが存在しません")
      return emptyList()
    }
    val baseCanon =
      runCatching { baseDir.canonicalPath }.getOrDefault(baseDir.absolutePath).trimEnd(File.separatorChar)
    val androidDataMarker = "${File.separator}Android${File.separator}data"
    val androidObbMarker = "${File.separator}Android${File.separator}obb"
    val skipProtectedAndroidDirs =
      !baseCanon.contains(androidDataMarker) && !baseCanon.contains(androidObbMarker)

    val results = mutableListOf<StorageItem>()
    if (includeStartFolder && baseDir.name != "locus_trash" && baseDir.name != ".Trash") {
      val baseItem = fileToStorageItem(baseDir, baseDir.parent ?: baseDir.absolutePath)
      if (FileFormatUtils.matchesSearchQuery(baseItem, query)) {
        results.add(baseItem)
      }
    }

    val stack = ArrayDeque<File>()
    stack.addLast(baseDir)

    while (stack.isNotEmpty()) {
      currentCoroutineContext().ensureActive()
      val dir = stack.removeLast()
      val dirCanon = runCatching { dir.canonicalPath }.getOrNull()?.trimEnd(File.separatorChar) ?: continue
      if (!visitedCanonical.add(dirCanon)) continue
      val isWithinBase =
        dirCanon == baseCanon || dirCanon.startsWith("$baseCanon${File.separator}")
      if (!isWithinBase) continue
      if (skipProtectedAndroidDirs &&
        (dirCanon.contains(androidDataMarker) || dirCanon.contains(androidObbMarker))
      ) {
        continue
      }

      val children = dir.listFiles()
      if (children == null) {
        if (throwOnRootFailure && dirCanon == baseCanon) {
          throw SecurityException("Androidのシステム保護によりこのフォルダにはアクセスできません")
        }
        continue
      }

      for (child in children) {
        currentCoroutineContext().ensureActive()
        if (child.isDirectory && (child.name == "locus_trash" || child.name == ".Trash")) {
          continue
        }
        val childCanon =
          runCatching { child.canonicalPath }.getOrDefault(child.absolutePath).trimEnd(File.separatorChar)
        if (childCanon == baseCanon || !childCanon.startsWith("$baseCanon${File.separator}")) {
          continue
        }
        val item = fileToStorageItem(child, dir.absolutePath)
        if (FileFormatUtils.matchesSearchQuery(item, query)) {
          results.add(item)
        }
        if (child.isDirectory) {
          stack.addLast(child)
        }
      }
    }
    return results
  }

  private suspend fun searchSafDirectoryRecursive(
    startUriString: String,
    query: String,
    throwOnRootFailure: Boolean,
    includeStartFolder: Boolean = false,
  ): List<StorageItem> {
    val (treeUri, startDocId) = safHelper.parseSafContext(startUriString)
      ?: if (throwOnRootFailure) {
        throw IllegalStateException("外部ストレージのURIを解析できませんでした")
      } else {
        return emptyList()
      }

    val results = mutableListOf<StorageItem>()
    if (includeStartFolder) {
      val selfItem = safHelper.querySingleDocumentItem(treeUri, startDocId)
      if (selfItem != null &&
        selfItem.displayName != "locus_trash" &&
        selfItem.displayName != ".Trash" &&
        FileFormatUtils.matchesSearchQuery(selfItem, query)
      ) {
        results.add(selfItem)
      }
    }

    val visitedDocIds = mutableSetOf<String>()
    val queue = ArrayDeque<Pair<String, String>>()
    queue.addLast(startUriString to startDocId)

    while (queue.isNotEmpty()) {
      currentCoroutineContext().ensureActive()
      val (parentUri, parentDocId) = queue.removeFirst()
      if (!visitedDocIds.add(parentDocId)) continue

      val childrenResult = runCatching { safHelper.listChildren(parentUri, treeUri, parentDocId) }
      val children =
        childrenResult.getOrElse { err ->
          if (throwOnRootFailure && parentUri == startUriString) throw err
          emptyList()
        }

      for (child in children) {
        currentCoroutineContext().ensureActive()
        if (child.isDirectory && (child.displayName == "locus_trash" || child.displayName == ".Trash")) {
          continue
        }
        if (child.path == startUriString) continue
        if (FileFormatUtils.matchesSearchQuery(child, query)) {
          results.add(child)
        }
        if (child.isDirectory && !child.safDocumentId.isNullOrBlank()) {
          queue.addLast(child.path to child.safDocumentId)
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
          FileFormatUtils.parseExifDateTime(rawDate)
        }.getOrNull()
      if (exifTimestamp != null && exifTimestamp > 0L) return exifTimestamp
    }

    return null
  }
}
