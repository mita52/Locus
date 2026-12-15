package com.example.ui.components

import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.graphics.pdf.PdfRenderer
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.view.LayoutInflater
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.outlined.BrokenImage
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.PictureAsPdf
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.example.R
import com.example.data.ConversionSourceCategory
import com.example.data.ConversionTargetFormat
import com.example.data.FileFormatUtils
import com.example.data.StorageItem
import com.example.data.TextEncodingUtils
import com.example.media.AudioPlaybackService
import com.example.ui.theme.LocusMonoFamily
import java.io.File
import java.io.FileInputStream
import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun ConversionPreviewCard(
  targets: List<StorageItem>,
  sourceCategory: ConversionSourceCategory,
  activeTarget: ConversionTargetFormat,
  imageMaxDimensionPx: Int?,
  imageTransparentBgWhite: Boolean,
  enabled: Boolean,
  modifier: Modifier = Modifier,
) {
  if (targets.isEmpty()) return

  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var previewIndex by remember(targets) { mutableIntStateOf(0) }
  val safeIndex = previewIndex.coerceIn(0, targets.lastIndex)
  val item = targets[safeIndex]

  Surface(
    shape = RoundedCornerShape(18.dp),
    color = colors.surfaceContainerLow,
    border = BorderStroke(0.75.dp, colors.outlineVariant.copy(alpha = 0.7f)),
    modifier = modifier.fillMaxWidth().testTag("convert_preview_card"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      // Compact preview header + multi-item switcher
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
          ) {
            Surface(
              shape = RoundedCornerShape(6.dp),
              color = colors.primaryContainer,
            ) {
              Text(
                text = stringResource(R.string.convert_preview_title),
                style = typography.labelSmall,
                color = colors.onPrimaryContainer,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
              )
            }
            Text(
              text = item.displayName,
              style = typography.labelMedium,
              color = colors.onSurface,
              fontWeight = FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f, fill = false),
            )
          }
        }

        if (targets.size > 1) {
          Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
          ) {
            IconButton(
              onClick = { previewIndex = if (safeIndex > 0) safeIndex - 1 else targets.lastIndex },
              modifier = Modifier.size(36.dp).testTag("convert_preview_prev"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                contentDescription = stringResource(R.string.convert_preview_prev_cd),
                modifier = Modifier.size(20.dp),
              )
            }
            Text(
              text = stringResource(R.string.convert_preview_counter_format, safeIndex + 1, targets.size),
              style = typography.labelSmall,
              fontFamily = LocusMonoFamily,
              color = colors.onSurfaceVariant,
            )
            IconButton(
              onClick = { previewIndex = if (safeIndex < targets.lastIndex) safeIndex + 1 else 0 },
              modifier = Modifier.size(36.dp).testTag("convert_preview_next"),
            ) {
              Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = stringResource(R.string.convert_preview_next_cd),
                modifier = Modifier.size(20.dp),
              )
            }
          }
        } else {
          val sizeLabel = FileFormatUtils.formatFileSize(item.sizeBytes)
          if (sizeLabel.isNotBlank()) {
            Text(
              text = sizeLabel,
              style = typography.labelSmall,
              fontFamily = LocusMonoFamily,
              color = colors.onSurfaceVariant,
            )
          }
        }
      }

      when (sourceCategory) {
        ConversionSourceCategory.IMAGE ->
          ImageConversionPreviewBody(
            item = item,
            activeTarget = activeTarget,
            imageMaxDimensionPx = imageMaxDimensionPx,
            imageTransparentBgWhite = imageTransparentBgWhite,
          )
        ConversionSourceCategory.VIDEO ->
          VideoConversionPreviewBody(
            item = item,
            enabled = enabled,
          )
        ConversionSourceCategory.AUDIO ->
          AudioConversionPreviewBody(
            item = item,
            enabled = enabled,
          )
        ConversionSourceCategory.PDF -> PdfConversionPreviewBody(item = item)
        ConversionSourceCategory.TEXT -> TextConversionPreviewBody(item = item)
      }
    }
  }
}

