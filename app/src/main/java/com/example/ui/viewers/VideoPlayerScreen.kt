package com.example.ui.viewers

import android.app.Activity
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.data.AppSettings
import com.example.data.FileFormatUtils
import com.example.data.FileOpener
import com.example.data.StorageItem
import com.example.data.VideoOrientationMode
import com.example.data.VideoQualityPreset
import com.example.media.AudioPlaybackService
import com.example.ui.theme.LocusMonoFamily
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
fun VideoPlayerScreen(
  item: StorageItem,
  appSettings: AppSettings = AppSettings(),
  isActive: Boolean = true,
  onToggleLoopSetting: (Boolean) -> Unit = {},
  onBack: () -> Unit,
  onOpenExternal: (StorageItem) -> Unit,
  onViewDetails: (StorageItem) -> Unit,
  onShare: (StorageItem) -> Unit,
  onEdit: (StorageItem) -> Unit = {},
) {
  val context = LocalContext.current
  val configuration = LocalConfiguration.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val colors = MaterialTheme.colorScheme
  val typography = MaterialTheme.typography

  val seekStepSeconds =
    appSettings.videoSeekSeconds.takeIf { it > 0 } ?: AppSettings.DEFAULT_VIDEO_SEEK_SECONDS

  val itemContentKey = Triple(item.path, item.lastModifiedMillis ?: 0L, item.sizeBytes ?: 0L)
  var isFullscreen by rememberSaveable(item.path) { mutableStateOf(false) }
  var manualOrientationName by rememberSaveable(item.path) { mutableStateOf<String?>(null) }
  val manualOrientationOverride =
    manualOrientationName?.let { raw ->
      runCatching { VideoOrientationMode.valueOf(raw) }.getOrNull()
    }

  var showControls by remember { mutableStateOf(true) }
  var isPlaying by remember { mutableStateOf(false) }
  var shouldResumeAfterRecreate by rememberSaveable(itemContentKey) { mutableStateOf(false) }
  var isBuffering by remember { mutableStateOf(true) }
  var savedPositionMs by rememberSaveable(itemContentKey) { mutableLongStateOf(0L) }
  var currentPositionMs by remember(itemContentKey) { mutableLongStateOf(savedPositionMs) }
  var durationMs by rememberSaveable(itemContentKey) { mutableLongStateOf(0L) }
  var isScrubbing by remember { mutableStateOf(false) }
  var scrubPositionMs by remember { mutableLongStateOf(0L) }
  var errorMessage by remember { mutableStateOf<String?>(null) }

  var playbackSpeed by rememberSaveable(item.path) { mutableFloatStateOf(1.0f) }
  var speedMenuExpanded by remember { mutableStateOf(false) }
  var isLoopEnabled by rememberSaveable(item.path) { mutableStateOf(appSettings.videoLoopEnabled) }

  var containerWidthPx by remember { mutableFloatStateOf(0f) }
  var seekFeedbackVisible by remember { mutableStateOf(false) }
  var seekFeedbackIsBackward by remember { mutableStateOf(false) }
  var seekFeedbackSeconds by remember { mutableIntStateOf(0) }
  var seekFeedbackEventId by remember { mutableIntStateOf(0) }

  LaunchedEffect(itemContentKey) {
    AudioPlaybackService.stopPlayback(context)
  }

  LaunchedEffect(appSettings.videoLoopEnabled) {
    isLoopEnabled = appSettings.videoLoopEnabled
  }

  val mediaUri = remember(itemContentKey) { FileOpener.resolveInternalPlaybackUri(item) }

  val exoPlayer = remember(itemContentKey) {
    ExoPlayer.Builder(context).build().apply {
      setMediaItem(MediaItem.fromUri(mediaUri))
      if (savedPositionMs > 0L) {
        seekTo(savedPositionMs)
      }
      playWhenReady = shouldResumeAfterRecreate
      prepare()
    }
  }

  val seekBySeconds: (Int, Boolean) -> Unit = { deltaSeconds, showOverlay ->
    val targetMs =
      computeSeekTargetMs(
        currentPosMs = exoPlayer.currentPosition.coerceAtLeast(0L),
        deltaMs = deltaSeconds * 1000L,
        durationMs = durationMs,
      )
    exoPlayer.seekTo(targetMs)
    currentPositionMs = targetMs
    savedPositionMs = targetMs
    if (showOverlay) {
      val backward = deltaSeconds < 0
      val absSeconds = kotlin.math.abs(deltaSeconds)
      seekFeedbackSeconds =
        if (seekFeedbackVisible && seekFeedbackIsBackward == backward) {
          seekFeedbackSeconds + absSeconds
        } else {
          absSeconds
        }
      seekFeedbackIsBackward = backward
      seekFeedbackVisible = true
      seekFeedbackEventId++
    }
  }

  LaunchedEffect(seekFeedbackEventId) {
    if (seekFeedbackEventId > 0) {
      delay(750L)
      seekFeedbackVisible = false
    }
  }

  LaunchedEffect(exoPlayer, playbackSpeed) {
    exoPlayer.setPlaybackSpeed(playbackSpeed)
  }

  LaunchedEffect(exoPlayer, isLoopEnabled) {
    exoPlayer.repeatMode =
      if (isLoopEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
  }

  LaunchedEffect(exoPlayer, appSettings.videoQuality) {
    applyVideoQualityPreset(exoPlayer, appSettings.videoQuality)
  }

  LaunchedEffect(exoPlayer, isActive) {
    if (!isActive) {
      savedPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
      exoPlayer.pause()
    }
  }

  DisposableEffect(exoPlayer) {
    val listener =
      object : Player.Listener {
        override fun onIsPlayingChanged(playing: Boolean) {
          isPlaying = playing
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
          shouldResumeAfterRecreate = playWhenReady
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
      savedPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
      exoPlayer.removeListener(listener)
      exoPlayer.release()
    }
  }

  DisposableEffect(lifecycleOwner, exoPlayer) {
    val observer = LifecycleEventObserver { _, event ->
      if (event == Lifecycle.Event.ON_PAUSE) {
        savedPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        exoPlayer.pause()
      }
    }
    lifecycleOwner.lifecycle.addObserver(observer)
    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
  }

  val effectiveOrientation =
    manualOrientationOverride
      ?: when {
        appSettings.videoOrientationMode != VideoOrientationMode.AUTO ->
          appSettings.videoOrientationMode
        isFullscreen -> VideoOrientationMode.LANDSCAPE
        else -> VideoOrientationMode.AUTO
      }

  // Apply system bars & requested orientation without flickering back to UNSPECIFIED on toggles
  LaunchedEffect(isActive, isFullscreen, effectiveOrientation) {
    val activity = context as? Activity ?: return@LaunchedEffect
    val window = activity.window ?: return@LaunchedEffect
    val controller = WindowCompat.getInsetsController(window, window.decorView)
    if (!isActive) {
      controller.show(WindowInsetsCompat.Type.systemBars())
      activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      return@LaunchedEffect
    }
    if (isFullscreen) {
      controller.systemBarsBehavior =
        WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
      controller.hide(WindowInsetsCompat.Type.systemBars())
    } else {
      controller.show(WindowInsetsCompat.Type.systemBars())
    }
    val desiredOrientation =
      when (effectiveOrientation) {
        VideoOrientationMode.AUTO -> ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        VideoOrientationMode.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        VideoOrientationMode.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
      }
    if (activity.requestedOrientation != desiredOrientation) {
      activity.requestedOrientation = desiredOrientation
    }
  }

  // Restore orientation and system bars only when truly leaving VideoPlayerScreen
  DisposableEffect(Unit) {
    val activity = context as? Activity
    onDispose {
      if (activity != null) {
        val window = activity.window
        if (window != null) {
          WindowCompat.getInsetsController(window, window.decorView)
            .show(WindowInsetsCompat.Type.systemBars())
        }
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
      }
    }
  }

  LaunchedEffect(exoPlayer, isPlaying, isScrubbing) {
    while (true) {
      if (!isScrubbing) {
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        currentPositionMs = pos
        savedPositionMs = pos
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
    backHandlerEnabled = isActive,
    onBack = {
      if (isFullscreen) isFullscreen = false else onBack()
    },
    onOpenExternal = { onOpenExternal(item) },
    onViewDetails = { onViewDetails(item) },
    onShare = { onShare(item) },
    extraActions = {
      IconButton(
        onClick = { onEdit(item) },
        modifier = Modifier.minimumInteractiveComponentSize().testTag("video_edit_button"),
      ) {
        Icon(
          imageVector = Icons.Rounded.Edit,
          contentDescription = stringResource(R.string.action_edit),
        )
      }
    },
  ) { modifier ->
    Box(
      modifier =
        modifier
          .background(Color.Black)
          .onSizeChanged { containerWidthPx = it.width.toFloat() }
          .pointerInput(seekStepSeconds, errorMessage) {
            detectTapGestures(
              onTap = { showControls = !showControls },
              onDoubleTap = { offset ->
                if (errorMessage != null) return@detectTapGestures
                val isLeft = offset.x < (containerWidthPx / 2f)
                val delta = if (isLeft) -seekStepSeconds else seekStepSeconds
                seekBySeconds(delta, true)
              },
            )
          }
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
            (android.view.LayoutInflater.from(ctx).inflate(R.layout.view_texture_player, null) as PlayerView).apply {
              useController = false
              keepScreenOn = true
              player = if (isActive) exoPlayer else null
            }
          },
          update = { view ->
            val target = if (isActive) exoPlayer else null
            if (view.player !== target) {
              view.player = target
            }
          },
          onRelease = { view ->
            view.player = null
          },
          modifier = Modifier.fillMaxSize(),
        )

        if (isBuffering) {
          CircularProgressIndicator(
            color = colors.primary,
            modifier = Modifier.align(Alignment.Center),
          )
        }

        // Double-tap seek visual feedback (Left = Rewind, Right = Forward)
        AnimatedVisibility(
          visible = seekFeedbackVisible && seekFeedbackIsBackward,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier.align(Alignment.CenterStart).padding(start = 28.dp),
        ) {
          SeekFeedbackOverlay(
            isBackward = true,
            seconds = seekFeedbackSeconds,
          )
        }

        AnimatedVisibility(
          visible = seekFeedbackVisible && !seekFeedbackIsBackward,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier.align(Alignment.CenterEnd).padding(end = 28.dp),
        ) {
          SeekFeedbackOverlay(
            isBackward = false,
            seconds = seekFeedbackSeconds,
          )
        }

        // Center Play / Pause button
        AnimatedVisibility(
          visible = showControls && !isBuffering,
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
                  shouldResumeAfterRecreate = false
                  exoPlayer.pause()
                } else {
                  shouldResumeAfterRecreate = true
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

        // Bottom control overlay: Time + SeekBar + Controls Row
        AnimatedVisibility(
          visible = showControls,
          enter = fadeIn(),
          exit = fadeOut(),
          modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
        ) {
          Surface(
            color = Color.Black.copy(alpha = 0.68f),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Column(
              modifier =
                Modifier.fillMaxWidth()
                  .then(if (isFullscreen) Modifier.navigationBarsPadding() else Modifier)
                  .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
              val activePos = if (isScrubbing) scrubPositionMs else currentPositionMs
              val maxDur = durationMs.coerceAtLeast(1L)

              Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = formatMediaTime(activePos),
                  style = typography.labelMedium.copy(fontFamily = LocusMonoFamily),
                  color = Color.White,
                )
                Text(
                  text = formatMediaTime(durationMs),
                  style = typography.labelMedium.copy(fontFamily = LocusMonoFamily),
                  color = Color.White.copy(alpha = 0.78f),
                )
              }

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

              BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                val minWidth = maxWidth
                Row(
                  modifier =
                    Modifier.horizontalScroll(rememberScrollState())
                      .widthIn(min = minWidth),
                  horizontalArrangement = Arrangement.SpaceBetween,
                  verticalAlignment = Alignment.CenterVertically,
                ) {
                  // Left group: Rewind & Forward buttons below the seek bar
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                  ) {
                    SeekStepButton(
                      isBackward = true,
                      seconds = seekStepSeconds,
                      onClick = { seekBySeconds(-seekStepSeconds, false) },
                      modifier = Modifier.testTag("video_rewind_button"),
                    )
                    SeekStepButton(
                      isBackward = false,
                      seconds = seekStepSeconds,
                      onClick = { seekBySeconds(seekStepSeconds, false) },
                      modifier = Modifier.testTag("video_forward_button"),
                    )
                  }

                  // Right group: Loop, Playback Speed, Rotation, Fullscreen
                  Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                  ) {
                    // Loop toggle button
                    IconButton(
                      onClick = {
                        val next = !isLoopEnabled
                        isLoopEnabled = next
                        onToggleLoopSetting(next)
                      },
                      modifier =
                        Modifier.minimumInteractiveComponentSize().testTag("video_loop_button"),
                    ) {
                      Icon(
                        imageVector =
                          if (isLoopEnabled) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                        contentDescription =
                          stringResource(
                            if (isLoopEnabled) R.string.viewer_loop_on else R.string.viewer_loop_off,
                          ),
                        tint = if (isLoopEnabled) colors.primary else Color.White,
                      )
                    }

                    // Playback speed selector pill
                    Box {
                      Surface(
                        color =
                          if (playbackSpeed != 1.0f) {
                            colors.primary.copy(alpha = 0.28f)
                          } else {
                            Color.White.copy(alpha = 0.14f)
                          },
                        shape = RoundedCornerShape(10.dp),
                        modifier =
                          Modifier.minimumInteractiveComponentSize()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { speedMenuExpanded = true }
                            .testTag("video_speed_button"),
                      ) {
                        Text(
                          text =
                            stringResource(
                              R.string.viewer_speed_format,
                              formatPlaybackSpeed(playbackSpeed),
                            ),
                          style =
                            typography.labelMedium.copy(
                              fontFamily = LocusMonoFamily,
                              fontWeight = FontWeight.SemiBold,
                            ),
                          color = if (playbackSpeed != 1.0f) colors.primary else Color.White,
                          modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        )
                      }

                      DropdownMenu(
                        expanded = speedMenuExpanded,
                        onDismissRequest = { speedMenuExpanded = false },
                      ) {
                        AppSettings.VIDEO_PLAYBACK_SPEEDS.forEach { speed ->
                          val selected = playbackSpeed == speed
                          DropdownMenuItem(
                            text = {
                              Text(
                                text =
                                  stringResource(
                                    R.string.viewer_speed_format,
                                    formatPlaybackSpeed(speed),
                                  ),
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                              )
                            },
                            trailingIcon = {
                              if (selected) {
                                Icon(
                                  imageVector = Icons.Rounded.Check,
                                  contentDescription = null,
                                  tint = colors.primary,
                                )
                              }
                            },
                            onClick = {
                              playbackSpeed = speed
                              speedMenuExpanded = false
                            },
                            modifier =
                              Modifier.testTag("video_speed_option_${formatPlaybackSpeed(speed)}"),
                          )
                        }
                      }
                    }

                    // Screen orientation rotation button
                    IconButton(
                      onClick = {
                        val isCurrentlyLandscape =
                          effectiveOrientation == VideoOrientationMode.LANDSCAPE ||
                            (effectiveOrientation == VideoOrientationMode.AUTO &&
                              configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
                        manualOrientationName =
                          if (isCurrentlyLandscape) {
                            VideoOrientationMode.PORTRAIT.name
                          } else {
                            VideoOrientationMode.LANDSCAPE.name
                          }
                      },
                      modifier =
                        Modifier.minimumInteractiveComponentSize().testTag("video_rotate_button"),
                    ) {
                      Icon(
                        imageVector = Icons.Rounded.ScreenRotation,
                        contentDescription = stringResource(R.string.viewer_rotate_screen),
                        tint =
                          if (manualOrientationOverride != null) colors.primary else Color.White,
                      )
                    }

                    // Fullscreen button
                    IconButton(
                      onClick = { isFullscreen = !isFullscreen },
                      modifier =
                        Modifier.minimumInteractiveComponentSize()
                          .testTag("video_fullscreen_button"),
                    ) {
                      Icon(
                        imageVector =
                          if (isFullscreen) {
                            Icons.Rounded.FullscreenExit
                          } else {
                            Icons.Rounded.Fullscreen
                          },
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
  }
}

@Composable
private fun SeekStepButton(
  isBackward: Boolean,
  seconds: Int,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val typography = MaterialTheme.typography
  Row(
    modifier =
      modifier
        .minimumInteractiveComponentSize()
        .clip(RoundedCornerShape(10.dp))
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(3.dp),
  ) {
    Icon(
      imageVector = if (isBackward) Icons.Rounded.FastRewind else Icons.Rounded.FastForward,
      contentDescription =
        stringResource(
          if (isBackward) R.string.viewer_rewind_cd else R.string.viewer_forward_cd,
          seconds,
        ),
      tint = Color.White,
      modifier = Modifier.size(20.dp),
    )
    Text(
      text =
        stringResource(
          if (isBackward) {
            R.string.viewer_seek_seconds_short_backward
          } else {
            R.string.viewer_seek_seconds_short_forward
          },
          seconds,
        ),
      style = typography.labelMedium.copy(fontFamily = LocusMonoFamily),
      color = Color.White,
    )
  }
}

@Composable
private fun SeekFeedbackOverlay(
  isBackward: Boolean,
  seconds: Int,
) {
  val typography = MaterialTheme.typography
  Surface(
    color = Color.Black.copy(alpha = 0.65f),
    shape = RoundedCornerShape(24.dp),
  ) {
    Column(
      modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
    ) {
      Icon(
        imageVector = if (isBackward) Icons.Rounded.FastRewind else Icons.Rounded.FastForward,
        contentDescription = null,
        tint = Color.White,
        modifier = Modifier.size(32.dp),
      )
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        text =
          stringResource(
            if (isBackward) {
              R.string.viewer_seek_overlay_backward
            } else {
              R.string.viewer_seek_overlay_forward
            },
            seconds,
          ),
        style = typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
        color = Color.White,
      )
    }
  }
}

private fun applyVideoQualityPreset(
  exoPlayer: ExoPlayer,
  preset: VideoQualityPreset,
) {
  val builder = exoPlayer.trackSelectionParameters.buildUpon()
  when (preset) {
    VideoQualityPreset.AUTO -> {
      builder.clearVideoSizeConstraints()
      builder.setMaxVideoBitrate(Int.MAX_VALUE)
    }
    VideoQualityPreset.HIGH_1080P -> {
      builder.setMaxVideoSize(1920, 1920)
      builder.setMaxVideoBitrate(12_000_000)
    }
    VideoQualityPreset.STANDARD_720P -> {
      builder.setMaxVideoSize(1280, 1280)
      builder.setMaxVideoBitrate(5_000_000)
    }
    VideoQualityPreset.LOW_480P -> {
      builder.setMaxVideoSize(854, 854)
      builder.setMaxVideoBitrate(2_000_000)
    }
  }
  exoPlayer.trackSelectionParameters = builder.build()
}

internal fun computeSeekTargetMs(
  currentPosMs: Long,
  deltaMs: Long,
  durationMs: Long,
): Long {
  val upperBound = if (durationMs > 0L) durationMs else Long.MAX_VALUE
  return (currentPosMs + deltaMs).coerceIn(0L, upperBound)
}

internal fun formatPlaybackSpeed(speed: Float): String {
  return when (speed) {
    0.5f -> "0.5"
    0.75f -> "0.75"
    1.0f -> "1.0"
    1.25f -> "1.25"
    1.5f -> "1.5"
    2.0f -> "2.0"
    else -> String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')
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
