package com.example

import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
import com.example.data.BreadcrumbNode
import com.example.data.ConversionCapabilityAnalyzer
import com.example.data.ConversionSourceCategory
import com.example.data.ConversionTargetFormat
import com.example.data.CreateEntryResult
import com.example.data.CropAspectRatio
import com.example.data.CropDragHandle
import com.example.data.CropGeometryUtils
import com.example.data.CropTransformState
import com.example.data.EditorHistoryState
import com.example.data.EditorStroke
import com.example.data.FileCategory
import com.example.data.FileDetailsInfo
import com.example.data.FileExtraMetadata
import com.example.data.FileFormatUtils
import com.example.data.FileRepository
import com.example.data.FileThumbnailLoader
import com.example.data.FileViewMode
import com.example.data.FreeCornerHandle
import com.example.data.ImageEditorDocumentState
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.MediaConverterEngine
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.NormalizedPoint
import com.example.data.NormalizedRect
import com.example.data.QuadCorners
import com.example.data.RenameResult
import com.example.data.SettingsRepository
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.data.StrokeKind
import com.example.data.TextEncodingUtils
import com.example.data.TransferMode
import com.example.data.TrashedEntry
import com.example.data.UiScalePreset
import com.example.data.UnmountedExternalVolume
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.data.ViewerType
import com.example.data.ZipArchiveHelper
import com.example.media.AudioPlaybackStateHolder
import com.example.ui.ActiveViewerState
import com.example.ui.LocusViewModel
import com.example.ui.MainTab
import com.example.ui.viewers.computeSeekTargetMs
import com.example.ui.viewers.formatPlaybackSpeed
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.charset.Charset
import java.nio.file.Files
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class LocusUnitTest {

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private class FakeSettingsRepository : SettingsRepository {
    private val state = MutableStateFlow(AppSettings())
    override val settingsFlow: Flow<AppSettings> = state

    override suspend fun setThemeMode(mode: AppThemeMode) {
      state.value = state.value.copy(themeMode = mode)
    }

    override suspend fun setUiScalePreset(preset: UiScalePreset) {
      state.value = state.value.copy(uiScalePreset = preset)
    }

    override suspend fun setViewMode(mode: FileViewMode) {
      state.value = state.value.copy(viewMode = mode)
    }

    override suspend fun setImageCategoryViewMode(mode: FileViewMode) {
      state.value = state.value.copy(imageCategoryViewMode = mode)
    }

    override suspend fun setVideoCategoryViewMode(mode: FileViewMode) {
      state.value = state.value.copy(videoCategoryViewMode = mode)
    }

    override suspend fun setOtherCategoryViewMode(mode: FileViewMode) {
      state.value = state.value.copy(otherCategoryViewMode = mode)
    }

    override suspend fun setMediaGridColumns(columns: Int) {
      state.value = state.value.copy(mediaGridColumns = columns)
    }

    override suspend fun setShowExtensions(show: Boolean) {
      state.value = state.value.copy(showExtensions = show)
    }

    override suspend fun setShowSystemApps(show: Boolean) {
      state.value = state.value.copy(showSystemApps = show)
    }

    override suspend fun setVideoLoopEnabled(enabled: Boolean) {
      state.value = state.value.copy(videoLoopEnabled = enabled)
    }

    override suspend fun setVideoSeekSeconds(seconds: Int) {
      state.value = state.value.copy(videoSeekSeconds = seconds)
    }

    override suspend fun setVideoQuality(quality: VideoQualityPreset) {
      state.value = state.value.copy(videoQuality = quality)
    }

    override suspend fun setVideoOrientationMode(mode: VideoOrientationMode) {
      state.value = state.value.copy(videoOrientationMode = mode)
    }

    override suspend fun setSortBy(sortBy: SortBy) {
      state.value = state.value.copy(sortBy = sortBy)
    }

    override suspend fun setSortOrder(sortOrder: SortOrder) {
      state.value = state.value.copy(sortOrder = sortOrder)
    }

    override suspend fun setSort(sortBy: SortBy, sortOrder: SortOrder) {
      state.value = state.value.copy(sortBy = sortBy, sortOrder = sortOrder)
    }
  }

  private class FakeFileRepository(
    var permissionGranted: Boolean = true,
    private val roots: MutableList<StorageRoot> = mutableListOf(),
    val folderItems: MutableMap<String, MutableList<StorageItem>> = mutableMapOf(),
    val fileContents: MutableMap<String, ByteArray> = mutableMapOf(),
    val installedApps: MutableList<InstalledAppInfo> = mutableListOf(),
  ) : FileRepository {

    val trashStore = mutableListOf<TrashedEntry>()
    val unmounted = mutableListOf<UnmountedExternalVolume>()

    override fun hasAllFilesAccess(): Boolean = permissionGranted

    override suspend fun getStorageRoots(): List<StorageRoot> =
      if (permissionGranted) roots.toList() else roots.filter { it.isSaf }

    override suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume> =
      unmounted.toList()

    override suspend fun persistSafTree(treeUriString: String): Result<StorageRoot> {
      val safRoot =
        StorageRoot(
          path = treeUriString,
          displayName = "SD Card",
          kind = StorageKind.SAF_TREE,
          totalBytes = 32_000_000_000L,
          availableBytes = 16_000_000_000L,
          isSaf = true,
          treeUriString = treeUriString,
          rootDocumentId = "primary:",
        )
      roots.add(safRoot)
      folderItems.putIfAbsent(treeUriString, mutableListOf())
      return Result.success(safRoot)
    }

    override suspend fun releaseSafTree(treeUriString: String): Result<Unit> {
      roots.removeAll { it.treeUriString == treeUriString }
      return Result.success(Unit)
    }

    override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> =
      Result.success(folderItems[directoryPath]?.toList().orEmpty())

    override suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>> =
      Result.success(folderItems[directoryPath]?.filter { it.isDirectory }.orEmpty())

    override suspend fun refreshExistingItem(item: StorageItem): StorageItem? =
      folderItems[item.parentPath]?.firstOrNull { it.path == item.path }

    override suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo> =
      Result.success(
        FileDetailsInfo(
          item = item,
          locationPath = item.parentPath,
          createdMillis = null,
          lastModifiedMillis = item.lastModifiedMillis,
        ),
      )

    override suspend fun transferFile(
      item: StorageItem,
      targetNode: BreadcrumbNode,
      mode: TransferMode,
      resolution: MoveConflictResolution,
      onProgress: (Float?) -> Unit,
    ): MoveResult {
      val destList = folderItems.getOrPut(targetNode.path) { mutableListOf() }
      val conflict = destList.firstOrNull { it.displayName == item.displayName }
      if (conflict != null && resolution == MoveConflictResolution.ASK) {
        val suggested =
          FileFormatUtils.generateUniqueFileName(
            item.displayName,
            destList.map { it.displayName }.toSet(),
          )
        return MoveResult.Conflict(conflict.displayName, suggested)
      }
      val finalName =
        if (conflict != null && resolution == MoveConflictResolution.AUTO_RENAME) {
          FileFormatUtils.generateUniqueFileName(
            item.displayName,
            destList.map { it.displayName }.toSet(),
          )
        } else {
          if (conflict != null && resolution == MoveConflictResolution.OVERWRITE) {
            destList.remove(conflict)
          }
          item.displayName
        }

      onProgress(1f)
      val newPath = "${targetNode.path}/$finalName"
      fileContents[item.path]?.let { fileContents[newPath] = it }
      if (mode == TransferMode.MOVE) {
        folderItems[item.parentPath]?.removeAll { it.path == item.path }
        fileContents.remove(item.path)
      }
      destList.add(
        item.copy(
          path = newPath,
          parentPath = targetNode.path,
          displayName = finalName,
          isSaf = targetNode.isSaf,
          safTreeUri = targetNode.safTreeUri,
        ),
      )
      return MoveResult.Success(finalName, targetNode.displayName)
    }

    override suspend fun renameItem(item: StorageItem, newName: String): RenameResult {
      val validation = FileFormatUtils.validateEntryName(newName)
      if (validation != null) return RenameResult.Failure(validation)
      val siblings = folderItems[item.parentPath] ?: return RenameResult.Failure("Not found")
      if (siblings.any { it.path != item.path && it.displayName == newName }) {
        return RenameResult.Failure("同じフォルダ内に「$newName」がすでに存在します")
      }
      val ext = FileFormatUtils.extractExtension(newName, item.isDirectory)
      val newPath = "${item.parentPath}/$newName"
      val updated = item.copy(path = newPath, displayName = newName, extension = ext)
      siblings.removeAll { it.path == item.path }
      siblings.add(updated)
      fileContents.remove(item.path)?.let { fileContents[newPath] = it }
      return RenameResult.Success(updated)
    }

    override suspend fun createEntry(
      parentNode: BreadcrumbNode,
      name: String,
      isDirectory: Boolean,
    ): CreateEntryResult {
      val validation = FileFormatUtils.validateEntryName(name)
      if (validation != null) return CreateEntryResult.Failure(validation)
      val list = folderItems.getOrPut(parentNode.path) { mutableListOf() }
      if (list.any { it.displayName == name }) {
        return CreateEntryResult.Failure("同じフォルダ内に「$name」がすでに存在します")
      }
      val newPath = "${parentNode.path}/$name"
      val ext = FileFormatUtils.extractExtension(name, isDirectory)
      val created =
        StorageItem(
          path = newPath,
          parentPath = parentNode.path,
          displayName = name,
          extension = ext,
          mimeType = if (isDirectory) "inode/directory" else "text/plain",
          sizeBytes = if (isDirectory) null else 0L,
          lastModifiedMillis = 1700000002000L,
          isDirectory = isDirectory,
          isSaf = parentNode.isSaf,
          safTreeUri = parentNode.safTreeUri,
        )
      list.add(created)
      if (isDirectory) folderItems.putIfAbsent(newPath, mutableListOf())
      else fileContents[newPath] = ByteArray(0)
      return CreateEntryResult.Success(created)
    }

    override suspend fun readFileBytes(
      item: StorageItem,
      maxBytes: Int,
    ): Result<Pair<ByteArray, Boolean>> {
      val bytes = fileContents[item.path] ?: return Result.failure(IllegalStateException("Missing"))
      return Result.success(bytes to false)
    }

    override suspend fun writeFileBytes(item: StorageItem, bytes: ByteArray): Result<Unit> {
      fileContents[item.path] = bytes
      folderItems[item.parentPath]?.let { list ->
        val idx = list.indexOfFirst { it.path == item.path }
        if (idx >= 0) {
          list[idx] =
            list[idx].copy(
              sizeBytes = bytes.size.toLong(),
              lastModifiedMillis = (list[idx].lastModifiedMillis ?: 0L) + 1000L,
            )
        }
      }
      return Result.success(Unit)
    }

    override suspend fun saveNewImageCopy(
      sourceItem: StorageItem,
      desiredName: String,
      bytes: ByteArray,
    ): Result<StorageItem> {
      val list = folderItems.getOrPut(sourceItem.parentPath) { mutableListOf() }
      val uniqueName =
        FileFormatUtils.generateUniqueFileName(
          desiredName,
          list.map { it.displayName }.toSet(),
        )
      val newPath = "${sourceItem.parentPath}/$uniqueName"
      val ext = FileFormatUtils.extractExtension(uniqueName, isDirectory = false)
      val mimeType =
        when (ext?.lowercase()) {
          "png" -> "image/png"
          "webp" -> "image/webp"
          else -> "image/jpeg"
        }
      val created =
        sourceItem.copy(
          path = newPath,
          displayName = uniqueName,
          extension = ext,
          mimeType = mimeType,
          sizeBytes = bytes.size.toLong(),
          lastModifiedMillis = (sourceItem.lastModifiedMillis ?: 0L) + 2000L,
        )
      list.add(created)
      fileContents[newPath] = bytes
      return Result.success(created)
    }

    override suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult {
      items.forEach { item ->
        folderItems[item.parentPath]?.removeAll { it.path == item.path }
        trashStore.add(
          TrashedEntry(
            id = UUID.randomUUID().toString(),
            originalPath = item.path,
            originalParentPath = item.parentPath,
            originalName = item.displayName,
            trashedPath = "/trash/${item.displayName}",
            isDirectory = item.isDirectory,
            mimeType = item.mimeType,
            extension = item.extension,
            sizeBytes = item.sizeBytes,
            trashedAtMillis = 1700000000000L,
          ),
        )
      }
      return BatchOperationResult(items.size, emptyList())
    }

    override suspend fun listTrashItems(): Result<List<TrashedEntry>> =
      Result.success(trashStore.toList())

    override suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult {
      entries.forEach { entry ->
        trashStore.removeAll { it.id == entry.id }
        val targetList = folderItems.getOrPut(entry.originalParentPath) { mutableListOf() }
        targetList.add(
          StorageItem(
            path = entry.originalPath,
            parentPath = entry.originalParentPath,
            displayName = entry.originalName,
            extension = entry.extension,
            mimeType = entry.mimeType,
            sizeBytes = entry.sizeBytes,
            lastModifiedMillis = entry.trashedAtMillis,
            isDirectory = entry.isDirectory,
          ),
        )
      }
      return BatchOperationResult(entries.size, emptyList())
    }

    override suspend fun permanentlyDeleteTrashItems(
      entries: List<TrashedEntry>,
    ): BatchOperationResult {
      entries.forEach { entry -> trashStore.removeAll { it.id == entry.id } }
      return BatchOperationResult(entries.size, emptyList())
    }

    override suspend fun scanCategorySummary(
      includeSystemApps: Boolean,
    ): Result<Map<ManagementCategory, Int>> {
      val allFiles = folderItems.values.flatten().filter { !it.isDirectory }
      val map = ManagementCategory.entries.associateWith { 0 }.toMutableMap()
      allFiles.forEach { file ->
        val cat = FileFormatUtils.mapToManagementCategory(file)
        map[cat] = (map[cat] ?: 0) + 1
        if (FileFormatUtils.isInDownloadFolder(file.parentPath)) {
          map[ManagementCategory.DOWNLOADS] = (map[ManagementCategory.DOWNLOADS] ?: 0) + 1
        }
      }
      map[ManagementCategory.RECENT] = allFiles.size
      map[ManagementCategory.TRASH] = trashStore.size
      map[ManagementCategory.APPS] =
        installedApps.count { includeSystemApps || !it.isSystemApp }
      return Result.success(map)
    }

    override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> {
      val allFiles = folderItems.values.flatten().filter { !it.isDirectory }
      val filtered =
        when (category) {
          ManagementCategory.RECENT -> allFiles
          ManagementCategory.DOWNLOADS ->
            allFiles.filter { FileFormatUtils.isInDownloadFolder(it.parentPath) }
          else -> allFiles.filter { FileFormatUtils.mapToManagementCategory(it) == category }
        }
      return Result.success(filtered)
    }

    override suspend fun listInstalledApps(
      includeSystemApps: Boolean,
    ): Result<List<InstalledAppInfo>> {
      return Result.success(
        installedApps.filter { includeSystemApps || !it.isSystemApp },
      )
    }
  }

  @Test
  fun `viewer routing and filename utilities work accurately`() {
    assertEquals("apk", FileFormatUtils.extractExtension("App.APK", isDirectory = false))
    assertEquals("Report", FileFormatUtils.formatDisplayName("Report.pdf", false, showExtension = false))
    assertEquals("Folder.v1", FileFormatUtils.formatDisplayName("Folder.v1", true, showExtension = false))
    assertEquals("photo" to "webp", FileFormatUtils.splitStemAndExtension("photo.webp", false))
    assertEquals("notes.md", FileFormatUtils.buildFileName("notes", "MD"))
    assertNotNull(FileFormatUtils.validateEntryName("bad/name"))
    assertNull(FileFormatUtils.validateEntryName("good_name.txt"))

    fun item(name: String, mime: String, isDir: Boolean = false) =
      StorageItem(
        path = "/storage/$name",
        parentPath = "/storage",
        displayName = name,
        extension = FileFormatUtils.extractExtension(name, isDir),
        mimeType = mime,
        sizeBytes = 100L,
        lastModifiedMillis = 100L,
        isDirectory = isDir,
      )

    assertEquals(ViewerType.IMAGE, FileFormatUtils.detectViewerType(item("anim.gif", "image/gif")))
    assertEquals(ViewerType.IMAGE, FileFormatUtils.detectViewerType(item("pic.webp", "image/webp")))
    assertEquals(ViewerType.VIDEO, FileFormatUtils.detectViewerType(item("clip.mp4", "video/mp4")))
    assertEquals(ViewerType.AUDIO, FileFormatUtils.detectViewerType(item("song.mp3", "audio/mpeg")))
    assertEquals(ViewerType.TEXT, FileFormatUtils.detectViewerType(item("config.json", "application/json")))
    assertEquals(ViewerType.TEXT, FileFormatUtils.detectViewerType(item("readme.md", "text/markdown")))
    assertEquals(ViewerType.PDF, FileFormatUtils.detectViewerType(item("manual.pdf", "application/pdf")))
    assertEquals(ViewerType.ZIP, FileFormatUtils.detectViewerType(item("archive.zip", "application/zip")))
    assertNull(FileFormatUtils.detectViewerType(item("App.apk", "application/vnd.android.package-archive")))
    assertNull(FileFormatUtils.detectViewerType(item("Docs", "inode/directory", isDir = true)))
    assertEquals(FileCategory.APK, FileFormatUtils.categorizeFile(false, "apk", "application/vnd.android.package-archive"))
  }

  @Test
  fun `text encoding detection handles utf8 and shift_jis cleanly`() {
    val sample = "こんにちは、Locusファイル管理！"
    val utf8Bytes = sample.toByteArray(Charsets.UTF_8)
    val (decodedUtf8, charsetUtf8) = TextEncodingUtils.detectCharsetAndDecode(utf8Bytes)
    assertEquals("UTF-8", charsetUtf8)
    assertEquals(sample, decodedUtf8)

    val sjisCharset = Charset.forName("Shift_JIS")
    val sjisBytes = sample.toByteArray(sjisCharset)
    val (decodedSjis, charsetSjis) = TextEncodingUtils.detectCharsetAndDecode(sjisBytes)
    assertEquals("Shift_JIS", charsetSjis)
    assertEquals(sample, decodedSjis)
  }

  @Test
  fun `viewModel handles external saf mount cross-storage copy create rename and text editing`() =
    runTest {
      val internalRoot = "/storage/emulated/0"
      val safUri = "content://com.android.externalstorage.documents/tree/1234-5678%3A"
      val noteItem =
        StorageItem(
          path = "$internalRoot/memo.txt",
          parentPath = internalRoot,
          displayName = "memo.txt",
          extension = "txt",
          mimeType = "text/plain",
          sizeBytes = 12L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val photoItem =
        StorageItem(
          path = "$internalRoot/photo.png",
          parentPath = internalRoot,
          displayName = "photo.png",
          extension = "png",
          mimeType = "image/png",
          sizeBytes = 2048L,
          lastModifiedMillis = 1700000001000L,
          isDirectory = false,
        )

      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(internalRoot, "内部ストレージ", StorageKind.INTERNAL)),
          folderItems = mutableMapOf(internalRoot to mutableListOf(noteItem, photoItem)),
          fileContents = mutableMapOf(noteItem.path to "初期テキスト".toByteArray(Charsets.UTF_8)),
        )
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      // Create empty folder & empty file
      viewModel.createNewEntry("Work", isDirectory = true)
      viewModel.createNewEntry("todo.md", isDirectory = false)
      advanceUntilIdle()
      assertTrue(viewModel.uiState.value.allItems.any { it.displayName == "Work" && it.isDirectory })
      assertTrue(viewModel.uiState.value.allItems.any { it.displayName == "todo.md" && !it.isDirectory })

      // Rename preserving/changing name cleanly
      viewModel.openRenameDialog(noteItem)
      viewModel.confirmRename("journal.txt")
      advanceUntilIdle()
      val renamedNote = viewModel.uiState.value.allItems.first { it.displayName == "journal.txt" }

      // Open in-app Text Viewer & Save updated text
      viewModel.requestOpenFile(renamedNote)
      advanceUntilIdle()
      val textViewer = viewModel.uiState.value.activeViewer as? ActiveViewerState.TextViewer
      assertNotNull(textViewer)
      assertEquals("初期テキスト", textViewer?.content)

      viewModel.saveTextViewerContent("更新されたテキスト")
      advanceUntilIdle()
      assertEquals(
        "更新されたテキスト",
        String(repo.fileContents[renamedNote.path]!!, Charsets.UTF_8),
      )
      viewModel.closeViewer()

      // Mount SAF SD Card & cross-storage COPY
      viewModel.onSafTreeSelected(safUri)
      advanceUntilIdle()
      assertEquals(2, viewModel.uiState.value.storageRoots.size)
      val safRoot = viewModel.uiState.value.storageRoots.first { it.isSaf }

      viewModel.switchRoot(viewModel.uiState.value.storageRoots.first { !it.isSaf })
      advanceUntilIdle()
      viewModel.startCopyFlow(renamedNote)
      advanceUntilIdle()
      viewModel.switchPickerRoot(safRoot)
      advanceUntilIdle()
      viewModel.requestMoveConfirmation()
      viewModel.executeMove()
      advanceUntilIdle()

      // Original file remains in internal storage AND copy exists in SAF root
      assertTrue(repo.folderItems[internalRoot]!!.any { it.displayName == "journal.txt" })
      assertTrue(repo.folderItems[safUri]!!.any { it.displayName == "journal.txt" && it.isSaf })

      // Selection single vs multi-item state
      viewModel.enterSelectionMode(photoItem)
      assertNotNull(viewModel.uiState.value.singleSelectedItem)
      viewModel.toggleItemSelection(renamedNote)
      assertNull(viewModel.uiState.value.singleSelectedItem)
    }

  @Test
  fun `installed apps category respects showSystemApps default false and thumbnail support checks`() =
    runTest {
      val userApp =
        InstalledAppInfo(
          packageName = "com.example.user",
          appName = "User Note",
          versionName = "1.0",
          versionCode = 1L,
          isSystemApp = false,
          apkSizeBytes = 1024L,
          installedTimeMillis = 1700000000000L,
          lastUpdateTimeMillis = 1700000000000L,
          sourceApkPath = "/data/app/user.apk",
          hasLaunchIntent = true,
        )
      val systemApp =
        InstalledAppInfo(
          packageName = "com.android.settings",
          appName = "Settings",
          versionName = "14",
          versionCode = 34L,
          isSystemApp = true,
          apkSizeBytes = 4096L,
          installedTimeMillis = 1700000000000L,
          lastUpdateTimeMillis = 1700000000000L,
          sourceApkPath = "/system/priv-app/Settings.apk",
          hasLaunchIntent = true,
        )
      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot("/storage/emulated/0", "内部ストレージ", StorageKind.INTERNAL)),
          installedApps = mutableListOf(userApp, systemApp),
        )
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      // Default showSystemApps must be false
      assertFalse(viewModel.uiState.value.appSettings.showSystemApps)

      viewModel.selectTab(MainTab.FILE_MANAGEMENT)
      advanceUntilIdle()
      assertEquals(1, viewModel.uiState.value.categoryCounts[ManagementCategory.APPS])

      viewModel.openCategory(ManagementCategory.APPS)
      advanceUntilIdle()
      assertEquals(1, viewModel.uiState.value.filteredInstalledApps.size)
      assertEquals("com.example.user", viewModel.uiState.value.filteredInstalledApps.first().packageName)

      // Toggling showSystemApps ON updates the installed apps list and category count
      viewModel.updateShowSystemApps(true)
      advanceUntilIdle()
      assertTrue(viewModel.uiState.value.appSettings.showSystemApps)
      assertEquals(2, viewModel.uiState.value.categoryCounts[ManagementCategory.APPS])
      assertEquals(2, viewModel.uiState.value.filteredInstalledApps.size)

      // Verify thumbnail support across file formats
      fun file(name: String, mime: String, isDir: Boolean = false) =
        StorageItem(
          path = "/storage/$name",
          parentPath = "/storage",
          displayName = name,
          extension = FileFormatUtils.extractExtension(name, isDir),
          mimeType = mime,
          sizeBytes = 512L,
          lastModifiedMillis = 1L,
          isDirectory = isDir,
        )
      assertTrue(FileThumbnailLoader.isThumbnailSupported(file("pic.jpg", "image/jpeg")))
      assertTrue(FileThumbnailLoader.isThumbnailSupported(file("clip.mp4", "video/mp4")))
      assertTrue(FileThumbnailLoader.isThumbnailSupported(file("doc.pdf", "application/pdf")))
      assertTrue(FileThumbnailLoader.isThumbnailSupported(file("song.mp3", "audio/mpeg")))
      assertTrue(FileThumbnailLoader.isThumbnailSupported(file("app.apk", "application/vnd.android.package-archive")))
      assertTrue(FileThumbnailLoader.isThumbnailSupported(file("notes.txt", "text/plain")))
      assertFalse(FileThumbnailLoader.isThumbnailSupported(file("Folder", "inode/directory", isDir = true)))
    }

  @Test
  fun `video player settings defaults updates and seek helpers behave accurately`() =
    runTest {
      val repo = FakeFileRepository(permissionGranted = true)
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      // Verify defaults
      val initial = viewModel.uiState.value.appSettings
      assertFalse(initial.videoLoopEnabled)
      assertEquals(5, initial.videoSeekSeconds)
      assertEquals(VideoQualityPreset.AUTO, initial.videoQuality)
      assertEquals(VideoOrientationMode.AUTO, initial.videoOrientationMode)

      // Update settings
      viewModel.updateVideoLoopEnabled(true)
      viewModel.updateVideoSeekSeconds(10)
      viewModel.updateVideoQuality(VideoQualityPreset.HIGH_1080P)
      viewModel.updateVideoOrientationMode(VideoOrientationMode.LANDSCAPE)
      advanceUntilIdle()

      val updated = viewModel.uiState.value.appSettings
      assertTrue(updated.videoLoopEnabled)
      assertEquals(10, updated.videoSeekSeconds)
      assertEquals(VideoQualityPreset.HIGH_1080P, updated.videoQuality)
      assertEquals(VideoOrientationMode.LANDSCAPE, updated.videoOrientationMode)

      // Verify seek target clamping and speed formatting
      assertEquals(0L, computeSeekTargetMs(2_000L, -5_000L, 60_000L))
      assertEquals(15_000L, computeSeekTargetMs(10_000L, 5_000L, 60_000L))
      assertEquals(60_000L, computeSeekTargetMs(58_000L, 5_000L, 60_000L))
      assertEquals("1.0", formatPlaybackSpeed(1.0f))
      assertEquals("1.25", formatPlaybackSpeed(1.25f))
      assertEquals("2.0", formatPlaybackSpeed(2.0f))
    }

  @Test
  fun `view mode defaults use grid for images and videos and update independently`() =
    runTest {
      val repo = FakeFileRepository(permissionGranted = true)
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      val initial = viewModel.uiState.value.appSettings
      assertEquals(FileViewMode.LIST, initial.viewMode)
      assertEquals(FileViewMode.GRID, initial.imageCategoryViewMode)
      assertEquals(FileViewMode.GRID, initial.videoCategoryViewMode)
      assertEquals(FileViewMode.LIST, initial.otherCategoryViewMode)
      assertEquals(FileViewMode.GRID, initial.viewModeForCategory(ManagementCategory.IMAGES))
      assertEquals(FileViewMode.GRID, initial.viewModeForCategory(ManagementCategory.VIDEOS))
      assertEquals(FileViewMode.LIST, initial.viewModeForCategory(ManagementCategory.AUDIO))
      assertEquals(FileViewMode.LIST, initial.viewModeForCategory(ManagementCategory.DOCUMENTS))
      assertEquals(FileViewMode.LIST, initial.viewModeForCategory(ManagementCategory.APPS))
      assertEquals(FileViewMode.LIST, initial.viewModeForCategory(ManagementCategory.RECENT))

      viewModel.updateViewMode(FileViewMode.GRID)
      viewModel.updateImageCategoryViewMode(FileViewMode.LIST)
      viewModel.updateVideoCategoryViewMode(FileViewMode.LIST)
      viewModel.updateOtherCategoryViewMode(FileViewMode.GRID)
      advanceUntilIdle()

      val updated = viewModel.uiState.value.appSettings
      assertEquals(FileViewMode.GRID, updated.viewMode)
      assertEquals(FileViewMode.LIST, updated.imageCategoryViewMode)
      assertEquals(FileViewMode.LIST, updated.videoCategoryViewMode)
      assertEquals(FileViewMode.GRID, updated.otherCategoryViewMode)
      assertEquals(FileViewMode.LIST, updated.viewModeForCategory(ManagementCategory.IMAGES))
      assertEquals(FileViewMode.LIST, updated.viewModeForCategory(ManagementCategory.VIDEOS))
      assertEquals(FileViewMode.GRID, updated.viewModeForCategory(ManagementCategory.AUDIO))
    }

  @Test
  fun `mainActivity manifest declares configChanges for rotation persistence`() {
    val candidates =
      listOf(
        java.io.File("app/src/main/AndroidManifest.xml"),
        java.io.File("src/main/AndroidManifest.xml"),
      )
    val manifestFile = candidates.firstOrNull { it.exists() }
    assertNotNull("AndroidManifest.xml should exist", manifestFile)
    val content = manifestFile!!.readText()
    assertTrue(content.contains("android:configChanges=\"orientation|screenSize|screenLayout|keyboardHidden|smallestScreenSize\""))
    assertTrue(content.contains("android.permission.FOREGROUND_SERVICE"))
    assertTrue(content.contains("android.permission.FOREGROUND_SERVICE_MEDIA_PLAYBACK"))
    assertTrue(content.contains("android.permission.POST_NOTIFICATIONS"))
    assertTrue(content.contains("android:name=\".media.AudioPlaybackService\""))
    assertTrue(content.contains("android:foregroundServiceType=\"mediaPlayback\""))
    assertTrue(content.contains("androidx.media3.session.MediaSessionService"))
  }

  @Test
  fun `file metadata formatters and rich metadata flag behave accurately`() {
    assertEquals("03:45", FileFormatUtils.formatDurationMillis(225_000L))
    assertEquals("1:01:05", FileFormatUtils.formatDurationMillis(3_665_000L))
    assertNull(FileFormatUtils.formatDurationMillis(0L))
    assertEquals("1920 × 1080 px", FileFormatUtils.formatResolution(1920, 1080))
    assertNull(FileFormatUtils.formatResolution(0, 1080))
    assertEquals("320 kbps", FileFormatUtils.formatBitrate(320_000L))
    assertEquals("4.5 Mbps", FileFormatUtils.formatBitrate(4_500_000L))
    assertEquals("48 kHz", FileFormatUtils.formatSampleRate(48_000))
    assertEquals("44.1 kHz", FileFormatUtils.formatSampleRate(44_100))

    assertFalse(FileExtraMetadata(isReadable = true, isWritable = true).hasRichMetadata)
    assertTrue(FileExtraMetadata(widthPx = 1280, heightPx = 720).hasRichMetadata)
    assertTrue(FileExtraMetadata(pageCount = 12).hasRichMetadata)
    assertTrue(FileExtraMetadata(textEncoding = "UTF-8", lineCount = 42).hasRichMetadata)
  }

  @Test
  fun `audioPlaybackStateHolder updates active track playing state and clears cleanly`() {
    AudioPlaybackStateHolder.clear()
    val track =
      StorageItem(
        path = "/storage/emulated/0/Music/track.mp3",
        parentPath = "/storage/emulated/0/Music",
        displayName = "track.mp3",
        extension = "mp3",
        mimeType = "audio/mpeg",
        sizeBytes = 4_096_000L,
        lastModifiedMillis = 1700000000000L,
        isDirectory = false,
      )

    AudioPlaybackStateHolder.setActiveTrack(
      item = track,
      title = "Locus Theme",
      artist = "mita52",
      album = "Demo",
      isPlaying = true,
    )
    val active = AudioPlaybackStateHolder.state.value
    assertEquals(track, active.activeItem)
    assertEquals("Locus Theme", active.title)
    assertEquals("mita52", active.artist)
    assertTrue(active.isPlaying)

    AudioPlaybackStateHolder.updateIsPlaying(false)
    assertFalse(AudioPlaybackStateHolder.state.value.isPlaying)

    // Unknown duration keeps progress fraction at 0f
    assertEquals(0f, AudioPlaybackStateHolder.state.value.progressFraction(), 0.0001f)

    // Normal progress update and clamping
    AudioPlaybackStateHolder.updateProgress(currentPositionMs = 30_000L, durationMs = 120_000L)
    assertEquals(30_000L, AudioPlaybackStateHolder.state.value.currentPositionMs)
    assertEquals(120_000L, AudioPlaybackStateHolder.state.value.durationMs)
    assertEquals(0.25f, AudioPlaybackStateHolder.state.value.progressFraction(), 0.0001f)

    // Overflow position clamps to duration and fraction 1f; passing 0 duration preserves previous duration
    AudioPlaybackStateHolder.updateProgress(currentPositionMs = 150_000L, durationMs = 0L)
    assertEquals(120_000L, AudioPlaybackStateHolder.state.value.currentPositionMs)
    assertEquals(120_000L, AudioPlaybackStateHolder.state.value.durationMs)
    assertEquals(1f, AudioPlaybackStateHolder.state.value.progressFraction(), 0.0001f)

    // Loop toggle updates state
    assertFalse(AudioPlaybackStateHolder.state.value.isLooping)
    AudioPlaybackStateHolder.updateLooping(true)
    assertTrue(AudioPlaybackStateHolder.state.value.isLooping)

    AudioPlaybackStateHolder.clear()
    assertNull(AudioPlaybackStateHolder.state.value.activeItem)
    assertFalse(AudioPlaybackStateHolder.state.value.isPlaying)
    assertFalse(AudioPlaybackStateHolder.state.value.isLooping)
    assertEquals(0L, AudioPlaybackStateHolder.state.value.currentPositionMs)
    assertEquals(0L, AudioPlaybackStateHolder.state.value.durationMs)
  }

  @Test
  fun `viewModel opens pdf and zip files with in-app viewers`() =
    runTest {
      val root = "/storage/emulated/0"
      val pdfItem =
        StorageItem(
          path = "$root/guide.pdf",
          parentPath = root,
          displayName = "guide.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 1024L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val zipItem =
        StorageItem(
          path = "$root/bundle.zip",
          parentPath = root,
          displayName = "bundle.zip",
          extension = "zip",
          mimeType = "application/zip",
          sizeBytes = 2048L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(root, "内部ストレージ", StorageKind.INTERNAL)),
          folderItems = mutableMapOf(root to mutableListOf(pdfItem, zipItem)),
        )
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      viewModel.requestOpenFile(pdfItem)
      assertTrue(viewModel.uiState.value.activeViewer is ActiveViewerState.PdfViewer)
      assertEquals(pdfItem, viewModel.uiState.value.activeViewer?.primaryItem)

      viewModel.closeViewer()
      assertNull(viewModel.uiState.value.activeViewer)

      viewModel.requestOpenFile(zipItem)
      assertTrue(viewModel.uiState.value.activeViewer is ActiveViewerState.ZipViewer)
      assertEquals(zipItem, viewModel.uiState.value.activeViewer?.primaryItem)
    }

  @Test
  fun `zipArchiveHelper reads nested zip hierarchy and entry contents without extraction`() {
    val tempZip = File.createTempFile("locus_zip_test_", ".zip")
    try {
      ZipOutputStream(FileOutputStream(tempZip), Charsets.UTF_8).use { zos ->
        // Write a nested file WITHOUT explicit parent directory entries
        zos.putNextEntry(ZipEntry("docs/notes/hello.txt"))
        zos.write("Locus ZIP閲覧テスト".toByteArray(Charsets.UTF_8))
        zos.closeEntry()

        zos.putNextEntry(ZipEntry("root.json"))
        zos.write("{\"ok\":true}".toByteArray(Charsets.UTF_8))
        zos.closeEntry()
      }

      val index = ZipArchiveHelper.loadLocalIndex(tempZip)
      assertEquals(2, index.totalFolderCount) // synthesized "docs" and "docs/notes"
      assertEquals(2, index.totalFileCount)

      val rootEntries = index.entriesByParent[""].orEmpty()
      assertEquals(2, rootEntries.size)
      assertTrue(rootEntries[0].isDirectory)
      assertEquals("docs", rootEntries[0].name)
      assertEquals("root.json", rootEntries[1].name)

      val docsChildren = index.entriesByParent["docs"].orEmpty()
      assertEquals(1, docsChildren.size)
      assertEquals("notes", docsChildren[0].name)

      val notesChildren = index.entriesByParent["docs/notes"].orEmpty()
      assertEquals(1, notesChildren.size)
      val helloEntry = notesChildren[0]
      assertEquals("hello.txt", helloEntry.name)

      val readResult =
        ZipArchiveHelper.readLocalEntryBytes(
          file = tempZip,
          rawEntryName = helloEntry.rawEntryName,
          charsetName = index.charsetName,
          maxBytes = 64 * 1024,
        )
      assertNotNull(readResult)
      assertFalse(readResult!!.second)
      assertEquals("Locus ZIP閲覧テスト", String(readResult.first, Charsets.UTF_8))

      assertEquals("a/b.txt", ZipArchiveHelper.normalizeZipPath("/../a/./b.txt"))
      assertEquals("-50%", ZipArchiveHelper.formatCompressionRatio(1000L, 500L))
    } finally {
      tempZip.delete()
    }
  }

  @Test
  fun `media categories group by folder and downloads category filters download folder`() =
    runTest {
      val root = "/storage/emulated/0"
      val downloadDir = "$root/Download"
      val downloadSubDir = "$root/Download/Wallpapers"
      val cameraDir = "$root/DCIM/Camera"
      val musicDir = "$root/Music"

      val dlPhoto =
        StorageItem(
          path = "$downloadDir/receipt.png",
          parentPath = downloadDir,
          displayName = "receipt.png",
          extension = "png",
          mimeType = "image/png",
          sizeBytes = 1024L,
          lastModifiedMillis = 1700000005000L,
          isDirectory = false,
        )
      val dlSubPhoto =
        StorageItem(
          path = "$downloadSubDir/wall.jpg",
          parentPath = downloadSubDir,
          displayName = "wall.jpg",
          extension = "jpg",
          mimeType = "image/jpeg",
          sizeBytes = 2048L,
          lastModifiedMillis = 1700000003000L,
          isDirectory = false,
        )
      val cameraPhoto =
        StorageItem(
          path = "$cameraDir/IMG_01.jpg",
          parentPath = cameraDir,
          displayName = "IMG_01.jpg",
          extension = "jpg",
          mimeType = "image/jpeg",
          sizeBytes = 4096L,
          lastModifiedMillis = 1700000002000L,
          isDirectory = false,
        )
      val dlPdf =
        StorageItem(
          path = "$downloadDir/manual.pdf",
          parentPath = downloadDir,
          displayName = "manual.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 8192L,
          lastModifiedMillis = 1700000004000L,
          isDirectory = false,
        )
      val musicAudio =
        StorageItem(
          path = "$musicDir/bgm.mp3",
          parentPath = musicDir,
          displayName = "bgm.mp3",
          extension = "mp3",
          mimeType = "audio/mpeg",
          sizeBytes = 3072L,
          lastModifiedMillis = 1700000001000L,
          isDirectory = false,
        )

      assertTrue(ManagementCategory.IMAGES.isFolderGrouped)
      assertTrue(ManagementCategory.VIDEOS.isFolderGrouped)
      assertTrue(ManagementCategory.AUDIO.isFolderGrouped)
      assertFalse(ManagementCategory.DOWNLOADS.isFolderGrouped)
      assertFalse(ManagementCategory.DOCUMENTS.isFolderGrouped)

      assertTrue(FileFormatUtils.isInDownloadFolder(downloadDir))
      assertTrue(FileFormatUtils.isInDownloadFolder(downloadSubDir))
      assertFalse(FileFormatUtils.isInDownloadFolder(cameraDir))

      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(root, "内部ストレージ", StorageKind.INTERNAL)),
          folderItems =
            mutableMapOf(
              downloadDir to mutableListOf(dlPhoto, dlPdf),
              downloadSubDir to mutableListOf(dlSubPhoto),
              cameraDir to mutableListOf(cameraPhoto),
              musicDir to mutableListOf(musicAudio),
            ),
        )
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      viewModel.selectTab(MainTab.FILE_MANAGEMENT)
      advanceUntilIdle()
      assertEquals(3, viewModel.uiState.value.categoryCounts[ManagementCategory.IMAGES])
      assertEquals(3, viewModel.uiState.value.categoryCounts[ManagementCategory.DOWNLOADS])

      // Opening IMAGES groups items into Camera, Download, Wallpapers folders (NAME ASC by default)
      viewModel.openCategory(ManagementCategory.IMAGES)
      advanceUntilIdle()
      val groups = viewModel.uiState.value.categoryFolderGroups
      assertEquals(3, groups.size)
      assertEquals("Camera", groups[0].folderName)
      assertEquals(1, groups[0].itemCount)
      assertNull(viewModel.uiState.value.selectedCategoryFolderPath)

      // Switching sort to DATE_MODIFIED DESC puts Download (newest photo) first
      viewModel.updateSortBy(SortBy.DATE_MODIFIED)
      viewModel.updateSortOrder(SortOrder.DESCENDING)
      advanceUntilIdle()
      assertEquals("Download", viewModel.uiState.value.categoryFolderGroups[0].folderName)
      viewModel.updateSortBy(SortBy.NAME)
      viewModel.updateSortOrder(SortOrder.ASCENDING)
      advanceUntilIdle()

      // Opening a specific folder scopes filteredCategoryItems to that folder
      viewModel.openCategoryFolder(cameraDir)
      assertEquals(cameraDir, viewModel.uiState.value.selectedCategoryFolderPath)
      assertEquals(listOf(cameraPhoto), viewModel.uiState.value.filteredCategoryItems)

      // Closing the folder returns to the folder-grouped view
      viewModel.closeCategoryFolder()
      assertNull(viewModel.uiState.value.selectedCategoryFolderPath)
      assertEquals(3, viewModel.uiState.value.filteredCategoryItems.size)

      // Opening DOWNLOADS shows all files in Download folder & subfolders without folder grouping
      viewModel.openCategory(ManagementCategory.DOWNLOADS)
      advanceUntilIdle()
      assertTrue(viewModel.uiState.value.categoryFolderGroups.isEmpty())
      assertEquals(3, viewModel.uiState.value.filteredCategoryItems.size)
    }

  @Test
  fun `ui scale preset defaults to standard ratio and supports two smaller levels`() =
    runTest {
      assertEquals(1.0f, UiScalePreset.DEFAULT.scaleFactor, 0.001f)
      assertTrue(UiScalePreset.COMPACT.scaleFactor < UiScalePreset.DEFAULT.scaleFactor)
      assertTrue(UiScalePreset.SMALL.scaleFactor < UiScalePreset.COMPACT.scaleFactor)

      val viewModel = LocusViewModel(FakeFileRepository(), FakeSettingsRepository())
      advanceUntilIdle()
      assertEquals(UiScalePreset.DEFAULT, viewModel.uiState.value.appSettings.uiScalePreset)

      viewModel.updateUiScalePreset(UiScalePreset.COMPACT)
      advanceUntilIdle()
      assertEquals(UiScalePreset.COMPACT, viewModel.uiState.value.appSettings.uiScalePreset)

      viewModel.updateUiScalePreset(UiScalePreset.SMALL)
      advanceUntilIdle()
      assertEquals(UiScalePreset.SMALL, viewModel.uiState.value.appSettings.uiScalePreset)
    }

  @Test
  fun `collections group files without moving them and sync renames or delete cleanly`() =
    runTest {
      val root = "/storage/emulated/0"
      val downloadDir = "$root/Download"
      val cameraDir = "$root/DCIM/Camera"

      val docsFolder =
        StorageItem(
          path = "$root/Documents",
          parentPath = root,
          displayName = "Documents",
          extension = null,
          mimeType = "inode/directory",
          sizeBytes = null,
          lastModifiedMillis = 1700000000000L,
          isDirectory = true,
        )
      val reportPdf =
        StorageItem(
          path = "$downloadDir/report.pdf",
          parentPath = downloadDir,
          displayName = "report.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 4096L,
          lastModifiedMillis = 1700000002000L,
          isDirectory = false,
        )
      val photoJpg =
        StorageItem(
          path = "$cameraDir/photo.jpg",
          parentPath = cameraDir,
          displayName = "photo.jpg",
          extension = "jpg",
          mimeType = "image/jpeg",
          sizeBytes = 2048L,
          lastModifiedMillis = 1700000001000L,
          isDirectory = false,
        )

      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(root, "内部ストレージ", StorageKind.INTERNAL)),
          folderItems =
            mutableMapOf(
              root to mutableListOf(docsFolder),
              downloadDir to mutableListOf(reportPdf),
              cameraDir to mutableListOf(photoJpg),
              "$root/Documents" to mutableListOf(),
            ),
        )
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      viewModel.createCollection("仕事資料", 2)
      advanceUntilIdle()
      val created = viewModel.uiState.value.collections.single()
      assertEquals("仕事資料", created.name)
      assertEquals(2, created.colorIndex)

      viewModel.openAddToCollectionSheet(listOf(reportPdf, photoJpg, docsFolder))
      viewModel.toggleTargetsInCollection(created)
      advanceUntilIdle()
      viewModel.dismissAddToCollectionSheet()

      // Storage locations on disk remain unchanged
      assertTrue(repo.folderItems[downloadDir]?.any { it.path == reportPdf.path } == true)
      assertTrue(repo.folderItems[cameraDir]?.any { it.path == photoJpg.path } == true)
      assertTrue(repo.folderItems[root]?.any { it.path == docsFolder.path } == true)

      val memberships = viewModel.uiState.value.allCollectionMemberships
      assertTrue(created.id in memberships[reportPdf.path].orEmpty())
      assertTrue(created.id in memberships[photoJpg.path].orEmpty())
      assertTrue(created.id in memberships[docsFolder.path].orEmpty())

      viewModel.openCollections(created.id)
      advanceUntilIdle()
      assertTrue(viewModel.uiState.value.isCollectionsOpen)
      assertEquals(3, viewModel.uiState.value.activeCollectionEntries.size)

      viewModel.onCollectionSearchQueryChange("report")
      assertEquals(1, viewModel.uiState.value.filteredCollectionEntries.size)
      assertEquals("report.pdf", viewModel.uiState.value.filteredCollectionEntries[0].item.displayName)
      viewModel.onCollectionSearchQueryChange("")
      assertEquals(3, viewModel.uiState.value.filteredCollectionEntries.size)

      // Rename collection
      viewModel.updateCollection(created.id, "案件A", 4)
      advanceUntilIdle()
      assertEquals("案件A", viewModel.uiState.value.activeCollection?.name)
      assertEquals(4, viewModel.uiState.value.activeCollection?.colorIndex)

      // Renaming source file syncs the entry inside the collection
      viewModel.openRenameDialog(reportPdf)
      viewModel.confirmRename("report_v2.pdf")
      advanceUntilIdle()
      assertTrue(
        viewModel.uiState.value.activeCollectionEntries.any {
          it.item.displayName == "report_v2.pdf" && it.item.path == "$downloadDir/report_v2.pdf"
        },
      )

      // Deleting collection does NOT delete underlying files
      viewModel.requestDeleteCollection(viewModel.uiState.value.activeCollection!!)
      viewModel.confirmDeleteCollection()
      advanceUntilIdle()
      assertTrue(viewModel.uiState.value.collections.isEmpty())
      assertTrue(repo.folderItems[downloadDir]?.any { it.displayName == "report_v2.pdf" } == true)
      assertTrue(repo.folderItems[cameraDir]?.any { it.path == photoJpg.path } == true)
    }

  @Test
  fun `collections support auto-add on create, missing file cleanup, and opening original location`() =
    runTest {
      val root = "/storage/emulated/0"
      val downloadDir = "$root/Download"
      val picturesDir = "$root/Pictures"

      val docFile =
        StorageItem(
          path = "$downloadDir/doc.txt",
          parentPath = downloadDir,
          displayName = "doc.txt",
          extension = "txt",
          mimeType = "text/plain",
          sizeBytes = 512L,
          lastModifiedMillis = 1700000002000L,
          isDirectory = false,
        )
      val picFile =
        StorageItem(
          path = "$picturesDir/pic.png",
          parentPath = picturesDir,
          displayName = "pic.png",
          extension = "png",
          mimeType = "image/png",
          sizeBytes = 1024L,
          lastModifiedMillis = 1700000003000L,
          isDirectory = false,
        )

      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(root, "内部ストレージ", StorageKind.INTERNAL)),
          folderItems =
            mutableMapOf(
              root to mutableListOf(),
              downloadDir to mutableListOf(docFile),
              picturesDir to mutableListOf(picFile),
            ),
        )
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      // Creating a collection while the AddToCollection sheet is open automatically adds targets
      viewModel.openAddToCollectionSheet(listOf(docFile, picFile))
      viewModel.createCollection("お気に入り", 1)
      advanceUntilIdle()
      assertNull(viewModel.uiState.value.addToCollectionTargets)
      val favorite = viewModel.uiState.value.collections.single()
      assertEquals(2, favorite.itemCount)

      // Remove doc.txt externally from storage, then open collection detail
      repo.folderItems[downloadDir]?.clear()
      viewModel.openCollections(favorite.id)
      advanceUntilIdle()
      val entries = viewModel.uiState.value.activeCollectionEntries
      assertEquals(2, entries.size)
      assertFalse(entries.first { it.item.path == docFile.path }.existsOnStorage)
      assertTrue(entries.first { it.item.path == picFile.path }.existsOnStorage)

      // Clean up missing entries
      viewModel.removeMissingFromActiveCollection()
      advanceUntilIdle()
      assertEquals(listOf(picFile.path), viewModel.uiState.value.activeCollectionEntries.map { it.item.path })

      // Opening original location navigates Main Storage to Pictures
      viewModel.openLocationInMainStorage(picFile)
      advanceUntilIdle()
      assertFalse(viewModel.uiState.value.isCollectionsOpen)
      assertEquals(MainTab.MAIN_STORAGE, viewModel.uiState.value.selectedTab)
      assertEquals(picturesDir, viewModel.uiState.value.breadcrumbs.last().path)
      assertEquals(listOf(picFile), viewModel.uiState.value.allItems)
    }

  @Test
  fun `sorting applies date, name, size, and type in ascending and descending order`() =
    runTest {
      val root = "/storage/emulated/0"
      val dirBeta =
        StorageItem(
          path = "$root/BetaDir",
          parentPath = root,
          displayName = "BetaDir",
          extension = null,
          mimeType = "inode/directory",
          sizeBytes = null,
          lastModifiedMillis = 1700000005000L,
          isDirectory = true,
        )
      val dirAlpha =
        StorageItem(
          path = "$root/AlphaDir",
          parentPath = root,
          displayName = "AlphaDir",
          extension = null,
          mimeType = "inode/directory",
          sizeBytes = null,
          lastModifiedMillis = 1700000001000L,
          isDirectory = true,
        )
      val fileZebraTxt =
        StorageItem(
          path = "$root/zebra.txt",
          parentPath = root,
          displayName = "zebra.txt",
          extension = "txt",
          mimeType = "text/plain",
          sizeBytes = 100L,
          lastModifiedMillis = 1700000004000L,
          isDirectory = false,
        )
      val fileApplePdf =
        StorageItem(
          path = "$root/apple.pdf",
          parentPath = root,
          displayName = "apple.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 5000L,
          lastModifiedMillis = 1700000002000L,
          isDirectory = false,
        )
      val fileMangoBin =
        StorageItem(
          path = "$root/mango.bin",
          parentPath = root,
          displayName = "mango.bin",
          extension = "bin",
          mimeType = "application/octet-stream",
          sizeBytes = 1500L,
          lastModifiedMillis = 1700000003000L,
          isDirectory = false,
        )

      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(root, "内部ストレージ", StorageKind.INTERNAL)),
          folderItems =
            mutableMapOf(
              root to mutableListOf(fileZebraTxt, dirBeta, fileApplePdf, dirAlpha, fileMangoBin),
            ),
        )
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      // Default: NAME ASC (directories always stay before files)
      assertEquals(
        listOf("AlphaDir", "BetaDir", "apple.pdf", "mango.bin", "zebra.txt"),
        viewModel.uiState.value.filteredItems.map { it.displayName },
      )

      // NAME DESC
      viewModel.updateSortOrder(SortOrder.DESCENDING)
      advanceUntilIdle()
      assertEquals(
        listOf("BetaDir", "AlphaDir", "zebra.txt", "mango.bin", "apple.pdf"),
        viewModel.uiState.value.filteredItems.map { it.displayName },
      )

      // DATE_MODIFIED ASC & DESC
      viewModel.updateSortBy(SortBy.DATE_MODIFIED)
      viewModel.updateSortOrder(SortOrder.ASCENDING)
      advanceUntilIdle()
      assertEquals(
        listOf("AlphaDir", "BetaDir", "apple.pdf", "mango.bin", "zebra.txt"),
        viewModel.uiState.value.filteredItems.map { it.displayName },
      )

      viewModel.updateSortOrder(SortOrder.DESCENDING)
      advanceUntilIdle()
      assertEquals(
        listOf("BetaDir", "AlphaDir", "zebra.txt", "mango.bin", "apple.pdf"),
        viewModel.uiState.value.filteredItems.map { it.displayName },
      )

      // SIZE ASC & DESC
      viewModel.updateSortBy(SortBy.SIZE)
      viewModel.updateSortOrder(SortOrder.ASCENDING)
      advanceUntilIdle()
      assertEquals(
        listOf("AlphaDir", "BetaDir", "zebra.txt", "mango.bin", "apple.pdf"),
        viewModel.uiState.value.filteredItems.map { it.displayName },
      )

      viewModel.updateSortOrder(SortOrder.DESCENDING)
      advanceUntilIdle()
      assertEquals(
        listOf("AlphaDir", "BetaDir", "apple.pdf", "mango.bin", "zebra.txt"),
        viewModel.uiState.value.filteredItems.map { it.displayName },
      )

      // TYPE ASC & DESC (bin < pdf < txt)
      viewModel.updateSortBy(SortBy.TYPE)
      viewModel.updateSortOrder(SortOrder.ASCENDING)
      advanceUntilIdle()
      assertEquals(
        listOf("AlphaDir", "BetaDir", "mango.bin", "apple.pdf", "zebra.txt"),
        viewModel.uiState.value.filteredItems.map { it.displayName },
      )

      viewModel.updateSortOrder(SortOrder.DESCENDING)
      advanceUntilIdle()
      assertEquals(
        listOf("AlphaDir", "BetaDir", "zebra.txt", "apple.pdf", "mango.bin"),
        viewModel.uiState.value.filteredItems.map { it.displayName },
      )

      // File Management category items also reflect live atomic sort updates
      viewModel.selectTab(MainTab.FILE_MANAGEMENT)
      viewModel.openCategory(ManagementCategory.RECENT)
      advanceUntilIdle()
      viewModel.updateSort(SortBy.SIZE, SortOrder.DESCENDING)
      advanceUntilIdle()
      assertEquals(
        listOf("apple.pdf", "mango.bin", "zebra.txt"),
        viewModel.uiState.value.filteredCategoryItems.map { it.displayName },
      )

      viewModel.updateSort(SortBy.DATE_MODIFIED, SortOrder.ASCENDING)
      advanceUntilIdle()
      assertEquals(
        listOf("apple.pdf", "mango.bin", "zebra.txt"),
        viewModel.uiState.value.filteredCategoryItems.map { it.displayName },
      )
    }

  @Test
  fun `media grid defaults to 4 columns and image viewer delete removes or closes cleanly`() =
    runTest {
      val root = "/storage/emulated/0"
      val dcimDir = "$root/DCIM"
      val img1 =
        StorageItem(
          path = "$dcimDir/a.jpg",
          parentPath = dcimDir,
          displayName = "a.jpg",
          extension = "jpg",
          mimeType = "image/jpeg",
          sizeBytes = 1000L,
          lastModifiedMillis = 1700000001000L,
          isDirectory = false,
        )
      val img2 =
        StorageItem(
          path = "$dcimDir/b.png",
          parentPath = dcimDir,
          displayName = "b.png",
          extension = "png",
          mimeType = "image/png",
          sizeBytes = 2000L,
          lastModifiedMillis = 1700000002000L,
          isDirectory = false,
        )

      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(root, "内部ストレージ", StorageKind.INTERNAL)),
          folderItems = mutableMapOf(dcimDir to mutableListOf(img1, img2)),
        )
      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      // Default media grid column count is 4
      assertEquals(AppSettings.DEFAULT_MEDIA_GRID_COLUMNS, viewModel.uiState.value.appSettings.mediaGridColumns)
      assertEquals(4, viewModel.uiState.value.appSettings.mediaGridColumns)

      viewModel.updateMediaGridColumns(3)
      advanceUntilIdle()
      assertEquals(3, viewModel.uiState.value.appSettings.mediaGridColumns)

      viewModel.updateMediaGridColumns(5)
      advanceUntilIdle()
      assertEquals(5, viewModel.uiState.value.appSettings.mediaGridColumns)

      // Open image folder and preview img1
      viewModel.openFolder(
        StorageItem(
          path = dcimDir,
          parentPath = root,
          displayName = "DCIM",
          extension = null,
          mimeType = "inode/directory",
          sizeBytes = null,
          lastModifiedMillis = 1700000000000L,
          isDirectory = true,
        ),
      )
      advanceUntilIdle()
      viewModel.requestOpenFile(img1)
      val viewer1 = viewModel.uiState.value.activeViewer as? ActiveViewerState.ImageViewer
      assertNotNull(viewer1)
      assertEquals(2, viewer1!!.items.size)

      // Delete first image while staying in viewer -> viewer retains remaining image
      viewModel.deleteImageFromViewer(img1)
      advanceUntilIdle()
      val viewer2 = viewModel.uiState.value.activeViewer as? ActiveViewerState.ImageViewer
      assertNotNull(viewer2)
      assertEquals(listOf(img2), viewer2!!.items)
      assertEquals(1, repo.trashStore.size)

      // Delete last image -> viewer closes automatically
      viewModel.deleteImageFromViewer(img2)
      advanceUntilIdle()
      assertNull(viewModel.uiState.value.activeViewer)
      assertEquals(2, repo.trashStore.size)

      // GPS coordinates count as rich metadata
      assertTrue(FileExtraMetadata(gpsLatitude = 35.681236, gpsLongitude = 139.767125).hasRichMetadata)
    }

  @Test
  fun `editor history supports undo redo and clears redo branch on new commit`() {
    var history = EditorHistoryState()
    assertFalse(history.canUndo)
    assertFalse(history.canRedo)

    val step1 =
      ImageEditorDocumentState(
        crop = CropTransformState(rotationQuarterTurns = 1, flipHorizontal = true),
      )
    history = history.commit(step1)
    assertTrue(history.canUndo)
    assertFalse(history.canRedo)
    assertEquals(1, history.current.crop.rotationQuarterTurns)
    assertTrue(history.current.crop.flipHorizontal)

    val step2 =
      step1.copy(
        strokes =
          listOf(
            EditorStroke(
              id = 1L,
              kind = StrokeKind.PEN,
              points = listOf(NormalizedPoint(0.1f, 0.2f), NormalizedPoint(0.5f, 0.6f)),
              colorArgb = 0xFFE53935.toInt(),
              strokeWidthRatio = 0.01f,
            ),
          ),
      )
    history = history.commit(step2)
    assertEquals(1, history.current.strokes.size)

    history = history.undo()
    assertTrue(history.canUndo)
    assertTrue(history.canRedo)
    assertEquals(0, history.current.strokes.size)
    assertTrue(history.current.crop.flipHorizontal)

    history = history.redo()
    assertEquals(1, history.current.strokes.size)
    assertFalse(history.canRedo)

    history = history.undo()
    val stepBranch =
      history.current.copy(
        crop = history.current.crop.copy(straightenDegrees = 12f),
      )
    history = history.commit(stepBranch)
    assertFalse(history.canRedo)
    assertEquals(12f, history.current.crop.straightenDegrees, 0.001f)
  }

  @Test
  fun `crop geometry computes aspect rects, locked resize, pan, and quad bounds`() {
    val stageAspect = 4f / 3f
    val squareTarget = CropGeometryUtils.resolveTargetOutputAspect(CropAspectRatio.SQUARE_1_1, stageAspect)
    assertNotNull(squareTarget)
    val squareRect = CropGeometryUtils.computeCenteredCropRect(squareTarget, stageAspect)
    val visualWidth = squareRect.width * stageAspect
    val visualHeight = squareRect.height
    assertEquals(1f, visualWidth / visualHeight, 0.02f)

    val resized =
      CropGeometryUtils.resizeCropRect(
        current = squareRect,
        handle = CropDragHandle.BOTTOM_RIGHT,
        dx = -0.15f,
        dy = -0.15f,
        targetVisualAspect = squareTarget,
        stageAspect = stageAspect,
      )
    assertEquals(1f, (resized.width * stageAspect) / resized.height, 0.03f)

    val panned = CropGeometryUtils.panCropRect(resized, dx = 0.5f, dy = -0.5f)
    assertTrue(panned.left >= 0f && panned.right <= 1f)
    assertTrue(panned.top >= 0f && panned.bottom <= 1f)
    assertEquals(resized.width, panned.width, 0.001f)
    assertEquals(resized.height, panned.height, 0.001f)

    val movedQuad =
      QuadCorners.DEFAULT.updateCorner(FreeCornerHandle.TOP_LEFT, dx = 2f, dy = 2f)
    assertTrue(movedQuad.topLeft.x <= movedQuad.topRight.x - 0.2f)
    assertTrue(movedQuad.topLeft.y <= movedQuad.bottomLeft.y - 0.2f)

    assertEquals("vacation_edited.png", CropGeometryUtils.buildEditedCopyFileName("vacation.PNG"))
    assertEquals("scan_edited.jpg", CropGeometryUtils.buildEditedCopyFileName("scan.bmp"))
  }

  @Test
  fun `viewmodel opens image editor and handles copy overwrite and discard navigation`() =
    runTest {
      val root = "/storage/emulated/0"
      val dcimDir = "$root/DCIM"
      val img =
        StorageItem(
          path = "$dcimDir/sunset.jpg",
          parentPath = dcimDir,
          displayName = "sunset.jpg",
          extension = "jpg",
          mimeType = "image/jpeg",
          sizeBytes = 128L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(root, "内部ストレージ", StorageKind.INTERNAL)),
          folderItems =
            mutableMapOf(
              root to
                mutableListOf(
                  StorageItem(
                    path = dcimDir,
                    parentPath = root,
                    displayName = "DCIM",
                    extension = null,
                    mimeType = "inode/directory",
                    sizeBytes = null,
                    lastModifiedMillis = 1700000000000L,
                    isDirectory = true,
                  ),
                ),
              dcimDir to mutableListOf(img),
            ),
          fileContents = mutableMapOf(img.path to byteArrayOf(1, 2, 3, 4)),
        )

      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()
      viewModel.openFolder(repo.folderItems[root]!!.first())
      advanceUntilIdle()
      viewModel.requestOpenFile(img)

      val viewerBefore = viewModel.uiState.value.activeViewer as? ActiveViewerState.ImageViewer
      assertNotNull(viewerBefore)

      viewModel.openImageEditor(img)
      val editorState = viewModel.uiState.value.activeViewer as? ActiveViewerState.ImageEditor
      assertNotNull(editorState)
      assertEquals(img, editorState!!.primaryItem)

      // Discard / close returns to previous ImageViewer
      viewModel.closeImageEditor()
      assertEquals(viewerBefore, viewModel.uiState.value.activeViewer)

      // Save as copy inserts edited file and opens it in ImageViewer
      viewModel.openImageEditor(img)
      val copySaved = viewModel.saveEditedImageAsCopy(img, "sunset_edited.jpg", byteArrayOf(9, 8, 7, 6, 5))
      advanceUntilIdle()
      assertTrue(copySaved)
      val afterCopyViewer = viewModel.uiState.value.activeViewer as? ActiveViewerState.ImageViewer
      assertNotNull(afterCopyViewer)
      assertEquals(2, afterCopyViewer!!.items.size)
      assertEquals("sunset_edited.jpg", afterCopyViewer.items[afterCopyViewer.initialIndex].displayName)
      assertEquals(5, repo.fileContents["$dcimDir/sunset_edited.jpg"]?.size)

      // Overwrite updates item metadata and returns to ImageViewer on same image
      val editedCopy = afterCopyViewer.items[afterCopyViewer.initialIndex]
      viewModel.openImageEditor(editedCopy)
      val overwritten = viewModel.saveEditedImageOverwrite(editedCopy, byteArrayOf(10, 20, 30))
      advanceUntilIdle()
      assertTrue(overwritten)
      val afterOverwriteViewer = viewModel.uiState.value.activeViewer as? ActiveViewerState.ImageViewer
      assertNotNull(afterOverwriteViewer)
      assertEquals(3L, afterOverwriteViewer!!.items[afterOverwriteViewer.initialIndex].sizeBytes)
      assertArrayEquals(byteArrayOf(10, 20, 30), repo.fileContents[editedCopy.path])
    }

  @Test
  fun `search matching includes extensions even when displayName omits extension`() {
    val normalFile =
      StorageItem(
        path = "/storage/emulated/0/Docs/quarterly_report.PDF",
        parentPath = "/storage/emulated/0/Docs",
        displayName = "quarterly_report.PDF",
        extension = "pdf",
        mimeType = "application/pdf",
        sizeBytes = 1024L,
        lastModifiedMillis = 1700000000000L,
        isDirectory = false,
      )
    val safNoExtInTitle =
      StorageItem(
        path = "content://tree/doc1",
        parentPath = "content://tree",
        displayName = "vacation_clip",
        extension = "mp4",
        mimeType = "video/mp4",
        sizeBytes = 4096L,
        lastModifiedMillis = 1700000000000L,
        isDirectory = false,
        isSaf = true,
      )
    val folderItem =
      StorageItem(
        path = "/storage/emulated/0/pdf_notes",
        parentPath = "/storage/emulated/0",
        displayName = "pdf_notes",
        extension = null,
        mimeType = "inode/directory",
        sizeBytes = null,
        lastModifiedMillis = 1700000000000L,
        isDirectory = true,
      )

    assertEquals("quarterly_report.PDF", FileFormatUtils.searchableName(normalFile))
    assertEquals("vacation_clip.mp4", FileFormatUtils.searchableName(safNoExtInTitle))

    assertTrue(FileFormatUtils.matchesSearchQuery(normalFile, ".pdf"))
    assertTrue(FileFormatUtils.matchesSearchQuery(normalFile, "report.pdf"))
    assertTrue(FileFormatUtils.matchesSearchQuery(normalFile, "PDF"))
    assertTrue(FileFormatUtils.matchesSearchQuery(safNoExtInTitle, ".mp4"))
    assertTrue(FileFormatUtils.matchesSearchQuery(safNoExtInTitle, "clip.mp4"))
    assertFalse(FileFormatUtils.matchesSearchQuery(safNoExtInTitle, ".pdf"))
    assertTrue(FileFormatUtils.matchesSearchQuery(folderItem, "pdf_notes"))
    assertFalse(FileFormatUtils.matchesSearchQuery(folderItem, ".pdf"))
  }

  @Test
  fun `folder search scopes strictly below current directory and global search spans all storage roots`() =
    runTest {
      val internalRoot = "/storage/emulated/0"
      val workDirPath = "$internalRoot/Work"
      val subDirAPath = "$workDirPath/SubA"
      val subDirBPath = "$subDirAPath/SubB"
      val siblingDirPath = "$internalRoot/Personal"
      val safUri = "content://com.android.externalstorage.documents/tree/ABCD-1234%3A"

      val workDir =
        StorageItem(
          path = workDirPath,
          parentPath = internalRoot,
          displayName = "Work",
          extension = null,
          mimeType = "inode/directory",
          sizeBytes = null,
          lastModifiedMillis = 1700000000000L,
          isDirectory = true,
        )
      val personalDir =
        StorageItem(
          path = siblingDirPath,
          parentPath = internalRoot,
          displayName = "Personal",
          extension = null,
          mimeType = "inode/directory",
          sizeBytes = null,
          lastModifiedMillis = 1700000000000L,
          isDirectory = true,
        )
      val subDirA =
        StorageItem(
          path = subDirAPath,
          parentPath = workDirPath,
          displayName = "SubA",
          extension = null,
          mimeType = "inode/directory",
          sizeBytes = null,
          lastModifiedMillis = 1700000000000L,
          isDirectory = true,
        )
      val subDirB =
        StorageItem(
          path = subDirBPath,
          parentPath = subDirAPath,
          displayName = "SubB",
          extension = null,
          mimeType = "inode/directory",
          sizeBytes = null,
          lastModifiedMillis = 1700000000000L,
          isDirectory = true,
        )
      val parentTarget =
        StorageItem(
          path = "$internalRoot/root_target.pdf",
          parentPath = internalRoot,
          displayName = "root_target.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 100L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val directTarget =
        StorageItem(
          path = "$workDirPath/direct_target.pdf",
          parentPath = workDirPath,
          displayName = "direct_target.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 200L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val deepTarget =
        StorageItem(
          path = "$subDirBPath/nested_target.pdf",
          parentPath = subDirBPath,
          displayName = "nested_target.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 300L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val siblingTarget =
        StorageItem(
          path = "$siblingDirPath/sibling_target.pdf",
          parentPath = siblingDirPath,
          displayName = "sibling_target.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 400L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val safTarget =
        StorageItem(
          path = "$safUri/external_target.pdf",
          parentPath = safUri,
          displayName = "external_target.pdf",
          extension = "pdf",
          mimeType = "application/pdf",
          sizeBytes = 500L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
          isSaf = true,
          safTreeUri = safUri,
        )

      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots =
            mutableListOf(
              StorageRoot(internalRoot, "内部ストレージ", StorageKind.INTERNAL),
              StorageRoot(
                path = safUri,
                displayName = "SD Card",
                kind = StorageKind.SAF_TREE,
                isSaf = true,
                treeUriString = safUri,
                rootDocumentId = "primary:",
              ),
            ),
          folderItems =
            mutableMapOf(
              internalRoot to mutableListOf(workDir, personalDir, parentTarget),
              workDirPath to mutableListOf(subDirA, directTarget),
              subDirAPath to mutableListOf(subDirB),
              subDirBPath to mutableListOf(deepTarget),
              siblingDirPath to mutableListOf(siblingTarget),
              safUri to mutableListOf(safTarget),
            ),
        )

      val viewModel = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()

      // Navigate into /storage/emulated/0/Work
      viewModel.openFolder(workDir)
      advanceUntilIdle()

      // Folder search by extension ".pdf" must find direct and deep descendants inside Work,
      // but exclude parent_target.pdf, sibling_target.pdf, and external_target.pdf
      viewModel.onSearchQueryChange(".pdf")
      advanceUntilIdle()
      val scopedPaths = viewModel.uiState.value.filteredItems.map { it.path }.toSet()
      assertEquals(setOf(directTarget.path, deepTarget.path), scopedPaths)

      // Searching for the current folder's own name ("Work") MUST include the opened folder itself
      // (while still excluding parent/sibling folders outside Work)
      viewModel.onSearchQueryChange("Work")
      advanceUntilIdle()
      val workMatches = viewModel.uiState.value.filteredItems
      assertTrue(workMatches.any { it.path == workDirPath })

      // Tapping the current folder itself clears search without duplicating it in breadcrumbs
      viewModel.openFolder(workMatches.single { it.path == workDirPath })
      advanceUntilIdle()
      assertEquals(listOf(internalRoot, workDirPath), viewModel.uiState.value.breadcrumbs.map { it.path })

      // Opening a deep folder found via search preserves intermediate breadcrumbs
      viewModel.onSearchQueryChange("SubB")
      advanceUntilIdle()
      val foundSubB = viewModel.uiState.value.filteredItems.single { it.path == subDirBPath }
      viewModel.openFolder(foundSubB)
      advanceUntilIdle()
      assertEquals(
        listOf(internalRoot, workDirPath, subDirAPath, subDirBPath),
        viewModel.uiState.value.breadcrumbs.map { it.path },
      )

      // Global search via side menu searches across ALL storage roots (internal + SAF)
      viewModel.onGlobalSearchQueryChange("target.pdf")
      advanceUntilIdle()
      val globalPaths = viewModel.uiState.value.globalSearchResults.map { it.path }.toSet()
      assertEquals(
        setOf(
          parentTarget.path,
          directTarget.path,
          deepTarget.path,
          siblingTarget.path,
          safTarget.path,
        ),
        globalPaths,
      )

      // Opening global search screen and jumping to a found item's location closes global search and opens that folder
      viewModel.openGlobalSearch()
      assertTrue(viewModel.uiState.value.isGlobalSearchOpen)
      viewModel.openLocationInMainStorage(siblingTarget)
      advanceUntilIdle()
      assertFalse(viewModel.uiState.value.isGlobalSearchOpen)
      assertEquals(siblingDirPath, viewModel.uiState.value.currentFolderNode?.path)
      assertEquals(listOf(internalRoot, siblingDirPath), viewModel.uiState.value.breadcrumbs.map { it.path })
    }

  @Test
  fun `resamplePcm16Streaming converts 44100Hz mono to 48000Hz stereo and patches FLAC STREAMINFO`() {
    val workDir = Files.createTempDirectory("locus_audio_dsp_test").toFile()
    try {
      // 1) Resample 44100 Hz mono (4410 frames = 100ms) -> 48000 Hz stereo (expected 4800 frames)
      val rawPcm = File(workDir, "mono_44k.raw")
      val srcFrames = 4410
      val monoBytes = ByteBuffer.allocate(srcFrames * 2).order(ByteOrder.LITTLE_ENDIAN)
      for (i in 0 until srcFrames) {
        monoBytes.putShort(((i * 7) % 3000).toShort())
      }
      rawPcm.writeBytes(monoBytes.array())

      var totalOutBytes = 0
      var lastSampleLeft: Short = 0
      var lastSampleRight: Short = 0
      val totalDstFrames =
        MediaConverterEngine.resamplePcm16Streaming(
          rawPcmFile = rawPcm,
          srcRate = 44_100,
          srcChannels = 1,
          dstRate = 48_000,
          dstChannels = 2,
          chunkFrames = 960,
        ) { bytes, byteCount, _ ->
          assertTrue(byteCount > 0)
          assertEquals(0, byteCount % 4)
          totalOutBytes += byteCount
          val bb = ByteBuffer.wrap(bytes, 0, byteCount).order(ByteOrder.LITTLE_ENDIAN)
          while (bb.remaining() >= 4) {
            lastSampleLeft = bb.short
            lastSampleRight = bb.short
            assertEquals(lastSampleLeft, lastSampleRight)
          }
        }
      assertEquals(4800L, totalDstFrames)
      assertEquals(4800 * 4, totalOutBytes)

      // 2) Patch FLAC STREAMINFO totalSamples (preserving bitsPerSample low bits in upper nibble of byte 21)
      val fakeFlac = File(workDir, "test.flac")
      val headerAndFrame = ByteArray(48)
      headerAndFrame[0] = 'f'.code.toByte()
      headerAndFrame[1] = 'L'.code.toByte()
      headerAndFrame[2] = 'a'.code.toByte()
      headerAndFrame[3] = 'C'.code.toByte()
      headerAndFrame[4] = 0x80.toByte() // last metadata block, type 0 = STREAMINFO
      headerAndFrame[7] = 34 // STREAMINFO length = 34
      headerAndFrame[21] = 0xF0.toByte() // upper 4 bits = 15 (16-bit PCM - 1)
      fakeFlac.writeBytes(headerAndFrame)

      val expectedSamples = 96_000L
      MediaConverterEngine.patchFlacStreamInfoTotalSamples(fakeFlac, expectedSamples)
      val patched = fakeFlac.readBytes()
      assertEquals(0xF0, patched[21].toInt() and 0xF0)
      val decodedSamples =
        ((patched[21].toLong() and 0x0FL) shl 32) or
          ((patched[22].toLong() and 0xFFL) shl 24) or
          ((patched[23].toLong() and 0xFFL) shl 16) or
          ((patched[24].toLong() and 0xFFL) shl 8) or
          (patched[25].toLong() and 0xFFL)
      assertEquals(expectedSamples, decodedSamples)
    } finally {
      workDir.deleteRecursively()
    }
  }

  @Test
  fun `conversion capability analyzer supports opus ogg flac targets and picker global search finds deep files`() =
    runTest {
      val opusItem =
        StorageItem(
          path = "/storage/emulated/0/Music/voice.opus",
          parentPath = "/storage/emulated/0/Music",
          displayName = "voice.opus",
          extension = "opus",
          mimeType = "audio/opus",
          sizeBytes = 1024L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val videoItem =
        StorageItem(
          path = "/storage/emulated/0/Movies/clip.mp4",
          parentPath = "/storage/emulated/0/Movies",
          displayName = "clip.mp4",
          extension = "mp4",
          mimeType = "video/mp4",
          sizeBytes = 8192L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      assertEquals(ConversionSourceCategory.AUDIO, ConversionCapabilityAnalyzer.detectSourceCategory(opusItem))
      assertEquals(ConversionSourceCategory.VIDEO, ConversionCapabilityAnalyzer.detectSourceCategory(videoItem))
      assertTrue(
        ConversionCapabilityAnalyzer.availableTargetsFor(listOf(videoItem)).containsAll(
          listOf(ConversionTargetFormat.M4A, ConversionTargetFormat.FLAC, ConversionTargetFormat.WAV),
        ),
      )
      assertTrue(
        ConversionCapabilityAnalyzer.availableTargetsFor(listOf(opusItem)).containsAll(
          listOf(ConversionTargetFormat.M4A, ConversionTargetFormat.FLAC, ConversionTargetFormat.WAV),
        ),
      )

      val root = "/storage/emulated/0"
      val subDir = "$root/Movies/Trips"
      val deepClip =
        StorageItem(
          path = "$subDir/holiday_clip.mp4",
          parentPath = subDir,
          displayName = "holiday_clip.mp4",
          extension = "mp4",
          mimeType = "video/mp4",
          sizeBytes = 4096L,
          lastModifiedMillis = 1700000000000L,
          isDirectory = false,
        )
      val repo =
        FakeFileRepository(
          permissionGranted = true,
          roots = mutableListOf(StorageRoot(root, "内部ストレージ", StorageKind.INTERNAL)),
          folderItems =
            mutableMapOf(
              root to mutableListOf(StorageItem("$root/Movies", root, "Movies", null, "inode/directory", null, null, true)),
              "$root/Movies" to mutableListOf(StorageItem(subDir, "$root/Movies", "Trips", null, "inode/directory", null, null, true)),
              subDir to mutableListOf(deepClip),
            ),
        )
      val vm = LocusViewModel(repo, FakeSettingsRepository())
      advanceUntilIdle()
      val searchRes = vm.searchPickerAllStorage("holiday").getOrThrow()
      assertEquals(listOf(deepClip.path), searchRes.map { it.path })
    }
}
