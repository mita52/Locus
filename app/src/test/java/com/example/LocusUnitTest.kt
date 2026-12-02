package com.example

import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
import com.example.data.BreadcrumbNode
import com.example.data.CreateEntryResult
import com.example.data.FileCategory
import com.example.data.FileDetailsInfo
import com.example.data.FileExtraMetadata
import com.example.data.FileFormatUtils
import com.example.data.FileRepository
import com.example.data.FileThumbnailLoader
import com.example.data.FileViewMode
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.RenameResult
import com.example.data.SettingsRepository
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.data.TextEncodingUtils
import com.example.data.TransferMode
import com.example.data.TrashedEntry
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
import java.nio.charset.Charset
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
      return Result.success(Unit)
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
        if (category == ManagementCategory.RECENT) {
          allFiles
        } else {
          allFiles.filter { FileFormatUtils.mapToManagementCategory(it) == category }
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

    AudioPlaybackStateHolder.clear()
    assertNull(AudioPlaybackStateHolder.state.value.activeItem)
    assertFalse(AudioPlaybackStateHolder.state.value.isPlaying)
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
}
