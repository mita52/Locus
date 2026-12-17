package com.example.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.SurfaceTexture
import android.net.Uri
import android.provider.OpenableColumns
import android.view.Gravity
import android.view.Surface
import android.view.TextureView
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import java.util.concurrent.atomic.AtomicLong
import com.example.R
import com.example.data.AdjustSubTool
import com.example.data.AdjustmentsState
import com.example.data.CropDragHandle
import com.example.data.CropGeometryUtils
import com.example.data.ImageEditorPalette
import com.example.data.NormalizedPoint
import com.example.data.NormalizedRect
import com.example.data.StorageItem
import com.example.data.VideoAudioContextTool
import com.example.data.VideoCaptionAlignment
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
import com.example.data.VideoEditorSelection
import com.example.data.VideoTimelineUtils
import com.example.media.AudioPlaybackService
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private sealed interface VideoCaptionDialogState {
  data object NewCaption : VideoCaptionDialogState
  data class EditExisting(val caption: VideoCaptionOverlay) : VideoCaptionDialogState
}

@OptIn(UnstableApi::class)
@Composable
fun VideoEditorScreen(
  item: StorageItem,
  backHandlerEnabled: Boolean = true,
  onClose: () -> Unit,
  onSaveAsCopy: suspend (StorageItem, String, File) -> Boolean,
  onSaveOverwrite: suspend (StorageItem, File) -> Boolean,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val coroutineScope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  val itemKey = Triple(item.path, item.lastModifiedMillis ?: 0L, item.sizeBytes ?: 0L)
  var isProbing by remember(itemKey) { mutableStateOf(true) }
  var loadError by remember(itemKey) { mutableStateOf(false) }
  var baselineDoc by remember(itemKey) { mutableStateOf<VideoEditorDocumentState?>(null) }
  var history by remember(itemKey) { mutableStateOf(VideoEditorHistoryState()) }
  var liveDoc by remember(itemKey) { mutableStateOf(VideoEditorDocumentState()) }
  var nextIdCounter by remember(itemKey) { mutableLongStateOf(2L) }

  // Contextual block selection & dock trays
  var selection by remember(itemKey) { mutableStateOf<VideoEditorSelection>(VideoEditorSelection.None) }
  var activeRootTray by remember(itemKey) { mutableStateOf<VideoEditorRootTab?>(null) }
  var activeClipTool by remember(itemKey) { mutableStateOf<VideoClipContextTool?>(null) }
  var showAudioVolumeTray by remember(itemKey) { mutableStateOf(false) }
  var showCaptionStyleTray by remember(itemKey) { mutableStateOf(false) }
  var adjustSubTool by remember { mutableStateOf(AdjustSubTool.EXPOSURE) }

  var playheadMs by remember(itemKey) { mutableLongStateOf(0L) }
  var isPlaying by remember(itemKey) { mutableStateOf(false) }
  var timelineZoomScale by remember(itemKey) { mutableFloatStateOf(1.0f) }

  // Drag undo snapshots & dialogs/sheets
  var sliderDragSnapshot by remember { mutableStateOf<VideoEditorDocumentState?>(null) }
  var captionDialogTarget by remember { mutableStateOf<VideoCaptionDialogState?>(null) }
  var showAssetsSheet by remember { mutableStateOf(false) }
  var showSaveSheet by remember { mutableStateOf(false) }
  var showDiscardDialog by remember { mutableStateOf(false) }

  // Export state
  var isExporting by remember { mutableStateOf(false) }
  var exportProgress by remember { mutableIntStateOf(0) }
  var activeExportJob by remember { mutableStateOf<Job?>(null) }

  // Pending picker targets
  var pendingReplaceClipId by remember { mutableStateOf<Long?>(null) }
  var pendingReplaceAudioId by remember { mutableStateOf<Long?>(null) }

  val isRobolectric = remember { VideoEditorEngine.isRobolectricEnvironment() }

  fun selectBlock(next: VideoEditorSelection) {
    selection = next
    activeRootTray = null
    if (next !is VideoEditorSelection.Clip) {
      activeClipTool = null
    }
    if (next !is VideoEditorSelection.Audio) {
      showAudioVolumeTray = false
    }
    if (next !is VideoEditorSelection.Caption) {
      showCaptionStyleTray = false
    }
  }

  LaunchedEffect(itemKey) {
    AudioPlaybackService.stopPlayback(context)
    isProbing = true
    loadError = false
    val sourcePath = item.path
    val meta = VideoEditorEngine.probeVideoMetadata(context, sourcePath)
    val initialClip =
      VideoClipSegment(
        id = 1L,
        uriString = sourcePath,
        displayName = item.displayName,
        sourceDurationMs = meta.durationMs,
        sourceWidthPx = meta.widthPx,
        sourceHeightPx = meta.heightPx,
      )
    val initialDoc = VideoEditorDocumentState(clips = listOf(initialClip))
    baselineDoc = initialDoc
    history = VideoEditorHistoryState(current = initialDoc)
    liveDoc = initialDoc
    selection = VideoEditorSelection.None
    activeRootTray = null
    activeClipTool = null
    showAudioVolumeTray = false
    showCaptionStyleTray = false
    nextIdCounter = 2L
    playheadMs = 0L
    isProbing = false
  }

  // Real playback engine
  val playerRef = remember(itemKey) { arrayOfNulls<Player>(1) }
  var activePlayer by remember(itemKey) { mutableStateOf<Player?>(null) }
  var activeCompClockMs by remember(itemKey) { mutableStateOf<AtomicLong?>(null) }
  var hasRenderedFirstFrame by remember(itemKey) { mutableStateOf(false) }
  var playerVideoRatio by remember(itemKey) { mutableFloatStateOf(0f) }
  var posterBitmap by remember(itemKey) { mutableStateOf<Bitmap?>(null) }
  var compositionFailed by remember(itemKey) { mutableStateOf(false) }

  val clipCompositionResetKey =
    liveDoc.clips.map { Triple(it.id, it.uriString, it.transitionAfter) }
  LaunchedEffect(itemKey, clipCompositionResetKey) {
    compositionFailed = false
  }

  DisposableEffect(itemKey) {
    onDispose {
      activePlayer = null
      activeCompClockMs = null
      playerRef[0]?.let { existing -> runCatching { existing.release() } }
      playerRef[0] = null
    }
  }

  DisposableEffect(activePlayer) {
    val player = activePlayer ?: return@DisposableEffect onDispose {}
    hasRenderedFirstFrame = false
    playerVideoRatio = 0f
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
        }

        override fun onRenderedFirstFrame() {
          hasRenderedFirstFrame = true
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
          if (videoSize.width > 0 && videoSize.height > 0) {
            playerVideoRatio =
              (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
          }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          if (playbackState == Player.STATE_ENDED) {
            isPlaying = false
            val total = liveDoc.totalDurationMs
            playheadMs = total
            activeCompClockMs?.set(total)
          }
        }

        override fun onPlayerError(error: PlaybackException) {
          if (player is CompositionPlayer) {
            compositionFailed = true
          }
        }
      }
    player.addListener(listener)
    onDispose {
      player.removeListener(listener)
    }
  }

  val structuralDocKey =
    Triple(liveDoc.clips, liveDoc.audioClips, liveDoc.aspectRatio) to
      (liveDoc.adjustments to liveDoc.isMasterMuted)
  val needsComposition =
    !isRobolectric &&
      !isProbing &&
      liveDoc.clips.isNotEmpty() &&
      !compositionFailed &&
      VideoEditorEngine.requiresCompositionPlayer(liveDoc)

  LaunchedEffect(itemKey, isRobolectric, isProbing, needsComposition, compositionFailed, structuralDocKey) {
    if (isRobolectric || isProbing || liveDoc.clips.isEmpty()) return@LaunchedEffect
    val docSnapshot = liveDoc
    val resumePos = playheadMs.coerceIn(0L, docSnapshot.totalDurationMs.coerceAtLeast(1L))
    val wasPlaying = isPlaying

    if (needsComposition) {
      delay(160L)
      hasRenderedFirstFrame = false
      val tailBitmaps =
        VideoEditorEngine.prepareTransitionBitmaps(
          context = context,
          doc = docSnapshot,
          forPreview = true,
        )
      val currentExisting = playerRef[0]
      if (currentExisting != null) {
        activePlayer = null
        activeCompClockMs = null
        playerRef[0] = null
        delay(48L)
        runCatching { currentExisting.release() }
      }
      val compPlayer =
        runCatching { CompositionPlayer.Builder(context).build() }.getOrNull()
      if (compPlayer == null) {
        compositionFailed = true
        return@LaunchedEffect
      }
      val clockMs = AtomicLong(resumePos)
      val prepared =
        runCatching {
          val comp =
            VideoEditorEngine.buildComposition(
              doc = docSnapshot,
              includeOverlays = false,
              forPreview = true,
              context = context,
              transitionBitmaps = tailBitmaps,
              previewTimelineClockMs = clockMs,
            )
          compPlayer.setComposition(comp)
          compPlayer.prepare()
          compPlayer.seekTo(resumePos)
          if (wasPlaying) compPlayer.play() else compPlayer.pause()
        }
      if (prepared.isFailure) {
        runCatching { compPlayer.release() }
        compositionFailed = true
        return@LaunchedEffect
      }
      activeCompClockMs = clockMs
      playerRef[0] = compPlayer
      activePlayer = compPlayer
    } else {
      delay(60L)
      activeCompClockMs = null
      val existing = playerRef[0]
      val exoPlayer: ExoPlayer =
        if (existing is ExoPlayer) {
          existing
        } else {
          if (existing != null) {
            hasRenderedFirstFrame = false
            activePlayer = null
            playerRef[0] = null
            delay(48L)
            runCatching { existing.release() }
          }
          val created = runCatching { ExoPlayer.Builder(context).build() }.getOrNull() ?: return@LaunchedEffect
          playerRef[0] = created
          activePlayer = created
          created
        }

      val mediaItems =
        docSnapshot.clips.map { clip ->
          val uri =
            if (clip.uriString.startsWith("/")) Uri.fromFile(File(clip.uriString))
            else Uri.parse(clip.uriString)
          val safeDur = clip.sourceDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CLIP_DURATION_MS)
          val startMs = clip.trimStartMs.coerceIn(0L, (safeDur - 50L).coerceAtLeast(0L))
          val endMs = clip.trimEndMs.coerceIn((startMs + 50L).coerceAtMost(safeDur), safeDur)
          MediaItem.Builder()
            .setUri(uri)
            .setClippingConfiguration(
              MediaItem.ClippingConfiguration.Builder()
                .setStartPositionMs(startMs)
                .setEndPositionMs(endMs)
                .build(),
            )
            .build()
        }
      val activeRange = VideoTimelineUtils.findRangeAtTime(docSnapshot.clips, resumePos)
      val itemIdx = activeRange?.index ?: 0
      val activeClipSeg = activeRange?.clip ?: docSnapshot.clips.first()
      val localSourceMs =
        if (activeRange != null) {
          ((resumePos - activeRange.startMs).coerceAtLeast(0L) * activeClipSeg.speed)
            .roundToLong()
            .coerceIn(0L, activeClipSeg.trimmedSourceDurationMs)
        } else {
          0L
        }
      exoPlayer.setMediaItems(mediaItems, itemIdx, localSourceMs)
      exoPlayer.volume =
        if (docSnapshot.isMasterMuted || activeClipSeg.isMuted) 0f else activeClipSeg.volume.coerceIn(0f, 1f)
      exoPlayer.setPlaybackSpeed(activeClipSeg.speed)
      exoPlayer.prepare()
      if (wasPlaying) exoPlayer.play() else exoPlayer.pause()
    }
  }

  // Keep GL transition timeline clock synchronized every vsync during CompositionPlayer playback/scrubbing
  LaunchedEffect(activePlayer, activeCompClockMs, isPlaying) {
    val compPlayer = activePlayer as? CompositionPlayer ?: return@LaunchedEffect
    val clockMs = activeCompClockMs ?: return@LaunchedEffect
    while (true) {
      clockMs.set(compPlayer.currentPosition.coerceAtLeast(0L))
      if (!isPlaying) {
        delay(64L)
      } else {
        withFrameNanos { }
      }
    }
  }

  // Extract a quick preview poster frame whenever stage is paused or awaiting first decoded frame
  val shouldRefreshPoster =
    !isRobolectric &&
      !isProbing &&
      liveDoc.clips.isNotEmpty() &&
      (!isPlaying || !hasRenderedFirstFrame || activePlayer == null)
  val posterBucket = if (shouldRefreshPoster) playheadMs / 250L else -1L
  LaunchedEffect(itemKey, liveDoc.clips, liveDoc.aspectRatio, posterBucket) {
    if (posterBucket < 0L) return@LaunchedEffect
    val bmp = VideoEditorEngine.extractClipFrameForPreview(context, liveDoc, playheadMs)
    if (bmp != null && !bmp.isRecycled) {
      posterBitmap = bmp
    }
  }

  LaunchedEffect(activePlayer, isPlaying, isProbing) {
    val player = activePlayer
    if (player == null) {
      while (isPlaying && !isProbing) {
        delay(100L)
        val total = liveDoc.totalDurationMs.coerceAtLeast(1L)
        val next = playheadMs + 100L
        if (next >= total) {
          playheadMs = total
          isPlaying = false
        } else {
          playheadMs = next
        }
      }
      return@LaunchedEffect
    }
    var lastSyncedClipIndex = -1
    while (isPlaying) {
      val total = liveDoc.totalDurationMs.coerceAtLeast(1L)
      val pos =
        if (player is CompositionPlayer) {
          player.currentPosition.coerceIn(0L, total)
        } else {
          val ranges = VideoTimelineUtils.clipTimeRanges(liveDoc.clips)
          val idx = player.currentMediaItemIndex.coerceIn(0, (ranges.size - 1).coerceAtLeast(0))
          val range = ranges.getOrNull(idx)
          if (range != null) {
            if (idx != lastSyncedClipIndex) {
              lastSyncedClipIndex = idx
              player.setPlaybackSpeed(range.clip.speed)
              player.volume =
                if (liveDoc.isMasterMuted || range.clip.isMuted) 0f else range.clip.volume.coerceIn(0f, 1f)
            }
            val localMs = (player.currentPosition.coerceAtLeast(0L) / range.clip.speed).roundToLong()
            (range.startMs + localMs).coerceIn(0L, total)
          } else {
            player.currentPosition.coerceIn(0L, total)
          }
        }
      playheadMs = pos
      delay(60L)
    }
  }

  fun allocateId(): Long {
    val id = nextIdCounter
    nextIdCounter += 1L
    return id
  }

  fun commitDoc(nextDoc: VideoEditorDocumentState) {
    sliderDragSnapshot = null
    history = history.commit(nextDoc)
    liveDoc = history.current
    val maxDur = liveDoc.totalDurationMs.coerceAtLeast(0L)
    if (playheadMs > maxDur) {
      playheadMs = maxDur
    }
  }

  fun ensureSelectionConsistent(doc: VideoEditorDocumentState) {
    when (val sel = selection) {
      VideoEditorSelection.None -> Unit
      is VideoEditorSelection.Clip -> {
        if (doc.clips.none { it.id == sel.clipId }) {
          val fallback = doc.clips.firstOrNull()?.id
          selection = if (fallback != null) VideoEditorSelection.Clip(fallback) else VideoEditorSelection.None
        }
      }
      is VideoEditorSelection.Transition -> {
        val idx = doc.clips.indexOfFirst { it.id == sel.clipId }
        if (idx < 0 || idx >= doc.clips.lastIndex) {
          selection = VideoEditorSelection.None
        }
      }
      is VideoEditorSelection.Audio -> {
        if (doc.audioClips.none { it.id == sel.audioId }) {
          selection = VideoEditorSelection.None
          showAudioVolumeTray = false
        }
      }
      is VideoEditorSelection.Caption -> {
        if (doc.captions.none { it.id == sel.captionId }) {
          selection = VideoEditorSelection.None
          showCaptionStyleTray = false
        }
      }
    }
  }

  fun performUndo() {
    sliderDragSnapshot = null
    history = history.undo()
    liveDoc = history.current
    ensureSelectionConsistent(liveDoc)
    playheadMs = playheadMs.coerceIn(0L, liveDoc.totalDurationMs.coerceAtLeast(0L))
  }

  fun performRedo() {
    sliderDragSnapshot = null
    history = history.redo()
    liveDoc = history.current
    ensureSelectionConsistent(liveDoc)
    playheadMs = playheadMs.coerceIn(0L, liveDoc.totalDurationMs.coerceAtLeast(0L))
  }

  fun seekToTimelineMs(targetMs: Long) {
    val clamped = targetMs.coerceIn(0L, liveDoc.totalDurationMs.coerceAtLeast(0L))
    playheadMs = clamped
    val range = VideoTimelineUtils.findRangeAtTime(liveDoc.clips, clamped)
    if (range != null && selection is VideoEditorSelection.Clip) {
      selection = VideoEditorSelection.Clip(range.clip.id)
    }
    activePlayer?.let { player ->
      if (player is CompositionPlayer) {
        activeCompClockMs?.set(clamped)
        player.seekTo(clamped)
      } else if (range != null) {
        val localSourceMs =
          ((clamped - range.startMs).coerceAtLeast(0L) * range.clip.speed)
            .roundToLong()
            .coerceIn(0L, range.clip.trimmedSourceDurationMs)
        player.seekTo(range.index, localSourceMs)
        player.volume =
          if (liveDoc.isMasterMuted || range.clip.isMuted) 0f else range.clip.volume.coerceIn(0f, 1f)
        player.setPlaybackSpeed(range.clip.speed)
      }
    }
  }

  fun togglePlayPause() {
    val total = liveDoc.totalDurationMs.coerceAtLeast(1L)
    if (isPlaying) {
      isPlaying = false
      activePlayer?.pause()
    } else {
      if (playheadMs >= total - 50L) {
        seekToTimelineMs(0L)
      }
      isPlaying = true
      activePlayer?.play()
    }
  }

  // Single video picker for Replace
  val pickVideoLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
      val replaceTargetId = pendingReplaceClipId
      pendingReplaceClipId = null
      if (uri == null) return@rememberLauncherForActivityResult
      coroutineScope.launch {
        val uriStr = uri.toString()
        val displayName = resolveUriDisplayName(context, uri) ?: "video.mp4"
        val meta = VideoEditorEngine.probeVideoMetadata(context, uriStr)
        if (replaceTargetId != null) {
          val updated =
            VideoTimelineUtils.replaceClip(
              doc = liveDoc,
              clipId = replaceTargetId,
              newUriString = uriStr,
              newDisplayName = displayName,
              newSourceDurationMs = meta.durationMs,
              newWidthPx = meta.widthPx,
              newHeightPx = meta.heightPx,
            )
          commitDoc(updated)
          selectBlock(VideoEditorSelection.Clip(replaceTargetId))
        } else {
          val newId = allocateId()
          val updated =
            VideoTimelineUtils.appendClip(
              doc = liveDoc,
              newClipId = newId,
              uriString = uriStr,
              displayName = displayName,
              sourceDurationMs = meta.durationMs,
              widthPx = meta.widthPx,
              heightPx = meta.heightPx,
            )
          commitDoc(updated)
          selectBlock(VideoEditorSelection.Clip(newId))
        }
      }
    }

  // Multi-video picker for Append / Join multiple clips at once
  val pickMultipleVideosLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.PickMultipleVisualMedia(10),
    ) { uris ->
      if (uris.isEmpty()) return@rememberLauncherForActivityResult
      coroutineScope.launch {
        val newSegments =
          uris.map { uri ->
            val uriStr = uri.toString()
            val displayName = resolveUriDisplayName(context, uri) ?: "video.mp4"
            val meta = VideoEditorEngine.probeVideoMetadata(context, uriStr)
            VideoClipSegment(
              id = allocateId(),
              uriString = uriStr,
              displayName = displayName,
              sourceDurationMs = meta.durationMs,
              sourceWidthPx = meta.widthPx,
              sourceHeightPx = meta.heightPx,
            )
          }
        val updated = VideoTimelineUtils.appendClips(liveDoc, newSegments)
        commitDoc(updated)
        newSegments.firstOrNull()?.let { firstNew ->
          selectBlock(VideoEditorSelection.Clip(firstNew.id))
        }
        if (newSegments.size > 1) {
          snackbarHostState.showSnackbar(
            context.getString(R.string.video_editor_clips_joined_format, newSegments.size),
          )
        }
      }
    }

  // Audio picker for Add & Replace Audio
  val pickAudioLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.GetContent(),
    ) { uri ->
      val replaceTargetAudioId = pendingReplaceAudioId
      pendingReplaceAudioId = null
      if (uri == null) return@rememberLauncherForActivityResult
      coroutineScope.launch {
        val uriStr = uri.toString()
        val displayName = resolveUriDisplayName(context, uri) ?: "audio"
        val measuredDur = VideoEditorEngine.probeAudioDurationOrNull(context, uriStr)
        val dur =
          measuredDur
            ?: (liveDoc.totalDurationMs - playheadMs)
              .coerceIn(VideoTimelineUtils.MIN_CLIP_DURATION_MS, 10_000L)
        if (replaceTargetAudioId != null) {
          val updated =
            VideoTimelineUtils.replaceAudioClip(
              doc = liveDoc,
              audioId = replaceTargetAudioId,
              newUriString = uriStr,
              newDisplayName = displayName,
              newSourceDurationMs = dur,
            )
          commitDoc(updated)
          selectBlock(VideoEditorSelection.Audio(replaceTargetAudioId))
        } else {
          val newId = allocateId()
          val updated =
            VideoTimelineUtils.addAudioClip(
              doc = liveDoc,
              newAudioId = newId,
              uriString = uriStr,
              displayName = displayName,
              sourceDurationMs = dur,
              timelineStartMs = playheadMs,
            )
          commitDoc(updated)
          selectBlock(VideoEditorSelection.Audio(newId))
        }
        if (measuredDur == null && !VideoEditorEngine.isRobolectricEnvironment()) {
          snackbarHostState.showSnackbar(
            context.getString(R.string.video_editor_audio_duration_fallback),
          )
        }
      }
    }

  fun handleAttemptClose() {
    if (isExporting) return
    if (liveDoc.hasChangesAgainst(baselineDoc)) {
      showDiscardDialog = true
    } else {
      onClose()
    }
  }

  fun executeExportAndSave(overwrite: Boolean) {
    if (isExporting || liveDoc.clips.isEmpty()) return
    showSaveSheet = false
    isPlaying = false
    activePlayer?.pause()
    exportProgress = 0
    isExporting = true

    activeExportJob =
      coroutineScope.launch {
        val outFile =
          File(context.cacheDir, "locus_video_export_${System.currentTimeMillis()}.mp4")
        val exportResult =
          VideoEditorEngine.exportEditedVideo(
            context = context,
            doc = liveDoc,
            outputFile = outFile,
            onProgress = { pct -> exportProgress = pct },
          )
        exportResult.fold(
          onSuccess = { exportedFile ->
            val saved =
              if (overwrite) {
                onSaveOverwrite(item, exportedFile)
              } else {
                val copyName = VideoTimelineUtils.buildEditedVideoFileName(item.displayName)
                onSaveAsCopy(item, copyName, exportedFile)
              }
            isExporting = false
            activeExportJob = null
            if (!saved) {
              snackbarHostState.showSnackbar(
                context.getString(R.string.video_editor_export_failed, "書き込みエラー"),
              )
            }
          },
          onFailure = { error ->
            isExporting = false
            activeExportJob = null
            snackbarHostState.showSnackbar(
              context.getString(
                R.string.video_editor_export_failed,
                error.localizedMessage ?: "変換エラー",
              ),
            )
          },
        )
      }
  }

  BackHandler(enabled = backHandlerEnabled && !isExporting) {
    handleAttemptClose()
  }

  val selectedClipId = (selection as? VideoEditorSelection.Clip)?.clipId
  val selectedTransitionClipId = (selection as? VideoEditorSelection.Transition)?.clipId
  val selectedAudioId = (selection as? VideoEditorSelection.Audio)?.audioId
  val selectedCaptionId = (selection as? VideoEditorSelection.Caption)?.captionId

  val activeClip =
    remember(liveDoc.clips, selectedClipId, playheadMs) {
      (selectedClipId?.let { id -> liveDoc.clips.firstOrNull { it.id == id } })
        ?: VideoTimelineUtils.findRangeAtTime(liveDoc.clips, playheadMs)?.clip
        ?: liveDoc.clips.firstOrNull()
    }
  val selectedTransitionOutgoingIndex =
    remember(liveDoc.clips, selectedTransitionClipId) {
      val idx = liveDoc.clips.indexOfFirst { it.id == selectedTransitionClipId }
      if (idx in 0 until liveDoc.clips.lastIndex) idx else -1
    }
  val selectedTransitionOutgoingClip =
    liveDoc.clips.getOrNull(selectedTransitionOutgoingIndex)
  val selectedAudio =
    remember(liveDoc.audioClips, selectedAudioId) {
      selectedAudioId?.let { id -> liveDoc.audioClips.firstOrNull { it.id == id } }
    }
  val selectedCaption =
    remember(liveDoc.captions, selectedCaptionId) {
      selectedCaptionId?.let { id -> liveDoc.captions.firstOrNull { it.id == id } }
    }

  val showCropOverlay =
    selection is VideoEditorSelection.Clip && activeClipTool == VideoClipContextTool.CROP

  val hasChanges = liveDoc.hasChangesAgainst(baselineDoc)

  Scaffold(
    containerColor = colors.surfaceContainerLow,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      VideoEditorTopBar(
        canUndo = history.canUndo,
        canRedo = history.canRedo,
        canSave = !isProbing && !loadError && liveDoc.clips.isNotEmpty(),
        isExporting = isExporting,
        hasChanges = hasChanges,
        onClose = { handleAttemptClose() },
        onUndo = { performUndo() },
        onRedo = { performRedo() },
        onOpenSaveOptions = { showSaveSheet = true },
        onSaveAsCopyDirect = { executeExportAndSave(overwrite = false) },
        onSaveOverwriteDirect = { executeExportAndSave(overwrite = true) },
        onResetAll = {
          baselineDoc?.let { base ->
            selectBlock(VideoEditorSelection.None)
            playheadMs = 0L
            commitDoc(base)
          }
        },
      )
    },
  ) { innerPadding ->
    BoxWithConstraints(
      modifier = Modifier.fillMaxSize().padding(innerPadding),
    ) {
      val fixedStageHeight = (maxHeight - 318.dp).coerceIn(92.dp, maxHeight * 0.43f)
      val lowerMaxHeight = (maxHeight - fixedStageHeight).coerceAtLeast(220.dp)
      val adaptiveTrayMaxHeight = (lowerMaxHeight - 196.dp).coerceIn(96.dp, 176.dp)
      val controlsScrollState = rememberScrollState()

      Column(modifier = Modifier.fillMaxSize()) {
        // Preview Canvas Stage (always fixed height across dock transitions)
        Box(
          modifier =
            Modifier.height(fixedStageHeight)
              .fillMaxWidth()
              .background(colors.surfaceContainerLow)
              .testTag("video_editor_canvas_area"),
          contentAlignment = Alignment.Center,
        ) {
          when {
            isProbing -> {
              CircularProgressIndicator(color = colors.primary)
            }
            loadError || liveDoc.clips.isEmpty() -> {
              Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.padding(24.dp),
              ) {
                Text(
                  text = stringResource(R.string.video_editor_load_failed),
                  style = MaterialTheme.typography.bodyMedium,
                  color = colors.onSurface,
                  textAlign = TextAlign.Center,
                )
                OutlinedButton(onClick = onClose) {
                  Text(stringResource(R.string.editor_close_cd))
                }
              }
            }
            else -> {
              VideoStageViewport(
                doc = liveDoc,
                activeClip = activeClip,
                playheadMs = playheadMs,
                player = activePlayer,
                hasRenderedFirstFrame = hasRenderedFirstFrame,
                playerVideoRatio = playerVideoRatio,
                posterBitmap = posterBitmap,
                preferCompositionSurface = needsComposition,
                isRobolectric = isRobolectric,
                showCropOverlay = showCropOverlay,
                selectedCaptionId = selectedCaptionId,
                onTogglePlay = { togglePlayPause() },
                onCropDragStart = {
                  if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                },
                onCropRectUpdate = { nextRect ->
                  val target = activeClip ?: return@VideoStageViewport
                  liveDoc =
                    VideoTimelineUtils.updateClipTransform(
                      doc = liveDoc,
                      clipId = target.id,
                      cropRect = nextRect,
                    )
                },
                onCropDragEnd = {
                  sliderDragSnapshot?.let { prev ->
                    history = history.pushPreviousSnapshot(prev, liveDoc)
                    sliderDragSnapshot = null
                  }
                },
                onSelectCaption = { capId ->
                  selectBlock(VideoEditorSelection.Caption(capId))
                },
                onDoubleTapCaption = { cap ->
                  selectBlock(VideoEditorSelection.Caption(cap.id))
                  captionDialogTarget = VideoCaptionDialogState.EditExisting(cap)
                },
                onQuickDeleteCaption = { capId ->
                  val nextDoc = VideoTimelineUtils.deleteCaption(liveDoc, capId)
                  selectBlock(VideoEditorSelection.None)
                  commitDoc(nextDoc)
                },
                onCaptionTransformStart = { _ ->
                  // Keep current selection/dock stable while dragging (avoid interrupting gesture)
                  if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                },
                onCaptionTransformUpdate = { capId, nextCenter, nextScale, nextRotation ->
                  liveDoc =
                    VideoTimelineUtils.updateCaption(liveDoc, capId) { cap ->
                      cap.copy(
                        center = nextCenter,
                        fontScale =
                          nextScale.coerceIn(
                            VideoCaptionLayoutSpec.MIN_FONT_SCALE,
                            VideoCaptionLayoutSpec.MAX_FONT_SCALE_MULT,
                          ),
                        rotationDegrees = VideoCaptionLayoutSpec.normalizeRotationDegrees(nextRotation),
                      )
                    }
                },
                onCaptionTransformEnd = {
                  sliderDragSnapshot?.let { prev ->
                    history = history.pushPreviousSnapshot(prev, liveDoc)
                    sliderDragSnapshot = null
                  }
                },
              )
            }
          }
        }

        // Lower Interactive Editor Section: Centered Transport -> Ruler/Timeline -> Expandable Tray -> Bottom Bar
        Surface(
          color = colors.surface,
          tonalElevation = 1.dp,
          modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxSize()) {
            VideoEditorTransportBar(
              isPlaying = isPlaying,
              playheadMs = playheadMs,
              totalDurationMs = liveDoc.totalDurationMs,
              isBusy = isExporting || isProbing,
              timelineZoomScale = timelineZoomScale,
              onTogglePlayPause = { togglePlayPause() },
              onJumpPrevBoundary = {
                if (isPlaying) {
                  isPlaying = false
                  activePlayer?.pause()
                }
                val starts = VideoTimelineUtils.clipTimeRanges(liveDoc.clips).map { it.startMs }
                val prevTarget = starts.lastOrNull { it < playheadMs - 150L } ?: 0L
                seekToTimelineMs(prevTarget)
              },
              onJumpNextBoundary = {
                if (isPlaying) {
                  isPlaying = false
                  activePlayer?.pause()
                }
                val ends = VideoTimelineUtils.clipTimeRanges(liveDoc.clips).map { it.endMs }
                val nextTarget = ends.firstOrNull { it > playheadMs + 150L } ?: liveDoc.totalDurationMs
                seekToTimelineMs(nextTarget)
              },
              onCycleTimelineZoom = {
                timelineZoomScale =
                  when {
                    timelineZoomScale < 0.8f -> 1.0f
                    timelineZoomScale < 1.5f -> 2.0f
                    else -> 0.5f
                  }
              },
            )

            HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant.copy(alpha = 0.6f))

            // Multi-track scrollable timeline
            Box(
              modifier = Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
              if (!isProbing && liveDoc.clips.isNotEmpty()) {
                VideoEditorTimeline(
                  doc = liveDoc,
                  playheadMs = playheadMs,
                  isPlaying = isPlaying,
                  selectedClipId = selectedClipId,
                  selectedTransitionClipId = selectedTransitionClipId,
                  selectedAudioId = selectedAudioId,
                  selectedCaptionId = selectedCaptionId,
                  isTrimHandlesVisible = selection is VideoEditorSelection.Clip,
                  timelineZoomScale = timelineZoomScale,
                  onScrubTimeline = { nextMs ->
                    if (isPlaying) {
                      isPlaying = false
                      activePlayer?.pause()
                    }
                    seekToTimelineMs(nextMs)
                  },
                  onSelectClip = { id ->
                    selectBlock(VideoEditorSelection.Clip(id))
                  },
                  onSelectTransition = { outgoingClipId ->
                    if (isPlaying) {
                      isPlaying = false
                      activePlayer?.pause()
                    }
                    VideoTimelineUtils.findRangeForClip(liveDoc.clips, outgoingClipId)?.let { range ->
                      seekToTimelineMs(range.endMs)
                    }
                    selectBlock(VideoEditorSelection.Transition(outgoingClipId))
                  },
                  onSelectAudio = { id ->
                    selectBlock(VideoEditorSelection.Audio(id))
                  },
                  onSelectCaption = { id ->
                    selectBlock(VideoEditorSelection.Caption(id))
                  },
                  onClearSelection = {
                    selectBlock(VideoEditorSelection.None)
                  },
                  onToggleMasterMute = {
                    commitDoc(liveDoc.copy(isMasterMuted = !liveDoc.isMasterMuted))
                  },
                  onAppendClipClick = {
                    pendingReplaceClipId = null
                    pickMultipleVideosLauncher.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                    )
                  },
                  onTrimDragStart = {
                    if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                  },
                  onTrimDragUpdate = { clipId, newStart, newEnd ->
                    liveDoc = VideoTimelineUtils.trimClip(liveDoc, clipId, newStart, newEnd)
                  },
                  onTrimDragEnd = {
                    sliderDragSnapshot?.let { prev ->
                      history = history.pushPreviousSnapshot(prev, liveDoc)
                      sliderDragSnapshot = null
                    }
                  },
                  onClipReorderStart = {
                    if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                  },
                  onClipReorderTo = { clipId, targetIndex ->
                    selectBlock(VideoEditorSelection.Clip(clipId))
                    liveDoc = VideoTimelineUtils.reorderClip(liveDoc, clipId, targetIndex)
                  },
                  onClipReorderEnd = {
                    sliderDragSnapshot?.let { prev ->
                      history = history.pushPreviousSnapshot(prev, liveDoc)
                      sliderDragSnapshot = null
                    }
                  },
                  onAudioDragStart = { audioId ->
                    selectBlock(VideoEditorSelection.Audio(audioId))
                    if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                  },
                  onAudioMoveUpdate = { audioId, nextTimelineStartMs ->
                    liveDoc = VideoTimelineUtils.moveAudioClip(liveDoc, audioId, nextTimelineStartMs)
                  },
                  onAudioTrimUpdate = { audioId, nextTimelineStartMs, nextTrimStartMs, nextTrimEndMs ->
                    liveDoc =
                      VideoTimelineUtils.trimAudioClipEdges(
                        doc = liveDoc,
                        audioId = audioId,
                        newTimelineStartMs = nextTimelineStartMs,
                        newTrimStartMs = nextTrimStartMs,
                        newTrimEndMs = nextTrimEndMs,
                      )
                  },
                  onAudioDragEnd = {
                    sliderDragSnapshot?.let { prev ->
                      history = history.pushPreviousSnapshot(prev, liveDoc)
                      sliderDragSnapshot = null
                    }
                  },
                  onCaptionDragStart = { captionId ->
                    selectBlock(VideoEditorSelection.Caption(captionId))
                    if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                  },
                  onCaptionMoveUpdate = { captionId, nextStartMs ->
                    liveDoc = VideoTimelineUtils.moveCaptionRange(liveDoc, captionId, nextStartMs)
                  },
                  onCaptionTrimUpdate = { captionId, nextStartMs, nextEndMs ->
                    liveDoc =
                      VideoTimelineUtils.trimCaptionRange(liveDoc, captionId, nextStartMs, nextEndMs)
                  },
                  onCaptionDragEnd = {
                    sliderDragSnapshot?.let { prev ->
                      history = history.pushPreviousSnapshot(prev, liveDoc)
                      sliderDragSnapshot = null
                    }
                  },
                )
              }
            }

            // Expandable tool tray above bottom dock (Speed, Volume, Crop, Adjust, Aspect, Transition, Audio Volume, Caption Style)
            val hasExpandedTray =
              when (selection) {
                VideoEditorSelection.None ->
                  activeRootTray == VideoEditorRootTab.ADJUST ||
                    activeRootTray == VideoEditorRootTab.ASPECT_RATIO
                is VideoEditorSelection.Clip ->
                  activeClipTool == VideoClipContextTool.SPEED ||
                    activeClipTool == VideoClipContextTool.VOLUME ||
                    activeClipTool == VideoClipContextTool.CROP ||
                    activeClipTool == VideoClipContextTool.ADJUST
                is VideoEditorSelection.Transition -> selectedTransitionOutgoingClip != null
                is VideoEditorSelection.Audio -> showAudioVolumeTray && selectedAudio != null
                is VideoEditorSelection.Caption -> showCaptionStyleTray && selectedCaption != null
              }

            AnimatedVisibility(
              visible = hasExpandedTray,
              enter = fadeIn(tween(150)) + expandVertically(tween(180)),
              exit = fadeOut(tween(120)) + shrinkVertically(tween(150)),
            ) {
              Surface(
                color = colors.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth().heightIn(max = adaptiveTrayMaxHeight),
              ) {
                Column(
                  modifier = Modifier.fillMaxWidth().verticalScroll(controlsScrollState),
                ) {
                  HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
                  when (selection) {
                    VideoEditorSelection.None -> {
                      when (activeRootTray) {
                        VideoEditorRootTab.ADJUST -> {
                          VideoAdjustmentsPanel(
                            selectedSubTool = adjustSubTool,
                            adjustments = liveDoc.adjustments,
                            onSelectSubTool = { adjustSubTool = it },
                            onResetAllAdjustments = {
                              commitDoc(liveDoc.copy(adjustments = AdjustmentsState()))
                            },
                            onDragStart = {
                              if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                            },
                            onValueChange = { tool, value ->
                              liveDoc =
                                liveDoc.copy(adjustments = liveDoc.adjustments.withValue(tool, value))
                            },
                            onDragEnd = {
                              sliderDragSnapshot?.let { prev ->
                                history = history.pushPreviousSnapshot(prev, liveDoc)
                                sliderDragSnapshot = null
                              }
                            },
                            onResetSingle = { tool ->
                              commitDoc(
                                liveDoc.copy(adjustments = liveDoc.adjustments.withValue(tool, 0f)),
                              )
                            },
                          )
                        }
                        VideoEditorRootTab.ASPECT_RATIO -> {
                          VideoAspectRatioPanel(
                            selectedAspectRatio = liveDoc.aspectRatio,
                            onSelectAspectRatio = { ratio ->
                              commitDoc(liveDoc.copy(aspectRatio = ratio))
                            },
                          )
                        }
                        else -> Unit
                      }
                    }

                    is VideoEditorSelection.Clip -> {
                      val clip = activeClip
                      if (clip != null) {
                        when (activeClipTool) {
                          VideoClipContextTool.SPEED -> {
                            VideoClipSpeedTray(
                              clip = clip,
                              onSpeedStartDrag = {
                                if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                              },
                              onSpeedChange = { spd ->
                                liveDoc = VideoTimelineUtils.updateClipSpeed(liveDoc, clip.id, spd)
                              },
                              onSpeedEndDrag = {
                                sliderDragSnapshot?.let { prev ->
                                  history = history.pushPreviousSnapshot(prev, liveDoc)
                                  sliderDragSnapshot = null
                                }
                              },
                              onSpeedPresetClick = { spd ->
                                commitDoc(VideoTimelineUtils.updateClipSpeed(liveDoc, clip.id, spd))
                              },
                            )
                          }
                          VideoClipContextTool.VOLUME -> {
                            VideoClipVolumeTray(
                              clip = clip,
                              onVolumeStartDrag = {
                                if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                              },
                              onVolumeChange = { vol ->
                                liveDoc =
                                  VideoTimelineUtils.updateClipVolume(
                                    doc = liveDoc,
                                    clipId = clip.id,
                                    volume = vol,
                                    isMuted = vol <= 0.005f,
                                  )
                              },
                              onVolumeEndDrag = {
                                sliderDragSnapshot?.let { prev ->
                                  history = history.pushPreviousSnapshot(prev, liveDoc)
                                  sliderDragSnapshot = null
                                }
                              },
                              onToggleClipMute = {
                                commitDoc(
                                  VideoTimelineUtils.updateClipVolume(
                                    doc = liveDoc,
                                    clipId = clip.id,
                                    volume = clip.volume,
                                    isMuted = !clip.isMuted,
                                  ),
                                )
                              },
                            )
                          }
                          VideoClipContextTool.CROP -> {
                            VideoClipCropTray(
                              clip = clip,
                              onFlipHorizontal = {
                                commitDoc(
                                  VideoTimelineUtils.updateClipTransform(
                                    doc = liveDoc,
                                    clipId = clip.id,
                                    flipHorizontal = !clip.flipHorizontal,
                                  ),
                                )
                              },
                              onFlipVertical = {
                                commitDoc(
                                  VideoTimelineUtils.updateClipTransform(
                                    doc = liveDoc,
                                    clipId = clip.id,
                                    flipVertical = !clip.flipVertical,
                                  ),
                                )
                              },
                              onRotate90 = {
                                commitDoc(
                                  VideoTimelineUtils.updateClipTransform(
                                    doc = liveDoc,
                                    clipId = clip.id,
                                    rotationQuarterTurns = clip.rotationQuarterTurns + 1,
                                  ),
                                )
                              },
                              onResetCrop = {
                                commitDoc(
                                  VideoTimelineUtils.updateClipTransform(
                                    doc = liveDoc,
                                    clipId = clip.id,
                                    cropRect = NormalizedRect.FULL,
                                    rotationQuarterTurns = 0,
                                    flipHorizontal = false,
                                    flipVertical = false,
                                  ),
                                )
                              },
                            )
                          }
                          VideoClipContextTool.ADJUST -> {
                            VideoAdjustmentsPanel(
                              selectedSubTool = adjustSubTool,
                              adjustments = liveDoc.adjustments,
                              onSelectSubTool = { adjustSubTool = it },
                              onResetAllAdjustments = {
                                commitDoc(liveDoc.copy(adjustments = AdjustmentsState()))
                              },
                              onDragStart = {
                                if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                              },
                              onValueChange = { tool, value ->
                                liveDoc =
                                  liveDoc.copy(adjustments = liveDoc.adjustments.withValue(tool, value))
                              },
                              onDragEnd = {
                                sliderDragSnapshot?.let { prev ->
                                  history = history.pushPreviousSnapshot(prev, liveDoc)
                                  sliderDragSnapshot = null
                                }
                              },
                              onResetSingle = { tool ->
                                commitDoc(
                                  liveDoc.copy(adjustments = liveDoc.adjustments.withValue(tool, 0f)),
                                )
                              },
                            )
                          }
                          else -> Unit
                        }
                      }
                    }

                    is VideoEditorSelection.Transition -> {
                      selectedTransitionOutgoingClip?.let { outClip ->
                        VideoTransitionTray(
                          transition = outClip.transitionAfter,
                          onSelectType = { trType ->
                            val nextTr =
                              outClip.transitionAfter.copy(
                                type = trType,
                                durationMs =
                                  outClip.transitionAfter.durationMs.coerceIn(
                                    VideoClipTransition.MIN_DURATION_MS,
                                    VideoClipTransition.MAX_DURATION_MS,
                                  ),
                              )
                            commitDoc(
                              VideoTimelineUtils.updateClipTransition(
                                doc = liveDoc,
                                outgoingClipId = outClip.id,
                                transition = nextTr,
                              ),
                            )
                          },
                          onDurationStartDrag = {
                            if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                          },
                          onDurationChange = { nextDurMs ->
                            liveDoc =
                              VideoTimelineUtils.updateClipTransition(
                                doc = liveDoc,
                                outgoingClipId = outClip.id,
                                transition = outClip.transitionAfter.copy(durationMs = nextDurMs),
                              )
                          },
                          onDurationEndDrag = {
                            sliderDragSnapshot?.let { prev ->
                              history = history.pushPreviousSnapshot(prev, liveDoc)
                              sliderDragSnapshot = null
                            }
                          },
                        )
                      }
                    }

                    is VideoEditorSelection.Audio -> {
                      selectedAudio?.let { audio ->
                        VideoAudioVolumeTray(
                          audio = audio,
                          onVolumeStartDrag = {
                            if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                          },
                          onVolumeChange = { vol ->
                            liveDoc =
                              VideoTimelineUtils.updateAudioClip(liveDoc, audio.id) { clip ->
                                clip.copy(
                                  volume =
                                    vol.coerceIn(
                                      VideoTimelineUtils.MIN_VOLUME,
                                      VideoTimelineUtils.MAX_VOLUME,
                                    ),
                                  isMuted = vol <= 0.005f,
                                )
                              }
                          },
                          onVolumeEndDrag = {
                            sliderDragSnapshot?.let { prev ->
                              history = history.pushPreviousSnapshot(prev, liveDoc)
                              sliderDragSnapshot = null
                            }
                          },
                          onToggleFadeIn = {
                            commitDoc(
                              VideoTimelineUtils.updateAudioClip(liveDoc, audio.id) { clip ->
                                clip.copy(fadeInEnabled = !clip.fadeInEnabled)
                              },
                            )
                          },
                          onToggleFadeOut = {
                            commitDoc(
                              VideoTimelineUtils.updateAudioClip(liveDoc, audio.id) { clip ->
                                clip.copy(fadeOutEnabled = !clip.fadeOutEnabled)
                              },
                            )
                          },
                        )
                      }
                    }

                    is VideoEditorSelection.Caption -> {
                      selectedCaption?.let { cap ->
                        VideoCaptionStyleTray(
                          caption = cap,
                          onToggleBackground = {
                            commitDoc(
                              VideoTimelineUtils.updateCaption(liveDoc, cap.id) {
                                it.copy(hasBackground = !it.hasBackground)
                              },
                            )
                          },
                          onSelectColor = { argb ->
                            commitDoc(
                              VideoTimelineUtils.updateCaption(liveDoc, cap.id) {
                                it.copy(colorArgb = argb)
                              },
                            )
                          },
                          onFontScaleStart = {
                            if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                          },
                          onFontScaleChange = { scale ->
                            liveDoc =
                              VideoTimelineUtils.updateCaption(liveDoc, cap.id) {
                                it.copy(
                                  fontScale =
                                    scale.coerceIn(
                                      VideoCaptionLayoutSpec.MIN_FONT_SCALE,
                                      VideoCaptionLayoutSpec.MAX_FONT_SCALE_MULT,
                                    ),
                                )
                              }
                          },
                          onFontScaleEnd = {
                            sliderDragSnapshot?.let { prev ->
                              history = history.pushPreviousSnapshot(prev, liveDoc)
                              sliderDragSnapshot = null
                            }
                          },
                          onRotationStart = {
                            if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                          },
                          onRotationChange = { deg ->
                            liveDoc =
                              VideoTimelineUtils.updateCaption(liveDoc, cap.id) {
                                it.copy(
                                  rotationDegrees = VideoCaptionLayoutSpec.normalizeRotationDegrees(deg),
                                )
                              }
                          },
                          onRotationEnd = {
                            sliderDragSnapshot?.let { prev ->
                              history = history.pushPreviousSnapshot(prev, liveDoc)
                              sliderDragSnapshot = null
                            }
                          },
                          onSelectRotationPreset = { presetDeg ->
                            commitDoc(
                              VideoTimelineUtils.updateCaption(liveDoc, cap.id) {
                                it.copy(
                                  rotationDegrees = VideoCaptionLayoutSpec.normalizeRotationDegrees(presetDeg),
                                )
                              },
                            )
                          },
                          onSelectAlignment = { nextAlign ->
                            commitDoc(
                              VideoTimelineUtils.updateCaption(liveDoc, cap.id) {
                                it.copy(alignment = nextAlign)
                              },
                            )
                          },
                          onResetTransform = {
                            commitDoc(
                              VideoTimelineUtils.updateCaption(liveDoc, cap.id) {
                                it.copy(
                                  fontScale = 1.0f,
                                  rotationDegrees = 0f,
                                  alignment = VideoCaptionAlignment.CENTER,
                                )
                              },
                            )
                          },
                        )
                      }
                    }
                  }
                }
              }
            }

            // Contextual Bottom Dock Bar (slides/switches seamlessly based on tapped block!)
            AnimatedContent(
              targetState = selection,
              transitionSpec = {
                (fadeIn(tween(160)) + slideInVertically(tween(180)) { it / 4 }) togetherWith
                  (fadeOut(tween(120)) + slideOutVertically(tween(140)) { it / 4 })
              },
              label = "VideoEditorContextualBottomBar",
            ) { activeSel ->
              when (activeSel) {
                VideoEditorSelection.None -> {
                  VideoEditorRootBottomBar(
                    activeTrayTab = activeRootTray,
                    onSelectTab = { tab ->
                      when (tab) {
                        VideoEditorRootTab.ASSETS -> {
                          activeRootTray = null
                          showAssetsSheet = true
                        }
                        VideoEditorRootTab.TEXT -> {
                          activeRootTray = null
                          captionDialogTarget = VideoCaptionDialogState.NewCaption
                        }
                        VideoEditorRootTab.ADJUST,
                        VideoEditorRootTab.ASPECT_RATIO -> {
                          activeRootTray = if (activeRootTray == tab) null else tab
                        }
                      }
                    },
                    onCloseTray = { activeRootTray = null },
                  )
                }

                is VideoEditorSelection.Clip -> {
                  val canDelete = liveDoc.clips.size > 1
                  val canSplit =
                    VideoTimelineUtils.canSplitClipAtPlayhead(liveDoc, playheadMs, activeSel.clipId)
                  val clipIdx = liveDoc.clips.indexOfFirst { it.id == activeSel.clipId }
                  val transitionTargetClip =
                    when {
                      liveDoc.clips.size <= 1 || clipIdx < 0 -> null
                      clipIdx < liveDoc.clips.lastIndex -> liveDoc.clips[clipIdx]
                      else -> liveDoc.clips[clipIdx - 1]
                    }
                  VideoClipContextualBottomBar(
                    activeTool = activeClipTool,
                    canDeleteClip = canDelete,
                    canSplitAtPlayhead = canSplit,
                    canConfigureTransition = transitionTargetClip != null,
                    hasActiveTransition = transitionTargetClip?.transitionAfter?.isActive == true,
                    onSelectTool = { tool ->
                      when (tool) {
                        VideoClipContextTool.REPLACE -> {
                          pendingReplaceClipId = activeSel.clipId
                          pickVideoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                          )
                        }
                        VideoClipContextTool.DELETE -> {
                          val del = VideoTimelineUtils.deleteClip(liveDoc, activeSel.clipId)
                          if (del != null) {
                            commitDoc(del.first)
                            selectBlock(VideoEditorSelection.Clip(del.second))
                          }
                        }
                        VideoClipContextTool.SPLIT -> {
                          val splitRes =
                            VideoTimelineUtils.splitClipAtPlayhead(
                              liveDoc,
                              playheadMs,
                              allocateId(),
                            )
                          if (splitRes != null) {
                            commitDoc(splitRes.first)
                            selectBlock(VideoEditorSelection.Clip(splitRes.second))
                          } else {
                            coroutineScope.launch {
                              snackbarHostState.showSnackbar(
                                context.getString(R.string.video_editor_split_too_short_hint),
                              )
                            }
                          }
                        }
                        VideoClipContextTool.TRANSITION -> {
                          if (transitionTargetClip == null) {
                            coroutineScope.launch {
                              snackbarHostState.showSnackbar(
                                context.getString(R.string.video_editor_transition_single_clip_hint),
                              )
                            }
                          } else {
                            if (isPlaying) {
                              isPlaying = false
                              activePlayer?.pause()
                            }
                            VideoTimelineUtils.findRangeForClip(liveDoc.clips, transitionTargetClip.id)?.let { r ->
                              seekToTimelineMs(r.endMs)
                            }
                            selectBlock(VideoEditorSelection.Transition(transitionTargetClip.id))
                          }
                        }
                        VideoClipContextTool.COPY -> {
                          val dup =
                            VideoTimelineUtils.duplicateClip(liveDoc, activeSel.clipId, allocateId())
                          if (dup != null) {
                            commitDoc(dup.first)
                            selectBlock(VideoEditorSelection.Clip(dup.second))
                          }
                        }
                        VideoClipContextTool.SPEED,
                        VideoClipContextTool.VOLUME,
                        VideoClipContextTool.CROP,
                        VideoClipContextTool.ADJUST -> {
                          activeClipTool = if (activeClipTool == tool) null else tool
                        }
                      }
                    },
                    onDone = {
                      selectBlock(VideoEditorSelection.None)
                    },
                  )
                }

                is VideoEditorSelection.Transition -> {
                  val outClip = selectedTransitionOutgoingClip
                  if (outClip != null && selectedTransitionOutgoingIndex >= 0) {
                    VideoTransitionContextualBottomBar(
                      outgoingClipIndex = selectedTransitionOutgoingIndex,
                      currentTransition = outClip.transitionAfter,
                      onApplyToAll = {
                        commitDoc(
                          VideoTimelineUtils.applyTransitionToAllJunctions(
                            liveDoc,
                            outClip.transitionAfter,
                          ),
                        )
                      },
                      onResetNone = {
                        commitDoc(
                          VideoTimelineUtils.updateClipTransition(
                            doc = liveDoc,
                            outgoingClipId = outClip.id,
                            transition = VideoClipTransition.NONE,
                          ),
                        )
                      },
                      onDone = {
                        selectBlock(VideoEditorSelection.None)
                      },
                    )
                  } else {
                    VideoEditorRootBottomBar(
                      activeTrayTab = activeRootTray,
                      onSelectTab = {},
                    )
                  }
                }

                is VideoEditorSelection.Audio -> {
                  val audio =
                    liveDoc.audioClips.firstOrNull { it.id == activeSel.audioId }
                  if (audio != null) {
                    VideoAudioContextualBottomBar(
                      audio = audio,
                      showVolumeTray = showAudioVolumeTray,
                      onSelectTool = { tool ->
                        when (tool) {
                          VideoAudioContextTool.VOLUME -> {
                            showAudioVolumeTray = !showAudioVolumeTray
                          }
                          VideoAudioContextTool.MUTE -> {
                            commitDoc(
                              VideoTimelineUtils.updateAudioClip(liveDoc, audio.id) { clip ->
                                clip.copy(isMuted = !clip.isMuted)
                              },
                            )
                          }
                          VideoAudioContextTool.REPLACE -> {
                            pendingReplaceAudioId = audio.id
                            pickAudioLauncher.launch("audio/*")
                          }
                          VideoAudioContextTool.DELETE -> {
                            val nextDoc = VideoTimelineUtils.deleteAudioClip(liveDoc, audio.id)
                            selectBlock(VideoEditorSelection.None)
                            commitDoc(nextDoc)
                          }
                        }
                      },
                      onDone = {
                        selectBlock(VideoEditorSelection.None)
                      },
                    )
                  } else {
                    VideoEditorRootBottomBar(
                      activeTrayTab = activeRootTray,
                      onSelectTab = {},
                    )
                  }
                }

                is VideoEditorSelection.Caption -> {
                  val cap = liveDoc.captions.firstOrNull { it.id == activeSel.captionId }
                  if (cap != null) {
                    VideoCaptionContextualBottomBar(
                      showStyleTray = showCaptionStyleTray,
                      onSelectTool = { tool ->
                        when (tool) {
                          VideoCaptionContextTool.EDIT -> {
                            captionDialogTarget = VideoCaptionDialogState.EditExisting(cap)
                          }
                          VideoCaptionContextTool.STYLE -> {
                            showCaptionStyleTray = !showCaptionStyleTray
                          }
                          VideoCaptionContextTool.DELETE -> {
                            val nextDoc = VideoTimelineUtils.deleteCaption(liveDoc, cap.id)
                            selectBlock(VideoEditorSelection.None)
                            commitDoc(nextDoc)
                          }
                        }
                      },
                      onDone = {
                        selectBlock(VideoEditorSelection.None)
                      },
                    )
                  } else {
                    VideoEditorRootBottomBar(
                      activeTrayTab = activeRootTray,
                      onSelectTab = {},
                    )
                  }
                }
              }
            }
          }
        }
      }
    }
  }

  if (showAssetsSheet) {
    VideoAssetsSheet(
      onDismiss = { showAssetsSheet = false },
      onAddVideoClick = {
        showAssetsSheet = false
        pendingReplaceClipId = null
        pickMultipleVideosLauncher.launch(
          PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
        )
      },
      onAddAudioClick = {
        showAssetsSheet = false
        pendingReplaceAudioId = null
        pickAudioLauncher.launch("audio/*")
      },
    )
  }

  val dialogState = captionDialogTarget
  if (dialogState != null) {
    val existing = (dialogState as? VideoCaptionDialogState.EditExisting)?.caption
    TextAnnotationDialog(
      initialText = existing?.text ?: "",
      initialColorArgb = existing?.colorArgb ?: ImageEditorPalette.INK_COLORS.first(),
      initialHasBackground = existing?.hasBackground ?: true,
      isEditing = existing != null,
      onConfirm = { text, colorArgb, hasBg ->
        captionDialogTarget = null
        if (existing != null) {
          commitDoc(
            VideoTimelineUtils.updateCaption(liveDoc, existing.id) { cap ->
              cap.copy(text = text, colorArgb = colorArgb, hasBackground = hasBg)
            },
          )
          selectBlock(VideoEditorSelection.Caption(existing.id))
        } else {
          val newId = allocateId()
          val updated =
            VideoTimelineUtils.addCaption(
              doc = liveDoc,
              newCaptionId = newId,
              text = text,
              playheadMs = playheadMs,
              colorArgb = colorArgb,
              hasBackground = hasBg,
            )
          commitDoc(updated)
          selectBlock(VideoEditorSelection.Caption(newId))
        }
      },
      onDismiss = { captionDialogTarget = null },
    )
  }

  if (showSaveSheet) {
    VideoSaveOptionsSheet(
      onDismiss = { showSaveSheet = false },
      onSaveAsCopy = { executeExportAndSave(overwrite = false) },
      onSaveOverwrite = { executeExportAndSave(overwrite = true) },
    )
  }

  if (isExporting) {
    VideoExportProgressDialog(
      progressPercent = exportProgress,
      onCancelExport = {
        activeExportJob?.cancel()
        activeExportJob = null
        isExporting = false
      },
    )
  }

  if (showDiscardDialog) {
    DiscardEditorChangesDialog(
      onConfirmDiscard = {
        showDiscardDialog = false
        onClose()
      },
      onContinueEditing = { showDiscardDialog = false },
    )
  }
}

