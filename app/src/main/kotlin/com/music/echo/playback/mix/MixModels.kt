package echo.music.iad1tya.playback.mix

import echo.music.dsp.core.effects.SoundStyle
import echo.music.iad1tya.models.MediaMetadata

/** Songs that can sound at once, counting the main one. */
const val MAX_MIX_SONGS = 3

enum class MixLayerStatus {
  LOADING,
  READY,
  ENDED,
  FAILED;

  /** A layer that will not produce any more sound does not hold the queue back. */
  val isFinished: Boolean
    get() = this == ENDED || this == FAILED
}

data class MixLayer(
  val metadata: MediaMetadata,
  val volume: Float,
  val sound: SoundStyle = SoundStyle(),
  val status: MixLayerStatus = MixLayerStatus.LOADING,
  val positionMs: Long = 0L,
  val durationMs: Long = 0L,
) {
  val id: String
    get() = metadata.id
}

/** What sounds once the main song is over but some added song is not. */
enum class MixTail {
  NONE,
  PLAYING,
  PAUSED
}

data class MixState(
  val mainId: String? = null,
  val mainVolume: Float = 1f,
  val layers: List<MixLayer> = emptyList(),
  val tail: MixTail = MixTail.NONE,
) {
  val isActive: Boolean
    get() = layers.isNotEmpty()

  val songCount: Int
    get() = if (isActive) layers.size + 1 else 0

  val canAddMore: Boolean
    get() = layers.size < MAX_MIX_SONGS - 1
}

enum class MixAddResult {
  ADDED,
  NOTHING_PLAYING,
  FULL,
  ALREADY_IN_MIX,
  CASTING,
  LISTEN_TOGETHER,
  BIT_PERFECT,
  CROSSFADING,
}

enum class MixEndAction {
  /** Something is still sounding. */
  WAIT,
  /** Repeat-one: the whole mix starts over. */
  RESTART,
  /** Everything ended: the queue moves on. */
  ADVANCE,
}

object MixRules {
  /** The mix lasts as long as its longest song. */
  fun onSongEnded(
    mainEnded: Boolean,
    layers: List<MixLayerStatus>,
    repeatOne: Boolean,
  ): MixEndAction =
    when {
      !mainEnded || layers.any { !it.isFinished } -> MixEndAction.WAIT
      // With every layer gone or failed there is no mix left to repeat.
      repeatOne && layers.any { it == MixLayerStatus.ENDED } -> MixEndAction.RESTART
      else -> MixEndAction.ADVANCE
    }

  fun checkAdd(state: MixState, currentId: String?, newId: String): MixAddResult =
    when {
      currentId == null -> MixAddResult.NOTHING_PLAYING
      newId == currentId || state.layers.any { it.id == newId } -> MixAddResult.ALREADY_IN_MIX
      !state.canAddMore -> MixAddResult.FULL
      else -> MixAddResult.ADDED
    }
}
