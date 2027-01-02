package echo.music.iad1tya.playback.mix

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import echo.music.dsp.core.effects.SoundStyle
import echo.music.iad1tya.extensions.toMediaItem
import echo.music.iad1tya.models.MediaMetadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import timber.log.Timber

/**
 * Plays up to two extra songs on top of the service's player.
 *
 * The queue, the session and the notification stay with the main player; every added song has its
 * own [ExoPlayer] that follows the main play/pause. The main player is told to pause at the end of
 * its song, so the queue only advances when the longest song of the mix is over. The stretch where
 * the main song is over and others are not is the "tail" ([MixState.tail]).
 *
 * Main thread only, like the players it drives.
 */
class MixController(private val scope: CoroutineScope, private val host: Host) {

  interface Host {
    val mainPlayer: ExoPlayer

    /** Reason why nothing can be mixed right now, or null. */
    fun mixBlockedBy(): MixAddResult?

    fun createLayerPlayer(): ExoPlayer

    fun setLayerSound(player: ExoPlayer, style: SoundStyle)

    fun releaseLayerPlayer(player: ExoPlayer)

    /** The mix started or finished: the host re-arms crossfade and end-of-song behaviour. */
    fun onMixActiveChanged(active: Boolean)

    /** The main song's gain inside the mix changed. */
    fun onMainVolumeChanged()

    /** Asks for audio focus to resume the tail; false when denied. */
    fun requestPlaybackFocus(): Boolean

    /** Everything ended: play what follows in the queue. */
    fun advanceQueue()

    /** [MixState.tail] changed: refresh what the media session reports. */
    fun onTailChanged()
  }

  private class Layer(val player: ExoPlayer, val listener: Player.Listener) {
    var retried = false
  }

  private val _state = MutableStateFlow(MixState())
  val state = _state.asStateFlow()

  val isActive: Boolean
    get() = _state.value.isActive

  val tail: MixTail
    get() = _state.value.tail

  /** Gain of the main song, 1 when nothing is mixed. */
  val mainVolume: Float
    get() = _state.value.mainVolume

  private val players = LinkedHashMap<String, Layer>()
  private var attachedMain: ExoPlayer? = null
  private var mainEnded = false
  private var masterVolume = 1f
  private var ticker: Job? = null

  private val mainListener =
    object : Player.Listener {
      override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (!playWhenReady && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) {
          onMainEnded()
        } else if (!mainEnded) {
          players.values.forEach { it.player.playWhenReady = playWhenReady }
        }
      }

