package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import com.example.data.BreadcrumbNode
import com.example.data.StorageItem
import com.example.data.StorageKind
import com.example.data.StorageRoot
import com.example.ui.LocusUiState
import com.example.ui.MainTab
import com.example.ui.components.ConvertPickerFilter
import com.example.ui.components.InAppConvertFilePickerSheet
import com.example.ui.screens.ConvertScreen
import com.example.ui.theme.LocusTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class InAppConvertFilePickerTest {

  @get:Rule val composeRule = createComposeRule()

  private fun sampleLocalItem(
    name: String,
    mime: String,
    dir: String = "/storage/emulated/0/Pictures",
  ): StorageItem =
    StorageItem(
      path = "$dir/$name",
      parentPath = dir,
      displayName = name,
      extension = name.substringAfterLast('.', "").lowercase(),
      mimeType = mime,
      sizeBytes = 2048L,
      lastModifiedMillis = 1_700_000_000_000L,
      isDirectory = false,
    )

  @Test
  fun inAppConvertPickerSheet_enforcesCategoryLock() {
    val localRoot =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
        totalBytes = 64_000_000_000L,
        availableBytes = 32_000_000_000L,
      )
    val localImg = sampleLocalItem("vacation.jpg", "image/jpeg", "/storage/emulated/0")
    val localAudio = sampleLocalItem("song.mp3", "audio/mpeg", "/storage/emulated/0")

    var confirmedItems: List<StorageItem> = emptyList()

    composeRule.setContent {
      LocusTheme {
        InAppConvertFilePickerSheet(
          storageRoots = listOf(localRoot),
          initialRoot = localRoot,
          initialBreadcrumbs = listOf(BreadcrumbNode(path = localRoot.path, displayName = localRoot.displayName)),
          initialFilter = ConvertPickerFilter.ALL,
          existingSelectedItems = emptyList(),
          replaceExisting = true,
          hasAllFilesAccess = true,
          onLoadDirectory = { path ->
            if (path == localRoot.path) Result.success(listOf(localImg, localAudio)) else Result.success(emptyList())
          },
          onLoadCategoryFiles = { Result.success(emptyList()) },
          onConfirmSelection = { confirmedItems = it },
          onDismiss = {},
        )
      }
    }
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("in_app_convert_picker_sheet").assertIsDisplayed()
    composeRule.onNodeWithTag("convert_picker_root_${localRoot.displayName}").assertIsDisplayed()

    composeRule.waitUntil(3_000) {
      composeRule.onAllNodesWithTag("convert_picker_item_vacation.jpg").fetchSemanticsNodes().isNotEmpty()
    }
    composeRule.onNodeWithTag("convert_picker_item_vacation.jpg").assertIsDisplayed().performClick()
    composeRule.waitForIdle()

    // Selecting an image locks batch selection to IMAGE category & prevents audio addition
    composeRule.onNodeWithTag("convert_picker_lock_banner").assertIsDisplayed()
    composeRule.onNodeWithTag("convert_picker_list").performScrollToNode(hasTestTag("convert_picker_item_song.mp3"))
    composeRule.onNodeWithTag("convert_picker_item_song.mp3").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("convert_picker_confirm_button").performClick()
    composeRule.waitForIdle()

    assertEquals(1, confirmedItems.size)
    assertEquals(listOf("vacation.jpg"), confirmedItems.map { it.displayName })
  }

  @Test
  fun convertScreen_opensInAppPickerFromHeroButtonAndQuickCategoryCards() {
    val localRoot =
      StorageRoot(
        path = "/storage/emulated/0",
        displayName = "内部ストレージ",
        kind = StorageKind.INTERNAL,
        totalBytes = 64_000_000_000L,
        availableBytes = 32_000_000_000L,
      )
    val state =
      LocusUiState(
        selectedTab = MainTab.CONVERT,
        storageRoots = listOf(localRoot),
        activeRoot = localRoot,
        hasPermission = true,
      )

    composeRule.setContent {
      LocusTheme {
        ConvertScreen(
          uiState = state,
          onRemoveWorkspaceItem = {},
          onClearWorkspaceItems = {},
          onStartConversion = { _, _, _ -> },
          onCancelConversion = {},
          onOpenOutputFile = {},
          onOpenOutputLocation = {},
          onSelectWorkspaceItems = { _, _ -> },
          onLoadPickerDirectory = { Result.success(emptyList()) },
          onLoadPickerCategoryFiles = { Result.success(emptyList()) },
        )
      }
    }
    composeRule.waitForIdle()

    // Tapping primary button opens In-App Picker instead of external SAF documents
    composeRule.onNodeWithTag("convert_pick_files_button").assertIsDisplayed().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("in_app_convert_picker_sheet").assertIsDisplayed()

    composeRule.onNodeWithTag("convert_picker_close_button").performClick()
    composeRule.waitForIdle()
    assertTrue(composeRule.onAllNodesWithTag("in_app_convert_picker_sheet").fetchSemanticsNodes().isEmpty())

    // Tapping quick category card also opens the In-App Picker
    composeRule.onNodeWithTag("convert_quick_card_image").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("in_app_convert_picker_sheet").assertIsDisplayed()
  }
}
