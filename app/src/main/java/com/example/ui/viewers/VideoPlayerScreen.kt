package com.example.ui.viewers

import android.app.Activity
import android.content.pm.ActivityInfo
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.example.R
import com.example.data.FileFormatUtils
import com.example.data.FileOpener
import com.example.data.StorageItem
import com.example.ui.theme.LocusMonoFamily
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun VideoPlayerScreen(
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

  var isFullscreen by remember { mutableStateOf(false) }
  var showControls by remember { mutableStateOf(true) }
  var isPlaying by remember { mutableStateOf(false) }
  var isBuffering by remember { mutableStateOf(true) }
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
          isBuffering = playbackState == Player.STATE_BUFFERING
          val dur = exoPlayer.duration
          if (dur > 0L) durationMs = dur
        }

        override fun onPlayerError(error: PlaybackException) {
          isBuffering = false
          errorMessage = error.localizedMessage ?: "再生エラーが発生しました"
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

  // Handle fullscreen immersive mode cleanly
  DisposableEffect(isFullscreen) {
    val activity = context as? Activity
    val window = activity?.window
    if (activity != null && window != null) {
      val controller = WindowCompat.getInsetsController(window, window.decorView)
      if (isFullscreen) {
        controller.systemBarsBehavior =
          WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
      } else {
        controller.show(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      }
    }
    onDispose {
      if (activity != null && window != null) {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.show(WindowInsetsCompat.Type.systemBars())
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      }
    }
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
    hideTopBar = isFullscreen,
    onBack = {
      if (isFullscreen) isFullscreen = false else onBack()
    },
    onOpenExternal = { onOpenExternal(item) },
    onViewDetails = { onViewDetails(item) },
    onShare = { onShare(item) },
  ) { modifier ->
    Box(
      modifier =
        modifier
          .background(Color.Black)
          .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
          ) { showControls = !showControls }
          .testTag("video_player_root"),
    ) {
      if (errorMessage != null) {
        Column(
          modifier = Modifier.align(Alignment.Center).padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Text(
            text = stringResource(R.string.viewer_media_error, errorMessage.orEmpty()),
            style = typography.bodyMedium,
            color = Color.White,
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
        AndroidView(
          factory = { ctx ->
            PlayerView(ctx).apply {
              useController = false
              keepScreenOn = true
              player = exoPlayer
            }
          },
          update = { view -> view.player = exoPlayer },
          modifier = Modifier.fillMaxSize(),
        )

        if (isBuffering) {
          CircularProgressIndicator(
            color = colors.primary,
            modifier = Modifier.align(Alignment.Center),
          )
        }

        AnimatedVisibility(
          visible = showControls,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier.align(Alignment.Center),
        ) {
          Surface(
            color = Color.Black.copy(alpha = 0.55f),
            shape = CircleShape,
            modifier = Modifier.size(64.dp),
          ) {
            IconButton(
              onClick = {
                if (exoPlayer.isPlaying) {
                  exoPlayer.pause()
                } else {
                  if (exoPlayer.playbackState == Player.STATE_ENDED) exoPlayer.seekTo(0L)
                  exoPlayer.play()
                }
              },
              modifier = Modifier.fillMaxSize().testTag("video_play_pause_button"),
            ) {
              Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription =
                  stringResource(if (isPlaying) R.string.viewer_pause else R.string.viewer_play),
                tint = Color.White,
                modifier = Modifier.size(34.dp),
              )
            }
          }
        }

        AnimatedVisibility(
          visible = showControls,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
          Surface(
            color = Color.Black.copy(alpha = 0.65f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier =
                Modifier.fillMaxWidth()
                  .then(if (isFullscreen) Modifier.navigationBarsPadding() else Modifier)
                  .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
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
                colors =
                  SliderDefaults.colors(
                    thumbColor = colors.primary,
                    activeTrackColor = colors.primary,
                    inactiveTrackColor = Color.White.copy(alpha = 0.3f),
                  ),
                modifier = Modifier.fillMaxWidth().testTag("video_seek_slider"),
              )

              Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = "${formatMediaTime(activePos)} / ${formatMediaTime(durationMs)}",
                  style = typography.labelMedium.copy(fontFamily = LocusMonoFamily),
                  color = Color.White,
                  modifier = Modifier.weight(1f),
                )

                IconButton(
                  onClick = { isFullscreen = !isFullscreen },
                  modifier =
                    Modifier.minimumInteractiveComponentSize().testTag("video_fullscreen_button"),
                ) {
                  Icon(
                    imageVector =
                      if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                    contentDescription =
                      stringResource(
                        if (isFullscreen) {
                          R.string.viewer_fullscreen_exit
                        } else {
                          R.string.viewer_fullscreen_enter
                        },
                      ),
                    tint = Color.White,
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

internal fun formatMediaTime(millis: Long): String {
  val totalSeconds = (millis.coerceAtLeast(0L)) / 1000L
  val hours = totalSeconds / 3600L
  val minutes = (totalSeconds % 3600L) / 60L
  val seconds = totalSeconds % 60L
  return if (hours > 0L) {
    String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
  } else {
    String.format(Locale.US, "%02d:%02d", minutes, seconds)
  }
}