@OptIn(UnstableApi::class)
private class StageTextureController(
  val container: AspectRatioFrameLayout,
  val textureView: TextureView,
) : TextureView.SurfaceTextureListener {

  private var boundPlayer: Player? = null
  private var compSurface: Surface? = null
  private var appliedCompPlayer: CompositionPlayer? = null
  private var appliedCompSurface: Surface? = null
  private var surfaceW: Int = 0
  private var surfaceH: Int = 0

  init {
    textureView.surfaceTextureListener = this
  }

  fun bindPlayer(player: Player?) {
    if (boundPlayer === player) {
      if (player is CompositionPlayer) {
        applyCompositionSurface(player)
      }
      return
    }
    unbindCurrentPlayer()
    boundPlayer = player
    when (player) {
      is ExoPlayer -> {
        player.setVideoTextureView(textureView)
      }
      is CompositionPlayer -> {
        applyCompositionSurface(player)
      }
    }
  }

  fun updateAspectRatio(ratio: Float) {
    if (ratio > 0.05f) {
      container.setAspectRatio(ratio)
    }
  }

  private fun applyCompositionSurface(player: CompositionPlayer) {
    val st = textureView.surfaceTexture ?: return
    val w = surfaceW.takeIf { it > 0 } ?: textureView.width
    val h = surfaceH.takeIf { it > 0 } ?: textureView.height
    if (w <= 0 || h <= 0) return
    val surf =
      compSurface?.takeIf { it.isValid }
        ?: run {
          compSurface?.release()
          Surface(st).also { compSurface = it }
        }
    if (surf.isValid) {
      player.setVideoSurface(surf, androidx.media3.common.util.Size(w, h))
      appliedCompPlayer = player
      appliedCompSurface = surf
    }
  }

  private fun unbindCurrentPlayer() {
    val prev = boundPlayer ?: return
    boundPlayer = null
    when (prev) {
      is ExoPlayer -> runCatching { prev.clearVideoTextureView(textureView) }
      is CompositionPlayer -> {
        val surf = appliedCompSurface
        if (appliedCompPlayer === prev && surf != null) {
          runCatching { prev.clearVideoSurface(surf) }
        }
        appliedCompPlayer = null
        appliedCompSurface = null
      }
    }
  }

  override fun onSurfaceTextureAvailable(surface: SurfaceTexture, width: Int, height: Int) {
    surfaceW = width
    surfaceH = height
    (boundPlayer as? CompositionPlayer)?.let { applyCompositionSurface(it) }
  }

  override fun onSurfaceTextureSizeChanged(surface: SurfaceTexture, width: Int, height: Int) {
    surfaceW = width
    surfaceH = height
    (boundPlayer as? CompositionPlayer)?.let { applyCompositionSurface(it) }
  }

  override fun onSurfaceTextureDestroyed(surface: SurfaceTexture): Boolean {
    val prevComp = appliedCompPlayer
    val surf = appliedCompSurface
    if (prevComp != null && surf != null) {
      runCatching { prevComp.clearVideoSurface(surf) }
    }
    appliedCompPlayer = null
    appliedCompSurface = null
    compSurface?.release()
    compSurface = null
    surfaceW = 0
    surfaceH = 0
    return true
  }

  override fun onSurfaceTextureUpdated(surface: SurfaceTexture) = Unit

  fun release() {
    unbindCurrentPlayer()
    compSurface?.release()
    compSurface = null
  }
}

