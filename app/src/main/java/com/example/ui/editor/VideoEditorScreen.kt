package com.example.ui.editor

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.changedToUpIgnoreConsumed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.view.LayoutInflater
import androidx.compose.runtime.key
import androidx.compose.ui.graphics.graphicsLayer
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.transformer.CompositionPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.AdjustSubTool
import com.example.data.AdjustmentsState
import com.example.data.CropDragHandle
import com.example.data.CropGeometryUtils
import com.example.data.ImageEditorPalette
import com.example.data.NormalizedPoint
import com.example.data.NormalizedRect
import com.example.data.StorageItem
import com.example.data.VideoCaptionLayoutSpec
import com.example.data.VideoCaptionOverlay
import com.example.data.VideoClipSegment
import com.example.data.VideoEditorDocumentState
import com.example.data.VideoEditorEngine
import com.example.data.VideoEditorHistoryState
import com.example.data.VideoEditorPrimaryTab
import com.example.data.VideoEditorSubTool
import com.example.data.VideoTimelineUtils
import com.example.media.AudioPlaybackService
import java.io.File
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.roundToLong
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
  val density = LocalDensity.current
  val coroutineScope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  val itemKey = Triple(item.path, item.lastModifiedMillis ?: 0L, item.sizeBytes ?: 0L)
  var isProbing by remember(itemKey) { mutableStateOf(true) }
  var loadError by remember(itemKey) { mutableStateOf(false) }
  var baselineDoc by remember(itemKey) { mutableStateOf<VideoEditorDocumentState?>(null) }
  var history by remember(itemKey) { mutableStateOf(VideoEditorHistoryState()) }
  var liveDoc by remember(itemKey) { mutableStateOf(VideoEditorDocumentState()) }
  var nextIdCounter by remember(itemKey) { mutableLongStateOf(2L) }

  var primaryTab by remember { mutableStateOf(VideoEditorPrimaryTab.EDITOR) }
  var editorSubTool by remember { mutableStateOf(VideoEditorSubTool.TRIM_CUT) }
  var adjustSubTool by remember { mutableStateOf(AdjustSubTool.EXPOSURE) }

  var selectedClipId by remember(itemKey) { mutableStateOf<Long?>(null) }
  var selectedAudioId by remember(itemKey) { mutableStateOf<Long?>(null) }
  var selectedCaptionId by remember(itemKey) { mutableStateOf<Long?>(null) }

  var playheadMs by remember(itemKey) { mutableLongStateOf(0L) }
  var isPlaying by remember(itemKey) { mutableStateOf(false) }

  // Drag undo snapshots
  var sliderDragSnapshot by remember { mutableStateOf<VideoEditorDocumentState?>(null) }
  var captionDialogTarget by remember { mutableStateOf<VideoCaptionDialogState?>(null) }
  var showSaveSheet by remember { mutableStateOf(false) }
  var showDiscardDialog by remember { mutableStateOf(false) }

  // Export state
  var isExporting by remember { mutableStateOf(false) }
  var exportProgress by remember { mutableIntStateOf(0) }
  var activeExportJob by remember { mutableStateOf<Job?>(null) }

  // Pending video picker purpose (append vs replace target clip id)
  var pendingReplaceClipId by remember { mutableStateOf<Long?>(null) }

  val isRobolectric = remember { VideoEditorEngine.isRobolectricEnvironment() }

  LaunchedEffect(itemKey) {
    AudioPlaybackService.stopPlayback(context)
    isProbing = true
    loadError = false
    val meta = VideoEditorEngine.probeVideoMetadata(context, item.path)
    val initialClip =
      VideoClipSegment(
        id = 1L,
        uriString = item.path,
        displayName = item.displayName,
        sourceDurationMs = meta.durationMs,
        sourceWidthPx = meta.widthPx,
        sourceHeightPx = meta.heightPx,
      )
    val initialDoc = VideoEditorDocumentState(clips = listOf(initialClip))
    baselineDoc = initialDoc
    history = VideoEditorHistoryState(current = initialDoc)
    liveDoc = initialDoc
    selectedClipId = initialClip.id
    nextIdCounter = 2L
    playheadMs = 0L
    isProbing = false
  }

  // Real playback engine: TextureView ExoPlayer for direct playback/trim/speed/volume,
  // fresh CompositionPlayer per composition edit when GL/audio-mix transforms are active,
  // with automatic ExoPlayer fallback on device/emulator GL errors.
  val playerRef = remember(itemKey) { arrayOfNulls<Player>(1) }
  var activePlayer by remember(itemKey) { mutableStateOf<Player?>(null) }
  var compositionFailed by remember(itemKey) { mutableStateOf(false) }

  DisposableEffect(itemKey) {
    onDispose {
      activePlayer = null
      playerRef[0]?.let { existing -> runCatching { existing.release() } }
      playerRef[0] = null
    }
  }

  DisposableEffect(activePlayer) {
    val player = activePlayer ?: return@DisposableEffect onDispose {}
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          if (playbackState == Player.STATE_ENDED) {
            isPlaying = false
            playheadMs = liveDoc.totalDurationMs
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

  // Structural edits affecting CompositionPlayer / ExoPlayer playlist (excludes captions rendered in Compose)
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
      // Debounce rapid slider drags before recreating CompositionPlayer & GL graph
      delay(200L)
      val currentExisting = playerRef[0]
      if (currentExisting != null) {
        activePlayer = null
        runCatching { currentExisting.release() }
        playerRef[0] = null
      }
      val compPlayer =
        runCatching { CompositionPlayer.Builder(context).build() }.getOrNull()
      if (compPlayer == null) {
        compositionFailed = true
        return@LaunchedEffect
      }
      val prepared =
        runCatching {
          val comp =
            VideoEditorEngine.buildComposition(
              doc = docSnapshot,
              includeOverlays = false,
              forPreview = true,
              context = context,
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
      playerRef[0] = compPlayer
      activePlayer = compPlayer
    } else {
      delay(60L)
      val existing = playerRef[0]
      val exoPlayer: ExoPlayer =
        if (existing is ExoPlayer) {
          existing
        } else {
          if (existing != null) {
            activePlayer = null
            runCatching { existing.release() }
            playerRef[0] = null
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

  // Track playback clock position
  LaunchedEffect(activePlayer, isPlaying, isProbing) {
    val player = activePlayer
    if (player == null) {
      // Robolectric lightweight playback timer fallback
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
    history = history.commit(nextDoc)
    liveDoc = history.current
    val maxDur = liveDoc.totalDurationMs.coerceAtLeast(0L)
    if (playheadMs > maxDur) {
      playheadMs = maxDur
    }
  }

  fun ensureSelectionConsistent(doc: VideoEditorDocumentState) {
    if (selectedClipId == null || doc.clips.none { it.id == selectedClipId }) {
      selectedClipId = doc.clips.firstOrNull()?.id
    }
    if (selectedAudioId != null && doc.audioClips.none { it.id == selectedAudioId }) {
      selectedAudioId = doc.audioClips.firstOrNull()?.id
    }
    if (selectedCaptionId != null && doc.captions.none { it.id == selectedCaptionId }) {
      selectedCaptionId = doc.captions.firstOrNull()?.id
    }
  }

  fun performUndo() {
    history = history.undo()
    liveDoc = history.current
    ensureSelectionConsistent(liveDoc)
    playheadMs = playheadMs.coerceIn(0L, liveDoc.totalDurationMs.coerceAtLeast(0L))
  }

  fun performRedo() {
    history = history.redo()
    liveDoc = history.current
    ensureSelectionConsistent(liveDoc)
    playheadMs = playheadMs.coerceIn(0L, liveDoc.totalDurationMs.coerceAtLeast(0L))
  }

  fun seekToTimelineMs(targetMs: Long) {
    val clamped = targetMs.coerceIn(0L, liveDoc.totalDurationMs.coerceAtLeast(0L))
    playheadMs = clamped
    val range = VideoTimelineUtils.findRangeAtTime(liveDoc.clips, clamped)
    if (range != null) {
      selectedClipId = range.clip.id
    }
    activePlayer?.let { player ->
      if (player is CompositionPlayer) {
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

  // Video picker for Append & Replace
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
          selectedClipId = replaceTargetId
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
          selectedClipId = newId
        }
      }
    }

  // Audio picker for Add Audio
  val pickAudioLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.GetContent(),
    ) { uri ->
      if (uri == null) return@rememberLauncherForActivityResult
      coroutineScope.launch {
        val uriStr = uri.toString()
        val displayName = resolveUriDisplayName(context, uri) ?: "audio"
        val measuredDur = VideoEditorEngine.probeAudioDurationOrNull(context, uriStr)
        val dur =
          measuredDur
            ?: (liveDoc.totalDurationMs - playheadMs)
              .coerceIn(VideoTimelineUtils.MIN_CLIP_DURATION_MS, 10_000L)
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
        selectedAudioId = newId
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

  val activeClip =
    remember(liveDoc.clips, selectedClipId) {
      liveDoc.clips.firstOrNull { it.id == selectedClipId } ?: liveDoc.clips.firstOrNull()
    }
  val selectedAudio =
    remember(liveDoc.audioClips, selectedAudioId) {
      liveDoc.audioClips.firstOrNull { it.id == selectedAudioId }
    }
  val selectedCaption =
    remember(liveDoc.captions, selectedCaptionId) {
      liveDoc.captions.firstOrNull { it.id == selectedCaptionId }
    }

  val hasChanges = liveDoc.hasChangesAgainst(baselineDoc)

  Scaffold(
    containerColor = colors.surfaceContainerLowest,
    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    topBar = {
      VideoEditorTopBar(
        canSave = !isProbing && !loadError && liveDoc.clips.isNotEmpty(),
        isExporting = isExporting,
        hasChanges = hasChanges,
        onClose = { handleAttemptClose() },
        onOpenSaveOptions = { showSaveSheet = true },
        onSaveAsCopyDirect = { executeExportAndSave(overwrite = false) },
        onSaveOverwriteDirect = { executeExportAndSave(overwrite = true) },
        onResetAll = {
          baselineDoc?.let { base ->
            selectedAudioId = null
            selectedCaptionId = null
            selectedClipId = base.clips.firstOrNull()?.id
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
      val fixedStageHeight = (maxHeight - 312.dp).coerceIn(96.dp, maxHeight * 0.42f)
      val controlsScrollState = rememberScrollState()

      Column(modifier = Modifier.fillMaxSize()) {
        Box(
          modifier =
            Modifier.height(fixedStageHeight)
              .fillMaxWidth()
              .background(Color.Black)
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
                  color = Color.White,
                  textAlign = TextAlign.Center,
                )
                OutlinedButton(onClick = onClose) {
                  Text(stringResource(R.string.editor_close_cd), color = Color.White)
                }
              }
            }
            else -> {
              VideoStageViewport(
                doc = liveDoc,
                activeClip = activeClip,
                playheadMs = playheadMs,
                player = activePlayer,
                isRobolectric = isRobolectric,
                showCropOverlay =
                  primaryTab == VideoEditorPrimaryTab.EDITOR &&
                    editorSubTool == VideoEditorSubTool.CROP,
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
                  selectedCaptionId = capId
                  primaryTab = VideoEditorPrimaryTab.CAPTION
                },
                onDoubleTapCaption = { cap ->
                  selectedCaptionId = cap.id
                  primaryTab = VideoEditorPrimaryTab.CAPTION
                  captionDialogTarget = VideoCaptionDialogState.EditExisting(cap)
                },
                onCaptionMoveStart = { capId ->
                  selectedCaptionId = capId
                  if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                },
                onCaptionMoveUpdate = { capId, nextCenter ->
                  liveDoc =
                    VideoTimelineUtils.updateCaption(liveDoc, capId) { cap ->
                      cap.copy(center = nextCenter)
                    }
                },
                onCaptionMoveEnd = {
                  sliderDragSnapshot?.let { prev ->
                    history = history.pushPreviousSnapshot(prev, liveDoc)
                    sliderDragSnapshot = null
                  }
                },
              )
            }
          }
        }

        Surface(
          color = colors.surface,
          tonalElevation = 1.dp,
          modifier = Modifier.weight(1f).fillMaxWidth(),
        ) {
          Column(modifier = Modifier.fillMaxSize()) {
            // Middle transport bar: Play/Pause | Time | Undo/Redo
            VideoEditorTransportBar(
              isPlaying = isPlaying,
              playheadMs = playheadMs,
              totalDurationMs = liveDoc.totalDurationMs,
              canUndo = history.canUndo,
              canRedo = history.canRedo,
              isBusy = isExporting || isProbing,
              onTogglePlayPause = { togglePlayPause() },
              onUndo = { performUndo() },
              onRedo = { performRedo() },
            )

          // Multi-track timeline with master mute & + append clip card
          if (!isProbing && liveDoc.clips.isNotEmpty()) {
            VideoEditorTimeline(
              doc = liveDoc,
              playheadMs = playheadMs,
              isPlaying = isPlaying,
              selectedClipId = activeClip?.id,
              selectedAudioId = selectedAudioId,
              selectedCaptionId = selectedCaptionId,
              isTrimHandlesVisible = primaryTab == VideoEditorPrimaryTab.EDITOR,
              onScrubTimeline = { nextMs ->
                if (isPlaying) {
                  isPlaying = false
                  activePlayer?.pause()
                }
                seekToTimelineMs(nextMs)
              },
              onSelectClip = { id -> selectedClipId = id },
              onSelectAudio = { id ->
                selectedAudioId = id
                primaryTab = VideoEditorPrimaryTab.AUDIO
              },
              onSelectCaption = { id ->
                selectedCaptionId = id
                primaryTab = VideoEditorPrimaryTab.CAPTION
              },
              onToggleMasterMute = {
                commitDoc(liveDoc.copy(isMasterMuted = !liveDoc.isMasterMuted))
              },
              onAppendClipClick = {
                pendingReplaceClipId = null
                pickVideoLauncher.launch(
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
                selectedClipId = clipId
                liveDoc = VideoTimelineUtils.reorderClip(liveDoc, clipId, targetIndex)
              },
              onClipReorderEnd = {
                sliderDragSnapshot?.let { prev ->
                  history = history.pushPreviousSnapshot(prev, liveDoc)
                  sliderDragSnapshot = null
                }
              },
              onAudioDragStart = { audioId ->
                selectedAudioId = audioId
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
                selectedCaptionId = captionId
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

          AnimatedContent(
            targetState = primaryTab,
            transitionSpec = { fadeIn(tween(150)) togetherWith fadeOut(tween(120)) },
            label = "VideoEditorTabPanel",
            modifier = Modifier.weight(1f).fillMaxWidth(),
          ) { tab ->
            when (tab) {
              VideoEditorPrimaryTab.EDITOR -> {
                val canDelete = liveDoc.clips.size > 1
                val canSplit =
                  VideoTimelineUtils.canSplitClipAtPlayhead(liveDoc, playheadMs, activeClip?.id)
                Column(modifier = Modifier.fillMaxWidth()) {
                  Column(
                    modifier =
                      Modifier.weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(controlsScrollState),
                  ) {
                  VideoEditorSubToolPanel(
                    subTool = editorSubTool,
                    selectedClip = activeClip,
                    playheadMs = playheadMs,
                    canSplitAtPlayhead = canSplit,
                    canDeleteClip = canDelete,
                    onTrimStartDrag = {
                      if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                    },
                    onTrimChange = { newStart, newEnd ->
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      liveDoc = VideoTimelineUtils.trimClip(liveDoc, target.id, newStart, newEnd)
                    },
                    onTrimEndDrag = {
                      sliderDragSnapshot?.let { prev ->
                        history = history.pushPreviousSnapshot(prev, liveDoc)
                        sliderDragSnapshot = null
                      }
                    },
                    onSetTrimStartToPlayhead = {
                      val range =
                        VideoTimelineUtils.findRangeAtTime(liveDoc.clips, playheadMs)
                          ?: return@VideoEditorSubToolPanel
                      val srcMs = VideoTimelineUtils.resolveSourcePositionMs(range, playheadMs)
                      commitDoc(
                        VideoTimelineUtils.trimClip(
                          liveDoc,
                          range.clip.id,
                          srcMs,
                          range.clip.trimEndMs,
                        ),
                      )
                      selectedClipId = range.clip.id
                    },
                    onSetTrimEndToPlayhead = {
                      val range =
                        VideoTimelineUtils.findRangeAtTime(liveDoc.clips, playheadMs)
                          ?: return@VideoEditorSubToolPanel
                      val srcMs = VideoTimelineUtils.resolveSourcePositionMs(range, playheadMs)
                      commitDoc(
                        VideoTimelineUtils.trimClip(
                          liveDoc,
                          range.clip.id,
                          range.clip.trimStartMs,
                          srcMs,
                        ),
                      )
                      selectedClipId = range.clip.id
                    },
                    onSpeedStartDrag = {
                      if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                    },
                    onSpeedChange = { spd ->
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      liveDoc = VideoTimelineUtils.updateClipSpeed(liveDoc, target.id, spd)
                    },
                    onSpeedEndDrag = {
                      sliderDragSnapshot?.let { prev ->
                        history = history.pushPreviousSnapshot(prev, liveDoc)
                        sliderDragSnapshot = null
                      }
                    },
                    onSpeedPresetClick = { spd ->
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      commitDoc(VideoTimelineUtils.updateClipSpeed(liveDoc, target.id, spd))
                    },
                    onVolumeStartDrag = {
                      if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                    },
                    onVolumeChange = { vol ->
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      liveDoc =
                        VideoTimelineUtils.updateClipVolume(
                          doc = liveDoc,
                          clipId = target.id,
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
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      commitDoc(
                        VideoTimelineUtils.updateClipVolume(
                          doc = liveDoc,
                          clipId = target.id,
                          volume = target.volume,
                          isMuted = !target.isMuted,
                        ),
                      )
                    },
                    onFlipHorizontal = {
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      commitDoc(
                        VideoTimelineUtils.updateClipTransform(
                          doc = liveDoc,
                          clipId = target.id,
                          flipHorizontal = !target.flipHorizontal,
                        ),
                      )
                    },
                    onRotate90 = {
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      commitDoc(
                        VideoTimelineUtils.updateClipTransform(
                          doc = liveDoc,
                          clipId = target.id,
                          rotationQuarterTurns = target.rotationQuarterTurns + 1,
                        ),
                      )
                    },
                    onResetCrop = {
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      commitDoc(
                        VideoTimelineUtils.updateClipTransform(
                          doc = liveDoc,
                          clipId = target.id,
                          cropRect = NormalizedRect.FULL,
                          rotationQuarterTurns = 0,
                          flipHorizontal = false,
                        ),
                      )
                    },
                    onSplitNow = {
                      val splitResult =
                        VideoTimelineUtils.splitClipAtPlayhead(liveDoc, playheadMs, allocateId())
                      if (splitResult != null) {
                        val (nextDoc, rightId) = splitResult
                        selectedClipId = rightId
                        commitDoc(nextDoc)
                      }
                    },
                    onCopyClipNow = {
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      val dup = VideoTimelineUtils.duplicateClip(liveDoc, target.id, allocateId())
                      if (dup != null) {
                        val (nextDoc, copyId) = dup
                        selectedClipId = copyId
                        commitDoc(nextDoc)
                      }
                    },
                    onDeleteClipNow = {
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      val deleted = VideoTimelineUtils.deleteClip(liveDoc, target.id)
                      if (deleted != null) {
                        val (nextDoc, nextId) = deleted
                        selectedClipId = nextId
                        commitDoc(nextDoc)
                      }
                    },
                    onReplaceClipNow = {
                      val target = activeClip ?: return@VideoEditorSubToolPanel
                      pendingReplaceClipId = target.id
                      pickVideoLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly),
                      )
                    },
                  )
                  }

                  VideoEditorSubToolsRow(
                    selectedTool = editorSubTool,
                    canDeleteClip = canDelete,
                    canSplitAtPlayhead = canSplit,
                    onSelectTool = { tool ->
                      editorSubTool = tool
                      when (tool) {
                        VideoEditorSubTool.SPLIT -> {
                          val splitRes =
                            VideoTimelineUtils.splitClipAtPlayhead(
                              liveDoc,
                              playheadMs,
                              allocateId(),
                            )
                          if (splitRes != null) {
                            selectedClipId = splitRes.second
                            commitDoc(splitRes.first)
                          }
                        }
                        VideoEditorSubTool.COPY -> {
                          val target = activeClip
                          if (target != null) {
                            val dup =
                              VideoTimelineUtils.duplicateClip(liveDoc, target.id, allocateId())
                            if (dup != null) {
                              selectedClipId = dup.second
                              commitDoc(dup.first)
                            }
                          }
                        }
                        VideoEditorSubTool.DELETE -> {
                          val target = activeClip
                          if (target != null && canDelete) {
                            val del = VideoTimelineUtils.deleteClip(liveDoc, target.id)
                            if (del != null) {
                              selectedClipId = del.second
                              commitDoc(del.first)
                            }
                          }
                        }
                        VideoEditorSubTool.REPLACE -> {
                          val target = activeClip
                          if (target != null) {
                            pendingReplaceClipId = target.id
                            pickVideoLauncher.launch(
                              PickVisualMediaRequest(
                                ActivityResultContracts.PickVisualMedia.VideoOnly,
                              ),
                            )
                          }
                        }
                        else -> Unit
                      }
                    },
                  )
                }
              }

              VideoEditorPrimaryTab.AUDIO -> {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(controlsScrollState)) {
                VideoAudioPanel(
                  selectedAudio = selectedAudio,
                  hasAnyAudio = liveDoc.audioClips.isNotEmpty(),
                  onAddAudioClick = { pickAudioLauncher.launch("audio/*") },
                  onMoveAudioToPlayhead = { audioId ->
                    val maxStart = (liveDoc.totalDurationMs - 200L).coerceAtLeast(0L)
                    commitDoc(
                      VideoTimelineUtils.updateAudioClip(liveDoc, audioId) { clip ->
                        clip.copy(timelineStartMs = playheadMs.coerceIn(0L, maxStart))
                      },
                    )
                  },
                  onToggleAudioMute = { audioId ->
                    commitDoc(
                      VideoTimelineUtils.updateAudioClip(liveDoc, audioId) { clip ->
                        clip.copy(isMuted = !clip.isMuted)
                      },
                    )
                  },
                  onAudioVolumeStart = {
                    if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                  },
                  onAudioVolumeChange = { audioId, vol ->
                    liveDoc =
                      VideoTimelineUtils.updateAudioClip(liveDoc, audioId) { clip ->
                        clip.copy(
                          volume = vol.coerceIn(VideoTimelineUtils.MIN_VOLUME, VideoTimelineUtils.MAX_VOLUME),
                          isMuted = vol <= 0.005f,
                        )
                      }
                  },
                  onAudioVolumeEnd = {
                    sliderDragSnapshot?.let { prev ->
                      history = history.pushPreviousSnapshot(prev, liveDoc)
                      sliderDragSnapshot = null
                    }
                  },
                  onAudioTrimEndStart = {
                    if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                  },
                  onAudioTrimEndChange = { audioId, newEnd ->
                    liveDoc =
                      VideoTimelineUtils.updateAudioClip(liveDoc, audioId) { clip ->
                        clip.copy(trimEndMs = newEnd)
                      }
                  },
                  onAudioTrimEndFinish = {
                    sliderDragSnapshot?.let { prev ->
                      history = history.pushPreviousSnapshot(prev, liveDoc)
                      sliderDragSnapshot = null
                    }
                  },
                  onDeleteAudio = { audioId ->
                    val nextDoc = VideoTimelineUtils.deleteAudioClip(liveDoc, audioId)
                    selectedAudioId = nextDoc.audioClips.firstOrNull()?.id
                    commitDoc(nextDoc)
                  },
                )
                }
              }

              VideoEditorPrimaryTab.CAPTION -> {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(controlsScrollState)) {
                VideoCaptionPanel(
                  selectedCaption = selectedCaption,
                  hasAnyCaptions = liveDoc.captions.isNotEmpty(),
                  onAddCaptionClick = { captionDialogTarget = VideoCaptionDialogState.NewCaption },
                  onEditCaption = { cap ->
                    captionDialogTarget = VideoCaptionDialogState.EditExisting(cap)
                  },
                  onToggleCaptionBg = { captionId ->
                    commitDoc(
                      VideoTimelineUtils.updateCaption(liveDoc, captionId) { cap ->
                        cap.copy(hasBackground = !cap.hasBackground)
                      },
                    )
                  },
                  onSetCaptionStartToPlayhead = { captionId ->
                    commitDoc(
                      VideoTimelineUtils.updateCaption(liveDoc, captionId) { cap ->
                        val maxStart =
                          (cap.endTimeMs - VideoTimelineUtils.MIN_CAPTION_DURATION_MS)
                            .coerceAtLeast(0L)
                        cap.copy(startTimeMs = playheadMs.coerceIn(0L, maxStart))
                      },
                    )
                  },
                  onSetCaptionEndToPlayhead = { captionId ->
                    commitDoc(
                      VideoTimelineUtils.updateCaption(liveDoc, captionId) { cap ->
                        val minEnd =
                          (cap.startTimeMs + VideoTimelineUtils.MIN_CAPTION_DURATION_MS)
                            .coerceAtMost(liveDoc.totalDurationMs.coerceAtLeast(VideoTimelineUtils.MIN_CAPTION_DURATION_MS))
                        cap.copy(endTimeMs = playheadMs.coerceIn(minEnd, liveDoc.totalDurationMs.coerceAtLeast(minEnd)))
                      },
                    )
                  },
                  onFontScaleStart = {
                    if (sliderDragSnapshot == null) sliderDragSnapshot = liveDoc
                  },
                  onFontScaleChange = { captionId, scale ->
                    liveDoc =
                      VideoTimelineUtils.updateCaption(liveDoc, captionId) { cap ->
                        cap.copy(fontScale = scale.coerceIn(0.6f, 2.4f))
                      }
                  },
                  onFontScaleEnd = {
                    sliderDragSnapshot?.let { prev ->
                      history = history.pushPreviousSnapshot(prev, liveDoc)
                      sliderDragSnapshot = null
                    }
                  },
                  onDeleteCaption = { captionId ->
                    val nextDoc = VideoTimelineUtils.deleteCaption(liveDoc, captionId)
                    selectedCaptionId = nextDoc.captions.firstOrNull()?.id
                    commitDoc(nextDoc)
                  },
                )
                }
              }

              VideoEditorPrimaryTab.ASPECT_RATIO -> {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(controlsScrollState)) {
                  VideoAspectRatioPanel(
                    selectedAspectRatio = liveDoc.aspectRatio,
                    onSelectAspectRatio = { ratio ->
                      commitDoc(liveDoc.copy(aspectRatio = ratio))
                    },
                  )
                }
              }

              VideoEditorPrimaryTab.ADJUST -> {
                Column(modifier = Modifier.fillMaxWidth().verticalScroll(controlsScrollState)) {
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
                    liveDoc = liveDoc.copy(adjustments = liveDoc.adjustments.withValue(tool, value))
                  },
                  onDragEnd = {
                    sliderDragSnapshot?.let { prev ->
                      history = history.pushPreviousSnapshot(prev, liveDoc)
                      sliderDragSnapshot = null
                    }
                  },
                  onResetSingle = { tool ->
                    commitDoc(liveDoc.copy(adjustments = liveDoc.adjustments.withValue(tool, 0f)))
                  },
                )
                }
              }
            }
          }

          HorizontalDivider(thickness = 0.5.dp, color = colors.outlineVariant)
          VideoEditorBottomTabBar(
            selectedTab = primaryTab,
            onSelectTab = { primaryTab = it },
          )
        }
      }
    }
    }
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
          selectedCaptionId = existing.id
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
          selectedCaptionId = newId
          commitDoc(updated)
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
@Composable
private fun VideoStageViewport(
  doc: VideoEditorDocumentState,
  activeClip: VideoClipSegment?,
  playheadMs: Long,
  player: Player?,
  isRobolectric: Boolean,
  showCropOverlay: Boolean,
  selectedCaptionId: Long?,
  onTogglePlay: () -> Unit,
  onCropDragStart: () -> Unit,
  onCropRectUpdate: (NormalizedRect) -> Unit,
  onCropDragEnd: () -> Unit,
  onSelectCaption: (Long) -> Unit,
  onDoubleTapCaption: (VideoCaptionOverlay) -> Unit,
  onCaptionMoveStart: (Long) -> Unit,
  onCaptionMoveUpdate: (Long, NormalizedPoint) -> Unit,
  onCaptionMoveEnd: () -> Unit,
) {
  val colors = MaterialTheme.colorScheme
  val density = LocalDensity.current

  val displayClip =
    VideoTimelineUtils.findRangeAtTime(doc.clips, playheadMs)?.clip ?: activeClip
  val clipW = displayClip?.sourceWidthPx?.coerceAtLeast(1) ?: 16
  val clipH = displayClip?.sourceHeightPx?.coerceAtLeast(1) ?: 9
  val swapped = ((displayClip?.rotationQuarterTurns ?: 0) % 2) != 0
  val naturalRatio = if (swapped) clipH.toFloat() / clipW.toFloat() else clipW.toFloat() / clipH.toFloat()
  val effectiveNaturalRatio =
    if (!showCropOverlay && displayClip != null && !displayClip.cropRect.isFull) {
      val cropW = displayClip.cropRect.width.coerceAtLeast(0.04f)
      val cropH = displayClip.cropRect.height.coerceAtLeast(0.04f)
      naturalRatio * (cropW / cropH)
    } else {
      naturalRatio
    }
  val targetRatio = doc.aspectRatio.ratio ?: effectiveNaturalRatio

  BoxWithConstraints(
    modifier = Modifier.fillMaxSize().padding(vertical = 8.dp),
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
          .background(Color(0xFF101216))
          .pointerInput(Unit) {
            detectTapGestures(onTap = { onTogglePlay() })
          }
          .testTag("video_editor_stage"),
    ) {
      if (!isRobolectric && player != null) {
        val isComposition = player is CompositionPlayer
        val fallbackVisualMod =
          if (!isComposition && displayClip != null) {
            Modifier.graphicsLayer {
              rotationZ = (displayClip.rotationQuarterTurns % 4) * 90f
              scaleX = if (displayClip.flipHorizontal) -1f else 1f
            }
          } else {
            Modifier
          }
        key(isComposition) {
          AndroidView(
            factory = { ctx ->
              val view =
                if (isComposition) {
                  PlayerView(ctx).apply {
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setEnableComposeSurfaceSyncWorkaround(true)
                  }
                } else {
                  (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
                    useController = false
                  }
                }
              view.apply {
                keepScreenOn = true
                this.player = player
              }
            },
            update = { view ->
              if (view.player !== player) {
                view.player = player
              }
            },
            onRelease = { view ->
              view.player = null
            },
            modifier = Modifier.fillMaxSize().then(fallbackVisualMod),
          )
        }
      } else {
        // Lightweight fallback box for Robolectric unit tests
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

      // Timed draggable captions visible at current playheadMs
      val visibleCaptions =
        remember(doc.captions, playheadMs) {
          doc.captions.filter { it.isVisibleAt(playheadMs) }
        }
      val currentStageW by rememberUpdatedState(stageWidthPx.coerceAtLeast(1f))
      val currentStageH by rememberUpdatedState(stageHeightPx.coerceAtLeast(1f))
      visibleCaptions.forEach { caption ->
        val isSelected = caption.id == selectedCaptionId
        val currentCap by rememberUpdatedState(caption)
        val currentSelectCaption by rememberUpdatedState(onSelectCaption)
        val currentDoubleTapCaption by rememberUpdatedState(onDoubleTapCaption)
        val currentMoveStart by rememberUpdatedState(onCaptionMoveStart)
        val currentMoveUpdate by rememberUpdatedState(onCaptionMoveUpdate)
        val currentMoveEnd by rememberUpdatedState(onCaptionMoveEnd)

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

        var lastTapUptimeMs by remember(caption.id) { mutableLongStateOf(0L) }

        Layout(
          modifier = Modifier.fillMaxSize(),
          content = {
            Box(
              modifier =
                Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                  .pointerInput(caption.id) {
                    awaitEachGesture {
                      val down = awaitFirstDown(requireUnconsumed = false)
                      val touchSlop = viewConfiguration.touchSlop
                      var accumDrag = Offset.Zero
                      var dragging = false
                      var startCenter = currentCap.center
                      var liftedCleanly = false
                      while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (change.changedToUpIgnoreConsumed()) {
                          if (dragging) {
                            change.consume()
                          }
                          liftedCleanly = true
                          break
                        }
                        if (!change.pressed) break
                        val delta = change.positionChange()
                        accumDrag += delta
                        if (!dragging && accumDrag.getDistance() > touchSlop) {
                          dragging = true
                          startCenter = currentCap.center
                          currentMoveStart(currentCap.id)
                        }
                        if (dragging && delta != Offset.Zero) {
                          change.consume()
                          val nx = (startCenter.x + accumDrag.x / currentStageW).coerceIn(0.08f, 0.92f)
                          val ny = (startCenter.y + accumDrag.y / currentStageH).coerceIn(0.08f, 0.92f)
                          currentMoveUpdate(currentCap.id, NormalizedPoint(nx, ny))
                        }
                      }
                      if (dragging) {
                        currentMoveEnd()
                        lastTapUptimeMs = 0L
                      } else if (liftedCleanly) {
                        val now = android.os.SystemClock.uptimeMillis()
                        if (lastTapUptimeMs != 0L && now - lastTapUptimeMs <= viewConfiguration.doubleTapTimeoutMillis) {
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
                  Modifier.clip(shape)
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
                  textAlign = TextAlign.Center,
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
            }
          },
        ) { measurables, constraints ->
          val loose = constraints.copy(minWidth = 0, minHeight = 0)
          val placeable = measurables[0].measure(loose)
          layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.placeRelative(
              x = posX - placeable.width / 2,
              y = posY - placeable.height / 2,
            )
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
  var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }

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

            activeHandle = hitHandle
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
            activeHandle = CropDragHandle.NONE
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

    // Dim outside crop rectangle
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

    // Rule-of-thirds grid lines
    val gridColor = Color.White.copy(alpha = 0.35f)
    for (i in 1..2) {
      val gx = l + w * (i / 3f)
      val gy = t + h * (i / 3f)
      drawLine(gridColor, Offset(gx, t), Offset(gx, b), strokeWidth = 1.dp.toPx())
      drawLine(gridColor, Offset(l, gy), Offset(r, gy), strokeWidth = 1.dp.toPx())
    }

    // Corner handles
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