@Composable
private fun ImageConversionPreviewBody(
  item: StorageItem,
  activeTarget: ConversionTargetFormat,
  imageMaxDimensionPx: Int?,
  imageTransparentBgWhite: Boolean,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val mediaUri = remember(item.path) { resolvePreviewUri(item) }
  var sourceDimensions by remember(item.path) { mutableStateOf<Pair<Int, Int>?>(null) }

  LaunchedEffect(item.path) {
    sourceDimensions = withContext(Dispatchers.IO) { readImageDimensions(context, item) }
  }

  val imageLoader =
    remember(context.applicationContext) {
      ImageLoader.Builder(context.applicationContext)
        .components {
          if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            add(ImageDecoderDecoder.Factory())
          } else {
            add(GifDecoder.Factory())
          }
        }
        .build()
    }

  val showFlattenedBgHint =
    activeTarget == ConversionTargetFormat.JPG || activeTarget == ConversionTargetFormat.BMP
  val stageBackdrop =
    when {
      showFlattenedBgHint && imageTransparentBgWhite -> Color.White
      showFlattenedBgHint && !imageTransparentBgWhite -> Color(0xFF141619)
      else -> colors.surfaceContainerHigh
    }

  Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(188.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(stageBackdrop)
          .testTag("convert_image_preview"),
      contentAlignment = Alignment.Center,
    ) {
      SubcomposeAsyncImage(
        model =
          ImageRequest.Builder(context)
            .data(mediaUri)
            .crossfade(true)
            .build(),
        imageLoader = imageLoader,
        contentDescription = item.displayName,
        contentScale = ContentScale.Fit,
        modifier = Modifier.fillMaxSize().padding(6.dp),
        loading = {
          Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
          }
        },
        error = {
          Column(
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Icon(
              imageVector = Icons.Outlined.BrokenImage,
              contentDescription = null,
              tint = colors.onSurfaceVariant,
              modifier = Modifier.size(32.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
              text = stringResource(R.string.convert_preview_unavailable),
              style = typography.labelSmall,
              color = colors.onSurfaceVariant,
            )
          }
        },
      )

      // Top-left resolution / target estimate badge
      val dims = sourceDimensions
      if (dims != null) {
        val (srcW, srcH) = dims
        val badgeText =
          if (imageMaxDimensionPx != null && max(srcW, srcH) > imageMaxDimensionPx) {
            val scale = imageMaxDimensionPx.toFloat() / max(srcW, srcH).toFloat()
            val dstW = (srcW * scale).roundToInt().coerceAtLeast(1)
            val dstH = (srcH * scale).roundToInt().coerceAtLeast(1)
            "${srcW}×${srcH} → ${dstW}×${dstH}"
          } else {
            "${srcW}×${srcH}"
          }
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = Color.Black.copy(alpha = 0.65f),
          modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
        ) {
          Text(
            text = badgeText,
            style = typography.labelSmall,
            fontFamily = LocusMonoFamily,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }

      if (showFlattenedBgHint) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = Color.Black.copy(alpha = 0.65f),
          modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
        ) {
          Text(
            text =
              stringResource(
                if (imageTransparentBgWhite) R.string.convert_preview_bg_white_badge
                else R.string.convert_preview_bg_black_badge,
              ),
            style = typography.labelSmall,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
          )
        }
      }
    }
  }
}

