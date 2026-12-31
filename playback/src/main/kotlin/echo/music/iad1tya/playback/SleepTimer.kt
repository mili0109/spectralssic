package echo.music.iad1tya.playback

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SleepTimer(
  private val scope: CoroutineScope,
  var player: Player,
) : Player.Listener {
  private var sleepTimerJob: Job? = null

  /** Lets songs mixed on top of [player] fade and stop with it. */
  var onFade: ((Float) -> Unit)? = null
  var onPause: (() -> Unit)? = null
  var triggerTime by mutableLongStateOf(-1L)
    private set

  var pauseWhenSongEnd by mutableStateOf(false)
    private set

  val isActive: Boolean
    get() = triggerTime != -1L || pauseWhenSongEnd

  fun start(minute: Int) {
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    if (minute == -1) {
      pauseWhenSongEnd = true
      triggerTime = -1L
    } else {
      pauseWhenSongEnd = false
      triggerTime = System.currentTimeMillis() + minute.minutes.inWholeMilliseconds
      sleepTimerJob =
        scope.launch {
          val delayTime = triggerTime - System.currentTimeMillis()
          if (delayTime > 0) {
            delay(delayTime)
          }
          fadeOutAndPause()
          triggerTime = -1L
        }
    }
  }

  private suspend fun fadeOutAndPause() {
    val initialVolume = player.volume
    val fadeDuration = 3000L
    val steps = 30
    val stepDelay = fadeDuration / steps
    for (i in steps downTo 1) {
      val factor = i.toFloat() / steps
      onFade?.invoke(factor) ?: run { player.volume = initialVolume * factor }
      delay(stepDelay)
    }
    player.pause()
    onPause?.invoke()
    onFade?.invoke(1f) ?: run { player.volume = initialVolume }
  }

  fun notifySongTransition() {
    if (pauseWhenSongEnd) {
      pauseWhenSongEnd = false
      scope.launch { fadeOutAndPause() }
    }
  }

  fun clear() {
    sleepTimerJob?.cancel()
    sleepTimerJob = null
    pauseWhenSongEnd = false
    triggerTime = -1L
  }

  override fun onMediaItemTransition(
    mediaItem: MediaItem?,
    reason: Int,
  ) {
    if (pauseWhenSongEnd) {
      pauseWhenSongEnd = false
      scope.launch { fadeOutAndPause() }
    }
  }

  override fun onPlaybackStateChanged(
    @Player.State playbackState: Int,
  ) {
    if (playbackState == Player.STATE_ENDED && pauseWhenSongEnd) {
      pauseWhenSongEnd = false
      scope.launch { fadeOutAndPause() }
    }
  }
}