private enum class CaptionTouchHandle {
  NONE,
  BODY,
  CORNER_TL,
  CORNER_TR,
  CORNER_BL,
  CORNER_BR,
  ROTATE_KNOB,
}

private enum class CaptionDragMode {
  NONE,
  MOVE,
  SCALE_CORNER,
  ROTATE,
  PINCH,
}

private fun wrapDeltaDegrees(rawDeg: Float): Float {
  var d = rawDeg % 360f
  if (d > 180f) d -= 360f
  if (d < -180f) d += 360f
  return d
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoStageViewport(
  doc: VideoEditorDocumentState,
  activeClip: VideoClipSegment?,
  playheadMs: Long,
  player: Player?,
  hasRenderedFirstFrame: Boolean,
  playerVideoRatio: Float,
  posterBitmap: Bitmap?,
  preferCompositionSurface: Boolean,
  isRobolectric: Boolean,
  showCropOverlay: Boolean,
  selectedCaptionId: Long?,
  onTogglePlay: () -> Unit,
  onCropDragStart: () -> Unit,
  onCropRectUpdate: (NormalizedRect) -> Unit,
  onCropDragEnd: () -> Unit,
  onSelectCaption: (Long) -> Unit,
  onDoubleTapCaption: (VideoCaptionOverlay) -> Unit,
  onQuickDeleteCaption: (Long) -> Unit,
  onCaptionTransformStart: (Long) -> Unit,
  onCaptionTransformUpdate: (Long, NormalizedPoint, Float, Float) -> Unit,
  onCaptionTransformEnd: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current

  val displayClip =
    VideoTimelineUtils.findRangeAtTime(doc.clips, playheadMs)?.clip ?: activeClip
  val ratioClip =
    if (doc.clips.size > 1 && doc.aspectRatio.ratio == null) {
      doc.clips.firstOrNull() ?: displayClip
    } else {
      displayClip
    }
  val clipW = ratioClip?.sourceWidthPx?.coerceAtLeast(1) ?: 16
  val clipH = ratioClip?.sourceHeightPx?.coerceAtLeast(1) ?: 9
  val swapped = ((ratioClip?.rotationQuarterTurns ?: 0) % 2) != 0
  val naturalRatio = if (swapped) clipH.toFloat() / clipW.toFloat() else clipW.toFloat() / clipH.toFloat()
  val effectiveNaturalRatio =
    if (!showCropOverlay && ratioClip != null && !ratioClip.cropRect.isFull) {
      val cropW = ratioClip.cropRect.width.coerceAtLeast(0.04f)
      val cropH = ratioClip.cropRect.height.coerceAtLeast(0.04f)
      naturalRatio * (cropW / cropH)
    } else {
      naturalRatio
    }
  val targetRatio = doc.aspectRatio.ratio ?: effectiveNaturalRatio

  BoxWithConstraints(
    modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp),
    contentAlignment = Alignment.Center,
  ) {
    val maxW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
    val maxH = constraints.maxHeight.toFloat().coerceAtLeast(1f)
    val containerRatio = maxW / maxH
    val stageWidthPx: Float
    val stageHeightPx: Float
    if (targetRatio >= containerRatio) {
      stageWidthPx = maxW
      stageHeightPx = (maxW / targetRatio).coerceAtMost(maxH)
    } else {
      stageHeightPx = maxH
      stageWidthPx = (maxH * targetRatio).coerceAtMost(maxW)
    }

    val stageWidthDp = with(density) { stageWidthPx.toDp() }
    val stageHeightDp = with(density) { stageHeightPx.toDp() }

    Box(
      modifier =
        Modifier.size(width = stageWidthDp, height = stageHeightDp)
          .clip(RoundedCornerShape(6.dp))
          .background(Color(0xFF101216))
          .pointerInput(Unit) {
            detectTapGestures(onTap = { onTogglePlay() })
          }
          .testTag("video_editor_stage"),
    ) {
      if (!isRobolectric && doc.clips.isNotEmpty()) {
        val isComposition = (player is CompositionPlayer) || (player == null && preferCompositionSurface)
        val fallbackVisualMod =
          if (!isComposition && displayClip != null) {
            Modifier.graphicsLayer {
              rotationZ = (displayClip.rotationQuarterTurns % 4) * 90f
              scaleX = if (displayClip.flipHorizontal) -1f else 1f
              scaleY = if (displayClip.flipVertical) -1f else 1f
            }
          } else {
            Modifier
          }
        AndroidView(
          factory = { ctx ->
            val container =
              AspectRatioFrameLayout(ctx).apply {
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                keepScreenOn = true
                setAspectRatio(targetRatio)
              }
            val textureView =
              TextureView(ctx).apply {
                layoutParams =
                  FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    Gravity.CENTER,
                  )
              }
            container.addView(textureView)
            val controller = StageTextureController(container, textureView)
            container.tag = controller
            controller.bindPlayer(player)
            container
          },
          update = { container ->
            val controller = container.tag as? StageTextureController ?: return@AndroidView
            controller.updateAspectRatio(if (playerVideoRatio > 0.05f) playerVideoRatio else targetRatio)
            controller.bindPlayer(player)
          },
          onRelease = { container ->
            (container.tag as? StageTextureController)?.release()
            container.tag = null
          },
          modifier = Modifier.fillMaxSize().then(fallbackVisualMod),
        )

        if ((player == null || !hasRenderedFirstFrame) && posterBitmap != null && !posterBitmap.isRecycled) {
          Image(
            bitmap = posterBitmap.asImageBitmap(),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize(),
          )
        }
      } else {
        Box(
          modifier = Modifier.fillMaxSize(),
          contentAlignment = Alignment.Center,
        ) {
          Text(
            text = displayClip?.displayName.orEmpty(),
            color = Color.White.copy(alpha = 0.72f),
            style = MaterialTheme.typography.bodySmall,
          )
        }
      }

      // Spatial Crop Overlay when CROP tool is active
      if (showCropOverlay && activeClip != null) {
        VideoCropOverlay(
          cropRect = activeClip.cropRect,
          stageWidthPx = stageWidthPx,
          stageHeightPx = stageHeightPx,
          primaryColor = colors.primary,
          onDragStart = onCropDragStart,
          onCropUpdate = onCropRectUpdate,
          onDragEnd = onCropDragEnd,
        )
      }

      // Timed draggable, scalable, rotatable captions visible at current playheadMs
      val visibleCaptions =
        remember(doc.captions, playheadMs) {
          doc.captions.filter { it.isVisibleAt(playheadMs) }
        }
      val currentStageW by rememberUpdatedState(stageWidthPx.coerceAtLeast(1f))
      val currentStageH by rememberUpdatedState(stageHeightPx.coerceAtLeast(1f))
      val currentShowCrop by rememberUpdatedState(showCropOverlay)
      visibleCaptions.forEach { caption ->
        key(caption.id) {
          val isSelected = caption.id == selectedCaptionId && !showCropOverlay
          val currentCap by rememberUpdatedState(caption)
          val currentIsSelected by rememberUpdatedState(isSelected)
          val currentSelectCaption by rememberUpdatedState(onSelectCaption)
          val currentDoubleTapCaption by rememberUpdatedState(onDoubleTapCaption)
          val currentTransformStart by rememberUpdatedState(onCaptionTransformStart)
          val currentTransformUpdate by rememberUpdatedState(onCaptionTransformUpdate)
          val currentTransformEnd by rememberUpdatedState(onCaptionTransformEnd)

          val textSizePx =
            VideoCaptionLayoutSpec.resolveTextSizePx(
              stageWidthPx = stageWidthPx,
              stageHeightPx = stageHeightPx,
              fontScale = caption.fontScale,
            )
          val spScaleFactor = (density.density * density.fontScale).coerceAtLeast(0.5f)
          val textSizeSp = (textSizePx / spScaleFactor).sp
          val lineHeightSp =
            ((textSizePx * VideoCaptionLayoutSpec.LINE_HEIGHT_MULTIPLIER) / spScaleFactor).sp
          val padXDp = with(density) { (textSizePx * VideoCaptionLayoutSpec.PAD_X_RATIO).toDp() }
          val padYDp = with(density) { (textSizePx * VideoCaptionLayoutSpec.PAD_Y_RATIO).toDp() }
          val cornerRadiusDp =
            with(density) { (textSizePx * VideoCaptionLayoutSpec.CORNER_RADIUS_RATIO).toDp() }
          val maxTextWidthDp =
            with(density) {
              VideoCaptionLayoutSpec.resolveMaxTextWidthPx(stageWidthPx, textSizePx).toDp()
            }
          val posX = (caption.center.x * stageWidthPx).roundToInt()
          val posY = (caption.center.y * stageHeightPx).roundToInt()

          var bubbleSizePx by remember { mutableStateOf(IntSize.Zero) }
          var activeDragMode by remember { mutableStateOf(CaptionDragMode.NONE) }
          var lastTapUptimeMs by remember { mutableLongStateOf(0L) }
          val coordsHolder = remember { arrayOfNulls<LayoutCoordinates>(1) }

          val handleMarginHorizDp = if (isSelected) 22.dp else 0.dp
          val handleMarginVertDp = if (isSelected) 40.dp else 0.dp
          val handleMarginHorizPx = with(density) { handleMarginHorizDp.toPx() }
          val handleMarginVertPx = with(density) { handleMarginVertDp.toPx() }
          val rotStemGapDp = 24.dp
          val rotStemGapPx = with(density) { rotStemGapDp.toPx() }
          val cornerHitRadiusPx = with(density) { 22.dp.toPx() }
          val rotHitRadiusPx = with(density) { 24.dp.toPx() }
          val bodySlopPx = with(density) { 8.dp.toPx() }
          val minUnselectedHalfHitPx = with(density) { 24.dp.toPx() }

          val angleRadVal = caption.rotationDegrees * (PI.toFloat() / 180f)
          val absCosA = abs(cos(angleRadVal))
          val absSinA = abs(sin(angleRadVal))
          val measuredW = bubbleSizePx.width.toFloat()
          val measuredH = bubbleSizePx.height.toFloat()
          val extraRotHalfW =
            if (isSelected && measuredW > 0f && measuredH > 0f) {
              val rotHalfW = (measuredW * absCosA + measuredH * absSinA) / 2f
              ((rotHalfW - measuredW / 2f).coerceAtLeast(0f))
            } else {
              0f
            }
          val extraRotHalfH =
            if (isSelected && measuredW > 0f && measuredH > 0f) {
              val rotHalfH = (measuredW * absSinA + measuredH * absCosA) / 2f
              ((rotHalfH - measuredH / 2f).coerceAtLeast(0f))
            } else {
              0f
            }
          val totalPadHorizDp =
            handleMarginHorizDp + with(density) { extraRotHalfW.toDp() }
          val totalPadVertDp =
            handleMarginVertDp + with(density) { extraRotHalfH.toDp() }

          Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
              Box(
                modifier =
                  Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .onGloballyPositioned { coordsHolder[0] = it }
                    .pointerInput(caption.id) {
                      fun toRoot(local: Offset): Offset {
                        val c = coordsHolder[0]?.takeIf { it.isAttached }
                        return c?.localToRoot(local) ?: local
                      }
                      awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentShowCrop) return@awaitEachGesture

                        val capSnapshot = currentCap
                        val selectedNow = currentIsSelected
                        val cx = size.width / 2f
                        val cy = size.height / 2f
                        val hw =
                          (if (bubbleSizePx.width > 0) {
                            bubbleSizePx.width.toFloat()
                          } else {
                            (size.width - if (selectedNow) 2f * handleMarginHorizPx else 0f).coerceAtLeast(1f)
                          }) / 2f
                        val hh =
                          (if (bubbleSizePx.height > 0) {
                            bubbleSizePx.height.toFloat()
                          } else {
                            (size.height - if (selectedNow) 2f * handleMarginVertPx else 0f).coerceAtLeast(1f)
                          }) / 2f

                        val rad = capSnapshot.rotationDegrees * (PI.toFloat() / 180f)
                        val cosA = cos(rad)
                        val sinA = sin(rad)
                        val dx = down.position.x - cx
                        val dy = down.position.y - cy
                        val localX = dx * cosA + dy * sinA
                        val localY = -dx * sinA + dy * cosA
                        val distFromCenter = hypot(localX, localY)

                        val hit =
                          if (selectedNow) {
                            val rotDist = hypot(localX, localY - (hh + rotStemGapPx))
                            val cornerCandidates =
                              listOf(
                                CaptionTouchHandle.CORNER_TL to hypot(localX + hw, localY + hh),
                                CaptionTouchHandle.CORNER_TR to hypot(localX - hw, localY + hh),
                                CaptionTouchHandle.CORNER_BL to hypot(localX + hw, localY - hh),
                                CaptionTouchHandle.CORNER_BR to hypot(localX - hw, localY - hh),
                              )
                            val nearestCorner = cornerCandidates.minBy { it.second }
                            when {
                              rotDist <= rotHitRadiusPx -> CaptionTouchHandle.ROTATE_KNOB
                              nearestCorner.second <= cornerHitRadiusPx &&
                                nearestCorner.second <= distFromCenter * 1.25f -> nearestCorner.first
                              abs(localX) <= hw + bodySlopPx &&
                                abs(localY) <= hh + bodySlopPx -> CaptionTouchHandle.BODY
                              else -> CaptionTouchHandle.NONE
                            }
                          } else {
                            val hitHalfW = max(hw + bodySlopPx, minUnselectedHalfHitPx)
                            val hitHalfH = max(hh + bodySlopPx, minUnselectedHalfHitPx)
                            if (abs(localX) <= hitHalfW && abs(localY) <= hitHalfH) {
                              CaptionTouchHandle.BODY
                            } else {
                              CaptionTouchHandle.NONE
                            }
                          }

                        if (hit == CaptionTouchHandle.NONE) return@awaitEachGesture

                        val touchSlop = viewConfiguration.touchSlop
                        val downRoot = toRoot(down.position)
                        val boxCenterRoot = toRoot(Offset(cx, cy))
                        val startVec = downRoot - boxCenterRoot
                        val startRadius = startVec.getDistance().coerceAtLeast(16f)
                        val startAngleRad = atan2(startVec.y, startVec.x)

                        var mode = CaptionDragMode.NONE
                        var liftedCleanly = false
                        var startCenter = capSnapshot.center
                        var startScale = capSnapshot.fontScale
                        var startRot = capSnapshot.rotationDegrees

                        var liveCenter = startCenter
                        var liveScale = startScale
                        var liveRot = startRot

                        var prevPinchPairIds: Pair<Long, Long>? = null
                        var prevPinchCentroid = Offset.Zero
                        var prevPinchSpan = 1f
                        var prevPinchAngleRad = 0f

                        try {
                          while (true) {
                            val event = awaitPointerEvent()
                            val pressed = event.changes.filter { it.pressed }
                            if (pressed.size >= 2) {
                              val p0 = pressed[0]
                              val p1 = pressed[1]
                              val r0 = toRoot(p0.position)
                              val r1 = toRoot(p1.position)
                              val centroid = (r0 + r1) * 0.5f
                              val span = (r1 - r0).getDistance().coerceAtLeast(12f)
                              val angleRad = atan2(r1.y - r0.y, r1.x - r0.x)
                              val pairIds = p0.id.value to p1.id.value
                              if (mode != CaptionDragMode.PINCH || prevPinchPairIds != pairIds) {
                                if (mode == CaptionDragMode.NONE) {
                                  currentTransformStart(currentCap.id)
                                  liveCenter = currentCap.center
                                  liveScale = currentCap.fontScale
                                  liveRot = currentCap.rotationDegrees
                                }
                                mode = CaptionDragMode.PINCH
                                activeDragMode = mode
                                prevPinchPairIds = pairIds
                                prevPinchCentroid = centroid
                                prevPinchSpan = span
                                prevPinchAngleRad = angleRad
                              } else {
                                val pan = centroid - prevPinchCentroid
                                val zoom = (span / prevPinchSpan).coerceIn(0.8f, 1.25f)
                                val dAngleDeg =
                                  wrapDeltaDegrees(
                                    Math.toDegrees((angleRad - prevPinchAngleRad).toDouble()).toFloat(),
                                  )
                                liveCenter =
                                  NormalizedPoint(
                                    (liveCenter.x + pan.x / currentStageW).coerceIn(0.08f, 0.92f),
                                    (liveCenter.y + pan.y / currentStageH).coerceIn(0.08f, 0.92f),
                                  )
                                liveScale =
                                  (liveScale * zoom).coerceIn(
                                    VideoCaptionLayoutSpec.MIN_FONT_SCALE,
                                    VideoCaptionLayoutSpec.MAX_FONT_SCALE_MULT,
                                  )
                                liveRot = VideoCaptionLayoutSpec.normalizeRotationDegrees(liveRot + dAngleDeg)
                                currentTransformUpdate(currentCap.id, liveCenter, liveScale, liveRot)
                                prevPinchCentroid = centroid
                                prevPinchSpan = span
                                prevPinchAngleRad = angleRad
                              }
                              pressed.forEach { it.consume() }
                              continue
                            } else if (mode == CaptionDragMode.PINCH) {
                              val rem = pressed.firstOrNull()
                              if (rem == null) {
                                liftedCleanly = false
                                break
                              }
                              rem.consume()
                              continue
                            }

                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.changedToUpIgnoreConsumed()) {
                              if (mode != CaptionDragMode.NONE) {
                                change.consume()
                              }
                              liftedCleanly = true
                              break
                            }
                            if (!change.pressed) break

                            val curRoot = toRoot(change.position)
                            val rootDeltaFromDown = curRoot - downRoot
                            if (mode == CaptionDragMode.NONE && rootDeltaFromDown.getDistance() > touchSlop) {
                              mode =
                                when (hit) {
                                  CaptionTouchHandle.BODY -> CaptionDragMode.MOVE
                                  CaptionTouchHandle.ROTATE_KNOB -> CaptionDragMode.ROTATE
                                  CaptionTouchHandle.CORNER_TL,
                                  CaptionTouchHandle.CORNER_TR,
                                  CaptionTouchHandle.CORNER_BL,
                                  CaptionTouchHandle.CORNER_BR -> CaptionDragMode.SCALE_CORNER
                                  CaptionTouchHandle.NONE -> CaptionDragMode.NONE
                                }
                              if (mode != CaptionDragMode.NONE) {
                                activeDragMode = mode
                                startCenter = currentCap.center
                                startScale = currentCap.fontScale
                                startRot = currentCap.rotationDegrees
                                currentTransformStart(currentCap.id)
                              }
                            }

                            if (mode != CaptionDragMode.NONE) {
                              change.consume()
                              when (mode) {
                                CaptionDragMode.MOVE -> {
                                  val nx =
                                    (startCenter.x + rootDeltaFromDown.x / currentStageW).coerceIn(0.08f, 0.92f)
                                  val ny =
                                    (startCenter.y + rootDeltaFromDown.y / currentStageH).coerceIn(0.08f, 0.92f)
                                  currentTransformUpdate(
                                    currentCap.id,
                                    NormalizedPoint(nx, ny),
                                    startScale,
                                    startRot,
                                  )
                                }
                                CaptionDragMode.SCALE_CORNER -> {
                                  val curVec = curRoot - boxCenterRoot
                                  val curRadius = curVec.getDistance().coerceAtLeast(8f)
                                  val nextScale =
                                    (startScale * (curRadius / startRadius)).coerceIn(
                                      VideoCaptionLayoutSpec.MIN_FONT_SCALE,
                                      VideoCaptionLayoutSpec.MAX_FONT_SCALE_MULT,
                                    )
                                  currentTransformUpdate(currentCap.id, startCenter, nextScale, startRot)
                                }
                                CaptionDragMode.ROTATE -> {
                                  val curVec = curRoot - boxCenterRoot
                                  if (curVec.getDistance() > 8f) {
                                    val curAngleRad = atan2(curVec.y, curVec.x)
                                    val deltaDeg =
                                      wrapDeltaDegrees(
                                        Math.toDegrees((curAngleRad - startAngleRad).toDouble()).toFloat(),
                                      )
                                    val nextRot =
                                      VideoCaptionLayoutSpec.snapRotationDegrees(startRot + deltaDeg)
                                    currentTransformUpdate(currentCap.id, startCenter, startScale, nextRot)
                                  }
                                }
                                CaptionDragMode.PINCH,
                                CaptionDragMode.NONE -> Unit
                              }
                            }
                          }
                        } finally {
                          activeDragMode = CaptionDragMode.NONE
                        }

                        if (mode != CaptionDragMode.NONE) {
                          currentTransformEnd()
                          lastTapUptimeMs = 0L
                        } else if (liftedCleanly) {
                          val now = android.os.SystemClock.uptimeMillis()
                          if (
                            lastTapUptimeMs != 0L &&
                              now - lastTapUptimeMs <= viewConfiguration.doubleTapTimeoutMillis
                          ) {
                            lastTapUptimeMs = 0L
                            currentDoubleTapCaption(currentCap)
                          } else {
                            lastTapUptimeMs = now
                            currentSelectCaption(currentCap.id)
                          }
                        }
                      }
                    }
                    .testTag("video_stage_caption_${caption.id}"),
                contentAlignment = Alignment.Center,
              ) {
                val shape = RoundedCornerShape(cornerRadiusDp)
                val bgColor =
                  if (caption.hasBackground) Color.Black.copy(alpha = 0.72f) else Color.Transparent
                val borderMod =
                  if (isSelected) Modifier.border(1.5.dp, colors.primary, shape) else Modifier

                Box(
                  modifier =
                    Modifier.padding(horizontal = totalPadHorizDp, vertical = totalPadVertDp)
                      .wrapContentSize(align = Alignment.Center, unbounded = true)
                      .graphicsLayer { rotationZ = caption.rotationDegrees },
                  contentAlignment = Alignment.Center,
                ) {
                  Box(
                    modifier =
                      Modifier.onSizeChanged { bubbleSizePx = it }
                        .clip(shape)
                        .background(bgColor)
                        .then(borderMod)
                        .padding(horizontal = padXDp, vertical = padYDp),
                    contentAlignment = Alignment.Center,
                  ) {
                    Text(
                      text = caption.text,
                      color = Color(caption.colorArgb),
                      fontSize = textSizeSp,
                      lineHeight = lineHeightSp,
                      fontWeight = FontWeight.Bold,
                      textAlign =
                        when (caption.alignment) {
                          VideoCaptionAlignment.START -> TextAlign.Start
                          VideoCaptionAlignment.CENTER -> TextAlign.Center
                          VideoCaptionAlignment.END -> TextAlign.End
                        },
                      modifier = Modifier.widthIn(max = maxTextWidthDp),
                      style =
                        MaterialTheme.typography.bodyLarge.copy(
                          shadow =
                            if (!caption.hasBackground) {
                              Shadow(Color.Black.copy(alpha = 0.75f), Offset(0f, 2f), 4f)
                            } else {
                              null
                            },
                        ),
                    )
                  }

                  // Interactive corner resize dots & bottom rotation knob aligned directly to rotated caption frame
                  if (isSelected) {
                    val dotRadiusDp = 6.dp
                    listOf(
                      Alignment.TopStart to Pair(-dotRadiusDp, -dotRadiusDp),
                      Alignment.TopEnd to Pair(dotRadiusDp, -dotRadiusDp),
                      Alignment.BottomStart to Pair(-dotRadiusDp, dotRadiusDp),
                      Alignment.BottomEnd to Pair(dotRadiusDp, dotRadiusDp),
                    ).forEach { (corner, cornerOffset) ->
                      Box(
                        modifier =
                          Modifier.align(corner)
                            .offset(x = cornerOffset.first, y = cornerOffset.second)
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .border(2.dp, colors.primary, CircleShape),
                      )
                    }

                    // Stem + circular rotation handle below selected frame
                    Column(
                      horizontalAlignment = Alignment.CenterHorizontally,
                      modifier =
                        Modifier.align(Alignment.BottomCenter)
                          .offset(y = 36.dp)
                          .testTag("video_stage_caption_rotate_handle_${caption.id}"),
                    ) {
                      Box(
                        modifier =
                          Modifier.width(1.5.dp)
                            .height(12.dp)
                            .background(colors.primary),
                      )
                      Surface(
                        shape = CircleShape,
                        color = Color.White,
                        border = androidx.compose.foundation.BorderStroke(2.dp, colors.primary),
                        shadowElevation = 3.dp,
                        modifier = Modifier.size(24.dp),
                      ) {
                        Box(contentAlignment = Alignment.Center) {
                          Icon(
                            imageVector = Icons.AutoMirrored.Rounded.RotateRight,
                            contentDescription = stringResource(R.string.video_editor_caption_rotate_cd),
                            tint = colors.primary,
                            modifier = Modifier.size(14.dp),
                          )
                        }
                      }
                    }
                  }
                }
              }

              if (isSelected) {
                if (activeDragMode == CaptionDragMode.ROTATE ||
                  activeDragMode == CaptionDragMode.SCALE_CORNER ||
                  activeDragMode == CaptionDragMode.PINCH
                ) {
                  val hudText =
                    when (activeDragMode) {
                      CaptionDragMode.ROTATE -> {
                        val d = VideoCaptionLayoutSpec.normalizeRotationDegrees(caption.rotationDegrees).roundToInt()
                        if (d > 0) "+${d}°" else "${d}°"
                      }
                      else -> "${(caption.fontScale * 100f).roundToInt()}%"
                    }
                  Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = colors.primaryContainer,
                    shadowElevation = 4.dp,
                    modifier = Modifier.testTag("video_stage_caption_transform_badge"),
                  ) {
                    Text(
                      text = hudText,
                      style = MaterialTheme.typography.labelMedium,
                      fontWeight = FontWeight.Bold,
                      color = colors.onPrimaryContainer,
                      modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                  }
                } else {
                  Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surface.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.testTag("video_stage_caption_quick_pill"),
                  ) {
                    Row(
                      verticalAlignment = Alignment.CenterVertically,
                      modifier = Modifier.padding(horizontal = 2.dp),
                    ) {
                      IconButton(
                        onClick = { onDoubleTapCaption(caption) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                      ) {
                        Icon(
                          imageVector = Icons.Rounded.Edit,
                          contentDescription = stringResource(R.string.video_editor_caption_edit),
                          tint = colors.onSurface,
                          modifier = Modifier.size(18.dp),
                        )
                      }
                      IconButton(
                        onClick = { onQuickDeleteCaption(caption.id) },
                        modifier = Modifier.minimumInteractiveComponentSize(),
                      ) {
                        Icon(
                          imageVector = Icons.Outlined.DeleteOutline,
                          contentDescription = stringResource(R.string.video_editor_tool_delete),
                          tint = colors.error,
                          modifier = Modifier.size(18.dp),
                        )
                      }
                    }
                  }
                }
              }
            },
          ) { measurables, constraints ->
            val loose = constraints.copy(minWidth = 0, minHeight = 0)
            val placeable = measurables[0].measure(loose)
            val pillPlaceable = measurables.getOrNull(1)?.measure(loose)
            val capLeft = posX - placeable.width / 2
            val capTop = posY - placeable.height / 2
            val visualHalfH =
              if (bubbleSizePx.height > 0) {
                ((measuredW * absSinA + measuredH * absCosA) / 2f).roundToInt() +
                  with(density) { 12.dp.roundToPx() }
              } else {
                placeable.height / 2
              }
            layout(constraints.maxWidth, constraints.maxHeight) {
              placeable.placeRelative(x = capLeft, y = capTop)
              pillPlaceable?.let { pill ->
                val pillX =
                  (posX - pill.width / 2).coerceIn(0, (constraints.maxWidth - pill.width).coerceAtLeast(0))
                val gapPx = with(density) { 8.dp.roundToPx() }
                val aboveY = posY - visualHalfH - pill.height - gapPx
                val belowY =
                  (posY + visualHalfH + with(density) { 42.dp.roundToPx() })
                    .coerceAtMost((constraints.maxHeight - pill.height).coerceAtLeast(0))
                val pillY = if (aboveY >= 0) aboveY else belowY
                pill.placeRelative(x = pillX, y = pillY)
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun VideoCropOverlay(
  cropRect: NormalizedRect,
  stageWidthPx: Float,
  stageHeightPx: Float,
  primaryColor: Color,
  onDragStart: () -> Unit,
  onCropUpdate: (NormalizedRect) -> Unit,
  onDragEnd: () -> Unit,
) {
  val density = LocalDensity.current
  val touchRadiusPx = with(density) { 28.dp.toPx() }
  val currentRect by rememberUpdatedState(cropRect)
  val currentStageW by rememberUpdatedState(stageWidthPx.coerceAtLeast(1f))
  val currentStageH by rememberUpdatedState(stageHeightPx.coerceAtLeast(1f))
  val currentStart by rememberUpdatedState(onDragStart)
  val currentUpdate by rememberUpdatedState(onCropUpdate)
  val currentEnd by rememberUpdatedState(onDragEnd)

  var dragRect by remember { mutableStateOf(cropRect) }

  Canvas(
    modifier =
      Modifier.fillMaxSize()
        .pointerInput(Unit) {
          val touchSlop = viewConfiguration.touchSlop
          awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val r = currentRect
            dragRect = r
            val left = r.left * currentStageW
            val top = r.top * currentStageH
            val right = r.right * currentStageW
            val bottom = r.bottom * currentStageH
            val hitHandle =
              when {
                hypot(down.position.x - left, down.position.y - top) <= touchRadiusPx ->
                  CropDragHandle.TOP_LEFT
                hypot(down.position.x - right, down.position.y - top) <= touchRadiusPx ->
                  CropDragHandle.TOP_RIGHT
                hypot(down.position.x - left, down.position.y - bottom) <= touchRadiusPx ->
                  CropDragHandle.BOTTOM_LEFT
                hypot(down.position.x - right, down.position.y - bottom) <= touchRadiusPx ->
                  CropDragHandle.BOTTOM_RIGHT
                down.position.x in left..right && down.position.y in top..bottom ->
                  CropDragHandle.MOVE
                else -> CropDragHandle.NONE
              }
            if (hitHandle == CropDragHandle.NONE) return@awaitEachGesture

            var dragStarted = false
            var accumDrag = Offset.Zero
            while (true) {
              val event = awaitPointerEvent()
              val change = event.changes.firstOrNull { it.id == down.id } ?: break
              if (change.changedToUpIgnoreConsumed()) {
                change.consume()
                break
              }
              val delta = change.positionChange()
              accumDrag += delta
              if (!dragStarted && accumDrag.getDistance() > touchSlop) {
                dragStarted = true
                currentStart()
                change.consume()
                val stageAspect = (currentStageW / currentStageH).coerceAtLeast(0.1f)
                dragRect =
                  CropGeometryUtils.resizeCropRect(
                    current = dragRect,
                    handle = hitHandle,
                    dx = accumDrag.x / currentStageW,
                    dy = accumDrag.y / currentStageH,
                    targetVisualAspect = null,
                    stageAspect = stageAspect,
                  )
                currentUpdate(dragRect)
              } else if (dragStarted && delta != Offset.Zero) {
                change.consume()
                val stageAspect = (currentStageW / currentStageH).coerceAtLeast(0.1f)
                dragRect =
                  CropGeometryUtils.resizeCropRect(
                    current = dragRect,
                    handle = hitHandle,
                    dx = delta.x / currentStageW,
                    dy = delta.y / currentStageH,
                    targetVisualAspect = null,
                    stageAspect = stageAspect,
                  )
                currentUpdate(dragRect)
              }
            }
            if (dragStarted) {
              currentEnd()
            }
          }
        }
        .testTag("video_crop_overlay"),
  ) {
    val l = cropRect.left * size.width
    val t = cropRect.top * size.height
    val r = cropRect.right * size.width
    val b = cropRect.bottom * size.height
    val w = (r - l).coerceAtLeast(1f)
    val h = (b - t).coerceAtLeast(1f)

    val dim = Color.Black.copy(alpha = 0.52f)
    if (t > 0f) drawRect(dim, Offset.Zero, Size(size.width, t))
    if (b < size.height) drawRect(dim, Offset(0f, b), Size(size.width, size.height - b))
    if (l > 0f) drawRect(dim, Offset(0f, t), Size(l, h))
    if (r < size.width) drawRect(dim, Offset(r, t), Size(size.width - r, h))

    drawRect(
      color = Color.White,
      topLeft = Offset(l, t),
      size = Size(w, h),
      style = Stroke(width = 2.dp.toPx()),
    )

    val gridColor = Color.White.copy(alpha = 0.35f)
    for (i in 1..2) {
      val gx = l + w * (i / 3f)
      val gy = t + h * (i / 3f)
      drawLine(gridColor, Offset(gx, t), Offset(gx, b), strokeWidth = 1.dp.toPx())
      drawLine(gridColor, Offset(l, gy), Offset(r, gy), strokeWidth = 1.dp.toPx())
    }

    val handleLen = 14.dp.toPx()
    val strokeW = 3.5.dp.toPx()
    val corners = listOf(Offset(l, t) to Pair(1f, 1f), Offset(r, t) to Pair(-1f, 1f), Offset(l, b) to Pair(1f, -1f), Offset(r, b) to Pair(-1f, -1f))
    corners.forEach { (pt, dir) ->
      drawLine(primaryColor, pt, Offset(pt.x + dir.first * handleLen, pt.y), strokeWidth = strokeW)
      drawLine(primaryColor, pt, Offset(pt.x, pt.y + dir.second * handleLen), strokeWidth = strokeW)
    }
  }
}

private fun resolveUriDisplayName(context: Context, uri: Uri): String? {
  return runCatching {
    context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
      if (c.moveToFirst()) {
        val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (idx >= 0 && !c.isNull(idx)) c.getString(idx) else null
      } else {
        null
      }
    }
  }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/')
}