@OptIn(UnstableApi::class)
@Composable
private fun VideoConversionPreviewBody(
  item: StorageItem,
  enabled: Boolean,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val mediaKey = Triple(item.path, item.lastModifiedMillis ?: 0L, item.sizeBytes ?: 0L)
  val mediaUri = remember(mediaKey) { resolvePreviewUri(item) }

  var isPlaying by remember(mediaKey) { mutableStateOf(false) }
  var isMuted by remember(mediaKey) { mutableStateOf(false) }
  var isBuffering by remember(mediaKey) { mutableStateOf(false) }
  var currentPositionMs by remember(mediaKey) { mutableLongStateOf(0L) }
  var durationMs by remember(mediaKey) { mutableLongStateOf(0L) }
  var isScrubbing by remember(mediaKey) { mutableStateOf(false) }
  var scrubPositionMs by remember(mediaKey) { mutableLongStateOf(0L) }
  var videoResolution by remember(mediaKey) { mutableStateOf<Pair<Int, Int>?>(null) }
  var previewError by remember(mediaKey) { mutableStateOf(false) }

  LaunchedEffect(mediaKey) {
    val meta = withContext(Dispatchers.IO) { readVideoPreviewMeta(context, item, mediaUri) }
    if (meta.durationMs > 0L && durationMs <= 0L) {
      durationMs = meta.durationMs
    }
    videoResolution = meta.resolution
  }

  val exoPlayer =
    remember(mediaKey) {
      runCatching {
        ExoPlayer.Builder(context).build().apply {
          setMediaItem(MediaItem.fromUri(mediaUri))
          repeatMode = Player.REPEAT_MODE_ONE
          playWhenReady = false
          prepare()
        }
      }.getOrNull()
    }

  LaunchedEffect(exoPlayer, enabled) {
    if (!enabled && exoPlayer != null && exoPlayer.isPlaying) {
      exoPlayer.pause()
    }
  }

  LaunchedEffect(exoPlayer, isMuted) {
    exoPlayer?.volume = if (isMuted) 0f else 1f
  }

  DisposableEffect(exoPlayer) {
    val player = exoPlayer
    if (player == null) {
      previewError = true
      return@DisposableEffect onDispose {}
    }
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          isBuffering = playbackState == Player.STATE_BUFFERING
          val dur = player.duration
          if (dur > 0L) durationMs = dur
        }

        override fun onPlayerError(error: PlaybackException) {
          isBuffering = false
          previewError = true
        }
      }
    player.addListener(listener)
    onDispose {
      player.removeListener(listener)
      runCatching { player.release() }
    }
  }

  DisposableEffect(lifecycleOwner, exoPlayer) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE) {
        exoPlayer?.pause()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(exoPlayer, isPlaying, isScrubbing) {
    val player = exoPlayer ?: return@LaunchedEffect
    while (true) {
      if (!isScrubbing) {
        currentPositionMs = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration
        if (dur > 0L) durationMs = dur
      }
      delay(150L)
    }
  }

  val togglePlay: () -> Unit = {
    if (enabled && exoPlayer != null && !previewError) {
      if (exoPlayer.isPlaying) {
        exoPlayer.pause()
      } else {
        AudioPlaybackService.stopPlayback(context)
        if (exoPlayer.playbackState == Player.STATE_ENDED) {
          exoPlayer.seekTo(0L)
        }
        exoPlayer.play()
      }
    }
  }

  val maxDur = durationMs.coerceAtLeast(1L)
  val displayedPos = if (isScrubbing) scrubPositionMs else currentPositionMs.coerceIn(0L, maxDur)

  Column(
    modifier = Modifier.fillMaxWidth().testTag("convert_video_preview"),
    verticalArrangement = Arrangement.spacedBy(8.dp),
  ) {
    Box(
      modifier =
        Modifier.fillMaxWidth()
          .height(200.dp)
          .clip(RoundedCornerShape(14.dp))
          .background(Color.Black)
          .clickable(enabled = enabled && !previewError, onClick = togglePlay),
    ) {
      if (exoPlayer != null && !previewError) {
        AndroidView(
          factory = { ctx ->
            (LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
              useController = false
              player = exoPlayer
            }
          },
          update = { view ->
            if (view.player !== exoPlayer) view.player = exoPlayer
          },
          onRelease = { view -> view.player = null },
          modifier = Modifier.fillMaxSize(),
        )
      } else {
        Column(
          modifier = Modifier.fillMaxSize(),
          verticalArrangement = Arrangement.Center,
          horizontalAlignment = Alignment.CenterHorizontally,
        ) {
          Text(
            text = stringResource(R.string.convert_preview_unavailable),
            style = typography.labelMedium,
            color = Color.White.copy(alpha = 0.78f),
          )
        }
      }

      if (isBuffering) {
        CircularProgressIndicator(
          color = colors.primary,
          modifier = Modifier.align(Alignment.Center).size(30.dp),
          strokeWidth = 2.5.dp,
        )
      } else if (!isPlaying && !previewError) {
        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.56f),
          border = BorderStroke(1.dp, Color.White.copy(alpha = 0.28f)),
          modifier = Modifier.size(52.dp).align(Alignment.Center),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = Icons.Rounded.PlayArrow,
              contentDescription = stringResource(R.string.viewer_play),
              tint = Color.White,
              modifier = Modifier.size(30.dp),
            )
          }
        }
      }

      // Top-left resolution badge
      val res = videoResolution
      if (res != null) {
        Surface(
          shape = RoundedCornerShape(8.dp),
          color = Color.Black.copy(alpha = 0.62f),
          modifier = Modifier.align(Alignment.TopStart).padding(8.dp),
        ) {
          Text(
            text = "${res.first}×${res.second}",
            style = typography.labelSmall,
            fontFamily = LocusMonoFamily,
            color = Color.White,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }

      // Top-right mute toggle
      IconButton(
        onClick = { isMuted = !isMuted },
        enabled = enabled,
        modifier =
          Modifier.align(Alignment.TopEnd)
            .padding(4.dp)
            .minimumInteractiveComponentSize()
            .testTag("convert_video_mute_button"),
      ) {
        Surface(
          shape = CircleShape,
          color = Color.Black.copy(alpha = 0.56f),
          modifier = Modifier.size(34.dp),
        ) {
          Box(contentAlignment = Alignment.Center) {
            Icon(
              imageVector = if (isMuted) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
              contentDescription =
                stringResource(
                  if (isMuted) R.string.convert_preview_unmute_cd else R.string.convert_preview_mute_cd,
                ),
              tint = Color.White,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }
    }

    // Dedicated interactive seekbar + transport controls right beneath the video
    Row(
      modifier = Modifier.fillMaxWidth(),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
      FilledIconButton(
        onClick = togglePlay,
        enabled = enabled && !previewError,
        colors =
          IconButtonDefaults.filledIconButtonColors(
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
          ),
        modifier = Modifier.size(40.dp).testTag("convert_video_play_button"),
      ) {
        Icon(
          imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
          contentDescription = stringResource(if (isPlaying) R.string.viewer_pause else R.string.viewer_play),
          modifier = Modifier.size(22.dp),
        )
      }

      Slider(
        value = displayedPos.toFloat().coerceIn(0f, maxDur.toFloat()),
        onValueChange = { value ->
          isScrubbing = true
          scrubPositionMs = value.toLong()
        },
        onValueChangeFinished = {
          exoPlayer?.seekTo(scrubPositionMs)
          currentPositionMs = scrubPositionMs
          isScrubbing = false
        },
        valueRange = 0f..maxDur.toFloat(),
        enabled = enabled && !previewError,
        colors =
          SliderDefaults.colors(
            thumbColor = colors.primary,
            activeTrackColor = colors.primary,
            inactiveTrackColor = colors.surfaceContainerHigh,
          ),
        modifier = Modifier.weight(1f).testTag("convert_video_seekbar"),
      )

      Text(
        text = "${formatDurationMs(displayedPos)} / ${formatDurationMs(durationMs)}",
        style = typography.labelSmall,
        fontFamily = LocusMonoFamily,
        color = colors.onSurfaceVariant,
      )
    }

    Text(
      text = stringResource(R.string.convert_preview_video_hint),
      style = typography.labelSmall,
      color = colors.onSurfaceVariant,
    )
  }
}

@Composable
private fun AudioConversionPreviewBody(
  item: StorageItem,
  enabled: Boolean,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val mediaKey = Triple(item.path, item.lastModifiedMillis ?: 0L, item.sizeBytes ?: 0L)
  val mediaUri = remember(mediaKey) { resolvePreviewUri(item) }

  var isPlaying by remember(mediaKey) { mutableStateOf(false) }
  var currentPositionMs by remember(mediaKey) { mutableLongStateOf(0L) }
  var durationMs by remember(mediaKey) { mutableLongStateOf(0L) }
  var isScrubbing by remember(mediaKey) { mutableStateOf(false) }
  var scrubPositionMs by remember(mediaKey) { mutableLongStateOf(0L) }
  var audioMeta by remember(mediaKey) { mutableStateOf(AudioPreviewMeta()) }
  var previewError by remember(mediaKey) { mutableStateOf(false) }

  LaunchedEffect(mediaKey) {
    val meta = withContext(Dispatchers.IO) { readAudioPreviewMeta(context, item, mediaUri) }
    audioMeta = meta
    if (meta.durationMs > 0L && durationMs <= 0L) {
      durationMs = meta.durationMs
    }
  }

  val exoPlayer =
    remember(mediaKey) {
      runCatching {
        ExoPlayer.Builder(context).build().apply {
          setMediaItem(MediaItem.fromUri(mediaUri))
          playWhenReady = false
          prepare()
        }
      }.getOrNull()
    }

  LaunchedEffect(exoPlayer, enabled) {
    if (!enabled && exoPlayer != null && exoPlayer.isPlaying) {
      exoPlayer.pause()
    }
  }

  DisposableEffect(exoPlayer) {
    val player = exoPlayer
    if (player == null) {
      previewError = true
      return@DisposableEffect onDispose {}
    }
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          val dur = player.duration
          if (dur > 0L) durationMs = dur
          if (playbackState == Player.STATE_ENDED) {
            isPlaying = false
            player.seekTo(0L)
            player.pause()
            currentPositionMs = 0L
          }
        }

        override fun onPlayerError(error: PlaybackException) {
          previewError = true
        }
      }
    player.addListener(listener)
    onDispose {
      player.removeListener(listener)
      runCatching { player.release() }
    }
  }

  DisposableEffect(lifecycleOwner, exoPlayer) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE) {
        exoPlayer?.pause()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(exoPlayer, isPlaying, isScrubbing) {
    val player = exoPlayer ?: return@LaunchedEffect
    while (true) {
      if (!isScrubbing) {
        currentPositionMs = player.currentPosition.coerceAtLeast(0L)
        val dur = player.duration
        if (dur > 0L) durationMs = dur
      }
      delay(150L)
    }
  }

  val maxDur = durationMs.coerceAtLeast(1L)
  val displayedPos = if (isScrubbing) scrubPositionMs else currentPositionMs.coerceIn(0L, maxDur)
  val progressFraction = (displayedPos.toFloat() / maxDur.toFloat()).coerceIn(0f, 1f)

  val artworkBitmap =
    remember(audioMeta.artworkBytes) {
      audioMeta.artworkBytes?.let { bytes ->
        runCatching { BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap() }.getOrNull()
      }
    }

  val togglePlay: () -> Unit = {
    if (enabled && exoPlayer != null && !previewError) {
      if (exoPlayer.isPlaying) {
        exoPlayer.pause()
      } else {
        AudioPlaybackService.stopPlayback(context)
        exoPlayer.play()
      }
    }
  }

  val seekDelta: (Long) -> Unit = { deltaMs ->
    if (enabled && exoPlayer != null && !previewError) {
      val upper = if (durationMs > 0L) durationMs else Long.MAX_VALUE
      val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, upper)
      exoPlayer.seekTo(target)
      currentPositionMs = target
    }
  }

  Surface(
    shape = RoundedCornerShape(14.dp),
    color = colors.surface,
    border = BorderStroke(0.5.dp, colors.outlineVariant.copy(alpha = 0.6f)),
    modifier = Modifier.fillMaxWidth().testTag("convert_audio_preview"),
  ) {
    Column(
      modifier =
        Modifier.fillMaxWidth()
          .background(
            Brush.verticalGradient(
              listOf(
                colors.primaryContainer.copy(alpha = 0.34f),
                colors.surface,
              ),
            ),
          )
          .padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
      ) {
        // Artwork or GraphicEq badge
        Surface(
          shape = RoundedCornerShape(12.dp),
          color = colors.primaryContainer,
          modifier = Modifier.size(52.dp),
        ) {
          if (artworkBitmap != null) {
            androidx.compose.foundation.Image(
              bitmap = artworkBitmap,
              contentDescription = item.displayName,
              contentScale = ContentScale.Crop,
              modifier = Modifier.fillMaxSize(),
            )
          } else {
            Box(contentAlignment = Alignment.Center) {
              Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(26.dp),
              )
            }
          }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
          Text(
            text = audioMeta.title ?: item.displayName,
            style = typography.titleSmall,
            color = colors.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
          val metaSubtitle =
            buildList {
              audioMeta.artist?.let { add(it) }
              item.extension?.uppercase(Locale.ROOT)?.let { add(it) }
              val sizeStr = FileFormatUtils.formatFileSize(item.sizeBytes)
              if (sizeStr.isNotBlank()) add(sizeStr)
            }.joinToString(" • ")
          Text(
            text = metaSubtitle.ifBlank { stringResource(R.string.convert_preview_audio_hint) },
            style = typography.bodySmall,
            color = colors.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }

        FilledIconButton(
          onClick = togglePlay,
          enabled = enabled && !previewError,
          colors =
            IconButtonDefaults.filledIconButtonColors(
              containerColor = colors.primary,
              contentColor = colors.onPrimary,
            ),
          modifier = Modifier.size(48.dp).testTag("convert_audio_play_button"),
        ) {
          Icon(
            imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
            contentDescription = stringResource(if (isPlaying) R.string.viewer_pause else R.string.viewer_play),
            modifier = Modifier.size(24.dp),
          )
        }
      }

      // Stylized decorative waveform progress strip
      val activeBarColor = colors.primary
      val inactiveBarColor = colors.outlineVariant.copy(alpha = 0.55f)
      Canvas(
        modifier = Modifier.fillMaxWidth().height(22.dp),
      ) {
        val barHeights =
          floatArrayOf(
            0.35f, 0.55f, 0.85f, 0.45f, 0.72f, 0.95f, 0.62f, 0.40f,
            0.78f, 0.52f, 0.90f, 0.68f, 0.44f, 0.82f, 0.60f, 0.36f,
            0.74f, 0.92f, 0.50f, 0.65f, 0.84f, 0.48f, 0.70f, 0.38f,
          )
        val count = barHeights.size
        val step = size.width / count.toFloat()
        val barWidth = (step * 0.56f).coerceAtLeast(3f)
        for (i in 0 until count) {
          val fraction = (i + 0.5f) / count.toFloat()
          val h = size.height * barHeights[i]
          val x = i * step + (step - barWidth) / 2f
          val y = (size.height - h) / 2f
          drawRoundRect(
            color = if (fraction <= progressFraction) activeBarColor else inactiveBarColor,
            topLeft = Offset(x, y),
            size = Size(barWidth, h),
            cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
          )
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
      ) {
        IconButton(
          onClick = { seekDelta(-10_000L) },
          enabled = enabled && !previewError,
          modifier = Modifier.size(36.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Replay10,
            contentDescription = stringResource(R.string.viewer_rewind_cd, 10),
            modifier = Modifier.size(20.dp),
          )
        }
        Slider(
          value = displayedPos.toFloat().coerceIn(0f, maxDur.toFloat()),
          onValueChange = { value ->
            isScrubbing = true
            scrubPositionMs = value.toLong()
          },
          onValueChangeFinished = {
            exoPlayer?.seekTo(scrubPositionMs)
            currentPositionMs = scrubPositionMs
            isScrubbing = false
          },
          valueRange = 0f..maxDur.toFloat(),
          enabled = enabled && !previewError,
          modifier = Modifier.weight(1f).testTag("convert_audio_seekbar"),
        )
        IconButton(
          onClick = { seekDelta(10_000L) },
          enabled = enabled && !previewError,
          modifier = Modifier.size(36.dp),
        ) {
          Icon(
            imageVector = Icons.Rounded.Forward10,
            contentDescription = stringResource(R.string.viewer_forward_cd, 10),
            modifier = Modifier.size(20.dp),
          )
        }
        Text(
          text = "${formatDurationMs(displayedPos)} / ${formatDurationMs(durationMs)}",
          style = typography.labelSmall,
          fontFamily = LocusMonoFamily,
          color = colors.onSurfaceVariant,
        )
      }
    }
  }
}

