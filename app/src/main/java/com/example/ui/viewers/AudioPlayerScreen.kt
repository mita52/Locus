package com.example.ui.viewers

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material3.Button
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.FileOpener
import com.example.data.StorageItem
import com.example.media.AudioPlaybackService
import com.example.media.AudioPlaybackStateHolder
import com.example.ui.theme.LocusMonoFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private data class AudioTrackTagInfo(
  val title: String? = null,
  val artist: String? = null,
  val album: String? = null,
  val artworkBytes: ByteArray? = null,
)

@Composable
fun AudioPlayerScreen(
  item: StorageItem,
  isActive: Boolean = true,
  onBack: () -> Unit,
  onOpenExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShare: (StorageItem) -> Unit,
) {
  val context = LocalContext.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var isPlaying by remember { mutableStateOf(false) }
  var currentPositionMs by remember(item.path) { mutableLongStateOf(0L) }
  var durationMs by rememberSaveable(item.path) { mutableLongStateOf(0L) }
  var isScrubbing by remember { mutableStateOf(false) }
  var scrubPositionMs by remember { mutableLongStateOf(0L) }
  var errorMessage by remember { mutableStateOf<String?>(null) }
  var trackTags by remember(item.path) { mutableStateOf<AudioTrackTagInfo?>(null) }
  var controller by remember { mutableStateOf<MediaController?>(null) }
  var notificationAsked by rememberSaveable { mutableStateOf(false) }

  val notificationPermissionLauncher =
    rememberLauncherForActivityResult(
      contract = ActivityResultContracts.RequestPermission(),
    ) {}

  LaunchedEffect(Unit) {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !notificationAsked) {
      notificationAsked = true
      val granted =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
          PackageManager.PERMISSION_GRANTED
      if (!granted) {
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
      }
    }
  }

  val mediaUri = remember(item.path, item.localCachePath) { FileOpener.resolveInternalPlaybackUri(item) }

  LaunchedEffect(item.path) {
    trackTags = withContext(Dispatchers.IO) { extractAudioTrackTags(context, item, mediaUri) }
  }

  val controllerFuture =
    remember(context.applicationContext) {
      val sessionToken =
        SessionToken(
          context.applicationContext,
          ComponentName(context.applicationContext, AudioPlaybackService::class.java),
        )
      MediaController.Builder(context.applicationContext, sessionToken).buildAsync()
    }

  DisposableEffect(controllerFuture) {
    var attachedController: MediaController? = null
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          val mc = attachedController ?: return
          val dur = mc.duration
          if (dur > 0L) durationMs = dur
        }

        override fun onPlayerError(error: PlaybackException) {
          errorMessage = error.localizedMessage ?: "音声を再生できませんでした"
        }
      }

    controllerFuture.addListener(
      {
        runCatching { controllerFuture.get() }
          .onSuccess { mc ->
            attachedController = mc
            controller = mc
            mc.addListener(listener)
            isPlaying = mc.isPlaying
            val pos = mc.currentPosition.coerceAtLeast(0L)
            if (mc.currentMediaItem?.mediaId == item.path && mc.playbackState != Player.STATE_IDLE) {
              currentPositionMs = pos
              val dur = mc.duration
              if (dur > 0L) durationMs = dur
            }
          }
          .onFailure { err ->
            errorMessage = err.localizedMessage ?: "再生サービスに接続できませんでした"
          }
      },
      ContextCompat.getMainExecutor(context),
    )

    onDispose {
      attachedController?.removeListener(listener)
      controller = null
      MediaController.releaseFuture(controllerFuture)
    }
  }

  // Load track into AudioPlaybackService when controller & tags are ready, without interrupting same active track.
  LaunchedEffect(controller, trackTags, item.path) {
    val mc = controller ?: return@LaunchedEffect
    val tags = trackTags ?: return@LaunchedEffect

    val alreadyLoaded =
      mc.currentMediaItem?.mediaId == item.path && mc.playbackState != Player.STATE_IDLE
    if (alreadyLoaded) {
      isPlaying = mc.isPlaying
      currentPositionMs = mc.currentPosition.coerceAtLeast(0L)
      val dur = mc.duration
      if (dur > 0L) durationMs = dur
      AudioPlaybackStateHolder.setActiveTrack(
        item = item,
        title = tags.title ?: item.displayName,
        artist = tags.artist,
        album = tags.album,
        isPlaying = mc.isPlaying,
      )
      return@LaunchedEffect
    }

    val resolvedTitle = tags.title ?: item.displayName
    val metadataBuilder =
      MediaMetadata.Builder()
        .setTitle(resolvedTitle)
        .apply {
          tags.artist?.let { setArtist(it) }
          tags.album?.let { setAlbumTitle(it) }
          tags.artworkBytes?.let { setArtworkData(it, MediaMetadata.PICTURE_TYPE_FRONT_COVER) }
        }
    val mediaItem =
      MediaItem.Builder()
        .setMediaId(item.path)
        .setUri(mediaUri)
        .setMediaMetadata(metadataBuilder.build())
        .build()

    mc.setMediaItem(mediaItem)
    mc.prepare()
    mc.playWhenReady = true
    mc.play()
    AudioPlaybackStateHolder.setActiveTrack(
      item = item,
      title = resolvedTitle,
      artist = tags.artist,
      album = tags.album,
      isPlaying = true,
    )
  }

  LaunchedEffect(controller, isPlaying, isScrubbing) {
    val mc = controller ?: return@LaunchedEffect
    while (true) {
      if (!isScrubbing) {
        val pos = mc.currentPosition.coerceAtLeast(0L)
        currentPositionMs = pos
        val dur = mc.duration
        if (dur > 0L) durationMs = dur
      }
      delay(250L)
    }
  }

  val handleBack = {
    val mc = controller
    if (mc == null || (!mc.isPlaying && !mc.playWhenReady)) {
      AudioPlaybackService.stopPlayback(context)
    }
    onBack()
  }

  ViewerScaffold(
    title = item.displayName,
    subtitle = FileFormatUtils.formatFileSize(item.sizeBytes),
    backHandlerEnabled = isActive,
    onBack = handleBack,
    onOpenExternal = {
      AudioPlaybackService.stopPlayback(context)
      onOpenExternal(item)
    },
    onViewDetails = { onViewDetails(item) },
    onShare = { onShare(item) },
  ) { modifier ->
    Box(
      modifier = modifier.background(colors.background).padding(24.dp).testTag("audio_player_root"),
      contentAlignment = Alignment.Center,
    ) {
      if (errorMessage != null) {
        Column(
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
          Text(
            text = stringResource(R.string.viewer_media_error, errorMessage.orEmpty()),
            style = typography.bodyMedium,
            color = colors.error,
            textAlign = TextAlign.Center,
          )
          Button(
            onClick = {
              AudioPlaybackService.stopPlayback(context)
              onOpenExternal(item)
            },
            shape = RoundedCornerShape(12.dp),
          ) {
            Text(stringResource(R.string.viewer_unsupported_open_external))
          }
        }
      } else {
        Surface(
          color = colors.surfaceContainerLow,
          shape = RoundedCornerShape(24.dp),
          border = BorderStroke(0.5.dp, colors.outlineVariant),
          modifier = Modifier.fillMaxWidth().widthIn(max = 460.dp),
        ) {
          Column(
            modifier = Modifier.fillMaxWidth().padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
          ) {
            Box(
              modifier =
                Modifier.size(112.dp)
                  .clip(RoundedCornerShape(28.dp))
                  .background(colors.primaryContainer),
              contentAlignment = Alignment.Center,
            ) {
              Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(54.dp),
              )
            }

            Spacer(modifier = Modifier.height(22.dp))

            Text(
              text = trackTags?.title ?: item.displayName,
              style = typography.titleMedium,
              color = colors.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
            )

            val subtitleMeta =
              listOfNotNull(trackTags?.artist, trackTags?.album).joinToString(" • ")
            if (subtitleMeta.isNotBlank()) {
              Spacer(modifier = Modifier.height(4.dp))
              Text(
                text = subtitleMeta,
                style = typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
              )
            }

            Spacer(modifier = Modifier.height(6.dp))

            val badgeText =
              listOfNotNull(
                item.extension?.uppercase(),
                FileFormatUtils.formatFileSize(item.sizeBytes),
              ).joinToString(" • ")
            Text(
              text = badgeText,
              style = typography.labelMedium,
              color = colors.onSurfaceVariant,
            )

            Spacer(modifier = Modifier.height(8.dp))

            Surface(
              color = colors.primaryContainer.copy(alpha = 0.65f),
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = stringResource(R.string.audio_background_active),
                style = typography.labelSmall,
                color = colors.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }

            Spacer(modifier = Modifier.height(20.dp))

            val activePos = if (isScrubbing) scrubPositionMs else currentPositionMs
            val maxDur = durationMs.coerceAtLeast(1L)

            Slider(
              value = activePos.toFloat().coerceIn(0f, maxDur.toFloat()),
              onValueChange = { value ->
                isScrubbing = true
                scrubPositionMs = value.toLong()
              },
              onValueChangeFinished = {
                controller?.seekTo(scrubPositionMs)
                currentPositionMs = scrubPositionMs
                isScrubbing = false
              },
              enabled = controller != null,
              valueRange = 0f..maxDur.toFloat(),
              modifier = Modifier.fillMaxWidth().testTag("audio_seek_slider"),
            )

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
            ) {
              Text(
                text = formatMediaTime(activePos),
                style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
                color = colors.onSurfaceVariant,
              )
              Text(
                text = formatMediaTime(durationMs),
                style = typography.labelSmall.copy(fontFamily = LocusMonoFamily),
                color = colors.onSurfaceVariant,
              )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Row(
              horizontalArrangement = Arrangement.spacedBy(20.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              IconButton(
                onClick = {
                  val mc = controller ?: return@IconButton
                  mc.seekTo((mc.currentPosition - 10_000L).coerceAtLeast(0L))
                },
                enabled = controller != null,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("audio_replay_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Replay10,
                  contentDescription = null,
                  tint = colors.onSurface,
                  modifier = Modifier.size(30.dp),
                )
              }

              FilledIconButton(
                onClick = {
                  val mc = controller ?: return@FilledIconButton
                  if (mc.isPlaying) {
                    mc.pause()
                  } else {
                    if (mc.playbackState == Player.STATE_ENDED) mc.seekTo(0L)
                    mc.play()
                  }
                },
                enabled = controller != null,
                shape = CircleShape,
                colors =
                  IconButtonDefaults.filledIconButtonColors(
                    containerColor = colors.primary,
                    contentColor = colors.onPrimary,
                  ),
                modifier = Modifier.size(64.dp).testTag("audio_play_pause_button"),
              ) {
                Icon(
                  imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                  contentDescription =
                    stringResource(if (isPlaying) R.string.viewer_pause else R.string.viewer_play),
                  modifier = Modifier.size(34.dp),
                )
              }

              IconButton(
                onClick = {
                  val mc = controller ?: return@IconButton
                  val target = mc.currentPosition + 10_000L
                  val clamped = if (durationMs > 0L) target.coerceAtMost(durationMs) else target
                  mc.seekTo(clamped)
                },
                enabled = controller != null,
                modifier = Modifier.minimumInteractiveComponentSize().testTag("audio_forward_button"),
              ) {
                Icon(
                  imageVector = Icons.Rounded.Forward10,
                  contentDescription = null,
                  tint = colors.onSurface,
                  modifier = Modifier.size(30.dp),
                )
              }
            }
          }
        }
      }
    }
  }
}

private fun extractAudioTrackTags(
  context: Context,
  item: StorageItem,
  mediaUri: Uri,
): AudioTrackTagInfo {
  val retriever = MediaMetadataRetriever()
  return try {
    if (item.isSaf) {
      retriever.setDataSource(context, mediaUri)
    } else {
      retriever.setDataSource(item.effectiveLocalPath)
    }
    AudioTrackTagInfo(
      title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()?.takeIf { it.isNotEmpty() },
      artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim()?.takeIf { it.isNotEmpty() },
      album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim()?.takeIf { it.isNotEmpty() },
      artworkBytes = retriever.embeddedPicture,
    )
  } catch (_: Exception) {
    AudioTrackTagInfo()
  } finally {
    runCatching { retriever.release() }
  }
}
