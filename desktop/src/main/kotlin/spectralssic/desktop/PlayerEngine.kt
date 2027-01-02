package spectralssic.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import echo.music.dsp.core.effects.SoundStyle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** Songs that can sound at once, counting the main one. */
const val MAX_MIX_SONGS = 3
const val DEFAULT_LAYER_VOLUME = 0.7f

enum class RepeatMode {
  OFF,
  ALL,
  ONE
}

/** A song added on top of the main one, as the interface shows it. */
data class MixLayer(
  val song: Song,
  val volume: Float,
  val sound: SoundStyle,
  val status: TrackStatus,
  val positionMs: Long,
  val durationMs: Long,
)

/**
 * Queue, transport and mix. Same rules as the Android app: every mixed song plays in full, the
 * queue moves on when the longest one ends, and changing song dissolves the mix.
 *
 * Everything here runs on the interface thread; only [PlayableTrack]s work on their own.
 */
class PlayerEngine(
  private val scope: CoroutineScope,
  private val newTrack: (Song, Boolean, Float) -> PlayableTrack = ::Track,
  private val loadRadio: suspend (Song) -> List<Song> = { MusicRepository.radio(it) },
  private val prepare: suspend (Song) -> Unit = { StreamResolver.resolve(it.id) },
  private val onSongStarted: (Song) -> Unit = {},
) {
  var queue by mutableStateOf(emptyList<Song>())
    private set

  var index by mutableStateOf(-1)
    private set

  var isPlaying by mutableStateOf(false)
    private set

  var status by mutableStateOf(TrackStatus.LOADING)
    private set

  var positionMs by mutableLongStateOf(0L)
    private set

  var durationMs by mutableLongStateOf(0L)
    private set

  var masterVolume by mutableStateOf(1f)
    private set

  var mainVolume by mutableStateOf(1f)
    private set

  /** Stays on when the song changes, like the volume; mixed songs have their own. */
  var mainSound by mutableStateOf(SoundStyle())
    private set

  var layers by mutableStateOf(emptyList<MixLayer>())
    private set

  var repeat by mutableStateOf(RepeatMode.OFF)
    private set

  /** Shown to the user until dismissed or replaced. */
  var message by mutableStateOf<String?>(null)

  val current: Song?
    get() = queue.getOrNull(index)

  val canAddToMix: Boolean
    get() = current != null && layers.size < MAX_MIX_SONGS - 1

  private var main: PlayableTrack? = null
  private val layerTracks = mutableListOf<PlayableTrack>()
  private val layerVolumes = HashMap<String, Float>()
  private val layerSounds = HashMap<String, SoundStyle>()
  private var radioJob: Job? = null
  private var preparedId: String? = null
  private var failuresInARow = 0

  init {
    scope.launch {
      while (isActive) {
        tick()
        delay(TICK_MS)
      }
    }
  }

  /** Plays [song] now and fills the queue with similar ones. */
  fun playWithRadio(song: Song) {
    queue = listOf(song)
    start(0)
    radioJob?.cancel()
    radioJob =
      scope.launch {
        val similar = runCatching { loadRadio(song) }.getOrDefault(emptyList())
        // The user may have queued songs meanwhile: keep them first.
        val known = queue.mapTo(HashSet()) { it.id }
        queue = queue + similar.filter { known.add(it.id) }
      }
  }

  /** Plays [songs] in order, starting at [position]. */
  fun playList(songs: List<Song>, position: Int = 0) {
    if (position !in songs.indices) return
    radioJob?.cancel()
    queue = songs
    start(position)
  }

  fun addToQueue(song: Song) {
    if (current == null) return playWithRadio(song)
    queue = queue.toMutableList().apply { add(index + 1, song) }
    message = "Sonará después: ${song.title}"
  }

  fun removeFromQueue(position: Int) {
    if (position !in queue.indices || position == index) return
    queue = queue.toMutableList().apply { removeAt(position) }
    if (position < index) index--
  }

  fun shuffleUpcoming() {
    if (index < 0) return
    queue = queue.take(index + 1) + queue.drop(index + 1).shuffled()
    preparedId = null
  }

  fun playAt(position: Int) {
    if (position in queue.indices) start(position)
  }

  fun togglePlay() {
    if (current == null) return
    if (!isPlaying && allFinished()) {
      restartAll()
      isPlaying = true
    } else isPlaying = !isPlaying
    applyPause()
  }

  fun next() {
    when {
      index < queue.lastIndex -> start(index + 1)
      repeat == RepeatMode.ALL && queue.isNotEmpty() -> start(0)
    }
  }

  fun previous() {
    if (positionMs > RESTART_THRESHOLD_MS || index <= 0) seekTo(0) else start(index - 1)
  }

  fun seekTo(ms: Long) {
    main?.seekTo(ms)
    positionMs = ms
  }

  fun cycleRepeat() {
    repeat = RepeatMode.entries[(repeat.ordinal + 1) % RepeatMode.entries.size]
  }

  fun changeMasterVolume(value: Float) {
    masterVolume = value.coerceIn(0f, 1f)
    applyVolumes()
  }

  fun changeMainVolume(value: Float) {
    mainVolume = value.coerceIn(0f, 1f)
    applyVolumes()
  }

  fun addToMix(song: Song) {
    message =
      when {
        current == null -> "Pon primero una canción"
        song.id == current?.id || layerTracks.any { it.song.id == song.id } ->
          "Esa canción ya está sonando"
        !canAddToMix -> "Ya hay $MAX_MIX_SONGS canciones a la vez"
        else -> {
          layerVolumes[song.id] = DEFAULT_LAYER_VOLUME
          layerTracks += newTrack(song, !isPlaying, gain(DEFAULT_LAYER_VOLUME))
          refreshLayers()
          null
        }
      }
  }

  fun removeFromMix(id: String) {
    layerTracks.filter { it.song.id == id }.forEach { it.release() }
    layerTracks.removeAll { it.song.id == id }
    layerVolumes -= id
    layerSounds -= id
    if (layerTracks.isEmpty()) changeMainVolume(1f)
    refreshLayers()
  }

  fun clearMix() {
    layerTracks.forEach { it.release() }
    layerTracks.clear()
    layerVolumes.clear()
    layerSounds.clear()
    changeMainVolume(1f)
    refreshLayers()
  }

  fun changeLayerVolume(id: String, value: Float) {
    if (id !in layerVolumes) return
    layerVolumes[id] = value.coerceIn(0f, 1f)
    applyVolumes()
    refreshLayers()
  }

  /** Changes the effect of a mixed song, or of the main one when [id] is null. */
  fun changeSound(id: String?, sound: SoundStyle) {
    if (id == null) {
      mainSound = sound
      main?.sound = sound
      return
    }
    val track = layerTracks.firstOrNull { it.song.id == id } ?: return
    layerSounds[id] = sound
    track.sound = sound
    refreshLayers()
  }

  fun seekLayer(id: String, ms: Long) {
    layerTracks.firstOrNull { it.song.id == id }?.seekTo(ms)
    refreshLayers()
  }

  fun release() {
    main?.release()
    layerTracks.forEach { it.release() }
  }

  private fun start(position: Int) {
    main?.release()
    clearMix()
    index = position
    val song = queue[position]
    isPlaying = true
    status = TrackStatus.LOADING
    positionMs = 0
    durationMs = (song.durationSeconds ?: 0) * 1000L
    preparedId = null
    main = newTrack(song, false, gain(mainVolume)).also { it.sound = mainSound }
    onSongStarted(song)
  }

  internal fun tick() {
    val track = main ?: return
    status = track.status
    positionMs = track.positionMs
    if (track.durationMs > 0) durationMs = track.durationMs
    if (layerTracks.isNotEmpty()) refreshLayers()
    if (track.status == TrackStatus.READY && track.positionMs > 0) failuresInARow = 0
    prepareNext()
    if (isPlaying && allFinished()) onEverythingEnded(track)
  }

  private fun allFinished(): Boolean =
    main?.status?.isFinished == true && layerTracks.all { it.status.isFinished }

  private fun onEverythingEnded(track: PlayableTrack) {
    if (track.status == TrackStatus.FAILED) {
      message = "No se pudo reproducir: ${track.song.title}"
      // Without a connection every song fails; don't race through the whole queue.
      if (++failuresInARow >= MAX_FAILURES) {
        failuresInARow = 0
        isPlaying = false
        return
      }
    } else if (repeat == RepeatMode.ONE) {
      return restartAll()
    }
    if (index < queue.lastIndex || repeat == RepeatMode.ALL) next() else isPlaying = false
  }

  private fun restartAll() {
    if (main?.status == TrackStatus.FAILED) return start(index)
    main?.seekTo(0)
    layerTracks.forEach { it.seekTo(0) }
    applyPause()
  }

  /** Looks up the next song's audio near the end of this one, so the gap is short. */
  private fun prepareNext() {
    if (!isPlaying || durationMs - positionMs !in 1..PREPARE_BEFORE_MS) return
    val next = queue.getOrNull(index + 1) ?: return
    if (preparedId == next.id) return
    preparedId = next.id
    scope.launch(Dispatchers.IO) { runCatching { prepare(next) } }
  }

  private fun applyPause() {
    main?.paused = !isPlaying
    layerTracks.forEach { it.paused = !isPlaying }
  }

  /** Hearing is not linear: squaring makes the slider feel even from end to end. */
  private fun gain(volume: Float): Float = (volume * masterVolume).let { it * it }

  private fun applyVolumes() {
    main?.volume = gain(mainVolume)
    layerTracks.forEach { it.volume = gain(layerVolumes[it.song.id] ?: DEFAULT_LAYER_VOLUME) }
  }

  private fun refreshLayers() {
    layers =
      layerTracks.map {
        MixLayer(
          song = it.song,
          volume = layerVolumes[it.song.id] ?: DEFAULT_LAYER_VOLUME,
          sound = layerSounds[it.song.id] ?: SoundStyle(),
          status = it.status,
          positionMs = it.positionMs,
          durationMs = it.durationMs,
        )
      }
  }

  private companion object {
    const val TICK_MS = 100L
    const val RESTART_THRESHOLD_MS = 3_000L
    const val PREPARE_BEFORE_MS = 20_000L
    const val MAX_FAILURES = 3
  }
}