@Composable
private fun PdfConversionPreviewBody(item: StorageItem) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var pageCount by remember(item.path) { mutableStateOf<Int?>(null) }

  LaunchedEffect(item.path) {
    pageCount = withContext(Dispatchers.IO) { readPdfPageCount(context, item) }
  }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = colors.surface,
    modifier = Modifier.fillMaxWidth().testTag("convert_pdf_preview"),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(
        shape = RoundedCornerShape(10.dp),
        color = colors.primaryContainer,
        modifier = Modifier.size(44.dp),
      ) {
        Box(contentAlignment = Alignment.Center) {
          Icon(
            imageVector = Icons.Outlined.PictureAsPdf,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(22.dp),
          )
        }
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(
          text = item.displayName,
          style = typography.bodyMedium,
          color = colors.onSurface,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        val details =
          buildList {
            pageCount?.let { add(context.getString(R.string.convert_pdf_pages_format, it)) }
            val sz = FileFormatUtils.formatFileSize(item.sizeBytes)
            if (sz.isNotBlank()) add(sz)
          }.joinToString(" • ")
        if (details.isNotBlank()) {
          Text(
            text = details,
            style = typography.labelSmall,
            color = colors.onSurfaceVariant,
          )
        }
      }
    }
  }
}

@Composable
private fun TextConversionPreviewBody(item: StorageItem) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography
  var snippet by remember(item.path) { mutableStateOf<String?>(null) }
  var detectedCharset by remember(item.path) { mutableStateOf<String?>(null) }

  LaunchedEffect(item.path) {
    val result = withContext(Dispatchers.IO) { readTextPreviewSnippet(context, item) }
    snippet = result.first
    detectedCharset = result.second
  }

  Surface(
    shape = RoundedCornerShape(12.dp),
    color = colors.surface,
    modifier = Modifier.fillMaxWidth().testTag("convert_text_preview"),
  ) {
    Column(
      modifier = Modifier.fillMaxWidth().padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          Icon(
            imageVector = Icons.Outlined.Description,
            contentDescription = null,
            tint = colors.primary,
            modifier = Modifier.size(16.dp),
          )
          Text(
            text = item.extension?.uppercase(Locale.ROOT) ?: "TEXT",
            style = typography.labelSmall,
            fontFamily = LocusMonoFamily,
            color = colors.primary,
          )
        }
        detectedCharset?.let { cs ->
          Text(
            text = cs,
            style = typography.labelSmall,
            fontFamily = LocusMonoFamily,
            color = colors.onSurfaceVariant,
          )
        }
      }
      val previewText = snippet
      if (!previewText.isNullOrBlank()) {
        Text(
          text = previewText,
          style = typography.bodySmall,
          fontFamily = LocusMonoFamily,
          color = colors.onSurfaceVariant,
          maxLines = 4,
          overflow = TextOverflow.Ellipsis,
        )
      }
    }
  }
}

