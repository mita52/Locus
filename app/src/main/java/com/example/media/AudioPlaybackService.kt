package com.example.media

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.app.ServiceCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.MainActivity
import com.example.data.StorageItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

data class AudioPlaybackState(
  val activeItem: StorageItem? = null,
  val title: String? = null,
  val artist: String? = null,
  val album: String? = null,
  val isPlaying: Boolean = false,
  val currentPositionMs: Long = 0L,
  val durationMs: Long = 0L,
  val isLooping: Boolean = false,
) {
  fun progressFraction(): Float {
    if (durationMs <= 0L) return 0f
    return (currentPositionMs.coerceAtLeast(0L).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
  }
}

object AudioPlaybackStateHolder {
  private val _state = MutableStateFlow(AudioPlaybackState())
  val state: StateFlow<AudioPlaybackState> = _state.asStateFlow()

  fun setActiveTrack(
    item: StorageItem,
    title: String?,
    artist: String?,
    album: String?,
    isPlaying: Boolean,
    currentPositionMs: Long = 0L,
    durationMs: Long = 0L,
    isLooping: Boolean = false,
  ) {
    _state.value =
      AudioPlaybackState(
        activeItem = item,
        title = title?.takeIf { it.isNotBlank() } ?: item.displayName,
        artist = artist?.takeIf { it.isNotBlank() },
        album = album?.takeIf { it.isNotBlank() },
        isPlaying = isPlaying,
        currentPositionMs = currentPositionMs.coerceAtLeast(0L),
        durationMs = durationMs.coerceAtLeast(0L),
        isLooping = isLooping,
      )
  }

  fun updateIsPlaying(isPlaying: Boolean) {
    _state.update { current ->
      if (current.activeItem == null) current else current.copy(isPlaying = isPlaying)
    }
  }

  fun updateProgress(currentPositionMs: Long, durationMs: Long) {
    _state.update { current ->
      if (current.activeItem == null) {
        current
      } else {
        val resolvedDuration =
          if (durationMs > 0L) durationMs else current.durationMs
        val clampedPos =
          if (resolvedDuration > 0L) {
            currentPositionMs.coerceIn(0L, resolvedDuration)
          } else {
            currentPositionMs.coerceAtLeast(0L)
          }
        if (current.currentPositionMs == clampedPos && current.durationMs == resolvedDuration) {
          current
        } else {
          current.copy(
            currentPositionMs = clampedPos,
            durationMs = resolvedDuration,
          )
        }
      }
    }
  }

  fun updateLooping(isLooping: Boolean) {
    _state.update { current ->
      if (current.activeItem == null) current else current.copy(isLooping = isLooping)
    }
  }

  fun clear() {
    _state.value = AudioPlaybackState()
  }
}

class AudioPlaybackService : MediaSessionService() {

  private var mediaSession: MediaSession? = null
  private val mainHandler = Handler(Looper.getMainLooper())
  private var isProgressPolling = false

  private val progressRunnable =
    object : Runnable {
      override fun run() {
        val player = mediaSession?.player ?: run {
          stopProgressPolling()
          return
        }
        pushPlayerProgress(player)
        if (player.isPlaying) {
          mainHandler.postDelayed(this, PROGRESS_POLL_INTERVAL_MS)
        } else {
          isProgressPolling = false
        }
      }
    }

  private val playerListener =
    object : Player.Listener {
      override fun onIsPlayingChanged(isPlaying: Boolean) {
        AudioPlaybackStateHolder.updateIsPlaying(isPlaying)
        mediaSession?.player?.let { pushPlayerProgress(it) }
        if (isPlaying) {
          startProgressPolling()
        } else {
          stopProgressPolling()
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        val player = mediaSession?.player ?: return
        if (playbackState == Player.STATE_ENDED || playbackState == Player.STATE_IDLE) {
          AudioPlaybackStateHolder.updateIsPlaying(false)
          stopProgressPolling()
          if (playbackState == Player.STATE_ENDED && player.duration > 0L) {
            AudioPlaybackStateHolder.updateProgress(player.duration, player.duration)
          }
        } else {
          pushPlayerProgress(player)
        }
      }

      override fun onRepeatModeChanged(repeatMode: Int) {
        AudioPlaybackStateHolder.updateLooping(repeatMode == Player.REPEAT_MODE_ONE)
      }

      override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
      ) {
        mediaSession?.player?.let { pushPlayerProgress(it) }
      }
    }

  override fun onCreate() {
    super.onCreate()
    val audioAttributes =
      AudioAttributes.Builder()
        .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
        .setUsage(C.USAGE_MEDIA)
        .build()

    val player =
      ExoPlayer.Builder(this)
        .setAudioAttributes(audioAttributes, true)
        .setHandleAudioBecomingNoisy(true)
        .build()
        .apply { addListener(playerListener) }

    val launchIntent =
      Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
      }
    val sessionActivityPendingIntent =
      PendingIntent.getActivity(
        this,
        0,
        launchIntent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
      )

    mediaSession =
      MediaSession.Builder(this, player)
        .setSessionActivity(sessionActivityPendingIntent)
        .build()
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = mediaSession

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    when (intent?.action) {
      ACTION_STOP_PLAYBACK -> {
        stopAndReleasePlayback()
        return START_NOT_STICKY
      }
      ACTION_TOGGLE_PLAY_PAUSE -> {
        mediaSession?.player?.let { player ->
          if (player.isPlaying) {
            player.pause()
          } else {
            if (player.playbackState == Player.STATE_ENDED) {
              player.seekTo(0L)
            }
            player.play()
          }
        }
      }
    }
    return super.onStartCommand(intent, flags, startId)
  }

  override fun onTaskRemoved(rootIntent: Intent?) {
    // Task kill (swipe away from Recents) must immediately terminate audio playback.
    stopAndReleasePlayback()
    super.onTaskRemoved(rootIntent)
  }

  override fun onDestroy() {
    stopProgressPolling()
    mediaSession?.run {
      player.removeListener(playerListener)
      player.release()
      release()
    }
    mediaSession = null
    AudioPlaybackStateHolder.clear()
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    super.onDestroy()
  }

  private fun startProgressPolling() {
    if (isProgressPolling) return
    isProgressPolling = true
    mainHandler.removeCallbacks(progressRunnable)
    mainHandler.post(progressRunnable)
  }

  private fun stopProgressPolling() {
    isProgressPolling = false
    mainHandler.removeCallbacks(progressRunnable)
  }

  private fun pushPlayerProgress(player: Player) {
    val dur = player.duration.takeIf { it != C.TIME_UNSET && it > 0L } ?: 0L
    val pos = player.currentPosition.coerceAtLeast(0L)
    AudioPlaybackStateHolder.updateProgress(pos, dur)
  }

  private fun stopAndReleasePlayback() {
    stopProgressPolling()
    mediaSession?.player?.let { player ->
      player.playWhenReady = false
      player.pause()
      player.stop()
      player.clearMediaItems()
    }
    AudioPlaybackStateHolder.clear()
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  companion object {
    const val ACTION_STOP_PLAYBACK = "com.example.media.ACTION_STOP_PLAYBACK"
    const val ACTION_TOGGLE_PLAY_PAUSE = "com.example.media.ACTION_TOGGLE_PLAY_PAUSE"
    private const val PROGRESS_POLL_INTERVAL_MS = 250L

    fun stopPlayback(context: Context) {
      val hadActiveTrack = AudioPlaybackStateHolder.state.value.activeItem != null
      AudioPlaybackStateHolder.clear()
      if (!hadActiveTrack) return
      val stopIntent =
        Intent(context, AudioPlaybackService::class.java).apply {
          action = ACTION_STOP_PLAYBACK
        }
      runCatching { context.startService(stopIntent) }
      runCatching { context.stopService(Intent(context, AudioPlaybackService::class.java)) }
    }

    fun togglePlayPause(context: Context) {
      if (AudioPlaybackStateHolder.state.value.activeItem == null) return
      val toggleIntent =
        Intent(context, AudioPlaybackService::class.java).apply {
          action = ACTION_TOGGLE_PLAY_PAUSE
        }
      runCatching { context.startService(toggleIntent) }
    }
  }
}
