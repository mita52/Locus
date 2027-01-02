package com.example

import android.content.Context
import android.graphics.Color
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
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
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.core.app.ApplicationProvider
import com.example.data.AdjustSubTool
import com.example.data.AppSettings
import com.example.data.AudioTrackClip
import com.example.data.NormalizedPoint
import com.example.data.NormalizedRect
import com.example.data.StorageItem
import com.example.data.VideoAspectRatio
import com.example.data.VideoAudioContextTool
import com.example.data.VideoCaptionContextTool
import com.example.data.VideoCaptionLayoutSpec
import com.example.data.VideoCaptionOverlay
import com.example.data.VideoClipContextTool
import com.example.data.VideoClipSegment
import com.example.data.VideoClipTransition
import com.example.data.VideoEditorDocumentState
import com.example.data.VideoEditorEngine
import com.example.data.VideoEditorHistoryState
import com.example.data.VideoEditorRootTab
import com.example.data.VideoTimelineUtils
import com.example.data.VideoTransitionType
import com.example.ui.editor.VideoEditorScreen
import com.example.ui.editor.VideoEditorTimeline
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

    // Replace audio clip
    val withAudio =
      VideoTimelineUtils.addAudioClip(
        doc = replaced,
        newAudioId = 10L,
        uriString = "/tmp/a1.mp3",
        displayName = "a1.mp3",
        sourceDurationMs = 5_000L,
        timelineStartMs = 1_000L,
      )
    val replacedAudio =
      VideoTimelineUtils.replaceAudioClip(
        doc = withAudio,
        audioId = 10L,
        newUriString = "/tmp/a2.mp3",
        newDisplayName = "a2.mp3",
        newSourceDurationMs = 6_000L,
      )
    assertEquals("a2.mp3", replacedAudio.audioClips.single().displayName)
    assertEquals(1_000L, replacedAudio.audioClips.single().timelineStartMs)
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
  fun `video editor screen displays root dock with assets sheet removes trim bar and toggles master mute`() {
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

    // Bottom trim seekbar and start/end playhead buttons must be completely gone
    composeRule.onAllNodesWithTag("video_trim_range_slider").assertCountEquals(0)
    composeRule.onAllNodesWithTag("video_trim_set_start").assertCountEquals(0)
    composeRule.onAllNodesWithTag("video_trim_set_end").assertCountEquals(0)

    // Root dock displays unified Assets (素材), Text (テキスト), Adjust (調整), Ratio (比率)
    composeRule.onNodeWithTag("video_editor_root_bottom_bar").assertIsDisplayed()
    VideoEditorRootTab.entries.forEach { tab ->
      composeRule.onNodeWithTag("video_root_tab_${tab.name.lowercase()}").assertExists()
    }

    // Open 素材 (Assets) sheet -> both add-video and add-audio are consolidated here
    composeRule.onNodeWithTag("video_root_tab_assets").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_assets_sheet").assertIsDisplayed()
    composeRule.onNodeWithTag("video_assets_add_video_button").assertIsDisplayed()
    composeRule.onNodeWithTag("video_assets_add_audio_button").assertIsDisplayed()
  }

  @Test
  fun `video editor screen tapping clip block opens contextual toolbar without trim seekbar`() {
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

    // Initially no contextual bar and no clip trim handles
    composeRule.onAllNodesWithTag("video_clip_context_bar").assertCountEquals(0)
    composeRule.onAllNodesWithTag("video_trim_left_handle").assertCountEquals(0)

    // Toggle master mute & verify undo/redo
    composeRule.onNodeWithTag("video_editor_master_mute_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_editor_undo_button").assertIsEnabled().performClick()
    composeRule.onNodeWithTag("video_editor_undo_button").assertIsNotEnabled()
    composeRule.onNodeWithTag("video_editor_redo_button").assertIsEnabled()

    // Tap video clip block -> contextual bottom bar and timeline trim handles appear
    composeRule.onNodeWithTag("video_clip_segment_1").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_clip_context_bar").assertIsDisplayed()
    composeRule.onNodeWithTag("video_trim_left_handle", useUnmergedTree = true).assertExists()
    composeRule.onNodeWithTag("video_trim_right_handle", useUnmergedTree = true).assertExists()
    // Verify no bottom trim seekbar or set-start/end buttons exist in contextual bar either
    composeRule.onAllNodesWithTag("video_trim_range_slider").assertCountEquals(0)
    composeRule.onAllNodesWithTag("video_trim_set_start").assertCountEquals(0)
    composeRule.onAllNodesWithTag("video_trim_set_end").assertCountEquals(0)

    VideoClipContextTool.entries.forEach { tool ->
      composeRule.onNodeWithTag("video_tool_${tool.name.lowercase()}").assertExists()
    }

    // Copy duplicates clip immediately and delete removes the copy
    composeRule.onNodeWithTag("video_tool_copy").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_clip_segment_2").assertExists()

    composeRule.onNodeWithTag("video_tool_delete").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onAllNodesWithTag("video_clip_segment_2").assertCountEquals(0)

    // Speed tool opens expandable speed tray
    composeRule.onNodeWithTag("video_tool_speed").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_speed_value").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("video_speed_presets_row").performScrollTo()
    composeRule.onNodeWithText("2x").performScrollTo().performClick()
    composeRule.onNodeWithText("2.00x").performScrollTo().assertIsDisplayed()

    // Volume tool opens expandable volume tray
    composeRule.onNodeWithTag("video_tool_volume").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_clip_mute_chip").performScrollTo().performClick()
    composeRule.onNodeWithText("0%").performScrollTo().assertIsDisplayed()

    // Crop tool displays overlay on stage & rotate/flip controls
    composeRule.onNodeWithTag("video_tool_crop").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_crop_overlay").assertIsDisplayed()
    composeRule.onNodeWithTag("editor_rotate_90_button").performScrollTo().performClick()
    composeRule.onNodeWithTag("editor_flip_horizontal_button").performScrollTo().performClick()

    // Tap checkmark done button -> returns to root bottom bar and hides trim handles
    composeRule.onNodeWithTag("video_contextual_done_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_editor_root_bottom_bar").assertIsDisplayed()
    composeRule.onAllNodesWithTag("video_clip_context_bar").assertCountEquals(0)
    composeRule.onAllNodesWithTag("video_trim_left_handle").assertCountEquals(0)
  }

  @Test
  fun `video editor screen text contextual bar edits deletes and root adjust aspect work`() {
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

    // Root dock -> Text (テキスト) -> Dialog -> Stage overlay & Text contextual bar
    composeRule.onNodeWithTag("video_root_tab_text").performScrollTo().performClick()
    composeRule.onNodeWithTag("editor_text_input_field").performTextInput("オープニング")
    composeRule.onNodeWithTag("editor_text_confirm_button").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("video_stage_caption_2").assertIsDisplayed()
    composeRule.onNodeWithTag("video_caption_context_bar").assertIsDisplayed()
    VideoCaptionContextTool.entries.forEach { tool ->
      val tag =
        when (tool) {
          VideoCaptionContextTool.EDIT -> "video_caption_edit_button"
          VideoCaptionContextTool.STYLE -> "video_caption_style_button"
          VideoCaptionContextTool.DELETE -> "video_caption_delete_button"
        }
      composeRule.onNodeWithTag(tag).assertExists()
    }

    // Edit text via contextual bar
    composeRule.onNodeWithTag("video_caption_edit_button").performClick()
    composeRule.onNodeWithTag("editor_text_input_field").performTextReplacement("本編スタート")
    composeRule.onNodeWithTag("editor_text_confirm_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_stage_caption_2").assertIsDisplayed()
    composeRule.onAllNodesWithText("本編スタート").assertCountEquals(2)

    // Style tray opens font slider
    composeRule.onNodeWithTag("video_caption_style_button").performClick()
    composeRule.onNodeWithTag("video_caption_font_slider").performScrollTo().assertIsDisplayed()

    // Delete caption returns to root dock
    composeRule.onNodeWithTag("video_caption_delete_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_editor_root_bottom_bar").assertIsDisplayed()
    composeRule.onNodeWithTag("video_editor_undo_button").assertIsEnabled()

    // Aspect ratio presets from root dock
    composeRule.onNodeWithTag("video_root_tab_aspect_ratio").performScrollTo().performClick()
    VideoAspectRatio.entries.forEach { aspect ->
      composeRule.onNodeWithTag("video_aspect_${aspect.name.lowercase()}").performScrollTo().performClick()
    }

    // Adjust from root dock (all 14 adjustment sub-tools + ruler swipe + reset)
    composeRule.onNodeWithTag("video_root_tab_adjust").performScrollTo().performClick()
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
          items = listOf(item),
          initialIndex = 0,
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
  fun `video player screen swipes horizontally between videos before playback`() {
    val first = createDummyVideoItem("clip_first.mp4")
    val second = createDummyVideoItem("clip_second.mp4")
    val third = createDummyVideoItem("clip_third.mp4")
    var editClickedItem: StorageItem? = null

    composeRule.setContent {
      MaterialTheme {
        VideoPlayerScreen(
          items = listOf(first, second, third),
          initialIndex = 0,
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

    composeRule.onNodeWithText("clip_first.mp4").assertIsDisplayed()
    composeRule.onNodeWithText("1 / 3 • ", substring = true).assertIsDisplayed()
    composeRule.onNodeWithTag("video_preview_page").assertIsDisplayed()
    composeRule.onNodeWithTag("video_play_pause_button").assertIsDisplayed()

    composeRule.onNodeWithTag("video_viewer_pager").performTouchInput { swipeLeft() }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("clip_second.mp4").assertIsDisplayed()
    composeRule.onNodeWithText("2 / 3 • ", substring = true).assertIsDisplayed()

    composeRule.onNodeWithTag("video_edit_button").performClick()
    assertEquals(second.path, editClickedItem?.path)

    composeRule.onNodeWithTag("video_viewer_pager").performTouchInput { swipeRight() }
    composeRule.waitForIdle()

    composeRule.onNodeWithText("clip_first.mp4").assertIsDisplayed()
    composeRule.onNodeWithText("1 / 3 • ", substring = true).assertIsDisplayed()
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

  @Test
  fun `timeline utils reorderClip moveAudioClip trimAudioClipEdges moveCaptionRange trimCaptionRange`() {
    val twoClips =
      VideoEditorDocumentState(
        clips =
          listOf(
            VideoClipSegment(
              id = 1L,
              uriString = "/tmp/c1.mp4",
              displayName = "c1.mp4",
              sourceDurationMs = 5_000L,
            ),
            VideoClipSegment(
              id = 2L,
              uriString = "/tmp/c2.mp4",
              displayName = "c2.mp4",
              sourceDurationMs = 5_000L,
            ),
          ),
        audioClips =
          listOf(
            AudioTrackClip(
              id = 10L,
              uriString = "/tmp/bgm.mp3",
              displayName = "bgm.mp3",
              sourceDurationMs = 8_000L,
              timelineStartMs = 500L,
              trimStartMs = 0L,
              trimEndMs = 4_000L,
            ),
          ),
        captions =
          listOf(
            VideoCaptionOverlay(
              id = 20L,
              text = "Subtitle",
              startTimeMs = 1_000L,
              endTimeMs = 3_000L,
            ),
          ),
      )

    val reordered = VideoTimelineUtils.reorderClip(twoClips, 1L, 1)
    assertEquals(listOf(2L, 1L), reordered.clips.map { it.id })

    val movedAudio = VideoTimelineUtils.moveAudioClip(reordered, 10L, 2_400L)
    assertEquals(2_400L, movedAudio.audioClips.single().timelineStartMs)

    val trimmedAudio = VideoTimelineUtils.trimAudioClipEdges(movedAudio, 10L, 2_900L, 500L, 3_500L)
    assertEquals(2_900L, trimmedAudio.audioClips.single().timelineStartMs)
    assertEquals(500L, trimmedAudio.audioClips.single().trimStartMs)
    assertEquals(3_500L, trimmedAudio.audioClips.single().trimEndMs)

    val movedCaption = VideoTimelineUtils.moveCaptionRange(trimmedAudio, 20L, 4_000L)
    assertEquals(4_000L, movedCaption.captions.single().startTimeMs)
    assertEquals(6_000L, movedCaption.captions.single().endTimeMs)

    val trimmedCaption = VideoTimelineUtils.trimCaptionRange(movedCaption, 20L, 4_200L, 7_500L)
    assertEquals(4_200L, trimmedCaption.captions.single().startTimeMs)
    assertEquals(7_500L, trimmedCaption.captions.single().endTimeMs)
  }

  @Test
  fun `timeline audio and caption blocks support drag move edge trim and clip reorder`() {
    val initialDoc =
      VideoEditorDocumentState(
        clips =
          listOf(
            VideoClipSegment(
              id = 1L,
              uriString = File(tempDir, "clip1.mp4").apply { writeBytes(ByteArray(64)) }.absolutePath,
              displayName = "clip1.mp4",
              sourceDurationMs = 4_000L,
            ),
            VideoClipSegment(
              id = 2L,
              uriString = File(tempDir, "clip2.mp4").apply { writeBytes(ByteArray(64)) }.absolutePath,
              displayName = "clip2.mp4",
              sourceDurationMs = 4_000L,
            ),
          ),
        audioClips =
          listOf(
            AudioTrackClip(
              id = 10L,
              uriString = "/tmp/bgm.mp3",
              displayName = "bgm.mp3",
              sourceDurationMs = 6_000L,
              timelineStartMs = 0L,
              trimStartMs = 0L,
              trimEndMs = 2_000L,
            ),
          ),
        captions =
          listOf(
            VideoCaptionOverlay(
              id = 20L,
              text = "ドラッグ字幕",
              startTimeMs = 0L,
              endTimeMs = 2_000L,
            ),
          ),
      )

    var doc by mutableStateOf(initialDoc)
    var history by mutableStateOf(VideoEditorHistoryState(current = initialDoc))
    var snapshot: VideoEditorDocumentState? = null
    var selectedClipId by mutableStateOf<Long?>(1L)
    var selectedAudioId by mutableStateOf<Long?>(10L)
    var selectedCaptionId by mutableStateOf<Long?>(20L)
    var playheadMs by mutableLongStateOf(0L)

    composeRule.setContent {
      MaterialTheme {
        VideoEditorTimeline(
          doc = doc,
          playheadMs = playheadMs,
          isPlaying = false,
          selectedClipId = selectedClipId,
          selectedAudioId = selectedAudioId,
          selectedCaptionId = selectedCaptionId,
          isTrimHandlesVisible = true,
          onScrubTimeline = { playheadMs = it },
          onSelectClip = { selectedClipId = it },
          onSelectAudio = { selectedAudioId = it },
          onSelectCaption = { selectedCaptionId = it },
          onToggleMasterMute = {},
          onAppendClipClick = {},
          onTrimDragStart = { if (snapshot == null) snapshot = doc },
          onTrimDragUpdate = { clipId, s, e -> doc = VideoTimelineUtils.trimClip(doc, clipId, s, e) },
          onTrimDragEnd = {
            snapshot?.let { prev ->
              history = history.pushPreviousSnapshot(prev, doc)
              snapshot = null
            }
          },
          onClipReorderStart = { if (snapshot == null) snapshot = doc },
          onClipReorderTo = { clipId, targetIdx ->
            doc = VideoTimelineUtils.reorderClip(doc, clipId, targetIdx)
          },
          onClipReorderEnd = {
            snapshot?.let { prev ->
              history = history.pushPreviousSnapshot(prev, doc)
              snapshot = null
            }
          },
          onAudioDragStart = { id ->
            selectedAudioId = id
            if (snapshot == null) snapshot = doc
          },
          onAudioMoveUpdate = { id, start ->
            doc = VideoTimelineUtils.moveAudioClip(doc, id, start)
          },
          onAudioTrimUpdate = { id, start, tStart, tEnd ->
            doc = VideoTimelineUtils.trimAudioClipEdges(doc, id, start, tStart, tEnd)
          },
          onAudioDragEnd = {
            snapshot?.let { prev ->
              history = history.pushPreviousSnapshot(prev, doc)
              snapshot = null
            }
          },
          onCaptionDragStart = { id ->
            selectedCaptionId = id
            if (snapshot == null) snapshot = doc
          },
          onCaptionMoveUpdate = { id, start ->
            doc = VideoTimelineUtils.moveCaptionRange(doc, id, start)
          },
          onCaptionTrimUpdate = { id, start, end ->
            doc = VideoTimelineUtils.trimCaptionRange(doc, id, start, end)
          },
          onCaptionDragEnd = {
            snapshot?.let { prev ->
              history = history.pushPreviousSnapshot(prev, doc)
              snapshot = null
            }
          },
        )
      }
    }
    composeRule.waitForIdle()

    // Drag audio pill right -> updates timelineStartMs & records undo, does NOT move playhead
    composeRule.onNodeWithTag("video_audio_track_10").performTouchInput {
      val start = center
      down(start)
      moveBy(Offset(50f, 0f))
      up()
    }
    composeRule.waitForIdle()
    val audioAfterMove = doc.audioClips.single()
    assertTrue(audioAfterMove.timelineStartMs > 0L)
    assertEquals(0L, playheadMs)
    assertTrue(history.canUndo)

    // Drag audio right edge handle -> updates trimEndMs
    val prevTrimEnd = audioAfterMove.trimEndMs
    composeRule.onNodeWithTag("video_audio_right_handle_10", useUnmergedTree = true).performTouchInput {
      val start = center
      down(start)
      moveBy(Offset(-30f, 0f))
      up()
    }
    composeRule.waitForIdle()
    assertTrue(doc.audioClips.single().trimEndMs < prevTrimEnd)

    // Drag caption pill right -> updates startTimeMs & preserves duration
    composeRule.onNodeWithTag("video_caption_track_20").performTouchInput {
      val start = center
      down(start)
      moveBy(Offset(50f, 0f))
      up()
    }
    composeRule.waitForIdle()
    val capAfterMove = doc.captions.single()
    assertTrue(capAfterMove.startTimeMs > 0L)
    assertEquals(2_000L, capAfterMove.durationMs)
    assertEquals(0L, playheadMs)

    // Drag caption right edge handle -> updates endTimeMs
    val prevCapEnd = capAfterMove.endTimeMs
    composeRule.onNodeWithTag("video_caption_right_handle_20", useUnmergedTree = true).performTouchInput {
      val start = center
      down(start)
      moveBy(Offset(-30f, 0f))
      up()
    }
    composeRule.waitForIdle()
    assertTrue(doc.captions.single().endTimeMs < prevCapEnd)

    // Long-press drag clip 1 right -> reorders [1, 2] to [2, 1]
    composeRule.onNodeWithTag("video_clip_segment_1").performTouchInput {
      val start = center
      down(start)
      advanceEventTime(700L)
      moveBy(Offset(200f, 0f))
      up()
    }
    composeRule.waitForIdle()
    assertEquals(listOf(2L, 1L), doc.clips.map { it.id })
  }

  @Test
  fun `video editor screen keeps preview stage size fixed across contextual docks and drag caption does not switch dock`() {
    val item = createDummyVideoItem("stage_stability.mp4")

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

    val baselineStageBounds = composeRule.onNodeWithTag("video_editor_stage").getUnclippedBoundsInRoot()

    // Add a caption via root Text tab
    composeRule.onNodeWithTag("video_root_tab_text").performScrollTo().performClick()
    composeRule.onNodeWithTag("editor_text_input_field").performTextInput("固定字幕")
    composeRule.onNodeWithTag("editor_text_confirm_button").performClick()
    composeRule.waitForIdle()

    // Check stage dimensions remain unchanged across Caption context, Root Adjust/Ratio, and Clip context
    composeRule.onNodeWithTag("video_caption_style_button").performClick()
    composeRule.waitForIdle()
    var bounds = composeRule.onNodeWithTag("video_editor_stage").getUnclippedBoundsInRoot()
    assertEquals(baselineStageBounds.width.value, bounds.width.value, 0.5f)
    assertEquals(baselineStageBounds.height.value, bounds.height.value, 0.5f)

    composeRule.onNodeWithTag("video_contextual_done_button").performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("video_root_tab_adjust").performScrollTo().performClick()
    composeRule.waitForIdle()
    bounds = composeRule.onNodeWithTag("video_editor_stage").getUnclippedBoundsInRoot()
    assertEquals(baselineStageBounds.width.value, bounds.width.value, 0.5f)
    assertEquals(baselineStageBounds.height.value, bounds.height.value, 0.5f)

    // Dismiss Adjust tray via done checkmark and tap video clip segment -> opens Clip contextual bar
    composeRule.onNodeWithTag("video_contextual_done_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_clip_segment_1").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_tool_speed").assertExists()
    bounds = composeRule.onNodeWithTag("video_editor_stage").getUnclippedBoundsInRoot()
    assertEquals(baselineStageBounds.width.value, bounds.width.value, 0.5f)
    assertEquals(baselineStageBounds.height.value, bounds.height.value, 0.5f)

    val captionBoundsBefore =
      composeRule.onNodeWithTag("video_stage_caption_2").getUnclippedBoundsInRoot()
    composeRule.onNodeWithTag("video_stage_caption_2").performTouchInput {
      val start = center
      down(start)
      moveBy(Offset(45f, -30f))
      up()
    }
    composeRule.waitForIdle()

    // Dock must stay Clip contextual (video_tool_speed still visible), caption must have moved, and undo restores coordinates
    composeRule.onNodeWithTag("video_tool_speed").assertExists()
    val captionBoundsAfter =
      composeRule.onNodeWithTag("video_stage_caption_2").getUnclippedBoundsInRoot()
    assertTrue(captionBoundsAfter.left > captionBoundsBefore.left)
    assertTrue(captionBoundsAfter.top < captionBoundsBefore.top)

    composeRule.onNodeWithTag("video_editor_undo_button").assertIsEnabled().performClick()
    composeRule.waitForIdle()
    val captionBoundsRestored =
      composeRule.onNodeWithTag("video_stage_caption_2").getUnclippedBoundsInRoot()
    assertEquals(captionBoundsBefore.left.value, captionBoundsRestored.left.value, 1.0f)

    // Tapping caption (without dragging) DOES switch to Text contextual bar
    composeRule.onNodeWithTag("video_stage_caption_2").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_caption_context_bar").assertIsDisplayed()
    composeRule.onNodeWithTag("video_stage_caption_quick_pill").assertIsDisplayed()
  }

  @Test
  fun `caption layout spec wraps lines consistently and scales by short edge`() {
    val size1080 = VideoCaptionLayoutSpec.resolveTextSizePx(1920f, 1080f, fontScale = 1.0f)
    assertEquals(1080f * 0.055f, size1080, 0.01f)

    val sizeScaled = VideoCaptionLayoutSpec.resolveTextSizePx(1920f, 1080f, fontScale = 1.5f)
    assertEquals(size1080 * 1.5f, sizeScaled, 0.01f)

    val minClamped = VideoCaptionLayoutSpec.resolveTextSizePx(200f, 120f, fontScale = 0.5f)
    assertEquals(VideoCaptionLayoutSpec.MIN_TEXT_SIZE_PX, minClamped, 0.01f)

    val maxTextW = VideoCaptionLayoutSpec.resolveMaxTextWidthPx(stageWidthPx = 1000f, textSizePx = 50f)
    assertTrue(maxTextW > 700f && maxTextW < 840f)

    val wrappedEnglish =
      VideoCaptionLayoutSpec.wrapLines(
        text = "Hello world from Locus video editor\nSecond line",
        maxTextWidthPx = 100f,
        measureWidth = { s -> s.length * 10f },
      )
    assertTrue(wrappedEnglish.size >= 4)
    assertTrue(wrappedEnglish.none { it.length * 10f > 100f })
    assertEquals("Second", wrappedEnglish[wrappedEnglish.size - 2])
    assertEquals("line", wrappedEnglish.last())

    val wrappedCjk =
      VideoCaptionLayoutSpec.wrapLines(
        text = "あいうえおかきくけこさしすせそ",
        maxTextWidthPx = 60f,
        measureWidth = { s -> s.length * 12f },
      )
    assertEquals(listOf("あいうえお", "かきくけこ", "さしすせそ"), wrappedCjk)
  }

  @Test
  fun `cropped clip adjusts preview stage ratio outside crop tool and long caption wraps unclipped`() {
    val item = createDummyVideoItem("crop_ratio.mp4")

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

    // Default fallback metadata is 1280x720 (16:9 -> width > height)
    val uncroppedBounds = composeRule.onNodeWithTag("video_editor_stage").getUnclippedBoundsInRoot()
    val uncroppedRatio = uncroppedBounds.width.value / uncroppedBounds.height.value
    assertTrue(uncroppedRatio > 1.5f)

    // Tap video clip block -> open Crop tool -> drag left handle rightward to narrow crop width
    composeRule.onNodeWithTag("video_clip_segment_1").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_tool_crop").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_crop_overlay").performTouchInput {
      val topLeftCorner = Offset(2f, 2f)
      down(topLeftCorner)
      moveBy(Offset(width * 0.50f, 0f))
      up()
    }
    composeRule.waitForIdle()

    // While crop overlay is still active, stage retains full uncropped 16:9 bounds
    val whileEditingCropBounds = composeRule.onNodeWithTag("video_editor_stage").getUnclippedBoundsInRoot()
    assertEquals(uncroppedBounds.width.value, whileEditingCropBounds.width.value, 1.0f)

    // Leave Crop subtool (e.g. switch to Speed or tap done) -> preview stage reflects cropped ratio!
    composeRule.onNodeWithTag("video_tool_speed").performScrollTo().performClick()
    composeRule.waitForIdle()
    val croppedStageBounds = composeRule.onNodeWithTag("video_editor_stage").getUnclippedBoundsInRoot()
    val croppedRatio = croppedStageBounds.width.value / croppedStageBounds.height.value
    assertTrue(croppedRatio < uncroppedRatio - 0.3f)

    // Dismiss clip context and add a multi-line long caption via root Text tab
    composeRule.onNodeWithTag("video_contextual_done_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_root_tab_text").performScrollTo().performClick()
    val longText = "長いキャプションのテスト行その1\n長いキャプションのテスト行その2"
    composeRule.onNodeWithTag("editor_text_input_field").performTextInput(longText)
    composeRule.onNodeWithTag("editor_text_confirm_button").performClick()
    composeRule.waitForIdle()

    val capBounds = composeRule.onNodeWithTag("video_stage_caption_2").getUnclippedBoundsInRoot()
    assertTrue(capBounds.height.value >= 36f)
    assertTrue(capBounds.width.value <= croppedStageBounds.width.value)
  }

  @Test
  fun `engine mixes overlapping audio in parallel lanes and generates preview silence wav`() {
    val base = sampleDoc(10_000L)

    // Delayed single audio with preview + context generates silent WAV item instead of Composition gap
    val delayedAudioDoc =
      VideoTimelineUtils.addAudioClip(
        doc = base,
        newAudioId = 50L,
        uriString = "/tmp/bgm_delayed.mp3",
        displayName = "bgm_delayed.mp3",
        sourceDurationMs = 4_000L,
        timelineStartMs = 2_000L,
      )
    val previewWithCtx =
      VideoEditorEngine.buildComposition(
        doc = delayedAudioDoc,
        includeOverlays = false,
        forPreview = true,
        context = context,
      )
    assertEquals(2, previewWithCtx.sequences.size)
    val previewAudioItems = previewWithCtx.sequences[1].editedMediaItems
    assertEquals(2, previewAudioItems.size)
    val silenceFile = File(context.cacheDir, "locus_preview_silence_5s.wav")
    assertTrue(silenceFile.exists())
    assertEquals(44L + 22_050L * 5L * 2L, silenceFile.length())
    assertEquals(silenceFile.toURI().toString(), previewAudioItems[0].mediaItem.localConfiguration?.uri?.toString()?.let { File(android.net.Uri.parse(it).path!!).toURI().toString() })

    val exportDelayed =
      VideoEditorEngine.buildComposition(
        doc = delayedAudioDoc,
        includeOverlays = true,
        forPreview = false,
        context = context,
      )
    assertEquals(2, exportDelayed.sequences.size)
    // Export uses a real gap item before the delayed audio clip
    assertEquals(2, exportDelayed.sequences[1].editedMediaItems.size)
    assertNull(exportDelayed.sequences[1].editedMediaItems[0].mediaItem.localConfiguration)

    // Non-overlapping sequential audio clips [0..2000ms] and [3000..5000ms] pack into 1 audio lane (2 sequences total)
    val sequentialDoc =
      delayedAudioDoc.copy(
        audioClips =
          listOf(
            AudioTrackClip(
              id = 1L,
              uriString = "/tmp/a1.mp3",
              displayName = "a1.mp3",
              sourceDurationMs = 3_000L,
              timelineStartMs = 0L,
              trimStartMs = 0L,
              trimEndMs = 2_000L,
            ),
            AudioTrackClip(
              id = 2L,
              uriString = "/tmp/a2.mp3",
              displayName = "a2.mp3",
              sourceDurationMs = 3_000L,
              timelineStartMs = 3_000L,
              trimStartMs = 0L,
              trimEndMs = 2_000L,
            ),
          ),
      )
    val sequentialComp =
      VideoEditorEngine.buildComposition(sequentialDoc, includeOverlays = true, forPreview = false, context = context)
    assertEquals(2, sequentialComp.sequences.size)

    // Overlapping audio clips [0..4000ms] and [1500..5500ms] pack into 2 parallel lanes (3 sequences total)
    val overlappingDoc =
      sequentialDoc.copy(
        audioClips =
          listOf(
            AudioTrackClip(
              id = 1L,
              uriString = "/tmp/a1.mp3",
              displayName = "a1.mp3",
              sourceDurationMs = 5_000L,
              timelineStartMs = 0L,
              trimStartMs = 0L,
              trimEndMs = 4_000L,
            ),
            AudioTrackClip(
              id = 2L,
              uriString = "/tmp/a2.mp3",
              displayName = "a2.mp3",
              sourceDurationMs = 5_000L,
              timelineStartMs = 1_500L,
              trimStartMs = 0L,
              trimEndMs = 4_000L,
            ),
          ),
      )
    val overlappingExport =
      VideoEditorEngine.buildComposition(overlappingDoc, includeOverlays = true, forPreview = false, context = context)
    assertEquals(3, overlappingExport.sequences.size)
    // Neither track had its head truncated (lane 2 starts cleanly at 0ms clip trimStartMs after gap)
    val lane2TrackItem = overlappingExport.sequences[2].editedMediaItems[1]
    assertEquals(0L, lane2TrackItem.mediaItem.clippingConfiguration.startPositionMs)
    assertEquals(4_000L, lane2TrackItem.mediaItem.clippingConfiguration.endPositionMs)

    val overlappingPreview =
      VideoEditorEngine.buildComposition(overlappingDoc, includeOverlays = false, forPreview = true, context = context)
    assertEquals(3, overlappingPreview.sequences.size)
  }

  @Test
  fun `transitions clamp durations preserve seam state and normalize on split reorder delete`() {
    val clip1 = VideoClipSegment(id = 1L, uriString = "/tmp/1.mp4", displayName = "1.mp4", sourceDurationMs = 4_000L)
    val clip2 = VideoClipSegment(id = 2L, uriString = "/tmp/2.mp4", displayName = "2.mp4", sourceDurationMs = 1_000L)
    val clip3 = VideoClipSegment(id = 3L, uriString = "/tmp/3.mp4", displayName = "3.mp4", sourceDurationMs = 5_000L)
    var doc = VideoTimelineUtils.appendClips(VideoEditorDocumentState(clips = listOf(clip1)), listOf(clip2, clip3))
    assertEquals(3, doc.clips.size)

    // Configure transition on seam 1->2
    doc =
      VideoTimelineUtils.updateClipTransition(
        doc = doc,
        outgoingClipId = 1L,
        transition = VideoClipTransition(VideoTransitionType.CROSSFADE, 1_500L),
      )
    assertTrue(doc.hasActiveTransitions)
    assertTrue(doc.hasChangesAgainst(null))
    // Effective transition clamped to 80% of shortest neighbor (1000ms * 0.8 = 800ms)
    assertEquals(800L, VideoTimelineUtils.effectiveTransitionDurationMs(doc.clips[0], doc.clips[1]))

    // Windows computed cleanly
    val windows = VideoEditorEngine.computeTransitionWindows(doc)
    assertEquals(1, windows.size)
    assertEquals(4_000L, windows[0].boundaryMs)
    assertEquals(800L, windows[0].durationMs)

    // Split clip 1 at 2000ms -> left clip gets NONE, right half inherits CROSSFADE toward clip 2
    val (splitDoc, rightId) = VideoTimelineUtils.splitClipAtPlayhead(doc, 2_000L, 99L)!!
    assertEquals(VideoTransitionType.NONE, splitDoc.clips[0].transitionAfter.type)
    assertEquals(VideoTransitionType.CROSSFADE, splitDoc.clips[1].transitionAfter.type)
    assertEquals(99L, rightId)

    // Apply all sets transitions on all seams except last clip
    val allDoc =
      VideoTimelineUtils.applyTransitionToAllJunctions(
        splitDoc,
        VideoClipTransition(VideoTransitionType.FADE_BLACK, 600L),
      )
    assertTrue(allDoc.clips.dropLast(1).all { it.transitionAfter.type == VideoTransitionType.FADE_BLACK })
    assertEquals(VideoTransitionType.NONE, allDoc.clips.last().transitionAfter.type)

    // Reordering last clip clears trailing transition on the new last clip
    val reordered = VideoTimelineUtils.reorderClip(allDoc, 99L, allDoc.clips.lastIndex)
    assertEquals(VideoTransitionType.NONE, reordered.clips.last().transitionAfter.type)

    // Deleting last clip clears trailing transition on new last clip
    val (afterDelete, _) = VideoTimelineUtils.deleteClip(allDoc, allDoc.clips.last().id)!!
    assertEquals(VideoTransitionType.NONE, afterDelete.clips.last().transitionAfter.type)
  }

  @Test
  fun `engine builds composition with transitions vertical flip and mixed resolutions`() {
    val clip1 =
      VideoClipSegment(
        id = 1L,
        uriString = "/tmp/landscape.mp4",
        displayName = "landscape.mp4",
        sourceDurationMs = 5_000L,
        sourceWidthPx = 1920,
        sourceHeightPx = 1080,
        flipVertical = true,
        transitionAfter = VideoClipTransition(VideoTransitionType.SLIDE_LEFT, 700L),
      )
    val clip2 =
      VideoClipSegment(
        id = 2L,
        uriString = "/tmp/portrait.mp4",
        displayName = "portrait.mp4",
        sourceDurationMs = 4_000L,
        sourceWidthPx = 720,
        sourceHeightPx = 1280,
      )
    val audio =
      AudioTrackClip(
        id = 10L,
        uriString = "/tmp/bgm.mp3",
        displayName = "bgm.mp3",
        sourceDurationMs = 6_000L,
        fadeInEnabled = true,
        fadeOutEnabled = true,
      )
    val doc = VideoEditorDocumentState(clips = listOf(clip1, clip2), audioClips = listOf(audio))

    assertTrue(VideoEditorEngine.requiresCompositionPlayer(doc))
    val comp = VideoEditorEngine.buildComposition(doc, includeOverlays = true, forPreview = false, context = context)
    assertEquals(2, comp.sequences.size)
    assertEquals(2, comp.sequences[0].editedMediaItems.size)
    // Flip + audio envelope processors attached
    assertTrue(comp.sequences[0].editedMediaItems[0].effects.videoEffects.isNotEmpty())
    assertTrue(comp.sequences[0].editedMediaItems[0].effects.audioProcessors.isNotEmpty())
    assertTrue(comp.sequences[1].editedMediaItems[0].effects.audioProcessors.isNotEmpty())
    // Composition effects include normalized Presentation + VideoTransitionGlEffect
    assertTrue(comp.effects.videoEffects.size >= 2)
  }

  @Test
  fun `video editor screen displays vertical dividers transition seam picker zoom and vertical flip`() {
    val item = createDummyVideoItem("multi_join.mp4")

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

    // Verify lower block area vertical sidebar divider, vertical grid, and transport/zoom controls exist
    composeRule.onNodeWithTag("video_timeline_sidebar_divider", useUnmergedTree = true).assertExists()
    composeRule.onNodeWithTag("video_timeline_vertical_grid", useUnmergedTree = true).assertExists()
    composeRule.onNodeWithTag("video_transport_prev_button").assertIsDisplayed()
    composeRule.onNodeWithTag("video_transport_next_button").assertIsDisplayed()
    composeRule.onNodeWithTag("video_timeline_zoom_button").assertIsDisplayed()

    // Toggle zoom scale 1x -> 2x -> 0.5x
    composeRule.onNodeWithText("1x").assertIsDisplayed()
    composeRule.onNodeWithTag("video_timeline_zoom_button").performClick()
    composeRule.onNodeWithText("2x").assertIsDisplayed()
    composeRule.onNodeWithTag("video_timeline_zoom_button").performClick()
    composeRule.onNodeWithText("0.5x").assertIsDisplayed()

    // Select clip 1, test vertical flip inside Crop tray, then Copy clip to join two clips
    composeRule.onNodeWithTag("video_clip_segment_1").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_tool_crop").performScrollTo().performClick()
    composeRule.onNodeWithTag("editor_flip_vertical_button").performScrollTo().performClick()

    composeRule.onNodeWithTag("video_tool_copy").performScrollTo().performClick()
    composeRule.waitForIdle()

    // Seam transition pill now appears between Clip 1 and Clip 2!
    composeRule.onNodeWithTag("video_transition_seam_1", useUnmergedTree = true).performScrollTo().performClick()
    composeRule.waitForIdle()

    composeRule.onNodeWithTag("video_transition_context_bar").assertIsDisplayed()
    composeRule.onNodeWithTag("video_transition_tray").assertIsDisplayed()

    // Pick Crossfade transition -> slider becomes visible -> Apply All -> Done returns to root bar
    composeRule.onNodeWithTag("video_transition_type_crossfade").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_transition_duration_slider").performScrollTo().assertIsDisplayed()
    composeRule.onNodeWithTag("video_transition_apply_all_button").performScrollTo().performClick()
    composeRule.onNodeWithTag("video_contextual_done_button").performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_editor_root_bottom_bar").assertIsDisplayed()

    // Selecting Clip 2 and tapping Transition tool in Clip bar also opens Transition tray
    composeRule.onNodeWithTag("video_clip_segment_2").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_tool_transition").performScrollTo().performClick()
    composeRule.waitForIdle()
    composeRule.onNodeWithTag("video_transition_context_bar").assertIsDisplayed()
  }
}