private data class VideoPreviewMeta(
  val durationMs: Long = 0L,
  val resolution: Pair<Int, Int>? = null,
)

private data class AudioPreviewMeta(
  val title: String? = null,
  val artist: String? = null,
  val durationMs: Long = 0L,
  val artworkBytes: ByteArray? = null,
)

private fun resolvePreviewUri(item: StorageItem): Uri {
  val targetPath = item.effectiveLocalPath
  return if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true)) {
    Uri.parse(targetPath)
  } else {
    Uri.fromFile(File(targetPath))
  }
}

private fun formatDurationMs(ms: Long): String {
  if (ms <= 0L) return "00:00"
  val totalSec = ms / 1000L
  val hours = totalSec / 3600L
  val mins = (totalSec % 3600L) / 60L
  val secs = totalSec % 60L
  return if (hours > 0L) {
    String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
  } else {
    String.format(Locale.US, "%02d:%02d", mins, secs)
  }
}

private fun readImageDimensions(context: Context, item: StorageItem): Pair<Int, Int>? {
  val targetPath = item.effectiveLocalPath
  return runCatching {
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true)) {
      context.contentResolver.openInputStream(Uri.parse(targetPath))?.use {
        BitmapFactory.decodeStream(it, null, opts)
      }
    } else {
      val f = File(targetPath)
      if (f.exists() && f.canRead()) {
        FileInputStream(f).use { BitmapFactory.decodeStream(it, null, opts) }
      }
    }
    if (opts.outWidth > 0 && opts.outHeight > 0) {
      opts.outWidth to opts.outHeight
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
      val source =
        if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true)) {
          ImageDecoder.createSource(context.contentResolver, Uri.parse(targetPath))
        } else {
          ImageDecoder.createSource(File(targetPath))
        }
      var size: Pair<Int, Int>? = null
      ImageDecoder.decodeBitmap(source) { _, info, _ ->
        size = info.size.width to info.size.height
      }.recycle()
      size
    } else {
      null
    }
  }.getOrNull()
}

