package com.example

import com.example.data.AudioTrackClip
import com.example.data.VideoCaptionAlignment
import com.example.data.VideoCaptionLayoutSpec
import com.example.data.VideoCaptionOverlay
import com.example.data.VideoClipSegment
import com.example.data.VideoClipTransition
import com.example.data.VideoEditorDocumentState
import com.example.data.VideoEditorEngine
import com.example.data.VideoTimelineUtils
import com.example.data.VideoTransitionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoEditorTimelineUnitTest {

  @Test
  fun transitionDurationClampingAndNormalizationWorkAcrossEdits() {
    val clip1 =
      VideoClipSegment(
        id = 1L,
        uriString = "/tmp/c1.mp4",
        displayName = "c1.mp4",
        sourceDurationMs = 5_000L,
      )
    val clip2 =
      VideoClipSegment(
        id = 2L,
        uriString = "/tmp/c2.mp4",
        displayName = "c2.mp4",
        sourceDurationMs = 1_000L,
      )
    val clip3 =
      VideoClipSegment(
        id = 3L,
        uriString = "/tmp/c3.mp4",
        displayName = "c3.mp4",
        sourceDurationMs = 6_000L,
      )

    var doc =
      VideoTimelineUtils.appendClips(
        doc = VideoEditorDocumentState(clips = listOf(clip1)),
        newSegments = listOf(clip2, clip3),
        defaultTransition = VideoClipTransition(VideoTransitionType.CROSSFADE, 1_400L),
      )

    assertEquals(3, doc.clips.size)
    assertTrue(doc.hasActiveTransitions)
    assertEquals(VideoTransitionType.CROSSFADE, doc.clips[0].transitionAfter.type)
    assertEquals(VideoTransitionType.CROSSFADE, doc.clips[1].transitionAfter.type)
    assertEquals(VideoTransitionType.NONE, doc.clips[2].transitionAfter.type)

    // Clamped to 80% of shortest adjacent clip (clip2 = 1000ms -> 800ms)
    assertEquals(800L, VideoTimelineUtils.effectiveTransitionDurationMs(doc.clips[0], doc.clips[1]))
    assertEquals(800L, VideoTimelineUtils.effectiveTransitionDurationMs(doc.clips[1], doc.clips[2]))

    // Transition windows match exact clip boundaries
    val windows = VideoEditorEngine.computeTransitionWindows(doc)
    assertEquals(2, windows.size)
    assertEquals(5_000L, windows[0].boundaryMs)
    assertEquals(6_000L, windows[1].boundaryMs)

    // Fade black centers symmetrically on boundary
    doc =
      VideoTimelineUtils.updateClipTransition(
        doc = doc,
        outgoingClipId = 2L,
        transition = VideoClipTransition(VideoTransitionType.FADE_BLACK, 800L),
      )
    val fadeWindows = VideoEditorEngine.computeTransitionWindows(doc)
    assertEquals(5_600L, fadeWindows[1].startMs)
    assertEquals(6_400L, fadeWindows[1].endMs)

    // Splitting clip 1 moves outgoing transition to right half and sets left seam to NONE
    val (splitDoc, rightId) = VideoTimelineUtils.splitClipAtPlayhead(doc, 2_500L, 10L)!!
    assertEquals(10L, rightId)
    assertEquals(VideoTransitionType.NONE, splitDoc.clips[0].transitionAfter.type)
    assertEquals(VideoTransitionType.CROSSFADE, splitDoc.clips[1].transitionAfter.type)

    // Deleting last clip clears trailing transition on the new final clip
    val (deletedDoc, _) = VideoTimelineUtils.deleteClip(splitDoc, splitDoc.clips.last().id)!!
    assertEquals(VideoTransitionType.NONE, deletedDoc.clips.last().transitionAfter.type)
  }

  @Test
  fun verticalFlipAndAudioFadesAreTrackedInModelAndEngineChecks() {
    val clip =
      VideoClipSegment(
        id = 1L,
        uriString = "/tmp/single.mp4",
        displayName = "single.mp4",
        sourceDurationMs = 4_000L,
      )
    val doc = VideoEditorDocumentState(clips = listOf(clip))
    assertFalse(VideoEditorEngine.requiresCompositionPlayer(doc))

    val flipped =
      VideoTimelineUtils.updateClipTransform(
        doc = doc,
        clipId = 1L,
        flipVertical = true,
      )
    assertTrue(flipped.clips[0].flipVertical)
    assertTrue(flipped.hasChangesAgainst(doc))
    assertTrue(VideoEditorEngine.requiresCompositionPlayer(flipped))

    val audioWithFade =
      AudioTrackClip(
        id = 2L,
        uriString = "/tmp/bgm.mp3",
        displayName = "bgm.mp3",
        sourceDurationMs = 4_000L,
        fadeInEnabled = true,
        fadeOutEnabled = true,
      )
    assertTrue(audioWithFade.fadeInEnabled)
    assertTrue(audioWithFade.fadeOutEnabled)
  }

  @Test
  fun captionTransformHelpersNormalizeAndSnapRotationAndScaleBounds() {
    assertEquals(0f, VideoCaptionLayoutSpec.normalizeRotationDegrees(360f), 0.01f)
    assertEquals(-90f, VideoCaptionLayoutSpec.normalizeRotationDegrees(270f), 0.01f)
    assertEquals(45f, VideoCaptionLayoutSpec.normalizeRotationDegrees(-315f), 0.01f)
    assertEquals(0f, VideoCaptionLayoutSpec.normalizeRotationDegrees(Float.NaN), 0.01f)

    // Gentle snapping near cardinal angles
    assertEquals(0f, VideoCaptionLayoutSpec.snapRotationDegrees(2.5f), 0.01f)
    assertEquals(90f, VideoCaptionLayoutSpec.snapRotationDegrees(88f), 0.01f)
    assertEquals(-90f, VideoCaptionLayoutSpec.snapRotationDegrees(-92.5f), 0.01f)
    assertEquals(180f, VideoCaptionLayoutSpec.snapRotationDegrees(-178f), 0.01f)
    assertEquals(33f, VideoCaptionLayoutSpec.snapRotationDegrees(33f), 0.01f)

    val cap = VideoCaptionOverlay(id = 1L, text = "Test", startTimeMs = 0L, endTimeMs = 2_000L)
    assertEquals(0f, cap.rotationDegrees, 0.01f)
    assertEquals(VideoCaptionAlignment.CENTER, cap.alignment)
    assertTrue(VideoCaptionLayoutSpec.MIN_FONT_SCALE < 1.0f)
    assertTrue(VideoCaptionLayoutSpec.MAX_FONT_SCALE_MULT >= 2.4f)
  }
}
