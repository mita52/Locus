package com.example.ui.viewers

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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.FileOpener
import com.example.data.StorageItem
import com.example.ui.theme.LocusMonoFamily
import kotlinx.coroutines.delay

@Composable
fun AudioPlayerScreen(
  item: StorageItem,
  onBack: () -> Unit,
  onOpenExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShare: (StorageItem) -> Unit,
) {
  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  var isPlaying by remember { mutableStateOf(false) }
  var currentPositionMs by remember { mutableLongStateOf(0L) }
  var durationMs by remember { mutableLongStateOf(0L) }
  var isScrubbing by remember { mutableStateOf(false) }
  var scrubPositionMs by remember { mutableLongStateOf(0L) }
  var errorMessage by remember { mutableStateOf<String?>(null) }

  val mediaUri = remember(item.path) { FileOpener.resolveInternalPlaybackUri(item) }

  val exoPlayer = remember(item.path) {
    ExoPlayer.Builder(context).build().apply {
      setMediaItem(MediaItem.fromUri(mediaUri))
      prepare()
      playWhenReady = true
    }
  }

  DisposableEffect(exoPlayer) {
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
          val dur = exoPlayer.duration
          if (dur > 0L) durationMs = dur
        }

        override fun onPlayerError(error: PlaybackException) {
          errorMessage = error.localizedMessage ?: "音声を再生できませんでした"
        }
      }
    exoPlayer.addListener(listener)
    onDispose {
      exoPlayer.removeListener(listener)
      exoPlayer.release()
    }
  }

  DisposableEffect(lifecycleOwner, exoPlayer) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE) {
        exoPlayer.pause()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  LaunchedEffect(exoPlayer, isPlaying, isScrubbing) {
    while (true) {
      if (!isScrubbing) {
        currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        val dur = exoPlayer.duration
        if (dur > 0L) durationMs = dur
      }
      delay(250L)
    }
  }

  ViewerScaffold(
    title = item.displayName,
    subtitle = FileFormatUtils.formatFileSize(item.sizeBytes),
    onBack = onBack,
    onOpenExternal = { onOpenExternal(item) },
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
            onClick = { onOpenExternal(item) },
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
              text = item.displayName,
              style = typography.titleMedium,
              color = colors.onSurface,
              maxLines = 2,
              overflow = TextOverflow.Ellipsis,
              textAlign = TextAlign.Center,
            )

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

            Spacer(modifier = Modifier.height(24.dp))

            val activePos = if (isScrubbing) scrubPositionMs else currentPositionMs
            val maxDur = durationMs.coerceAtLeast(1L)

            Slider(
              value = activePos.toFloat().coerceIn(0f, maxDur.toFloat()),
              onValueChange = { value ->
                isScrubbing = true
                scrubPositionMs = value.toLong()
              },
              onValueChangeFinished = {
                exoPlayer.seekTo(scrubPositionMs)
                currentPositionMs = scrubPositionMs
                isScrubbing = false
              },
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
                  exoPlayer.seekTo((exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L))
                },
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
                  if (exoPlayer.isPlaying) {
                    exoPlayer.pause()
                  } else {
                    if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0L)
                    exoPlayer.play()
                  }
                },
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
                  val target = exoPlayer.currentPosition + 10_000L
                  val clamped = if (durationMs > 0L) target.coerceAtMost(durationMs) else target
                  exoPlayer.seekTo(clamped)
                },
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