private fun readVideoPreviewMeta(
  context: Context,
  item: StorageItem,
  mediaUri: Uri,
): VideoPreviewMeta {
  val retriever = MediaMetadataRetriever()
  val targetPath = item.effectiveLocalPath
  return try {
    if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true)) {
      retriever.setDataSource(context, mediaUri)
    } else {
      retriever.setDataSource(targetPath)
    }
    val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    val w = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
    val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
    val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
    val res =
      if (w > 0 && h > 0) {
        if (rot == 90 || rot == 270) h to w else w to h
      } else {
        null
      }
    VideoPreviewMeta(durationMs = dur, resolution = res)
  } catch (_: Exception) {
    VideoPreviewMeta()
  } finally {
    runCatching { retriever.release() }
  }
}

private fun readAudioPreviewMeta(
  context: Context,
  item: StorageItem,
  mediaUri: Uri,
): AudioPreviewMeta {
  val retriever = MediaMetadataRetriever()
  val targetPath = item.effectiveLocalPath
  return try {
    if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true)) {
      retriever.setDataSource(context, mediaUri)
    } else {
      retriever.setDataSource(targetPath)
    }
    val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
    val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.takeIf { it.isNotBlank() }
    val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
    val art = retriever.embeddedPicture
    AudioPreviewMeta(title = title, artist = artist, durationMs = dur, artworkBytes = art)
  } catch (_: Exception) {
    AudioPreviewMeta()
  } finally {
    runCatching { retriever.release() }
  }
}

