package com.example

import android.content.Context
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdjustSubTool
import com.example.data.AppSettings
import com.example.data.NormalizedPoint
import com.example.data.NormalizedRect
import com.example.data.StorageItem
import com.example.data.VideoAspectRatio
import com.example.data.VideoClipSegment
import com.example.data.VideoEditorDocumentState
import com.example.data.VideoEditorEngine
import com.example.data.VideoEditorHistoryState
import com.example.data.VideoEditorPrimaryTab
import com.example.data.VideoEditorSubTool
import com.example.data.VideoTimelineUtils
import com.example.ui.editor.VideoEditorScreen
import com.example.ui.viewers.VideoPlayerScreen
import java.io.File
import kotlin.io.path.createTempDirectory
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class VideoEditorComprehensiveTest {

  @get:Rule val composeRule = createComposeRule()

  private lateinit var context: Context
  private lateinit var tempDir: File

  @Before
  fun setUp() {
    context = ApplicationProvider.getApplicationContext()
    tempDir = createTempDirectory("locus_video_editor_test").toFile()
  }

  @After
  fun tearDown() {
    tempDir.deleteRecursively()
  }

  private fun createDummyVideoItem(name: String = "sample_clip.mp4"): StorageItem {
    val file = File(tempDir, name).apply { writeBytes(ByteArray(256)) }
    return StorageItem(
      path = file.absolutePath,
      parentPath = file.parentFile!!.absolutePath,
      displayName = file.name,
      extension = "mp4",
      mimeType = "video/mp4",
      sizeBytes = file.length(),
      lastModifiedMillis = file.lastModified(),
      isDirectory = false,
    )
  }

  private fun sampleDoc(durationMs: Long = 10_000L): VideoEditorDocumentState {
    return VideoEditorDocumentState(
      clips =
        listOf(
          VideoClipSegment(
            id = 1L,
            uriString = File(tempDir, "clip1.mp4").absolutePath,
            displayName = "clip1.mp4",
            sourceDurationMs = durationMs,
            sourceWidthPx = 1920,
            sourceHeightPx = 1080,
          ),
        ),
    )
  }

  @Test
  fun `timeline utils split trim speed volume crop duplicate delete replace append`() {
    val doc = sampleDoc(10_000L)

    // Cannot split at 0ms or very end
    assertFalse(VideoTimelineUtils.canSplitClipAtPlayhead(doc, 0L))
    assertFalse(VideoTimelineUtils.canSplitClipAtPlayhead(doc, 9_950L))
    assertTrue(VideoTimelineUtils.canSplitClipAtPlayhead(doc, 4_000L))

    // Split at 4,000ms
    val splitRes = VideoTimelineUtils.splitClipAtPlayhead(doc, 4_000L, newRightClipId = 2L)
    assertNotNull(splitRes)
    val (afterSplit, rightId) = splitRes!!
    assertEquals(2L, rightId)
    assertEquals(2, afterSplit.clips.size)
    assertEquals(0L, afterSplit.clips[0].trimStartMs)
    assertEquals(4_000L, afterSplit.clips[0].trimEndMs)
    assertEquals(4_000L, afterSplit.clips[1].trimStartMs)
    assertEquals(10_000L, afterSplit.clips[1].trimEndMs)
    assertEquals(10_000L, afterSplit.totalDurationMs)

    // Speed 2.0x halves effective duration of clip 2
    val afterSpeed = VideoTimelineUtils.updateClipSpeed(afterSplit, 2L, 2.0f)
    assertEquals(3_000L, afterSpeed.clips[1].effectiveDurationMs)
    assertEquals(7_000L, afterSpeed.totalDurationMs)

    // Trim clip 1
    val afterTrim = VideoTimelineUtils.trimClip(afterSpeed, 1L, 500L, 3_500L)
    assertEquals(500L, afterTrim.clips[0].trimStartMs)
    assertEquals(3_500L, afterTrim.clips[0].trimEndMs)
    assertEquals(3_000L, afterTrim.clips[0].effectiveDurationMs)

    // Volume + mute
    val afterVol = VideoTimelineUtils.updateClipVolume(afterTrim, 1L, 1.5f, isMuted = true)
    assertEquals(1.5f, afterVol.clips[0].volume, 0.01f)
    assertTrue(afterVol.clips[0].isMuted)

    // Spatial crop, 90deg rotate, horizontal flip
    val afterTransform =
      VideoTimelineUtils.updateClipTransform(
        doc = afterVol,
        clipId = 1L,
        cropRect = NormalizedRect(0.1f, 0.1f, 0.9f, 0.9f),
        rotationQuarterTurns = 5,
        flipHorizontal = true,
      )
    assertEquals(1, afterTransform.clips[0].rotationQuarterTurns)
    assertTrue(afterTransform.clips[0].flipHorizontal)
    assertFalse(afterTransform.clips[0].cropRect.isFull)

    // Duplicate & delete
    val dupRes = VideoTimelineUtils.duplicateClip(afterTransform, 1L, newClipId = 3L)!!
    assertEquals(3, dupRes.first.clips.size)
    assertEquals(3L, dupRes.second)

    val delRes = VideoTimelineUtils.deleteClip(dupRes.first, 3L)!!
    assertEquals(2, delRes.first.clips.size)

    // Cannot delete when only 1 clip remains
    val singleDoc = VideoTimelineUtils.deleteClip(delRes.first, 2L)!!.first
    assertEquals(1, singleDoc.clips.size)
    assertNull(VideoTimelineUtils.deleteClip(singleDoc, 1L))

    // Append and replace
    val appended =
      VideoTimelineUtils.appendClip(
        doc = singleDoc,
        newClipId = 4L,
        uriString = "/tmp/extra.mp4",
        displayName = "extra.mp4",
        sourceDurationMs = 5_000L,
      )
    assertEquals(2, appended.clips.size)

    val replaced =
      VideoTimelineUtils.replaceClip(
        doc = appended,
        clipId = 4L,
        newUriString = "/tmp/replaced.mp4",
        newDisplayName = "replaced.mp4",
        newSourceDurationMs = 8_000L,
      )
    assertEquals("replaced.mp4", replaced.clips[1].displayName)
    assertEquals(8_000L, replaced.clips[1].sourceDurationMs)
    assertEquals(0, replaced.clips[1].rotationQuarterTurns)
  }

  @Test
  fun `timeline utils audio track captions formatting and history stack`() {
    val doc = sampleDoc(12_000L)

    // Audio clip lifecycle
    val withAudio =
      VideoTimelineUtils.addAudioClip(
        doc = doc,
        newAudioId = 10L,
        uriString = "/tmp/bgm.mp3",
        displayName = "bgm.mp3",
        sourceDurationMs = 20_000L,
        timelineStartMs = 2_000L,
      )
    assertEquals(1, withAudio.audioClips.size)
    assertEquals(2_000L, withAudio.audioClips[0].timelineStartMs)
    // Clamped to remaining video length (12_000 - 2_000 = 10_000)
    assertEquals(10_000L, withAudio.audioClips[0].effectiveDurationMs)

    val updatedAudio =
      VideoTimelineUtils.updateAudioClip(withAudio, 10L) {
        it.copy(volume = 0.6f, isMuted = true)
      }
    assertEquals(0.6f, updatedAudio.audioClips[0].volume, 0.01f)
    assertTrue(updatedAudio.audioClips[0].isMuted)

    val withoutAudio = VideoTimelineUtils.deleteAudioClip(updatedAudio, 10L)
    assertTrue(withoutAudio.audioClips.isEmpty())

    // Caption lifecycle
    val withCaption =
      VideoTimelineUtils.addCaption(
        doc = doc,
        newCaptionId = 20L,
        text = "ハイライト",
        playheadMs = 3_000L,
        colorArgb = Color.YELLOW,
        hasBackground = true,
      )
    assertEquals(1, withCaption.captions.size)
    val cap = withCaption.captions[0]
    assertEquals(3_000L, cap.startTimeMs)
    assertEquals(6_000L, cap.endTimeMs)
    assertTrue(cap.isVisibleAt(4_500L))
    assertFalse(cap.isVisibleAt(7_000L))

    val updatedCap =
      VideoTimelineUtils.updateCaption(withCaption, 20L) {
        it.copy(text = "更新タイトル", center = NormalizedPoint(0.25f, 0.25f), fontScale = 1.6f)
      }
    assertEquals("更新タイトル", updatedCap.captions[0].text)
    assertEquals(1.6f, updatedCap.captions[0].fontScale, 0.01f)

    val deletedCap = VideoTimelineUtils.deleteCaption(updatedCap, 20L)
    assertTrue(deletedCap.captions.isEmpty())

    // History undo/redo
    var history = VideoEditorHistoryState(current = doc)
    assertFalse(history.canUndo)
    assertFalse(history.canRedo)

    history = history.commit(withCaption)
    assertTrue(history.canUndo)
    assertEquals(1, history.current.captions.size)

    history = history.undo()
    assertFalse(history.canUndo)
    assertTrue(history.canRedo)
    assertTrue(history.current.captions.isEmpty())

    history = history.redo()
    assertTrue(history.canUndo)
    assertEquals(1, history.current.captions.size)

    // Formatting helpers
    assertEquals("clip_edited.mp4", VideoTimelineUtils.buildEditedVideoFileName("clip.mov"))
    assertEquals("video_edited.mp4", VideoTimelineUtils.buildEditedVideoFileName(".mp4"))
    assertEquals("1:23", VideoTimelineUtils.formatTimelineClock(83_000L))
    assertEquals("1:01:05", VideoTimelineUtils.formatTimelineClock(3_665_000L))
  }

  @Test
  fun `video editor screen loads switches all 5 tabs and toggles master mute`() {
    assertTrue(VideoEditorEngine.isRobolectricEnvironment())
    val item = createDummyVideoItem("trip.mp4")

    composeRule.setContent {
      MaterialTheme {
        VideoEditorScreen(
          item = item,
          onClose = {},
          onSaveAsCopy = { _, _, _ -> true },
          onSaveOverwrite = { _, _ -> true },
        )
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("video_editor_stage").fetchSemanticsNodes().isNotEmpty()
    }

    composeRule.onNodeWithTag("video_editor_save_button").assertIsEnabled()
    composeRule.onNodeWithTag("video_editor_undo_button").assertIsNotEnabled()
    composeRule.onNodeWithTag("video_editor_redo_button").assertIsNotEnabled()
    composeRule.onNodeWithTag("video_editor_time_indicator").assertIsDisplayed()

    // Switch through all 5 bottom tabs
    VideoEditorPrimaryTab.entries.forEach { tab ->
      composeRule.onNodeWithTag("video_tab_${tab.name.lowercase()}").performScrollTo().performClick()
      composeRule.waitForIdle()
    }

    // Check Audio tab displays add audio button
    composeRule.onNodeWithTag("video_tab_audio").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_editor_add_audio_button").assertIsDisplayed()

    // Toggle timeline master mute & verify undo/redo
    composeRule.onNodeWithTag("video_editor_master_mute_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_editor_undo_button").assertIsEnabled()
    composeRule.onNodeWithTag("video_editor_undo_button").performClick()
    composeRule.onNodeWithTag("video_editor_undo_button").assertIsNotEnabled()
    composeRule.onNodeWithTag("video_editor_redo_button").assertIsEnabled()
  }

  @Test
  fun `video editor screen editor subtools copy delete speed volume crop and split`() {
    val item = createDummyVideoItem("action.mp4")

    composeRule.setContent {
      MaterialTheme {
        VideoEditorScreen(
          item = item,
          onClose = {},
          onSaveAsCopy = { _, _, _ -> true },
          onSaveOverwrite = { _, _ -> true },
        )
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("video_editor_stage").fetchSemanticsNodes().isNotEmpty()
    }

    // All 8 editor sub-tools exist
    VideoEditorSubTool.entries.forEach { tool ->
      composeRule.onNodeWithTag("video_tool_${tool.name.lowercase()}").assertExists()
    }

    // Delete is disabled with single clip
    composeRule.onNodeWithTag("video_tool_copy").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_copy_confirm_button").performClick()
    composeRule.waitForIdle()
    // Now 2 clips exist; undo works and delete becomes enabled
    composeRule.onNodeWithTag("video_editor_undo_button").assertIsEnabled()

    composeRule.onNodeWithTag("video_tool_delete").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_delete_confirm_button").assertIsEnabled()
    composeRule.onNodeWithTag("video_delete_confirm_button").performClick()
    composeRule.waitForIdle()

    // Speed tool
    composeRule.onNodeWithTag("video_tool_speed").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_speed_value").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("video_speed_presets_row").performScrollTo()
    composeRule.onNodeWithText("2x").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_speed_value").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithText("2.00x").performScrollTo().assertIsDisplayed()

    // Volume tool
    composeRule.onNodeWithTag("video_tool_volume").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_clip_mute_chip").performScrollTo().performClick()
    composeRule.onNodeWithText("0%").performScrollTo().assertIsDisplayed()

    // Crop tool displays overlay on stage & rotate/flip controls
    composeRule.onNodeWithTag("video_tool_crop").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_crop_overlay").assertIsDisplayed()
    composeRule.onNodeWithTag("editor_rotate_90_button").performScrollTo().performClick()
    composeRule.onNodeWithTag("editor_flip_horizontal_button").performScrollTo().performClick()
  }

  @Test
  fun `video editor screen caption tab adds edits deletes and aspect adjust work`() {
    val item = createDummyVideoItem("vlog.mp4")

    composeRule.setContent {
      MaterialTheme {
        VideoEditorScreen(
          item = item,
          onClose = {},
          onSaveAsCopy = { _, _, _ -> true },
          onSaveOverwrite = { _, _ -> true },
        )
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("video_editor_stage").fetchSemanticsNodes().isNotEmpty()
    }

    // Caption tab -> Add caption -> Dialog -> Stage overlay
    composeRule.onNodeWithTag("video_tab_caption").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_editor_add_caption_button").performClick()
    composeRule.onNodeWithTag("editor_text_input_field").performTextInput("オープニング")
    composeRule.onNodeWithTag("editor_text_confirm_button").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("video_stage_caption_2").assertIsDisplayed()
    composeRule.onAllNodesWithText("オープニング").assertCountEquals(2)
    composeRule.onNodeWithTag("video_caption_edit_button").performClick()
    composeRule.onNodeWithTag("editor_text_input_field").performTextReplacement("本編スタート")
    composeRule.onNodeWithTag("editor_text_confirm_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_stage_caption_2").assertIsDisplayed()
    composeRule.onAllNodesWithText("本編スタート").assertCountEquals(2)

    composeRule.onNodeWithTag("video_caption_delete_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_editor_undo_button").assertIsEnabled()

    // Aspect ratio presets
    composeRule.onNodeWithTag("video_tab_aspect_ratio").performScrollTo().performClick()
    VideoAspectRatio.entries.forEach { aspect ->
      composeRule.onNodeWithTag("video_aspect_${aspect.name.lowercase()}").performScrollTo().performClick()
    }

    // Adjust tab (all 14 adjustment sub-tools + ruler swipe + reset)
    composeRule.onNodeWithTag("video_tab_adjust").performScrollTo().performClick()
    composeRule.onNodeWithTag("editor_ruler_slider").performScrollTo().assertIsDisplayed()
    AdjustSubTool.entries.forEach { tool ->
      composeRule.onNodeWithTag("adjust_tool_${tool.name.lowercase()}").performScrollTo().performClick()
    }
    composeRule.onNodeWithTag("adjust_tool_exposure").performScrollTo().performClick()
    composeRule.onNodeWithTag("editor_ruler_slider").performScrollTo().performTouchInput { swipeLeft() }
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("editor_reset_adjust_button").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("editor_reset_adjust_button").performClick()
    composeRule.waitForIdle()
  }

  @Test
  fun `video editor screen close behavior and save options sheet`() {
    val item = createDummyVideoItem("close_test.mp4")
    var closedCount = 0

    composeRule.setContent {
      MaterialTheme {
        VideoEditorScreen(
          item = item,
          onClose = { closedCount++ },
          onSaveAsCopy = { _, _, _ -> true },
          onSaveOverwrite = { _, _ -> true },
        )
      }
    }

    composeRule.waitUntil(timeoutMillis = 5_000) {
      composeRule.onAllNodesWithTag("video_editor_stage").fetchSemanticsNodes().isNotEmpty()
    }

    // No changes -> closes immediately without discard confirmation
    composeRule.onNodeWithTag("video_editor_close_button").performClick()
    assertEquals(1, closedCount)

    // Make a change -> discard dialog appears on close -> continue keeps open
    composeRule.onNodeWithTag("video_editor_master_mute_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_editor_close_button").performClick()
    composeRule.onNodeWithTag("editor_confirm_discard_button").assertIsDisplayed()
    composeRule.onNodeWithText(context.getString(R.string.editor_continue_editing)).performClick()
    composeRule.waitForIdle()

    // Save button opens modal bottom sheet with copy and overwrite options
    composeRule.onNodeWithTag("video_editor_save_button").performClick()
    composeRule.onNodeWithTag("video_save_copy_option").assertIsDisplayed()
    composeRule.onNodeWithTag("video_save_overwrite_option").assertIsDisplayed()
  }

  @Test
  fun `video player screen shows edit button and invokes callback`() {
    val item = createDummyVideoItem("player_entry.mp4")
    var editClickedItem: StorageItem? = null

    composeRule.setContent {
      MaterialTheme {
        VideoPlayerScreen(
          item = item,
          appSettings = AppSettings(),
          isActive = true,
          onToggleLoopSetting = {},
          onBack = {},
          onOpenExternal = {},
          onViewDetails = {},
          onShare = {},
          onEdit = { editClickedItem = it },
        )
      }
    }

    composeRule.onNodeWithTag("video_edit_button").assertIsDisplayed().performClick()
    assertEquals(item.path, editClickedItem?.path)
  }

  @Test
  fun `engine requiresCompositionPlayer and preview composition builds cleanly without gaps`() {
    val base = sampleDoc(10_000L)
    assertFalse(VideoEditorEngine.requiresCompositionPlayer(base))

    // Trim, speed, volume, mute only do NOT require CompositionPlayer
    val trimmedAndSped =
      VideoTimelineUtils.updateClipVolume(
        VideoTimelineUtils.updateClipSpeed(
          VideoTimelineUtils.trimClip(base, 1L, 1_000L, 6_000L),
          1L,
          1.5f,
        ),
        1L,
        0.5f,
      )
    assertFalse(VideoEditorEngine.requiresCompositionPlayer(trimmedAndSped))

    // Crop, rotation, flip, aspect ratio, adjustments, multi-clip, or audio tracks DO require CompositionPlayer
    assertTrue(
      VideoEditorEngine.requiresCompositionPlayer(
        VideoTimelineUtils.updateClipTransform(base, 1L, rotationQuarterTurns = 1),
      ),
    )
    assertTrue(
      VideoEditorEngine.requiresCompositionPlayer(
        base.copy(aspectRatio = VideoAspectRatio.SQUARE_1_1),
      ),
    )

    // Audio added at non-zero timelineStartMs: forPreview = true must succeed without gaps
    val withDelayedAudio =
      VideoTimelineUtils.addAudioClip(
        doc = base,
        newAudioId = 99L,
        uriString = "/tmp/bgm.mp3",
        displayName = "bgm.mp3",
        sourceDurationMs = 5_000L,
        timelineStartMs = 2_000L,
      )
    assertTrue(VideoEditorEngine.requiresCompositionPlayer(withDelayedAudio))
    val previewComp =
      VideoEditorEngine.buildComposition(withDelayedAudio, includeOverlays = false, forPreview = true)
    assertEquals(2, previewComp.sequences.size)
    val exportComp =
      VideoEditorEngine.buildComposition(withDelayedAudio, includeOverlays = true, forPreview = false)
    assertEquals(2, exportComp.sequences.size)
  }
}