      override fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState == Player.STATE_ENDED) onMainEnded()
      }

      override fun onPositionDiscontinuity(
        oldPosition: Player.PositionInfo,
        newPosition: Player.PositionInfo,
        reason: Int,
      ) {
        // Scrubbing back during the tail brings the main song back into the mix.
        if (
          mainEnded &&
            reason == Player.DISCONTINUITY_REASON_SEEK &&
            newPosition.mediaItem?.mediaId == _state.value.mainId
        ) {
          val resume = tail == MixTail.PLAYING
          mainEnded = false
          attachedMain?.playWhenReady = resume
          updateTail(MixTail.NONE)
        }
      }

      override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        if (mediaItem?.mediaId == _state.value.mainId) return
        // Skipping from the tail: the main player was stopped, but music was sounding.
        val resume = mediaItem != null && tail == MixTail.PLAYING
        val main = attachedMain
        reset()
        if (resume) main?.playWhenReady = true
      }

      override fun onPlaybackParametersChanged(playbackParameters: PlaybackParameters) {
        players.values.forEach { it.player.playbackParameters = playbackParameters }
      }
    }

  fun add(metadata: MediaMetadata): MixAddResult {
    host.mixBlockedBy()?.let { return it }
    val main = host.mainPlayer
    val currentId = main.currentMediaItem?.mediaId
    val check = MixRules.checkAdd(_state.value, currentId, metadata.id)
    if (check != MixAddResult.ADDED) return check

    val starting = !isActive
    val player = host.createLayerPlayer()
    val listener = layerListener(metadata.id)
    players[metadata.id] = Layer(player, listener)
    _state.update {
      it.copy(
        mainId = currentId,
        layers =
          it.layers +
            MixLayer(
              metadata = metadata,
              volume = DEFAULT_LAYER_VOLUME,
              durationMs = metadata.duration.coerceAtLeast(0) * 1000L,
            ),
      )
    }
    if (starting) {
      mainEnded = main.playbackState == Player.STATE_ENDED
      attachedMain = main
      main.addListener(mainListener)
      host.onMixActiveChanged(true)
      startTicker()
    }

    player.addListener(listener)
    player.playbackParameters = main.playbackParameters
    player.volume = masterVolume * DEFAULT_LAYER_VOLUME
    player.setMediaItem(metadata.toMediaItem())
    player.playWhenReady =
      if (mainEnded) tail == MixTail.PLAYING else main.playWhenReady
    player.prepare()
    if (mainEnded && tail == MixTail.NONE) updateTail(MixTail.PAUSED)
    return MixAddResult.ADDED
  }

  fun remove(id: String) {
    if (players[id] == null) return
    releaseLayer(id)
    if (isActive) settleIfEnded() else finish(advance = mainEnded)
  }

  /** Drops every added song. During the tail nothing would be left sounding, so the queue goes on. */
  fun clear() {
    if (isActive) finish(advance = mainEnded)
  }

  /** Drops every added song without touching the main player. */
  fun reset() {
    if (isActive) finish(advance = false)
  }

  fun setMainVolume(volume: Float) {
    if (!isActive) return
    _state.update { it.copy(mainVolume = volume.coerceIn(0f, 1f)) }
    host.onMainVolumeChanged()
  }

  fun setLayerVolume(id: String, volume: Float) {
    val value = volume.coerceIn(0f, 1f)
    updateLayer(id) { it.copy(volume = value) }
    players[id]?.player?.volume = masterVolume * value
  }

  fun setLayerSound(id: String, sound: SoundStyle) {
    val player = players[id]?.player ?: return
    updateLayer(id) { it.copy(sound = sound) }
    host.setLayerSound(player, sound)
  }

  fun seekLayer(id: String, positionMs: Long) {
    val player = players[id]?.player ?: return
    player.seekTo(positionMs.coerceAtLeast(0L))
    updateLayer(id) { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
  }

  /** App volume, mute and ducking, shared by every song of the mix. */
  fun setMasterVolume(volume: Float) {
    masterVolume = volume
    _state.value.layers.forEach { players[it.id]?.player?.volume = volume * it.volume }
  }

  fun setPreferredAudioDevice(device: android.media.AudioDeviceInfo?) {
    players.values.forEach { it.player.setPreferredAudioDevice(device) }
  }

  /** Plays or pauses the tail; outside of it the main player rules. */
  fun setTailPlaying(playing: Boolean) {
    if (tail == MixTail.NONE) return
    if (playing && !host.requestPlaybackFocus()) return
    players.values.forEach { it.player.playWhenReady = playing }
    updateTail(if (playing) MixTail.PLAYING else MixTail.PAUSED)
  }

  private fun onMainEnded() {
    if (!isActive || mainEnded) return
    mainEnded = true
    settleIfEnded()
    if (isActive && mainEnded) {
      // The main player just stopped by itself; the others go on as they were.
      val playing = players.values.any { it.player.playWhenReady }
      updateTail(if (playing) MixTail.PLAYING else MixTail.PAUSED)
    }
  }

  private fun settleIfEnded() {
    val main = attachedMain ?: return
    val action =
      MixRules.onSongEnded(
        mainEnded = mainEnded,
        layers = _state.value.layers.map { it.status },
        repeatOne = main.repeatMode == Player.REPEAT_MODE_ONE,
      )
    when (action) {
      MixEndAction.WAIT -> Unit
      MixEndAction.RESTART -> restart(main)
      MixEndAction.ADVANCE -> finish(advance = true)
    }
  }

  private fun restart(main: ExoPlayer) {
    mainEnded = false
    players.forEach { (id, layer) ->
      if (_state.value.layers.any { it.id == id && it.status == MixLayerStatus.ENDED }) {
        updateLayer(id) { it.copy(status = MixLayerStatus.LOADING, positionMs = 0L) }
        layer.player.seekTo(0L)
        layer.player.playWhenReady = true
      }
    }
    main.seekTo(0L)
    if (main.playbackState == Player.STATE_IDLE) main.prepare()
    main.playWhenReady = true
    updateTail(MixTail.NONE)
  }

  private fun finish(advance: Boolean) {
    val hadTail = tail != MixTail.NONE
    ticker?.cancel()
    ticker = null
    attachedMain?.removeListener(mainListener)
    attachedMain = null
    mainEnded = false
    players.keys.toList().forEach(::releaseLayer)
    _state.value = MixState()
    host.onMixActiveChanged(false)
    host.onMainVolumeChanged()
    // Advance first: the session goes from "tail" to "next song" without reporting a pause, which
    // would drop the foreground service while the app is in the background.
    if (advance) host.advanceQueue()
    if (hadTail) host.onTailChanged()
  }

  private fun layerListener(id: String) =
    object : Player.Listener {
      override fun onPlaybackStateChanged(playbackState: Int) {
        when (playbackState) {
          Player.STATE_READY -> {
            players[id]?.retried = false
            updateLayer(id) { it.copy(status = MixLayerStatus.READY) }
            refreshPositions()
          }
          Player.STATE_BUFFERING -> updateLayer(id) { it.copy(status = MixLayerStatus.LOADING) }
          Player.STATE_ENDED -> {
            updateLayer(id) { it.copy(status = MixLayerStatus.ENDED, positionMs = it.durationMs) }
            settleIfEnded()
          }
        }
      }

      override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        // Headphones unplugged during the tail: the main player is already stopped and can't tell.
        if (
          !playWhenReady &&
            reason == Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY &&
            tail == MixTail.PLAYING
        ) {
          setTailPlaying(false)
        }
      }

      override fun onPlayerError(error: PlaybackException) {
        Timber.tag(TAG).w(error, "Mixed song $id failed")
        val layer = players[id] ?: return
        if (!layer.retried) {
          layer.retried = true
          scope.launch {
            delay(RETRY_DELAY_MS)
            players[id]?.takeIf { it === layer }?.player?.prepare()
          }
        } else {
          updateLayer(id) { it.copy(status = MixLayerStatus.FAILED) }
          settleIfEnded()
        }
      }
    }

  private fun releaseLayer(id: String) {
    val layer = players.remove(id) ?: return
    layer.player.removeListener(layer.listener)
    host.releaseLayerPlayer(layer.player)
    _state.update { state -> state.copy(layers = state.layers.filterNot { it.id == id }) }
  }

  private fun updateLayer(id: String, transform: (MixLayer) -> MixLayer) {
    _state.update { state ->
      state.copy(layers = state.layers.map { if (it.id == id) transform(it) else it })
    }
  }

  private fun updateTail(tail: MixTail) {
    if (_state.value.tail == tail) return
    _state.update { it.copy(tail = tail) }
    host.onTailChanged()
  }

  private fun startTicker() {
    ticker?.cancel()
    ticker =
      scope.launch {
        while (this.isActive) {
          delay(TICK_MS)
          // Cast can take over at any moment and only plays the main song.
          if (host.mixBlockedBy() == MixAddResult.CASTING) {
            reset()
            return@launch
          }
          refreshPositions()
        }
      }
  }

  private fun refreshPositions() {
    _state.update { state ->
      state.copy(
        layers =
          state.layers.map { layer ->
            val player = players[layer.id]?.player
            if (player == null || layer.status.isFinished) {
              layer
            } else {
              val duration = player.duration.takeIf { it != C.TIME_UNSET && it > 0 }
              layer.copy(
                positionMs = player.currentPosition,
                durationMs = duration ?: layer.durationMs,
              )
            }
          }
      )
    }
  }

  private companion object {
    const val TAG = "MixController"
    const val DEFAULT_LAYER_VOLUME = 0.7f
    const val TICK_MS = 500L
    const val RETRY_DELAY_MS = 1_000L
  }
}