private fun readPdfPageCount(context: Context, item: StorageItem): Int? {
  val targetPath = item.effectiveLocalPath
  return runCatching {
    val pfd =
      if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true)) {
        context.contentResolver.openFileDescriptor(Uri.parse(targetPath), "r")
      } else {
        val f = File(targetPath)
        if (f.exists() && f.canRead()) ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY) else null
      } ?: return null
    pfd.use { descriptor ->
      PdfRenderer(descriptor).use { renderer -> renderer.pageCount }
    }
  }.getOrNull()
}

private fun readTextPreviewSnippet(context: Context, item: StorageItem): Pair<String?, String?> {
  val targetPath = item.effectiveLocalPath
  return runCatching {
    val stream =
      if (item.isSaf || targetPath.startsWith("content://", ignoreCase = true)) {
        context.contentResolver.openInputStream(Uri.parse(targetPath))
      } else {
        val f = File(targetPath)
        if (f.exists() && f.canRead()) FileInputStream(f) else null
      } ?: return null to null
    val bytes =
      stream.use { input ->
        val buf = ByteArray(4096)
        val n = input.read(buf)
        if (n <= 0) ByteArray(0) else buf.copyOf(n)
      }
    if (bytes.isEmpty()) return "" to "UTF-8"
    val (decoded, charsetName) = TextEncodingUtils.detectCharsetAndDecode(bytes)
    val lines = decoded.lines().take(5).joinToString("\n").trim()
    lines to charsetName
  }.getOrDefault(null to null)
}
