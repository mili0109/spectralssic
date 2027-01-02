package spectralssic.desktop

import echo.music.dsp.core.effects.SoundProcessor
import echo.music.dsp.core.effects.SoundStyle
import java.nio.ShortBuffer
import java.util.concurrent.atomic.AtomicLong
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread
import kotlinx.coroutines.runBlocking
import org.bytedeco.ffmpeg.global.avutil
import org.bytedeco.javacv.FFmpegFrameGrabber

enum class TrackStatus {
  LOADING,
  READY,
  ENDED,
  FAILED;

  /** A song that will not produce more sound does not hold the queue back. */
  val isFinished: Boolean
    get() = this == ENDED || this == FAILED
}

/** What the engine needs from a sounding song; tests replace the real one. */
interface PlayableTrack {
  val song: Song
  val status: TrackStatus
  val positionMs: Long
  val durationMs: Long
  var volume: Float
  var paused: Boolean
  var sound: SoundStyle

  fun seekTo(ms: Long)

  fun release()
}

/** One song decoded on its own thread into its own Windows audio output. */
class Track(override val song: Song, startPaused: Boolean, startVolume: Float) : PlayableTrack {
  @Volatile
  override var status = TrackStatus.LOADING
    private set

  @Volatile
  override var positionMs = 0L
    private set

  @Volatile
  override var durationMs = (song.durationSeconds ?: 0) * 1000L
    private set

  @Volatile override var volume = startVolume
  @Volatile override var paused = startPaused
  @Volatile override var sound = SoundStyle()

  private val processor = SoundProcessor(SAMPLE_RATE)

  private val pendingSeek = AtomicLong(NO_SEEK)
  @Volatile private var released = false
  @Volatile private var media: ChunkedMedia? = null

  init {
    thread(isDaemon = true, name = "track-${song.id}") { run() }
  }

  override fun seekTo(ms: Long) {
    val target = ms.coerceAtLeast(0)
    pendingSeek.set(target)
    positionMs = target
    if (status == TrackStatus.ENDED) status = TrackStatus.READY
  }

  override fun release() {
    released = true
    media?.close()
  }

  private fun run() {
    val refusedBy = mutableSetOf<String>()
    var resumeAt = 0L
    while (!released) {
      var stream: ResolvedStream? = null
      try {
        stream = runBlocking { StreamResolver.resolve(song.id, refusedBy) }
        if (stream == null) break
        playStream(stream, resumeAt)
        return
      } catch (e: Throwable) {
        if (released) return
        System.err.println("[track] ${song.id}: ${e.javaClass.simpleName}: ${e.message}")
        // Start over from here with another source, a bounded number of times.
        stream?.let { refusedBy += it.profileId }
        StreamResolver.forget(song.id)
        if (stream == null || refusedBy.size >= MAX_SOURCES) break
        resumeAt = positionMs
        status = TrackStatus.LOADING
      }
    }
    if (!released) status = TrackStatus.FAILED
  }

  private fun playStream(stream: ResolvedStream, resumeAt: Long) {
    val data = ChunkedMedia(stream)
    media = data
    if (released) return data.close()
    val grabber = FFmpegFrameGrabber(data.openStream())
    val format = AudioFormat(SAMPLE_RATE.toFloat(), 16, 2, true, false)
    val line = AudioSystem.getSourceDataLine(format)
    try {
      grabber.sampleRate = SAMPLE_RATE
      grabber.audioChannels = 2
      grabber.start()
      data.prefetch()
      if (grabber.lengthInTime > 0) durationMs = grabber.lengthInTime / 1000
      line.open(format, SAMPLE_RATE * FRAME_BYTES / 5)
      if (resumeAt > 0) pendingSeek.compareAndSet(NO_SEEK, resumeAt)
      status = TrackStatus.READY
      pump(grabber, line)
    } finally {
      line.close()
      runCatching { grabber.close() }
      data.close()
    }
  }

  private fun pump(grabber: FFmpegFrameGrabber, line: SourceDataLine) {
    var startMs = 0L
    var written = 0L
    var finished = false
    var running = false

    fun queued() = (line.bufferSize - line.available()).coerceAtLeast(0)

    while (!released) {
      val target = pendingSeek.get()
      if (target != NO_SEEK) {
        line.stop()
        line.flush()
        running = false
        if (durationMs in 1..target) {
          finished = true
          startMs = durationMs
        } else {
          grabber.setAudioTimestamp(target * 1000)
          finished = false
          startMs = target
        }
        written = 0
        // A newer seek may have arrived meanwhile; leave that one pending.
        pendingSeek.compareAndSet(target, NO_SEEK)
        continue
      }
      if (paused && !finished) {
        if (running) line.stop()
        running = false
        Thread.sleep(POLL_MS)
        continue
      }
      if (finished) {
        if (queued() == 0 || !running) {
          if (status != TrackStatus.ENDED && pendingSeek.get() == NO_SEEK) {
            positionMs = durationMs
            status = TrackStatus.ENDED
          }
        } else updatePosition(startMs, written - queued())
        Thread.sleep(POLL_MS)
        continue
      }
      if (!running) {
        line.start()
        running = true
      }
      val samples = grabber.grabSamples()?.samples?.firstOrNull() as? ShortBuffer
      if (samples == null) {
        finished = true
        continue
      }
      val bytes = render(samples)
      var sent = 0
      // Only what fits, so a pause or a seek never waits behind a blocked write.
      while (sent < bytes.size && !released && pendingSeek.get() == NO_SEEK) {
        if (paused) {
          if (running) line.stop()
          running = false
          Thread.sleep(POLL_MS)
          continue
        }
        if (!running) {
          line.start()
          running = true
        }
        val room = minOf(line.available(), bytes.size - sent) / FRAME_BYTES * FRAME_BYTES
        if (room > 0) {
          sent += line.write(bytes, sent, room)
        } else Thread.sleep(POLL_MS / 2)
        updatePosition(startMs, written + sent - queued())
      }
      written += sent
    }
  }

  private fun updatePosition(startMs: Long, playedBytes: Long) {
    if (pendingSeek.get() != NO_SEEK) return
    positionMs = startMs + playedBytes.coerceAtLeast(0) * 1000 / BYTES_PER_SECOND
  }

  /** The samples with this song's effect and volume, as the audio output wants them. */
  private fun render(samples: ShortBuffer): ByteArray {
    val gain = volume.coerceIn(0f, 1f) * SHORT_RANGE
    val count = samples.remaining()
    val sound = FloatArray(count) { samples.get() / SHORT_RANGE }
    processor.process(sound, count, this.sound)
    val out = ByteArray(count * 2)
    for (i in 0 until count) {
      val value = (sound[i] * gain).toInt().coerceIn(-32_768, 32_767)
      out[i * 2] = value.toByte()
      out[i * 2 + 1] = (value shr 8).toByte()
    }
    return out
  }

  private companion object {
    const val SAMPLE_RATE = 48_000
    const val FRAME_BYTES = 4
    const val SHORT_RANGE = 32_768f
    const val BYTES_PER_SECOND = SAMPLE_RATE * FRAME_BYTES
    const val POLL_MS = 10L
    const val NO_SEEK = -1L
    const val MAX_SOURCES = 3

    init {
      avutil.av_log_set_level(avutil.AV_LOG_ERROR)
    }
  }
}
