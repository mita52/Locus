package com.example

import android.content.Context
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import com.example.data.AppSettings
import com.example.data.AppThemeMode
import com.example.data.BatchOperationResult
import com.example.data.BreadcrumbNode
import com.example.data.CreateEntryResult
import com.example.data.DataStoreSettingsRepository
import com.example.data.FileDetailsInfo
import com.example.data.FileRepository
import com.example.data.FileViewMode
import com.example.data.InstalledAppInfo
import com.example.data.ManagementCategory
import com.example.data.MoveConflictResolution
import com.example.data.MoveResult
import com.example.data.RenameResult
import com.example.data.SettingsRepository
import com.example.data.SortBy
import com.example.data.SortOrder
import com.example.data.StorageItem
import com.example.data.StorageRoot
import com.example.data.TransferMode
import com.example.data.TrashedEntry
import com.example.data.UiScalePreset
import com.example.data.UnmountedExternalVolume
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.ui.LocusUiState
import com.example.ui.LocusViewModel
import com.example.ui.screens.LocusBrowserScreen
import com.example.ui.screens.OnboardingScreen
import com.example.ui.theme.LocusTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OnboardingTest {

  @get:Rule val composeRule = createComposeRule()

  private val testDispatcher = StandardTestDispatcher()

  @Before
  fun setUp() {
    Dispatchers.setMain(testDispatcher)
  }

  @After
  fun tearDown() {
    Dispatchers.resetMain()
  }

  private class InMemorySettingsRepository(initialCompleted: Boolean = false) : SettingsRepository {
    private val state = MutableStateFlow(AppSettings(hasCompletedOnboarding = initialCompleted))
    override val settingsFlow: Flow<AppSettings> = state

    override suspend fun setThemeMode(mode: AppThemeMode) {
      state.value = state.value.copy(themeMode = mode)
    }

    override suspend fun setUiScalePreset(preset: UiScalePreset) {}

    override suspend fun setViewMode(mode: FileViewMode) {}

    override suspend fun setImageCategoryViewMode(mode: FileViewMode) {}

    override suspend fun setVideoCategoryViewMode(mode: FileViewMode) {}

    override suspend fun setOtherCategoryViewMode(mode: FileViewMode) {}

    override suspend fun setMediaGridColumns(columns: Int) {}

    override suspend fun setShowExtensions(show: Boolean) {}

    override suspend fun setShowSystemApps(show: Boolean) {}

    override suspend fun setVideoLoopEnabled(enabled: Boolean) {}

    override suspend fun setVideoSeekSeconds(seconds: Int) {}

    override suspend fun setVideoQuality(quality: VideoQualityPreset) {}

    override suspend fun setVideoOrientationMode(mode: VideoOrientationMode) {}

    override suspend fun setSortBy(sortBy: SortBy) {}

    override suspend fun setSortOrder(sortOrder: SortOrder) {}

    override suspend fun setSort(sortBy: SortBy, sortOrder: SortOrder) {}

    override suspend fun setOnboardingCompleted(completed: Boolean) {
      state.value = state.value.copy(hasCompletedOnboarding = completed)
    }
  }

  private class MinimalFileRepository : FileRepository {
    override fun hasAllFilesAccess(): Boolean = false

    override suspend fun getStorageRoots(): List<StorageRoot> = emptyList()

    override suspend fun getUnmountedExternalVolumes(): List<UnmountedExternalVolume> = emptyList()

    override suspend fun persistSafTree(treeUriString: String): Result<StorageRoot> =
      Result.failure(UnsupportedOperationException())

    override suspend fun releaseSafTree(treeUriString: String): Result<Unit> = Result.success(Unit)

    override suspend fun listChildren(directoryPath: String): Result<List<StorageItem>> =
      Result.success(emptyList())

    override suspend fun listSubfolders(directoryPath: String): Result<List<StorageItem>> =
      Result.success(emptyList())

    override suspend fun getFileDetails(item: StorageItem): Result<FileDetailsInfo> =
      Result.failure(UnsupportedOperationException())

    override suspend fun transferFile(
      item: StorageItem,
      targetNode: BreadcrumbNode,
      mode: TransferMode,
      resolution: MoveConflictResolution,
      onProgress: (Float?) -> Unit,
    ): MoveResult = MoveResult.Failure("stub")

    override suspend fun renameItem(item: StorageItem, newName: String): RenameResult =
      RenameResult.Failure("stub")

    override suspend fun createEntry(
      parentNode: BreadcrumbNode,
      name: String,
      isDirectory: Boolean,
    ): CreateEntryResult = CreateEntryResult.Failure("stub")

    override suspend fun readFileBytes(item: StorageItem, maxBytes: Int): Result<Pair<ByteArray, Boolean>> =
      Result.success(ByteArray(0) to false)

    override suspend fun writeFileBytes(item: StorageItem, bytes: ByteArray): Result<Unit> =
      Result.success(Unit)

    override suspend fun saveNewImageCopy(
      sourceItem: StorageItem,
      desiredName: String,
      bytes: ByteArray,
    ): Result<StorageItem> = Result.failure(UnsupportedOperationException())

    override suspend fun moveToTrash(items: List<StorageItem>): BatchOperationResult =
      BatchOperationResult(0, emptyList())

    override suspend fun listTrashItems(): Result<List<TrashedEntry>> = Result.success(emptyList())

    override suspend fun restoreTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
      BatchOperationResult(0, emptyList())

    override suspend fun permanentlyDeleteTrashItems(entries: List<TrashedEntry>): BatchOperationResult =
      BatchOperationResult(0, emptyList())

    override suspend fun scanCategorySummary(includeSystemApps: Boolean): Result<Map<ManagementCategory, Int>> =
      Result.success(emptyMap())

    override suspend fun scanCategoryFiles(category: ManagementCategory): Result<List<StorageItem>> =
      Result.success(emptyList())

    override suspend fun listInstalledApps(includeSystemApps: Boolean): Result<List<InstalledAppInfo>> =
      Result.success(emptyList())
  }

  @Test
  fun `dataStore settings repository persists onboarding completion flag`() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val repo = DataStoreSettingsRepository(context)
    runBlocking {
      repo.setOnboardingCompleted(false)
      assertFalse(repo.settingsFlow.first().hasCompletedOnboarding)
      repo.setOnboardingCompleted(true)
      val reloaded = DataStoreSettingsRepository(context)
      assertTrue(reloaded.settingsFlow.first().hasCompletedOnboarding)
    }
  }

  @Test
  fun `viewModel shows onboarding only on first launch until completed`() = runTest {
    val settingsRepo = InMemorySettingsRepository(initialCompleted = false)
    val vm = LocusViewModel(MinimalFileRepository(), settingsRepo)
    advanceUntilIdle()

    assertTrue(vm.uiState.value.showOnboarding)

    vm.completeOnboarding()
    advanceUntilIdle()

    assertFalse(vm.uiState.value.showOnboarding)
    assertTrue(vm.uiState.value.appSettings.hasCompletedOnboarding)

    // Subsequent launch with persisted flag does not show onboarding
    val secondVm = LocusViewModel(MinimalFileRepository(), settingsRepo)
    advanceUntilIdle()
    assertFalse(secondVm.uiState.value.showOnboarding)
  }

  @Test
  fun `onboarding screen walks through welcome permission theme and ready steps`() {
    var hasPermission by mutableStateOf(false)
    var themeMode by mutableStateOf(AppThemeMode.SYSTEM)
    var permissionRequestedCount = 0
    var completedCount = 0

    composeRule.setContent {
      LocusTheme(darkTheme = themeMode == AppThemeMode.DARK) {
        OnboardingScreen(
          hasPermission = hasPermission,
          currentThemeMode = themeMode,
          onRequestAllFilesPermission = {
            permissionRequestedCount++
            hasPermission = true
          },
          onSelectThemeMode = { themeMode = it },
          onCompleteOnboarding = { completedCount++ },
        )
      }
    }

    composeRule.mainClock.advanceTimeBy(1200)
    composeRule.waitForIdle()

    // Step 1: Welcome
    composeRule.onNodeWithTag("onboarding_app_icon").assertIsDisplayed()
    composeRule.onNodeWithTag("onboarding_welcome_title").assertIsDisplayed()
    composeRule.onNodeWithText("Locusへようこそ").assertIsDisplayed()
    composeRule.onNodeWithTag("onboarding_start_button").assertIsDisplayed().performClick()

    composeRule.mainClock.advanceTimeBy(500)
    composeRule.waitForIdle()

    // Step 2: Permission -> Grant -> auto-advance to Theme
    composeRule.onNodeWithTag("onboarding_permission_title").assertIsDisplayed()
    composeRule.onNodeWithTag("onboarding_grant_permission_button").performClick()
    assertEquals(1, permissionRequestedCount)

    composeRule.mainClock.advanceTimeBy(1000)
    composeRule.waitForIdle()

    // Step 3: Theme selection
    composeRule.onNodeWithTag("onboarding_theme_title").assertIsDisplayed()
    composeRule.onNodeWithTag("onboarding_theme_option_DARK").performScrollTo().performClick()
    composeRule.waitForIdle()
    assertEquals(AppThemeMode.DARK, themeMode)
    composeRule.onNodeWithTag("onboarding_theme_next_button").performClick()

    composeRule.mainClock.advanceTimeBy(1200)
    composeRule.waitForIdle()

    // Step 4: Ready
    composeRule.onNodeWithTag("onboarding_ready_title").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("準備完了！").assertIsDisplayed()
    composeRule.onNodeWithText("セットアップが完了しました").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("onboarding_finish_button").performClick()

    assertEquals(1, completedCount)
  }

  @Test
  fun `browser screen renders onboarding when first launch and hides it after completion`() {
    val snackbarHostState = SnackbarHostState()
    var state by
      mutableStateOf(
        LocusUiState(
          hasLoadedSettings = true,
          isBootstrappingSettings = false,
          appSettings = AppSettings(hasCompletedOnboarding = false),
        ),
      )

    composeRule.setContent {
      LocusTheme(darkTheme = false) {
        LocusBrowserScreen(
          uiState = state,
          snackbarHostState = snackbarHostState,
          onSelectTab = {},
          onOpenSettings = {},
          onCloseSettings = {},
          onSelectThemeMode = {},
          onSelectViewMode = {},
          onToggleShowExtensions = {},
          onToggleShowSystemApps = {},
          onRequestAllFilesPermission = {},
          onOpenStorageSelector = {},
          onCloseStorageSelector = {},
          onSwitchRoot = {},
          onLaunchSafTreePicker = {},
          onReleaseSafRoot = {},
          onNavigateUp = {},
          onNavigateBreadcrumb = {},
          onSearchQueryChange = {},
          onFolderClick = {},
          onFileClick = {},
          onFileDetailsClick = {},
          onOpenWithExternal = {},
          onShareItem = {},
          onEnterSelectionMode = {},
          onToggleItemSelection = {},
          onToggleSelectAllItems = {},
          onClearSelection = {},
          onMoveSelectedItems = {},
          onCopySelectedItems = {},
          onTrashSelectedItems = {},
          onMoveToTrash = {},
          onShowContextMenu = {},
          onDismissContextMenu = {},
          onStartCopy = {},
          onOpenRename = {},
          onConfirmRename = {},
          onDismissRename = {},
          onOpenCreateDialog = {},
          onConfirmCreateEntry = { _, _ -> },
          onDismissCreateDialog = {},
          onRetry = {},
          onDismissDetails = {},
          onStartMove = {},
          onDismissMoveFlow = {},
          onSwitchPickerRoot = {},
          onOpenPickerFolder = {},
          onNavigatePickerBreadcrumb = {},
          onSelectMoveDestination = {},
          onBackFromMoveConfirm = {},
          onExecuteMove = {},
          onDismissConflictDialog = {},
          onOpenCategory = {},
          onCloseCategory = {},
          onRefreshCategorySummary = {},
          onRefreshInstalledApps = {},
          onCategorySearchChange = {},
          onLaunchApp = {},
          onOpenAppSystemSettings = {},
          onOpenAppDetails = {},
          onDismissAppDetails = {},
          onEnterTrashSelection = {},
          onToggleTrashSelection = {},
          onToggleSelectAllTrash = {},
          onClearTrashSelection = {},
          onRestoreTrash = {},
          onRequestPermanentDelete = {},
          onConfirmPermanentDelete = {},
          onDismissPermanentDelete = {},
          onCloseViewer = {},
          onChangeTextViewerCharset = {},
          onSaveTextViewerContent = {},
          onShowCopiedNotice = {},
          onCompleteOnboarding = {
            state = state.copy(appSettings = state.appSettings.copy(hasCompletedOnboarding = true))
          },
        )
      }
    }

    composeRule.mainClock.advanceTimeBy(1200)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("onboarding_screen").assertIsDisplayed()
    composeRule.onNodeWithText("Locusへようこそ").assertIsDisplayed()

    // Mark completed -> browser renders
    state = state.copy(appSettings = state.appSettings.copy(hasCompletedOnboarding = true), hasPermission = true)
    composeRule.mainClock.advanceTimeBy(600)
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("open_drawer_button").assertIsDisplayed()
  }
}
